// FramePlay contas: subconjunto compatível da API api.strem.io (POST /api/<método>, corpo {type, authKey, ...}, resposta {result} ou {error:{message,code}}).
// Os clientes só trocam o endereço base. Cloudflare Worker + D1 (binding DB). Segredo: ALLOWED_EMAILS (lista separada por vírgulas; registo fechado por omissão).
// Variável opcional: EXTRA_ORIGINS (origens extra para CORS, separadas por vírgulas). Nada daqui regista emails, palavras-passe, authKeys nem addons.

const ORIGINS = ['https://gabrielxyz404.github.io'];
const ITER = 100000;                 // máximo que o WebCrypto do Workers aceita no PBKDF2
const FAIL_EMAIL = 5, FAIL_IP = 20, WINDOW_MS = 15 * 60 * 1000;
const MAX_BODY = 8 * 1024 * 1024, MAX_CHANGES = 5000, MAX_ADDONS = 300, CHUNK = 40;
const COLLECTIONS = new Set(['libraryItem']);

const enc = new TextEncoder();
const iso = () => new Date().toISOString();
const b64 = (u8) => btoa(String.fromCharCode(...u8));
const unb64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const hex = (u8) => [...u8].map((x) => x.toString(16).padStart(2, '0')).join('');
const rand = (n) => crypto.getRandomValues(new Uint8Array(n));

class ApiError extends Error { constructor(message, code) { super(message); this.code = code; } }

async function sha256hex(s) { return hex(new Uint8Array(await crypto.subtle.digest('SHA-256', enc.encode(s)))); }
async function pbkdf2(password, salt, iter) {
  const k = await crypto.subtle.importKey('raw', enc.encode(password), 'PBKDF2', false, ['deriveBits']);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: 'PBKDF2', hash: 'SHA-256', salt, iterations: iter }, k, 256));
}
function same(a, b) { if (a.length !== b.length) return false; let d = 0; for (let i = 0; i < a.length; i++) d |= a[i] ^ b[i]; return d === 0; }
async function hashPass(password) { const salt = rand(16); return `pbkdf2$${ITER}$${b64(salt)}$${b64(await pbkdf2(password, salt, ITER))}`; }
async function checkPass(password, stored) {
  const p = String(stored || '').split('$');
  if (p.length !== 4 || p[0] !== 'pbkdf2') { await pbkdf2(password, rand(16), ITER); return false; }
  return same(await pbkdf2(password, unb64(p[2]), parseInt(p[1], 10)), unb64(p[3]));
}

function corsHeaders(origin) {
  return { 'Access-Control-Allow-Origin': origin, 'Access-Control-Allow-Methods': 'POST, OPTIONS', 'Access-Control-Allow-Headers': 'Content-Type', 'Access-Control-Max-Age': '86400', Vary: 'Origin' };
}
function allowedOrigin(env, origin) {
  if (!origin) return true;   // apps nativas (Java/Swift) não mandam Origin
  return ORIGINS.concat(String(env.EXTRA_ORIGINS || '').split(',').map((s) => s.trim()).filter(Boolean)).includes(origin);
}
function reply(body, origin, status = 200) {
  const h = { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' };
  if (origin) Object.assign(h, corsHeaders(origin));
  return new Response(JSON.stringify(body), { status, headers: h });
}

// ---------- utilizadores e sessões ----------
const normEmail = (e) => String(e || '').trim().toLowerCase();
const userOut = (u) => ({ _id: u.id, email: u.email, fbId: null, avatar: null, gender: null, anonymous: false, dateRegistered: u.created, lastModified: u.created, premium_expire: null });

async function newSession(env, userId) {
  const key = hex(rand(32)), t = iso();
  await env.DB.prepare('INSERT INTO sessions (hash, user_id, created, last_used) VALUES (?, ?, ?, ?)').bind(await sha256hex(key), userId, t, t).run();
  return key;
}
async function authed(env, body) {
  const k = body.authKey;
  if (typeof k !== 'string' || !/^[0-9a-f]{64}$/.test(k)) throw new ApiError('Session does not exist', 1);
  const h = await sha256hex(k);
  const u = await env.DB.prepare('SELECT u.id, u.email, u.created FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.hash = ?').bind(h).first();
  if (!u) throw new ApiError('Session does not exist', 1);
  return u;
}

async function tooMany(env, keys) {
  const since = Date.now() - WINDOW_MS;
  for (const [k, max] of keys) {
    const r = await env.DB.prepare('SELECT COUNT(*) AS n FROM login_attempts WHERE k = ? AND ts > ?').bind(k, since).first();
    if (r && r.n >= max) throw new ApiError('Too many attempts, try again later', 429);
  }
}
async function fail(env, keys) {
  const t = Date.now();
  await env.DB.batch(keys.map((k) => env.DB.prepare('INSERT INTO login_attempts (k, ts) VALUES (?, ?)').bind(k, t)));
  await env.DB.prepare('DELETE FROM login_attempts WHERE ts < ?').bind(t - WINDOW_MS).run();
}

// ---------- métodos ----------
async function login(env, body, ip) {
  const email = normEmail(body.email), pass = typeof body.password === 'string' ? body.password : '';
  if (!email || !pass) throw new ApiError('Invalid user or password', 2);
  const ke = 'e:' + email, ki = 'i:' + ip;
  await tooMany(env, [[ke, FAIL_EMAIL], [ki, FAIL_IP]]);
  const u = await env.DB.prepare('SELECT id, email, pass, created FROM users WHERE email = ?').bind(email).first();
  const ok = await checkPass(pass, u && u.pass);
  if (!u || !ok) { await fail(env, [ke, ki]); throw new ApiError('Invalid user or password', 2); }
  await env.DB.prepare('DELETE FROM login_attempts WHERE k = ?').bind(ke).run();
  return { authKey: await newSession(env, u.id), user: userOut(u) };
}

// confirma que quem regista é o dono do e-mail: a authKey do Stremio tem de pertencer a esse e-mail (nunca é guardada nem registada)
async function stremioEmail(authKey) {
  let r;
  try {
    r = await fetch('https://api.strem.io/api/getUser', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ type: 'GetUser', authKey }), signal: AbortSignal.timeout(8000) });
  } catch (e) { throw new ApiError('Try again later', 503); }
  if (r.status >= 500) throw new ApiError('Try again later', 503);
  let j = null; try { j = await r.json(); } catch (e) { /* resposta inválida */ }
  if (!j) throw new ApiError('Try again later', 503);
  return j.result && typeof j.result.email === 'string' ? normEmail(j.result.email) : '';
}

async function register(env, body, ip) {
  const email = normEmail(body.email), pass = typeof body.password === 'string' ? body.password : '';
  const allowed = String(env.ALLOWED_EMAILS || '').split(',').map(normEmail).filter(Boolean);
  const ki = 'i:' + ip;
  await tooMany(env, [[ki, FAIL_IP]]);
  if (!email || !allowed.includes(email)) { await fail(env, [ki]); throw new ApiError('Registration is closed', 3); }
  const sk = typeof body.stremioAuthKey === 'string' ? body.stremioAuthKey : '';
  if (!sk || sk.length > 200 || await stremioEmail(sk) !== email) { await fail(env, [ki]); throw new ApiError('Registration is closed', 3); }
  if (pass.length < 8 || pass.length > 200) throw new ApiError('Password must have 8 to 200 characters', 4);
  if (await env.DB.prepare('SELECT 1 AS x FROM users WHERE email = ?').bind(email).first()) throw new ApiError('Account already exists', 5);
  const id = hex(rand(12)), t = iso();
  await env.DB.prepare('INSERT INTO users (id, email, pass, created) VALUES (?, ?, ?, ?)').bind(id, email, await hashPass(pass), t).run();
  return { authKey: await newSession(env, id), user: userOut({ id, email, created: t }) };
}

async function logout(env, body) {
  await authed(env, body);
  await env.DB.prepare('DELETE FROM sessions WHERE hash = ?').bind(await sha256hex(body.authKey)).run();
  return { success: true };
}

async function addonCollectionGet(env, u) {
  const r = await env.DB.prepare('SELECT json, modified FROM addons WHERE user_id = ?').bind(u.id).first();
  return r ? { addons: JSON.parse(r.json), lastModified: r.modified } : { addons: [], lastModified: u.created };
}
async function addonCollectionSet(env, u, body) {
  if (!Array.isArray(body.addons) || body.addons.length > MAX_ADDONS) throw new ApiError('Invalid addons', 6);
  const json = JSON.stringify(body.addons);
  if (json.length > 2 * 1024 * 1024) throw new ApiError('Addons too large', 6);
  await env.DB.prepare('INSERT INTO addons (user_id, json, modified) VALUES (?, ?, ?) ON CONFLICT(user_id) DO UPDATE SET json = excluded.json, modified = excluded.modified').bind(u.id, json, iso()).run();
  return { success: true };
}

function coll(body) { if (!COLLECTIONS.has(body.collection)) throw new ApiError('Unknown collection', 7); }

async function datastoreGet(env, u, body) {
  coll(body);
  let rows;
  if (body.all) rows = (await env.DB.prepare('SELECT data FROM library WHERE user_id = ?').bind(u.id).all()).results;
  else {
    const ids = Array.isArray(body.ids) ? body.ids.filter((x) => typeof x === 'string').slice(0, 500) : [];
    rows = [];
    for (let i = 0; i < ids.length; i += CHUNK) {
      const part = ids.slice(i, i + CHUNK);
      rows.push(...(await env.DB.prepare(`SELECT data FROM library WHERE user_id = ? AND id IN (${part.map(() => '?').join(',')})`).bind(u.id, ...part).all()).results);
    }
  }
  return rows.map((r) => JSON.parse(r.data));
}
async function datastorePut(env, u, body) {
  coll(body);
  const ch = body.changes;
  if (!Array.isArray(ch) || ch.length > MAX_CHANGES) throw new ApiError('Invalid changes', 8);
  const sql = `INSERT INTO library (user_id, id, type, name, poster, mtime, removed, data) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT(user_id, id) DO UPDATE SET type = excluded.type, name = excluded.name, poster = excluded.poster, mtime = excluded.mtime, removed = excluded.removed, data = excluded.data
    WHERE excluded.mtime >= library.mtime`;   // a alteração mais recente ganha
  const t = iso(), st = [];
  for (const it of ch) {
    if (!it || typeof it !== 'object' || typeof it._id !== 'string' || !it._id || it._id.length > 200) throw new ApiError('Invalid item', 8);
    const mtime = typeof it._mtime === 'string' && it._mtime ? it._mtime : t;
    const obj = Object.assign({}, it, { _mtime: mtime });
    st.push(env.DB.prepare(sql).bind(u.id, it._id, String(it.type || ''), String(it.name || ''), String(it.poster || ''), mtime, it.removed ? 1 : 0, JSON.stringify(obj)));
  }
  for (let i = 0; i < st.length; i += CHUNK) await env.DB.batch(st.slice(i, i + CHUNK));
  return { success: true };
}
async function datastoreMeta(env, u, body) {
  coll(body);
  return (await env.DB.prepare('SELECT id, mtime FROM library WHERE user_id = ?').bind(u.id).all()).results.map((r) => [r.id, r.mtime]);
}

const METHODS = {
  login: (env, b, ip) => login(env, b, ip),
  register: (env, b, ip) => register(env, b, ip),
  logout: (env, b) => logout(env, b),
  getUser: async (env, b) => userOut(await authed(env, b)),
  addonCollectionGet: async (env, b) => addonCollectionGet(env, await authed(env, b)),
  addonCollectionSet: async (env, b) => addonCollectionSet(env, await authed(env, b), b),
  datastoreGet: async (env, b) => datastoreGet(env, await authed(env, b), b),
  datastorePut: async (env, b) => datastorePut(env, await authed(env, b), b),
  datastoreMeta: async (env, b) => datastoreMeta(env, await authed(env, b), b),
};

export default {
  async fetch(req, env) {
    const origin = req.headers.get('Origin') || '';
    if (!allowedOrigin(env, origin)) return new Response('{"error":{"message":"Origin not allowed","code":403}}', { status: 403, headers: { 'Content-Type': 'application/json' } });
    const o = origin || null;
    if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: o ? corsHeaders(o) : {} });
    const m = /^\/api\/([A-Za-z]+)$/.exec(new URL(req.url).pathname);
    if (req.method !== 'POST' || !m) return reply({ error: { message: 'Not found', code: 404 } }, o, 404);
    const fn = Object.prototype.hasOwnProperty.call(METHODS, m[1]) ? METHODS[m[1]] : null;
    if (!fn) return reply({ error: { message: 'Method not supported', code: 404 } }, o);
    try {
      const raw = await req.text();
      if (raw.length > MAX_BODY) throw new ApiError('Request too large', 413);
      let body; try { body = JSON.parse(raw); } catch (e) { throw new ApiError('Invalid JSON', 400); }
      if (!body || typeof body !== 'object' || Array.isArray(body)) throw new ApiError('Invalid request', 400);
      const ip = req.headers.get('CF-Connecting-IP') || 'local';
      return reply({ result: await fn(env, body, ip) }, o);
    } catch (e) {
      if (e instanceof ApiError) return reply({ error: { message: e.message, code: e.code } }, o);
      return reply({ error: { message: 'Internal error', code: 500 } }, o, 500);   // sem detalhes nem registo de dados
    }
  },
};
