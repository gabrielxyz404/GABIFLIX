// GabiFlix: página de filme/série no estilo dos apps de streaming.
// Monta um cabeçalho próprio (imagem, título, informações, Assistir, Mais Tarde, Trailer, Visto)
// no lugar da página original; as fontes abrem numa janela e os episódios aparecem numa lista própria.
(function () {
    var SERVICES = [
        ['netflix', 'Netflix', '#e50914'], ['disney', 'Disney+', '#3aa3ff'], ['prime', 'Prime Video', '#1ba8e0'],
        ['hbo', 'HBO Max', '#a36bff'], ['appletv', 'Apple TV+', '#f5f5f7'], ['paramount', 'Paramount+', '#2f7dff'],
        ['globoplay', 'Globoplay', '#c8d23a'], ['clarovideo', 'Claro Video', '#ff2a2a']
    ];
    var DATA_VERSION = Math.floor(Date.now() / 3600000);
    var idsCache = null, timer = null, lastSig = '', expanded = false, lastMeta = null;

    function el(tag, cls, text) {
        var e = document.createElement(tag);
        if (cls) e.className = cls;
        if (text != null) e.textContent = text;
        return e;
    }
    function core() {
        var c = window.core && (window.core.transport || window.core);
        return c && typeof c.getState === 'function' ? c : null;
    }
    function onDetail() { return /^#\/detail\//.test(location.hash); }

    // em quais serviços o título está (usa as listas de códigos geradas todo dia)
    // Uma falha de rede NÃO pode ficar guardada como "nenhum título": antes cada erro virava {} e o resultado ficava na memória até fechar o app, então
    // um corte de internet no arranque fazia todo título parecer "fora dos serviços" (aparecia "CineTime" na página e o título era gravado na lista
    // do CineTime do aparelho, onde ficava depois de a rede voltar). Agora o erro rejeita a promessa, o cache é limpo e a próxima tentativa refaz o pedido.
    function jsonOrThrow(url) {
        return fetch(url).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); });
    }
    function serviceIds() {
        if (!idsCache) {
            idsCache = Promise.all(SERVICES.map(function (s) {
                return jsonOrThrow('data/' + s[0] + '-ids.json?v=' + DATA_VERSION)
                    .then(function (ids) { var o = {}; ids.forEach(function (i) { o[i] = true; }); return o; });
            }));
            idsCache.catch(function () { idsCache = null; });
        }
        return idsCache;
    }
    // títulos que já estão nas listas do próprio CineTime
    var cineCache = null;
    function cineIds() {
        if (!cineCache) {
            cineCache = Promise.all(['cine-cinemas', 'cine-classicos', 'cine-movie', 'cine-series'].map(function (f) {
                return jsonOrThrow('data/' + f + '.json?v=' + DATA_VERSION);
            })).then(function (lists) {
                var o = {};
                lists.forEach(function (l) { ((l && l.metas) || l || []).forEach(function (m) { if (m && m.id) o[m.id] = true; }); });
                return o;
            });
            cineCache.catch(function () { cineCache = null; });
        }
        return cineCache;
    }
    var servicesFor = {}, servicesDone = {};
    // títulos que não estão em nenhum serviço vão para o CineTime (lista guardada neste aparelho)
    var FOUND_KEY = 'gf-cinetime-found';
    function addToCineTime(meta) {
        if (!meta || !meta.id || !/^tt\d+/.test(meta.id) || (meta.type !== 'movie' && meta.type !== 'series')) return;
        try {
            var list = JSON.parse(localStorage.getItem(FOUND_KEY) || '[]').filter(function (m) { return m.id !== meta.id; });
            list.unshift({ id: meta.id, type: meta.type, name: meta.name, poster: meta.poster || ('https://images.metahub.space/poster/medium/' + meta.id + '/img'),
                background: meta.background || undefined, releaseInfo: meta.releaseInfo || undefined, addedAt: Date.now() });
            localStorage.setItem(FOUND_KEY, JSON.stringify(list.slice(0, 120)));
        } catch (e) {}
    }
    function whereIs(id) {
        if (servicesFor[id]) return;
        servicesFor[id] = [];
        // sem as listas (rede caiu): não conclui nada sobre o título; tenta de novo daqui a pouco
        function retryLater() { setTimeout(function () { delete servicesFor[id]; lastSig = ''; }, 8000); }
        serviceIds().then(function (sets) {
            servicesFor[id] = SERVICES.filter(function (s, i) { return sets[i][id]; });
            if (servicesFor[id].length) { servicesDone[id] = true; lastSig = ''; tick(); return; }
            var meta = lastMeta && lastMeta.id === id ? lastMeta : null;
            cineIds().then(function (cine) {
                servicesDone[id] = true;
                if (!cine[id]) addToCineTime(meta);
                lastSig = ''; tick();
            }, retryLater);
        }, retryLater);
    }

    function links(meta, cat) {
        return (meta.links || []).filter(function (l) { return l.category === cat; }).map(function (l) { return l.name; });
    }
    function readyStreams(state) {
        var out = [];
        (state.streams || []).forEach(function (g) {
            if (g && g.content && g.content.type === 'Ready' && Array.isArray(g.content.content)) out = out.concat(g.content.content);
        });
        // fontes com link direto (ex.: Real-Debrid) primeiro; torrents puros não tocam no celular
        return out.map(function (st, i) { return { st: st, i: i }; }).sort(function (a, b) {
            return (isTorrent(a.st) - isTorrent(b.st)) || (a.i - b.i);
        }).map(function (x) { return x.st; });
    }
    function isTorrent(st) { return st && !st.url && !st.ytId && !st.externalUrl && !!st.infoHash ? 1 : 0; }
    var HEAVY_AUDIO = /\b(DTS|TrueHD|E-?AC-?3|AC-?3|DDP?\+?(\s?[257]\.[01])?|Dolby\s?Digital|Atmos)\b/i;
    function streamsLoading(state) {
        return (state.streams || []).some(function (g) { return g && g.content && g.content.type === 'Loading'; });
    }
    function epLabel(v) { return v && v.season != null && v.episode != null ? 'T' + v.season + ':E' + v.episode : ''; }

    function fmtRuntime(r) {
        var m = r && String(r).match(/(\d+)\s*min/);
        if (!m) return r || '';
        var n = +m[1];
        return n >= 60 ? Math.floor(n / 60) + 'h ' + (n % 60 ? (n % 60) + 'min' : '') : n + 'min';
    }

    function dispatch(action) { var c = core(); if (c) try { c.dispatch(action); } catch (e) {} }

    // ---------- desenho ----------
    function build(state) {
        var meta = readyMeta(state);
        if (!meta) return null;
        var sel = state.selected || {};
        var isSeries = meta.type === 'series' || (meta.videos && meta.videos.length > 1);
        var lib = state.libraryItem;
        var video = null, urlVid = urlVideoId();
        if (urlVid && urlVid !== meta.id && meta.videos) video = meta.videos.filter(function (v) { return v.id === urlVid; })[0] || null;
        var episodeView = isSeries && !!video;
        loadPt(meta.id);
        lastMeta = meta;
        whereIs(meta.id);

        var box = el('div', 'gf-detail');
        var hero = el('div', 'gf-d-hero');
        var bgSrc = (episodeView && video.thumbnail) || meta.background || ('https://images.metahub.space/background/medium/' + encodeURIComponent(meta.id) + '/img');
        var img = el('img', 'gf-d-hero-img');
        img.alt = '';
        img.decoding = 'async';
        img.setAttribute('fetchpriority', 'high');
        img.onload = function () { img.classList.add('is-ready'); };
        img.onerror = function () { img.remove(); };
        img.src = bgSrc;
        hero.appendChild(img);
        box.appendChild(hero);

        var body = el('div', 'gf-d-body');
        var where = servicesFor[meta.id] || [];
        if (where.length) {
            var tag = el('div', 'gf-d-service');
            where.slice(0, 2).forEach(function (s, i) {
                if (i) tag.appendChild(el('span', 'gf-d-dot', '·'));
                var n = el('span', null, s[1]);
                n.style.color = s[2];
                tag.appendChild(n);
            });
            body.appendChild(tag);
        } else if (servicesDone[meta.id]) {
            var ct = el('div', 'gf-d-service');
            var cn = el('span', null, 'CineTime');
            cn.style.color = '#e9c46a';
            ct.appendChild(cn);
            body.appendChild(ct);
        }
        body.appendChild(el('h1', 'gf-d-title', meta.name || ''));

        var info = el('div', 'gf-d-info');
        var bits = [];
        if (meta.releaseInfo) bits.push(meta.releaseInfo);
        if (!isSeries && meta.runtime) bits.push(fmtRuntime(meta.runtime));
        if (isSeries && meta.videos) {
            var seasons = {};
            meta.videos.forEach(function (v) { if (v.season > 0) seasons[v.season] = 1; });
            var ns = Object.keys(seasons).length;
            if (ns) bits.push(ns + (ns > 1 ? ' temporadas' : ' temporada'));
        }
        bits.forEach(function (b) { info.appendChild(el('span', null, b)); });
        var imdb = links(meta, 'imdb')[0];
        if (imdb) {
            var r = el('span', 'gf-d-imdb');
            r.appendChild(el('b', null, 'IMDb'));
            r.appendChild(document.createTextNode(' ' + imdb));
            info.appendChild(r);
        }
        body.appendChild(info);

        if (episodeView) body.appendChild(el('div', 'gf-d-episode', epLabel(video) + (video.title ? ' · ' + video.title : '')));

        // botão principal
        var streams = readyStreams(state);
        var play = el('button', 'gf-d-play');
        play.type = 'button';
        var st = lib && lib.state;
        var label = '▶  Ver', target = null, eps = [];
        if (!isSeries || episodeView) {
            var resumable = st && st.timeOffset > 5000 && st.duration > 0 && (!isSeries || st.video_id === (video && video.id)) && st.timeOffset < st.duration * 0.95;
            if (resumable) label = '▶  Continuar';
            // no app Android o Assistir abre a janela de fontes (que mostra "Procurando…" ou "Nenhuma fonte" sozinha)
            if (!episodeView && !streams.length && !androidApp()) label = streamsLoading(state) ? 'A procurar fontes…' : 'Nenhuma fonte encontrada';
            play.disabled = !episodeView && !streams.length && !androidApp();
            play.addEventListener('click', function () {
                if (androidApp()) openSheet(episodeView ? video.id : meta.id, false);
                else if (episodeView) openSheet(video.id, true); else if (streams[0]) playStream(firstSource(streams));
            });
            if (resumable) {
                var bar = el('div', 'gf-d-progress');
                var fill = el('span');
                fill.style.width = Math.min(100, st.timeOffset / st.duration * 100).toFixed(1) + '%';
                bar.appendChild(fill);
                play.appendChild(document.createTextNode(label));
                body.appendChild(play);
                body.appendChild(bar);
            } else {
                play.textContent = label;
                body.appendChild(play);
            }
        } else {
            eps = (meta.videos || []).filter(function (v) { return v.season > 0; })
                .sort(function (a, b) { return a.season - b.season || a.episode - b.episode; });
            if (!eps.length) eps = meta.videos || [];
            var last = st && st.video_id ? eps.filter(function (v) { return v.id === st.video_id; })[0] : null;
            target = last || eps[0] || null;
            label = target ? (last ? '▶  Continuar ' : '▶  Ver ') + epLabel(target) : '▶  Ver';
            play.textContent = label;
            play.disabled = !target;
            play.addEventListener('click', function () { if (target) openSheet(target.id, !androidApp()); });
            body.appendChild(play);
        }

        // segundo botão: escolher a fonte
        var choose = el('button', 'gf-d-choose');
        choose.type = 'button';
        if (isSeries && !episodeView) {
            choose.textContent = target ? 'Escolher fonte · ' + epLabel(target) : 'Escolher fonte';
            choose.disabled = !target;
            choose.addEventListener('click', function () { if (target) openSheet(target.id, false); });
        } else {
            choose.textContent = 'Escolher fonte';
            choose.addEventListener('click', function () { openSheet(episodeView ? video.id : meta.id, false); });
        }
        if (!androidApp()) body.appendChild(choose); // no app Android o Assistir já abre as fontes

        // resumo (3 linhas, toque para ver tudo)
        var desc = (episodeView && video.overview) || ptDesc[meta.id] || meta.description;
        if (desc) {
            var d = el('p', 'gf-d-desc' + (expanded ? ' is-open' : ''), desc);
            d.addEventListener('click', function () { expanded = !expanded; d.classList.toggle('is-open', expanded); });
            body.appendChild(d);
        }
        var cast = links(meta, 'Cast'), dir = links(meta, 'Directors'), genres = links(meta, 'Genres');
        if (genres.length) body.appendChild(line('Gêneros', genres.slice(0, 4).map(ptGenre).join(', ')));
        if (cast.length) body.appendChild(line('Elenco', cast.slice(0, 4).join(', ')));
        if (dir.length) body.appendChild(line('Direção', dir.slice(0, 2).join(', ')));

        // ícones: Mais Tarde, Trailer, Visto
        var acts = el('div', 'gf-d-actions');
        acts.appendChild(action(meta.inLibrary ? 'check' : 'plus', meta.inLibrary ? 'Na lista' : 'Mais Tarde', function () {
            if (meta.inLibrary) dispatch({ action: 'Ctx', args: { action: 'RemoveFromLibrary', args: meta.id } });
            else dispatch({ action: 'Ctx', args: { action: 'AddToLibrary', args: meta } });
            lastSig = ''; setTimeout(tick, 300);
        }, meta.inLibrary));
        var tr = (meta.trailerStreams || [])[0];
        var trLink = tr && tr.deepLinks && (tr.deepLinks.player || (tr.deepLinks.externalPlayer && tr.deepLinks.externalPlayer.web));
        if (trLink) acts.appendChild(action('film', 'Trailer', function () {
            if (/^https?:/.test(trLink)) window.open(trLink, '_blank'); else window.gfGo(trLink);
        }));
        if (!isSeries || episodeView) {
            acts.appendChild(action(meta.watched ? 'eye-on' : 'eye', meta.watched ? 'Visto' : 'Marcar visto', function () {
                dispatch({ action: 'MetaDetails', args: { action: 'MarkAsWatched', args: !meta.watched } });
                lastSig = ''; setTimeout(tick, 300);
            }, meta.watched));
        }
        body.appendChild(acts);

        // título da seção de baixo
        if (isSeries && !episodeView) {
            var sec = el('div', 'gf-d-section');
            sec.appendChild(el('span', 'gf-d-section-tab', 'Episódios'));
            body.appendChild(sec);
            body.appendChild(episodesList(meta, target, lib));
        }
        box.appendChild(body);
        return box;
    }

    // título do link aberto (#/detail/<tipo>/<id>/...): o motor do app pode ainda ter o título anterior em memória
    function urlTitleId() {
        var m = location.hash.match(/^#\/(?:detail|metadetails)\/[^/]+\/([^/?]+)/);
        if (!m) return null;
        try { return decodeURIComponent(m[1]); } catch (e) { return m[1]; }
    }
    // só devolve o título pronto se for MESMO o do link; senão (ainda a carregar o novo) fica o esqueleto, nunca o banner de outro filme
    function readyMeta(state) {
        var meta = state && state.metaItem && state.metaItem.content && state.metaItem.content.type === 'Ready' ? state.metaItem.content.content : null;
        if (!meta) return null;
        var want = urlTitleId();
        if (!want || meta.id === want) { mismatchSince = 0; return meta; }
        // um addon pode devolver o título com outro código: se for sempre assim, depois de 4 s aceita (não fica no esqueleto para sempre)
        if (!mismatchSince || mismatchHash !== location.hash) { mismatchSince = Date.now(); mismatchHash = location.hash; }
        return Date.now() - mismatchSince > 4000 ? meta : null;
    }
    var mismatchSince = 0, mismatchHash = '';

    function urlVideoId() {
        var m = location.hash.match(/^#\/(?:detail|metadetails)\/[^/]+\/[^/?]+\/([^/?]+)/);
        return m ? decodeURIComponent(m[1]) : null;
    }

    // sinopse em português (gerada todo dia a partir do JustWatch, Brasil e Portugal)
    var ptDesc = {}, ptShard = {};
    function loadPt(id) {
        var k = (id.match(/(\d\d)$/) || [])[1];
        if (!k || ptShard[k]) return;
        ptShard[k] = 1;
        // se falhar (rede), tenta de novo mais tarde: antes ficava sem sinopse em português até fechar o app
        fetch('data/desc/' + k + '.json?v=' + DATA_VERSION).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); })
            .then(function (d) { Object.assign(ptDesc, d); lastSig = ''; tick(); }).catch(function () { setTimeout(function () { delete ptShard[k]; }, 15000); });
    }
    var GENRES = { Action: 'Ação', Adventure: 'Aventura', Animation: 'Animação', Biography: 'Biografia', Comedy: 'Comédia', Crime: 'Crime',
        Documentary: 'Documentário', Drama: 'Drama', Family: 'Família', Fantasy: 'Fantasia', History: 'História', Horror: 'Terror',
        Music: 'Música', Musical: 'Musical', Mystery: 'Mistério', Romance: 'Romance', 'Sci-Fi': 'Ficção científica', Sport: 'Esporte',
        Thriller: 'Suspense', War: 'Guerra', Western: 'Faroeste', 'Reality-TV': 'Reality show', 'Talk-Show': 'Talk show', News: 'Notícias',
        'Game-Show': 'Game show', Short: 'Curta' };
    function ptGenre(g) { return GENRES[g] || g; }

    // ---------- janela de fontes ----------
    // ---- fontes: lógica ----
    // seletor de fontes do celular (igual ao da TV): abas por addon + linhas com 2 selos
    var sheetTab = null; // nome do addon escolhido na aba; volta para null a cada janela nova
    // lê o nome/descrição da fonte: serviço (RD, TB...), se está em cache e a qualidade
    function parseSource(st) {
        var text = (st.name || '') + ' ' + (st.description || st.title || '');
        var lower = text.toLowerCase();
        var tag = text.match(/\[(RD|TB|AD|PM|DL|OC|ED|PKP)\s*(\+|⚡️?|⬇️?|download)?\]/i);
        var service = '', cached = true;
        if (tag) {
            service = tag[1].toUpperCase();
            // "⬇️" ou "download" = o debrid ainda vai baixar antes de tocar (não está em cache)
            cached = !(tag[2] && (tag[2].indexOf('⬇') === 0 || tag[2].toLowerCase() === 'download'));
        } else {
            if (lower.indexOf('real-debrid') >= 0 || lower.indexOf('realdebrid') >= 0) service = 'RD';
            else if (lower.indexOf('torbox') >= 0) service = 'TB';
        }
        var quality = '', rank = 0;
        if (/2160p|\b4k\b|\buhd\b/.test(lower)) { quality = '4K'; rank = 4; }
        else if (/1080p/.test(lower)) { quality = '1080p'; rank = 3; }
        else if (/720p/.test(lower)) { quality = '720p'; rank = 2; }
        else if (/\b480p\b|\b576p\b/.test(lower)) { quality = 'SD'; rank = 1; }
        // nome do addon: do manifest; se faltar, a primeira linha do nome sem a tag [..]
        var addon = String((st.addon && st.addon.manifest && st.addon.manifest.name) || '').trim();
        if (!addon) addon = String(st.name || '').replace(/^\s+/, '').split(/\r?\n/)[0].replace(/^\[[^\]]*\]\s*/, '').trim();
        if (!addon) addon = 'Fontes';
        return { service: service, cached: cached, quality: quality, rank: rank, addon: addon };
    }
    // ---- idiomas de áudio (bandeiras): as MESMAS regras de SourceLangs.java na TV ----
    var LG_L = 'a-z0-9\\u00e0-\\u00ff';
    var LG_NOSUB = '(?![ ._-]*(?:subs?|subtitles?|legendas?|legendad[oa]s?)(?![' + LG_L + ']))';
    // palavra inteira (nada de letra/número colado dos lados)
    function lgWord(alt) { return new RegExp('(?:^|[^' + LG_L + '])(?:' + alt + ')(?![' + LG_L + '])' + LG_NOSUB, 'm'); }
    // sigla de 3 letras (POR, ENG...): só entre separadores (/ , | . - _ [ ( ), nunca no meio de uma frase
    function lgCode(alt) { return new RegExp('(?:^|[^' + LG_L + ' ])(?:' + alt + ')(?=$|[^' + LG_L + ' ])' + LG_NOSUB, 'm'); }
    // strong = palavras fortes (qualquer linha), weak = nomes de países (ignoram a 1ª linha do título), code = siglas
    function lgRule(flag, strong, weak, code) {
        return { flag: flag, strong: strong ? lgWord(strong) : null, weak: weak ? lgWord(weak) : null, code: code ? lgCode(code) : null };
    }
    var LG_BR = lgRule('🇧🇷', 'pt[-_. ]?br|brazilian|brasileir[oa]|dublad[oa]');
    var LG_PT = lgRule('🇵🇹', 'pt[-_. ]?pt|portugu[eê]s europeu|european portuguese');
    var LG_PT_WORD = lgWord('portuguese|portugu[eê]s'), LG_PT_CODE = lgCode('por');
    var LG_US = lgRule('🇺🇸', 'en[-_. ]?us|us english|american english');
    var LG_GB = lgRule('🇬🇧', null, 'english|ingl[eê]s', 'eng');
    var LG_MX = lgRule('🇲🇽', 'latino|latin american');
    var LG_ES = lgRule('🇪🇸', null, 'spanish|espa[nñ]ol|espanhol|castellano', 'esp|spa');
    var LG_OTHERS = [
        lgRule('🇫🇷', null, 'french|fran[cç]ais|franc[eê]s', 'fre|fra|vff|vfq'),
        lgRule('🇮🇹', null, 'italian|italiano', 'ita'),
        lgRule('🇩🇪', null, 'german|deutsch|alem[aã]o', 'ger|deu'),
        lgRule('🇯🇵', null, 'japanese|jap[oó]n[eê]s|japones', 'jap|jpn'),
        lgRule('🇰🇷', null, 'korean|coreano', 'kor'),
        lgRule('🇮🇳', null, 'hindi', 'hin'),
        lgRule('🇷🇺', null, 'russian|russo', 'rus')
    ];
    var LG_MULTI = lgWord('multi(?:[ ._-]?(?:audios?|[aá]udios?|lang(?:uages?)?|idiomas?))?');
    function lgHit(r, all, weak, words) {
        if (r.strong && r.strong.test(all)) return true;
        if (r.code && r.code.test(all)) return true;
        return !!(words && r.weak && r.weak.test(weak));
    }
    function lgRegional(cp) { return cp >= 0x1F1E6 && cp <= 0x1F1FF; }
    // devolve "🇧🇷 🇬🇧 +2", "Multi" ou "" (nada encontrado: não chuta); no máximo 6 bandeiras
    function sourceLangs(st) {
        var rawName = String(st.name || ''), rawTitle = String(st.title || ''), rawDesc = String(st.description || '');
        var n = rawName.toLowerCase();
        var t = (rawTitle + (rawTitle && rawDesc ? '\n' : '') + rawDesc).toLowerCase();
        var all = n + '\n' + t;
        // palavras fracas: sem a 1ª linha do título/descrição quando há mais linhas (é o nome do arquivo/filme)
        var weak = n;
        [rawTitle, rawDesc].forEach(function (s) {
            if (!s) return;
            var lines = s.toLowerCase().split(/\r?\n/);
            weak += '\n' + (lines.length > 1 ? lines.slice(1).join('\n') : lines[0]);
        });
        var found = [];
        function add(f) { if (found.indexOf(f) < 0) found.push(f); }
        // 1) bandeiras que o addon já mandou (pares de indicadores regionais)
        var raw = Array.from(rawName + '\n' + rawTitle + '\n' + rawDesc);
        for (var i = 0; i < raw.length - 1; i++) {
            if (lgRegional(raw[i].codePointAt(0)) && lgRegional(raw[i + 1].codePointAt(0))) { add(raw[i] + raw[i + 1]); i++; }
        }
        // 2) palavras e siglas
        var pt = lgHit(LG_PT, all, weak, false), br = lgHit(LG_BR, all, weak, false);
        // "portuguese"/"português"/"por" sem qualificador: Brasil (a menos que diga PT-PT)
        if (!br && !pt && (LG_PT_WORD.test(weak) || LG_PT_CODE.test(all))) br = true;
        if (br) add(LG_BR.flag);
        if (pt) add(LG_PT.flag);
        var us = lgHit(LG_US, all, weak, false);
        if (us) add(LG_US.flag);
        if (lgHit(LG_GB, all, weak, !us)) add(LG_GB.flag);   // "US English" não vira GB
        var mx = lgHit(LG_MX, all, weak, false);
        if (mx) add(LG_MX.flag);
        if (lgHit(LG_ES, all, weak, !mx)) add(LG_ES.flag);   // "Español Latino" não vira ES
        LG_OTHERS.forEach(function (r) { if (lgHit(r, all, weak, true)) add(r.flag); });
        if (!found.length) return LG_MULTI.test(all) ? 'Multi' : '';
        // BR primeiro, depois PT, depois o resto na ordem em que apareceu
        var out = [];
        [LG_BR.flag, LG_PT.flag].forEach(function (f) { var k = found.indexOf(f); if (k >= 0) { out.push(f); found.splice(k, 1); } });
        out = out.concat(found);
        var txt = out.slice(0, 6).join(' ');
        if (out.length > 6) txt += ' +' + (out.length - 6);
        return txt;
    }
    // ---- formato HDR: as MESMAS regras de SourceHdr.java na TV (HDRip/HDTV/HDCAM não são HDR) ----
    function hdrWord(alt) { return new RegExp('(?:^|[^a-z0-9\\u00e0-\\u00ff])(?:' + alt + ')(?![a-z0-9\\u00e0-\\u00ff])', 'm'); }
    var HDR_DV = hdrWord('dv|dovi|dolby[ ._-]?vision'), HDR_10P = hdrWord('hdr10(?:\\+|[ ._-]?plus)');
    var HDR_10 = hdrWord('hdr10'), HDR_ANY = hdrWord('hdr'), HDR_HLG = hdrWord('hlg');
    // devolve "Dolby Vision", "DV + HDR10", "HDR10+", "HDR10", "HDR", "HLG" ou "" (sem selo)
    function sourceHdr(st) {
        var all = (String(st.name || '') + '\n' + String(st.title || '') + '\n' + String(st.description || '')).toLowerCase();
        var dv = HDR_DV.test(all), hdr = '';
        if (HDR_10P.test(all)) hdr = 'HDR10+';
        else if (HDR_10.test(all)) hdr = 'HDR10';
        else if (HDR_ANY.test(all)) hdr = 'HDR';
        if (dv) return hdr ? 'DV + ' + hdr : 'Dolby Vision';
        if (hdr) return hdr;
        return HDR_HLG.test(all) ? 'HLG' : '';
    }
    var SVC_NAMES = { RD: 'Real-Debrid', TB: 'TorBox', AD: 'AllDebrid', PM: 'Premiumize', DL: 'Debrid-Link', OC: 'Offcloud', ED: 'EasyDebrid', PKP: 'PikPak' };
    function serviceLabel(code) {
        return code && SVC_NAMES.hasOwnProperty(code) ? SVC_NAMES[code] : 'Direto';
    }
    // escolhe a fonte do "Assistir": a de maior qualidade já em cache; empate fica com a primeira
    function pickBest(streams) {
        var best = null, bestCached = null;
        streams.forEach(function (st) {
            if (!st || isTorrent(st)) return;
            var p = parseSource(st);
            if (!best || p.rank > best.p.rank) best = { st: st, p: p };
            if (p.cached && (!bestCached || p.rank > bestCached.p.rank)) bestCached = { st: st, p: p };
        });
        if (bestCached) return bestCached.st;
        if (best) return best.st;
        return streams[0];
    }
    // nos apps (celular Android e Mac): Assistir abre a janela de fontes e o VLC do app toca; o navegador fica como antes
    function androidApp() { var k = document.documentElement.getAttribute('data-gf-app'); return !!window.gfPlayNative && (k === 'android' || k === 'mac'); }
    // no app Android usa a escolha inteligente; no resto continua o primeiro da lista
    function firstSource(streams) { return androidApp() ? pickBest(streams) : streams[0]; }
    // nomes das abas, na ordem em que cada addon aparece pela primeira vez (torrents não entram)
    function sourceTabs(streams) {
        var names = [];
        streams.forEach(function (st) {
            if (!st || isTorrent(st)) return;
            var a = parseSource(st).addon;
            if (names.indexOf(a) < 0) names.push(a);
        });
        return names;
    }
    // fontes de uma aba, da melhor qualidade para a pior; empate mantém a ordem original
    function sourceRows(streams, tab) {
        var rows = [];
        streams.forEach(function (st, i) {
            if (!st || isTorrent(st)) return;
            var p = parseSource(st);
            if (p.addon === tab) rows.push({ st: st, i: i, p: p });
        });
        rows.sort(function (a, b) { return (b.p.rank - a.p.rank) || (a.i - b.i); });
        return rows;
    }
    // ---- fim: fontes ----
    var sheet = null; // { id, autoplay, label, since }
    function platformName() {
        var ua = navigator.userAgent;
        return /Android/i.test(ua) ? 'android' : /iPhone|iPad|iPod/i.test(ua) ? 'ios' : /Mac/i.test(ua) ? 'macos' : /Win/i.test(ua) ? 'windows' : 'linux';
    }
    // abre a fonte do mesmo jeito que a lista do app abriria (player do app, VLC, etc.)
    function playStream(stream) {
        var dl = stream && stream.deepLinks;
        if (!dl) return;
        // app Android: o VLC do app é o player (som em qualquer fonte, legendas PT, Continuar assistindo)
        if (window.gfPlayNative && dl.player && /^https?:\/\//i.test(stream.url || '')) {
            closeSheet();
            if (window.gfPlayNative(dl.player, stream)) return;
        }
        var ext = dl.externalPlayer, href = null;
        if (ext) href = ext.web || (ext.openPlayer && (ext.openPlayer[platformName()] || ext.playlist)) || dl.player;
        else href = dl.player;
        if (!href) return;
        closeSheet();
        if (href.charAt(0) === '#') window.gfGo(href);
        else if (ext && href === ext.web) window.open(href, '_blank');
        else if (/^data:/.test(href)) { var a = el('a'); a.href = href; a.download = ext.fileName || 'video.m3u'; document.body.appendChild(a); a.click(); a.remove(); }
        else location.href = href;
    }
    function openSheet(videoId, autoplay, v) {
        var c = core();
        if (!c) return;
        Promise.resolve(c.getState('meta_details')).then(function (state) {
            var sel = state && state.selected;
            if (!sel || !sel.metaPath) return;
            var meta = readyMeta(state);
            var vid = v || (meta && meta.videos || []).filter(function (x) { return x.id === videoId; })[0];
            sheet = { id: videoId, autoplay: !!autoplay, since: Date.now(), label: vid && vid.season != null ? epLabel(vid) + (realName(vid) ? ' · ' + realName(vid) : '') : '' };
            sheetTab = null; // janela nova: começa na primeira aba
            // carrega as fontes desse episódio sem trocar de página
            if (!sel.streamPath || sel.streamPath.id !== videoId) {
                c.dispatch({ action: 'Load', args: { model: 'MetaDetails', args: {
                    metaPath: sel.metaPath,
                    streamPath: { resource: 'stream', type: sel.metaPath.type, id: videoId, extra: [] },
                    guessStream: false
                } } }, 'meta_details');
            }
            renderSheet(null);
            setTimeout(tick, 60);
        });
    }
    // usado pelo app quando o player nativo não achou uma fonte igual no episódio seguinte: abre a janela de fontes dele
    window.gfOpenSheet = function (videoId) { openSheet(videoId, false); };
    function closeSheet() {
        sheet = null;
        var s0 = document.getElementById('gf-sheet');
        if (s0) { s0.classList.add('is-closing'); setTimeout(function () { s0.remove(); }, 180); }
    }
    var sheetSig = '';
    var sheetState = null; // último estado recebido, para trocar de aba sem esperar o próximo tick
    // monta o seletor do celular (abas + linhas com 2 selos); devolve null se não houver fonte tocável
    function buildPicker(streams) {
        var names = sourceTabs(streams);
        if (!names.length) return null;
        var tab = sheetTab && names.indexOf(sheetTab) >= 0 ? sheetTab : names[0];
        var frag = document.createDocumentFragment();
        var tabs = el('div', 'gf-src-tabs');
        names.forEach(function (name) {
            var t = el('button', 'gf-src-tab' + (name === tab ? ' is-on' : ''), name);
            t.type = 'button';
            t.setAttribute('aria-pressed', name === tab ? 'true' : 'false');
            t.addEventListener('click', function () { sheetTab = name; renderSheet(sheetState); });
            tabs.appendChild(t);
        });
        frag.appendChild(tabs);
        sourceRows(streams, tab).forEach(function (row) {
            var b = el('button', 'gf-src-row');
            b.type = 'button';
            b.appendChild(el('span', 'gf-src-badge svc', serviceLabel(row.p.service)));
            b.appendChild(el('span', 'gf-src-badge q', row.p.quality || '?'));
            var hd = sourceHdr(row.st);
            if (hd) b.appendChild(el('span', 'gf-src-badge hdr' + (hd === 'Dolby Vision' ? ' dv' : ''), hd));
            var lg = sourceLangs(row.st);
            if (lg) b.appendChild(el('span', 'gf-src-badge lg', lg));
            b.addEventListener('click', function () { playStream(row.st); });
            frag.appendChild(b);
        });
        return frag;
    }
    function renderSheet(state) {
        if (!sheet) return;
        sheetState = state;
        var ready = state && state.selected && state.selected.streamPath && state.selected.streamPath.id === sheet.id;
        var streams = ready ? readyStreams(state) : [];
        var loading = !ready || streamsLoading(state);
        // "Assistir": toca a primeira fonte assim que todas responderem (ou depois de 6 s, se já houver alguma)
        if (sheet.autoplay && ready && streams.length && (!loading || Date.now() - sheet.since > 6000)) { playStream(firstSource(streams)); return; }
        var sig = [sheet.id, sheet.autoplay, streams.length, loading, sheetTab].join('|');
        var root = document.getElementById('gf-sheet');
        if (root && sig === sheetSig) return;
        sheetSig = sig;
        var fresh = !root;
        if (!root) {
            root = el('div', 'gf-sheet');
            root.id = 'gf-sheet';
            root.addEventListener('click', function (e) { if (e.target === root) closeSheet(); });
            document.body.appendChild(root);
        }
        // guarda a posição de rolagem das abas: ao trocar de aba a janela é refeita e não deve voltar ao início
        var oldTabs = root.querySelector('.gf-src-tabs');
        var tabsX = oldTabs ? oldTabs.scrollLeft : 0;
        root.innerHTML = '';
        var card = el('div', 'gf-sheet-card' + (fresh ? '' : ' no-anim'));
        card.setAttribute('role', 'dialog');
        card.setAttribute('aria-label', 'Fontes');
        var head = el('div', 'gf-sheet-head');
        var tt = el('div', 'gf-sheet-titles');
        tt.appendChild(el('div', 'gf-sheet-title', sheet.autoplay ? 'Preparando…' : 'Escolher fonte'));
        if (sheet.label) tt.appendChild(el('div', 'gf-sheet-sub', sheet.label));
        head.appendChild(tt);
        var x = el('button', 'gf-sheet-close', '✕');
        x.type = 'button';
        x.setAttribute('aria-label', 'Fechar');
        x.addEventListener('click', closeSheet);
        head.appendChild(x);
        card.appendChild(head);
        var list = el('div', 'gf-sheet-list');
        // no app Android: seletor novo (abas + 2 selos); se algo falhar, cai na lista antiga abaixo
        var isNative = androidApp(), failed = false;
        var playable = isNative ? streams.filter(function (st) { return !isTorrent(st); }) : streams;
        if (isNative && streams.length && !sheet.autoplay) {
            var picked = null;
            try { picked = buildPicker(streams); } catch (e) { picked = null; failed = true; }
            if (picked) list.appendChild(picked);
        }
        if (streams.length && !sheet.autoplay && (!isNative || failed)) {
            streams.forEach(function (st) {
                var b = el('button', 'gf-sheet-item');
                b.type = 'button';
                var name = String(st.name || (st.addon && st.addon.manifest && st.addon.manifest.name) || 'Fonte').trim();
                b.appendChild(el('span', 'gf-sheet-q', name.replace(/\s*\n\s*/g, ' · ')));
                var d = String(st.description || st.title || '').trim();
                if (d) b.appendChild(el('span', 'gf-sheet-d', d));
                var heavy = !window.gfPlayNative && HEAVY_AUDIO.test(name + ' ' + d);
                var warn = isTorrent(st) ? 'Torrent: só toca com Real-Debrid no addon' : (heavy ? 'O áudio pode não tocar no telemóvel' : '');
                if (warn) { b.appendChild(el('span', 'gf-sheet-warn', warn)); if (isTorrent(st)) b.classList.add('is-torrent'); }
                b.addEventListener('click', function () { playStream(st); });
                list.appendChild(b);
            });
        }
        if (loading) {
            var ld = el('div', 'gf-sheet-loading');
            ld.appendChild(el('span', 'gf-sheet-spin'));
            ld.appendChild(document.createTextNode(streams.length ? 'Procurando mais fontes…' : 'A procurar fontes…'));
            list.appendChild(ld);
        } else if (!(isNative && !failed ? playable.length : streams.length)) {
            var em = el('div', 'gf-sheet-empty');
            em.appendChild(el('div', null, 'Nenhuma fonte encontrada.'));
            em.appendChild(el('div', 'gf-sheet-empty-sub', 'As fontes vêm dos seus addons.'));
            var go = el('button', 'gf-sheet-addons', 'Abrir Addons');
            go.type = 'button';
            go.addEventListener('click', function () { closeSheet(); window.gfGo('#/addons'); });
            em.appendChild(go);
            list.appendChild(em);
        }
        card.appendChild(list);
        root.appendChild(card);
        var newTabs = root.querySelector('.gf-src-tabs');
        if (newTabs) newTabs.scrollLeft = tabsX;
    }


    // nomes genéricos ("Episode 3", "Chapter 6", "Capítulo 2"...) não ajudam: nesses casos fica só "Episódio N"
    function realName(v) {
        var t = (v.title || v.name || '').trim();
        if (!t) return '';
        if (/^(episode|episódio|episodio|ep\.?|chapter|capítulo|capitulo|part|parte)\s*\d+$/i.test(t)) return '';
        if (/^\d+$/.test(t)) return '';
        return t;
    }
    function fmtDate(d) {
        var x = new Date(d);
        return isNaN(x) ? '' : x.toLocaleDateString('pt-PT', { day: 'numeric', month: 'short', year: 'numeric' });
    }

    var seasonPick = {}; // temporada escolhida em cada série
    function episodesList(meta, target, lib) {
        var wrap = el('div', 'gf-d-episodes');
        var bySeason = {};
        (meta.videos || []).forEach(function (v) {
            var s = v.season == null ? 1 : v.season;
            (bySeason[s] = bySeason[s] || []).push(v);
        });
        var seasons = Object.keys(bySeason).map(Number).sort(function (a, b) {
            if (a === 0) return 1; if (b === 0) return -1; return a - b; // especiais no fim
        });
        if (!seasons.length) { wrap.appendChild(el('p', 'gf-d-line', 'Nenhum episódio encontrado.')); return wrap; }
        var cur = seasonPick[meta.id];
        if (cur == null || !bySeason[cur]) cur = target && bySeason[target.season] ? target.season : seasons[0];

        if (seasons.length > 1) {
            var chips = el('div', 'gf-d-seasons');
            seasons.forEach(function (n) {
                var c = el('button', 'gf-d-season' + (n === cur ? ' is-active' : ''), n === 0 ? 'Especiais' : 'Temporada ' + n);
                c.type = 'button';
                c.addEventListener('click', function () {
                    seasonPick[meta.id] = n;
                    lastSig = ''; tick();
                });
                chips.appendChild(c);
            });
            wrap.appendChild(chips);
            requestAnimationFrame(function () {
                var a = chips.querySelector('.is-active');
                if (a) chips.scrollLeft = Math.max(0, a.getBoundingClientRect().left - chips.getBoundingClientRect().left + chips.scrollLeft - 16); // offsetLeft contava a partir de outro elemento e cortava o 1º botão no Mac
            });
        }

        var list = bySeason[cur].slice().sort(function (a, b) { return (a.episode || 0) - (b.episode || 0); });
        var st = lib && lib.state;
        list.forEach(function (v, i) {
            var n = v.episode || i + 1;
            var row = el('button', 'gf-d-ep' + (target && v.id === target.id ? ' is-next' : ''));
            row.type = 'button';
            var th = el('span', 'gf-d-ep-thumb');
            if (v.thumbnail) {
                var im = el('img');
                im.alt = ''; im.loading = 'lazy'; im.decoding = 'async';
                im.onerror = function () { im.remove(); };
                im.src = v.thumbnail;
                th.appendChild(im);
            }
            th.appendChild(el('span', 'gf-d-ep-play', '▶'));
            if (st && st.video_id === v.id && st.duration > 0 && st.timeOffset > 5000) {
                var pb = el('span', 'gf-d-ep-progress'); var pf = el('span');
                pf.style.width = Math.min(100, st.timeOffset / st.duration * 100).toFixed(1) + '%';
                pb.appendChild(pf); th.appendChild(pb);
            }
            row.appendChild(th);
            var tx = el('span', 'gf-d-ep-text');
            tx.appendChild(el('span', 'gf-d-ep-num', (cur === 0 ? 'Especial ' : 'Episódio ') + n));
            var nm = realName(v);
            if (nm) tx.appendChild(el('span', 'gf-d-ep-name', nm));
            var dt = v.released ? fmtDate(v.released) : '';
            if (dt) tx.appendChild(el('span', 'gf-d-ep-date', dt));
            if (v.watched) tx.appendChild(el('span', 'gf-d-ep-seen', '✓ Visto'));
            row.appendChild(tx);
            row.addEventListener('click', function () { openSheet(v.id, false, v); });
            wrap.appendChild(row);
        });
        return wrap;
    }

    function skeleton() {
        var box = el('div', 'gf-detail is-loading');
        box.id = 'gf-detail';
        box.setAttribute('data-id', location.hash);
        box.appendChild(el('div', 'gf-d-hero'));
        var body = el('div', 'gf-d-body');
        ['t', 'i', 'p', 'c', 'd'].forEach(function (k) { body.appendChild(el('div', 'gf-d-sk gf-d-sk-' + k)); });
        box.appendChild(body);
        return box;
    }

    function line(label, text) {
        var p = el('p', 'gf-d-line');
        p.appendChild(el('span', null, label + ': '));
        p.appendChild(document.createTextNode(text));
        return p;
    }

    var ICONS = {
        plus: '<path d="M12 5v14M5 12h14"/>',
        check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
        film: '<rect x="3.5" y="5" width="17" height="14" rx="2.5"/><path d="M10 9.2v5.6l4.8-2.8z" fill="currentColor" stroke="none"/>',
        eye: '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
        'eye-on': '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3" fill="currentColor"/>'
    };
    function action(icon, label, onClick, on) {
        var b = el('button', 'gf-d-action' + (on ? ' is-on' : ''));
        b.type = 'button';
        b.innerHTML = '<svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + ICONS[icon] + '</svg>';
        b.appendChild(el('span', null, label));
        b.addEventListener('click', onClick);
        return b;
    }

    // ---------- ciclo ----------
    // pergunta ao motor da app a cada 0,4 s só enquanto algo está carregando (página nova, janela de fontes, clique);
    // depois, a cada 2 s — ler a página inteira do título toda hora pesa no Fire TV e em celulares simples
    var busyUntil = 0, slowCount = 0;
    function slowTick() {
        if (sheet || Date.now() < busyUntil || ++slowCount % 5 === 0) tick();
    }
    document.addEventListener('click', function () { busyUntil = Date.now() + 5000; }, true);
    document.addEventListener('keydown', function (e) { if (e.key === 'Enter') busyUntil = Date.now() + 5000; }, true);

    function tick() {
        var html = document.documentElement;
        if (!onDetail()) {
            html.removeAttribute('data-gf-detail');
            html.removeAttribute('data-gf-detail-view');
            var old = document.getElementById('gf-detail'); if (old) old.remove();
            lastSig = ''; expanded = false;
            if (sheet || document.getElementById('gf-sheet')) { sheet = null; var s1 = document.getElementById('gf-sheet'); if (s1) s1.remove(); }
            return;
        }
        var c = core();
        var content = document.querySelector('[class*="metadetails-content"]');
        if (!c || !content) return;
        Promise.resolve(c.getState('meta_details')).then(function (state) {
            if (!state || !onDetail()) return;
            renderSheet(state);
            var meta = readyMeta(state);
            if (!meta) {
                var r0 = document.getElementById('gf-detail');
                if (!r0 || r0.parentNode !== content || r0.getAttribute('data-id') !== location.hash) {
                    var sk = skeleton();
                    if (r0) r0.remove();
                    content.insertBefore(sk, content.firstChild);
                    lastSig = '';
                }
                return;
            }
            var lib = state.libraryItem && state.libraryItem.state;
            var sig = [location.hash, meta.id, meta.inLibrary, meta.watched, readyStreams(state).length, streamsLoading(state),
                lib && lib.video_id, lib && Math.round(lib.timeOffset / 10000), (servicesFor[meta.id] || []).length, !!servicesDone[meta.id], (meta.videos || []).length, (meta.videos || []).filter(function (v) { return v.watched; }).length, lib && lib.timesWatched, seasonPick[meta.id], !!ptDesc[meta.id]].join('|');
            var root = document.getElementById('gf-detail');
            if (sig === lastSig && root && root.parentNode === content) return;
            var box = build(state);
            if (!box) return;
            lastSig = sig;
            var fresh = !root || root.getAttribute('data-id') !== location.hash;
            box.id = 'gf-detail';
            box.setAttribute('data-id', location.hash);
            if (!fresh) box.classList.add('no-anim');
            if (root && root.parentNode) root.replaceWith(box); else content.insertBefore(box, content.firstChild);
            html.setAttribute('data-gf-detail', meta.type === 'series' ? 'series' : 'movie');
            var uv = urlVideoId();
            html.setAttribute('data-gf-detail-view', (meta.type === 'series' && !(uv && uv !== meta.id)) ? 'episodes' : 'sources');
        }).catch(function () {});
    }

    function update() {
        var on = onDetail();
        if (on && !timer) { busyUntil = Date.now() + 8000; tick(); timer = setInterval(slowTick, 400); }
        if (!on && timer) { clearInterval(timer); timer = null; tick(); }
    }
    var queued = false;
    new MutationObserver(function () {
        if (queued || !onDetail()) return;
        queued = true;
        requestAnimationFrame(function () {
            queued = false;
            var content = document.querySelector('[class*="metadetails-content"]');
            var root = document.getElementById('gf-detail');
            if (content && (!root || root.parentNode !== content || root.getAttribute('data-id') !== location.hash)) { lastSig = ''; tick(); }
            update();
        });
    }).observe(document.documentElement, { childList: true, subtree: true });
    // mudanças de página feitas pelo app sem aviso (pushState) também
    ['pushState', 'replaceState'].forEach(function (fn) {
        var orig = history[fn];
        history[fn] = function () { var r = orig.apply(this, arguments); setTimeout(update, 0); return r; };
    });
    window.addEventListener('hashchange', function () { busyUntil = Date.now() + 8000; expanded = false; if (sheet) { sheet = null; var s2 = document.getElementById('gf-sheet'); if (s2) s2.remove(); } update(); });
    window.addEventListener('popstate', update);
    document.addEventListener('visibilitychange', function () { if (!document.hidden) update(); });
    update();
})();
