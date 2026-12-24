// Língua do áudio, filtro de qualidade e preferência de áudio de ui/js (sources.js + fontes.js) contra tools/fontes-fixtures/audio.json,
// os MESMOS casos que a TV lê em SourceAudioTest.java. Uso: node --test tools/fontes-fixtures/audio.test.js
'use strict';
const test = require('node:test'), assert = require('node:assert/strict'), fs = require('fs'), path = require('path'), vm = require('vm');
const root = path.join(__dirname, '..', '..');
const win = { FP: {} };
for (const f of ['sources.js', 'fontes.js']) vm.runInNewContext(fs.readFileSync([path.join(root, process.env.FP_EDICAO === 'publica' ? 'publica/ui/js' : 'ui/js', f), path.join(root, 'ui/js', f)].find((p) => fs.existsSync(p)), 'utf8'), { window: win }, { filename: f });
const F = win.FP.fontes, S = win.FP.sources, fx = JSON.parse(fs.readFileSync(path.join(__dirname, 'audio.json'), 'utf8'));
const stream = (s) => ({ name: s.name, description: s.title, url: 'https://x.test/' + s.id, addon: { name: 'A' }, behaviorHints: (s.file || s.videoSize) ? { filename: s.file || undefined, videoSize: s.videoSize || undefined } : undefined });
const J = (x) => JSON.parse(JSON.stringify(x));   // ids/listas de outro contexto do vm

test('línguas do áudio: bandeiras, siglas, palavras e o nome do ficheiro; sem informação, sem etiqueta', () => {
  fx.langs.forEach((c) => assert.deepEqual(J(S.langCodes(S.langs(stream(c)))), c.expect, c.id));
});
test('o cartão guarda as línguas e langLine mostra-as', () => {
  const it = F.parse(stream(fx.langs.find((c) => c.id === 'torrentio-german-dl')));
  assert.deepEqual(J(it.langs), ['DE', 'EN']); assert.equal(F.langLine(it), 'DE/EN');
  assert.equal(F.langLine(F.parse(stream(fx.langs.find((c) => c.id === 'torrentio-nada')))), '');
});
test('só 4K e 1080p; o resto só se não houver nada melhor (e só quando a procura acabou)', () => {
  fx.filter.forEach((c) => {
    const items = c.streams.map((s) => { const it = F.parse(stream(s)); it.__id = s.id; return it; });
    assert.deepEqual(F.visible(items, c.done).map((i) => i.__id), c.expect, c.id);
  });
});
test('língua do áudio preferida: vai à frente e «Tocar a melhor» prefere-a (pronta na hora continua a vencer)', () => {
  fx.pref.forEach((c) => {
    F.setAudioPref(c.pref);
    const items = c.streams.map((s) => { const it = F.parse(stream(s)); it.__id = s.id; return it; });
    const vis = F.visible(items, true);
    assert.equal(F.best(vis).__id, c.best, c.id + ' / melhor');
    assert.deepEqual(vis.slice().sort((a, b) => F.compareBest(b, a)).map((i) => i.__id), c.order, c.id + ' / ordem');
  });
  F.setAudioPref('');
});

test('tamanho: do texto; sem texto, o do addon (videoSize); sem nenhum, nada', () => {
  fx.size.forEach((c) => assert.ok(Math.abs(F.parse(stream(c)).sizeGb - c.expectGb) < 0.01, c.id));
});
test('secções 4K e 1080p: as 5 melhores de cada, sem quase-repetidas; 720p e o resto só se não houver nada melhor', () => {
  fx.sections.forEach((c) => {
    F.setAudioPref(c.pref);
    const items = c.streams.map((s) => { const it = F.parse(stream(s)); it.__id = s.id; return it; });
    assert.deepEqual(J(F.sections(items, c.done).map((x) => ({ rank: x.rank, total: x.total, ids: x.items.map((i) => i.__id) }))), c.expect, c.id);
  });
  F.setAudioPref('');
});
