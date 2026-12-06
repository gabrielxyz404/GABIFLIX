// Catálogos do FramePlay (data/*.json, gerados todo dia), sinopses em português e "em que serviços está". Atrás deste módulo para a metainformação própria entrar depois.
(function (w) {
    'use strict';
    var FP = w.FP, homes = {}, shards = {}, idsets = {}, homeObjs = {};
    function get(file) { return FP.json(FP.DATA + file + '.json?v=' + FP.dataVer); }

    // Início de um serviço: { top10, movie, series, genres: [{code, title, metas}], brMovie, brSeries }
    function home(svc) {
        if (svc === 'cinemateca') {
            return Promise.all(['cine-cinemas', 'cine-classicos', 'cine-movie', 'cine-series'].map(function (f) { return get(f).then(function (d) { return d.metas || []; }, function () { return []; }); }))
                .then(function (r) { return { cine: true, cinemas: r[0], classicos: r[1], movie: r[2], series: r[3] }; });
        }
        if (!homes[svc]) { homes[svc] = get(svc + '-home'); homes[svc].then(function (h) { homeObjs[svc] = h; }, function () { delete homes[svc]; }); }
        return homes[svc];
    }
    // o primeiro título em alta com imagem (destaque da Início)
    function trend(svc) {
        return home(svc).then(function (h) {
            var list = h.cine ? h.cinemas : (h.top10 || []).concat(h.movie || []).concat(h.series || []);
            return list.filter(function (x) { return x && x.id && x.name && (x.background || /^tt/.test(x.id)); })[0] || null;
        }).catch(function () { return null; });
    }
    function ptDesc(id) {
        var k = (String(id).match(/(\d\d)$/) || [])[1];
        if (!k) return Promise.resolve(null);
        if (!shards[k]) { shards[k] = get('desc/' + k); shards[k].catch(function () { delete shards[k]; }); }
        return shards[k].then(function (d) { return d[id] || null; }, function () { return null; });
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
    FP.data = { home: home, homesNow: homesNow, trend: trend, ptDesc: ptDesc, where: where };
})(window);
