// O protocolo dos addons (FP.addons). A base de um addon pode levar chaves pessoais: nunca se escreve em registos.
// FP.addons.meta não é daqui: na pública é o publica.js que a define.
(function (w) {
    'use strict';
    var FP = w.FP;
    var A = FP.addons = FP.addons || {};

    A.base = function (a) { return String((a && a.transportUrl) || '').replace(/\/manifest\.json[\s\S]*$/, ''); };
    A.nameOf = function (a) { return (a && a.manifest && a.manifest.name) || 'Addon'; };

    function inclui(lista, v) { return !Array.isArray(lista) || lista.indexOf(v) >= 0; }
    function comeca(prefixos, id) {
        if (!Array.isArray(prefixos) || !prefixos.length) return true;
        return prefixos.some(function (p) { return String(id).indexOf(p) === 0; });
    }
    A.serves = function (a, recurso, tipo, id) {
        var m = a && a.manifest;
        if (!m || !Array.isArray(m.resources)) return false;
        return m.resources.some(function (r) {
            var tipos = m.types, prefixos = m.idPrefixes;
            if (typeof r === 'string') { if (r !== recurso) return false; }
            else {
                if (!r || r.name !== recurso) return false;
                if (r.types) tipos = r.types;
                if (r.idPrefixes) prefixos = r.idPrefixes;
            }
            return inclui(tipos, tipo) && comeca(prefixos, id);
        });
    };

    function quemServe(addons, recurso, tipo, id) {
        return (addons || []).filter(function (a) { return /^https?:\/\//i.test(A.base(a)) && A.serves(a, recurso, tipo, id); })
            .map(function (a) { return { n: A.nameOf(a), b: A.base(a) }; });
    }
    A.streamBases = function (addons, tipo, videoId) { return quemServe(addons, 'stream', tipo, videoId); };
    A.subtitleBases = function (addons, tipo, videoId) {
        return tipo === 'movie' || tipo === 'series' ? quemServe(addons, 'subtitles', tipo, videoId) : [];
    };

    // uma ligação para outro sítio (YouTube, página, magnet) e não uma fonte que o leitor toque
    A.isWebLink = function (s) {
        return !s || (!s.infoHash && !!(s.ytId || !/^https?:\/\//i.test(s.url || '')));
    };

    function fonte(s, a) {
        return {
            url: s.url || null, name: s.name || '', description: s.description || s.title || '',
            infoHash: s.infoHash || null, ytId: s.ytId || null, externalUrl: s.externalUrl || null,
            behaviorHints: s.behaviorHints || {}, addon: { name: A.nameOf(a), base: A.base(a) }
        };
    }
    // pede as fontes a todos os addons ao mesmo tempo; «avisar(lista, acabou)» a cada resposta, pela ordem dos addons
    A.streams = function (addons, tipo, videoId, avisar) {
        var calado = false;
        var quem = (addons || []).filter(function (a) { return A.base(a) && A.serves(a, 'stream', tipo, videoId); });
        var respostas = [], faltam = quem.length;
        function diz() { if (!calado) avisar([].concat.apply([], respostas.filter(Boolean)), faltam === 0); }
        if (!quem.length) setTimeout(diz, 0);
        quem.forEach(function (a, i) {
            var url = A.base(a) + '/stream/' + encodeURIComponent(tipo) + '/' + encodeURIComponent(videoId) + '.json';
            FP.fetchJSON(url, { timeout: 20000, bodyTimeout: 20000, retries: 0, credentials: 'omit' }).then(function (d) {
                return ((d && d.streams) || []).filter(function (s) { return s && !A.isWebLink(s); }).map(function (s) { return fonte(s, a); });
            }).catch(function () { return []; }).then(function (l) {
                respostas[i] = l;
                faltam--;
                diz();
            });
        });
        return function () { calado = true; };
    };

    var antecipados = FP.lru(60);
    A.prefetch = function (tipo, id) {
        if (!tipo || !id) return;
        var chave = tipo + '/' + id;
        if (antecipados.has(chave)) return;
        antecipados.set(chave, true);
        function falhou() { antecipados.del(chave); }
        var D = FP.data || {};
        try {
            if (A.meta) A.meta(tipo, id).then(function (m) {
                if (m && m.background && typeof w.Image === 'function') new w.Image().src = m.background;
            }, falhou);
            var sinopse = FP.lang && FP.lang() !== 'pt' ? D.loc && D.loc(tipo, id) : D.ptDesc && D.ptDesc(id);
            if (sinopse && sinopse.catch) sinopse.catch(function () {});
            var onde = D.where && D.where(id);
            if (onde && onde.catch) onde.catch(function () {});
        } catch (e) { falhou(); }
    };
})(window);
