// A pública não tem catálogos próprios: FP.data existe (há quem o chame) mas responde sempre vazio. Tudo vem dos addons da pessoa.
(function (w) {
    'use strict';
    var FP = w.FP;
    function ja(v) { return Promise.resolve(v); }

    // o nome a mostrar: fora do português, o nome em inglês se o objecto o trouxer
    FP.nm = function (o) {
        if (!o) return '';
        if (FP.lang && FP.lang() !== 'pt' && o.en) return o.en;
        return o.name || '';
    };

    FP.data = {
        index: function (cb) { if (cb) cb([]); return ja([]); },
        indexNow: function () { return null; },
        indexMap: function () { return {}; },
        norm: function (t) { return String(t || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, ''); },
        home: function () { return ja({ top10: [], movie: [], series: [], genres: [] }); },
        homesNow: function () { return []; },
        trend: function () { return ja(null); },
        ptDesc: function () { return ja(null); },
        loc: function () { return ja(null); },
        where: function () { return ja([]); }
    };
})(window);
