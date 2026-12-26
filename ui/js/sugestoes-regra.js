// Sugestões da Início: a regra da escolha (pura, sem rede nem ecrã; casos em tools/sugestoes-test). Todos os dias 5 títulos novos para cada perfil, a partir do que ele viu e do que guardou em
// «Mais tarde». Os mesmos dados dão sempre os mesmos 5. O que já saiu não volta (jaSairam).
(function (root) {
    'use strict';
    var R = {};
    R.N = 5;   // quantos por dia
    var POOL = 140, POOL_MIN = 60;          // de entre os que mais combinam com o perfil, quantos entram no sorteio do dia

    // 0 < x < 1, sempre o mesmo para o mesmo texto (FNV-1a baralhado, como em build-filas.mjs)
    R.hash = function (s) {
        var h = 2166136261, i;
        for (i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); }
        h ^= h >>> 15; h = Math.imul(h, 2246822507); h ^= h >>> 13; h = Math.imul(h, 3266489909); h ^= h >>> 16;
        return ((h >>> 0) + 0.5) / 4294967296;
    };
    function nomes(v) { return (v || []).map(function (x) { return String(x).trim().toLowerCase(); }).filter(Boolean); }
    function comum(a, b) { var n = 0; nomes(a).forEach(function (x) { if (nomes(b).indexOf(x) >= 0) n++; }); return n; }
    function diaMenos(dia, n) { return new Date(Date.parse(dia + 'T12:00:00Z') - n * 864e5).toISOString().slice(0, 10); }
    R.diaMenos = diaMenos;

    // géneros raros dizem mais do que os comuns: «drama» está em metade do catálogo
    function raridade(cands) {
        var c = {}, n = cands.length || 1; cands.forEach(function (m) { (m.g || []).forEach(function (g) { c[g] = (c[g] || 0) + 1; }); });
        return function (g) { return Math.log(1 + n / (1 + (c[g] || 0))); };
    }
    /** quanto um título combina com o perfil (sementes = o que viu e guardou, a mais recente primeiro) */
    function gosto(sementes, raro) {
        var g = {}, tot = 0, tipos = { movie: 1, series: 1 };
        sementes.forEach(function (s, i) { var p = 1 / (1 + i * 0.12) * (s.kind === 'later' ? 1.15 : 1); tot += p; tipos[s.type] = (tipos[s.type] || 0) + p; (s.g || []).forEach(function (x) { g[x] = (g[x] || 0) + p; }); });
        return function (m) {
            var base = 0.35 * Math.max(0, (m.n || 7) - 6.5);
            if (!tot) return 1 + base;
            var s = 0, k = 0; (m.g || []).forEach(function (x) { s += (g[x] || 0) / tot * raro(x); k++; });
            var pess = 0; sementes.forEach(function (o) { if (comum(o.d, m.d)) pess += 0.9; pess += 0.35 * Math.min(2, comum(o.c, m.c)); });
            return 0.05 + s / Math.sqrt(Math.max(1, k)) + Math.min(1.8, pess) + base + 0.3 * tipos[m.type] / (tipos.movie + tipos.series);
        };
    }
    /** a semente que melhor explica a sugestão: o mesmo realizador ou atores, ou os mesmos géneros (dois, ou todos os que o título tem) */
    R.porque = function (sementes, m) {
        var best = null, top = 0;
        sementes.forEach(function (s) {
            if (!s.name || s.id === m.id) return;
            var d = comum(s.d, m.d), c = comum(s.c, m.c), g = (s.g || []).filter(function (x) { return (m.g || []).indexOf(x) >= 0; }).length;
            if (!d && !c && g < 2 && g < (m.g || []).length) return;
            var v = 4 * d + 2 * c + g + (s.type === m.type ? 0.5 : 0);
            if (v > top) { top = v; best = { name: s.name, kind: s.kind }; }
        });
        return best;
    };
    // o sorteio de um dia: os que mais combinam têm mais peso; no máximo três com o mesmo género principal, para não saírem cinco iguais, e no máximo três do mesmo tipo: há sempre filmes e séries
    function sorteia(l, dia, perfil) {
        var livres = l, n0 = Math.max(POOL_MIN, Math.min(POOL, Math.floor(l.length * 0.12))), perto = livres.slice(0, n0);
        ['movie', 'series'].forEach(function (t) { var n = perto.filter(function (x) { return x.m.type === t; }).length; livres.slice(n0).forEach(function (x) { if (n < 20 && x.m.type === t) { n++; perto.push(x); } }); });   // quem só vê filmes também tem séries por onde escolher, e ao contrário
        // e alguns com outro género principal, para quem só vê terror não receber cinco de terror
        var c = {}, pr = null; perto.forEach(function (x) { var g = (x.m.g || [])[0]; c[g] = (c[g] || 0) + 1; if (pr === null || c[g] > c[pr]) pr = g; });
        var outros = perto.filter(function (x) { return (x.m.g || [])[0] !== pr; }).length; livres.forEach(function (x) { if (outros < 20 && (x.m.g || [])[0] !== pr && perto.indexOf(x) < 0) { outros++; perto.push(x); } });
        var ord = perto.map(function (x) { return { m: x.m, k: -Math.log(R.hash(dia + '|' + perfil + '|' + x.m.id)) / Math.pow(x.v, 3) }; }).sort(function (a, b) { return a.k - b.k; });
        var out = [], conta = {}, tipo = {};
        [[3, 3], [9, 3], [9, 9]].forEach(function (max) { ord.forEach(function (x) { var g = (x.m.g || [])[0], t = x.m.type; if (out.length < R.N && out.indexOf(x.m) < 0 && (conta[g] || 0) < max[0] && (tipo[t] || 0) < max[1]) { conta[g] = (conta[g] || 0) + 1; tipo[t] = (tipo[t] || 0) + 1; out.push(x.m); } }); });
        return out;
    }
    /** o que já foi sugerido a este perfil não volta: hist = { id: dia em que saiu (número do dia) }. Só quando a lista está quase gasta voltam os mais antigos. -> ids a deixar de fora hoje */
    R.jaSairam = function (hist, hoje, total) {
        var l = Object.keys(hist || {}).filter(function (id) { return hist[id] < hoje; }).sort(function (a, b) { return hist[b] - hist[a] || (a < b ? -1 : 1); });
        return l.slice(0, Math.max(0, total - R.RESERVA));
    };
    R.RESERVA = 200;   // títulos que ficam sempre por onde escolher
    /** q = { cands, sementes: [{ id, type, name, kind: 'seen' | 'later', g, d, c }], fora: [ids já vistos, a meio ou guardados], perfil, dia: 'AAAA-MM-DD' } -> [{ m, porque }] */
    R.escolhe = function (q) {
        var fora = {}, se = q.sementes || []; (q.fora || []).forEach(function (id) { fora[id] = 1; }); se.forEach(function (s) { fora[s.id] = 1; });
        var cands = (q.cands || []).filter(function (m) { return m && m.id && m.name && !fora[m.id]; }), f = gosto(se, raridade(q.cands || []));
        var l = cands.map(function (m) { return { m: m, v: f(m) }; }).sort(function (a, b) { return b.v - a.v || (a.m.id < b.m.id ? -1 : 1); });
        var res = sorteia(l, q.dia, q.perfil || '');
        return res.map(function (m) { return { m: m, porque: R.porque(se, m) }; });
    };
    if (typeof module === 'object' && module.exports) module.exports = R; else (root.FP = root.FP || {}).sugestoesRegra = R;
})(this);
