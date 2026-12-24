// Edição pública: sem catálogos próprios, sem «em que serviços está» e sem fontes externas de sinopses. Mesma forma que o js/data.js da privada.
(function (w) {
    'use strict';
    var FP = w.FP;
    var nada = function () { return Promise.resolve(null); };
    FP.nm = function (o) {
        if (!o) return '';
        return (FP.lang() !== 'pt' && o.en) || o.name || '';
    };
    FP.data = {
        index: function (cb) { if (cb) cb([]); return Promise.resolve([]); },
        indexNow: function () { return null; }, indexMap: function () { return {}; },
        norm: function (s) { return String(s || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, ''); },
        home: function () { return Promise.resolve({ top10: [], movie: [], series: [], genres: [] }); },
        homesNow: function () { return []; },
        trend: nada, ptDesc: nada, loc: nada,
        where: function () { return Promise.resolve([]); }
    };
})(window);
