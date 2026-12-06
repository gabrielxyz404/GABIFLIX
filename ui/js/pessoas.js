// Fotos do elenco e da realização, sem chave nem servidor nosso: a Wikipédia (API pública, com CORS) devolve a miniatura da página da pessoa.
// Um só pedido em lote por ficha (até 12 nomes); só vale a página que for de uma pessoa do cinema/TV (descrição "actor", "director"... e não "desambiguação").
// Resultado em memória e num LRU pequeno do localStorage (por nome), com validade longa para acertos e curta para falhas. Contrato igual para a TV: tools/elenco-fotos/CONTRATO.md
(function (w) {
    'use strict';
    var FP = w.FP, KEY = 'fp.pp1', MAX = 240, HIT_MS = 30 * 864e5, MISS_MS = 3 * 864e5;
    var API = 'https://en.wikipedia.org/w/api.php';
    var mem = {}, waiters = {}, loaded = false, store = { o: [], m: {} }, saveT = 0, inflight = {};
    // descrição curta da Wikidata ("Australian actor and singer (born 1968)"): só pessoas do ecrã
    var PERSON = /\b(actor|actress|actors|director|filmmaker|film[- ]maker|producer|screenwriter|writer|comedian|presenter|host|singer|musician|rapper|model|voice|stunt|stuntman|cinematographer|composer|personality|performer|dancer|athlete|boxer|martial artist|wrestler|footballer|player|born \d{4})\b|\(\d{4}\s*[-–]\s*\d{0,4}\)/i;
    var NOTPERSON = /\b(film|movie|series|television series|tv series|album|song|novel|band|episode|disambiguation|topics referred)\b(?!\s*(maker|director|producer))/i;
    FP.people = { isPerson: isPerson, key: key, cached: cached, resolve: resolve, hint: hint };

    function key(n) { return String(n || '').trim().toLowerCase(); }
    function isPerson(desc, disamb) {
        if (disamb) return false;
        desc = String(desc || ''); if (!desc) return false;
        if (/^\d{4}\s/.test(desc) || /\b(film|movie|series|album|song|novel)\s+(by|directed|from|starring)\b/i.test(desc)) return false;
        return PERSON.test(desc) || !NOTPERSON.test(desc) && /\bborn\b/i.test(desc);
    }
    function load() {
        if (loaded) return; loaded = true;
        var s = FP.ls.getJSON(KEY, null); if (!s || !Array.isArray(s.o) || !s.m) return;
        var now = Date.now(); store = s;
        s.o.forEach(function (k) { var e = s.m[k]; if (e && now - e[1] < (e[0] ? HIT_MS : MISS_MS)) mem[k] = e[0]; });
    }
    function put(k, url) {
        mem[k] = url;
        var e = store.m[k]; store.o = store.o.filter(function (x) { return x !== k; }); store.o.push(k); store.m[k] = [url, Date.now()];
        while (store.o.length > MAX) delete store.m[store.o.shift()];
        if (!saveT) saveT = setTimeout(function () { saveT = 0; FP.ls.setJSON(KEY, store); }, 800);
    }
    // undefined = por saber; '' = sem foto; senão o endereço
    function cached(name) { load(); return mem[key(name)]; }
    function api(titles, cb) {
        var u = API + '?action=query&format=json&origin=*&redirects=1&prop=pageimages%7Cdescription%7Cpageprops&ppprop=disambiguation&piprop=thumbnail&pithumbsize=185&titles=' + encodeURIComponent(titles.join('|'));
        var ctl = typeof AbortController === 'function' ? new AbortController() : null, to = setTimeout(function () { if (ctl) ctl.abort(); }, 7000);
        var opt = { credentials: 'omit' }; if (ctl) opt.signal = ctl.signal; opt.priority = 'low';
        fetch(u, opt).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }).then(function (j) { clearTimeout(to); cb(j && j.query ? j.query : {}); }, function () { clearTimeout(to); cb(null); });
    }
    // título pedido -> { url, person, missing }
    function parse(q) {
        var alias = {}, out = {};
        (q.normalized || []).forEach(function (n) { alias[n.from] = n.to; });
        (q.redirects || []).forEach(function (n) { alias[n.from] = n.to; });
        var byTitle = {}; Object.keys(q.pages || {}).forEach(function (id) { var p = q.pages[id]; byTitle[p.title] = p; });
        return function (t) {
            var seen = 0, x = t; while (alias[x] && seen++ < 4) x = alias[x];
            var p = byTitle[x]; if (!p || p.missing !== undefined) return { missing: true };
            var th = p.thumbnail && /^https:\/\//.test(p.thumbnail.source || '') ? p.thumbnail.source : '';
            return { url: th, person: isPerson(p.description, !!(p.pageprops && p.pageprops.disambiguation)) };
        };
    }
    var SUFFIX = [' (actor)', ' (actress)', ' (director)', ' (filmmaker)'];
    // names -> cb(name, url) por cada nome que ganhar foto (já em cache: chama logo, sem pedido)
    function resolve(names, cb) {
        load();
        var todo = [], seen = {};
        names.forEach(function (n) {
            n = String(n || '').trim(); var k = key(n); if (!k || seen[k]) return; seen[k] = 1;
            var c = mem[k];
            if (c) { cb(n, c); return; }
            if (c === '') return;
            if (/[^\u0000-ɏḀ-ỿ.'’\- ]/.test(n)) { put(k, ''); return; }   // só nomes em alfabeto latino: a Wikipédia em inglês não os acharia
            todo.push(n);
        });
        todo = todo.slice(0, 12); if (!todo.length) return;
        var run = todo.filter(function (n) { if (inflight[key(n)]) { (waiters[key(n)] = waiters[key(n)] || []).push(cb); return false; } inflight[key(n)] = 1; return true; });
        if (!run.length) return;
        function done(n, url) { var k = key(n); delete inflight[k]; put(k, url || ''); if (url) { cb(n, url); (waiters[k] || []).forEach(function (f) { f(n, url); }); } delete waiters[k]; }
        api(run, function (q) {
            if (!q) { run.forEach(function (n) { delete inflight[key(n)]; }); return; }   // falha de rede: não grava (tenta de novo da próxima vez)
            var look = parse(q), retry = [];
            run.forEach(function (n) {
                var r = look(n);
                if (r.person && r.url) done(n, r.url);
                else if (r.missing) done(n, '');
                else if (!r.person) retry.push(n);   // desambiguação ou página de outra coisa: tenta "Nome (actor)" e parecidos
                else done(n, '');
            });
            if (!retry.length) return;
            var titles = []; retry.forEach(function (n) { SUFFIX.forEach(function (s) { titles.push(n + s); }); });
            api(titles.slice(0, 48), function (q2) {
                if (!q2) { retry.forEach(function (n) { delete inflight[key(n)]; }); return; }
                var l2 = parse(q2);
                retry.forEach(function (n) {
                    var url = ''; for (var i = 0; i < SUFFIX.length && !url; i++) { var r = l2(n + SUFFIX[i]); if (r.person && r.url) url = r.url; }
                    done(n, url);
                });
            });
        });
    }
    // aquece a imagem (a ficha só a pinta quando o separador aparecer) sem pesar no arranque
    function hint(url) { try { var i = new Image(); i.decoding = 'async'; i.referrerPolicy = 'no-referrer'; i.src = url; } catch (e) {} }
})(window);
