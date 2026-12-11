const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff"
};
const MAX_BODY_BYTES = 1_000_000;
const SESSION_TTL_SECONDS = 60 * 60 * 12;

function json(data, status = 200, headers = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...JSON_HEADERS, ...headers }
  });
}
function b64url(bytes) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}
function fromB64url(value) {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((value.length + 3) % 4);
  return Uint8Array.from(atob(padded), c => c.charCodeAt(0));
}
async function hmacKey(secret) {
  return crypto.subtle.importKey(
    "raw", new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign", "verify"]
  );
}
async function signSession(payload, secret) {
  const head = b64url(new TextEncoder().encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const body = b64url(new TextEncoder().encode(JSON.stringify(payload)));
  const input = head + "." + body;
  const signature = await crypto.subtle.sign("HMAC", await hmacKey(secret), new TextEncoder().encode(input));
  return input + "." + b64url(new Uint8Array(signature));
}
async function verifySession(token, secret) {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const input = parts[0] + "." + parts[1];
  const valid = await crypto.subtle.verify(
    "HMAC", await hmacKey(secret), fromB64url(parts[2]), new TextEncoder().encode(input)
  );
  if (!valid) return null;
  const payload = JSON.parse(new TextDecoder().decode(fromB64url(parts[1])));
  if (!payload.sub || !payload.exp || payload.exp <= Math.floor(Date.now() / 1000)) return null;
  return payload;
}
function allowedOrigin(request, env) {
  const origin = request.headers.get("Origin");
  if (!origin) return null;
  const allowed = (env.ALLOWED_ORIGINS || "").split(",").map(x => x.trim()).filter(Boolean);
  return allowed.includes(origin) ? origin : false;
}
function corsHeaders(origin) {
  if (!origin) return {};
  return {
    "access-control-allow-origin": origin,
    "access-control-allow-methods": "GET,POST,PUT,OPTIONS",
    "access-control-allow-headers": "authorization,content-type",
    "access-control-max-age": "86400",
    "vary": "Origin"
  };
}
async function readJson(request) {
  const length = Number(request.headers.get("content-length") || 0);
  if (length > MAX_BODY_BYTES) throw new Error("Request body too large");
  const text = await request.text();
  if (new TextEncoder().encode(text).length > MAX_BODY_BYTES) throw new Error("Request body too large");
  return JSON.parse(text);
}
async function authenticate(request, env) {
  const header = request.headers.get("authorization") || "";
  const match = header.match(/^Bearer\s+(.+)$/i);
  if (!match || !env.SESSION_SECRET) return null;
  try { return await verifySession(match[1], env.SESSION_SECRET); }
  catch { return null; }
}
async function googleIdentity(idToken, env) {
  if (!env.GOOGLE_CLIENT_ID) throw new Error("Google OAuth client ID is not configured");
  const response = await fetch("https://oauth2.googleapis.com/tokeninfo?id_token=" + encodeURIComponent(idToken));
  if (!response.ok) throw new Error("Google ID token could not be verified");
  const info = await response.json();
  if (info.aud !== env.GOOGLE_CLIENT_ID) throw new Error("Google token audience mismatch");
  if (info.email_verified !== "true") throw new Error("Google email is not verified");
  if (!info.sub || !info.email) throw new Error("Google account details are incomplete");
  if (info.iss !== "https://accounts.google.com" && info.iss !== "accounts.google.com") {
    throw new Error("Invalid Google token issuer");
  }
  return { sub: info.sub, email: info.email, name: info.name || "" };
}
async function ensureUser(env, identity) {
  const now = new Date();
  const nowIso = now.toISOString();
  const trialEnd = new Date(now.getTime() + 90 * 24 * 60 * 60 * 1000).toISOString();
  await env.DB.prepare(
    "INSERT INTO users (id, google_sub, email, name, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?) " +
    "ON CONFLICT(id) DO UPDATE SET email=excluded.email, name=excluded.name, updated_at=excluded.updated_at"
  ).bind(identity.sub, identity.sub, identity.email, identity.name, nowIso, nowIso).run();
  await env.DB.prepare(
    "INSERT OR IGNORE INTO finance_data (user_id, data_json, version, updated_at) VALUES (?, '{}', 1, ?)"
  ).bind(identity.sub, nowIso).run();
  await env.DB.prepare(
    "INSERT OR IGNORE INTO subscriptions (user_id, status, plan, trial_started_at, trial_ends_at, updated_at) VALUES (?, 'trial', 'free_trial', ?, ?, ?)"
  ).bind(identity.sub, nowIso, trialEnd, nowIso).run();
  return { nowIso };
}
async function handle(request, env) {
  if (!env.DB) return json({ error: "D1 binding DB is missing" }, 500);
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "") || "/";
  if (request.method === "GET" && path === "/health") {
    return json({ ok: true, service: "my-finance-api", version: "0.1.0" });
  }
  if (request.method === "POST" && path === "/auth/google") {
    let body;
    try { body = await readJson(request); } catch (e) { return json({ error: e.message || "Invalid JSON" }, 400); }
    if (typeof body.idToken !== "string" || body.idToken.length < 100 || body.idToken.length > 12000) {
      return json({ error: "A valid Google ID token is required" }, 400);
    }
    try {
      const identity = await googleIdentity(body.idToken, env);
      const { nowIso } = await ensureUser(env, identity);
      const token = await signSession({
        sub: identity.sub, email: identity.email,
        iat: Math.floor(Date.now() / 1000),
        exp: Math.floor(Date.now() / 1000) + SESSION_TTL_SECONDS
      }, env.SESSION_SECRET);
      const subscription = await env.DB.prepare(
        "SELECT status, plan, trial_started_at, trial_ends_at, current_period_end FROM subscriptions WHERE user_id=?"
      ).bind(identity.sub).first();
      return json({
        token, tokenType: "Bearer", expiresIn: SESSION_TTL_SECONDS,
        user: { id: identity.sub, email: identity.email, name: identity.name },
        subscription, serverTime: nowIso
      });
    } catch (e) {
      return json({ error: e.message || "Authentication failed" }, 401);
    }
  }
  if (path.startsWith("/api/")) {
    const session = await authenticate(request, env);
    if (!session) return json({ error: "Unauthorized" }, 401);
    if (request.method === "GET" && path === "/api/me") {
      const user = await env.DB.prepare(
        "SELECT id, email, name, created_at FROM users WHERE id=? AND deleted_at IS NULL"
      ).bind(session.sub).first();
      if (!user) return json({ error: "Account not found" }, 404);
      const subscription = await env.DB.prepare(
        "SELECT status, plan, trial_started_at, trial_ends_at, current_period_end FROM subscriptions WHERE user_id=?"
      ).bind(session.sub).first();
      return json({ user, subscription });
    }
    if (request.method === "GET" && path === "/api/data") {
      const row = await env.DB.prepare(
        "SELECT data_json, version, updated_at FROM finance_data WHERE user_id=?"
      ).bind(session.sub).first();
      return json({ data: JSON.parse(row?.data_json || "{}"), version: row?.version || 1, updatedAt: row?.updated_at || null });
    }
    if (request.method === "PUT" && path === "/api/data") {
      let body;
      try { body = await readJson(request); } catch (e) { return json({ error: e.message || "Invalid JSON" }, 400); }
      if (!body.data || typeof body.data !== "object" || Array.isArray(body.data)) return json({ error: "data must be a JSON object" }, 400);
      if (!Number.isInteger(body.version) || body.version < 1) return json({ error: "Current version is required" }, 400);
      const now = new Date().toISOString();
      const result = await env.DB.prepare(
        "UPDATE finance_data SET data_json=?, version=version+1, updated_at=? WHERE user_id=? AND version=?"
      ).bind(JSON.stringify(body.data), now, session.sub, body.version).run();
      if (!result.meta?.changes) {
        const current = await env.DB.prepare("SELECT version FROM finance_data WHERE user_id=?").bind(session.sub).first();
        return json({ error: "Version conflict", currentVersion: current?.version || null }, 409);
      }
      return json({ ok: true, version: body.version + 1, updatedAt: now });
    }
  }
  return json({ error: "Not found" }, 404);
}
export default {
  async fetch(request, env) {
    const origin = allowedOrigin(request, env);
    if (origin === false) return json({ error: "Origin not allowed" }, 403);
    const cors = corsHeaders(origin);
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
    try {
      const response = await handle(request, env);
      const headers = new Headers(response.headers);
      for (const [key, value] of Object.entries(cors)) headers.set(key, value);
      return new Response(response.body, { status: response.status, headers });
    } catch (error) {
      console.error("API error", error);
      return json({ error: "Internal server error" }, 500, cors);
    }
  }
};
