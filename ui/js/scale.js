// Zoom da interface (Definições > Interface). A página inteira é ampliada com `zoom` e as condições (min|max)-(width|height) dos @media
// passam a valer ×escala, para que o telemóvel/Mac/navegador escolham o mesmo desenho que escolheriam com a janela do tamanho aparente.
// Guarda-se em localStorage 'fp.settings' ({ interfaceScale }); quem tinha o valor no objeto antigo 'profile' é migrado uma vez.
(function (w) {
    'use strict';
    var FP = w.FP, SCALES = [75, 100, 125, 150, 175], orig = new Map();
    FP.scale = 1;
    FP.normScale = function (v) { return SCALES.indexOf(v) >= 0 ? v : 100; };
    var KEY = 'fp.settings';
    function load() {
        var s = FP.ls.getJSON(KEY, null);
        if (s && typeof s === 'object') return s;
        var p = FP.ls.getJSON('profile', null), old = p && p.settings && p.settings.interfaceScale;
        s = { interfaceScale: FP.normScale(Number(old)) };
        if (old != null) FP.ls.setJSON(KEY, s);
        return s;
    }
    FP.settings = {
        get: function (k) { var s = load(); return s[k] !== undefined ? s[k] : (k === 'interfaceScale' ? 100 : k === 'traducaoAparelho' ? true : undefined); },
        set: function (k, v) { var s = load(); s[k] = v; FP.ls.setJSON(KEY, s); FP.emit('settings', k); }
    };
    function walk(rules, f) {
        Array.prototype.forEach.call(rules, function (r) { if (r instanceof CSSMediaRule) f(r); if (r.cssRules) walk(r.cssRules, f); });
    }
    FP.applyScale = function (pct) {
        var sc = FP.normScale(Number(pct)) / 100;
        if (sc === FP.scale) return;
        Array.prototype.forEach.call(document.styleSheets, function (sh) {
            var rules; try { rules = sh.cssRules; } catch (e) { return; }
            walk(rules, function (r) {
                if (!orig.has(r)) orig.set(r, r.media.mediaText);
            });
        });
        orig.forEach(function (text, r) { r.media.mediaText = text.replace(/((?:min|max)-(?:width|height):\s*)([\d.]+)px/g, function (m, a, n) { return a + (Number(n) * sc) + 'px'; }); });
        FP.scale = sc;
        document.documentElement.style.zoom = sc === 1 ? '' : String(sc);
        document.documentElement.style.setProperty('--interface-scale', String(sc));
        w.dispatchEvent(new Event('resize'));
    };
    function cur() { return FP.settings.get('interfaceScale'); }
    FP.applyScale(cur());
    FP.on('settings', function (k) { if (k === 'interfaceScale') FP.applyScale(cur()); });
})(window);
