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
async function reg(env, email, password = 'palavra-passe-1') { const r = await call(env, 'register', { type: 'Register', email, password }); assert.ok(r.result, JSON.stringify(r)); return r.result.authKey; }
const item = (id, extra = {}) => ({ _id: id, type: 'movie', name: 'T ' + id, poster: 'p', removed: false, temp: false, _mtime: '2026-12-01T10:00:00.000Z', state: { timeOffset: 0, duration: 0, video_id: null, watched: null, timesWatched: 0, flaggedWatched: 0 }, ...extra });

test('registo fechado: email fora da lista não cria conta', async () => {
  const env = mk();
  const r = await call(env, 'register', { email: 'intruso@x.pt', password: 'palavra-passe-1' });
  assert.equal(r.error.code, 3);
  assert.equal((await call(env, 'register', { email: 'intruso@x.pt', password: 'palavra-passe-1' })).error.code, 3);
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM users').get().n, 0);
  assert.ok(await reg(env, A));
  assert.ok(await reg(env, 'B@Exemplo.pt'));   // maiúsculas na lista e no pedido
  assert.equal((await call(env, 'register', { email: A, password: 'palavra-passe-1' })).error.code, 5);
  assert.equal((await call(env, 'register', { email: 'x@x.pt', password: 'curta' })).error.code, 3);
});

test('registo não precisa do Stremio; palavra-passe curta falha', async () => {
  const env = mk();
  assert.equal((await call(env, 'register', { email: A, password: 'curta' })).error.code, 4);
  assert.ok((await call(env, 'register', { email: A.toUpperCase(), password: 'palavra-passe-1' })).result.authKey);
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM users').get().n, 1);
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

// ---------- perfis ----------
const prof = (env, key, extra = {}) => call(env, 'profileCreate', { authKey: key, name: 'Gabriel', avatar: 'a1', ...extra });

test('perfis: conta nova sem perfis; criar, listar, editar, apagar', async () => {
  const env = mk(), key = await reg(env, A);
  const l0 = await call(env, 'profilesGet', { authKey: key });
  assert.deepEqual(l0.result.profiles, []); assert.equal(l0.result.max, 5);
  const c = await prof(env, key, { name: '  Gabriel  ', appLang: 'en', audioLang: 'de', subLang: 'pt' });
  assert.ok(c.result.id); assert.equal(c.result.name, 'Gabriel'); assert.equal(c.result.appLang, 'en'); assert.equal(c.result.audioLang, 'de');
  const d = await prof(env, key, { name: 'Namorada', avatar: 'a12' });
  assert.equal(d.result.appLang, 'auto'); assert.equal(d.result.audioLang, ''); assert.equal(d.result.subLang, 'pt');
  const l = (await call(env, 'profilesGet', { authKey: key })).result.profiles;
  assert.deepEqual(l.map((p) => p.name), ['Gabriel', 'Namorada']);
  const u = await call(env, 'profileUpdate', { authKey: key, id: d.result.id, name: 'Ela', avatar: 'a3', subLang: '' });
  assert.equal(u.result.name, 'Ela'); assert.equal(u.result.avatar, 'a3'); assert.equal(u.result.subLang, ''); assert.equal(u.result.appLang, 'auto');
  assert.equal((await call(env, 'profileDelete', { authKey: key, id: d.result.id })).result.success, true);
  assert.equal((await call(env, 'profilesGet', { authKey: key })).result.profiles.length, 1);
  assert.equal((await call(env, 'profileDelete', { authKey: key, id: d.result.id })).error.code, 11);
  assert.equal((await call(env, 'profileUpdate', { authKey: key, id: 'nao-existe', name: 'X' })).error.code, 11);
});

test('perfis: máximo 5, validação e ordem estável depois de apagar', async () => {
  const env = mk(), key = await reg(env, A), ids = [];
  for (let i = 0; i < 5; i++) ids.push((await prof(env, key, { name: 'P' + i, avatar: 'a' + (i + 1) })).result.id);
  assert.equal((await prof(env, key, { name: 'Sexto' })).error.code, 10);
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM profiles').get().n, 5);
  await call(env, 'profileDelete', { authKey: key, id: ids[1] });
  assert.ok((await prof(env, key, { name: 'Novo' })).result.id);
  assert.deepEqual((await call(env, 'profilesGet', { authKey: key })).result.profiles.map((p) => p.name), ['P0', 'P2', 'P3', 'P4', 'Novo']);
  for (const bad of [{ name: '' }, { name: '   ' }, { name: 'x'.repeat(21) }, { name: 5 }, { avatar: 'a13' }, { avatar: 'a0' }, { avatar: '<x>' }, { appLang: 'xx' }, { audioLang: 'zz' }, { subLang: 'klingon' }]) {
    await call(env, 'profileDelete', { authKey: key, id: ids[2] });
    assert.equal((await prof(env, key, bad)).error.code, 9, JSON.stringify(bad));
  }
});

test('perfis: sem sessão não há acesso e cada conta só vê os seus', async () => {
  const env = mk(), ka = await reg(env, A), kb = await reg(env, B);
  assert.equal((await call(env, 'profilesGet', { authKey: 'x' })).error.code, 1);
  assert.equal((await call(env, 'profileCreate', { name: 'X', avatar: 'a1' })).error.code, 1);
  const pa = (await prof(env, ka, { name: 'Da A' })).result;
  assert.deepEqual((await call(env, 'profilesGet', { authKey: kb })).result.profiles, []);
  assert.equal((await call(env, 'profileUpdate', { authKey: kb, id: pa.id, name: 'Roubado' })).error.code, 11);
  assert.equal((await call(env, 'profileDelete', { authKey: kb, id: pa.id })).error.code, 11);
  assert.equal((await call(env, 'profilesGet', { authKey: ka })).result.profiles[0].name, 'Da A');
});

test('perfis: biblioteca isolada por perfil e a antiga fica intacta', async () => {
  const env = mk(), key = await reg(env, A), other = await reg(env, B);
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [item('tt0000001')] });   // biblioteca antiga (sem perfil)
  const p1 = (await prof(env, key, { name: 'Um' })).result.id, p2 = (await prof(env, key, { name: 'Dois', avatar: 'a2' })).result.id;
  const get = async (pid, all = true, ids = []) => (await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', all, ids, profileId: pid })).result;
  assert.deepEqual(await get(p1), []);   // começa do zero
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', profileId: p1, changes: [item('tt1'), item('tt2')] });
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', profileId: p2, changes: [item('tt2', { name: 'outro' })] });
  assert.deepEqual((await get(p1)).map((x) => x._id).sort(), ['tt1', 'tt2']);
  assert.deepEqual((await get(p2)).map((x) => x._id), ['tt2']);
  assert.equal((await get(p2))[0].name, 'outro'); assert.equal((await get(p1, false, ['tt2']))[0].name, 'T tt2');
  assert.equal((await get(p2, false, ['tt1'])).length, 0);
  const meta = (await call(env, 'datastoreMeta', { authKey: key, collection: 'libraryItem', profileId: p2 })).result;
  assert.deepEqual(meta.map((m) => m[0]), ['tt2']);
  // regra da alteração mais recente por perfil
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', profileId: p1, changes: [item('tt1', { name: 'velho', _mtime: '2026-11-01T00:00:00.000Z' })] });
  assert.equal((await get(p1, false, ['tt1']))[0].name, 'T tt1');
  // a biblioteca antiga nunca mistura nem é apagada
  const old = (await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', all: true })).result;
  assert.deepEqual(old.map((x) => x._id), ['tt0000001']);
  // outro perfil que não é meu ou que não existe: erro, nunca dados
  const pb = (await prof(env, other, { name: 'Do B' })).result.id;
  assert.equal((await call(env, 'datastoreGet', { authKey: key, collection: 'libraryItem', all: true, profileId: pb })).error.code, 11);
  assert.equal((await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', profileId: pb, changes: [item('tt9')] })).error.code, 11);
  assert.equal((await call(env, 'datastoreMeta', { authKey: key, collection: 'libraryItem', profileId: 'zzz' })).error.code, 11);
  assert.equal((await call(env, 'datastoreGet', { authKey: other, collection: 'libraryItem', all: true, profileId: pb })).result.length, 0);
});

test('perfis: apagar um perfil apaga a sua biblioteca e só a dele', async () => {
  const env = mk(), key = await reg(env, A);
  const p1 = (await prof(env, key, { name: 'Um' })).result.id, p2 = (await prof(env, key, { name: 'Dois' })).result.id;
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', profileId: p1, changes: [item('tt1')] });
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', profileId: p2, changes: [item('tt1')] });
  await call(env, 'profileDelete', { authKey: key, id: p1 });
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM plibrary WHERE profile_id = ?').get(p1).n, 0);
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM plibrary WHERE profile_id = ?').get(p2).n, 1);
});

test('perfis: o esquema é aditivo (aplicar duas vezes não falha nem apaga)', async () => {
  const env = mk(), key = await reg(env, A);
  await call(env, 'datastorePut', { authKey: key, collection: 'libraryItem', changes: [item('tt1')] });
  const pid = (await prof(env, key)).result.id;
  env.DB.raw.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM library').get().n, 1);
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM profiles WHERE id = ?').get(pid).n, 1);
});

// ---------- em uso ----------
const play = (authKey, extra = {}) => ({ authKey, provider: 'rd', profileId: 'p1', profileName: 'Namorada', device: 'mac', deviceId: 'aparelho-mac-1', title: 'Filme', ...extra });

test('em uso: start, lista sem o próprio aparelho, beat e stop', async () => {
  const env = mk(); const key = await reg(env, A);
  const s = (await call(env, 'playingStart', play(key))).result;
  assert.match(s.playId, /^[0-9a-f]{24}$/); assert.equal(s.ttl, 180);
  const other = (await call(env, 'playingList', { authKey: key, deviceId: 'aparelho-tv-01' })).result.playing;
  assert.deepEqual(other, [{ provider: 'rd', profileId: 'p1', profileName: 'Namorada', device: 'mac', title: 'Filme' }]);
  assert.deepEqual((await call(env, 'playingList', { authKey: key, deviceId: 'aparelho-mac-1' })).result.playing, []);
  assert.equal((await call(env, 'playingBeat', { authKey: key, playId: s.playId })).result.ok, true);
  await call(env, 'playingStop', { authKey: key, playId: s.playId });
  assert.deepEqual((await call(env, 'playingList', { authKey: key, deviceId: 'aparelho-tv-01' })).result.playing, []);
  assert.equal((await call(env, 'playingBeat', { authKey: key, playId: s.playId })).result.ok, false);
});

test('em uso: um aparelho tem uma só reprodução; TorBox conta várias', async () => {
  const env = mk(); const key = await reg(env, A);
  await call(env, 'playingStart', play(key));
  await call(env, 'playingStart', play(key, { provider: 'tb' }));
  for (let i = 0; i < 4; i++) await call(env, 'playingStart', play(key, { provider: 'tb', deviceId: 'outro-aparelho-' + i, device: 'phone' }));
  const l = (await call(env, 'playingList', { authKey: key, deviceId: 'aparelho-tv-01' })).result.playing;
  assert.equal(l.length, 5); assert.ok(l.every((x) => x.provider === 'tb'));
});

test('perfis: mudar só a língua do áudio não apaga o resto', async () => {
  const env = mk(); const key = await reg(env, A);
  const p = (await call(env, 'profileCreate', { authKey: key, name: 'Ela', avatar: 'a3', appLang: 'de', subLang: 'pt' })).result;
  const u = (await call(env, 'profileUpdate', { authKey: key, id: p.id, audioLang: 'en' })).result;
  assert.deepEqual([u.name, u.avatar, u.appLang, u.audioLang, u.subLang], ['Ela', 'a3', 'de', 'en', 'pt']);
});

test('em uso: expira sem batida em 3 min', async () => {
  const env = mk(); const key = await reg(env, A);
  const s = (await call(env, 'playingStart', play(key))).result;
  env.DB.raw.prepare('UPDATE playing SET beat = beat - 179000').run();
  assert.equal((await call(env, 'playingList', { authKey: key, deviceId: 'aparelho-tv-01' })).result.playing.length, 1);
  env.DB.raw.prepare('UPDATE playing SET beat = beat - 2000').run();
  assert.equal((await call(env, 'playingList', { authKey: key, deviceId: 'aparelho-tv-01' })).result.playing.length, 0);
  assert.equal((await call(env, 'playingBeat', { authKey: key, playId: s.playId })).result.ok, false);
});

test('em uso: isolado por conta, exige sessão e dados válidos', async () => {
  const env = mk(); const a = await reg(env, A), b = await reg(env, B);
  const s = (await call(env, 'playingStart', play(a))).result;
  assert.deepEqual((await call(env, 'playingList', { authKey: b, deviceId: 'aparelho-tv-01' })).result.playing, []);
  assert.equal((await call(env, 'playingBeat', { authKey: b, playId: s.playId })).result.ok, false);
  await call(env, 'playingStop', { authKey: b, playId: s.playId });
  assert.equal((await call(env, 'playingList', { authKey: a, deviceId: 'aparelho-tv-01' })).result.playing.length, 1);
  assert.equal((await call(env, 'playingList', { authKey: 'f'.repeat(64), deviceId: 'x' })).error.code, 1);
  for (const bad of [{ provider: 'ad' }, { device: 'carro' }, { deviceId: 'x' }]) assert.equal((await call(env, 'playingStart', play(a, bad))).error.code, 12);
});
