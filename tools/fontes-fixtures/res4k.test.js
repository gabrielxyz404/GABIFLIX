// 4K de verdade ou ampliado: ui/js/sources.js (FP.sources.res) e ui/js/fontes.js contra os casos reais de res4k.json (os mesmos que SourceResTest.java e o teste Swift leem).
// Uso: node --test tools/fontes-fixtures/res4k.test.js   (Node 18+; sem dependências)
'use strict';
const test = require('node:test'), assert = require('node:assert/strict'), fs = require('fs'), path = require('path'), vm = require('vm');
const root = path.join(__dirname, '..', '..');
const fx = JSON.parse(fs.readFileSync(path.join(__dirname, 'res4k.json'), 'utf8'));

function load() {   // um contexto novo (com uma localStorage de mentira) por teste
  const store = {};
  const win = { FP: {}, localStorage: { getItem: (k) => (k in store ? store[k] : null), setItem: (k, v) => { store[k] = String(v); } } };
  for (const f of ['sources.js', 'fontes.js']) vm.runInNewContext(fs.readFileSync([path.join(root, process.env.FP_EDICAO === 'publica' ? 'publica/ui/js' : 'ui/js', f), path.join(root, 'ui/js', f)].find((p) => fs.existsSync(p)), 'utf8'), { window: win }, { filename: f });
  return { win, store, R: win.FP.sources.res, F: win.FP.fontes };
}
const byId = {}; fx.streams.forEach((s) => { byId[s.id] = s; });
const stream = (s) => ({ name: s.name, description: s.title, url: 'https://x.test/' + s.id, addon: { name: 'A' }, behaviorHints: s.filename || s.size ? { filename: s.filename, videoSize: s.size } : undefined });

test('upscaled e claims4k dos nomes reais', () => {
  const { R } = load();
  fx.streams.forEach((s) => {
    assert.equal(R.upscaled(s.name, s.title, s.filename), s.upscaled, s.id + ' / upscaled');
    assert.equal(R.claims4k(s.name, s.title), s.claims4k, s.id + ' / claims4k');
  });
});

test('o tamanho real da imagem decide se é 4K', () => {
  const { R } = load();
  fx.dims.forEach(([w, h, not4k]) => assert.equal(R.isNot4k(w, h), not4k, w + 'x' + h));
});

test('a chave da fonte (nome do ficheiro e tamanho, nunca endereços)', () => {
  const { R } = load();
  fx.streams.filter((s) => s.key !== undefined).forEach((s) => {
    const k = s.filename || s.size ? R.streamKey(stream(s)) : R.key('', s.title, 0);
    assert.equal(k, s.key, s.id);
    assert.ok(!/https?:|\/\//i.test(k), 'a chave não leva endereços: ' + s.id);
  });
});

test('as filas e a melhor fonte: 4K, 4K (ampliado), 1080p', () => {
  const { F } = load();
  fx.order.forEach((o, n) => {
    const list = o.ids.map((i) => F.parse(stream(byId[i]))), idOf = (it) => o.ids[list.indexOf(it)];
    const gs = F.groups(list).map((g) => [g.label, g.items.map(idOf)]);
    assert.deepEqual(JSON.parse(JSON.stringify(gs)), o.groups, 'filas #' + n);
    assert.equal(idOf(F.best(list)), o.best, 'melhor #' + n);
  });
});

test('o que o leitor mediu: a fonte volta como "não é 4K" na qualidade medida', () => {
  fx.memory.forEach((m, n) => {
    const { F, R } = load();
    const before = m.ids.map((i) => F.parse(stream(byId[i])));
    Object.keys(m.measured).forEach((id) => assert.ok(R.remember(R.streamKey(stream(byId[id])), m.measured[id]), 'regista ' + id));
    const list = m.ids.map((i) => F.parse(stream(byId[i]))), idOf = (it) => m.ids[list.indexOf(it)];
    assert.deepEqual(JSON.parse(JSON.stringify(F.groups(list).map((g) => [g.label, g.items.map(idOf)]))), m.groups, 'filas #' + n);
    assert.equal(idOf(F.best(list)), m.best, 'melhor #' + n);
    list.forEach((it, i) => assert.equal(it.not4k, m.not4k.indexOf(m.ids[i]) >= 0, 'not4k ' + m.ids[i]));
    m.not4k.forEach((id) => assert.ok(F.kindLine(list[m.ids.indexOf(id)]).indexOf('não é 4K') >= 0, 'cartão diz "não é 4K": ' + id));
    assert.ok(before.every((it) => !it.not4k), 'antes de medir nada estava marcado');
  });
});

test('a memória: repetir não muda, atualiza a altura, guarda no máximo 400 e a página aceita o aviso do leitor', () => {
  const { win, store, R } = load();
  assert.equal(R.remember('a|1', 1080), true); assert.equal(R.remember('a|1', 1080), false); assert.equal(R.remember('a|1', 720), true);
  assert.equal(R.measured('a|1'), 720); assert.equal(R.measured('b|2'), 0); assert.equal(R.remember('', 1080), false); assert.equal(R.remember('x|1', 0), false);
  for (let i = 0; i < 450; i++) R.remember('k' + i + '|1', 1080);
  const saved = JSON.parse(store['fp-not4k']);
  assert.equal(saved.length, 400); assert.equal(R.measured('k0|1'), 0); assert.equal(R.measured('k449|1'), 1080);
  win.gfNot4k([['novo|9', 1080], ['k448|1', 1080]]);
  assert.equal(R.measured('novo|9'), 1080);
});

test('a ficha: "4K" só com 4K de verdade; ampliado diz "4K (ampliado)"', () => {
  const { R } = load();
  assert.equal(R.state(stream(byId['native-web-dl'])).s, 0);
  assert.equal(R.state(stream(byId['real-steel-upscaled'])).s, 1);
  assert.equal(R.state(stream(byId['real-steel-1080'])).s, 0);
  R.remember(R.streamKey(stream(byId['native-web-dl'])), 1080);
  const st = R.state(stream(byId['native-web-dl']));
  assert.equal(st.s, 2); assert.equal(st.h, 1080);
});
