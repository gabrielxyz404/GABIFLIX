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
  const stmt = (sql, args = []) => {
    const exec = () => ({ success: true, meta: { changes: Number(db.prepare(sql).run(...args).changes) } });
    return {
      bind: (...a) => stmt(sql, a),
      first: async () => db.prepare(sql).get(...args) ?? null,
      all: async () => ({ results: db.prepare(sql).all(...args) }),
      run: async () => exec(),
      exec,
    };
  };
  return {
    prepare: (sql) => stmt(sql),
    // como na D1, o lote é uma transação que corre inteira sem outros pedidos pelo meio
    batch: async (list) => { db.exec('BEGIN'); try { const r = list.map((s) => s.exec()); db.exec('COMMIT'); return r; } catch (e) { db.exec('ROLLBACK'); throw e; } },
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

// ---------- convites: contas por código (só dados inventados) ----------
const PASS = 'palavra-passe-1';
const count = (env, sql) => env.DB.raw.prepare(sql).get().n;
const users = (env) => count(env, 'SELECT COUNT(*) n FROM users');
const sessions = (env) => count(env, 'SELECT COUNT(*) n FROM sessions');
async function mkOwner() {
  const env = mk(), owner = await reg(env, A);
  env.DB.raw.prepare('INSERT INTO admins (user_id) SELECT id FROM users WHERE email = ?').run(A);
  return { env, owner };
}
const create = async (env, authKey, note) => (await call(env, 'inviteCreate', { authKey, note })).result;
const list = async (env, authKey) => (await call(env, 'inviteList', { authKey })).result.invites;
const enter = (env, code, headers) => call(env, 'codeLogin', { type: 'CodeLogin', code }, headers);
const who = (env, authKey) => call(env, 'getUser', { authKey });
const owned = (env, owner, m, extra) => call(env, m, { authKey: owner, ...extra });

test('convites: admin só aparece ao dono (login e getUser)', async () => {
  const { env, owner } = await mkOwner(), other = await reg(env, B);
  assert.equal((await who(env, owner)).result.admin, true);
  assert.equal((await call(env, 'login', { email: A, password: PASS })).result.user.admin, true);
  assert.equal('admin' in (await who(env, other)).result, false);
  assert.equal('admin' in (await call(env, 'login', { email: B, password: PASS })).result.user, false);
});

test('convites: conta normal, convidado e sem sessão não gerem convites', async () => {
  const { env, owner } = await mkOwner(), other = await reg(env, B);
  const c = await create(env, owner), g = (await enter(env, (await create(env, owner)).code)).result.authKey;
  for (const m of ['inviteCreate', 'inviteList', 'inviteCancel', 'inviteRename', 'inviteRenew', 'inviteBlock']) {
    for (const k of [other, g]) assert.equal((await owned(env, k, m, { id: c.id, note: 'x' })).error.code, 403, m);
    assert.equal((await call(env, m, { id: c.id })).error.code, 1, m);
  }
  assert.equal(count(env, 'SELECT COUNT(*) n FROM invites'), 2);
  assert.equal((await list(env, owner)).find((x) => x.id === c.id).state, 'active');
});

test('convites: código legível; só o hash e 2 caracteres na base', async () => {
  const { env, owner } = await mkOwner();
  const c = await create(env, owner, '  Para   a Maria  ' + 'x'.repeat(60));
  assert.match(c.code, /^[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}$/);
  assert.equal(c.note.length, 40); assert.ok(c.note.startsWith('Para a Maria'));
  const days = (Date.parse(c.expires) - Date.now()) / 86400000; assert.ok(days > 29.9 && days <= 30);
  const codes = new Set([c.code]); for (let i = 0; i < 15; i++) codes.add((await create(env, owner)).code); assert.equal(codes.size, 16);
  assert.ok((await enter(env, c.code)).result);
  const dump = JSON.stringify([env.DB.raw.prepare('SELECT * FROM invites').all(), env.DB.raw.prepare('SELECT * FROM users').all()]);
  assert.ok(!dump.includes(c.code.replaceAll('-', '')) && !dump.includes(c.code));
  const l = await list(env, owner), row = l.find((x) => x.id === c.id);
  assert.equal(row.hint, c.code.slice(0, 2)); assert.equal(row.state, 'inuse'); assert.ok(row.used);
  assert.ok(!JSON.stringify(l).includes('@') && !JSON.stringify(l).includes('convite:') && l.every((x) => !('code' in x) && !('hash' in x) && !('user_id' in x)));
});

test('convites: o código cria a conta na 1.ª vez e depois entra na mesma, sem prazo, sem e-mail', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner, 'Rita');
  const r = await enter(env, '  ' + c.code.toLowerCase().replaceAll('-', ' – ') + ' ');
  assert.ok(r.result, JSON.stringify(r));
  assert.deepEqual([r.result.user.email, r.result.user.name, r.result.user.guest, r.result.user.codeVer], ['', 'Rita', true, 1]);
  assert.equal('admin' in r.result.user, false);
  env.DB.raw.prepare('UPDATE invites SET expires = 1').run();   // passado o prazo do 1.º uso, o código continua a entrar
  const again = await enter(env, c.code.replaceAll('-', ''), { 'CF-Connecting-IP': '9.9.9.9' });
  assert.equal(again.result.user._id, r.result.user._id); assert.notEqual(again.result.authKey, r.result.authKey);
  assert.equal(users(env), 2);
  const g = (await who(env, again.result.authKey)).result;
  assert.equal(g.email, ''); assert.equal(g.name, 'Rita'); assert.ok(!JSON.stringify([r, again, g]).includes('convite:'));
  // a conta é uma conta a sério: perfis, biblioteca e addons
  const k = r.result.authKey, p = (await call(env, 'profileCreate', { authKey: k, name: 'Eu', avatar: 'a1' })).result;
  await call(env, 'datastorePut', { authKey: k, collection: 'libraryItem', profileId: p.id, changes: [item('tt1')] });
  assert.equal((await call(env, 'datastoreGet', { authKey: again.result.authKey, collection: 'libraryItem', profileId: p.id, all: true })).result.length, 1);
  assert.deepEqual((await call(env, 'addonCollectionGet', { authKey: k })).result.addons, []);
});

test('convites: o valor interno da conta não serve para login nem register', async () => {
  const { env, owner } = await mkOwner(); await enter(env, (await create(env, owner)).code);
  const internal = env.DB.raw.prepare("SELECT email, pass FROM users WHERE email NOT LIKE '%@%'").get();
  assert.match(internal.email, /^convite:[0-9a-f]{24}$/);
  for (const password of ['!', '', PASS, internal.pass]) assert.equal((await call(env, 'login', { email: internal.email, password })).error.code, 2);
  assert.equal((await call(env, 'register', { email: internal.email, password: PASS })).error.code, 3);
});

test('convites: dois primeiros usos ao mesmo tempo dão UMA conta e os dois entram nela', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner);
  const rs = await Promise.all([enter(env, c.code), enter(env, c.code), enter(env, c.code)]);
  assert.ok(rs.every((r) => r.result), JSON.stringify(rs));
  assert.equal(new Set(rs.map((r) => r.result.user._id)).size, 1);
  assert.equal(new Set(rs.map((r) => r.result.authKey)).size, 3);
  assert.equal(users(env), 2); assert.equal(sessions(env), 4);
});

test('convites: se a criação falhar, o código não se perde nem fica conta a meio', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner);
  env.DB.raw.exec("CREATE TRIGGER avaria BEFORE INSERT ON sessions BEGIN SELECT RAISE(ABORT, 'avaria'); END");
  assert.equal((await enter(env, c.code)).status, 500);
  assert.equal(users(env), 1); assert.equal((await list(env, owner))[0].state, 'active');
  env.DB.raw.exec('DROP TRIGGER avaria');
  assert.ok((await enter(env, c.code)).result);
});

test('convites: a mesma mensagem para errado, cancelado, expirado e bloqueado', async () => {
  const { env, owner } = await mkOwner();
  const old = await create(env, owner), gone = await create(env, owner), blocked = await create(env, owner);
  env.DB.raw.prepare('UPDATE invites SET expires = ? WHERE id = ?').run(Date.now() - 1, old.id);
  assert.equal((await owned(env, owner, 'inviteCancel', { id: gone.id })).result.success, true);
  assert.ok((await enter(env, blocked.code)).result);
  assert.equal((await owned(env, owner, 'inviteBlock', { id: blocked.id })).result.success, true);
  const errs = [];
  for (const code of ['AAAA-AAAA-AAAA', 'curto', undefined, 123, old.code, gone.code, blocked.code]) errs.push((await enter(env, code)).error);
  assert.deepEqual(new Set(errs.map((e) => e.code + ' ' + e.message)), new Set(['13 Invalid invite code']));
  assert.equal(users(env), 2);
  assert.deepEqual((await list(env, owner)).map((x) => x.state).sort(), ['blocked', 'cancelled', 'expired']);
  for (const [m, id] of [['inviteCancel', blocked.id], ['inviteCancel', gone.id], ['inviteRenew', old.id], ['inviteBlock', old.id], ['inviteBlock', blocked.id], ['inviteRename', 'nao-existe']]) assert.equal((await owned(env, owner, m, { id })).error.code, 16, m);
});

test('convites: bloquear termina as sessões sem apagar dados; «Novo código» devolve o acesso à mesma conta', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner, 'Rui');
  const k = (await enter(env, c.code)).result.authKey, uid = (await who(env, k)).result._id;
  await call(env, 'addonCollectionSet', { authKey: k, addons: [{ transportUrl: 'https://exemplo.test/m' }] });
  await call(env, 'playingStart', play(k));
  await owned(env, owner, 'inviteBlock', { id: c.id });
  assert.equal((await who(env, k)).error.code, 1);
  assert.equal(count(env, 'SELECT COUNT(*) n FROM playing'), 0);
  assert.equal(count(env, 'SELECT COUNT(*) n FROM addons'), 1);
  assert.equal((await who(env, owner)).result.admin, true);   // o dono não é afetado
  const n = (await owned(env, owner, 'inviteRenew', { id: c.id })).result;
  assert.match(n.code, /^[2-9A-HJ-NP-Z]{4}(-[2-9A-HJ-NP-Z]{4}){2}$/); assert.notEqual(n.code, c.code);
  assert.equal((await enter(env, c.code)).error.code, 13);
  const r = (await enter(env, n.code)).result;
  assert.equal(r.user._id, uid); assert.equal(r.user.codeVer, 2);
  assert.equal((await call(env, 'addonCollectionGet', { authKey: r.authKey })).result.addons.length, 1);
  assert.equal((await list(env, owner))[0].state, 'inuse');
});

test('convites: «Novo código» mantém ou termina as sessões, como se pedir', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner);
  const k = (await enter(env, c.code)).result.authKey;
  const n1 = (await owned(env, owner, 'inviteRenew', { id: c.id, endSessions: false })).result;
  assert.ok((await who(env, k)).result); assert.equal((await who(env, k)).result.codeVer, 2);
  assert.equal((await enter(env, c.code)).error.code, 13);
  await owned(env, owner, 'inviteRenew', { id: c.id, endSessions: true });
  assert.equal((await who(env, k)).error.code, 1);
  assert.equal((await enter(env, n1.code)).error.code, 13);
  assert.equal(sessions(env), 1);
});

test('convites: mudar o nome muda o nome da conta', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner, 'Antes');
  const k = (await enter(env, c.code)).result.authKey;
  assert.equal((await owned(env, owner, 'inviteRename', { id: c.id, note: '  Depois  ' })).result.note, 'Depois');
  assert.equal((await who(env, k)).result.name, 'Depois');
  assert.equal((await list(env, owner))[0].note, 'Depois');
});

test('convites: limite de falhas por IP (o mesmo do login)', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner);
  for (let i = 0; i < 20; i++) assert.equal((await enter(env, 'ZZZZ-ZZZZ-ZZZZ')).error.code, 13);
  assert.equal((await enter(env, c.code)).error.code, 429);
  assert.equal((await call(env, 'login', { email: B, password: 'x' })).error.code, 429);
  assert.equal(users(env), 1);
  assert.ok((await enter(env, c.code, { 'CF-Connecting-IP': '3.3.3.3' })).result);
});

test('convites: limite global contra tentativas em massa; as sessões e o login por e-mail continuam', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner);
  for (let i = 0; i < 300; i++) assert.equal((await enter(env, 'ZZZZ-ZZZZ-ZZZZ', { 'CF-Connecting-IP': `10.0.${i >> 4}.${i & 15}` })).error.code, 13);
  const clean = { 'CF-Connecting-IP': '4.4.4.4' };
  assert.equal((await enter(env, c.code, clean)).error.code, 429);
  assert.ok((await call(env, 'login', { email: A, password: PASS }, clean)).result);
  assert.ok((await who(env, owner)).result);
  env.DB.raw.prepare('UPDATE login_attempts SET ts = ts - 16*60*1000').run();
  assert.ok((await enter(env, c.code, clean)).result);
});

test('convites: máximo 20 por usar, mesmo em paralelo; cancelar, usar ou expirar liberta', async () => {
  const { env, owner } = await mkOwner(), ids = [];
  for (let i = 0; i < 19; i++) ids.push(await create(env, owner));
  const rs = await Promise.all([1, 2, 3].map(() => call(env, 'inviteCreate', { authKey: owner })));
  assert.equal(rs.filter((r) => r.result).length, 1);
  assert.ok(rs.filter((r) => r.error).every((r) => r.error.code === 15));
  await owned(env, owner, 'inviteCancel', { id: ids[0].id });
  assert.ok(await create(env, owner));
  assert.ok((await enter(env, ids[1].code)).result);
  assert.ok(await create(env, owner));
  env.DB.raw.prepare('UPDATE invites SET expires = 1 WHERE id = ?').run(ids[2].id);
  assert.ok(await create(env, owner));
  assert.equal((await call(env, 'inviteCreate', { authKey: owner })).error.code, 15);
});

test('convites: sem dono, os códigos por usar não criam contas; as contas já criadas continuam', async () => {
  for (const sql of ['DELETE FROM admins', `DELETE FROM users WHERE email = '${A}'`]) {
    const { env, owner } = await mkOwner(), c = await create(env, owner), used = await create(env, owner);
    assert.ok((await enter(env, used.code)).result);
    env.DB.raw.exec(sql);
    assert.equal((await enter(env, c.code)).error.code, 13, sql);
    assert.ok((await enter(env, used.code)).result, sql);
  }
});

test('convites: register só com ALLOWED_EMAILS (um código no pedido não abre nada)', async () => {
  const { env, owner } = await mkOwner(), c = await create(env, owner);
  assert.equal((await call(env, 'register', { email: 'intruso@exemplo.pt', password: PASS, invite: c.code })).error.code, 3);
  assert.ok((await call(env, 'register', { email: B, password: PASS })).result);
  assert.equal((await list(env, owner))[0].state, 'active');
});

test('convites: sem as tabelas novas (schema por aplicar) o resto continua a funcionar', async () => {
  const env = mk(); env.DB.raw.exec('DROP TABLE invites; DROP TABLE admins');
  const key = await reg(env, A);
  assert.ok((await call(env, 'login', { email: A, password: PASS })).result.authKey);
  assert.equal((await who(env, key)).result.email, A);
});

test('convites: aplicar o schema de novo não apaga contas, donos nem convites', async () => {
  const { env, owner } = await mkOwner(); await create(env, owner);
  env.DB.raw.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
  assert.equal(users(env), 1); assert.equal((await list(env, owner)).length, 1);
});

const SRT = '1\n00:00:01,000 --> 00:00:02,000\nOlá, você está bem?\n';
test('legendas traduzidas: um aparelho grava, outro da mesma conta lê; outra conta não', async () => {
  const env = mk(), k = await reg(env, A), o = await reg(env, B), t = { title: 'tt1:1:2', lang: 'pt' };
  assert.equal((await call(env, 'subtitleGet', { authKey: k, ...t })).result.srt, null);
  assert.ok((await call(env, 'subtitlePut', { authKey: k, ...t, file: 'abc', srt: SRT })).result.success);
  assert.deepEqual((await call(env, 'subtitleGet', { authKey: k, ...t })).result, { srt: SRT, file: 'abc' });
  assert.equal((await call(env, 'subtitleGet', { authKey: o, ...t })).result.srt, null);
  assert.equal((await call(env, 'subtitleGet', { authKey: k, ...t, lang: 'es' })).result.srt, null);
  await call(env, 'subtitlePut', { authKey: k, ...t, file: 'def', srt: SRT + 'x' });
  assert.equal((await call(env, 'subtitleGet', { authKey: k, ...t })).result.file, 'def');
  assert.equal((await call(env, 'subtitleGet', { ...t })).error.code, 1);
});
test('legendas traduzidas: recusa o que não é legenda, título ou língua; limite por conta', async () => {
  const env = mk(), k = await reg(env, A), put = (x) => call(env, 'subtitlePut', { authKey: k, title: 'tt1', lang: 'pt', file: '', srt: SRT, ...x });
  for (const x of [{ srt: '<html>' }, { srt: SRT + 'x'.repeat(400001) }, { srt: 5 }, { title: '../x' }, { title: '' }]) assert.equal((await put(x)).error.code, 17);
  for (const x of [{ lang: '' }, { lang: 'xx' }]) assert.equal((await put(x)).error.code, 9);
  for (let i = 0; i < 503; i++) await put({ title: 'tt' + i });
  assert.equal(env.DB.raw.prepare('SELECT COUNT(*) n FROM subtitles').get().n, 500);
});
