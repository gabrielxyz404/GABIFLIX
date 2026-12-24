// Estado (addons da conta e biblioteca) com cópia no localStorage: a Início abre já com o último "Continuar a ver" e atualiza em segundo plano.
(function (w) {
    'use strict';
    var FP = w.FP, api = FP.api;
    var S = FP.store = { addons: null, lib: null, libReady: false, addonsReady: false };

    function iso() { return new Date().toISOString(); }
    // a cópia local da biblioteca é por perfil (fp.lib.<perfil>); sem perfil escolhido não há cópia
    function LK() { var p = FP.profiles && FP.profiles.id(); return p ? 'fp.lib.' + p : ''; }
    S.libKey = LK;
    function visible(it) { return !it.removed || it.temp; }

    // ---------- cópia local ----------
    S.loadCache = function () {
        var a = FP.ls.getJSON('fp.addons', null), l = LK() ? FP.ls.getJSON(LK(), null) : null;
        if (Array.isArray(a)) { S.addons = a; }
        if (Array.isArray(l)) { S.lib = {}; l.forEach(function (it) { if (it && it._id) S.lib[it._id] = it; }); }
    };
    function saveLibCache() {
        if (!S.lib) return;
        var keep = Object.keys(S.lib).map(function (k) { return S.lib[k]; }).filter(function (it) {
            return (it.state && it.state.timeOffset > 0 && visible(it)) || (!it.removed && !it.temp);
        }).slice(0, 300);
        if (LK()) FP.ls.setJSON(LK(), keep);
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
            var p = pending();
            Object.keys(p).forEach(function (id) { if (seenAt(p[id]) >= seenAt(map[id])) map[id] = p[id]; });
            setTimeout(S.flushPending, 0);
            S.lib = map; S.libReady = true; saveLibCache(); FP.emit('library'); return map;
        });
    };
    var lastSync = 0, SYNC_MIN = 5 * 60 * 1000;
    S.start = function () {
        S.loadCache();
        if (!api.signedIn() || FP.offline) return;
        lastSync = Date.now();
        S.refreshAddons().catch(function () {});
        if (LK()) S.refreshLibrary().catch(function () {});
        // a app fica aberta dias (Mac) ou volta do fundo horas depois (telemóvel): ao voltar à vista atualiza addons e biblioteca, no máximo de 5 em 5 minutos
        document.addEventListener('visibilitychange', function () {
            if (document.hidden || !api.signedIn() || Date.now() - lastSync < SYNC_MIN) return;
            lastSync = Date.now();
            S.refreshAddons().catch(function () {});
            if (LK()) S.refreshLibrary().catch(function () {});
        });
    };
    // trocar de perfil: a biblioteca do perfil anterior sai da memória, entra a cópia do novo (se houver) e a conta atualiza-a; quem desenha ouve 'library'
    S.switchProfile = function () {
        S.lib = null; S.libReady = false;
        var l = LK() ? FP.ls.getJSON(LK(), null) : null;
        if (Array.isArray(l)) { S.lib = {}; l.forEach(function (it) { if (it && it._id) S.lib[it._id] = it; }); }
        FP.emit('library');
        return LK() && api.signedIn() ? S.refreshLibrary().catch(function () {}) : Promise.resolve();
    };
    // espera os addons (cache ou rede) sem atrasar quem já os tem
    S.addonsNow = function () {
        if (S.addons) return Promise.resolve(S.addons);
        return S.refreshAddons();
    };

    // ---------- consultas ----------
    S.item = function (id) { return S.lib ? S.lib[id] || null : null; };
    S.inLibrary = function (id) { var it = S.item(id); return !!it && !it.removed && !it.temp; };
    // ---------- Continuar a ver: o episódio certo, o cartão e a limpeza (regras em continuar.js, as mesmas da TV) ----------
    var CT = FP.continuar, vasked = {}, cleaned = {}, healed = {}, vcache = FP.lru(40, function (id) { delete vasked[id]; });   // listas de episódios: no máximo 40 séries em memória
    S.videosOf = function (id) { return vcache.get(id) || null; };
    // a lista de episódios de uma série (uma ida à rede por série); avisa quem desenha quando chega
    S.loadVideos = function (id, type) {
        var vc = vcache.get(id); if (vc) return Promise.resolve(vc);
        if (vasked[id]) return vasked[id];
        vasked[id] = FP.addons.meta(type || 'series', id).then(function (m) {
            if (m && m.videos && m.videos.length) { vcache.set(id, m.videos); FP.emit('library'); return m.videos; }
            delete vasked[id]; return null;
        }, function () { delete vasked[id]; return null; });
        return vasked[id];
    };
    // episódios vistos (já descodificados) de um item; null enquanto a lista não está descodificada (quem desenha repete quando chega: 'library')
    function watchedMapOf(it, videos) {
        var w = it.state && it.state.watched;
        if (!w || w === 'null' || !videos) return null;
        var c = wcache[w];
        if (c && c !== 'pending') return c;
        S.episodeWatched(it._id, '', videos);
        return null;
    }
    S.plan = function (it, videos) {
        videos = videos || vcache.get(it._id) || null;
        return CT.plan(it.type, it._id, it.state, videos, watchedMapOf(it, videos), FP.today());
    };
    // o selo das capas: { season, seen, total } de uma série; null enquanto a lista de episódios ou os vistos não chegaram (nunca um «0/0»)
    S.progressOf = function (it) {
        var videos = it && it.type === 'series' && vcache.get(it._id); if (!videos) return null;
        var seen = {}, w = it.state && it.state.watched;
        if (w && w !== 'null') { seen = watchedMapOf(it, videos); if (!seen) return null; }
        var p = S.plan(it, videos), cur = p.videoId || null;
        if (p.advancedFrom) { seen = Object.assign({}, seen); seen[p.advancedFrom] = 1; }
        // sem nada visto nem começado, o selo é o da 1.ª temporada
        return CT.seasonProgress(videos, seen, it.state && it.state.video_id && it.state.video_id !== 'null' ? cur : null, FP.today());
    };
    // listas de episódios para os selos: só das capas visíveis, duas idas à rede de cada vez
    var want = [], wantBusy = 0;
    function nextWanted() {
        while (wantBusy < 2 && want.length) {
            var w = want.shift(); wantBusy++;
            S.loadVideos(w[0], 'series').then(done, done);
        }
        function done() { wantBusy--; nextWanted(); }
    }
    S.wantVideos = function (id) { if (!vcache.get(id) && !want.some(function (w) { return w[0] === id; })) { want.push([id]); nextWanted(); } };
    // o que falta, a partir de uma hora, lê-se em horas e minutos («faltam 1 h 49 min»); a regra de continuar.js (a mesma da TV) fica como está
    S.card = function (it) {
        var k = CT.card(it.type, it.state, S.plan(it), vcache.get(it._id) || null);
        if (it.type === 'movie' && k.leftMin >= 60) { var m = k.leftMin % 60; k.line2 = FP.t('faltam {t}', { t: FP.t(m ? '{h} h {m} min' : '{h} h', { h: Math.floor(k.leftMin / 60), m: m }) }); }
        return k;
    };
    // a conta ainda tem o episódio acabado como «onde parou»: marca-o visto e passa ao seguinte (relê a conta primeiro, não pisa outro aparelho)
    function heal(it) {
        var p = S.plan(it); if (!p.advancedFrom) return;
        var key = it._id + '|' + p.advancedFrom; if (healed[key]) return; healed[key] = 1;
        freshItem({ id: it._id, type: it.type, name: it.name, poster: it.poster }).then(function (rem) {
            var v = vcache.get(it._id), q = S.plan(rem, v); if (!q.advancedFrom) return;
            var from = q.advancedFrom, next = CT.nextEpisodeId(v, from, FP.today()), st = rem.state;
            return markWatched(st.watched == null ? null : String(st.watched), episodeIds(v), from).then(function (nw) {
                if (nw) st.watched = nw;
                st.timesWatched = Math.max(1, st.timesWatched || 0);
                if (next) { st.video_id = next; st.timeOffset = 1; st.duration = 0; } else { st.video_id = from; st.timeOffset = 0; leaveList(rem); }
                return put(rem);
            });
        }).catch(function () { delete healed[key]; });
    }
    function leaveList(it) { it.removed = true; it.temp = false; }   // sai da lista (Mais tarde) como no serviço de origem
    // filme preso na conta com o tempo já no fim: marcado como visto e sem tempo (relê a conta primeiro; uma vez por filme)
    function cleanStuck(it) {
        if (cleaned[it._id]) return; cleaned[it._id] = 1;
        freshItem({ id: it._id, type: it.type, name: it.name, poster: it.poster }).then(function (rem) {
            var st = rem.state; if (!CT.stuckMovie(st)) return;   // entretanto voltou a abrir: fica
            st.flaggedWatched = 1; st.timeOffset = 0; st.timesWatched = Math.max(1, st.timesWatched || 0); leaveList(rem);
            return put(rem);
        }).catch(function () { delete cleaned[it._id]; });
    }
    // Continuar a ver: itens com tempo parado, do mais recente para o mais antigo. Um filme que já cumpre a regra de acabado não aparece (e fica visto na conta);
    // numa série cujo episódio já acabou o cartão passa ao seguinte, e sem seguinte a série sai.
    S.continueItems = function () {
        var out = [], stuck = [], heals = [], need = [];
        Object.keys(S.lib || {}).forEach(function (k) {
            var it = S.lib[k], st = it.state;
            if (!st || it.type === 'other' || !visible(it) || !(st.timeOffset > 0)) return;
            if (it.type === 'movie') { if (CT.stuckMovie(st)) { stuck.push(it); return; } }
            else if (vcache.has(it._id)) { var p = S.plan(it); if (p.advancedFrom) heals.push(it); if (p.kind === 'NONE') return; }
            else need.push(it);
            out.push(it);
        });
        out.sort(function (a, b) { return String(b.state.lastWatched || '').localeCompare(String(a.state.lastWatched || '')); });
        if (stuck.length || heals.length || need.length) setTimeout(function () {
            stuck.forEach(cleanStuck); heals.forEach(heal);
            need.slice(0, 24).forEach(function (it) { S.loadVideos(it._id, it.type); });
        }, 0);
        return out;
    };
    S.progressPct = function (it) { var st = it.state || {}; return st.duration > 0 && st.timeOffset > 0 ? Math.min(100, Math.max(0, st.timeOffset / st.duration * 100)) : 0; };
    // onde parou (ms) neste vídeo, segundo a biblioteca (menos de 5 s = ainda não começou; já acabado = do início)
    S.resumeFor = function (id, videoId) {
        var it = S.item(id), st = it && it.state;
        if (!st || !(st.timeOffset > 0)) return 0;
        if (st.video_id && videoId && st.video_id !== videoId) return 0;
        if (st.timeOffset < CT.MIN_RESUME_MS) return 0;
        if (CT.isDone(st, it.type === 'movie')) return 0;
        return st.timeOffset;
    };
    S.resumeVideo = function (id) { var it = S.item(id), v = it && it.state && it.state.video_id; return v && v !== 'null' ? v : null; };

    // "Remover" do Continuar a ver: a linha do tempo volta ao início
    S.rewind = function (id) { var it = S.item(id); if (!it) return Promise.resolve(); it.state.timeOffset = 0; return put(it); };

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
    // «Continuar»: toca já, sem janela, na fonte escolhida da primeira vez para este vídeo, no minuto onde parou (FP.player.play lê o minuto da conta). Os links dos
    // debrids expiram: uma fonte guardada há mais de 2 h volta a pedir-se aos addons, em silêncio, e toca a que é a mesma (addon, qualidade, grupo, tamanho:
    // FP.continuar.matchNext). Um episódio que ainda não tocou usa a fonte igual à do episódio anterior. Só se não há fonte igual corre fallback (a janela de fontes).
    S.SRC_FRESH_MS = 2 * 3600 * 1000;
    // a fonte da lista que é «a mesma» que ref (a que se usou da última vez); null se não há
    function sameSource(ref, list) {
        var C = FP.continuar;
        function src(s) { var h = s.behaviorHints; return C.srcOf(s.addon && s.addon.name, s.name, s.description, s.url, h && h.filename, h && h.videoSize); }
        return C.matchNext(src(ref), list.filter(function (s) { return s.url && /^https?:/.test(s.url); }).map(function (s) { var c = src(s); c.stream = s; return c; }));
    }
    // a página mostra «Continuar»: a app resolve já o link da fonte que esse botão vai abrir, para o filme começar sem essa espera. list = as fontes já recebidas (ou nada)
    S.warmContinue = function (meta, videoId, list) {
        var n = window.GabiFlixNative;
        if (!n || typeof n.warm !== 'function') return false;
        var saved = S.savedSource(videoId), ref = saved || (meta.type !== 'movie' ? S.latestSourceOfSeries(meta.id, videoId) : null);
        if (!ref) return false;
        var st = saved && Date.now() - (saved.t || 0) < S.SRC_FRESH_MS ? saved : null;
        if (!st && list) { var m = sameSource(ref, list); st = m && m.stream; }
        if (!st || !/^https?:/.test(st.url || '')) return false;
        try { n.warm(st.url); } catch (e) { return false; }
        return true;
    };
    S.resumeDirect = function (meta, videoId, fallback) {
        var saved = S.savedSource(videoId), clickAt = Date.now();
        // uma fonte cujo serviço está em uso noutro aparelho não toca às cegas: abre a janela de fontes (com o aviso)
        function go(st, orElse) {
            function play() { if (!FP.player.play(meta, videoId, st, clickAt)) orElse(); }
            if (!FP.emUso.providerOf(st)) { play(); return; }
            FP.emUso.check(st).then(function (busy) { if (busy) fallback(); else play(); });
        }
        if (saved && Date.now() - (saved.t || 0) < S.SRC_FRESH_MS) go(saved, search); else search();
        function search() {
        var ref = saved || (meta.type !== 'movie' ? S.latestSourceOfSeries(meta.id, videoId) : null);
        if (!ref) { fallback(); return; }
        var type = meta.type || 'movie';
        var done = false, last = [], cancel = null, timer = 0;
        function pickSame(list) { return sameSource(ref, list); }
        function finish() {
            if (done) return; done = true; clearTimeout(timer); if (cancel) cancel();
            var m = pickSame(last);
            if (m) go(m.stream, fallback); else fallback();
        }
        S.addonsNow().then(function (addons) {
            if (done) return;
            cancel = FP.addons.streams(addons, type, videoId, function (list, end) { if (done) return; last = list; if (pickSame(list) || end) finish(); });
            timer = setTimeout(finish, 8000);
        }, function () { finish(); });
        }
    };
    // a fonte mais recente que se tocou noutro episódio desta série (para escolher a «igual» no episódio que vem); null se não há
    S.latestSourceOfSeries = function (seriesId, exceptVideoId) {
        var all = FP.ls.getJSON('fp.src', {}), best = null;
        Object.keys(all).forEach(function (k) {
            if (k.indexOf(seriesId + ':') !== 0 || k === exceptVideoId || !all[k] || !all[k].url) return;
            if (!best || (all[k].t || 0) > (all[best].t || 0)) best = k;
        });
        return best ? all[best] : null;
    };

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
    // sem rede o que se gravou fica em fp.lib.pend.<perfil> e segue quando ela voltar
    function PK() { var p = FP.profiles && FP.profiles.id(); return p ? 'fp.lib.pend.' + p : ''; }
    function pending() { var k = PK(); return k ? FP.ls.getJSON(k, {}) : {}; }
    function setPending(id, it) { var k = PK(); if (!k) return; var all = FP.ls.getJSON(k, {}); if (it) all[id] = it; else delete all[id]; FP.ls.setJSON(k, all); }
    function seenAt(it) { return String((it && it.state && it.state.lastWatched) || ''); }
    function put(it) {
        it._mtime = iso(); saveLibCache(); FP.emit('library');
        return api.libraryPut(it).then(function (r) { setPending(it._id, null); return r; }, function (e) { if (!e || !e.api) setPending(it._id, it); throw e; });
    }
    // nunca passa por cima de um progresso mais recente de outro aparelho
    var flushing = false;
    S.flushPending = function () {
        var k = PK(), all = pending(), ids = Object.keys(all);
        if (flushing || !ids.length || !api.signedIn()) return Promise.resolve();
        flushing = true;
        return ids.reduce(function (chain, id) {
            return chain.then(function () {
                return api.libraryItem(id).then(function (remote) {
                    if (PK() !== k) return null;
                    if (remote && seenAt(remote) > seenAt(all[id])) { setPending(id, null); return null; }
                    return api.libraryPut(all[id]).then(function () { if (PK() === k) setPending(id, null); });
                });
            });
        }, Promise.resolve()).catch(function () {}).then(function () { flushing = false; });
    };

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

    // lista de vistos do serviço de origem ("<último id>:<n>:<bits deflate em base64>")
    function bytesToB64(u) { var s = ''; for (var i = 0; i < u.length; i++) s += String.fromCharCode(u[i]); return btoa(s); }
    function b64ToBytes(s) { var b = atob(s), u = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u; }
    function pipe(bytes, stream) { return new Response(new Blob([bytes]).stream().pipeThrough(stream)).arrayBuffer().then(function (b) { return new Uint8Array(b); }); }
    function markWatched(serialized, ids, videoId, on) {
        if (on === undefined) on = true;
        var idxs = [].concat(videoId).map(function (v) { return ids.indexOf(v); }).filter(function (i) { return i >= 0; });
        if (!idxs.length || typeof CompressionStream === 'undefined') return Promise.resolve(serialized);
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
            idxs.forEach(function (idx) { if (on) bits[idx >> 3] |= 1 << (idx & 7); else bits[idx >> 3] &= ~(1 << (idx & 7)); });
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

    // ---------- temporada inteira ----------
    // episódios já estreados de uma temporada (sem data conta como estreado, como em nextEpisodeId)
    S.airedOfSeason = function (videos, season) {
        var today = FP.today();
        return (videos || []).filter(function (v) { var rel = String(v.released || v.firstAired || '').slice(0, 10); return v && v.id && (v.season == null ? 1 : v.season) === season && !(rel && rel > today); }).map(function (v) { return v.id; });
    };
    function watchedSet(w, ids) { return !w || w === 'null' || typeof DecompressionStream === 'undefined' ? Promise.resolve({}) : decodeWatched(String(w), ids).catch(function () { return {}; }); }
    var UNDO_KEYS = ['video_id', 'timeOffset', 'duration'];
    // marca (ou desmarca) os episódios dados numa só gravação, relendo a conta antes. «Continuar a ver» fica no episódio certo a seguir; um episódio a meio fora do
    // que se marca não se mexe. Devolve uma função que anula (só o que esta mudou).
    S.setSeasonWatched = function (meta, list, on, videos) {
        var ids = episodeIds(videos);
        return freshItem(meta).then(function (it) {
            var st = it.state, before = JSON.parse(JSON.stringify(st)), was = { removed: it.removed, temp: it.temp };
            return watchedSet(st.watched, ids).then(function (seen) {
                var changed = list.filter(function (id) { return !!seen[id] !== on; });
                return markWatched(st.watched == null ? null : String(st.watched), ids, changed, on).then(function (nw) {
                    if (changed.length && nw === st.watched) throw new Error('lista de vistos ilegível');   // nunca estraga o que lá está
                    if (changed.length) st.watched = nw;
                    changed.forEach(function (id) { if (on) seen[id] = 1; else delete seen[id]; });
                    var cur = st.video_id && st.video_id !== 'null' ? st.video_id : null, mid = st.timeOffset >= CT.MIN_RESUME_MS && !CT.isDone(st, false);
                    var inList = list.indexOf(cur) >= 0;
                    if (on && (inList || !cur || !mid)) {
                        // o seguinte por ver: depois do que se marcou (ou de onde se estava, se já ia mais à frente)
                        var from = cur && ids.indexOf(cur) > ids.indexOf(list[list.length - 1]) ? cur : list[list.length - 1];
                        var next = from === cur && !seen[cur] ? cur : CT.nextEpisodeId(videos, from, FP.today());
                        while (next && seen[next]) next = CT.nextEpisodeId(videos, next, FP.today());
                        if (next) { st.video_id = next; st.timeOffset = 1; st.duration = 0; if (it.removed) it.temp = true; }
                        else { st.video_id = list[list.length - 1]; st.timeOffset = 0; st.duration = 0; leaveList(it); }
                        st.timesWatched = Math.max(1, st.timesWatched || 0);
                    } else if (!on && !mid) {
                        var order = CT.orderedIds(videos, false, FP.today()), last = -1;
                        order.forEach(function (id, i) { if (seen[id]) last = i; });
                        var back = last < 0 ? null : order.slice(last + 1).filter(function (id) { return !seen[id]; })[0] || null;
                        if (last < 0) { st.video_id = null; st.timeOffset = 0; st.duration = 0; }   // nada visto: sai do Continuar a ver
                        else if (back) { st.video_id = back; st.timeOffset = 1; st.duration = 0; }
                    }
                    st.lastWatched = iso();
                    var after = JSON.parse(JSON.stringify(st));
                    function undo() {
                        return freshItem(meta).then(function (cur2) {
                            var s2 = cur2.state;
                            return markWatched(s2.watched == null ? null : String(s2.watched), ids, changed, !on).then(function (back2) {
                                if (changed.length) s2.watched = back2;
                                if (UNDO_KEYS.every(function (k) { return s2[k] === after[k]; })) { UNDO_KEYS.concat('timesWatched').forEach(function (k) { s2[k] = before[k]; }); cur2.removed = was.removed; cur2.temp = was.temp; }
                                s2.lastWatched = before.lastWatched;
                                return put(cur2);
                            });
                        });
                    }
                    return put(it).then(function () { return undo; });
                });
            });
        });
    };

    // A regra de guardar o progresso (a de serviço de origem.applyProgress da TV). Filme terminado: tempo 0 e visto. Episódio terminado: o item passa para o
    // SEGUINTE (video_id = o próximo, 1 ms para continuar na lista) e o terminado fica nos vistos. Sem seguinte: sem tempo e sai do Continuar a ver.
    // credits: onde começa o genérico (ms), se o leitor o soube pelo vídeo ou pela legenda; 0 = não se sabe
    S.applyProgress = function (it, meta, videos, videoId, time, length, ended, now, today, credits) {
        var st = it.state, movie = meta.type === 'movie';
        var was = st.video_id || '', before = videoId && videoId === was ? (st.timeOffset || 0) : 0;
        st.lastWatched = now; st.video_id = videoId; st.duration = length;
        var watched = Math.max(0, Math.min(time - before, length));
        st.timeWatched = (st.timeWatched || 0) + watched; st.overallTimeWatched = (st.overallTimeWatched || 0) + watched;
        // acabado: o player diz que acabou (fim, ou o genérico final detetado), passou dos 92 %, ou faltam poucos minutos (continuar.js: isFinished)
        if (it.removed) it.temp = true;   // fora da lista mas a ver: só no Continuar a ver (se acabar, leaveList desfaz)
        delete st.credits;
        if (credits > 0) st.credits = { v: videoId, ms: credits };
        var finished = ended || CT.isDone({ timeOffset: time, duration: length, video_id: videoId, credits: st.credits }, movie);
        if (finished) delete st.credits;
        var after = Promise.resolve();
        if (!finished) st.timeOffset = time;
        else {
            st.timesWatched = (st.timesWatched || 0) + 1;
            if (movie) { st.flaggedWatched = 1; st.timeOffset = 0; leaveList(it); }   // filme visto: sai do Mais tarde (removed, como no serviço de origem); o visto e o progresso ficam
            else if (!CT.hasEpisode(videos, videoId)) {
                // sem a lista de episódios (sem rede): não se sabe o seguinte. O episódio fica acabado (tempo = duração) e o Continuar a ver passa ao seguinte,
                // e põe a conta em dia, quando a lista chegar
                st.timeOffset = Math.max(time, length);
            } else {
                var next = nextEpisodeId(videos, videoId, today), ids = episodeIds(videos);
                after = markWatched(st.watched == null ? null : String(st.watched), ids, videoId).then(function (nw) { if (nw) st.watched = nw; });
                if (next) { st.video_id = next; st.timeOffset = 1; st.duration = 0; } else { st.timeOffset = 0; leaveList(it); }   // último episódio e nada a seguir: sai do Mais tarde
            }
        }
        return after;
    };

    // guarda onde o vídeo parou (vindo do player nativo)
    // more = { at: quando se viu (ms), credits: onde começa o genérico (ms) }. A entrega pode vir muito depois (a app fechou a meio do filme): vale a hora em que se viu
    S.saveProgress = function (meta, videoId, time, length, ended, more) {
        if (!api.signedIn()) return Promise.resolve();
        var at = more && more.at > 0 && more.at < Date.now() ? new Date(more.at).toISOString() : iso(), credits = (more && more.credits) || 0;
        return freshItem(meta).then(function (it) {
            var movie = meta.type === 'movie', st = it.state || {};
            // outro aparelho andou depois disto: o ponto dele fica (um episódio que se acabou de ver aqui continua a contar como visto)
            if (st.video_id && String(st.lastWatched || '') > at) {
                if (movie || !ended) return;
                return Promise.resolve(meta.videos && meta.videos.length ? meta.videos : FP.addons.meta(meta.type || 'series', meta.id).then(function (m) { return m.videos; }))
                    .then(function (v) { return markWatched(st.watched == null ? null : String(st.watched), episodeIds(v), videoId); })
                    .then(function (nw) { if (nw) { st.watched = nw; return put(it); } });
            }
            var vp = movie ? Promise.resolve(null) : Promise.resolve(meta.videos && meta.videos.length ? meta.videos : null).then(function (v) {
                if (v || !(ended || CT.isFinished(time, length, false))) return v;   // (com o genérico conhecido pode sobrar um pedido, nunca faltar)
                return FP.addons.meta(meta.type || 'series', meta.id).then(function (m) { return m.videos; }, function () { return null; });
            });
            return vp.then(function (videos) { return S.applyProgress(it, meta, videos, videoId, time, length, ended, at, FP.today(), credits); }).then(function () { return put(it); });
        });
    };
})(window);

// ---------- Mais tarde: ações sobre vários títulos de uma vez (uma só gravação na conta) ----------
(function (w) {
    'use strict';
    var FP = w.FP, S = FP.store, api = FP.api;
    function saveCache() {
        if (!S.lib) return;
        var keep = Object.keys(S.lib).map(function (k) { return S.lib[k]; }).filter(function (it) { return (it.state && it.state.timeOffset > 0 && (!it.removed || it.temp)) || (!it.removed && !it.temp); }).slice(0, 300);
        if (S.libKey()) FP.ls.setJSON(S.libKey(), keep);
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
})(window);
