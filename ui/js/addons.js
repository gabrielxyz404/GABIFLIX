// Protocolo dos addons (manifest, catálogo, ficha, fontes) e a ficha dos títulos (Cinemeta por agora; troca-se aqui).
(function (w) {
    'use strict';
    var FP = w.FP;
    var metaCache = {}, metaInflight = {};

    function base(a) { return String((a && a.transportUrl) || '').replace(/\/manifest\.json.*$/, ''); }
    function nameOf(a) { return (a && a.manifest && a.manifest.name) || 'Addon'; }

    // o addon dá este recurso para este tipo/código? (mesma regra de Stremio.servesStreams)
    function serves(a, resource, type, id) {
        var m = a && a.manifest;
        if (!m || !m.resources) return false;
        for (var i = 0; i < m.resources.length; i++) {
            var r = m.resources[i], types = m.types, prefixes = m.idPrefixes;
            if (typeof r === 'string') { if (r !== resource) continue; }
            else if (r && typeof r === 'object') { if (r.name !== resource) continue; if (r.types) types = r.types; if (r.idPrefixes) prefixes = r.idPrefixes; }
            else continue;
            if (types && types.indexOf(type) < 0) continue;
            if (prefixes && prefixes.length && !prefixes.some(function (p) { return String(id).indexOf(p) === 0; })) continue;
            return true;
        }
        return false;
    }

    // o que o player nativo recebe: os addons que dão fontes para este vídeo [{n, b}]
    function streamBases(addons, type, videoId) {
        var out = [];
        (addons || []).forEach(function (a) {
            var b = base(a);
            if (/^https?:/.test(b) && serves(a, 'stream', type, videoId)) out.push({ n: nameOf(a), b: b });
        });
        return out;
    }

    // fonte vinda do addon, no formato que o resto da UI lê (como o stremio-core a entrega: "title" passa a "description")
    function normStream(s, a) {
        return { url: s.url || null, name: s.name || '', description: s.description != null ? s.description : (s.title || ''),
            infoHash: s.infoHash || null, ytId: s.ytId || null, externalUrl: s.externalUrl || null,
            behaviorHints: s.behaviorHints || {}, addon: { name: nameOf(a), base: base(a) } };
    }

    // pergunta a todos os addons ao mesmo tempo; avisa a cada resposta (na ordem dos addons da conta) e no fim. Devolve uma função que cancela.
    function streams(addons, type, videoId, onUpdate) {
        var serving = (addons || []).filter(function (a) { return serves(a, 'stream', type, videoId); });
        var results = serving.map(function () { return null; }), left = serving.length, dead = false;
        function emit() {
            var all = [];
            results.forEach(function (r) { if (r) all = all.concat(r); });
            if (!dead) onUpdate(all, left === 0);
        }
        if (!left) { setTimeout(function () { if (!dead) onUpdate([], true); }, 0); return function () {}; }
        serving.forEach(function (a, i) {
            var url = base(a) + '/stream/' + encodeURIComponent(type) + '/' + encodeURIComponent(videoId) + '.json';
            var ctl = typeof AbortController === 'function' ? new AbortController() : null;
            var t = setTimeout(function () { if (ctl) ctl.abort(); }, 20000);   // um addon lento não segura os outros
            fetch(url, ctl ? { signal: ctl.signal } : undefined).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
                .then(function (d) { results[i] = ((d && d.streams) || []).map(function (s) { return normStream(s, a); }); })
                .catch(function () { results[i] = []; })
                .then(function () { clearTimeout(t); left--; emit(); });
        });
        return function () { dead = true; };
    }

    // ficha do título: memória, depois pedido; pedidos repetidos partilham a mesma resposta
    function meta(type, id) {
        var k = type + '/' + id;
        if (metaCache[k]) return Promise.resolve(metaCache[k]);
        if (!metaInflight[k]) {
            metaInflight[k] = fetch(FP.CINEMETA + '/meta/' + encodeURIComponent(type) + '/' + encodeURIComponent(id) + '.json')
                .then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
                .then(function (d) { if (!d || !d.meta) throw new Error('sem ficha'); metaCache[k] = d.meta; return d.meta; })
                .then(function (m) { delete metaInflight[k]; return m; }, function (e) { delete metaInflight[k]; throw e; });
        }
        return metaInflight[k];
    }

    FP.addons = { base: base, nameOf: nameOf, serves: serves, streamBases: streamBases, streams: streams, meta: meta };
})(window);
