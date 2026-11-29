// Pré-visualização do app do Mac num navegador qualquer: abrir o site com ?gfpreview=mac
// (fica ligado neste navegador até abrir com ?gfpreview=off).
(function () {
    if (/GabiFlixApp\//.test(navigator.userAgent)) return;
    try {
        var m = /[?&#]gfpreview=(mac|off)\b/.exec(location.search + location.hash);
        if (m) { if (m[1] === 'off') localStorage.removeItem('gf-preview'); else localStorage.setItem('gf-preview', m[1]); }
        if (localStorage.getItem('gf-preview') === 'mac') document.documentElement.setAttribute('data-gf-app', 'mac');
    } catch (e) {}
})();

// GabiFlix: ajustes quando o site roda dentro do app Android.
// Os vídeos tocam no player do próprio Stremio. Versões antigas do GabiFlix ligavam o
// "reprodutor externo = VLC"; aqui isso é desfeito uma vez, voltando ao player do Stremio.
(function () {
    var inApp = /GabiFlixApp\//.test(navigator.userAgent);
    if (!inApp) return;
    document.documentElement.setAttribute('data-gf-app', /GabiFlixApp\/mac/.test(navigator.userAgent) ? 'mac' : 'android');

    var KEY = 'gf-app-player-stremio';
    try { if (localStorage.getItem(KEY)) return; } catch (e) {}

    var tries = 0;
    (function usePlayerStremio() {
        var core = window.core && (window.core.transport || window.core);
        if (!core || typeof core.getState !== 'function') { if (++tries < 60) setTimeout(usePlayerStremio, 500); return; }
        Promise.resolve(core.getState('ctx')).then(function (ctx) {
            var settings = ctx && ctx.profile && ctx.profile.settings;
            if (!settings) { if (++tries < 60) setTimeout(usePlayerStremio, 500); return; }
            if (settings.playerType === 'vlc') {
                core.dispatch({ action: 'Ctx', args: { action: 'UpdateSettings', args: Object.assign({}, settings, { playerType: null }) } });
            }
            try { localStorage.setItem(KEY, '1'); } catch (e) {}
        }).catch(function () { if (++tries < 60) setTimeout(usePlayerStremio, 500); });
    })();
})();

// ---------- VLC do app como player principal ----------
// Com o app novo (window.GabiFlixNative.playSession), todo vídeo com link direto toca no VLC do app:
// com legendas em português (o player busca no OpenSubtitles), começando de onde parou, e ao voltar o progresso
// é salvo no Stremio (Continuar assistindo). Trailers do YouTube continuam no player do site.
(function () {
    var N = window.GabiFlixNative;
    if (!N || typeof N.playSession !== 'function') return;
    document.documentElement.setAttribute('data-gf-vlc', '1');
    var SESSION = 'gf-vlc-session';

    function core() {
        var c = window.core && (window.core.transport || window.core);
        return c && typeof c.getState === 'function' ? c : null;
    }
    function b64ToBytes(s) {
        s = s.replace(/-/g, '+').replace(/_/g, '/');
        while (s.length % 4) s += '=';
        var bin = atob(s), out = new Uint8Array(bin.length);
        for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
        return out;
    }
    function decodeStream(part) {
        if (typeof DecompressionStream === 'undefined') return Promise.reject(new Error('sem DecompressionStream'));
        var ds = new Blob([b64ToBytes(decodeURIComponent(part))]).stream().pipeThrough(new DecompressionStream('deflate'));
        return new Response(ds).text().then(JSON.parse);
    }
    // "#/player/{stream}/{addon das fontes}/{addon do título}/{tipo}/{id}/{episódio}"
    function parseLink(link) {
        var m = String(link || '').match(/\/player\/([^?#]+)/);
        if (!m) return null;
        var p = m[1].split('/').map(function (x) { try { return decodeURIComponent(x); } catch (e) { return x; } });
        var pos = String(link).match(/[?&]position=(\d+(?:\.\d+)?)/); // segundos, vindo do Continuar assistindo
        return { rawStream: m[1].split('/')[0], streamBase: p[1] || null, metaBase: p[2] || null, type: p[3] || null, id: p[4] || null,
            videoId: p[5] || p[4] || null, position: pos ? Math.round(parseFloat(pos[1]) * 1000) : 0 };
    }

    // onde parou, segundo o Stremio (só se for o mesmo episódio)
    function startFor(id, videoId) {
        var c = core();
        if (!c) return Promise.resolve(0);
        function pick(lib) {
            var st = lib && lib.state;
            if (!st || !(st.timeOffset > 0)) return 0;
            if (st.video_id && videoId && st.video_id !== videoId) return 0;
            if (st.duration > 0 && st.timeOffset > st.duration * 0.95) return 0;
            return st.timeOffset;
        }
        return Promise.all([
            Promise.resolve(c.getState('meta_details')).catch(function () { return null; }),
            Promise.resolve(c.getState('continue_watching_preview')).catch(function () { return null; })
        ]).then(function (r) {
            var md = r[0], cw = r[1];
            if (md && md.libraryItem && md.libraryItem._id === id) { var a = pick(md.libraryItem); if (a) return a; }
            var it = cw && (cw.items || []).filter(function (x) { return x && x._id === id; })[0];
            return pick(it);
        }).catch(function () { return 0; });
    }

    var lastLaunch = 0;
    function launch(stream, info) {
        if (!stream || !/^https?:\/\//i.test(stream.url || '')) return false;
        // toques repetidos não abrem o player duas vezes
        if (Date.now() - lastLaunch < 4000) return true;
        lastLaunch = Date.now();
        try {
            localStorage.setItem(SESSION, JSON.stringify({ stream: stream, streamBase: info.streamBase, metaBase: info.metaBase,
                type: info.type, id: info.id, videoId: info.videoId, at: Date.now() }));
        } catch (e) {}
        // abre na hora: as legendas PT o próprio player busca enquanto o vídeo carrega
        var timeout = new Promise(function (res) { setTimeout(function () { res(null); }, 1500); });
        Promise.all([
            Promise.resolve(info.position > 0 ? info.position : startFor(info.id, info.videoId)).catch(function () { return 0; }),
            Promise.race([streamExtras(stream, info), timeout]).catch(function () { return null; })
        ]).then(function (r) {
            var start = r[0], extra = r[1];
            try {
                if (extra && typeof N.playSessionX === 'function') N.playSessionX(stream.url, '[]', String(info.type || ''), String(info.videoId || ''), String(Math.round(start || 0)), JSON.stringify(extra));
                else N.playSession(stream.url, '[]', String(info.type || ''), String(info.videoId || ''), String(Math.round(start || 0)));
            } catch (e) {}
        });
        return true;
    }

    // ---------- dados para o próximo episódio automático e a fonte de reserva ----------
    function addonBase(a) { return String((a && a.transportUrl) || '').replace(/\/manifest\.json.*$/, ''); }
    function servesStream(a, type, id) {
        var m = a && a.manifest;
        if (!m || !m.resources) return false;
        for (var i = 0; i < m.resources.length; i++) {
            var r = m.resources[i], types = m.types, prefixes = m.idPrefixes;
            if (typeof r === 'string') { if (r !== 'stream') continue; }
            else if (r && typeof r === 'object') { if (r.name !== 'stream') continue; if (r.types) types = r.types; if (r.idPrefixes) prefixes = r.idPrefixes; }
            else continue;
            if (types && types.indexOf(type) < 0) continue;
            if (prefixes && prefixes.length && !prefixes.some(function (p) { return String(id).indexOf(p) === 0; })) continue;
            return true;
        }
        return false;
    }
    function episodeTitle(info) {
        if (info.type !== 'series') return '';
        var t = document.querySelector('.gf-d-title');
        var name = t ? String(t.textContent || '').trim() : '';
        var p = String(info.videoId || '').split(':');
        if (!name || p.length < 3) return '';
        return name + '  ·  T' + parseInt(p[p.length - 2], 10) + ' E' + parseInt(p[p.length - 1], 10);
    }
    function streamExtras(stream, info) {
        var c = core();
        if (!c) return Promise.resolve(null);
        return Promise.resolve(c.getState('ctx')).then(function (ctx) {
            var addons = (ctx && ctx.profile && ctx.profile.addons) || [], bases = [], srcAddon = '';
            addons.forEach(function (a) {
                var b = addonBase(a);
                if (!/^https?:/.test(b)) return;
                if (info.streamBase && b === String(info.streamBase).replace(/\/manifest\.json.*$/, '')) srcAddon = (a.manifest && a.manifest.name) || '';
                if (servesStream(a, info.type, info.videoId)) bases.push({ n: (a.manifest && a.manifest.name) || 'Addon', b: b });
            });
            var h = (stream && stream.behaviorHints) || {};
            return { bases: bases, srcAddon: srcAddon, srcName: String((stream && stream.name) || '').replace(/\n/g, ' '), srcTitle: String((stream && (stream.title || stream.description)) || ''),
                srcFile: h.filename || '', srcSize: h.videoSize || 0, metaBase: /^https?:/.test(info.metaBase || '') ? info.metaBase : '', title: episodeTitle(info) };
        });
    }

    // o player nativo fechou sem fonte igual no episódio seguinte: abre a janela de fontes dele (a que o site usa)
    window.gfOpenEpisodeSources = function (videoId) {
        if (typeof window.gfOpenSheet === 'function') window.gfOpenSheet(videoId);
    };

    // usado pela página do título: true = o VLC cuidou
    window.gfPlayNative = function (link, stream) {
        var info = parseLink(link);
        if (!info) return false;
        if (stream) return launch(stream, info);
        decodeStream(info.rawStream).then(function (s) {
            if (!launch(s, info) && window.gfGo) window.gfGo(link); // sem link direto: player do site
        }).catch(function () { if (window.gfGo) window.gfGo(link); });
        return true;
    };

    // o progresso volta do VLC: salva no Stremio como o player do site faria
    var saving = false, pendingRewind = {};
    function rewindNow(id) {
        var c = core();
        if (!c || !id) return;
        try {
            c.dispatch({ action: 'Ctx', args: { action: 'RewindLibraryItem', args: id } });
            c.dispatch({ action: 'Ctx', args: { action: 'DismissNotificationItem', args: id } });
        } catch (e) {}
    }
    // "Remover" do Continuar assistindo: se o progresso ainda estiver sendo salvo, remove de novo no fim
    window.gfRewind = function (id) {
        rewindNow(id);
        if (saving) pendingRewind[id] = true;
    };
    // vários progressos podem chegar de uma vez (o player passou por vários episódios): um de cada vez, em ordem
    var queue = [];
    window.gfNativeProgress = function (time, length, ended, mediaUrl, videoId) {
        queue.push({ time: time, length: length, ended: ended, mediaUrl: mediaUrl, videoId: videoId || '' });
        pump();
    };
    function pump() {
        if (saving || !queue.length) return;
        var q = queue.shift();
        if (!saveOne(q)) pump();
    }
    function nextVideoId(videos, cur) {
        var list = (videos || []).filter(function (v) { return v && v.id && v.season >= 0 && (v.episode >= 0 || v.number >= 0); })
            .map(function (v) { return { id: v.id, s: v.season, e: v.episode >= 0 ? v.episode : v.number, rel: String(v.released || '').slice(0, 10) }; })
            .sort(function (a, b) { return a.s - b.s || a.e - b.e; });
        var i = list.map(function (x) { return x.id; }).indexOf(cur);
        if (i < 0) return null;
        var special = list[i].s === 0, today = new Date().toISOString().slice(0, 10);
        for (var k = i + 1; k < list.length; k++) {
            if (list[k].s === 0 && !special) continue;
            if (list[k].rel && list[k].rel > today) return null;
            return list[k].id;
        }
        return null;
    }
    // Terminou um episódio: o Continuar assistindo tem de mostrar o SEGUINTE (video_id = o próximo, com 1 ms para continuar na lista). Se o
    // Stremio já fez isso sozinho, não mexe; senão grava o item pela conta (a mesma API do Stremio) e pede a sincronização da biblioteca.
    function ensureNextEpisode(c, s, videos, item) {
        try {
            var next = nextVideoId(videos, s.videoId);
            if (!next || !item || !item.state) return;
            if (item.state.video_id === next && item.state.timeOffset > 0) return;
            Promise.resolve(c.getState('ctx')).then(function (ctx) {
                var key = ctx && ctx.profile && ctx.profile.auth && ctx.profile.auth.key;
                if (!key) return;
                var it = JSON.parse(JSON.stringify(item));
                it.state.video_id = next; it.state.timeOffset = 1; it.state.duration = 0;
                it._mtime = new Date().toISOString();
                return fetch('https://api.strem.io/api/datastorePut', { method: 'POST', headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ authKey: key, collection: 'libraryItem', changes: [it] }) }).then(function () {
                    try { c.dispatch({ action: 'Ctx', args: { action: 'SyncLibraryWithAPI' } }); } catch (e) {}
                });
            }).catch(function () {});
        } catch (e) {}
    }
    // true = começou a salvar (pump continua quando acabar); false = nada a salvar
    function saveOne(q) {
        var time = q.time, length = q.length, ended = q.ended, mediaUrl = q.mediaUrl;
        var s = null;
        try { s = JSON.parse(localStorage.getItem(SESSION) || 'null'); } catch (e) {}
        var c = core();
        if (!s || !c || !(time > 0)) return false;
        if (q.videoId && q.videoId !== s.videoId) {
            // outro episódio aberto pelo próprio player (próximo episódio / outra fonte): mesma série e addons, o vídeo e o link são os dele
            s = Object.assign({}, s, { videoId: q.videoId, stream: { url: mediaUrl } });
        } else if (mediaUrl && s.stream && s.stream.url && s.stream.url !== mediaUrl && !q.videoId) {
            return false; // o progresso tem que ser do mesmo vídeo que foi aberto
        }
        saving = true;
        if (ended && length > 0) time = length;
        var series = s.type === 'series';
        // se o Stremio recusar o pedido (ainda sem estar pronto), "saving" não pode ficar ligado: senão NENHUM progresso seguinte seria salvo até fechar o app
        try {
            c.dispatch({ action: 'Load', args: { model: 'Player', args: {
                stream: s.stream,
                streamRequest: s.streamBase && s.type && s.videoId ? { base: s.streamBase, path: { resource: 'stream', type: s.type, id: s.videoId, extra: [] } } : null,
                metaRequest: s.metaBase && s.type && s.id ? { base: s.metaBase, path: { resource: 'meta', type: s.type, id: s.id, extra: [] } } : null,
                subtitlesPath: null
            } } }, 'player');
        } catch (e) { saving = false; return false; }
        var tries = 0;
        (function wait() {
            Promise.resolve(c.getState('player')).then(function (st) {
                // o item da biblioteca carregado é o que o Stremio atualiza; ao terminar uma série espera também a ficha (episódios) para saber o próximo
                var ready = st && st.libraryItem && (!(ended && series && s.metaBase) || (st.metaItem && st.metaItem.content));
                if (!ready && ++tries < (ended && series ? 60 : 40)) { setTimeout(wait, 150); return; }
                var tc = { action: 'Player', args: { action: 'TimeChanged', args: { time: Math.round(time), duration: Math.round(length || 0), device: 'android' } } };
                c.dispatch(tc, 'player');
                var meta = st && st.metaItem && st.metaItem.content;
                if (ended) {
                    // terminou: marca como visto (filme) ou o episódio como visto (série)
                    c.dispatch({ action: 'Player', args: { action: 'Ended' } }, 'player');
                    var vid = meta && (meta.videos || []).filter(function (v) { return v && v.id === s.videoId; })[0];
                    if (series && vid) c.dispatch({ action: 'Player', args: { action: 'MarkVideoAsWatched', args: [vid, true] } }, 'player');
                    else if (!series) c.dispatch({ action: 'Ctx', args: { action: 'LibraryItemMarkAsWatched', args: { id: s.id, is_watched: true } } });
                }
                setTimeout(function () {
                    var after = ended && series ? Promise.resolve(c.getState('player')).catch(function () { return null; }) : Promise.resolve(null);
                    after.then(function (st2) {
                        if (ended && series) ensureNextEpisode(c, s, meta && meta.videos, (st2 && st2.libraryItem) || st.libraryItem);
                        c.dispatch({ action: 'Player', args: { action: 'PausedChanged', args: { paused: true } } }, 'player');
                        setTimeout(function () {
                            c.dispatch({ action: 'Unload' }, 'player');
                            if (!queue.length) { try { localStorage.removeItem(SESSION); } catch (e) {} }
                            saving = false;
                            var again = Object.keys(pendingRewind);
                            pendingRewind = {};
                            if (again.length) setTimeout(function () { again.forEach(rewindNow); }, 300);
                            // o Stremio leva alguns segundos para atualizar a lista: confere de novo
                            [300, 2500].forEach(function (ms) {
                                setTimeout(function () { if (typeof window.gfRefreshContinue === 'function') window.gfRefreshContinue(); }, ms);
                            });
                            pump();
                        }, 250);
                    });
                }, 150);
            }).catch(function () { saving = false; pump(); });
        })();
        return true;
    }

    // se algum botão abrir o player do site (ex.: Continuar assistindo), o vídeo vai para o VLC
    var busy = '';
    function check() {
        var m = location.hash.match(/^#\/player\//);
        if (!m || busy === location.hash) return;
        busy = location.hash;
        var info = parseLink(location.hash);
        decodeStream(info.rawStream).then(function (stream) {
            if (!/^https?:\/\//i.test((stream && stream.url) || '')) return; // trailer do YouTube: fica no site
            if (launch(stream, info)) history.back();
        }).catch(function () {}).then(function () { setTimeout(function () { busy = ''; }, 1500); });
    }
    window.addEventListener('hashchange', check);
    window.addEventListener('popstate', check);
    ['pushState', 'replaceState'].forEach(function (fn) {
        var orig = history[fn];
        history[fn] = function () { var r = orig.apply(this, arguments); setTimeout(check, 0); return r; };
    });
    check();
})();
