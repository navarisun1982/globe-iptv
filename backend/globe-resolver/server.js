'use strict';

const http = require('node:http');
const { Readable } = require('node:stream');

const PORT = Number(process.env.PORT || 7860);
const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36';
const CACHE_TTL_MS = 30 * 60 * 1000;
const EMPTY_TTL_MS = 5 * 60 * 1000;
const MAX_CACHE = 400;

const cache = new Map();

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, HEAD, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type, Accept, Range',
};

const MANIFEST = {
  id: 'org.globeiptv.resolver',
  version: '1.0.0',
  name: 'Globe IPTV Resolver',
  description: 'Multi-region direct HTTP/HLS stream resolver (Arabic, Turkish, Indian & Global) for Globe IPTV on Samsung Tizen & Android.',
  resources: ['stream'],
  types: ['movie', 'series'],
  idPrefixes: ['tt'],
  catalogs: [],
};

// Verified upstream HTTP Stremio sources (no torrent, no debrid)
const UPSTREAM_STREMIO = [
  { id: 'tarboosh', label: 'Tarboosh (عربي/عالمي)', base: 'https://tarboosh.wixct.cc' },
  { id: 'armation', label: 'Armation (مدبلج عربي)', base: 'https://armation.vercel.app' },
  { id: 'notorrent', label: 'NoTorrent', base: 'https://addon.notorrent2.workers.dev' },
  { id: 'kydra', label: 'Kydra HLS', base: 'https://kydra-web-addon-242i.onrender.com' },
  { id: 'pengu', label: 'PenguPlay MP4', base: 'https://pengu.uk' },
];

// Static HTML/embed Arabic & regional extractors (server-side, bypassing Samsung CORS)
const STATIC_SITES = [
  {
    id: 'wecima',
    label: 'WeCima (وي سيما)',
    searchUrl: (q) => `https://wecima.energy/search/${encodeURIComponent(q)}/`,
    base: 'https://wecima.energy',
  },
  {
    id: 'akwam',
    label: 'Akwam (أكوام)',
    searchUrl: (q) => `https://akwam.my/?s=${encodeURIComponent(q)}`,
    base: 'https://akwam.my',
  },
  {
    id: 'laroza',
    label: 'Laroza (لاروزا)',
    searchUrl: (q) => `https://laroza1.hair/search.php?keywords=${encodeURIComponent(q)}`,
    base: 'https://laroza1.hair',
  },
];

function isSafeHttpUrl(raw) {
  try {
    const u = new URL(String(raw || '').trim());
    if (u.protocol !== 'http:' && u.protocol !== 'https:') return null;
    const h = u.hostname.toLowerCase();
    if (
      h === 'localhost' ||
      h === '::1' ||
      /^127\./.test(h) ||
      /^10\./.test(h) ||
      /^192\.168\./.test(h) ||
      /^169\.254\./.test(h) ||
      /^172\.(1[6-9]|2\d|3[01])\./.test(h) ||
      h.endsWith('.local') ||
      h.endsWith('.internal')
    ) {
      return null;
    }
    return u;
  } catch {
    return null;
  }
}

async function fetchWithTimeout(url, options = {}, timeoutMs = 8000) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    return await fetch(url, {
      ...options,
      signal: ctrl.signal,
      redirect: 'follow',
      headers: {
        'User-Agent': UA,
        ...(options.headers || {}),
      },
    });
  } finally {
    clearTimeout(timer);
  }
}

function getPublicOrigin(req) {
  if (process.env.PUBLIC_URL) return process.env.PUBLIC_URL.replace(/\/+$/, '');
  const proto = String(req.headers['x-forwarded-proto'] || 'https').split(',')[0].trim();
  const host = String(req.headers['x-forwarded-host'] || req.headers.host || `localhost:${PORT}`).split(',')[0].trim();
  return `${proto}://${host}`;
}

function extractDirectMediaUrls(html) {
  const cleaned = String(html || '')
    .replace(/\\\//g, '/')
    .replace(/&amp;/g, '&')
    .replace(/\\u0026/g, '&');
  const matches = cleaned.match(/https?:\/\/[^\s"'<>\\]+\.(?:m3u8|mp4)(?:\?[^\s"'<>\\]*)?/gi) || [];
  return Array.from(new Set(matches)).filter((u) => isSafeHttpUrl(u));
}

async function lookupMeta(type, imdbId) {
  try {
    const r = await fetchWithTimeout(
      `https://v3-cinemeta.strem.io/meta/${type === 'series' ? 'series' : 'movie'}/${encodeURIComponent(imdbId)}.json`,
      { headers: { Accept: 'application/json' } },
      5000,
    );
    if (!r.ok) return null;
    const data = await r.json();
    const meta = data && data.meta;
    if (!meta || !meta.name) return null;
    return { title: String(meta.name), year: String(meta.releaseInfo || '').slice(0, 4) };
  } catch {
    return null;
  }
}

async function queryUpstreamStremio(src, type, rawId, publicOrigin) {
  const url = `${src.base.replace(/\/+$/, '')}/stream/${type}/${encodeURIComponent(rawId)}.json`;
  try {
    const r = await fetchWithTimeout(url, { headers: { Accept: 'application/json' } }, 9000);
    if (!r.ok) return [];
    const data = await r.json();
    const list = Array.isArray(data && data.streams) ? data.streams : [];
    const out = [];
    for (const s of list) {
      if (!s || typeof s.url !== 'string') continue;
      if (!isSafeHttpUrl(s.url) || /\.torrent(?:[?#]|$)/i.test(s.url)) continue;
      const reqHeaders = (s.behaviorHints && s.behaviorHints.proxyHeaders && s.behaviorHints.proxyHeaders.request) || {};
      const referer = reqHeaders.Referer || reqHeaders.referer || '';
      const rawName = String(s.name || s.title || src.label).replace(/[\u200B-\u200F\uFEFF]/g, '').replace(/\s+/g, ' ').trim();
      const title = String(s.title || '').replace(/[\u200B-\u200F\uFEFF]/g, '').replace(/\s+/g, ' ').trim();
      // If upstream requires Referer, wrap through our /proxy so Samsung Tizen AVPlay can play it!
      const finalUrl = referer
        ? `${publicOrigin}/proxy?url=${encodeURIComponent(s.url)}&ref=${encodeURIComponent(referer)}`
        : s.url;
      out.push({
        name: `${src.label} · ${rawName}`.slice(0, 80),
        title: title && title !== rawName ? title.slice(0, 120) : rawName,
        url: finalUrl,
        quality: (/2160|4k/i.test(rawName + ' ' + title) ? '4K' : /1080/i.test(rawName + ' ' + title) ? '1080p' : /720/i.test(rawName + ' ' + title) ? '720p' : 'Auto'),
      });
      if (out.length >= 8) break;
    }
    return out;
  } catch {
    return [];
  }
}

async function queryStaticSite(site, meta, publicOrigin) {
  if (!meta || !meta.title) return [];
  try {
    const r = await fetchWithTimeout(
      site.searchUrl(meta.title),
      { headers: { 'Accept-Language': 'ar,en-US;q=0.9,en;q=0.8' } },
      6000,
    );
    if (!r.ok) return [];
    const html = await r.text();
    if (/cf-chl-|just a moment|captcha/i.test(html.slice(0, 12000))) return [];
    const direct = extractDirectMediaUrls(html);
    if (direct.length) {
      return direct.slice(0, 3).map((u) => ({
        name: `${site.label} · Direct`,
        title: meta.title,
        url: `${publicOrigin}/proxy?url=${encodeURIComponent(u)}&ref=${encodeURIComponent(site.base + '/')}`,
        quality: /\.m3u8/i.test(u) ? 'HLS' : 'MP4',
      }));
    }
    return [];
  } catch {
    return [];
  }
}

function rankStreams(streams) {
  const seen = new Set();
  const deduped = streams.filter((s) => {
    if (!s || !s.url || seen.has(s.url)) return false;
    seen.add(s.url);
    return true;
  });
  const score = (s) => {
    let pts = 0;
    if (/\.m3u8/i.test(s.url) || /hls/i.test(s.name + ' ' + s.quality)) pts += 15;
    else if (/\.mp4/i.test(s.url)) pts += 12;
    if (/4k|2160/i.test(s.quality + ' ' + s.name)) pts += 10;
    else if (/1080/i.test(s.quality + ' ' + s.name)) pts += 8;
    else if (/720/i.test(s.quality + ' ' + s.name)) pts += 4;
    if (!s.url.includes('/proxy?')) pts += 5; // prefer direct zero-hop when no Referer needed
    return pts;
  };
  return deduped.sort((a, b) => score(b) - score(a)).slice(0, 30);
}

async function resolveStreams(type, rawId, publicOrigin) {
  const key = `${type}:${rawId}:${publicOrigin}`;
  const cached = cache.get(key);
  if (cached && cached.expiresAt > Date.now()) {
    return cached.streams;
  }

  const imdbId = rawId.split(':')[0];
  const [meta, ...stremioChunks] = await Promise.all([
    lookupMeta(type, imdbId),
    ...UPSTREAM_STREMIO.map((src) => queryUpstreamStremio(src, type, rawId, publicOrigin)),
  ]);

  let all = stremioChunks.flat();

  // Also try static Arabic/regional extractors when title is known
  if (meta && meta.title) {
    const staticChunks = await Promise.all(STATIC_SITES.map((s) => queryStaticSite(s, meta, publicOrigin)));
    all = all.concat(staticChunks.flat());
  }

  const ranked = rankStreams(all);
  if (cache.size >= MAX_CACHE) {
    const oldest = cache.keys().next().value;
    if (oldest) cache.delete(oldest);
  }
  cache.set(key, {
    streams: ranked,
    expiresAt: Date.now() + (ranked.length ? CACHE_TTL_MS : EMPTY_TTL_MS),
  });
  return ranked;
}

function rewriteM3u8(text, baseUrl, ref, publicOrigin) {
  const wrap = (raw) => {
    try {
      const abs = new URL(raw, baseUrl).href;
      if (!isSafeHttpUrl(abs)) return raw;
      return `${publicOrigin}/proxy?url=${encodeURIComponent(abs)}${ref ? `&ref=${encodeURIComponent(ref)}` : ''}`;
    } catch {
      return raw;
    }
  };
  return text
    .split(/\r?\n/)
    .map((line) => {
      const trimmed = line.trim();
      if (!trimmed) return line;
      if (trimmed.startsWith('#')) {
        return line.replace(/URI="([^"]+)"/g, (_, uri) => `URI="${wrap(uri)}"`);
      }
      return wrap(trimmed);
    })
    .join('\n');
}

async function handleProxy(req, res, urlObj) {
  const targetRaw = urlObj.searchParams.get('url');
  const refRaw = urlObj.searchParams.get('ref') || '';
  const target = isSafeHttpUrl(targetRaw);
  if (!target) {
    res.writeHead(400, { ...CORS, 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ error: 'Invalid or blocked target URL' }));
    return;
  }

  const headers = { 'User-Agent': UA };
  const safeRef = isSafeHttpUrl(refRaw);
  if (safeRef) {
    headers.Referer = safeRef.href;
    headers.Origin = safeRef.origin;
  }
  if (req.headers.range) headers.Range = req.headers.range;

  try {
    const upstream = await fetchWithTimeout(target.href, { headers }, 12000);
    const ct = upstream.headers.get('content-type') || 'application/octet-stream';
    const isPlaylist =
      /mpegurl|m3u8/i.test(ct) ||
      /\.m3u8(?:[?#]|$)/i.test(target.pathname);

    if (isPlaylist && upstream.ok) {
      const body = await upstream.text();
      if (body.trimStart().startsWith('#EXTM3U')) {
        const rewritten = rewriteM3u8(body, upstream.url || target.href, safeRef ? safeRef.href : '', getPublicOrigin(req));
        res.writeHead(200, {
          ...CORS,
          'Content-Type': 'application/vnd.apple.mpegurl; charset=utf-8',
          'Cache-Control': 'no-store',
        });
        res.end(rewritten);
        return;
      }
      res.writeHead(upstream.status, { ...CORS, 'Content-Type': ct });
      res.end(body);
      return;
    }

    const outHeaders = { ...CORS, 'Content-Type': ct };
    for (const h of ['content-length', 'content-range', 'accept-ranges']) {
      const v = upstream.headers.get(h);
      if (v) outHeaders[h] = v;
    }
    res.writeHead(upstream.status, outHeaders);
    if (req.method === 'HEAD' || !upstream.body) {
      res.end();
      return;
    }
    Readable.fromWeb(upstream.body).pipe(res);
  } catch (err) {
    res.writeHead(502, { ...CORS, 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ error: 'Upstream proxy failed', detail: err.message }));
  }
}

const server = http.createServer(async (req, res) => {
  if (req.method === 'OPTIONS') {
    res.writeHead(204, CORS);
    res.end();
    return;
  }

  const urlObj = new URL(req.url || '/', `http://localhost:${PORT}`);
  const pathname = urlObj.pathname.replace(/\/+$/, '') || '/';

  if (pathname === '/' || pathname === '/health') {
    res.writeHead(200, { ...CORS, 'Content-Type': 'application/json; charset=utf-8' });
    res.end(
      JSON.stringify({
        ok: true,
        service: 'globe-iptv-resolver',
        version: MANIFEST.version,
        uptimeSec: Math.floor(process.uptime()),
        cacheEntries: cache.size,
        manifest: `${getPublicOrigin(req)}/manifest.json`,
      }),
    );
    return;
  }

  if (pathname === '/manifest.json') {
    res.writeHead(200, { ...CORS, 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'public, max-age=3600' });
    res.end(JSON.stringify(MANIFEST));
    return;
  }

  if (pathname === '/proxy') {
    await handleProxy(req, res, urlObj);
    return;
  }

  const streamMatch = pathname.match(/^\/stream\/(movie|series)\/([^/]+)\.json$/);
  if (streamMatch && req.method === 'GET') {
    const type = streamMatch[1];
    const rawId = decodeURIComponent(streamMatch[2]);
    if (!/^tt\d+(?::\d+:\d+)?$/.test(rawId)) {
      res.writeHead(400, { ...CORS, 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ streams: [], error: 'Expected IMDb ID (tt...)' }));
      return;
    }
    const streams = await resolveStreams(type, rawId, getPublicOrigin(req));
    res.writeHead(200, { ...CORS, 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'public, max-age=1800' });
    res.end(JSON.stringify({ streams }));
    return;
  }

  res.writeHead(404, { ...CORS, 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ error: 'Not found' }));
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`Globe IPTV Resolver listening on http://0.0.0.0:${PORT}`);
});
