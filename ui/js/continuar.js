// As regras do «Continuar a ver» (lógica pura, sem rede nem ecrã). Espelho de ContinueRules.java e EpisodeFlow.java (matchNext) da app Android:
// os dois lados leem os mesmos casos em tools/continuar-netflix-test/casos.json.
(function (root) {
    'use strict';
    var C = {};
    C.MIN_RESUME_MS = 5000;
    C.DONE_FRAC = 0.92;

    // parou em off ms de dur ms: já viu o essencial? Passou dos 92 %, ou falta menos de max(7 %, 8 min) num filme (max(5 %, 2 min) num episódio). Duração desconhecida: nunca.
    C.isFinished = function (off, dur, movie) {
        off = off || 0; dur = dur || 0;
        if (dur <= 0 || off <= 0) return false;
        if (off > dur * C.DONE_FRAC) return true;
        var frac = movie ? 0.07 : 0.05, min = movie ? 8 * 60000 : 2 * 60000;
        return dur - off < Math.max(Math.floor(dur * frac), min);
    };
    // o estado guardado já acabou? Se o leitor sabia onde começa o genérico deste vídeo (state.credits = {v, ms}), só conta a partir daí; senão, os números
    C.isDone = function (st, movie) {
        if (!st) return false;
        var c = st.credits, dur = st.duration || 0;
        if (c && c.v && c.v === st.video_id && c.ms >= dur / 2 && c.ms <= dur) return (st.timeOffset || 0) >= c.ms;
        return C.isFinished(st.timeOffset, dur, movie);
    };
    C.stuckMovie = function (st) { return C.isDone(st, true); };

    function rel(v) { return String(v.released || v.firstAired || '').slice(0, 10); }
    function epNum(v) { return v.episode != null && v.episode >= 0 ? v.episode : (v.number != null && v.number >= 0 ? v.number : -1); }
    // ids dos episódios na ordem de ver; "Especiais" (temporada 0) só com includeSpecials; os que ainda não estrearam ficam de fora
    C.orderedIds = function (videos, includeSpecials, today) {
        return (videos || []).filter(function (v) {
            if (!v || !v.id) return false;
            var s = v.season != null ? v.season : -1, e = epNum(v);
            if (s < 0 || e < 0 || (s === 0 && !includeSpecials)) return false;
            return !(today && rel(v) && rel(v) > today);
        }).map(function (v) { return { id: v.id, s: v.season, e: epNum(v) }; })
          .sort(function (a, b) { return a.s - b.s || a.e - b.e; }).map(function (x) { return x.id; });
    };
    C.hasEpisode = function (videos, id) { return (videos || []).some(function (v) { return v && v.id === id; }); };
    // o episódio depois de cur (as "Especiais" só seguem especiais; um que ainda não saiu não conta); null = não há (ou não se sabe)
    C.nextEpisodeId = function (videos, cur, today) {
        if (!videos || !cur) return null;
        var list = videos.filter(function (v) { return v && v.id && v.season >= 0 && epNum(v) >= 0; })
            .map(function (v) { return { id: v.id, s: v.season, e: epNum(v), rel: rel(v) }; })
            .sort(function (a, b) { return a.s - b.s || a.e - b.e; });
        var i = list.map(function (x) { return x.id; }).indexOf(cur);
        if (i < 0) return null;
        var special = list[i].s === 0;
        for (var k = i + 1; k < list.length; k++) {
            if (list[k].s === 0 && !special) continue;
            if (today && list[k].rel && list[k].rel > today) return null;
            return list[k].id;
        }
        return null;
    };
    function firstUnwatched(videos, watched, today) {
        var ids = C.orderedIds(videos, false, today);
        if (!ids.length) ids = C.orderedIds(videos, true, today);
        for (var i = 0; i < ids.length; i++) if (!watched || !watched[ids[i]]) return ids[i];
        return null;
    }
    function normId(v) { return !v || v === 'null' ? null : v; }
    function P(kind, videoId, startMs, advancedFrom) { return { kind: kind, videoId: videoId == null ? null : videoId, startMs: startMs || 0, advancedFrom: advancedFrom == null ? null : advancedFrom }; }
    // O que fazer com um item da biblioteca: RESUME (tocar videoId no minuto startMs), NEXT (tocar o episódio do início), NONE (sai da lista), NEED_VIDEOS (falta a lista de episódios).
    // videos = lista da ficha (null = não se sabe); watched = {id: 1} dos episódios vistos (null = não se sabe)
    C.plan = function (type, id, st, videos, watched, today) {
        st = st || {};
        var off = st.timeOffset || 0;
        if (type === 'movie') {
            if (C.isDone(st, true)) return P('NONE', id);
            return P('RESUME', id, off >= C.MIN_RESUME_MS ? off : 0);
        }
        var vid = normId(st.video_id), known = !!(videos && videos.length);
        function advance() {
            if (!known) return P('NEED_VIDEOS', vid);
            var nx = C.nextEpisodeId(videos, vid, today);
            return nx == null ? P('NONE', vid, 0, vid) : P('NEXT', nx, 0, vid);
        }
        if (!vid || (known && !C.hasEpisode(videos, vid))) {
            if (!known) return P('NEED_VIDEOS');
            var f = firstUnwatched(videos, watched, today);
            return f == null ? P('NONE') : P('NEXT', f);
        }
        if (off > 0 && C.isDone(st, false)) return advance();
        if (off >= C.MIN_RESUME_MS) return P('RESUME', vid, off);
        if (watched && watched[vid]) return advance();
        return P('NEXT', vid);
    };
    // O selo das capas: os episódios vistos da temporada em que a pessoa vai (a de «cur», o próximo a ver; sem isso a do último visto, ou a 1.ª). Só estreados, sem especiais.
    // A mesma regra de tv/SeriesProgress (casos partilhados em tools/continuar-netflix-test/progresso-casos.json). null = nada a mostrar
    C.seasonProgress = function (videos, seen, cur, today) {
        var eps = (videos || []).filter(function (v) { var rel = String((v && (v.released || v.firstAired)) || '').slice(0, 10); return v && v.id && (v.season == null ? 1 : v.season) > 0 && !(rel && today && rel > today); })
            .map(function (v, i) { return { id: v.id, s: v.season == null ? 1 : v.season, e: v.episode != null ? v.episode : v.number || 0, i: i }; })
            .sort(function (a, b) { return a.s - b.s || a.e - b.e || a.i - b.i; });
        if (!eps.length) return null;
        seen = seen || {};
        var at = -1, last = -1;
        eps.forEach(function (x, i) { if (x.id === cur) at = i; if (seen[x.id]) last = i; });
        if (at < 0) at = last < 0 ? 0 : last;
        if (at === last && seen[eps[at].id] && at + 1 < eps.length && !seen[eps[at + 1].id] && !cur) at++;
        var season = eps[at].s, list = eps.filter(function (x) { return x.s === season; });
        return { season: season, seen: list.filter(function (x) { return seen[x.id]; }).length, total: list.length };
    };
    // "T1 E2" a partir de tt123:1:2; "" se não for um episódio
    C.episodeTag = function (videoId) {
        var p = String(videoId || '').split(':');
        if (p.length < 3) return '';
        var s = parseInt(p[p.length - 2], 10), e = parseInt(p[p.length - 1], 10);
        return isNaN(s) || isNaN(e) ? '' : 'T' + s + ' E' + e;
    };
    C.episodeName = function (videos, videoId) {
        var v = (videos || []).filter(function (x) { return x && x.id === videoId; })[0];
        if (!v) return '';
        var n = String(v.name || v.title || '').trim();
        return n === 'null' ? '' : n;
    };

    // O que o cartão mostra: line2 (episódio, ou «faltam X min» num filme), badge («Próximo episódio» se o episódio ainda não começou), pct da barra (-1 = sem barra), leftMin
    C.card = function (type, st, plan, videos) {
        st = st || {};
        var off = st.timeOffset || 0, dur = st.duration || 0;
        function pctOf() { return dur > 0 && off > 0 ? Math.max(0, Math.min(100, Math.round(off * 100 / dur))) : -1; }
        if (type === 'movie') {
            var left = dur > off && off > 0 ? Math.ceil((dur - off) / 60000) : -1;
            return { line2: left > 0 ? FP.t('faltam {n} min', { n: left }) : '', badge: '', pct: pctOf(), leftMin: left };
        }
        var own = normId(st.video_id), vid = plan && plan.videoId || own;
        var tag = vid ? C.episodeTag(vid) : '', name = vid ? C.episodeName(videos, vid) : '';
        var l2 = !tag ? name : (name ? tag + ' \u00b7 ' + name : tag);
        var mid = !!plan && plan.kind === 'RESUME' && plan.startMs > 0 && vid && vid === own;
        if (mid) return { line2: l2, badge: '', pct: pctOf(), leftMin: dur > off ? Math.ceil((dur - off) / 60000) : -1 };
        return { line2: l2, badge: 'Próximo episódio', pct: -1, leftMin: -1 };
    };

    // ---------- «a mesma fonte» no episódio seguinte (EpisodeFlow.matchNext) ----------
    function lc(s) { return String(s || '').toLowerCase(); }
    C.sizeFromText = function (t) {
        var m = /(\d+(?:[.,]\d+)?)\s*(GiB|GB|MiB|MB)/i.exec(t || '');
        if (!m) return 0;
        var v = parseFloat(m[1].replace(',', '.'));
        return isNaN(v) ? 0 : Math.floor(v * (/^g/i.test(m[2]) ? 1024 * 1024 * 1024 : 1024 * 1024));
    };
    // {addon, name, title, url, filename, size} a partir do que a app guarda de uma fonte tocada (nome, descrição, dicas)
    C.srcOf = function (addon, name, title, url, filename, size) {
        var t = String(title || '').trim();
        var r = { addon: addon || '', name: String(name || '').replace(/\n/g, ' ').trim(), title: t, url: url || '', filename: filename || t.split('\n')[0].trim(), size: size || 0 };
        if (r.size <= 0) r.size = C.sizeFromText(t);
        return r;
    };
    function sizeClass(b) {
        if (b <= 0) return -1;
        var mb = Math.floor(b / (1024 * 1024));
        return mb < 700 ? 0 : mb < 2048 ? 1 : mb < 5120 ? 2 : mb < 12288 ? 3 : mb < 30720 ? 4 : 5;
    }
    function all(s) { return lc(s.name + ' ' + s.title + ' ' + s.filename); }
    function heightOf(s) {
        var t = all(s);
        if (t.indexOf('2160') >= 0 || t.indexOf('4k') >= 0 || t.indexOf('uhd') >= 0) return 2160;
        if (t.indexOf('1440') >= 0) return 1440;
        if (t.indexOf('1080') >= 0) return 1080;
        if (t.indexOf('720') >= 0) return 720;
        if (t.indexOf('480') >= 0) return 480;
        return 0;
    }
    function groupOf(s) {
        var f = String(s.filename || '').trim(), nl = f.indexOf('\n');
        if (nl >= 0) f = f.substring(0, nl).trim();
        var b = /^\s*\[([^\]]{2,24})\]/.exec(f);
        if (b) return lc(b[1]);
        var d = /-([A-Za-z0-9]{2,12})(?:\.[A-Za-z0-9]{2,4})?$/.exec(f);
        if (d && !/^(\d{3,4}p|x26[45]|hevc|dl|rip|ray)$/i.test(d[1])) return lc(d[1]);
        return '';
    }
    function tag(s, opts) {
        var t = all(s).replace(/[.\-_]/g, ' ');
        for (var i = 0; i < opts.length; i++) if (t.indexOf(opts[i]) >= 0) return opts[i];
        return '';
    }
    function sourceTag(s) { return tag(s, ['remux', 'blu ray', 'bluray', 'web dl', 'webdl', 'webrip', 'hdtv', 'bdrip']); }
    function codecTag(s) { return tag(s, ['x265', 'hevc', 'h265', 'x264', 'h264', 'av1']).replace('hevc', 'x265').replace('h265', 'x265').replace('h264', 'x264'); }
    function hdr(s) { var t = all(s); return t.indexOf('hdr') >= 0 || t.indexOf('dolby vision') >= 0 || t.indexOf(' dv ') >= 0; }
    function similarity(cur, cand) {
        if (!cand.url) return -1;
        if (heightOf(cur) !== heightOf(cand)) return -1;
        var s = 0, gc = groupOf(cur), gd = groupOf(cand);
        if (gc && gc === gd) s += 40; else if (!gc && !gd) s += 20;
        if (cur.addon === cand.addon) s += 20;
        var sc = sourceTag(cur);
        if (sc && sc.replace(/ /g, '') === sourceTag(cand).replace(/ /g, '')) s += 15;
        var cc = codecTag(cur);
        if (cc && cc === codecTag(cand)) s += 10;
        if (hdr(cur) === hdr(cand)) s += 10;
        var a = sizeClass(cur.size), b = sizeClass(cand.size);
        if (a >= 0 && b >= 0) { if (a === b) s += 15; else if (Math.abs(a - b) === 1) s += 5; else s -= 10; }
        return s;
    }
    // a fonte do próximo episódio que «é a mesma» (mesmo addon, mesma qualidade, grupo e tamanho parecidos); null = nenhuma serve
    C.matchNext = function (cur, cands) {
        var best = null, bs = -1;
        (cands || []).forEach(function (c) {
            if (cur.addon !== c.addon) return;
            var s = similarity(cur, c);
            if (s > bs) { bs = s; best = c; }
        });
        return bs >= 60 ? best : null;
    };

    if (typeof module !== 'undefined' && module.exports) module.exports = C;
    else { root.FP = root.FP || {}; root.FP.continuar = C; }
})(typeof window !== 'undefined' ? window : this);
