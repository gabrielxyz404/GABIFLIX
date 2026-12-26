// Tocar: entrega o vídeo ao player nativo da app (Mac e telemóvel) pela ponte window.FramePlayNative (nome antigo: GabiFlixNative), com os dados que o player precisa:
// endereço, tipo, episódio, onde retomar e o JSON com os addons/fonte de reserva/próximo episódio.
// O progresso volta pelo player em window.gfNativeProgress e é gravado na biblioteca da conta.
(function (w) {
    'use strict';
    var FP = w.FP, SESSION = 'gf-vlc-session', lastLaunch = 0;

    function episodeTitle(meta, videoId) {
        // filme: só o nome do filme (nunca o nome do ficheiro da fonte)
        if (meta.type !== 'series') return String(meta.name || '').trim();
        var p = String(videoId || '').split(':');
        if (!meta.name || p.length < 3) return '';
        return meta.name + '  ·  T' + parseInt(p[p.length - 2], 10) + ' E' + parseInt(p[p.length - 1], 10);
    }
    // dados para o próximo episódio automático e a fonte de reserva
    function extras(meta, videoId, stream, addons) {
        var h = stream.behaviorHints || {}, srcAddon = '', srcBase = stream.addon && stream.addon.base;
        (addons || []).forEach(function (a) {
            var b = FP.addons.base(a);
            if (srcBase && /^https?:/.test(b) && b === srcBase) srcAddon = FP.addons.nameOf(a);
        });
        return { bases: FP.addons.streamBases(addons, meta.type, videoId), subBases: FP.addons.subtitleBases(addons, meta.type, videoId), srcAddon: srcAddon, srcName: String(stream.name || '').replace(/\n/g, ' '),
            srcTitle: String(stream.description || ''), srcFile: h.filename || '', srcSize: h.videoSize || 0, metaBase: FP.CINEMETA, title: episodeTitle(meta, videoId),
            // 4K de verdade: a chave da fonte (nome do ficheiro + tamanho) e se dizia 4K; o leitor mede a imagem e, se não for 4K, regista-o (window.gfNot4k)
            srcKey: FP.sources.res.streamKey(stream), srcClaim4k: FP.sources.res.claims4k(stream.name, stream.description || stream.title) ? 1 : 0,
            // definição "Tradução no aparelho" (ligada por omissão): sem legendas na língua do perfil, o leitor traduz a inglesa no próprio aparelho (telemóvel e Mac)
            traducao: FP.settings.get('traducaoAparelho') !== false,
            // o perfil em uso e as línguas dele (o leitor lembra as escolhas por perfil); sem perfil vão as das definições
            perfil: (FP.profiles && FP.profiles.id()) || '', audioLang: lang('audioLang'), subLang: lang('subLang'), uiLang: FP.lang(), conta: FP.api.authKey() };
    }
    function lang(k) {
        if (k === 'audioLang' && FP.audioFiltro) return FP.audioFiltro;   // a língua escolhida no filtro da janela de fontes (v-fontes.js) manda neste vídeo
        var p = FP.profiles && FP.profiles.current();
        return String((p ? p[k] : FP.settings.get(k)) || '');
    }

    // devolve true se o player nativo abriu; false se não há ponte (navegador) ou a fonte não tem link direto
    // clickAt (Date.now() do toque em «Continuar»): o relatório de arranque conta também o tempo a procurar a fonte
    function play(meta, videoId, stream, clickAt) {
        var N = (w.FramePlayNative || w.GabiFlixNative);
        if (!stream || !/^https?:\/\//i.test(stream.url || '')) return false;
        if (!N || typeof N.playSession !== 'function') return false;
        if (Date.now() - lastLaunch < 4000) return true;   // toques repetidos não abrem o player duas vezes
        lastLaunch = Date.now();
        var slim = { id: meta.id, type: meta.type, name: meta.name, poster: meta.poster || '' };
        if (meta.type === 'series' && meta.videos) slim.videos = meta.videos.map(function (v) { return { id: v.id, season: v.season, episode: v.episode, number: v.number, released: v.released }; });
        FP.ls.setJSON(SESSION, { stream: stream, streamBase: stream.addon && stream.addon.base || null, metaBase: FP.CINEMETA, type: meta.type, id: meta.id, videoId: videoId, at: Date.now(), meta: slim });
        FP.store.rememberSource(videoId, stream);
        var start = FP.store.resumeFor(meta.id, videoId);
        var x = extras(meta, videoId, stream, FP.store.addons);
        if (clickAt) x.clickMs = Math.max(0, Date.now() - clickAt);
        x.provider = FP.emUso.providerOf(stream);   // ver por Real-Debrid pausa a transferência por ele
        if (FP.app === 'android') x.emUso = FP.emUso.identity();   // a app regista o «em uso» ao abrir e fechar o leitor
        try {
            if (typeof N.playSessionX === 'function') N.playSessionX(stream.url, '[]', String(meta.type || ''), String(videoId || ''), String(Math.round(start || 0)), JSON.stringify(x));
            else N.playSession(stream.url, '[]', String(meta.type || ''), String(videoId || ''), String(Math.round(start || 0)));
        } catch (e) { return false; }
        if (FP.app === 'mac') FP.emUso.begin(stream, x.title);
        return true;
    }

    // um vídeo transferido: o ficheiro e as legendas guardadas; sem addons (nada vai à rede por causa dele)
    function playLocal(meta, videoId, url, subs) {
        var N = (w.FramePlayNative || w.GabiFlixNative);
        if (!N || typeof N.playSessionX !== 'function' || !/^file:\/\//.test(url || '')) return false;
        if (Date.now() - lastLaunch < 4000) return true;
        lastLaunch = Date.now();
        FP.ls.setJSON(SESSION, { stream: { url: url }, streamBase: null, metaBase: FP.CINEMETA, type: meta.type, id: meta.id, videoId: videoId, at: Date.now(), meta: meta });
        var x = { offline: 1, subsLocais: subs || [], bases: [], subBases: [], title: episodeTitle(meta, videoId), traducao: FP.settings.get('traducaoAparelho') !== false,
            perfil: (FP.profiles && FP.profiles.id()) || '', audioLang: lang('audioLang'), subLang: lang('subLang'), uiLang: FP.lang(), conta: FP.api.authKey() };
        try { N.playSessionX(url, '[]', String(meta.type || ''), String(videoId || ''), String(Math.round(FP.store.resumeFor(meta.id, videoId) || 0)), JSON.stringify(x)); } catch (e) { return false; }
        return true;
    }

    // ---------- progresso que volta do player ----------
    // A sessão (o que foi tocado) NÃO se apaga ao esvaziar a fila: no Mac, quando o player passa sozinho ao episódio seguinte, o que acabou é entregue
    // logo e a entrega seguinte (fechar a meio do 2.º episódio, ou ele acabar) chega depois; sem sessão seria descartada. Atualiza-se (videoId, at) e
    // expira por idade (12 h) ou é substituída no play seguinte. Uma entrega repetida (mesmo vídeo, tempo e fim) não se grava duas vezes.
    var SESSION_MAX_AGE = 12 * 3600 * 1000, queue = [], saving = false;
    function sig(videoId, q) { return [videoId, Math.round(q.time), Math.round(q.length || 0), q.ended ? 1 : 0].join('|'); }
    function sameTitle(s, q) {
        if (q.videoId) return q.videoId === s.videoId || q.videoId === s.id || String(q.videoId).indexOf(s.id + ':') === 0;
        return !!(q.mediaUrl && s.stream && s.stream.url === q.mediaUrl);
    }
    function pump() {
        if (saving || !queue.length) return;
        var q = queue.shift(), s = FP.ls.getJSON(SESSION, null);
        // uma sessão antiga só cai se a entrega não for dela: um filme deixado em pausa de um dia para o outro perdia o ponto ao fim de 12 h
        if (s && s.at && Date.now() - s.at > SESSION_MAX_AGE && !sameTitle(s, q)) { FP.ls.del(SESSION); s = null; }
        if (!s || !s.meta || !(q.time > 0)) { pump(); return; }
        var videoId = s.videoId;
        if (q.videoId && q.videoId !== s.videoId) videoId = q.videoId;                     // o player passou para outro episódio sozinho
        else if (q.mediaUrl && s.stream && s.stream.url && s.stream.url !== q.mediaUrl && !q.videoId) { pump(); return; }   // tem de ser o mesmo vídeo
        var time = q.time;
        if (q.ended && q.length > 0) time = q.length;
        var sg = sig(videoId, { time: time, length: q.length, ended: q.ended });
        if (q.src && /^https?:/.test(q.mediaUrl || '')) {
            var was = FP.store.savedSource(videoId);
            if (!was || was.url !== q.mediaUrl) FP.store.rememberSource(videoId, { url: q.mediaUrl, name: q.src.name, description: q.src.title, addon: { name: q.src.addon } });
        }
        if ((s.done || []).indexOf(sg) >= 0) { pump(); return; }                           // já gravado
        saving = true;
        if (FP.dl) FP.dl.watched(s.meta, videoId, !!q.ended || (q.length > 0 && FP.continuar.isDone({ timeOffset: time, duration: q.length, video_id: videoId, credits: q.credits > 0 ? { v: videoId, ms: q.credits } : null }, s.meta.type === 'movie')));
        FP.store.saveProgress(s.meta, videoId, time, q.length || 0, !!q.ended, { at: q.at, credits: q.credits }).catch(function () {}).then(function () {
            var cur = FP.ls.getJSON(SESSION, null);
            if (cur && cur.meta && cur.id === s.id) { cur.videoId = videoId; cur.at = Date.now(); cur.done = (cur.done || []).concat(sg).slice(-6); FP.ls.setJSON(SESSION, cur); }
            saving = false;
            FP.emit('library');
            pump();
        });
    }
    // at = quando se viu (ms); credits = onde começa o genérico (ms). Uma app antiga não os manda
    // src = a fonte que tocou de facto: se o leitor passou sozinho para outra, o «Continuar» abre essa
    w.gfNativeProgress = function (time, length, ended, mediaUrl, videoId, at, credits, src) {
        queue.push({ src: src || null, time: time, length: length, ended: ended, mediaUrl: mediaUrl, videoId: videoId || '', at: at || 0, credits: credits || 0 });
        pump();
    };
    // o player fechou sem fonte igual no episódio seguinte: abre a janela de fontes dele
    w.gfOpenEpisodeSources = function (videoId) {
        var s = FP.ls.getJSON(SESSION, null), p = String(videoId || '').split(':');
        var id = s && s.id || p[0];
        if (id && videoId) location.hash = '#/detail/series/' + encodeURIComponent(id) + '/' + encodeURIComponent(videoId);
    };

    FP.player = { play: play, playLocal: playLocal, extras: extras, episodeTitle: episodeTitle };
})(window);
