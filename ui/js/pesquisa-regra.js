// Regra da pesquisa em qualquer língua: o que se escreveu -> os termos que se procuram. «homem aranha», «spider man», «uomo ragno» e «homen aranha» (com gralha)
// dão os mesmos termos, e por isso os mesmos resultados. Os nomes vêm de data/pesquisa-nomes.json (tools/build-nomes-pesquisa.py).
// Sem rede nem ecrã: é a mesma regra de tv/PesquisaRegra.java, com os casos partilhados em tools/pesquisa-test/casos.json.
(function (root, make) {
    if (typeof module === 'object' && module.exports) module.exports = make(); else { root.FP = root.FP || {}; root.FP.pesquisaRegra = make(); }
})(typeof self !== 'undefined' ? self : this, function () {
    'use strict';
    var ART = {};
    'a o as os um uma the an el la le les los las l der die das il lo gli i'.split(' ').forEach(function (x) { ART[x] = 1; });
    // tudo aqui já vem normalizado (minúsculas, sem acentos nem pontuação, um espaço entre palavras)
    function semArtigo(n) { var i = n.indexOf(' '); return i > 0 && ART[n.slice(0, i)] === 1 ? n.slice(i + 1) : n; }
    function chave(n) { return semArtigo(n).split(' ').join(''); }

    // distância com trocas de letras vizinhas («ohmem»); passa de max: devolve max + 1
    function dist(a, b, max) {
        var n = a.length, m = b.length, i, j;
        if (Math.abs(n - m) > max) return max + 1;
        var p2 = [], p = [], c;
        for (j = 0; j <= m; j++) p[j] = j;
        for (i = 1; i <= n; i++) {
            c = [i]; var low = i;
            for (j = 1; j <= m; j++) {
                var v = Math.min(p[j] + 1, c[j - 1] + 1, p[j - 1] + (a.charCodeAt(i - 1) === b.charCodeAt(j - 1) ? 0 : 1));
                if (i > 1 && j > 1 && a.charCodeAt(i - 1) === b.charCodeAt(j - 2) && a.charCodeAt(i - 2) === b.charCodeAt(j - 1)) v = Math.min(v, p2[j - 2] + 1);
                c[j] = v; if (v < low) low = v;
            }
            if (low > max) return max + 1;
            p2 = p; p = c;
        }
        return p[m];
    }
    function folga(len) { return len >= 11 ? 2 : len >= 6 ? 1 : 0; }   // gralhas que se perdoam: nenhuma em nomes curtos («batman» ≠ «bateman» fica a 1, «dark» ≠ «dart»)

    // grupos do ficheiro -> { por: chave -> grupo, ks: [[chave, grupo], ...] }
    function grupos(g) {
        var por = Object.create(null), ks = [], de = Object.create(null);   // de: código do título -> as sagas dele
        (g || []).forEach(function (r) {
            var o = { t: r[0] || [], ids: r[2] || [] };
            if (!o.t.length) return;
            o.ids.forEach(function (x) { (de[x] = de[x] || []).push(o); });
            o.t.concat(r[1] || []).forEach(function (x) { var k = chave(x); if (k && !por[k]) { por[k] = o; ks.push([k, o]); } });
        });
        return { por: por, ks: ks, de: de };
    }

    // 0 = nome igual, 1 = começa assim, 2 = cada palavra começa uma palavra do nome, 3 = está dentro do nome (3+ letras), -1 = não serve.
    // e.n: « nome inglês brasileiro »; e.x: «|nome|nome|», as outras línguas (cada nome por si: as palavras não se misturam de uma língua para outra)
    function nota(e, q, tokens) {
        var n = e.n, x = e.x || '', k;
        if (n === ' ' + q + ' ' || (e.ns && e.ns.indexOf(q) >= 0) || x.indexOf('|' + q + '|') >= 0) return 0;
        if (n.indexOf(' ' + q) === 0 || x.indexOf('|' + q) >= 0) return 1;
        var pre = true, ins = q.length >= 3;
        for (k = 0; k < tokens.length; k++) { if (n.indexOf(' ' + tokens[k]) < 0) pre = false; if (n.indexOf(tokens[k]) < 0) ins = false; }
        if (pre) return 2;
        if (x && x.indexOf(tokens[0]) >= 0) {
            var seg = x.split('|');
            for (var i = 0; i < seg.length; i++) {
                var s = ' ' + seg[i], ok = seg[i].length > 0;
                for (k = 0; ok && k < tokens.length; k++) if (s.indexOf(' ' + tokens[k]) < 0) ok = false;
                if (ok) return 2;
            }
        }
        return ins ? 3 : -1;
    }

    // «t» aparece em «s» como palavras inteiras seguidas (s: « … » ou «|…|…|»)
    function inteiro(s, t) {
        for (var i = s.indexOf(t); i >= 0; i = s.indexOf(t, i + 1)) {
            var a = i ? s.charAt(i - 1) : ' ', b = i + t.length < s.length ? s.charAt(i + t.length) : ' ';
            if ((a === ' ' || a === '|') && (b === ' ' || b === '|')) return true;
        }
        return false;
    }
    // para um nome reconhecido: 0 = nome igual, 1 = começa por ele, 2 = tem-no inteiro; nada de palavras soltas («inside out» não é «out … inside»)
    // (o nome inglês da saga vale em todas as línguas; os outros só no nome português, inglês e brasileiro: «Vice-versa» é «Inside Out» em França e outros filmes noutros sítios)
    function notaNome(e, t, st, todas) {
        var n = e.n, x = todas ? e.x || '' : '';
        if (n === ' ' + t + ' ' || (e.ns && e.ns.indexOf(t) >= 0) || x.indexOf('|' + t + '|') >= 0) return 0;
        if (n.indexOf(' ' + t + ' ') === 0 || x.indexOf('|' + t + ' ') >= 0) return 1;
        return inteiro(n, st) || inteiro(x, st) ? 2 : -1;
    }

    function nomes(e) { return (e.ns || []).concat((e.x || '').split('|')).filter(Boolean); }
    // o título com este nome, em qualquer língua (o 1.º do índice, que é o mais popular); max > 0: aceita gralhas
    function titulo(idx, k, max) {
        var best = null, bd = max + 1;
        for (var i = 0; i < idx.length; i++) {
            var ns = nomes(idx[i]), p = (idx[i].ns || []).filter(Boolean).length;
            for (var j = 0; j < ns.length; j++) {
                if (Math.abs(ns[j].length - k.length) > max + 12) continue;
                var c = chave(ns[j]);
                if (c === k && (j < p || k.length >= 8 || semArtigo(ns[j]).indexOf(' ') > 0)) return idx[i];   // uma palavra curta noutra língua não chega («La casa» é «Evil Dead» em Itália)
                if (max && c.length >= 6) { var d = dist(k, c, bd - 1); if (d < bd) { bd = d; best = idx[i]; } }
            }
        }
        return best;
    }
    function uniq(l) { var s = {}; return l.filter(function (x) { if (!x || s[x]) return false; s[x] = 1; return true; }); }
    // os nomes da saga que servem para procurar: o inglês e os outros, menos os de uma palavra curta, que querem dizer mil coisas («La casa» = «Evil Dead» em Itália)
    function daSaga(o) { return o.t.filter(function (x, i) { var s = semArtigo(x); return !i || s.indexOf(' ') > 0 || s.length >= 6; }); }
    function saga(o, q, fica) {
        var en = o.t[0];
        return { local: uniq(daSaga(o)), solto: fica ? q : '', fora: uniq([en].concat(fica ? [q] : [])), ids: o.ids, como: 'saga' };
    }
    function umTitulo(e, q, G, fica) {
        var en = e.ns[1] || e.ns[0], g = G.por[chave(en)], l = uniq([en, e.ns[0]]), k = chave(q);
        if (g) return saga(g, q, false);
        var outro = fica && l.every(function (x) { return chave(x) !== k; });   // escrito noutra língua: procura-se também tal como está
        if (!outro) l = l.map(function (x) { return chave(x) === k ? q : x; });   // «star», não «the star»
        var uma = semArtigo(q).indexOf(' ') < 0;   // uma palavra só («friends»): primeiro os títulos com ela, depois os do outro nome
        return { local: uma ? uniq(l).sort(function (a, b) { return (chave(b) === k) - (chave(a) === k); }) : uniq(l), solto: outro ? q : '', fora: uniq(l.concat(outro ? [q] : [])), ids: [e.id], como: uma ? 'palavra' : 'titulo' };
    }

    /**
     * q: o que se escreveu, normalizado; idx: [{id, ns: [português, inglês, brasileiro], n, x}]; G: grupos().
     * local: os nomes a procurar no índice, inteiros; solto: o que se procura palavra a palavra; fora: os que se pedem aos serviços (o inglês primeiro); ids: títulos que entram sempre (os da saga);
     * como: 'saga', 'titulo', 'palavra' (um título de uma palavra só) ou '' (não se reconheceu: procura-se tal como está)
     */
    function termos(q, idx, G) {
        var nada = { local: [], solto: q, fora: [q], ids: [], como: '' }, k = chave(q), o, e, i, m;
        idx = idx || []; G = G || { por: {}, ks: [], de: {} };
        if (k.length < 2) return nada;
        o = G.por[k];
        e = titulo(idx, k, 0);
        // uma palavra só que não é o nome inglês pode ser uma palavra comum: se há um título com esse nome que não é da saga, ou vários que começam por ele («casa», «fera»),
        // não é a saga; senão é («carros», «vaiana»)
        var solta = !!o && semArtigo(q).indexOf(' ') < 0 && k !== chave(o.t[0]) && !/^\d+$/.test(k);
        if (solta) {
            var sq = semArtigo(q), en = semArtigo(o.t[0]), alheio = function (x) { return o.ids.indexOf(x.id) < 0 && !inteiro(x.n, en); };
            if (e && alheio(e)) o = null;
            else for (i = 0, m = 0; i < idx.length && o; i++) if (idx[i].n.indexOf(' ' + sq + ' ') === 0 && alheio(idx[i]) && ++m >= (sq.length < 6 ? 1 : 4)) o = null;
        }
        if (o) return saga(o, q, false);
        if (e) return umTitulo(e, q, G, true);
        m = q.match(/^(.+) (\d{1,2})$/);   // «uomo ragno 2» -> «spider man 2»
        if (m && (o = G.por[chave(m[1])])) { e = titulo(idx, chave(o.t[0] + ' ' + m[2]), 0); if (e) return umTitulo(e, q, G, false); }
        // «gru o maldisposto»: não é o nome da saga nem de nenhum título, mas há «Gru - O Maldisposto 2» e «3», da mesma saga
        o = null;
        for (i = 0; semArtigo(q).indexOf(' ') > 0 && i < idx.length && !o; i++) if (G.de[idx[i].id] && nomes(idx[i]).some(function (n) { return n.indexOf(q + ' ') === 0 && /^\d{1,2}$/.test(n.slice(q.length + 1)); })) o = G.de[idx[i].id][0];
        if (o) return saga(o, q, false);
        // ainda a escrever: já lá está a maior parte do nome de uma só saga («homem aran»)
        var donos = [];
        if (k.length >= 6) for (i = 0; i < G.ks.length; i++) if (G.ks[i][0].indexOf(k) === 0 && k.length >= G.ks[i][0].length * 0.7 && donos.indexOf(G.ks[i][1]) < 0) donos.push(G.ks[i][1]);
        if (donos.length === 1) return saga(donos[0], q, true);
        // gralhas: só quando o que se escreveu não é o começo de nenhum título
        var f = folga(k.length), tk = q.split(' ');
        if (!f) return nada;
        for (i = 0; i < idx.length; i++) { var s = nota(idx[i], q, tk); if (s === 0 || s === 1 || s === 2) return nada; }
        var bd = f + 1; o = null;
        for (i = 0; i < G.ks.length; i++) if (G.ks[i][0].length >= 6) { var d = dist(k, G.ks[i][0], bd - 1); if (d < bd) { bd = d; o = G.ks[i][1]; } }
        if (o) return saga(o, q, false);
        e = titulo(idx, k, f);
        return e ? umTitulo(e, q, G, false) : nada;
    }

    /** os títulos do índice para estes termos, os melhores primeiro (a ordem do índice, com os populares à frente, desempata) */
    function procurar(idx, T, limite) {
        var b = [[], [], [], []], ids = {}, ts = T.local.map(function (t) { return [t, semArtigo(t)]; }), q = T.solto.length >= 2 ? T.solto : '', tk = q.split(' ');
        T.ids.forEach(function (x) { ids[x] = 1; });
        for (var i = 0; (q || ts.length) && i < idx.length; i++) {
            var best = ids[idx[i].id] ? 2 : 9, j, s;
            for (j = 0; j < ts.length && best > 0; j++) { s = notaNome(idx[i], ts[j][0], ts[j][1], !j || T.como !== 'saga'); if (s === 0 && j && T.como === 'palavra') s = 1; if (s >= 0 && s < best) best = s; }
            if (q && best > 0) { s = nota(idx[i], q, tk); if (s >= 0 && s < best) best = s; }
            if (best < 9 && b[best].length < limite) b[best].push(idx[i]);
        }
        return b[0].concat(b[1], b[2], b[3]).slice(0, limite);
    }
    return { chave: chave, dist: dist, grupos: grupos, nota: nota, termos: termos, procurar: procurar };
});
