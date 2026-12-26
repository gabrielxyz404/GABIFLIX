// Catálogos do FramePlay (data/*.json, gerados todo dia), sinopses em português e "em que serviços está". Atrás deste módulo para a metainformação própria entrar depois.
(function (w) {
    'use strict';
    var FP = w.FP, homes = {}, shards = FP.lru(8), idsets = {}, homeObjs = {}, destP = null;   // sinopses: no máximo 8 fragmentos de 52 kB em memória (os outros voltam a pedir-se, da cache do navegador)
    function get(file) { return FP.json(FP.DATA + file + '.json?v=' + FP.dataVer); }

    // Início de um serviço: { top10, movie, series, genres: [{code, title, metas}], brMovie, brSeries }
    function home(svc) {
        if (svc === 'cinemateca') {   // quatro listas num só pedido, guardado como os outros serviços (só se perde se tudo falhou)
            if (!homes.cinemateca) {
                homes.cinemateca = Promise.all(['cine-cinemas', 'cine-classicos', 'cine-movie', 'cine-series'].map(function (f) { return get(f).then(function (d) { return d.metas || []; }, function () { return []; }); }))
                    .then(function (r) {
                        if (!r[0].length && !r[1].length && !r[2].length && !r[3].length) delete homes.cinemateca;
                        return { cine: true, cinemas: r[0], classicos: r[1], movie: r[2], series: r[3] };
                    });
            }
            return homes.cinemateca;
        }
        if (!homes[svc]) { homes[svc] = get(svc + '-home'); homes[svc].then(function (h) { homeObjs[svc] = h; }, function () { delete homes[svc]; }); }
        return homes[svc];
    }
    // o destaque de hoje de cada serviço (muda todos os dias): sai de data/destaques.json (2 kB, gerado com os catálogos); sem ele (ou sem o serviço nele) usa o início do serviço, como antes
    function destaques() {
        if (!destP) destP = get('destaques').then(function (d) { return d && typeof d === 'object' && !Array.isArray(d) ? d : {}; }, function () { return {}; });
        return destP;
    }
    function trendFromHome(svc) {
        return home(svc).then(function (h) {
            var list = h.cine ? h.cinemas : (h.top10 || []).concat(h.movie || []).concat(h.series || []);
            return list.filter(function (x) { return x && x.id && x.name && (x.background || /^tt/.test(x.id)); })[0] || null;
        }).catch(function () { return null; });
    }
    function trend(svc) {
        if (svc === 'cinemateca') return trendFromHome(svc);
        return destaques().then(function (d) { var m = d[svc]; return m && m.id && m.name ? m : trendFromHome(svc); });
    }
    function ptDesc(id) {
        var k = (String(id).match(/(\d\d)$/) || [])[1];
        if (!k) return Promise.resolve(null);
        var sp = shards.get(k);
        if (!sp) { sp = get('desc/' + k); shards.set(k, sp); sp.catch(function () { shards.del(k); }); }
        return sp.then(function (d) { return d[id] || null; }, function () { return null; });
    }
    // ---------- língua da app ≠ português: nome internacional (inglês) e sinopse/episódios na língua escolhida ----------
    // Nome: o catálogo e o índice trazem «en» (só quando difere do português); FP.nm(m) devolve-o fora do português e o nome de sempre no português ou sem «en».
    FP.nm = function (o) {
        if (!o) return '';
        var n = o.name || '', e;
        if (FP.lang() === 'pt') { e = ix.map && ix.map[o.id || o._id]; return (e && e.name) || n; }   // o que está guardado em Mais tarde pode ter o nome antigo (do Brasil)
        e = o.en || (ix.map && (ix.map[o.id || o._id] || {}).en);
        return e || n;
    };
    // Sinopse: o addon público TMDB (sem chave) devolve a ficha na língua pedida, com os nomes e sinopses dos episódios. Só para es/fr/de (o Cinemeta já é inglês).
    // Devolve { description, eps: { 'temporada:episódio': { name, overview } } } ou null (língua inglesa/portuguesa, erro, tempo esgotado: quem chama usa o inglês do Cinemeta).
    var LOCT = { es: 'es-ES', fr: 'fr-FR', de: 'de-DE' }, LOC_BASE = 'https://tmdb.elfhosted.com/', locMem = {}, locBad = {};
    function loc(type, id) {
        var lg = FP.lang(), k = lg + '/' + type + '/' + id;
        if (!LOCT[lg] || !/^tt\d+$/.test(String(id)) || (type !== 'movie' && type !== 'series')) return Promise.resolve(null);
        if (locMem[k]) return locMem[k];
        if (locBad[lg] && Date.now() < locBad[lg]) return Promise.resolve(null);   // a fonte falhou há pouco: não insiste a cada título
        var url = LOC_BASE + encodeURIComponent('{"language":"' + LOCT[lg] + '"}') + '/meta/' + type + '/' + id + '.json';
        locMem[k] = FP.fetchJSON(url, { timeout: 6000 }).then(function (d) {
            var m = d && d.meta; if (!m) return null;
            var eps = {}, any = false;
            (m.videos || []).forEach(function (v) {
                var nm = String(v.name || v.title || '').trim(), ov = String(v.overview || v.description || '').trim();
                if (v.season == null || v.episode == null || !(nm || ov)) return;
                eps[v.season + ':' + v.episode] = { name: nm, overview: ov }; any = true;
            });
            var desc = String(m.description || '').trim();
            return desc || any ? { description: desc, eps: eps } : null;
        }).catch(function () { locBad[lg] = Date.now() + 60000; return null; }).then(function (r) { if (!r) delete locMem[k]; return r; });
        return locMem[k];
    }
    // serviços em que o título está (listas de códigos); lista vazia = fora dos serviços
    function where(id) {
        return Promise.all(FP.SERVICES.filter(function (s) { return s.id !== 'cinemateca'; }).map(function (s) {
            if (!idsets[s.id]) { idsets[s.id] = get(s.id + '-ids').then(function (a) { var o = {}; a.forEach(function (i) { o[i] = 1; }); return o; }); idsets[s.id].catch(function () { delete idsets[s.id]; }); }
            return idsets[s.id].then(function (o) { return o[id] ? s : null; });
        })).then(function (l) { return l.filter(Boolean); });
    }
    // inícios já carregados (sem pedir nada): servem de candidatos imediatos aos Semelhantes
    function homesNow() { return Object.keys(homeObjs).map(function (k) { return homeObjs[k]; }); }

    // ---------- índice de títulos em português (data/search-index.json): UM só, partilhado pela Pesquisa e pelo Mais Tarde ----------
    // Uma ida à rede, uma análise e uma cópia em memória. Dois estados úteis: «mapa» (os títulos por código, logo depois da análise) e «pronto» (também o texto
    // normalizado de cada um, montado por fatias de ~6 ms: de uma vez, a Pesquisa congelava o telemóvel). Se o pedido falhar, o estado volta ao início e o pedido
    // seguinte tenta de novo, com espera crescente (1,5 s, 3 s, 6 s... até 30 s); quem esperava é avisado também no erro (e vê indexNow()/indexMap() vazios).
    var ix = { st: '', ents: null, map: null, fails: 0, next: 0, timer: 0, wmap: [], wfull: [] };
    function norm(s) {
        try { return String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, ' ').trim(); }
        catch (e) { return String(s || '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim(); }
    }
    function ixFlush(l) { ix[l].splice(0).forEach(function (f) { try { f(); } catch (e) {} }); }
    function ixStart() {
        ix.timer = 0;
        if (ix.st) return;
        ix.st = 'loading';
        FP.json(FP.DATA + 'search-index.json?v=' + FP.dataVer, { timeout: 15000 }).then(function (d) {
            var rows = (d && d.t) || [], out = new Array(rows.length), map = Object.create(null), i, r, p;
            for (i = 0; i < rows.length; i++) {
                r = rows[i]; p = r[4] || '';
                if (/^jw\d+$/.test(p)) p = 'https://images.justwatch.com/poster/' + p.slice(2) + '/s332/img';
                map[r[0]] = out[i] = { id: r[0], type: r[1] === 's' ? 'series' : 'movie', name: r[2], en: r[5] || '', br: r[6] || '', releaseInfo: r[3] || '', poster: p, n: '', x: '', ns: null };
            }
            ix.ents = out; ix.map = map; ix.st = 'map'; ix.fails = 0; ixFlush('wmap');
            i = 0;
            (function slice() {
                var t0 = performance.now();
                while (i < out.length) {
var o = out[i++], pt = norm(o.name), en = o.en ? norm(o.en) : '', br = o.br ? norm(o.br) : '';
                    o.ns = [pt, en, br]; o.n = ' ' + pt + ' ' + (en ? en + ' ' : '') + (br ? br + ' ' : '');   // a pesquisa acha pelo nome português, pelo internacional e pelo brasileiro
                    if ((i & 63) === 0 && performance.now() - t0 > 6) break;
                }
                if (i < out.length) { setTimeout(slice, 0); return; }
                ix.st = 'ready'; ixFlush('wfull');
            })();
        }).catch(function () {
            ix.st = ''; ix.fails++; ix.next = Date.now() + Math.min(30000, 1500 * Math.pow(2, ix.fails - 1));
            ixFlush('wmap'); ixFlush('wfull');
        });
    }
    // cb() quando o índice está pronto (full) ou, sem full, quando já há mapa por código; também no erro
    function indexLoad(cb, full) {
        if (ix.st === 'ready' || (!full && ix.st === 'map')) { cb(); return; }
        ix[full ? 'wfull' : 'wmap'].push(cb);
        if (ix.st || ix.timer) return;
        var wait = ix.next - Date.now();
        if (wait > 0) ix.timer = setTimeout(ixStart, wait); else ixStart();
    }
    // os nomes nas outras línguas e as sagas (data/pesquisa-nomes.json), só para a Pesquisa: cb(grupos) com o índice pronto. Se o ficheiro falhar, pesquisa-se só com o índice
    var nm = { st: '', G: null, w: [] };
    function nomes(cb) {
        if (nm.st === 'ready') { cb(nm.G); return; }
        nm.w.push(cb);
        if (nm.st) return;
        nm.st = 'loading';
        var got = FP.json(FP.DATA + 'pesquisa-nomes.json?v=' + FP.dataVer, { timeout: 12000 }).catch(function () { return null; });
        indexLoad(function () {
            got.then(function (d) {
                var ok = d && d.g && ix.st === 'ready', k, e;
                if (ok) { for (k in d.n) { e = ix.map[k]; if (e) e.x = '|' + d.n[k] + '|'; } nm.G = FP.pesquisaRegra.grupos(d.g); }
                nm.st = ok ? 'ready' : '';
                nm.w.splice(0).forEach(function (f) { try { f(nm.G || FP.pesquisaRegra.grupos([])); } catch (x) {} });
            });
        }, true);
    }
    // a rede voltou: quem espera pelo índice não precisa de esperar pelo fim da espera crescente
    w.addEventListener('online', function () { if (ix.st || !(ix.wmap.length + ix.wfull.length)) return; ix.next = 0; clearTimeout(ix.timer); ix.timer = 0; ixStart(); });
    FP.data = { index: indexLoad, nomes: nomes, indexNow: function () { return ix.st === 'ready' ? ix.ents : null; }, indexMap: function () { return ix.map; }, norm: norm,  home: home, homesNow: homesNow, trend: trend, ptDesc: ptDesc, loc: loc, where: where };
})(window);
