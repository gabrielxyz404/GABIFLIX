// node --test cloudflare/contas/   (D1 falso com node:sqlite)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import worker from './worker.js';

function fakeD1() {
  const db = new DatabaseSync(':memory:');
  db.exec('PRAGMA foreign_keys = ON');
  db.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
  const stmt = (sql, args = []) => ({
    bind: (...a) => stmt(sql, a),
    first: async () => db.prepare(sql).get(...args) ?? null,
    all: async () => ({ results: db.prepare(sql).all(...args) }),
    run: async () => { db.prepare(sql).run(...args); return { success: true }; },
  });
  return {
    prepare: (sql) => stmt(sql),
    batch: async (list) => { db.exec('BEGIN'); try { for (const s of list) await s.run(); db.exec('COMMIT'); } catch (e) { db.exec('ROLLBACK'); throw e; } return []; },
    raw: db,
  };
}
const A = 'a@exemplo.pt', B = 'b@exemplo.pt';
function mk() { return { DB: fakeD1(), ALLOWED_EMAILS: `${A}, ${B.toUpperCase()}` }; }
async function call(env, method, body, headers = {}) {
  const r = await worker.fetch(new Request('https://x.test/api/' + method, { method: 'POST', headers: { 'Content-Type': 'application/json', 'CF-Connecting-IP': '1.1.1.1', ...headers }, body: JSON.stringify(body) }), env);
  return { status: r.status, headers: r.headers, ...(await r.json()) };
}
// Stremio falso: authKey 'sx-<email>' pertence a esse e-mail
let sxMode = 'ok';
globalThis.fetch = async (url, init) => {
  assert.equal(String(url), 'https://api.strem.io/api/getUser');
  if (sxMode === 'down') throw new Error('rede');
  const k = JSON.parse(init.body).authKey;
  return new Response(JSON.stringify({ result: { email: String(k).replace(/^sx-/, '') } }), { status: 200 });
};
async function reg(env, email, password = 'palavra-passe-1') { const r = await call(env, 'register', { type: 'Register', email, password, stremioAuthKey: 'sx-' + email }); assert.ok(r.result, JSON.stringify(r)); return r.result.authKey; }
const item = (id, extra = {}) => ({ _id: id, type: 'movie', name: 'T ' + id, poster: 'p', removed: false, temp: false, _mtime: '2026-12-01T10:00:00.000Z', state: { timeOffset: 0, duration: 0, video_id: null, watched: null, timesWatched: 0, flaggedWatched: 0 }, ...extra });

test('registo fechado: email fora da lista não cria conta', async () => {
  const env = mk();
  const r = await call(env, 'register', { email: 'intruso@x.pt', password: 'palavra-passe-1' });
  assert.equal(r.error.code, 3);
  assert.equal((await call(env, 'register', { email: 'intruso@x.pt', password: 'palavra-passe-1', stremioAuthKey: 'sx-intruso@x.pt' })).error.code, 3);
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM users').get().n, 0);
  assert.ok(await reg(env, A));
  assert.ok(await reg(env, 'B@Exemplo.pt'));   // maiúsculas na lista e no pedido
  assert.equal((await call(env, 'register', { email: A, password: 'palavra-passe-1', stremioAuthKey: 'sx-' + A })).error.code, 5);
  assert.equal((await call(env, 'register', { email: 'x@x.pt', password: 'curta' })).error.code, 3);
});

test('registo exige a authKey do Stremio do próprio e-mail', async () => {
  const env = mk();
  const p = { email: A, password: 'palavra-passe-1' };
  assert.equal((await call(env, 'register', p)).error.code, 3);                                            // sem stremioAuthKey
  assert.equal((await call(env, 'register', { ...p, stremioAuthKey: 'sx-' + B })).error.code, 3);          // e-mail diferente
  sxMode = 'down';
  try { assert.equal((await call(env, 'register', { ...p, stremioAuthKey: 'sx-' + A })).error.code, 503); } finally { sxMode = 'ok'; }
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM users').get().n, 0);
  assert.ok((await call(env, 'register', { ...p, stremioAuthKey: 'sx-' + A.toUpperCase() })).result.authKey);   // igual → cria
});

test('palavra-passe: PBKDF2 com sal; authKey só em hash', async () => {
  const env = mk(); const key = await reg(env, A);
  const u = env.DB.raw.prepare('SELECT pass FROM users').get();
  assert.match(u.pass, /^pbkdf2\$100000\$/);
  assert.ok(!u.pass.includes('palavra-passe-1'));
  const s = env.DB.raw.prepare('SELECT hash FROM sessions').get();
  assert.notEqual(s.hash, key); assert.match(key, /^[0-9a-f]{64}$/); assert.equal(s.hash.length, 64);
});

test('login certo e errado', async () => {
  const env = mk(); await reg(env, A);
  const ok = await call(env, 'login', { type: 'Login', email: ' A@exemplo.pt ', password: 'palavra-passe-1', facebook: false });
  assert.match(ok.result.authKey, /^[0-9a-f]{64}$/); assert.equal(ok.result.user.email, A); assert.ok(ok.result.user._id);
  const bad = await call(env, 'login', { email: A, password: 'errada' });
  assert.equal(bad.error.code, 2); assert.match(bad.error.message, /password/i);
  assert.equal((await call(env, 'login', { email: 'nao@existe.pt', password: 'x' })).error.code, 2);
  const g = await call(env, 'getUser', { authKey: ok.result.authKey });
  assert.equal(g.result._id, ok.result.user._id);
});

test('authKey inválida ou terminada', async () => {
  const env = mk(); const key = await reg(env, A);
  for (const m of ['getUser', 'addonCollectionGet', 'datastoreMeta']) {
    for (const k of [undefined, '', 'abc', 'f'.repeat(64)]) {
      const r = await call(env, m, { authKey: k, collection: 'libraryItem' });
      assert.equal(r.error.code, 1); assert.match(r.error.message, /session/i);
    }
  }
  assert.deepEqual((await call(env, 'logout', { authKey: key })).result, { success: true });
  assert.equal((await call(env, 'getUser', { authKey: key })).error.code, 1);
});

test('addonCollectionSet -> Get', async () => {
  const env = mk(); const key = await reg(env, A);
  assert.deepEqual((await call(env, 'addonCollectionGet', { authKey: key, update: true })).result.addons, []);
  const addons = [{ transportUrl: 'https://a.test/CHAVE/manifest.json', transportName: 'http', manifest: { id: 'a', name: 'A', resources: ['stream'] }, flags: { protected: false } }];
  assert.deepEqual((await call(env, 'addonCollectionSet', { authKey: key, type: 'AddonCollectionSet', addons })).result, { success: true });
  const g = await call(env, 'addonCollectionGet', { authKey: key, type: 'AddonCollectionGet', update: true });
  assert.deepEqual(g.result.addons, addons); assert.ok(g.result.lastModified);
  assert.equal((await call(env, 'addonCollectionSet', { authKey: key, addons: 'x' })).error.code, 6);
});

test('datastorePut -> Get (all, ids, changes) e Meta', async () => {
  const env = mk(); const key = await reg(env, A);
  const a = item('tt1'), b = item('tt2', { removed: true, state: { timeOffset: 1234, duration: 5000, video_id: 'tt2:1:2', watched: 'tt2:1:1:2:eJxjYAAAAAIAAQ==', timesWatched: 1, flaggedWatched: 1 } });
  assert.deepEqual((await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [a, b] })).result, { success: true });
  const all = (await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', ids: [], all: true })).result;
  assert.equal(all.length, 2);
  assert.deepEqual(all.find((x) => x._id === 'tt2'), b);   // objeto tal e qual (incluindo removed e state)
  const one = (await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', ids: ['tt1'], all: false })).result;
  assert.deepEqual(one, [a]);
  assert.deepEqual((await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', ids: ['nada'], all: false })).result, []);
  // mais recente ganha; mais antigo é ignorado
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [item('tt1', { name: 'Novo', _mtime: '2026-12-02T10:00:00.000Z' })] });
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [item('tt1', { name: 'Velho', _mtime: '2026-11-01T10:00:00.000Z' })] });
  const m = (await call(env, 'datastoreMeta', { authKey: key, collection: 'libraryItem' })).result;
  assert.deepEqual(m.sort(), [['tt1', '2026-12-02T10:00:00.000Z'], ['tt2', '2026-12-01T10:00:00.000Z']]);
  assert.equal((await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', ids: ['tt1'] })).result[0].name, 'Novo');
  // sem _mtime: o servidor põe
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [{ _id: 'tt3', type: 'series', name: 'S' }] });
  assert.ok((await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', ids: ['tt3'] })).result[0]._mtime);
  // inválidos
  assert.equal((await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [{ name: 'sem id' }] })).error.code, 8);
  assert.equal((await call(env, 'datastoreGet', { authKey: key, collection: 'outra', all: true })).error.code, 7);
});

test('muitas alterações num pedido (migração)', async () => {
  const env = mk(); const key = await reg(env, A);
  const changes = Array.from({ length: 300 }, (_, i) => item('tt' + i));
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes });
  assert.equal((await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', ids: [], all: true })).result.length, 300);
});

test('isolamento entre utilizadores', async () => {
  const env = mk(); const ka = await reg(env, A), kb = await reg(env, B);
  await call(env, 'datastorePut', { authKey: ka, collection: 'libraryItem', changes: [item('tt1')] });
  await call(env, 'addonCollectionSet', { authKey: ka, addons: [{ transportUrl: 'https://segredo' }] });
  assert.deepEqual((await call(env, 'datastoreGet', { authKey: kb, collection: 'libraryItem', ids: ['tt1'], all: true })).result, []);
  assert.deepEqual((await call(env, 'datastoreMeta', { authKey: kb, collection: 'libraryItem' })).result, []);
  assert.deepEqual((await call(env, 'addonCollectionGet', { authKey: kb })).result.addons, []);
  await call(env, 'datastorePut', { authKey: kb, collection: 'libraryItem', changes: [item('tt1', { name: 'do B', _mtime: '2027-01-01T00:00:00.000Z' })] });
  assert.equal((await call(env, 'datastoreGet', { authKey: ka, collection: 'libraryItem', ids: ['tt1'] })).result[0].name, 'T tt1');
});

test('limite de tentativas de login (email e IP)', async () => {
  const env = mk(); await reg(env, A);
  for (let i = 0; i < 5; i++) assert.equal((await call(env, 'login', { email: A, password: 'x' })).error.code, 2);
  assert.equal((await call(env, 'login', { email: A, password: 'x' })).error.code, 429);
  assert.equal((await call(env, 'login', { email: A, password: 'palavra-passe-1' })).error.code, 429);   // nem a certa passa enquanto bloqueado
  // IP diferente, mesmo email: continua bloqueado por email
  assert.equal((await call(env, 'login', { email: A, password: 'palavra-passe-1' }, { 'CF-Connecting-IP': '2.2.2.2' })).error.code, 429);
  // outro email do mesmo IP bloqueado por IP (20 falhas)
  const env2 = mk();
  for (let i = 0; i < 20; i++) await call(env2, 'login', { email: `u${i}@x.pt`, password: 'x' });
  assert.equal((await call(env2, 'login', { email: 'outro@x.pt', password: 'x' })).error.code, 429);
  // passado o tempo, volta a deixar
  env.DB.raw.prepare('UPDATE login_attempts SET ts = ts - 16*60*1000').run();
  assert.ok((await call(env, 'login', { email: A, password: 'palavra-passe-1' })).result.authKey);
});

test('CORS: só a origem da app; nativas sem Origin passam', async () => {
  const env = mk();
  const ok = await call(env, 'getUser', { authKey: 'x' }, { Origin: 'https://gabrielxyz404.github.io' });
  assert.equal(ok.headers.get('access-control-allow-origin'), 'https://gabrielxyz404.github.io');
  const pre = await worker.fetch(new Request('https://x.test/api/login', { method: 'OPTIONS', headers: { Origin: 'https://gabrielxyz404.github.io', 'Access-Control-Request-Method': 'POST' } }), env);
  assert.equal(pre.status, 204); assert.match(pre.headers.get('access-control-allow-methods'), /POST/);
  const bad = await call(env, 'login', { email: A, password: 'x' }, { Origin: 'https://mau.example' });
  assert.equal(bad.status, 403); assert.equal(bad.headers.get('access-control-allow-origin'), null);
  const nat = await call(env, 'getUser', { authKey: 'x' });
  assert.equal(nat.status, 200); assert.equal(nat.headers.get('access-control-allow-origin'), null);
  const ex = await call({ ...env, EXTRA_ORIGINS: 'http://localhost:8080' }, 'getUser', { authKey: 'x' }, { Origin: 'http://localhost:8080' });
  assert.equal(ex.status, 200);
});

test('erros: método desconhecido, GET, JSON mau', async () => {
  const env = mk();
  assert.equal((await call(env, 'constructor', {})).error.code, 404);
  assert.equal((await worker.fetch(new Request('https://x.test/api/login'), env)).status, 404);
  const r = await worker.fetch(new Request('https://x.test/api/login', { method: 'POST', body: '{' }), env);
  assert.equal((await r.json()).error.code, 400);
});
