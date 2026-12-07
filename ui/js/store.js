// Estado (addons da conta e biblioteca) com cópia no localStorage: a Início abre já com o último "Continuar a ver" e atualiza em segundo plano.
(function (w) {
    'use strict';
    var FP = w.FP, api = FP.api;
    var S = FP.store = { addons: null, lib: null, libReady: false, addonsReady: false };

    function iso() { return new Date().toISOString(); }
    function visible(it) { return !it.removed || it.temp; }

    // ---------- cópia local ----------
    S.loadCache = function () {
        var a = FP.ls.getJSON('fp.addons', null), l = FP.ls.getJSON('fp.lib', null);
        if (Array.isArray(a)) { S.addons = a; }
        if (Array.isArray(l)) { S.lib = {}; l.forEach(function (it) { if (it && it._id) S.lib[it._id] = it; }); }
    };
    function saveLibCache() {
        if (!S.lib) return;
        var keep = Object.keys(S.lib).map(function (k) { return S.lib[k]; }).filter(function (it) {
            return (it.state && it.state.timeOffset > 0 && visible(it)) || (!it.removed && !it.temp);
        }).slice(0, 300);
        FP.ls.setJSON('fp.lib', keep);
    }

    // ---------- carregar ----------
    S.refreshAddons = function () {
        return api.addonCollection().then(function (a) { S.addons = a; S.addonsReady = true; FP.ls.setJSON('fp.addons', a); FP.emit('addons'); return a; });
    };
    // instalar / desinstalar addons: muda a lista local (e avisa quem a usa) e grava na conta, na mesma ordem
    function saveAddons(list) {
        // a app atual grava todos os manifestos normalizados
        list = list.map(function (a) { return FP.normManifest && a.manifest ? { manifest: FP.normManifest(a.manifest), transportUrl: a.transportUrl, flags: { official: !!(a.flags && a.flags.official), protected: !!(a.flags && a.flags.protected) } } : a; });
        S.addons = list; S.addonsReady = true; FP.ls.setJSON('fp.addons', list); FP.emit('addons');
        return api.addonCollectionSet(list).catch(function () { return S.refreshAddons().catch(function () {}); });
    }
    S.addonInstalled = function (url) { return (S.addons || []).some(function (a) { return a.transportUrl === url; }); };
    S.addonInstall = function (desc) {
        var list = (S.addons || []).slice(), i = -1;
        list.forEach(function (a, k) { if (a.transportUrl === desc.transportUrl) i = k; });
        if (i >= 0) list[i] = desc; else list.push(desc);
        return saveAddons(list);
    };
    S.addonUninstall = function (url) {
        var a = (S.addons || []).filter(function (x) { return x.transportUrl === url; })[0];
        if (!a || (a.flags && a.flags.protected)) return Promise.resolve(false);
        return saveAddons(S.addons.filter(function (x) { return x !== a; })).then(function () { return true; });
    };
    S.refreshLibrary = function () {
        return api.library().then(function (arr) {
            var map = {};
            arr.forEach(function (it) { if (it && it._id) map[it._id] = it; });
            S.lib = map; S.libReady = true; saveLibCache(); FP.emit('library'); return map;
        });
    };
    var lastSync = 0, SYNC_MIN = 5 * 60 * 1000;
    S.start = function () {
        S.loadCache();
        if (!api.signedIn()) return;
        lastSync = Date.now();
        S.refreshAddons().catch(function () {});
        S.refreshLibrary().catch(function () {});
        // a app fica aberta dias (Mac) ou volta do fundo horas depois (telemóvel): ao voltar à vista atualiza addons e biblioteca, no máximo de 5 em 5 minutos
        document.addEventListener('visibilitychange', function () {
            if (document.hidden || !api.signedIn() || Date.now() - lastSync < SYNC_MIN) return;
            lastSync = Date.now();
            S.refreshAddons().catch(function () {});
            S.refreshLibrary().catch(function () {});
        });
    };
    // espera os addons (cache ou rede) sem atrasar quem já os tem
    S.addonsNow = function () {
        if (S.addons) return Promise.resolve(S.addons);
        return S.refreshAddons();
    };

    // ---------- consultas ----------
    S.item = function (id) { return S.lib ? S.lib[id] || null : null; };
    S.inLibrary = function (id) { var it = S.item(id); return !!it && !it.removed && !it.temp; };
    // Continuar a ver: itens com tempo parado, do mais recente para o mais antigo
    S.continueItems = function () {
        var out = [];
        Object.keys(S.lib || {}).forEach(function (k) {
            var it = S.lib[k], st = it.state;
            if (!st || it.type === 'other' || !visible(it) || !(st.timeOffset > 0)) return;
            out.push(it);
        });
        out.sort(function (a, b) { return String(b.state.lastWatched || '').localeCompare(String(a.state.lastWatched || '')); });
        return out;
    };
    S.progressPct = function (it) { var st = it.state || {}; return st.duration > 0 && st.timeOffset > 0 ? Math.min(100, Math.max(0, st.timeOffset / st.duration * 100)) : 0; };
    // onde parou (ms) neste vídeo, segundo a biblioteca (a mesma regra do app atual)
    S.resumeFor = function (id, videoId) {
        var it = S.item(id), st = it && it.state;
        if (!st || !(st.timeOffset > 0)) return 0;
        if (st.video_id && videoId && st.video_id !== videoId) return 0;
        if (st.duration > 0 && st.timeOffset > st.duration * 0.95) return 0;
        return st.timeOffset;
    };
    S.resumeVideo = function (id) { var it = S.item(id), v = it && it.state && it.state.video_id; return v && v !== 'null' ? v : null; };

    // "Remover" do Continuar a ver: a linha do tempo volta ao início
    S.rewind = function (id) { var it = S.item(id); if (!it) return Promise.resolve(); it.state.timeOffset = 0; return put(it); };

    // ---------- página Mais Tarde (as mesmas regras de listar e ordenar da app atual) ----------
    var TYPES_FIXED = ['movie', 'series', 'channel', 'tv'];
    function inList(it) { return !it.removed; }   // temp tem sempre removed=true: só aparece no Continuar a ver
    function ts(v) { var t = v ? Date.parse(v) : NaN; return isNaN(t) ? -Infinity : t; }
    function watchedItem(it) { return !!(it.state && it.state.timesWatched > 0); }
    // tipos presentes na lista: movie, series, channel, tv, os desconhecidos por ordem alfabética e other no fim
    S.libraryTypes = function () {
        var seen = {};
        Object.keys(S.lib || {}).forEach(function (k) { var it = S.lib[k]; if (inList(it) && it.type) seen[it.type] = 1; });
        var out = TYPES_FIXED.filter(function (t) { return seen[t]; });
        Object.keys(seen).filter(function (t) { return TYPES_FIXED.indexOf(t) < 0 && t !== 'other'; }).sort().forEach(function (t) { out.push(t); });
        if (seen.other) out.push('other');
        return out;
    };
    S.libraryList = function (type, sort) {
        var arr = Object.keys(S.lib || {}).map(function (k) { return S.lib[k]; }).filter(function (it) { return inList(it) && (!type || it.type === type); });
        function lw(it) { return ts(it.state && it.state.lastWatched); }
        function nm(it) { return String(it.name || '').toLowerCase(); }
        var cmp = {
            lastwatched: function (a, b) { return lw(b) - lw(a) || 0; },
            name: function (a, b) { return nm(a) < nm(b) ? -1 : nm(a) > nm(b) ? 1 : 0; },
            namereverse: function (a, b) { return nm(a) < nm(b) ? 1 : nm(a) > nm(b) ? -1 : 0; },
            timeswatched: function (a, b) { return ((b.state && b.state.timesWatched) || 0) - ((a.state && a.state.timesWatched) || 0); },
            watched: function (a, b) { return (watchedItem(b) - watchedItem(a)) || (lw(b) - lw(a)) || 0; },
            notwatched: function (a, b) { return (watchedItem(a) - watchedItem(b)) || (lw(a) - lw(b)) || 0; }
        }[sort] || null;
        if (!cmp) cmp = function (a, b) { return lw(b) - lw(a) || 0; };
        return arr.map(function (it, i) { return [it, i]; }).sort(function (x, y) { var r = cmp(x[0], y[0]); return r === 0 || r !== r ? x[1] - y[1] : r; }).map(function (x) { return x[0]; });
    };
    S.isWatched = watchedItem;
    // ações do menu de cada item (iguais às da app atual: Fechar zera o tempo, Marcar visto soma uma vez e zera o tempo, Remover tira da lista)
    S.libMarkWatched = function (id, on) {
        var it = S.item(id); if (!it) return Promise.resolve();
        var st = it.state = it.state || {};
        if (on) { st.lastWatched = iso(); st.timeOffset = 0; st.timesWatched = (st.timesWatched || 0) + 1; }
        else { st.timesWatched = 0; st.flaggedWatched = 0; }
        return put(it);
    };
    S.libRemove = function (id) { var it = S.item(id); if (!it) return Promise.resolve(); it.removed = true; it.temp = false; return put(it); };

    // ---------- fonte escolhida: o Continuar a ver abre direto no player ----------
    S.rememberSource = function (videoId, stream) {
        if (!videoId || !stream || !stream.url) return;
        var all = FP.ls.getJSON('fp.src', {});
        all[videoId] = { url: stream.url, name: stream.name || '', description: stream.description || '', behaviorHints: stream.behaviorHints || {}, addon: stream.addon || null, t: Date.now() };
        var keys = Object.keys(all);
        while (keys.length > 80) {
            var oldest = keys.reduce(function (a, b) { return (all[a].t || 0) <= (all[b].t || 0) ? a : b; });
            delete all[oldest]; keys = Object.keys(all);
        }
        FP.ls.setJSON('fp.src', all);
    };
    S.savedSource = function (videoId) { var e = FP.ls.getJSON('fp.src', {})[videoId]; return e && e.url ? e : null; };

    // ---------- gravar na biblioteca ----------
    function newItem(meta) {
        var id = meta.id, t = iso();
        return { _id: id, removed: true, temp: true, _ctime: t, name: meta.name, type: meta.type, poster: meta.poster || '', posterShape: 'poster',
            state: { lastWatched: t, timeWatched: 0, timeOffset: 0, overallTimeWatched: 0, timesWatched: 0, flaggedWatched: 0, duration: 0, video_id: null, watched: null, noNotif: false },
            behaviorHints: { defaultVideoId: meta.type === 'movie' && !meta.fromCatalog ? id : null, featuredVideoId: null, hasScheduledVideos: false } };
    }
    function itemFor(meta) {
        if (!S.lib) S.lib = {};
        var it = S.lib[meta.id];
        if (!it) it = S.lib[meta.id] = newItem(meta);
        it.name = meta.name; it.type = meta.type;
        if (meta.poster) it.poster = meta.poster;
        return it;
    }
    function put(it) { it._mtime = iso(); saveLibCache(); FP.emit('library'); return api.libraryPut(it); }

    S.setInLibrary = function (meta, add) {
        var it = itemFor(meta);
        it.removed = !add; it.temp = false;
        return put(it);
    };

    // lê o item na conta antes de gravar: se outro aparelho andou entretanto, parte do que lá está (não apaga esse progresso)
    function freshItem(meta) {
        var mine = itemFor(meta);
        return api.libraryItem(meta.id).then(function (remote) {
            if (!remote) return mine;
            S.lib[meta.id] = remote;
            remote.name = meta.name || remote.name; remote.type = meta.type || remote.type;
            if (meta.poster) remote.poster = meta.poster;
            return remote;
        }, function () { return mine; });
    }

    // episódios pela ordem (temporada, episódio)
    function episodeIds(videos) {
        return (videos || []).filter(function (v) { return v && v.id; })
            .map(function (v) { return { id: v.id, s: v.season || 0, e: v.episode != null ? v.episode : (v.number || 0) }; })
            .sort(function (a, b) { return a.s - b.s || a.e - b.e; }).map(function (x) { return x.id; });
    }
    // qual é o episódio seguinte (EpisodeFlow.nextEpisodeId): especiais só seguem especiais; um que ainda não saiu não conta
    function nextEpisodeId(videos, cur, today) {
        var list = (videos || []).filter(function (v) { return v && v.id && v.season >= 0 && (v.episode >= 0 || v.number >= 0); })
            .map(function (v) { return { id: v.id, s: v.season, e: v.episode >= 0 ? v.episode : v.number, rel: String(v.released || v.firstAired || '').slice(0, 10) }; })
            .sort(function (a, b) { return a.s - b.s || a.e - b.e; });
        var i = list.map(function (x) { return x.id; }).indexOf(cur);
        if (i < 0) return null;
        var special = list[i].s === 0;
        for (var k = i + 1; k < list.length; k++) {
            if (list[k].s === 0 && !special) continue;
            if (list[k].rel && list[k].rel > today) return null;
            return list[k].id;
        }
        return null;
    }

    // lista de vistos do Stremio ("<último id>:<n>:<bits deflate em base64>")
    function bytesToB64(u) { var s = ''; for (var i = 0; i < u.length; i++) s += String.fromCharCode(u[i]); return btoa(s); }
    function b64ToBytes(s) { var b = atob(s), u = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u; }
    function pipe(bytes, stream) { return new Response(new Blob([bytes]).stream().pipeThrough(stream)).arrayBuffer().then(function (b) { return new Uint8Array(b); }); }
    function markWatched(serialized, ids, videoId, on) {
        if (on === undefined) on = true;
        var idx = ids.indexOf(videoId);
        if (idx < 0 || typeof CompressionStream === 'undefined') return Promise.resolve(serialized);
        var bits = new Uint8Array(Math.ceil(ids.length / 8)), base;
        if (serialized && serialized !== 'null') {
            var c2 = serialized.lastIndexOf(':'), c1 = c2 > 0 ? serialized.lastIndexOf(':', c2 - 1) : -1;
            if (c1 <= 0) return Promise.resolve(serialized);
            var anchor = serialized.substring(0, c1), len = parseInt(serialized.substring(c1 + 1, c2), 10), ai = ids.indexOf(anchor);
            if (ai < 0 || ai + 1 !== len) return Promise.resolve(serialized);   // a lista de episódios mudou: deixa como está
            base = pipe(b64ToBytes(serialized.substring(c2 + 1)), new DecompressionStream('deflate')).then(function (old) {
                if (old.length > bits.length) throw new Error('longo');
                bits.set(old);
            });
        } else base = Promise.resolve();
        return base.then(function () {
            if (on) bits[idx >> 3] |= 1 << (idx & 7); else bits[idx >> 3] &= ~(1 << (idx & 7));
            return pipe(bits, new CompressionStream('deflate'));
        }).then(function (z) { var last = ids.length - 1; return ids[last] + ':' + (last + 1) + ':' + bytesToB64(z); })
          .catch(function () { return serialized; });
    }


    // ---------- vistos ----------
    var wcache = {};
    function decodeWatched(w, ids) {
        var c2 = w.lastIndexOf(':'), bytes = b64ToBytes(w.substring(c2 + 1));
        return pipe(bytes, new DecompressionStream('deflate')).then(function (b) { var m = {}; ids.forEach(function (id, i) { if ((i >> 3) < b.length && (b[i >> 3] & (1 << (i & 7)))) m[id] = 1; }); return m; });
    }
    // o episódio está nos vistos? (lê da cópia já descodificada; a primeira vez descodifica e avisa)
    S.episodeWatched = function (id, videoId, videos) {
        var it = S.item(id), w = it && it.state && it.state.watched;
        if (!w || w === 'null' || typeof DecompressionStream === 'undefined') return false;
        var c = wcache[w];
        if (c && c !== 'pending') return !!c[videoId];
        if (!c) { wcache[w] = 'pending'; decodeWatched(String(w), episodeIds(videos)).then(function (m) { wcache[w] = m; FP.emit('library'); }, function () { wcache[w] = {}; }); }
        return false;
    };
    // "Marcar visto": filme = contador do item; episódio = lista de vistos da série
    S.setWatched = function (meta, videoId, on, videos) {
        var it = itemFor(meta), st = it.state;
        if (!videoId) {
            st.timesWatched = on ? Math.max(1, (st.timesWatched || 0) + 1) : 0; if (!meta.fromCatalog || !on) st.flaggedWatched = on ? 1 : 0; if (on) st.timeOffset = 0;
            st.lastWatched = iso(); return put(it);
        }
        return markWatched(st.watched == null ? null : String(st.watched), episodeIds(videos), videoId, on).then(function (nw) { if (nw) st.watched = nw; st.lastWatched = iso(); return put(it); });
    };

    // A regra de guardar o progresso (a de Stremio.applyProgress da TV). Filme terminado: tempo 0 e visto. Episódio terminado: o item passa para o
    // SEGUINTE (video_id = o próximo, 1 ms para continuar na lista) e o terminado fica nos vistos. Sem seguinte: sem tempo e sai do Continuar a ver.
    S.applyProgress = function (it, meta, videos, videoId, time, length, ended, now, today) {
        var st = it.state, movie = meta.type === 'movie';
        var was = st.video_id || '', before = videoId && videoId === was ? (st.timeOffset || 0) : 0;
        st.lastWatched = now; st.video_id = videoId; st.duration = length;
        var watched = Math.max(0, Math.min(time - before, length));
        st.timeWatched = (st.timeWatched || 0) + watched; st.overallTimeWatched = (st.overallTimeWatched || 0) + watched;
        var finished = ended || (length > 0 && time > length * 0.92);
        var after = Promise.resolve();
        if (!finished) st.timeOffset = time;
        else {
            st.timesWatched = (st.timesWatched || 0) + 1;
            if (movie) { st.flaggedWatched = 1; st.timeOffset = 0; }
            else {
                var next = nextEpisodeId(videos, videoId, today), ids = episodeIds(videos);
                after = markWatched(st.watched == null ? null : String(st.watched), ids, videoId).then(function (nw) { if (nw) st.watched = nw; });
                if (next) { st.video_id = next; st.timeOffset = 1; st.duration = 0; } else st.timeOffset = 0;
            }
        }
        if (it.removed) it.temp = true;
        return after;
    };

    // guarda onde o vídeo parou (vindo do player nativo)
    S.saveProgress = function (meta, videoId, time, length, ended) {
        if (!api.signedIn()) return Promise.resolve();
        return freshItem(meta).then(function (it) {
            var movie = meta.type === 'movie', vp = movie ? Promise.resolve(null) : Promise.resolve(meta.videos && meta.videos.length ? meta.videos : null).then(function (v) {
                if (v || !(ended || (length > 0 && time > length * 0.92))) return v;
                return FP.addons.meta(meta.type || 'series', meta.id).then(function (m) { return m.videos; }, function () { return null; });
            });
            return vp.then(function (videos) { return S.applyProgress(it, meta, videos, videoId, time, length, ended, iso(), FP.today()); }).then(function () { return put(it); });
        });
    };
    S._nextEpisodeId = nextEpisodeId;
})(window);

// ---------- Mais Tarde: ações sobre vários títulos de uma vez (uma só gravação na conta) ----------
(function (w) {
    'use strict';
    var FP = w.FP, S = FP.store, api = FP.api;
    function saveCache() {
        if (!S.lib) return;
        var keep = Object.keys(S.lib).map(function (k) { return S.lib[k]; }).filter(function (it) { return (it.state && it.state.timeOffset > 0 && (!it.removed || it.temp)) || (!it.removed && !it.temp); }).slice(0, 300);
        FP.ls.setJSON('fp.lib', keep);
    }
    function many(ids, mut) {
        var now = new Date().toISOString(), items = [];
        ids.forEach(function (id) { var it = S.lib && S.lib[id]; if (!it) return; mut(it, now); it._mtime = now; items.push(it); });
        if (!items.length) return Promise.resolve();
        saveCache(); FP.emit('library');
        return api.libraryPutMany(items);
    }
    // tirar da lista (o que já tem tempo parado continua no Continuar a ver) ou repor
    S.libSetRemovedMany = function (ids, removed) {
        return many(ids, function (it) { it.removed = !!removed; it.temp = !!removed && !!(it.state && it.state.timeOffset > 0); });
    };
    // marcar como visto e tirar da lista de uma vez (uma só gravação); devolve o estado de antes para o "Anular"
    S.libSeenOut = function (ids) {
        var snaps = {};
        ids.forEach(function (id) { var it = S.lib && S.lib[id]; if (it) snaps[id] = { st: JSON.parse(JSON.stringify(it.state || {})), removed: !!it.removed, temp: !!it.temp }; });
        var done = many(ids, function (it, now) {
            var st = it.state = it.state || {};
            st.lastWatched = now; st.timeOffset = 0; st.timesWatched = Math.max(1, st.timesWatched || 0); st.flaggedWatched = 1;
            it.removed = true; it.temp = false;
        });
        return { snaps: snaps, done: done };
    };
    S.libRestoreMany = function (snaps) {
        return many(Object.keys(snaps), function (it) { var o = snaps[it._id]; it.state = o.st; it.removed = o.removed; it.temp = o.temp; });
    };
    // marcar como visto (filme: contador; série: marca de vista) ou como por ver
    S.libSetSeenMany = function (ids, on) {
        return many(ids, function (it, now) {
            var st = it.state = it.state || {};
            if (on) { st.lastWatched = now; st.timeOffset = 0; st.timesWatched = Math.max(1, st.timesWatched || 0); st.flaggedWatched = 1; }
            else { st.timesWatched = 0; st.flaggedWatched = 0; }
        });
    };
})(window);
