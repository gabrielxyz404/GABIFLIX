// Testes de Node da língua da interface: carrega ui/js/i18n.js + dicionários num "window" falso e confere FP.t/FP.tn, a língua do sistema,
// a completude dos 4 dicionários (mesmas chaves, mesmos {n}) e os casos partilhados de legendas (tools/idiomas/legendas-fixtures.json).
const test = require('node:test'), assert = require('node:assert'), fs = require('fs'), path = require('path'), vm = require('vm');
const RAIZ = path.join(__dirname, '..', '..');
const fx = JSON.parse(fs.readFileSync(path.join(__dirname, 'legendas-fixtures.json'), 'utf8'));

function carregar(sistema, guardada) {
    const store = {}; if (guardada) store.lang = guardada;
    const FP = { settings: { get: k => store[k], set: (k, v) => { store[k] = v; } } };
    const win = { FP, navigator: { language: sistema || '', languages: sistema ? [sistema] : [] }, location: { reload() { win.recarregou = true; } } };
    win.window = win;
    const ctx = vm.createContext({ FP, window: win, document: { documentElement: {} }, navigator: win.navigator });
    for (const f of ['i18n.js', 'i18n-en.js', 'i18n-es.js', 'i18n-fr.js', 'i18n-de.js'])
        vm.runInContext(fs.readFileSync(path.join(RAIZ, 'ui', 'js', f), 'utf8'), ctx, { filename: f });
    return { FP, win, store };
}

test('língua do sistema', () => {
    for (const [sys, esp] of fx.sistema) assert.strictEqual(carregar(sys).FP.i18n.lang(), esp, sys);
});
test('escolha guardada ganha ao sistema; set() guarda e recarrega', () => {
    const a = carregar('en-US', 'de'); assert.strictEqual(a.FP.i18n.lang(), 'de');
    const b = carregar('en-US'); assert.strictEqual(b.FP.i18n.set('fr'), true); assert.strictEqual(b.store.lang, 'fr'); assert.ok(b.win.recarregou);
    assert.strictEqual(b.FP.i18n.set('xx'), false);
});
test('FP.t e FP.tn', () => {
    const de = carregar('de-DE').FP, pt = carregar('pt-PT').FP;
    assert.strictEqual(pt.t('Início'), 'Início');
    assert.strictEqual(de.t('Início'), 'Start');
    assert.strictEqual(de.t('texto que não existe'), 'texto que não existe');
    assert.strictEqual(de.t('Remover {0}', 'X').includes('X'), true);
    assert.strictEqual(carregar('fr-FR').FP.tn('{0} título', '{0} títulos', 0), '0 titre');
    assert.strictEqual(carregar('en-GB').FP.tn('{0} título', '{0} títulos', 2), '2 titles');
});
test('dicionários completos e com os mesmos {n}', () => {
    const marcas = s => (s.match(/\{\d+\}/g) || []).sort().join();
    const dic = {};
    for (const l of ['en', 'es', 'fr', 'de']) {
        const src = fs.readFileSync(path.join(RAIZ, 'ui', 'js', 'i18n-' + l + '.js'), 'utf8');
        let d; vm.runInNewContext(src, { FP: { i18n: { add: (_, o) => { d = o; } } } }); dic[l] = d;
    }
    const base = Object.keys(dic.en); assert.ok(base.length > 300);
    for (const l of ['es', 'fr', 'de']) assert.deepStrictEqual(Object.keys(dic[l]).sort(), base.slice().sort(), l);
    for (const l of Object.keys(dic)) for (const k of base) { assert.ok(dic[l][k], l + ': vazio ' + k); assert.strictEqual(marcas(dic[l][k]), marcas(k), l + ': ' + k); }
});
test('língua de legendas preferida (casos partilhados com Java e Swift)', () => {
    const { FP } = carregar('pt-PT');
    for (const [ui, esp] of Object.entries(fx.preferidas)) assert.strictEqual(JSON.stringify(FP.i18n.subtitles.preferred(ui)), JSON.stringify(esp), ui);
    for (const [ui, lang, r] of fx.casos) assert.strictEqual(FP.i18n.subtitles.rank(ui, lang), r, ui + ' ' + lang);
    assert.strictEqual(JSON.stringify(carregar('de-DE').FP.i18n.subtitles.preferred()), '["de"]');
});
