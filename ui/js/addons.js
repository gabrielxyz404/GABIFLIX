// Protocolo dos addons (manifest, catálogo, ficha, fontes) e a ficha dos títulos (Cinemeta por agora; troca-se aqui).
(function (w) {
    'use strict';
    var FP = w.FP;
    var metaCache = FP.lru(60), metaInflight = {};   // no máximo 60 fichas em memória (as séries com centenas de episódios pesam)

    function base(a) { return String((a && a.transportUrl) || '').replace(/\/manifest\.json.*$/, ''); }
    function nameOf(a) { return (a && a.manifest && a.manifest.name) || 'Addon'; }

    // o addon dá este recurso para este tipo/código? (a mesma regra de Conta.servesStreams, na TV)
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

    // legendas: os addons da conta que dão o recurso "subtitles" para este tipo/código (movie/series), SEM o OpenSubtitles v3 (esse é fixo no player) [{n, b}]
    // O endereço pode levar uma chave pessoal (ex.: Auto-Subs): vai só para o player nativo e nunca para logs nem relatórios (o player faz a limpeza).
    function subtitleBases(addons, type, videoId) {
        var out = [];
        if (type !== 'movie' && type !== 'series') return out;
        (addons || []).forEach(function (a) {
            var b = base(a);
            if (!/^https?:/.test(b) || /^https?:\/\/opensubtitles-v3\.strem\.io(\/|$)/.test(b)) return;
            if (serves(a, 'subtitles', type, videoId)) out.push({ n: nameOf(a), b: b });
        });
        return out;
    }

    // link da internet (abre o navegador): externalUrl, YouTube ou uma página sem vídeo; não é uma fonte e nunca aparece na lista. Fica o link direto http(s) e o torrent (infoHash)
    function isWebLink(s) {
        if (!s) return true;
        if (s.infoHash) return false;
        return !!s.ytId || !/^https?:\/\//i.test(s.url || '');
    }
    // fonte vinda do addon, no formato que o resto da UI lê ("title" passa a "description")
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
                .then(function (d) { results[i] = ((d && d.streams) || []).filter(function (s) { return !isWebLink(s); }).map(function (s) { return normStream(s, a); }); })
                .catch(function () { results[i] = []; })
                .then(function () { clearTimeout(t); left--; emit(); });
        });
        return function () { dead = true; };
    }

    // ficha do título: memória, depois sessionStorage (20 min, as últimas 40), depois pedido; pedidos repetidos partilham a mesma resposta
    var META_TTL = 20 * 60 * 1000, META_MAX = 40, META_KEY = 'fp.meta.';
    function ssGet(k) { try { return sessionStorage.getItem(k); } catch (e) { return null; } }
    function ssSet(k, v) { try { sessionStorage.setItem(k, v); return true; } catch (e) { return false; } }
    function ssDel(k) { try { sessionStorage.removeItem(k); } catch (e) {} }
    function storedMeta(k) {
        var raw = ssGet(META_KEY + k); if (!raw) return null;
        try { var o = JSON.parse(raw); if (o && o.m && Date.now() - o.t < META_TTL) return o.m; } catch (e) {}
        ssDel(META_KEY + k); return null;
    }
    function storeMeta(k, m) {
        var raw; try { raw = JSON.stringify({ t: Date.now(), m: m }); } catch (e) { return; }
        if (raw.length > 150000) return;   // séries com centenas de episódios ficam só na memória
        var idx = []; try { idx = JSON.parse(ssGet(META_KEY + '_i') || '[]'); } catch (e) {}
        idx = idx.filter(function (x) { return x !== k; }); idx.push(k);
        while (idx.length > META_MAX) ssDel(META_KEY + idx.shift());
        if (!ssSet(META_KEY + k, raw)) { while (idx.length > 1 && !ssSet(META_KEY + k, raw)) ssDel(META_KEY + idx.shift()); }   // sem espaço: larga as mais antigas
        ssSet(META_KEY + '_i', JSON.stringify(idx));
    }
    function meta(type, id) {
        var k = type + '/' + id;
        var mc = metaCache.get(k); if (mc) return Promise.resolve(mc);
        var sm = storedMeta(k); if (sm) { metaCache.set(k, sm); return Promise.resolve(sm); }
        if (!metaInflight[k]) {
            var other = type === 'movie' ? 'series' : type === 'series' ? 'movie' : null;
            var ask = function (t) { return FP.fetchJSON(FP.CINEMETA + '/meta/' + encodeURIComponent(t) + '/' + encodeURIComponent(id) + '.json', { timeout: 7000 }).then(function (d) { if (!d || !d.meta) throw new Error('sem ficha'); return d.meta; }); };
            // o Cinemeta põe nos catálogos itens cuja ficha só existe no outro tipo (devolve {} com 200): tenta o outro tipo e fica com o que funcionou.
            // Pedida como filme, a ficha de uma série pode vir pobre (sem episódios, duração de 1 min): então tenta também «series» e fica com a que tem temporadas.
            var seasons = function (m) { return !!(m && m.videos && m.videos.some(function (v) { return v && v.season > 0 && v.episode > 0; })); };
            var poor = function (m) { var r = parseInt(String(m.runtime || '').replace(/\D.*/, ''), 10); return type === 'movie' && !seasons(m) && !(r >= 5); };
            var fix = function (m) { return seasons(m) && m.type !== 'series' ? Object.assign({}, m, { type: 'series' }) : m; };
            metaInflight[k] = ask(type).then(function (m) {
                if (!other || !poor(m)) return m;
                return ask(other).then(function (o) { return seasons(o) ? o : m; }, function () { return m; });
            }, function (e) { if (!other) throw e; return ask(other); }).then(fix)
                .then(function (m) { metaCache.set(k, m); storeMeta(k, m); if (m.type && m.type !== type) { metaCache.set(m.type + '/' + id, m); } return m; })
                .then(function (m) { delete metaInflight[k]; return m; }, function (e) { delete metaInflight[k]; throw e; });
        }
        return metaInflight[k];
    }
    // o que a ficha vai precisar, pedido antes do toque (ao pairar/focar/tocar numa capa): ficha, sinopse em português, serviços e a imagem de fundo
    var warmed = {};
    function prefetch(type, id) {
        if (!type || !id) return;
        var k = type + '/' + id; if (warmed[k]) return; warmed[k] = 1;
        var keys = Object.keys(warmed); if (keys.length > 60) delete warmed[keys[0]];
        meta(type, id).then(function (m) {
            var src = m && (m.background || FP.backdrop(id));
            if (src) { var im = new Image(); im.decoding = 'async'; im.src = FP.leve(src); }
            if (m && FP.similar) FP.similar.warm(m);
        }).catch(function () { delete warmed[k]; });
        if (FP.data) { if (FP.lang() === 'pt') FP.data.ptDesc(id); else FP.data.loc(type, id); FP.data.where(id).catch(function () {}); }
    }

    FP.addons = { base: base, nameOf: nameOf, serves: serves, streamBases: streamBases, subtitleBases: subtitleBases, streams: streams, meta: meta, prefetch: prefetch, isWebLink: isWebLink };
})(window);
