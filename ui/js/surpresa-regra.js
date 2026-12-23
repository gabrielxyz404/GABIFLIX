// «Surpresa»: a regra da escolha (pura, sem rede nem ecrã). Espelho de tv/SurpresaRegra.java: os dois lados leem os mesmos casos em tools/surpresa-test/casos.json.
(function (root) {
    'use strict';
    var R = {};
    R.LATER_CHANCE = 0.2;   // de vez em quando sai um título do próprio Mais tarde

    // já visto (nem que seja um bocado): nunca volta a sair
    R.seen = function (st) {
        st = st || {};
        return st.timesWatched > 0 || st.flaggedWatched > 0 || st.timeWatched > 0 || st.timeOffset > 0 || st.overallTimeWatched > 0 || !!(st.watched && st.watched !== 'null');
    };
    function names(v) {
        var out = [];
        (Array.isArray(v) ? v : (v ? [v] : [])).forEach(function (x) { x = String(x).trim().toLowerCase(); if (x && out.indexOf(x) < 0) out.push(x); });
        return out;
    }
    function shared(a, b) { return names(a).filter(function (x) { return names(b).indexOf(x) >= 0; }).length; }
    function year(m) { var y = String(m.releaseInfo || m.year || ''); return /^\d{4}/.test(y) ? +y.slice(0, 4) : 0; }
    // já estreou? com a data, vale a data; só com o ano: anos passados sim; o ano corrente (ou sem ano) só com nota no IMDb
    R.released = function (m, today) {
        var d = String(m.released || '').slice(0, 10);
        if (d.length === 10) return d <= today;
        var y = year(m), now = +today.slice(0, 4);
        if (y && y < now) return true;
        if (y > now) return false;
        return parseFloat(m.imdbRating) > 0;
    };
    function profile(seeds) {
        var p = { genres: {}, cast: {}, director: {}, n: Math.max(1, seeds.length) };
        seeds.forEach(function (s) { ['genres', 'cast', 'director'].forEach(function (k) { names(s[k]).forEach(function (x) { p[k][x] = (p[k][x] || 0) + 1; }); }); });
        return p;
    }
    function weight(p, m) {
        var g = 0, c = 0, d = 0;
        names(m.genres).forEach(function (x) { g += (p.genres[x] || 0) / p.n; });
        names(m.cast).forEach(function (x) { if (p.cast[x]) c++; });
        names(m.director).forEach(function (x) { if (p.director[x]) d = 1; });
        var w = 0.05 + g + 1.5 * d + 0.5 * Math.min(3, c);
        return w * w;
    }
    // «Porque viste X»: só um título que tenha mesmo em comum realizador, elenco ou pelo menos dois géneros
    function because(seeds, kind, m) {
        var best = null, top = 0;
        seeds.forEach(function (s) {
            if (s.kind !== kind || s.id === m.id || !s.name) return;
            var d = shared(s.director, m.director), c = shared(s.cast, m.cast), g = shared(s.genres, m.genres);
            if (!d && !c && g < 2) return;
            var sc = 3 * d + 2 * c + g;
            if (sc > top) { top = sc; best = s.name; }
        });
        return best;
    }
    // q = { seeds, cands, exclude: [ids], today: 'AAAA-MM-DD', r1, r2 } -> { id, from: 'later' | 'history' | 'popular', seen, later } ou null
    R.pick = function (q) {
        var no = {}, later = [], other = [], seeds = q.seeds || [];
        (q.exclude || []).forEach(function (id) { no[id] = 1; });
        (q.cands || []).forEach(function (m) {
            if (!m || !m.id || !m.name || no[m.id] || !R.released(m, q.today)) return;
            no[m.id] = 1;
            (m.later ? later : other).push(m);
        });
        var fromLater = later.length > 0 && (q.r1 < R.LATER_CHANCE || !other.length), pool = fromLater ? later : other;
        if (!pool.length) return null;
        var p = profile(seeds), ws = pool.map(function (m) { return weight(p, m); }), sum = 0, i, acc = 0;
        ws.forEach(function (x) { sum += x; });
        for (i = 0; i < pool.length - 1; i++) { acc += ws[i]; if (q.r2 * sum < acc) break; }
        var m = pool[i];
        return { id: m.id, from: fromLater ? 'later' : seeds.length ? 'history' : 'popular', seen: because(seeds, 'seen', m), later: fromLater ? null : because(seeds, 'later', m) };
    };
    if (typeof module === 'object' && module.exports) module.exports = R; else (root.FP = root.FP || {}).surpresaRegra = R;
})(this);
