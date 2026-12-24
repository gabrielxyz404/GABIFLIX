// Ponte com o leitor nativo (FP.player): argumentos para abrir, sessão guardada e o progresso que volta. O contrato com o leitor é fixo.
(function (w) {
    'use strict';
    var FP = w.FP;
    var SESSAO = 'gf-vlc-session', GUARDA_MS = 4000, VELHA_MS = 12 * 3600e3;
    var abriuEm = 0;

    function ponte() { return w.FramePlayNative || w.GabiFlixNative || null; }
    function temPonte() { var p = ponte(); return p && p.playSession ? p : null; }
    function addonsActuais() { return (FP.store && FP.store.addons) || []; }
    function perfilId() { return (FP.profiles && FP.profiles.id && FP.profiles.id()) || ''; }
    function linguas() {
        var p = FP.profiles && FP.profiles.current && FP.profiles.current();
        function uma(k) { return String((p ? p[k] : FP.settings && FP.settings.get(k)) || ''); }
        return { audioLang: uma('audioLang'), subLang: uma('subLang') };
    }
    function traducao() { return !FP.settings || FP.settings.get('traducaoAparelho') !== false; }

    function episodeTitle(meta, videoId) {
        var nome = String((meta && meta.name) || '').trim();
        if (!nome) return '';
        if (meta.type !== 'series') return nome;
        var p = String(videoId || '').split(':');
        if (p.length < 3) return '';
        var t = parseInt(p[p.length - 2], 10), e = parseInt(p[p.length - 1], 10);
        return isNaN(t) || isNaN(e) ? '' : nome + '  \u00b7  T' + t + ' E' + e;
    }

    // tudo o que o leitor precisa além do endereço e do ponto
    function extras(meta, videoId, fonte, addons) {
        var h = fonte.behaviorHints || {}, base = (fonte.addon && fonte.addon.base) || '';
        var dono = (addons || []).filter(function (a) { return base && FP.addons.base(a) === base; })[0];
        var S = FP.sources, x = {
            bases: FP.addons.streamBases(addons, meta.type, videoId),
            subBases: FP.addons.subtitleBases(addons, meta.type, videoId),
            srcAddon: dono ? FP.addons.nameOf(dono) : '',
            srcName: String(fonte.name || '').replace(/[\r\n]+/g, ' ').trim(),
            srcTitle: fonte.description || fonte.title || '',
            srcFile: h.filename || '',
            srcSize: h.videoSize || 0,
            metaBase: FP.CINEMETA,
            title: episodeTitle(meta, videoId),
            srcKey: S && S.res ? S.res.streamKey(fonte) : '',
            srcClaim4k: S && S.parse && S.parse(fonte).rank === 4 ? 1 : 0,
            traducao: traducao(),
            perfil: perfilId()
        };
        Object.assign(x, linguas());
        x.provider = FP.emUso ? FP.emUso.providerOf(fonte) : '';
        return x;
    }

    function metaCurta(meta) {
        var m = { id: meta.id, type: meta.type, name: meta.name, poster: meta.poster };
        if (meta.type === 'series' && meta.videos) m.videos = meta.videos.map(function (v) {
            return { id: v.id, season: v.season, episode: v.episode, number: v.number, released: v.released };
        });
        return m;
    }
    function guardaSessao(meta, videoId, stream, streamBase) {
        FP.ls.setJSON(SESSAO, { stream: stream, streamBase: streamBase, metaBase: FP.CINEMETA, type: meta.type, id: meta.id, videoId: videoId, at: Date.now(), meta: metaCurta(meta) });
    }
    function inicio(metaId, videoId) {
        var t = FP.store && FP.store.resumeFor ? FP.store.resumeFor(metaId, videoId) : 0;
        return String(Math.round(t || 0));
    }
    function abre(url, meta, videoId, json) {
        var p = ponte(), j = JSON.stringify(json), ms = inicio(meta.id, videoId);
        try {
            if (p.playSessionX) p.playSessionX(url, '[]', meta.type, videoId, ms, j);
            else p.playSession(url, '[]', meta.type, videoId, ms);
        } catch (e) { return false; }
        abriuEm = Date.now();
        return true;
    }

    function play(meta, videoId, fonte, horaDoToque) {
        if (!meta || !fonte || !/^https?:\/\//i.test(fonte.url || '') || !temPonte()) return false;
        if (Date.now() - abriuEm < GUARDA_MS) return true;
        var x;
        try {
            x = extras(meta, videoId, fonte, addonsActuais());
            if (horaDoToque) x.clickMs = Date.now() - horaDoToque;
            if (FP.app === 'android' && FP.emUso) x.emUso = FP.emUso.identity();
            guardaSessao(meta, videoId, fonte, (fonte.addon && fonte.addon.base) || null);
            if (FP.store && FP.store.rememberSource) FP.store.rememberSource(videoId, fonte);
        } catch (e) { if (w.console) w.console.warn(e); return false; }
        if (!abre(fonte.url, meta, videoId, x)) return false;
        if (FP.app === 'mac' && FP.emUso) FP.emUso.begin(fonte, x.title);
        return true;
    }

    function playLocal(meta, videoId, url, legendas) {
        var p = temPonte();
        if (!meta || !/^file:\/\//i.test(url || '') || !p || !p.playSessionX) return false;
        if (Date.now() - abriuEm < GUARDA_MS) return true;
        var x = { offline: 1, subsLocais: legendas || [], bases: [], subBases: [], title: episodeTitle(meta, videoId), traducao: traducao(), perfil: perfilId() };
        Object.assign(x, linguas());
        guardaSessao(meta, videoId, { url: url }, null);
        return abre(url, meta, videoId, x);
    }

    // ====================== o progresso que volta do leitor ======================
    function doTitulo(s, video) {
        if (video === s.videoId || video === s.id || video.indexOf(s.id + ':') === 0) return true;
        return ((s.meta && s.meta.videos) || []).some(function (v) { return v.id === video; });
    }
    function grava(tempo, duracao, acabou, url, video, at, creditos) {
        var s = FP.ls.getJSON(SESSAO, null);
        if (!s) return;
        var mesmoUrl = !!url && !!s.stream && s.stream.url === url;
        if (Date.now() - (s.at || 0) > VELHA_MS && !mesmoUrl && !(video && doTitulo(s, video))) { FP.ls.del(SESSAO); return; }
        tempo = Number(tempo) || 0; duracao = Number(duracao) || 0; acabou = !!acabou;
        if (!s.meta || tempo <= 0) return;
        if (video) { if (!mesmoUrl && !doTitulo(s, video)) return; }
        else if (!mesmoUrl) return;
        else video = s.videoId;
        if (acabou && duracao > 0) tempo = duracao;
        var marca = [video, Math.round(tempo), Math.round(duracao), acabou ? 1 : 0].join('|');
        var feitas = s.done || [];
        if (feitas.indexOf(marca) >= 0) return;
        if (FP.dl) try { FP.dl.watched(s.meta, video, acabou); } catch (e) {}
        return Promise.resolve().then(function () {
            return FP.store.saveProgress(s.meta, video, tempo, duracao, acabou, { at: Number(at) || 0, credits: Number(creditos) || 0 });
        }).catch(function () {}).then(function () {
            var agora = FP.ls.getJSON(SESSAO, null);
            if (agora && agora.id === s.id) {
                agora.videoId = video; agora.at = Date.now();
                agora.done = (agora.done || []).concat(marca).slice(-6);
                FP.ls.setJSON(SESSAO, agora);
            }
            FP.emit('library');
        });
    }
    // uma gravação de cada vez, pela ordem em que chegam
    var fila = Promise.resolve();
    w.gfNativeProgress = function () {
        var a = [].slice.call(arguments);
        fila = fila.then(function () { return grava.apply(null, a); }).catch(function () {});
    };

    w.gfOpenEpisodeSources = function (videoId) {
        var s = FP.ls.getJSON(SESSAO, null), id = (s && s.id) || String(videoId || '').split(':')[0];
        if (!id || !videoId) return;
        w.location.hash = '#/detail/series/' + encodeURIComponent(id) + '/' + encodeURIComponent(videoId);
    };

    FP.player = { play: play, playLocal: playLocal, extras: extras, episodeTitle: episodeTitle };
})(window);
