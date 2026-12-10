/**
 * Globe IPTV — TMDB Proxy & Edge Cache (Cloudflare Worker)
 *
 * Keeps TMDB_API_KEY strictly on the server (Cloudflare Secret) and caches
 * responses at the Cloudflare Edge so thousands of app installs share 1 TMDB call.
 */

const TMDB_API_BASE = "https://api.themoviedb.org/3";

const ALLOWED_PATH_PATTERNS = [
  /^\/discover\/(movie|tv)$/,
  /^\/search\/(multi|movie|tv)$/,
  /^\/trending\/(all|movie|tv)\/(day|week)$/,
  /^\/(movie|tv)\/\d+$/,
  /^\/(movie|tv)\/\d+\/(external_ids|credits|videos|recommendations|similar)$/,
  /^\/genre\/(movie|tv)\/list$/,
];

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Accept",
};

function getCacheTtlSeconds(pathname) {
  if (pathname.startsWith("/discover/") || pathname.startsWith("/trending/")) {
    return 43200; // 12 hours
  }
  return 86400; // 24 hours for details, search, genres
}

function isAllowedPath(pathname) {
  return ALLOWED_PATH_PATTERNS.some((re) => re.test(pathname));
}

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    if (request.method !== "GET") {
      return new Response(JSON.stringify({ error: "Method not allowed" }), {
        status: 405,
        headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
      });
    }

    const url = new URL(request.url);
    const pathname = url.pathname.replace(/\/+$/, "") || "/";

    if (pathname === "/health") {
      return new Response(
        JSON.stringify({ ok: true, service: "globe-iptv-tmdb-proxy", configured: Boolean(env.TMDB_API_KEY) }),
        { status: 200, headers: { ...CORS_HEADERS, "Content-Type": "application/json" } },
      );
    }

    if (!isAllowedPath(pathname)) {
      return new Response(JSON.stringify({ error: "Endpoint not allowed" }), {
        status: 403,
        headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
      });
    }

    if (!env.TMDB_API_KEY) {
      return new Response(JSON.stringify({ error: "TMDB_API_KEY secret is not configured" }), {
        status: 500,
        headers: { ...CORS_HEADERS, "Content-Type": "application/json" },
      });
    }

    // Build normalized cache key (strip any client-supplied api_key)
    const cleanParams = new URLSearchParams(url.searchParams);
    cleanParams.delete("api_key");
    cleanParams.sort();

    const cacheUrl = new URL(url.origin + pathname);
    cacheUrl.search = cleanParams.toString();
    const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });
    const cache = caches.default;

    const cachedResponse = await cache.match(cacheKey);
    if (cachedResponse) {
      const hitHeaders = new Headers(cachedResponse.headers);
      hitHeaders.set("X-Cache", "HIT");
      return new Response(cachedResponse.body, {
        status: cachedResponse.status,
        headers: hitHeaders,
      });
    }

    // Forward to TMDB with server-side secret api_key
    const upstreamParams = new URLSearchParams(cleanParams);
    upstreamParams.set("api_key", env.TMDB_API_KEY);
    const upstreamUrl = `${TMDB_API_BASE}${pathname}?${upstreamParams.toString()}`;

    const upstreamResp = await fetch(upstreamUrl, {
      headers: {
        Accept: "application/json",
        "User-Agent": "GlobeIPTV-TmdbProxy/1.0",
      },
    });

    const ttl = getCacheTtlSeconds(pathname);
    const respHeaders = new Headers(CORS_HEADERS);
    respHeaders.set("Content-Type", "application/json; charset=utf-8");
    respHeaders.set("X-Cache", "MISS");

    if (upstreamResp.ok) {
      respHeaders.set("Cache-Control", `public, max-age=${ttl}, s-maxage=${ttl}`);
    } else {
      respHeaders.set("Cache-Control", "no-store");
    }

    const bodyText = await upstreamResp.text();
    const clientResp = new Response(bodyText, {
      status: upstreamResp.status,
      headers: respHeaders,
    });

    if (upstreamResp.ok) {
      ctx.waitUntil(cache.put(cacheKey, clientResp.clone()));
    }

    return clientResp;
  },
};
