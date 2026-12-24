// FramePlay contas: subconjunto compatível da API api.strem.io (POST /api/<método>, corpo {type, authKey, ...}, resposta {result} ou {error:{message,code}}).
// Os clientes só trocam o endereço base. Cloudflare Worker + D1 (binding DB). Segredo: ALLOWED_EMAILS (lista separada por vírgulas; registo fechado por omissão).
// Quem é convidado pelo dono (tabela admins) não tem e-mail nem palavra-passe: o código de convite é a chave da conta (codeLogin).
// Variável opcional: EXTRA_ORIGINS (origens extra para CORS, separadas por vírgulas). Nada daqui regista emails, palavras-passe, authKeys, códigos de convite nem addons.

const ORIGINS = ['https://gabrielxyz404.github.io'];
const ITER = 100000;                 // máximo que o WebCrypto do Workers aceita no PBKDF2
const FAIL_EMAIL = 5, FAIL_IP = 20, WINDOW_MS = 15 * 60 * 1000;
const MAX_BODY = 8 * 1024 * 1024, MAX_CHANGES = 5000, MAX_ADDONS = 300, CHUNK = 40;
const COLLECTIONS = new Set(['libraryItem']);
// convites: 12 letras/números sem os ambíguos (0 O 1 I) = 60 bits. O primeiro uso (até 30 dias) cria a conta; depois o mesmo código entra nela.
const INVITE_ABC = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ', INVITE_LEN = 12, INVITE_HINT = 2, INVITE_TTL = 30 * 24 * 3600 * 1000, MAX_INVITES = 20, INVITE_NOTE = 40;
const FAIL_CODE_ALL = 300;   // códigos errados de todos os IPs juntos, na mesma janela: trava tentativas em massa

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

// dono = quem está na tabela admins. Sem a tabela (schema ainda por aplicar) ninguém é dono e o resto continua a funcionar
async function isAdmin(env, userId) {
  try { return !!(await env.DB.prepare('SELECT 1 AS x FROM admins WHERE user_id = ?').bind(userId).first()); } catch (e) { return false; }
}
// o campo admin só aparece para o dono (as outras contas recebem o mesmo de sempre).
// Contas por código: a coluna email guarda um valor interno sem «@» (nunca é um e-mail nem serve para login); para fora vai vazio, com o nome que o dono lhe deu.
async function userFull(env, u) {
  if (!u.email.includes('@')) {
    const i = await env.DB.prepare('SELECT note, ver FROM invites WHERE user_id = ?').bind(u.id).first();
    return { ...userOut({ ...u, email: '' }), name: i ? i.note : '', guest: true, codeVer: i ? i.ver : 0 };
  }
  return (await isAdmin(env, u.id)) ? { ...userOut(u), admin: true } : userOut(u);
}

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
  return { authKey: await newSession(env, u.id), user: await userFull(env, u) };
}

async function register(env, body, ip) {
  const email = normEmail(body.email), pass = typeof body.password === 'string' ? body.password : '';
  const allowed = String(env.ALLOWED_EMAILS || '').split(',').map(normEmail).filter(Boolean);
  const ki = 'i:' + ip;
  await tooMany(env, [[ki, FAIL_IP]]);
  if (!email || !allowed.includes(email)) { await fail(env, [ki]); throw new ApiError('Registration is closed', 3); }
  if (pass.length < 8 || pass.length > 200) throw new ApiError('Password must have 8 to 200 characters', 4);
  if (await env.DB.prepare('SELECT 1 AS x FROM users WHERE email = ?').bind(email).first()) throw new ApiError('Account already exists', 5);
  const id = hex(rand(12)), t = iso();
  await env.DB.prepare('INSERT INTO users (id, email, pass, created) VALUES (?, ?, ?, ?)').bind(id, email, await hashPass(pass), t).run();
  return { authKey: await newSession(env, id), user: userOut({ id, email, created: t }) };
}

// ---------- convites (contas por código) ----------
const cleanCode = (v) => String(typeof v === 'string' ? v : '').toUpperCase().replace(/[\s\p{Pd}]+/gu, '');   // espaços, hífenes (e travessões) e maiúsculas não contam
// por usar e ainda válido: não cancelado nem bloqueado, dentro do prazo e criado por alguém que ainda é dono
const INVITE_NEW = 'user_id IS NULL AND cancelled IS NULL AND blocked IS NULL AND expires > ? AND created_by IN (SELECT a.user_id FROM admins a JOIN users o ON o.id = a.user_id)';
const newCode = () => [...rand(INVITE_LEN)].map((x) => INVITE_ABC[x & 31]).join('');
const showCode = (code) => code.match(/.{4}/g).join('-');

// a 1.ª vez cria a conta; depois entra nela, noutros aparelhos e sem prazo. A mesma resposta para errado, cancelado, expirado e bloqueado.
async function codeLogin(env, body, ip) {
  const keys = [['i:' + ip, FAIL_IP], ['g:code', FAIL_CODE_ALL]];
  await tooMany(env, keys);
  const bad = async () => { await fail(env, keys.map((k) => k[0])); return new ApiError('Invalid invite code', 13); };
  const code = cleanCode(body.code);
  if (code.length !== INVITE_LEN) throw await bad();
  const hash = await sha256hex(code), now = Date.now();
  if (!(await env.DB.prepare(`SELECT 1 AS x FROM invites WHERE hash = ? AND cancelled IS NULL AND blocked IS NULL AND (user_id IS NOT NULL OR (${INVITE_NEW}))`).bind(hash, now).first())) throw await bad();
  const id = hex(rand(12)), t = new Date(now).toISOString(), key = hex(rand(32)), keyHash = await sha256hex(key);
  // uma só transação. Dois primeiros usos ao mesmo tempo: o segundo já encontra a conta ligada, não cria outra e entra na mesma.
  // A sessão só nasce se o código continuar a servir nesse instante (um bloqueio a meio não deixa entrar).
  await env.DB.batch([
    env.DB.prepare(`INSERT INTO users (id, email, pass, created) SELECT ?, ?, '!', ? WHERE EXISTS (SELECT 1 FROM invites WHERE hash = ? AND ${INVITE_NEW})`).bind(id, 'convite:' + id, t, hash, now),
    env.DB.prepare('UPDATE invites SET user_id = ?, used = ? WHERE hash = ? AND user_id IS NULL AND EXISTS (SELECT 1 FROM users WHERE id = ?)').bind(id, now, hash, id),
    env.DB.prepare('INSERT INTO sessions (hash, user_id, created, last_used) SELECT ?, user_id, ?, ? FROM invites WHERE hash = ? AND user_id IS NOT NULL AND cancelled IS NULL AND blocked IS NULL').bind(keyHash, t, t, hash),
  ]);
  const u = await env.DB.prepare('SELECT u.id, u.email, u.created FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.hash = ?').bind(keyHash).first();
  if (!u) throw await bad();
  return { authKey: key, user: await userFull(env, u) };
}

async function owner(env, body) {
  const u = await authed(env, body);
  if (!(await isAdmin(env, u.id))) throw new ApiError('Not allowed', 403);
  return u;
}
const isoMs = (ms) => (ms ? new Date(ms).toISOString() : null);
function inviteOut(r, now) {
  const state = r.blocked ? 'blocked' : r.user_id ? 'inuse' : r.cancelled ? 'cancelled' : r.expires <= now ? 'expired' : 'active';
  return { id: r.id, hint: r.hint, note: r.note, state, created: isoMs(r.created), expires: isoMs(r.expires), used: isoMs(r.used), cancelled: isoMs(r.cancelled), blocked: isoMs(r.blocked) };
}
async function inviteCreate(env, u, body) {
  const now = Date.now(), id = hex(rand(6)), note = short(body.note, INVITE_NOTE), code = newCode();
  // o INSERT confirma o limite na própria instrução (dois pedidos em paralelo não passam dos 20 por usar)
  const r = await env.DB.prepare(`INSERT INTO invites (id, hash, hint, note, created_by, created, expires)
    SELECT ?, ?, ?, ?, ?, ?, ? WHERE (SELECT COUNT(*) FROM invites WHERE user_id IS NULL AND cancelled IS NULL AND expires > ?) < ${MAX_INVITES}`)
    .bind(id, await sha256hex(code), code.slice(0, INVITE_HINT), note, u.id, now, now + INVITE_TTL, now).run();
  if (!r.meta.changes) throw new ApiError('Invite limit reached', 15);
  // o código em claro só sai nesta resposta; a base guarda o hash
  return { id, code: showCode(code), note, expires: isoMs(now + INVITE_TTL) };
}
async function inviteList(env) {
  const now = Date.now();
  // as contas primeiro: nunca podem ficar de fora da lista (é por ela que se bloqueia)
  const rows = (await env.DB.prepare('SELECT id, hint, note, created, expires, used, cancelled, blocked, user_id FROM invites ORDER BY user_id IS NULL, created DESC, rowid DESC LIMIT 500').all()).results;
  return { invites: rows.map((r) => inviteOut(r, now)), max: MAX_INVITES };
}
const notFound = () => new ApiError('Invite not found', 16);
const inviteId = (body) => String(body.id || '');
async function inviteCancel(env, body) {
  const r = await env.DB.prepare('UPDATE invites SET cancelled = ? WHERE id = ? AND user_id IS NULL AND cancelled IS NULL').bind(Date.now(), inviteId(body)).run();
  if (!r.meta.changes) throw notFound();
  return { success: true };
}
async function inviteRename(env, body) {
  const note = short(body.note, INVITE_NOTE);
  const r = await env.DB.prepare('UPDATE invites SET note = ? WHERE id = ?').bind(note, inviteId(body)).run();
  if (!r.meta.changes) throw notFound();
  return { success: true, note };
}
// tira o acesso à conta de um convite: sessões e o que estava a tocar (os dados ficam)
const dropSessions = (env, id) => ['sessions', 'playing'].map((t) => env.DB.prepare(`DELETE FROM ${t} WHERE user_id IN (SELECT user_id FROM invites WHERE id = ?)`).bind(id));
// outro código para a MESMA conta (perdeu o código, ou voltar a dar acesso a uma bloqueada): o antigo deixa de servir
async function inviteRenew(env, body) {
  const id = inviteId(body), code = newCode();
  const up = env.DB.prepare('UPDATE invites SET hash = ?, hint = ?, blocked = NULL, ver = ver + 1 WHERE id = ? AND user_id IS NOT NULL').bind(await sha256hex(code), code.slice(0, INVITE_HINT), id);
  const res = await env.DB.batch(body.endSessions === true ? [up, ...dropSessions(env, id)] : [up]);
  if (!res[0].meta.changes) throw notFound();
  return { id, code: showCode(code) };
}
async function inviteBlock(env, body) {
  const id = inviteId(body);
  const res = await env.DB.batch([env.DB.prepare('UPDATE invites SET blocked = ? WHERE id = ? AND user_id IS NOT NULL AND blocked IS NULL').bind(Date.now(), id), ...dropSessions(env, id)]);
  if (!res[0].meta.changes) throw notFound();
  return { success: true };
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

// ---------- perfis ----------
const MAX_PROFILES = 5;
const APP_LANGS = new Set(['auto', 'pt', 'en', 'es', 'fr', 'de']), MEDIA_LANGS = new Set(['', 'pt', 'en', 'de', 'es', 'fr', 'it']);
const profOut = (r) => ({ id: r.id, name: r.name, avatar: r.avatar, appLang: r.app_lang, audioLang: r.audio_lang, subLang: r.sub_lang, created: r.created });
const PCOLS = 'id, name, avatar, app_lang, audio_lang, sub_lang, created';
async function profileList(env, u) { return (await env.DB.prepare(`SELECT ${PCOLS} FROM profiles WHERE user_id = ? ORDER BY pos, created`).bind(u.id).all()).results; }
function cleanName(v) {
  const n = typeof v === 'string' ? v.replace(/\s+/g, ' ').trim() : '';
  if (!n || [...n].length > 20) throw new ApiError('Invalid profile name', 9);
  return n;
}
function cleanAvatar(v) { if (typeof v !== 'string' || !/^a([1-9]|1[0-2])$/.test(v)) throw new ApiError('Invalid avatar', 9); return v; }
function cleanLang(v, set) { if (typeof v !== 'string' || !set.has(v)) throw new ApiError('Invalid language', 9); return v; }
async function profilesGet(env, u) { return { profiles: (await profileList(env, u)).map(profOut), max: MAX_PROFILES }; }
async function profileCreate(env, u, body) {
  const name = cleanName(body.name), avatar = cleanAvatar(body.avatar);
  const app = body.appLang === undefined ? 'auto' : cleanLang(body.appLang, APP_LANGS);
  const aud = body.audioLang === undefined ? '' : cleanLang(body.audioLang, MEDIA_LANGS);
  const sub = body.subLang === undefined ? 'pt' : cleanLang(body.subLang, MEDIA_LANGS);
  const have = await profileList(env, u);
  if (have.length >= MAX_PROFILES) throw new ApiError('Profile limit reached', 10);
  const id = hex(rand(6)), t = iso();
  // o INSERT confirma o limite na própria instrução (dois pedidos em paralelo não passam dos 5)
  await env.DB.prepare(`INSERT INTO profiles (user_id, id, name, avatar, app_lang, audio_lang, sub_lang, pos, created)
    SELECT ?, ?, ?, ?, ?, ?, ?, (SELECT COALESCE(MAX(pos) + 1, 0) FROM profiles WHERE user_id = ?), ? WHERE (SELECT COUNT(*) FROM profiles WHERE user_id = ?) < ${MAX_PROFILES}`).bind(u.id, id, name, avatar, app, aud, sub, u.id, t, u.id).run();
  const now = await env.DB.prepare(`SELECT ${PCOLS} FROM profiles WHERE user_id = ? AND id = ?`).bind(u.id, id).first();
  if (!now) throw new ApiError('Profile limit reached', 10);
  return profOut(now);
}
async function profileUpdate(env, u, body) {
  const cur = await env.DB.prepare(`SELECT ${PCOLS} FROM profiles WHERE user_id = ? AND id = ?`).bind(u.id, String(body.id || '')).first();
  if (!cur) throw new ApiError('Profile not found', 11);
  const n = {
    name: body.name === undefined ? cur.name : cleanName(body.name),
    avatar: body.avatar === undefined ? cur.avatar : cleanAvatar(body.avatar),
    app_lang: body.appLang === undefined ? cur.app_lang : cleanLang(body.appLang, APP_LANGS),
    audio_lang: body.audioLang === undefined ? cur.audio_lang : cleanLang(body.audioLang, MEDIA_LANGS),
    sub_lang: body.subLang === undefined ? cur.sub_lang : cleanLang(body.subLang, MEDIA_LANGS),
  };
  await env.DB.prepare('UPDATE profiles SET name = ?, avatar = ?, app_lang = ?, audio_lang = ?, sub_lang = ? WHERE user_id = ? AND id = ?').bind(n.name, n.avatar, n.app_lang, n.audio_lang, n.sub_lang, u.id, cur.id).run();
  return profOut({ ...cur, ...n });
}
async function profileDelete(env, u, body) {
  const id = String(body.id || '');
  if (!(await env.DB.prepare('SELECT 1 AS x FROM profiles WHERE user_id = ? AND id = ?').bind(u.id, id).first())) throw new ApiError('Profile not found', 11);
  await env.DB.batch([env.DB.prepare('DELETE FROM plibrary WHERE user_id = ? AND profile_id = ?').bind(u.id, id), env.DB.prepare('DELETE FROM profiles WHERE user_id = ? AND id = ?').bind(u.id, id)]);
  return { success: true };
}

// A biblioteca é por perfil quando o pedido traz profileId (tem de ser um perfil desta conta). Sem profileId (apps antigas) fica a tabela library de sempre.
async function scope(env, u, body) {
  if (body.profileId === undefined || body.profileId === null) return { t: 'library', w: 'user_id = ?', a: [u.id], cols: '', vals: [] };
  const id = typeof body.profileId === 'string' ? body.profileId : '';
  if (!id || !(await env.DB.prepare('SELECT 1 AS x FROM profiles WHERE user_id = ? AND id = ?').bind(u.id, id).first())) throw new ApiError('Profile not found', 11);
  return { t: 'plibrary', w: 'user_id = ? AND profile_id = ?', a: [u.id, id], cols: 'profile_id, ', vals: [id] };
}

async function datastoreGet(env, u, body) {
  coll(body);
  const sc = await scope(env, u, body);
  let rows;
  if (body.all) rows = (await env.DB.prepare(`SELECT data FROM ${sc.t} WHERE ${sc.w}`).bind(...sc.a).all()).results;
  else {
    const ids = Array.isArray(body.ids) ? body.ids.filter((x) => typeof x === 'string').slice(0, 500) : [];
    rows = [];
    for (let i = 0; i < ids.length; i += CHUNK) {
      const part = ids.slice(i, i + CHUNK);
      rows.push(...(await env.DB.prepare(`SELECT data FROM ${sc.t} WHERE ${sc.w} AND id IN (${part.map(() => '?').join(',')})`).bind(...sc.a, ...part).all()).results);
    }
  }
  return rows.map((r) => JSON.parse(r.data));
}
async function datastorePut(env, u, body) {
  coll(body);
  const ch = body.changes;
  if (!Array.isArray(ch) || ch.length > MAX_CHANGES) throw new ApiError('Invalid changes', 8);
  const sc = await scope(env, u, body), key = sc.t === 'plibrary' ? 'user_id, profile_id, id' : 'user_id, id';
  const sql = `INSERT INTO ${sc.t} (user_id, ${sc.cols}id, type, name, poster, mtime, removed, data) VALUES (?, ${sc.vals.map(() => '?, ').join('')}?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT(${key}) DO UPDATE SET type = excluded.type, name = excluded.name, poster = excluded.poster, mtime = excluded.mtime, removed = excluded.removed, data = excluded.data
    WHERE excluded.mtime >= ${sc.t}.mtime`;   // a alteração mais recente ganha
  const t = iso(), st = [];
  for (const it of ch) {
    if (!it || typeof it !== 'object' || typeof it._id !== 'string' || !it._id || it._id.length > 200) throw new ApiError('Invalid item', 8);
    const mtime = typeof it._mtime === 'string' && it._mtime ? it._mtime : t;
    const obj = Object.assign({}, it, { _mtime: mtime });
    st.push(env.DB.prepare(sql).bind(u.id, ...sc.vals, it._id, String(it.type || ''), String(it.name || ''), String(it.poster || ''), mtime, it.removed ? 1 : 0, JSON.stringify(obj)));
  }
  for (let i = 0; i < st.length; i += CHUNK) await env.DB.batch(st.slice(i, i + CHUNK));
  return { success: true };
}
async function datastoreMeta(env, u, body) {
  coll(body);
  const sc = await scope(env, u, body);
  return (await env.DB.prepare(`SELECT id, mtime FROM ${sc.t} WHERE ${sc.w}`).bind(...sc.a).all()).results.map((r) => [r.id, r.mtime]);
}

// ---------- em uso (o Real-Debrid aceita 1 reprodução por conta, o TorBox 5): só informa, nunca para nada ----------
const PLAY_TTL = 180 * 1000, MAX_PLAYS = 20;
const PROVIDERS = new Set(['rd', 'tb']), DEVICES = new Set(['tv', 'phone', 'mac', 'web']);
const short = (v, n) => [...String(typeof v === 'string' ? v : '').replace(/\s+/g, ' ').trim()].slice(0, n).join('');
function cleanDevice(v) { if (typeof v !== 'string' || !/^[A-Za-z0-9_-]{8,40}$/.test(v)) throw new ApiError('Invalid device', 12); return v; }
async function playingStart(env, u, body) {
  if (!PROVIDERS.has(body.provider) || !DEVICES.has(body.device)) throw new ApiError('Invalid playback', 12);
  const dev = cleanDevice(body.deviceId), id = hex(rand(12)), now = Date.now();
  await env.DB.batch([
    // um aparelho toca uma coisa de cada vez: a reprodução anterior dele sai, e as que expiraram também
    env.DB.prepare('DELETE FROM playing WHERE user_id = ? AND (device_id = ? OR beat < ?)').bind(u.id, dev, now - PLAY_TTL),
    env.DB.prepare('INSERT INTO playing (user_id, play_id, provider, profile_id, profile_name, device, device_id, title, beat) SELECT ?, ?, ?, ?, ?, ?, ?, ?, ? WHERE (SELECT COUNT(*) FROM playing WHERE user_id = ?) < ' + MAX_PLAYS)
      .bind(u.id, id, body.provider, short(body.profileId, 24), short(body.profileName, 20), body.device, dev, short(body.title, 200), now, u.id),
  ]);
  return { playId: id, ttl: PLAY_TTL / 1000 };
}
// ok=false: a reprodução já expirou (aparelho suspenso) e o cliente volta a fazer playingStart
async function playingBeat(env, u, body) {
  const id = String(body.playId || ''), now = Date.now();
  if (!(await env.DB.prepare('SELECT 1 AS x FROM playing WHERE user_id = ? AND play_id = ? AND beat >= ?').bind(u.id, id, now - PLAY_TTL).first())) return { ok: false };
  await env.DB.prepare('UPDATE playing SET beat = ? WHERE user_id = ? AND play_id = ?').bind(now, u.id, id).run();
  return { ok: true };
}
async function playingStop(env, u, body) {
  await env.DB.prepare('DELETE FROM playing WHERE user_id = ? AND play_id = ?').bind(u.id, String(body.playId || '')).run();
  return { success: true };
}
// o que está a tocar na conta, menos no aparelho que pergunta
async function playingList(env, u, body) {
  const dev = typeof body.deviceId === 'string' ? body.deviceId : '';
  const rows = (await env.DB.prepare('SELECT provider, profile_id, profile_name, device, title FROM playing WHERE user_id = ? AND device_id <> ? AND beat >= ? ORDER BY beat DESC').bind(u.id, dev, Date.now() - PLAY_TTL).all()).results;
  return { playing: rows.map((r) => ({ provider: r.provider, profileId: r.profile_id, profileName: r.profile_name, device: r.device, title: r.title })) };
}

// ---------- legendas traduzidas (o telemóvel, o Mac ou o PC traduz; os outros aparelhos da conta, como a TV, vão buscá-la) ----------
const MAX_SRT = 400000, MAX_SUBS = 500;
function subKey(body) {
  if (typeof body.title !== 'string' || !/^[A-Za-z0-9_-]{1,40}(:\d{1,4}){0,2}$/.test(body.title)) throw new ApiError('Invalid title', 17);
  if (!body.lang) throw new ApiError('Invalid language', 9);
  return [body.title, cleanLang(body.lang, MEDIA_LANGS)];
}
async function subtitlePut(env, u, body) {
  const [title, lang] = subKey(body), srt = body.srt, now = Date.now();
  if (typeof srt !== 'string' || srt.length > MAX_SRT || !/\d\d:\d\d:\d\d,\d{3} --> \d\d:\d\d:\d\d,\d{3}/.test(srt)) throw new ApiError('Invalid subtitle', 17);
  await env.DB.batch([
    env.DB.prepare('INSERT INTO subtitles (user_id, title, lang, file, srt, updated) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(user_id, title, lang) DO UPDATE SET file = excluded.file, srt = excluded.srt, updated = excluded.updated')
      .bind(u.id, title, lang, short(body.file, 200), srt, now),
    // as mais antigas saem quando a conta passa do limite
    env.DB.prepare(`DELETE FROM subtitles WHERE user_id = ? AND rowid NOT IN (SELECT rowid FROM subtitles WHERE user_id = ? ORDER BY updated DESC LIMIT ${MAX_SUBS})`).bind(u.id, u.id),
  ]);
  return { success: true };
}
// srt null = esta conta ainda não tem tradução deste título
async function subtitleGet(env, u, body) {
  const r = await env.DB.prepare('SELECT srt, file FROM subtitles WHERE user_id = ? AND title = ? AND lang = ?').bind(u.id, ...subKey(body)).first();
  return r ? { srt: r.srt, file: r.file } : { srt: null };
}

const METHODS = {
  subtitlePut: async (env, b) => subtitlePut(env, await authed(env, b), b),
  subtitleGet: async (env, b) => subtitleGet(env, await authed(env, b), b),
  login: (env, b, ip) => login(env, b, ip),
  register: (env, b, ip) => register(env, b, ip),
  codeLogin: (env, b, ip) => codeLogin(env, b, ip),
  logout: (env, b) => logout(env, b),
  getUser: async (env, b) => userFull(env, await authed(env, b)),
  inviteCreate: async (env, b) => inviteCreate(env, await owner(env, b), b),
  inviteList: async (env, b) => { await owner(env, b); return inviteList(env); },
  inviteCancel: async (env, b) => { await owner(env, b); return inviteCancel(env, b); },
  inviteRename: async (env, b) => { await owner(env, b); return inviteRename(env, b); },
  inviteRenew: async (env, b) => { await owner(env, b); return inviteRenew(env, b); },
  inviteBlock: async (env, b) => { await owner(env, b); return inviteBlock(env, b); },
  addonCollectionGet: async (env, b) => addonCollectionGet(env, await authed(env, b)),
  addonCollectionSet: async (env, b) => addonCollectionSet(env, await authed(env, b), b),
  datastoreGet: async (env, b) => datastoreGet(env, await authed(env, b), b),
  datastorePut: async (env, b) => datastorePut(env, await authed(env, b), b),
  datastoreMeta: async (env, b) => datastoreMeta(env, await authed(env, b), b),
  profilesGet: async (env, b) => profilesGet(env, await authed(env, b)),
  profileCreate: async (env, b) => profileCreate(env, await authed(env, b), b),
  profileUpdate: async (env, b) => profileUpdate(env, await authed(env, b), b),
  profileDelete: async (env, b) => profileDelete(env, await authed(env, b), b),
  playingStart: async (env, b) => playingStart(env, await authed(env, b), b),
  playingBeat: async (env, b) => playingBeat(env, await authed(env, b), b),
  playingStop: async (env, b) => playingStop(env, await authed(env, b), b),
  playingList: async (env, b) => playingList(env, await authed(env, b), b),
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
