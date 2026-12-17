/**
 * Globe IPTV — Cloudflare Worker Backend
 * 1. TMDB Proxy & Edge Cache (keeps TMDB_API_KEY secret on Cloudflare, 12h-24h edge cache)
 * 2. Cloud Accounts & Admin User Management powered by Cloudflare D1 (SQLite)
 */

import { renderAdminDashboardHtml } from "./dashboard.js";

const TMDB_API_BASE = "https://api.themoviedb.org/3";

let planSchemaEnsured = false;
let traktSchemaEnsured = false;

async function ensurePlanColumns(db) {
  if (planSchemaEnsured || !db) return;
  try {
    await db.prepare("ALTER TABLE users ADD COLUMN plan TEXT NOT NULL DEFAULT 'free'").run();
  } catch { /* column already exists */ }
  try {
    await db.prepare("ALTER TABLE users ADD COLUMN plan_expires_at INTEGER NOT NULL DEFAULT 0").run();
  } catch { /* column already exists */ }
  planSchemaEnsured = true;
}

async function ensureTraktTable(db) {
  if (traktSchemaEnsured || !db) return;
  try {
    await db
      .prepare(
        "CREATE TABLE IF NOT EXISTS user_trakt_tokens (user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, client_id TEXT NOT NULL, client_secret TEXT NOT NULL DEFAULT '', access_token TEXT NOT NULL, refresh_token TEXT NOT NULL DEFAULT '', expires_at INTEGER NOT NULL DEFAULT 0, username TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL)",
      )
      .run();
  } catch { /* table already exists */ }
  traktSchemaEnsured = true;
}

const DEFAULT_TRAKT_CLIENT_ID = "xfVLsBmeE1XDHM4DlIcAL7DWwjRD5hbXDX2kxJWhULE";

async function refreshTraktTokenIfNeeded(row, env, forceRefresh = false) {
  if (!row || !row.refresh_token) return row;
  const now = Date.now();
  const needsRefresh = forceRefresh || (row.expires_at > 0 && now + 300_000 >= row.expires_at);
  if (!needsRefresh) return row;
  try {
    const clientId = String(row.client_id || DEFAULT_TRAKT_CLIENT_ID).trim() || DEFAULT_TRAKT_CLIENT_ID;
    const payload = {
      refresh_token: row.refresh_token,
      client_id: clientId,
      redirect_uri: "urn:ietf:wg:oauth:2.0:oob",
      grant_type: "refresh_token",
    };
    if (row.client_secret) {
      payload.client_secret = row.client_secret;
    }
    const resp = await fetch("https://api.trakt.tv/oauth/token", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "trakt-api-version": "2",
        "trakt-api-key": clientId,
      },
      body: JSON.stringify(payload),
    });
    if (!resp.ok) return row;
    const data = await resp.json();
    const newAccess = String(data?.access_token || "").trim();
    if (!newAccess) return row;
    const newRefresh = String(data?.refresh_token || "").trim() || row.refresh_token;
    const expiresInSec = Number(data?.expires_in) || 7_776_000;
    const newExpiresAt = Date.now() + expiresInSec * 1000;
    const updatedAt = Date.now();
    await env.DB.prepare(
      "UPDATE user_trakt_tokens SET access_token = ?, refresh_token = ?, expires_at = ?, updated_at = ? WHERE user_id = ?",
    )
      .bind(newAccess, newRefresh, newExpiresAt, updatedAt, row.user_id)
      .run();
    return {
      ...row,
      client_id: clientId,
      access_token: newAccess,
      refresh_token: newRefresh,
      expires_at: newExpiresAt,
      updated_at: updatedAt,
    };
  } catch {
    return row;
  }
}

const PLAN_LIMITS = {
  free: { maxProviders: 2, canCast: false, canDownload: false, canLiveTv: false },
  pro: { maxProviders: 15, canCast: true, canDownload: false, canLiveTv: false },
  ultra: { maxProviders: -1, canCast: true, canDownload: true, canLiveTv: true },
};

async function expireOutdatedPlans(db) {
  if (!db) return;
  try {
    await db
      .prepare("UPDATE users SET plan = 'free', plan_expires_at = 0 WHERE role != 'admin' AND plan != 'free' AND plan_expires_at > 0 AND plan_expires_at <= ?")
      .bind(Date.now())
      .run();
  } catch { /* ignore */ }
}

const ALLOWED_TMDB_PATHS = [
  /^\/discover\/(movie|tv)$/,
  /^\/search\/(multi|movie|tv)$/,
  /^\/trending\/(all|movie|tv)\/(day|week)$/,
  /^\/(movie|tv)\/\d+$/,
  /^\/(movie|tv)\/\d+\/(external_ids|credits|videos|recommendations|similar)$/,
  /^\/tv\/\d+\/season\/\d+$/,
  /^\/genre\/(movie|tv)\/list$/,
];

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Accept, Authorization",
};

function jsonResponse(payload, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...extraHeaders,
    },
  });
}

function getCacheTtlSeconds(pathname) {
  if (pathname.startsWith("/discover/") || pathname.startsWith("/trending/")) {
    return 43200; // 12 hours
  }
  return 86400; // 24 hours
}

function isAllowedTmdbPath(pathname) {
  return ALLOWED_TMDB_PATHS.some((re) => re.test(pathname));
}

// ───────────────────── Web Crypto Helpers (PBKDF2 + HMAC-SHA256 JWT) ─────────────────────

const encoder = new TextEncoder();

function toHex(buffer) {
  return Array.from(new Uint8Array(buffer))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function fromHex(hex) {
  const bytes = new Uint8Array(hex.length / 2);
  for (let i = 0; i < bytes.length; i++) {
    bytes[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return bytes;
}

function base64EncodeUtf8(str) {
  const bytes = encoder.encode(str);
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary);
}

function base64UrlEncode(input) {
  const bytes = typeof input === "string" ? encoder.encode(input) : new Uint8Array(input);
  let binary = "";
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlDecodeToString(str) {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return new TextDecoder().decode(bytes);
}

function randomHex(byteLen = 16) {
  const arr = new Uint8Array(byteLen);
  crypto.getRandomValues(arr);
  return toHex(arr);
}

async function hashPassword(password, saltHex) {
  const keyMaterial = await crypto.subtle.importKey(
    "raw",
    encoder.encode(password),
    "PBKDF2",
    false,
    ["deriveBits"],
  );
  const bits = await crypto.subtle.deriveBits(
    {
      name: "PBKDF2",
      salt: fromHex(saltHex),
      iterations: 100000,
      hash: "SHA-256",
    },
    keyMaterial,
    256,
  );
  return toHex(bits);
}

function timingSafeEqual(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function signJwt(payloadObj, secret) {
  const header = base64UrlEncode(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const payload = base64UrlEncode(JSON.stringify(payloadObj));
  const data = `${header}.${payload}`;
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", key, encoder.encode(data));
  return `${data}.${base64UrlEncode(sig)}`;
}

async function verifyJwt(token, secret) {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [header, payload, sig] = parts;
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const expectedSig = base64UrlEncode(await crypto.subtle.sign("HMAC", key, encoder.encode(`${header}.${payload}`)));
  if (!timingSafeEqual(sig, expectedSig)) return null;
  try {
    const parsed = JSON.parse(base64UrlDecodeToString(payload));
    if (parsed.exp && Date.now() > parsed.exp) return null;
    return parsed;
  } catch {
    return null;
  }
}

function getJwtSecret(env) {
  return env.AUTH_JWT_SECRET || env.TMDB_API_KEY;
}

function formatUserRow(row) {
  const rawPlan = String(row.plan || "free").toLowerCase();
  const expiresAt = Number(row.plan_expires_at || 0);
  const now = Date.now();
  let effectivePlan = row.role === "admin" ? "ultra" : (PLAN_LIMITS[rawPlan] ? rawPlan : "free");
  if (row.role !== "admin" && effectivePlan !== "free" && expiresAt > 0 && now > expiresAt) {
    effectivePlan = "free";
  }
  const limits = PLAN_LIMITS[effectivePlan] || PLAN_LIMITS.free;
  return {
    id: row.id,
    username: row.username,
    displayName: row.display_name || row.username,
    role: row.role,
    isActive: row.is_active === 1,
    plan: effectivePlan,
    planExpiresAt: effectivePlan === "free" ? 0 : expiresAt,
    maxProviders: limits.maxProviders,
    canCast: limits.canCast,
    canDownload: limits.canDownload,
    canLiveTv: limits.canLiveTv,
    createdAt: row.created_at,
    lastLoginAt: row.last_login_at,
  };
}

async function authenticateRequest(request, env) {
  await ensurePlanColumns(env.DB);
  const authHeader = request.headers.get("Authorization") || "";
  const match = authHeader.match(/^Bearer\s+(.+)$/i);
  if (!match) return { error: "Missing Authorization token", status: 401 };

  const claims = await verifyJwt(match[1].trim(), getJwtSecret(env));
  if (!claims || !claims.uid) return { error: "Invalid or expired session token", status: 401 };

  const row = await env.DB.prepare(
    "SELECT id, username, display_name, role, is_active, plan, plan_expires_at, created_at, last_login_at FROM users WHERE id = ?",
  )
    .bind(claims.uid)
    .first();

  if (!row) return { error: "Account not found", status: 401 };
  if (row.is_active !== 1) return { error: "Account suspended by administrator", status: 403 };
  return { user: row };
}

async function readJsonBody(request) {
  try {
    return await request.json();
  } catch {
    return null;
  }
}

// ───────────────────── Auth & Admin Route Handlers ─────────────────────

async function handleAuthAndAdmin(request, env, pathname) {
  if (!env.DB) {
    return jsonResponse({ error: "D1 database binding is not configured" }, 500);
  }
  await ensurePlanColumns(env.DB);

  // One-time safe bootstrap for initial admin (navarisun) gated behind ADMIN_BOOTSTRAP_SECRET
  if (pathname === "/auth/bootstrap-admin" && request.method === "POST") {
    const expectedSecret = String(env.ADMIN_BOOTSTRAP_SECRET || "").trim();
    if (!expectedSecret) {
      return jsonResponse({ error: "Admin bootstrap is disabled" }, 403);
    }
    const providedSecret = String(request.headers.get("X-Bootstrap-Secret") || "").trim();
    if (providedSecret.length !== expectedSecret.length || providedSecret !== expectedSecret) {
      return jsonResponse({ error: "Invalid bootstrap secret" }, 403);
    }
    const body = await readJsonBody(request);
    const username = String(body?.username || "navarisun").trim();
    const password = String(body?.password || "");
    if (username.length < 3 || password.length < 6) {
      return jsonResponse({ error: "Username (3+) and password (6+) required" }, 400);
    }
    const existingAdmin = await env.DB.prepare("SELECT id FROM users WHERE role = 'admin' LIMIT 1").first();
    if (existingAdmin) {
      return jsonResponse({ error: "Admin account already exists" }, 409);
    }
    const salt = randomHex(16);
    const hash = await hashPassword(password, salt);
    const now = Date.now();
    await env.DB.prepare(
      "INSERT INTO users (username, display_name, password_hash, salt, role, is_active, created_at, last_login_at) VALUES (?, ?, ?, ?, 'admin', 1, ?, ?)",
    )
      .bind(username, username, hash, salt, now, now)
      .run();
    const created = await env.DB.prepare(
      "SELECT id, username, display_name, role, is_active, created_at, last_login_at FROM users WHERE username = ?",
    )
      .bind(username)
      .first();
    return jsonResponse({ ok: true, user: formatUserRow(created) }, 201);
  }

  // Register personal user
  if (pathname === "/auth/register" && request.method === "POST") {
    const body = await readJsonBody(request);
    const username = String(body?.username || "").trim();
    const password = String(body?.password || "");
    const displayName = String(body?.displayName || username).trim();

    if (!/^[A-Za-z0-9_.-]{3,40}$/.test(username)) {
      return jsonResponse({ error: "Username must be 3-40 letters, numbers, or _ . -" }, 400);
    }
    if (password.length < 4) {
      return jsonResponse({ error: "Password must be at least 4 characters" }, 400);
    }

    const exists = await env.DB.prepare("SELECT id FROM users WHERE username = ?").bind(username).first();
    if (exists) {
      return jsonResponse({ error: "Username is already taken" }, 409);
    }

    const salt = randomHex(16);
    const hash = await hashPassword(password, salt);
    const now = Date.now();
    const insertRes = await env.DB.prepare(
      "INSERT INTO users (username, display_name, password_hash, salt, role, is_active, created_at, last_login_at) VALUES (?, ?, ?, ?, 'user', 1, ?, ?)",
    )
      .bind(username, displayName, hash, salt, now, now)
      .run();

    const userId = insertRes.meta?.last_row_id;
    const row = await env.DB.prepare(
      "SELECT id, username, display_name, role, is_active, plan, plan_expires_at, created_at, last_login_at FROM users WHERE id = ?",
    )
      .bind(userId)
      .first();

    const token = await signJwt(
      { uid: row.id, u: row.username, r: row.role, exp: Date.now() + 30 * 86400 * 1000 },
      getJwtSecret(env),
    );
    return jsonResponse({ token, user: formatUserRow(row) }, 201);
  }

  // Login (Personal user or Admin)
  if (pathname === "/auth/login" && request.method === "POST") {
    const body = await readJsonBody(request);
    const username = String(body?.username || "").trim();
    const password = String(body?.password || "");
    if (!username || !password) {
      return jsonResponse({ error: "Username and password are required" }, 400);
    }

    const row = await env.DB.prepare(
      "SELECT id, username, display_name, password_hash, salt, role, is_active, plan, plan_expires_at, created_at, last_login_at FROM users WHERE username = ?",
    )
      .bind(username)
      .first();

    if (!row) {
      return jsonResponse({ error: "Invalid username or password" }, 401);
    }

    const computed = await hashPassword(password, row.salt);
    if (!timingSafeEqual(computed, row.password_hash)) {
      return jsonResponse({ error: "Invalid username or password" }, 401);
    }

    if (row.is_active !== 1) {
      return jsonResponse({ error: "Account suspended by administrator" }, 403);
    }

    const now = Date.now();
    await env.DB.prepare("UPDATE users SET last_login_at = ? WHERE id = ?").bind(now, row.id).run();
    row.last_login_at = now;

    const token = await signJwt(
      { uid: row.id, u: row.username, r: row.role, exp: Date.now() + 30 * 86400 * 1000 },
      getJwtSecret(env),
    );
    return jsonResponse({ token, user: formatUserRow(row) }, 200);
  }

  // Session check (live role + isActive verification)
  if (pathname === "/auth/me" && request.method === "GET") {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    return jsonResponse({ user: formatUserRow(auth.user) }, 200);
  }

  // Change own password
  if (pathname === "/auth/change-password" && request.method === "POST") {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    const body = await readJsonBody(request);
    const currentPassword = String(body?.currentPassword || "");
    const newPassword = String(body?.newPassword || "");
    if (newPassword.length < 4) {
      return jsonResponse({ error: "New password must be at least 4 characters" }, 400);
    }

    const fullRow = await env.DB.prepare("SELECT password_hash, salt FROM users WHERE id = ?")
      .bind(auth.user.id)
      .first();
    const computed = await hashPassword(currentPassword, fullRow.salt);
    if (!timingSafeEqual(computed, fullRow.password_hash)) {
      return jsonResponse({ error: "Current password is incorrect" }, 401);
    }

    const newSalt = randomHex(16);
    const newHash = await hashPassword(newPassword, newSalt);
    await env.DB.prepare("UPDATE users SET password_hash = ?, salt = ? WHERE id = ?")
      .bind(newHash, newSalt, auth.user.id)
      .run();
    return jsonResponse({ ok: true }, 200);
  }

  // ── ADMIN-ONLY ROUTES ──
  if (pathname.startsWith("/admin/")) {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    if (auth.user.role !== "admin") {
      return jsonResponse({ error: "Admin privileges required" }, 403);
    }

    if (pathname === "/admin/users" && request.method === "GET") {
      await expireOutdatedPlans(env.DB);
      const url = new URL(request.url);
      const q = (url.searchParams.get("q") || "").trim();
      const limit = Math.min(Math.max(parseInt(url.searchParams.get("limit") || "100", 10) || 100, 1), 200);
      const rows = q
        ? await env.DB.prepare(
            "SELECT id, username, display_name, role, is_active, plan, plan_expires_at, created_at, last_login_at FROM users WHERE username LIKE ? OR display_name LIKE ? ORDER BY id DESC LIMIT ?",
          )
            .bind(`%${q}%`, `%${q}%`, limit)
            .all()
        : await env.DB.prepare(
            "SELECT id, username, display_name, role, is_active, plan, plan_expires_at, created_at, last_login_at FROM users ORDER BY id DESC LIMIT ?",
          )
            .bind(limit)
            .all();
      const formatted = (rows.results || []).map(formatUserRow);
      const agg = await env.DB.prepare(
        "SELECT COUNT(*) as total, SUM(CASE WHEN is_active = 1 THEN 1 ELSE 0 END) as active, SUM(CASE WHEN role = 'admin' OR plan = 'ultra' THEN 1 ELSE 0 END) as ultra, SUM(CASE WHEN role != 'admin' AND plan = 'pro' THEN 1 ELSE 0 END) as pro, SUM(CASE WHEN role != 'admin' AND (plan IS NULL OR plan = 'free' OR plan NOT IN ('pro','ultra')) THEN 1 ELSE 0 END) as free FROM users",
      ).first();
      return jsonResponse({
        total: agg?.total || 0,
        stats: {
          total: agg?.total || 0,
          active: agg?.active || 0,
          free: agg?.free || 0,
          pro: agg?.pro || 0,
          ultra: agg?.ultra || 0,
        },
        users: formatted,
      });
    }

    if (pathname === "/admin/users/plan" && request.method === "POST") {
      const body = await readJsonBody(request);
      const targetId = Number(body?.userId);
      const plan = String(body?.plan || "").trim().toLowerCase();
      const durationDays = Number(body?.durationDays ?? 0);
      if (!Number.isInteger(targetId) || targetId <= 0) return jsonResponse({ error: "Valid userId is required" }, 400);
      if (!Number.isFinite(durationDays) || durationDays < 0) return jsonResponse({ error: "Invalid durationDays" }, 400);
      if (!PLAN_LIMITS[plan]) {
        return jsonResponse({ error: "plan must be one of: free, pro, ultra" }, 400);
      }
      const targetRow = await env.DB.prepare("SELECT id, role FROM users WHERE id = ?").bind(targetId).first();
      if (!targetRow) return jsonResponse({ error: "User not found" }, 404);
      if (targetRow.role === "admin") {
        return jsonResponse({ error: "Admin accounts always have Lifetime Ultra access" }, 400);
      }
      const expiresAt = plan === "free" || durationDays <= 0
        ? 0
        : Date.now() + Math.floor(durationDays) * 86400 * 1000;
      await env.DB.prepare("UPDATE users SET plan = ?, plan_expires_at = ? WHERE id = ?")
        .bind(plan, expiresAt, targetId)
        .run();
      const updated = await env.DB.prepare(
        "SELECT id, username, display_name, role, is_active, plan, plan_expires_at, created_at, last_login_at FROM users WHERE id = ?",
      )
        .bind(targetId)
        .first();
      return jsonResponse({ ok: true, user: formatUserRow(updated) });
    }

    if (pathname === "/admin/users/status" && request.method === "POST") {
      const body = await readJsonBody(request);
      const targetId = Number(body?.userId);
      const isActive = body?.isActive ? 1 : 0;
      if (!targetId) return jsonResponse({ error: "userId is required" }, 400);
      if (targetId === auth.user.id && isActive === 0) {
        return jsonResponse({ error: "Cannot suspend your own Admin account" }, 400);
      }
      await env.DB.prepare("UPDATE users SET is_active = ? WHERE id = ?").bind(isActive, targetId).run();
      return jsonResponse({ ok: true, userId: targetId, isActive: isActive === 1 });
    }

    if (pathname === "/admin/users/role" && request.method === "POST") {
      const body = await readJsonBody(request);
      const targetId = Number(body?.userId);
      const role = body?.role === "admin" ? "admin" : "user";
      if (!targetId) return jsonResponse({ error: "userId is required" }, 400);
      if (targetId === auth.user.id && role !== "admin") {
        return jsonResponse({ error: "Cannot demote your own Admin account" }, 400);
      }
      await env.DB.prepare("UPDATE users SET role = ? WHERE id = ?").bind(role, targetId).run();
      return jsonResponse({ ok: true, userId: targetId, role });
    }

    if (pathname === "/admin/users/delete" && request.method === "POST") {
      const body = await readJsonBody(request);
      const targetId = Number(body?.userId);
      if (!targetId) return jsonResponse({ error: "userId is required" }, 400);
      if (targetId === auth.user.id) {
        return jsonResponse({ error: "Cannot delete your own Admin account" }, 400);
      }
      await env.DB.prepare("DELETE FROM users WHERE id = ?").bind(targetId).run();
      return jsonResponse({ ok: true, userId: targetId });
    }

    // Publish updated providers.json directly to GitHub (Admin-only, GITHUB_TOKEN stored safely as Worker secret)
    if (pathname === "/admin/providers/publish" && request.method === "POST") {
      if (!env.GITHUB_TOKEN) {
        return jsonResponse({ error: "GITHUB_TOKEN secret is not configured on Worker" }, 500);
      }
      const body = await readJsonBody(request);
      const providersJson = typeof body?.providersJson === "string" ? body.providersJson.trim() : "";
      const commitMessage = String(body?.commitMessage || "Admin Provider Lab: publish providers.json").trim();
      if (!providersJson) {
        return jsonResponse({ error: "providersJson string is required" }, 400);
      }
      let parsedCount = 0;
      try {
        const parsed = JSON.parse(providersJson);
        const arr = Array.isArray(parsed) ? parsed : Array.isArray(parsed?.providers) ? parsed.providers : [];
        parsedCount = arr.length;
        if (parsedCount === 0) {
          return jsonResponse({ error: "providers.json contains 0 providers" }, 400);
        }
      } catch {
        return jsonResponse({ error: "Invalid providersJson syntax" }, 400);
      }

      const repo = env.GITHUB_REPO || "navarisun1982/globe-iptv";
      const filePath = env.GITHUB_PROVIDERS_PATH || "providers.json";
      const branch = env.GITHUB_BRANCH || "main";
      const apiUrl = `https://api.github.com/repos/${repo}/contents/${filePath}`;
      const ghHeaders = {
        Authorization: `Bearer ${env.GITHUB_TOKEN}`,
        Accept: "application/vnd.github+json",
        "User-Agent": "GlobeIPTV-Worker/1.0",
        "Content-Type": "application/json",
      };

      // 1. Get current file SHA from GitHub
      let currentSha = undefined;
      const getResp = await fetch(`${apiUrl}?ref=${encodeURIComponent(branch)}`, { headers: ghHeaders });
      if (getResp.ok) {
        const meta = await getResp.json();
        currentSha = meta?.sha;
      } else if (getResp.status !== 404) {
        const errText = await getResp.text();
        return jsonResponse({ error: `GitHub GET failed (${getResp.status}): ${errText.slice(0, 180)}` }, 502);
      }

      // 2. Commit updated providers.json to GitHub
      const putPayload = {
        message: `${commitMessage} (${parsedCount} providers)`,
        content: base64EncodeUtf8(providersJson),
        branch,
      };
      if (currentSha) putPayload.sha = currentSha;

      const putResp = await fetch(apiUrl, {
        method: "PUT",
        headers: ghHeaders,
        body: JSON.stringify(putPayload),
      });
      if (!putResp.ok) {
        const errText = await putResp.text();
        return jsonResponse({ error: `GitHub PUT failed (${putResp.status}): ${errText.slice(0, 180)}` }, 502);
      }
      const result = await putResp.json();
      return jsonResponse({
        ok: true,
        count: parsedCount,
        commitSha: result?.commit?.sha || "",
        rawUrl: `https://raw.githubusercontent.com/${repo}/${branch}/${filePath}`,
      });
    }
  }

  // Cloud Sync: GET /api/sync/state & POST /api/sync/state (Favorites, Continue Watching, Watched)
  if (pathname === "/api/sync/state" && request.method === "GET") {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    const row = await env.DB.prepare(
      "SELECT state_json, updated_at FROM user_sync_state WHERE user_id = ?",
    )
      .bind(auth.user.id)
      .first();
    if (!row) {
      return jsonResponse({
        ok: true,
        state: { favorites: [], continueWatching: [], watched: [] },
        updatedAt: 0,
      });
    }
    let parsed = { favorites: [], continueWatching: [], watched: [] };
    try {
      parsed = JSON.parse(row.state_json);
    } catch {
      // Fallback to empty structure
    }
    return jsonResponse({
      ok: true,
      state: parsed,
      updatedAt: row.updated_at || 0,
    });
  }

  if (pathname === "/api/sync/state" && request.method === "POST") {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    const body = await readJsonBody(request);
    if (!body || typeof body !== "object") {
      return jsonResponse({ error: "Invalid JSON payload" }, 400);
    }
    const payload = {
      favorites: Array.isArray(body.favorites) ? body.favorites.slice(0, 500) : [],
      continueWatching: Array.isArray(body.continueWatching) ? body.continueWatching.slice(0, 200) : [],
      watched: Array.isArray(body.watched) ? body.watched.slice(0, 2000) : [],
    };
    const serialized = JSON.stringify(payload);
    if (serialized.length > 512 * 1024) {
      return jsonResponse({ error: "Sync payload exceeds 512 KB limit" }, 413);
    }
    const now = Date.now();
    await env.DB.prepare(
      "INSERT INTO user_sync_state (user_id, state_json, updated_at) VALUES (?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET state_json = excluded.state_json, updated_at = excluded.updated_at",
    )
      .bind(auth.user.id, serialized, now)
      .run();
    return jsonResponse({ ok: true, updatedAt: now });
  }

  // Cloud Sync: Trakt OAuth Token Sync (centralized server-side token refresh)
  if (pathname === "/api/sync/trakt" && request.method === "GET") {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    await ensureTraktTable(env.DB);
    let row = await env.DB.prepare(
      "SELECT user_id, client_id, client_secret, access_token, refresh_token, expires_at, username, updated_at FROM user_trakt_tokens WHERE user_id = ?",
    )
      .bind(auth.user.id)
      .first();
    if (!row || !row.access_token) {
      return jsonResponse({ ok: true, connected: false, trakt: null });
    }
    const forceRefresh = new URL(request.url).searchParams.get("forceRefresh") === "1";
    row = await refreshTraktTokenIfNeeded(row, env, forceRefresh);
    return jsonResponse({
      ok: true,
      connected: true,
      trakt: {
        clientId: row.client_id || DEFAULT_TRAKT_CLIENT_ID,
        accessToken: row.access_token,
        expiresAt: Number(row.expires_at || 0),
        username: row.username || "",
        updatedAt: Number(row.updated_at || 0),
      },
    });
  }

  if (pathname === "/api/sync/trakt" && request.method === "POST") {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    await ensureTraktTable(env.DB);
    const body = await readJsonBody(request);
    if (!body || typeof body !== "object") {
      return jsonResponse({ error: "Invalid JSON payload" }, 400);
    }
    const accessToken = String(body.accessToken || "").trim();
    if (!accessToken || accessToken.length > 2048) {
      return jsonResponse({ error: "Valid accessToken is required" }, 400);
    }
    const clientId = String(body.clientId || DEFAULT_TRAKT_CLIENT_ID).trim() || DEFAULT_TRAKT_CLIENT_ID;
    const clientSecret = String(body.clientSecret || "").trim().slice(0, 512);
    const refreshToken = String(body.refreshToken || "").trim().slice(0, 2048);
    const expiresAt = Number(body.expiresAt || 0) || 0;
    const username = String(body.username || "").trim().slice(0, 128);
    const now = Date.now();
    await env.DB.prepare(
      "INSERT INTO user_trakt_tokens (user_id, client_id, client_secret, access_token, refresh_token, expires_at, username, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET client_id = excluded.client_id, client_secret = CASE WHEN excluded.client_secret != '' THEN excluded.client_secret ELSE user_trakt_tokens.client_secret END, access_token = excluded.access_token, refresh_token = CASE WHEN excluded.refresh_token != '' THEN excluded.refresh_token ELSE user_trakt_tokens.refresh_token END, expires_at = excluded.expires_at, username = CASE WHEN excluded.username != '' THEN excluded.username ELSE user_trakt_tokens.username END, updated_at = excluded.updated_at",
    )
      .bind(auth.user.id, clientId, clientSecret, accessToken, refreshToken, expiresAt, username, now)
      .run();
    return jsonResponse({ ok: true, connected: true, updatedAt: now });
  }

  if (
    (pathname === "/api/sync/trakt" && request.method === "DELETE") ||
    (pathname === "/api/sync/trakt/disconnect" && request.method === "POST")
  ) {
    const auth = await authenticateRequest(request, env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);
    await ensureTraktTable(env.DB);
    await env.DB.prepare("DELETE FROM user_trakt_tokens WHERE user_id = ?")
      .bind(auth.user.id)
      .run();
    return jsonResponse({ ok: true, connected: false });
  }

  return jsonResponse({ error: "Endpoint not found" }, 404);
}

// ───────────────────── Main Worker Entrypoint ─────────────────────

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    try {
      const url = new URL(request.url);
      const pathname = url.pathname.replace(/\/+$/, "") || "/";

      if (pathname === "/health") {
        return jsonResponse({
          ok: true,
          service: "globe-iptv-tmdb-proxy",
          configured: Boolean(env.TMDB_API_KEY),
          d1Connected: Boolean(env.DB),
        });
      }

      // Online Admin Subscriptions Dashboard (HTML)
      if ((pathname === "/dashboard" || pathname === "/admin") && request.method === "GET") {
        return new Response(renderAdminDashboardHtml(), {
          status: 200,
          headers: {
            "Content-Type": "text/html; charset=utf-8",
            "Cache-Control": "no-store",
            "X-Frame-Options": "DENY",
            "X-Content-Type-Options": "nosniff",
            "Referrer-Policy": "no-referrer",
          },
        });
      }

      // Cloud Accounts, Sync & Admin API
      if (pathname.startsWith("/auth/") || pathname.startsWith("/admin/") || pathname.startsWith("/api/sync/")) {
        return await handleAuthAndAdmin(request, env, pathname);
      }

      // TMDB Proxy & Edge Cache (GET only)
      if (request.method !== "GET") {
        return jsonResponse({ error: "Method not allowed" }, 405);
      }

      if (!isAllowedTmdbPath(pathname)) {
        return jsonResponse({ error: "Endpoint not allowed" }, 403);
      }

      if (!env.TMDB_API_KEY) {
        return jsonResponse({ error: "TMDB_API_KEY secret is not configured" }, 500);
      }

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
    } catch (err) {
      return jsonResponse({ error: "Internal server error" }, 500);
    }
  },
};
