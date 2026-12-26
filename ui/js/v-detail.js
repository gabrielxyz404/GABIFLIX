// Ficha do filme/série: imagem, informação, Ver/Continuar, Mais tarde, episódios e a janela de fontes (abas por addon, ordem e filtros do app atual).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, S = FP.sources;
    var GENRES = { Action: 'Ação', Adventure: 'Aventura', Animation: 'Animação', Biography: 'Biografia', Comedy: 'Comédia', Crime: 'Crime', Documentary: 'Documentário', Drama: 'Drama', Family: 'Família', Fantasy: 'Fantasia', History: 'História', Horror: 'Terror', Music: 'Música', Musical: 'Musical', Mystery: 'Mistério', Romance: 'Romance', 'Sci-Fi': 'Ficção científica', Sport: 'Desporto', Thriller: 'Suspense', War: 'Guerra', Western: 'Western', 'Reality-TV': 'Reality show', 'Talk-Show': 'Talk show', News: 'Notícias', 'Game-Show': 'Game show', Short: 'Curta-metragem', 'Film-Noir': 'Film-noir', 'Science Fiction': 'Ficção científica', Sports: 'Desporto', Adult: 'Adulto', Superhero: 'Super-heróis', Kids: 'Infantil', Teen: 'Adolescentes', Soap: 'Novela', 'TV Movie': 'Telefilme', 'Action & Adventure': 'Ação e aventura', 'Sci-Fi & Fantasy': 'Ficção científica e fantasia', 'War & Politics': 'Guerra e política' };
    GENRES['Talk-Show'] = 'Talk-show'; GENRES['Game-Show'] = 'Concursos';
    var seasonPick = {};
    // nomes das fases das séries (data/temporadas-nomes.json: { imdbId: { n.º: nome } }): um só pedido por sessão; sem ele ficam só os números
    var seasonNames = null, seasonNamesP = null;
    function loadSeasonNames() { if (!seasonNamesP) seasonNamesP = Promise.resolve().then(function () { return FP.json(FP.DATA + 'temporadas-nomes.json?v=' + FP.dataVer); }).then(function (j) { seasonNames = j && typeof j === 'object' ? j : {}; return seasonNames; }, function () { seasonNames = {}; return seasonNames; }); return seasonNamesP; }
    function seasonName(sid, n) { var t = seasonNames && seasonNames[sid]; return t && typeof t[n] === 'string' ? t[n] : ''; }

    // há onde retomar? (a ficha do telemóvel e a do Mac usam a mesma regra)
    function resumable(st, isSeries, vid) { return !!(st && st.timeOffset > 5000 && st.duration > 0 && (!isSeries || st.video_id === vid) && !FP.continuar.isDone(st, !isSeries)); }
    // identificador do trailer no YouTube (ou nada)
    function trailerId(meta) { var tr = (meta.trailerStreams || [])[0]; return tr && (tr.ytId || tr.yt) || ((meta.trailers || [])[0] || {}).source; }
    // Trailer: no Mac abre dentro da app (sobreposição nativa com o player do YouTube, como na TV); no telemóvel Android abre numa sobreposição da própria página (trailer.js); em qualquer outro sítio (web, Mac antigo sem esta função) abre o YouTube como sempre
    function openTrailer(yt, name) {
        var N = (w.FramePlayNative || w.GabiFlixNative);
        if (FP.app === 'mac' && N && typeof N.playTrailer === 'function') { try { N.playTrailer(String(yt), String(name || '')); return; } catch (e) {} }
        if (FP.app === 'android' && FP.trailer && FP.trailer.open(yt, name)) return;
        window.open('https://www.youtube.com/watch?v=' + encodeURIComponent(yt), '_blank');
    }
    function epLabel(v) { return v && v.season != null && v.episode != null ? 'T' + v.season + ':E' + v.episode : ''; }
    function fmtRuntime(r) {
        var m = r && String(r).match(/(\d+)\s*min/);
        if (!m) return r || '';
        var n = +m[1];
        return n >= 60 ? Math.floor(n / 60) + 'h' + (n % 60 ? '\u00a0' + (n % 60) + 'min' : '') : n + 'min';
    }
    function realName(v) {
        var t = (v.title || v.name || '').trim();
        if (!t || /^(episode|episódio|episodio|ep\.?|chapter|capítulo|capitulo|part|parte)\s*\d+$/i.test(t) || /^\d+$/.test(t)) return '';
        return t;
    }
    function fmtDate(d) { var x = new Date(d); return isNaN(x) ? '' : x.toLocaleDateString(FP.locale(), { day: 'numeric', month: 'short', year: 'numeric' }); }

    FP.router.add('detail', function (p) {
        var type = p[0], id = p[1], urlVideo = p[2] || null;
        var hint = (FP.hint && FP.hint[id]) || null;
        var meta = null, ptd = null, where = null, whereDone = false, dead = false;
        // fora do português: a sinopse e os episódios na língua escolhida (FP.data.loc) entram numa cópia da ficha, nunca na da cache
        var metaRaw = null, locData = null;
        function localized() {
            var m = metaRaw;
            if (!m || !locData || !m.videos || !m.videos.length) return m;
            return Object.assign({}, m, { videos: m.videos.map(function (v) {
                var e = locData.eps[v.season + ':' + v.episode];
                return e ? Object.assign({}, v, { title: e.name || v.title, name: e.name || v.name, overview: e.overview || v.overview, description: e.overview || v.description }) : v;
            }) });
        }
        var failed = false, streamsFor = {};   // episódio -> { list, done, cancel }
        var undoBox = null, undoTimer = 0;
        var sheet = null;      // { videoId, label, tab }
        // a ficha, a sinopse e os serviços chegam quase juntos: um só desenho por tick em vez de um por resposta
        var drawQ = false;
        function redraw() { if (drawQ || dead) return; drawQ = true; Promise.resolve().then(function () { drawQ = false; if (!dead) draw(); }); }
        // ecrã largo (Mac/computador): desenho "A3+ Central"; no telemóvel a ficha é a de sempre. A condição é a do CSS (os @media são ajustados pelo zoom da interface)
        function isWide() { var sc = FP.scale || 1; return w.matchMedia('(min-width: ' + 900 * sc + 'px) and (min-height: ' + 560 * sc + 'px)').matches; }
        var wide = isWide(), wideVid = null, bgLayer = null, wImg = null, wSrc = '', wGlow = null, sim = null, simAsked = false, shownOnce = false;
        // só no Mac (FP.app === 'mac'): logótipo oficial do título e página de baixo com Elenco + Semelhantes (a TV tem o mesmo desenho); a web e o telemóvel ficam como estavam
        var mac = FP.app === 'mac', logo = { st: 0, img: null, timer: 0 }, titleRO = null, dimEl = null, dimQ = 0;   // logo.st: 0 à espera, 1 logótipo à vista, 2 título em texto
        // o endereço vem na própria ficha do Cinemeta (campo logo) ou deriva-se do código IMDb: nenhum pedido a mais para o descobrir; um só pedido (a imagem), em paralelo, que nunca bloqueia o desenho
        function logoUrl(m) {
            var u = m && typeof m.logo === 'string' ? m.logo : '';
            if (/^https:\/\//.test(u)) return u;
            var i = String((m && (m.imdb_id || m.id)) || id || '');
            return /^tt\d+$/.test(i) ? 'https://images.metahub.space/logo/medium/' + i + '/img' : '';
        }
        function startLogo(m) {
            if (!mac || !wide || !m || logo.st || logo.img) return;
            var u = logoUrl(m);
            if (!u) { logo.st = 2; return; }
            var im = new Image(); im.alt = ''; im.className = 'fp-dm-logo'; im.decoding = 'async'; im.referrerPolicy = 'no-referrer'; im.setAttribute('aria-hidden', 'true');
            im.onload = function () {
                if (dead || logo.st === 1) return;
                if (im.naturalWidth < 16 || im.naturalHeight < 8) { useText(); return; }
                logo.st = 1; if (logo.timer) { clearTimeout(logo.timer); logo.timer = 0; }
                var box = holder.querySelector('.fp-dm-tbox');   // fade curto (só opacidade) na mesma caixa de tamanho fixo: nada se mexe; se o texto já estava à vista, sai por fade
                if (box) { if (im.parentNode !== box) box.insertBefore(im, box.firstChild); box.classList.remove('is-text'); box.classList.add('is-logo'); }
            };
            im.onerror = function () { useText(); };
            logo.img = im; im.src = u;
            logo.timer = setTimeout(useText, 1200);   // não chegou a tempo: título em texto (se o logótipo chegar depois, troca com um fade)
        }
        function useText() {
            if (dead || logo.st) return;
            logo.st = 2; if (logo.timer) { clearTimeout(logo.timer); logo.timer = 0; }
            var box = holder.querySelector('.fp-dm-tbox'); if (box) box.classList.add('is-text');
        }
        // título em texto na caixa fixa: o maior tamanho que cabe em 1-2 linhas sem cortar. A conta faz-se à mão (largura de cada palavra medida uma vez num canvas,
        // sem layout; quebra gananciosa por linhas) e só se confirma com UMA leitura de layout; se mesmo assim passar, desce 1 px de cada vez (raro). Antes: pesquisa binária com 6-7 layouts.
        var fitCtx = null;
        function fitWidths(h, text) {
            if (!fitCtx) { try { fitCtx = document.createElement('canvas').getContext('2d'); } catch (e) { fitCtx = false; } }
            if (!fitCtx) return null;
            var cs = getComputedStyle(h);
            fitCtx.font = cs.fontWeight + ' 100px ' + cs.fontFamily;
            var words = text.split(/\s+/).filter(Boolean);
            return { n: words.map(function (t) { return t.length; }), w: words.map(function (t) { return fitCtx.measureText(t).width; }), sp: fitCtx.measureText(' ').width, ls: parseFloat(cs.letterSpacing) / (parseFloat(cs.fontSize) || 1) || -0.027, lh: parseFloat(cs.lineHeight) / (parseFloat(cs.fontSize) || 1) || 0.96 };
        }
        function fitLines(m, s, bw) {   // quantas linhas ocupa o título com o tamanho s (palavras muito largas partem-se, como overflow-wrap: anywhere)
            var k = s / 100, sp = m.sp * k + m.ls * s, lines = 1, cur = 0;
            for (var i = 0; i < m.w.length; i++) {
                var ww = m.w[i] * k + m.ls * s * m.n[i];
                if (cur > 0 && cur + sp + ww > bw) { lines++; cur = 0; }
                if (ww > bw) { lines += Math.ceil(ww / bw) - 1; cur = ww % bw; } else cur += (cur > 0 ? sp : 0) + ww;
            }
            return lines;
        }
        function fitTitle(box) {
            var h = box && box.querySelector('.fp-dm-title'); if (!h) return;
            var bw = box.clientWidth, bh = box.clientHeight; if (!bw || !bh) return;
            var text = h.textContent, key = bw + 'x' + bh + '|' + text + '|' + (document.fonts ? document.fonts.status : '');
            if (box._fitKey === key) return;   // o mesmo tamanho, texto e estado das letras: nada a refazer (o ResizeObserver avisa logo ao começar a observar)
            box._fitKey = key;
            var m = fitWidths(h, text), lo = 18, hi = Math.min(120, Math.floor(bh)), best = lo;
            try {   // a letra ainda não chegou: a conta usou a de recurso; quando chegar, refaz-se uma vez
                var ff = getComputedStyle(h), spec = ff.fontWeight + ' 20px ' + ff.fontFamily;
                if (document.fonts && document.fonts.check && !document.fonts.check(spec) && !box._fitWait) { box._fitWait = 1; document.fonts.load(spec, text).then(function () { box._fitWait = 0; box._fitKey = ''; if (box.isConnected) fitTitle(box); }, function () { box._fitWait = 0; }); }
            } catch (e) {}
            if (m && m.w.length) {
                while (lo <= hi) {
                    var mid = (lo + hi) >> 1, n = fitLines(m, mid, bw * 0.995);
                    if (n <= 2 && n * mid * m.lh <= bh) { best = mid; lo = mid + 1; } else hi = mid - 1;
                }
            }
            h.style.fontSize = best + 'px';
            for (var g = 0; g < 8 && best > 18; g++) {   // confirmação (um só layout quando a conta acertou)
                var oh = h.offsetHeight;
                if (oh <= bh + 1 && oh <= Math.ceil(2 * best * 0.96) + 1 && h.scrollWidth <= bw + 1) break;
                best--; h.style.fontSize = best + 'px';
            }
        }
        var page = el('main', 'fp-detail-page');
        var holder = el('div', 'fp-d'); page.appendChild(holder);

        // ---------- fontes ----------
        function loadStreams(videoId) {
            var e = streamsFor[videoId];
            if (e) return e;
            e = streamsFor[videoId] = { list: [], done: false, cancel: null };
            var li = FP.store.item(id), going = !!li && (FP.store.resumeFor(id, videoId) > 0 || type !== 'movie'), warm = going && FP.store.warmContinue({ id: id, type: type }, videoId);
            FP.store.addonsNow().then(function (addons) {
                if (dead) return;
                e.cancel = FP.addons.streams(addons, type, videoId, function (list, done) { e.list = list; e.done = done; if (going && !warm) warm = FP.store.warmContinue({ id: id, type: type }, videoId, list); if (sheet && sheet.videoId === videoId) renderSheet(); if (meta && (videoId === id || videoId === wideVid)) redraw(); });
            }, function () { e.done = true; if (sheet && sheet.videoId === videoId) renderSheet(); if (meta && (videoId === id || videoId === wideVid)) redraw(); });
            return e;
        }
        function openSheet(videoId, v, autoplay) {
            sheet = { autoplay: !!autoplay, since: Date.now(), videoId: videoId, tab: null, label: v && v.season != null ? epLabel(v) + (realName(v) ? ' · ' + realName(v) : '') : '', notice: '' };
            loadStreams(videoId);
            renderSheet();
            if (autoplay) setTimeout(function () { if (sheet && sheet.autoplay) renderSheet(); }, 6100);
        }
        // «Continuar» (e o episódio seguinte de uma série que já se viu): toca já na fonte de sempre, no minuto onde parou, sem a janela; sem fonte igual abre a janela (FP.store.resumeDirect)
        function openMain(videoId, v, label, isSeries, lib) {
            var m = fullMeta();
            if (FP.dl && FP.dl.playIfDownloaded(videoId)) return;
            if (FP.hasNative() && (label === 'Continuar' || (isSeries && lib && FP.store.latestSourceOfSeries(id, videoId)))) {
                m = comNome(m);
                FP.store.resumeDirect(m, videoId, function () { openSheet(videoId, v, false); });
                return;
            }
            openSheet(videoId, v, !FP.hasNative());
        }
        function closeSheet() {
            var root = document.getElementById('fp-sheet');
            if (sheet && sheet.view) sheet.view.destroy();
            sheet = null;
            // sem o id a janela que fecha deixa de ser "a janela": abrir outra dentro dos 160 ms não a reutiliza (e não a vê desaparecer)
            if (root) { root.removeAttribute('id'); root.classList.add('is-closing'); setTimeout(function () { root.remove(); }, 160); }
        }
        function pick(st, vidArg) {
            if (!sheet && !vidArg) return;
            var vid = vidArg || sheet.videoId, m = fullMeta();
            m = comNome(m);   // o título em português do cartão vai para o topo do player
            if (FP.player.play(m, vid, st)) { closeSheet(); return; }
            if (FP.hasNative() && !/^https?:\/\//i.test(st.url || '') && S.external(st)) { closeSheet(); location.href = S.external(st); return; }   // YouTube / página externa: abre fora do player
            // sem player nativo (navegador): o leitor web é uma fase seguinte
            if (!sheet) openSheet(vid, null);
            sheet.notice = FP.hasNative() ? FP.t('Esta fonte não tem um link direto que o player consiga abrir.') : FP.t('O leitor de vídeo no browser ainda não está disponível nesta versão. Usa a app FramePlay no Mac ou no telemóvel para ver.');
            renderSheet();
        }
        // janela "Cartões por qualidade" (v-fontes.js): criada uma vez; as atualizações só encaixam as fontes novas, sem refazer nada
        function renderFontes(e) {
            var root = document.getElementById('fp-sheet');
            if (root && !root.classList.contains('fp-fs')) { root.remove(); root = null; }
            if (!root) { root = el('div', 'fp-sheet fp-fs'); root.id = 'fp-sheet'; document.body.appendChild(root); sheet.view = null; }
            if (!sheet.view) {
                var m = comNome(fullMeta()), bits = [];
                if (!sheet.label) { if (m.releaseInfo) bits.push(m.releaseInfo); if (m.type !== 'series' && m.runtime) bits.push(fmtRuntime(m.runtime)); }
                sheet.view = FP.fontesView({ root: root, title: m.name || '', sub: sheet.label || bits.join(' · '), poster: (hint && hint.poster) || m.poster || '',   // o mesmo nome e o mesmo cartaz da página
                    onPick: function (st) { pick(st); }, onClose: closeSheet, onAddons: function () { closeSheet(); FP.router.go('#/addons'); } });
            }
            sheet.view.update(e.list, e.done); sheet.view.setNotice(sheet.notice);
        }
        function renderSheet() {
            if (!sheet) return;
            var e = streamsFor[sheet.videoId] || { list: [], done: false };
            var loading = !e.done;
            if (sheet.autoplay && e.list.length && (!loading || Date.now() - sheet.since > 6000)) { sheet.autoplay = false; pick(S.ordered(e.list)[0]); return; }
            if (FP.hasNative() && !sheet.autoplay) { renderFontes(e); return; }   // cartões por qualidade (telemóvel e Mac)
            var names = S.tabs(e.list);
            if (!sheet.tab || names.indexOf(sheet.tab) < 0) sheet.tab = names[0] || null;
            var root = document.getElementById('fp-sheet'), fresh = !root;
            if (!root) {
                root = el('div', 'fp-sheet'); root.id = 'fp-sheet';
                root.addEventListener('click', function (ev) { if (ev.target === root) closeSheet(); });
                document.body.appendChild(root);
            }
            root.replaceChildren();
            var card = el('div', 'fp-sheet-card' + (fresh ? '' : ' no-anim')); card.setAttribute('role', 'dialog'); card.setAttribute('aria-label', FP.t('Fontes')); if (fresh) card.addEventListener('animationend', function () { card.classList.add('no-anim'); });
            var head = el('div', 'fp-sheet-head'), tt = el('div', 'fp-sheet-titles');
            tt.appendChild(el('div', 'fp-sheet-title', sheet.autoplay ? FP.t('Preparando…') : FP.t('Escolher fonte')));
            if (sheet.label) tt.appendChild(el('div', 'fp-sheet-sub', sheet.label));
            head.appendChild(tt);
            var x = el('button', 'fp-sheet-close', '✕'); x.type = 'button'; x.setAttribute('aria-label', FP.t('Fechar')); x.addEventListener('click', closeSheet); head.appendChild(x);
            card.appendChild(head);
            var list = el('div', 'fp-sheet-list');
            if (sheet.autoplay) { /* só o aviso de espera */ } else if (!FP.hasNative()) {
                S.ordered(e.list).forEach(function (st) {
                    var b = el('button', 'fp-sheet-item'); b.type = 'button';
                    var nm = String(st.name || (st.addon && st.addon.name) || FP.t('Fonte')).trim();
                    b.appendChild(el('span', 'fp-sheet-q', nm.replace(/\s*\n\s*/g, ' · ')));
                    var d = String(st.description || st.title || '').trim(); if (d) b.appendChild(el('span', 'fp-sheet-d', d));
                    var warn = S.isTorrent(st) ? FP.t('Torrent: só toca com Real-Debrid no addon') : (S.heavy.test(nm + ' ' + d) ? FP.t('O áudio pode não tocar no telemóvel') : '');
                    if (warn) { b.appendChild(el('span', 'fp-sheet-warn', warn)); if (S.isTorrent(st)) b.classList.add('is-torrent'); }
                    b.addEventListener('click', function () { pick(st); });
                    list.appendChild(b);
                });
            }
            if (sheet.notice) { var nt = el('div', 'fp-sheet-warn', sheet.notice); nt.setAttribute('role', 'status'); nt.style.padding = '.4rem .3rem'; list.appendChild(nt); }
            if (loading) { var ld = el('div', 'fp-sheet-loading'); ld.appendChild(el('span', 'fp-sheet-spin')); ld.appendChild(document.createTextNode(names.length ? FP.t('A procurar mais fontes…') : FP.t('A procurar fontes…'))); list.appendChild(ld); }
            else if (!sheet.autoplay && !(FP.hasNative() ? names.length : e.list.length)) {
                var em = el('div', 'fp-sheet-empty'); em.appendChild(el('div', null, FP.t('Nenhuma fonte encontrada.'))); em.appendChild(el('div', 'fp-sheet-empty-sub', FP.t('As fontes vêm dos seus addons.')));
                var go = el('button', 'fp-sheet-addons', FP.t('Abrir Addons')); go.type = 'button'; go.addEventListener('click', function () { closeSheet(); FP.router.go('#/addons'); }); em.appendChild(go); list.appendChild(em);
            }
            card.appendChild(list); root.appendChild(card);
        }

        // ---------- ficha ----------
        // em português o nome é o do cartão ou, sem cartão, o do índice de títulos (se já estiver em memória); a ficha traz sempre o internacional
        function nomePt() { var x = FP.data.indexMap && FP.data.indexMap(), e = x && x[id]; return FP.lang() === 'pt' ? (hint && hint.name) || (e && e.name) || '' : ''; }
        function comNome(m) { var n = nomePt(); return n && n !== m.name ? Object.assign({}, m, { name: n }) : m; }
        function fullMeta() { return meta || hint || { id: id, type: type, name: '' }; }
        function targetEpisode(eps, lib) {
            if (urlVideo) { var u = eps.filter(function (v) { return v.id === urlVideo; })[0]; if (u) return { v: u, last: false }; }
            // o episódio certo (as mesmas regras do Continuar a ver): onde parou, ou o seguinte se esse já acabou, mesmo que o estado da conta (de outra app) não tenha passado ao seguinte
            var last = null;
            if (lib && lib.state) {
                var p = FP.store.plan(lib, meta && meta.videos), vid = p.kind !== 'NONE' && p.videoId ? p.videoId : (lib.state.video_id && lib.state.video_id !== 'null' ? lib.state.video_id : null);
                last = vid ? eps.filter(function (v) { return v.id === vid; })[0] || null : null;
            }
            return { v: last || eps[0] || null, last: !!last };
        }
        function seriesEpisodes(m) {
            var eps = (m.videos || []).filter(function (v) { return v.season > 0; }).sort(function (a, b) { return a.season - b.season || a.episode - b.episode; });
            return eps.length ? eps : (m.videos || []);
        }
        var ICONS = {
            list: '<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"/>',
            plus: '<path d="M12 5v14M5 12h14"/>', check: '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
            film: '<rect x="3.5" y="5" width="17" height="14" rx="2.5"/><path d="M10 9.2v5.6l4.8-2.8z" fill="currentColor" stroke="none"/>',
            eye: '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3"/>',
            'eye-on': '<path d="M2.5 12s3.5-6.5 9.5-6.5S21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="3" fill="currentColor"/>'
        };
        function action(icon, label, onClick, on, attr) {
            var b = el('button', 'fp-d-action' + (on ? ' is-on' : '')); b.type = 'button'; if (attr) b.setAttribute('data-fp', attr);
            if (icon) b.innerHTML = '<svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + ICONS[icon] + '</svg>';
            else b.appendChild(el('i', 'fp-d-ic-none')).setAttribute('aria-hidden', 'true');   // sem ícone: reserva o espaço para as ações ficarem alinhadas
            b.appendChild(el('span', null, label)); b.addEventListener('click', onClick); return b;
        }
        var expanded = false;
        function watchedNow(m, isSeries, epView) {
            var lib = FP.store.item(id), st = lib && lib.state;
            if (!isSeries) return !!(st && (st.flaggedWatched > 0 || st.timesWatched > 0));
            return !!(epView && FP.store.episodeWatched(id, epView.id, m.videos));
        }
        function applyMode() {
            var h = document.documentElement;
            page.classList.toggle('is-wide', wide);
            if (wide) { h.setAttribute('data-fp-dw', '1'); h.removeAttribute('data-fp-dp'); } else { h.removeAttribute('data-fp-dw'); h.setAttribute('data-fp-dp', '1'); }
            if (bgLayer) bgLayer.hidden = !wide;
        }
        function draw() {
            applyMode();
            if (wide) drawWide(); else drawPhone();
        }

        // ---------- ficha do telemóvel: "Imersiva com separadores" ----------
        // Imagem a ~75% do ecrã, bloco centrado (serviço, título, meta, Ver), quatro ações redondas e separadores (Episódios · Sobre · Semelhantes · Elenco).
        // O DESENHO é construído uma vez e cada zona só é refeita quando os dados dela mudam (assinatura): nada pisca, as filas não perdem a rolagem e o
        // que está por cima dos separadores nunca muda de sítio (alturas reservadas; o resto entra por baixo).
        var ph = null, phSig = {}, phTab = '', ptdDone = false;
        var PH_TABS = { eps: FP.t('Episódios'), about: FP.t('Sobre'), sim: FP.t('Semelhantes'), cast: FP.t('Elenco') };
        function phSvg(inner, size, extra) { return '<svg viewBox="0 0 24 24" width="' + size + '" height="' + size + '" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"' + (extra || '') + '>' + inner + '</svg>'; }
        var PH_ICON = { later: '<path d="M12 5v14M5 12h14"/>', inlist: ICONS.check, trailer: '<path d="M4 6h16v12H4zM10 9l5 3-5 3z"/>', seen: ICONS.eye, seenOn: ICONS.check, source: '<path d="M4 7h16M4 12h10M4 17h6"/>' };
        function phSet(key, sig, fn) { if (phSig[key] === sig) return false; phSig[key] = sig; fn(); return true; }
        function phBuild() {
            var o = { box: el('div', 'fp-detail fp-dp'), pan: {}, lazy: {}, idle: 0, pend: null, partsOnce: false, heroKey: '', heroOk: false, heroPort: false, heroCur: null, onPlay: null };
            o.box.id = 'fp-detail';
            o.hero = el('div', 'fp-dp-hero'); o.hero.setAttribute('aria-hidden', 'true');
            var block = el('section', 'fp-dp-block');
            o.head = el('div', 'fp-dp-head'); o.svc = el('div', 'fp-dp-svc'); o.title = el('h1', 'fp-d-title fp-dp-title'); o.tsk = el('div', 'fp-dp-sk fp-dp-sk-t');
            o.head.appendChild(o.svc); o.head.appendChild(o.title); o.head.appendChild(o.tsk);
            o.info = el('div', 'fp-dp-meta'); o.isk = el('div', 'fp-dp-sk fp-dp-sk-i');
            o.ep = el('div', 'fp-dp-episode');
            o.play = el('button', 'fp-d-play fp-dp-play'); o.play.type = 'button'; o.play.setAttribute('data-fp', 'play');
            o.play.addEventListener('click', function () { if (o.onPlay) o.onPlay(); });
            o.acts = el('div', 'fp-d-actions fp-dp-actions');
            o.tabs = el('div', 'fp-dp-tabs'); o.tabs.setAttribute('role', 'tablist'); o.tabs.setAttribute('aria-label', FP.t('Secções'));
            o.tabs.addEventListener('keydown', function (e) {
                if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
                var bs = [].slice.call(o.tabs.querySelectorAll('[role=tab]')), i = bs.indexOf(document.activeElement); if (i < 0) return;
                e.preventDefault(); var nb = bs[(i + (e.key === 'ArrowRight' ? 1 : bs.length - 1)) % bs.length]; nb.focus(); nb.click();
            });
            o.panels = el('div', 'fp-dp-panels');
            [o.head, o.info, o.isk, o.ep, o.play, o.acts, o.tabs, o.panels].forEach(function (n) { block.appendChild(n); });
            o.box.appendChild(o.hero); o.box.appendChild(block);
            return o;
        }
        // imagem de cima: retrato (cartaz) quando existe e o ecrã está de pé; senão a imagem larga, cortada ao centro. Reserva o espaço (altura fixa): nunca desloca nada
        function phHero(epView) {
            var base = meta || hint || {}, port = '', back = '';
            if (!meta && !(hint && (hint.poster || hint.background))) return;   // sem nada conhecido: espera pela ficha (não escolhe a imagem larga por engano)
            if (epView && epView.thumbnail) back = epView.thumbnail;
            else { port = FP.bigPoster(base.poster || (hint && hint.poster) || ''); back = base.background || (hint && hint.background) || FP.backdrop(id, 'medium'); }
            var key = port + '|' + back;
            if (ph.heroKey === key) return;
            if (ph.heroKey && ph.heroOk && !epView && (ph.heroPort || !port)) return;   // já há uma imagem boa: não troca
            if (ph.heroKey && !ph.heroOk && !epView && ph.heroPort && port && ph.heroCur) { ph.heroNext = true; return; }   // a capa já vem a caminho: não se pede uma segunda (de outro endereço) à mesma hora, que só atrasava a primeira numa rede lenta; se a primeira falhar, tenta-se esta
            ph.heroKey = key; ph.heroOk = false; ph.heroPort = !!port;
            var pic = document.createElement('picture'), im = el('img', 'fp-d-hero-img fp-dp-img'), old = ph.heroCur;
            im.alt = ''; im.decoding = 'async'; im.setAttribute('fetchpriority', 'high');
            if (port) { var so = document.createElement('source'); so.media = '(orientation: portrait)'; so.srcset = FP.leve(port); pic.appendChild(so); }
            var fb = false;
            im.onload = function () {
                if (ph && ph.heroCur === pic) ph.heroOk = true;
                im.classList.add('is-ready');
                if (old && old.parentNode) setTimeout(function () { if (old.parentNode) old.remove(); }, 450);
            };
            im.onerror = function () {
                if (!fb && back && port) { fb = true; var s = pic.querySelector('source'); if (s) s.remove(); im.src = FP.leve(back); return; }
                pic.remove(); if (ph && ph.heroCur === pic) { ph.heroCur = null; ph.heroKey = ''; if (ph.heroNext) { ph.heroNext = false; phHero(); } }
            };
            pic.appendChild(im); ph.heroCur = pic; ph.hero.appendChild(pic);
            im.src = FP.leve(back || port);
        }
        function phTitleClass(n) { return 'fp-d-title fp-dp-title' + (n > 64 ? ' is-l3' : n > 44 ? ' is-l2' : n > 28 ? ' is-l1' : ''); }
        function phChips(vid) {
            var qb = qualityBadges(vid, true), out = [];
            if (qb.indexOf('4K') >= 0) out.push('4K'); else if (qb.indexOf(FP.t('4K (ampliado)')) >= 0) out.push(FP.t('4K (ampliado)'));
            if (qb.indexOf('HDR') >= 0 || qb.indexOf('Dolby Vision') >= 0) out.push('HDR');
            if (qb.indexOf(FP.t('Legendas PT')) >= 0) out.push('PT');
            return out;
        }
        function phAge(m) {   // só se os dados trouxerem a classificação etária (nada inventado)
            var a = m.certification || m.rated || m.contentRating || m.ageRating || (m.app_extras && m.app_extras.certification) || '';
            a = String(a).trim(); return a && a.length <= 8 && !/^(n\/?a|not rated|unrated|none)$/i.test(a) ? a : '';
        }
        function phAction(kind, label, onClick, on, attr, aria) {
            var b = el('button', 'fp-dp-act' + (on ? ' is-on' : '')); b.type = 'button'; b.setAttribute('data-fp', attr);
            if (aria) { b.setAttribute('aria-pressed', on ? 'true' : 'false'); b.setAttribute('aria-label', aria); }
            var ic = el('span', 'fp-dp-ic'); ic.innerHTML = phSvg(PH_ICON[kind], 20);
            b.appendChild(ic); b.appendChild(el('span', 'fp-dp-lb', label)); b.addEventListener('click', onClick); return b;
        }
        function phInitials(n) { var w = String(n).trim().split(/\s+/).filter(Boolean), a = Array.from(w[0] || '?'); if (w.length > 1) return (a[0] + Array.from(w[w.length - 1])[0]).toUpperCase(); return a.slice(0, 2).join('').toUpperCase(); }
        // elenco e realização: nomes de sempre (links do Cinemeta) e, quando existem, as fotos de app_extras (o endereço da foto vem do próprio Cinemeta)
        function phPeople() {
            if (!meta) return [];
            var ex = meta.app_extras || {}, photo = {};
            (ex.cast || []).concat(ex.directors || []).forEach(function (p) { if (p && p.name && /^https:\/\//.test(p.photo || '')) photo[String(p.name).trim().toLowerCase()] = p.photo; });
            var out = [], idx = {};
            function add(name, role) {
                name = String(name || '').trim(); if (!name) return;
                var k = name.toLowerCase(); if (idx[k] != null) { if (role) out[idx[k]].role = role; return; }
                idx[k] = out.length; out.push({ name: name, photo: photo[k] || '', role: role || '' });
            }
            var cast = metaLinks('Cast'), dir = metaLinks('Directors');
            if (!cast.length) cast = (ex.cast || []).map(function (p) { return p && p.name; });
            if (!dir.length) dir = (ex.directors || []).map(function (p) { return p && p.name; });
            cast.slice(0, 8).forEach(function (n) { add(n, ''); }); dir.slice(0, 2).forEach(function (n) { add(n, FP.t('Realizador')); });
            return out;
        }
        function phAbout(c) {
            var wrap = el('div', 'fp-dp-about'), d = c.desc;
            if (d) {
                var p = el('div', 'fp-dp-desc' + (expanded ? ' is-open' : '')), tx = el('span', null, d), more = el('button', 'fp-dp-more', FP.t('… mais')); more.type = 'button'; more.setAttribute('aria-expanded', expanded ? 'true' : 'false'); more.setAttribute('data-fp', 'more');
                p.appendChild(tx); p.appendChild(more);
                function sync() { more.setAttribute('aria-expanded', expanded ? 'true' : 'false'); if (expanded) { p.setAttribute('role', 'button'); p.tabIndex = 0; p.setAttribute('aria-expanded', 'true'); } else { p.removeAttribute('role'); p.removeAttribute('tabindex'); p.removeAttribute('aria-expanded'); } }
                function toggle(keepFocus) { var had = document.activeElement === more || document.activeElement === p; expanded = !expanded; p.classList.toggle('is-open', expanded); sync(); if (had && keepFocus) { try { (expanded ? p : more).focus({ preventScroll: true }); } catch (e) {} } }
                more.addEventListener('click', function (e) { e.stopPropagation(); toggle(true); });
                p.addEventListener('click', function () { if (expanded) toggle(false); });
                p.addEventListener('keydown', function (e) { if (expanded && e.target === p && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); toggle(true); } });
                sync();
                wrap.appendChild(p);
            } else if (!ptdDone) { var sk = el('div', 'fp-dp-lines'); for (var i = 0; i < 4; i++) sk.appendChild(el('i', 'fp-dp-sk')); wrap.appendChild(sk); }
            var rows = [[FP.t('Géneros'), c.genres], [FP.t('Realização'), c.dir], [FP.t('Onde'), c.where]].filter(function (r) { return r[1]; });
            if (rows.length) { var dl = el('dl', 'fp-dp-dl'); rows.forEach(function (r) { dl.appendChild(el('dt', null, r[0])); dl.appendChild(el('dd', null, r[1])); }); wrap.appendChild(dl); }
            return wrap;
        }
        // avatar redondo: iniciais sempre (espaço fixo) e a foto esmaece por cima quando existe; as fotos que chegam depois entram no próprio avatar (paintName), sem refazer nada
        function personAv(p, cls) {
            var av = el('span', cls || 'fp-dp-av', phInitials(p.name)); av.setAttribute('data-pk', FP.people.key(p.name));
            var u = p.photo || FP.people.cached(p.name); if (u) paintAv(av, u);
            return av;
        }
        function paintAv(av, url) {
            if (av.__u === url) return; av.__u = url;
            var old = av.querySelector('img'); if (old) old.remove();
            var im = el('img'); im.alt = ''; im.loading = 'lazy'; im.decoding = 'async'; im.referrerPolicy = 'no-referrer'; im.onload = function () { im.classList.add('is-ready'); }; im.onerror = function () { im.remove(); av.__u = ''; }; im.src = url; av.appendChild(im);
        }
        function paintName(name, url) {
            var k = FP.people.key(name), l = page.querySelectorAll('[data-pk]');
            for (var i = 0; i < l.length; i++) if (l[i].getAttribute('data-pk') === k) paintAv(l[i], url);
        }
        var photoAsked = false;
        function askPhotos() {
            if (photoAsked || !meta || !FP.people) return; photoAsked = true;
            var names = phPeople().filter(function (p) { return !p.photo; }).map(function (p) { return p.name; });
            if (names.length) FP.people.resolve(names, function (n, u) { if (dead) return; afterHero(function () { setTimeout(function () { if (!dead) FP.people.hint(u); }, 1500); }); paintName(n, u); });
        }
        function phCast(list) {
            var g = el('div', 'fp-dp-people');
            list.forEach(function (p) {
                var it = el('button', 'fp-dp-person'), av = personAv(p); it.type = 'button'; it.setAttribute('data-fp', 'cast'); it.addEventListener('click', function () { FP.searchGo(p.name); });
                it.appendChild(av); it.appendChild(el('span', 'fp-dp-pn', p.name)); if (p.role) it.appendChild(el('span', 'fp-dp-pr', p.role)); g.appendChild(it);
            });
            return g;
        }
        // cartazes: os 6 primeiros (as duas primeiras filas) pedem-se já; os outros só quando a grelha rola para perto (a ligação lenta não gasta largura de banda no que ninguém vê)
        function simImg(src, fallback, i, holder) {
            var im = document.createElement('img'); im.alt = ''; src = FP.leve(src); im.decoding = 'async';
            im.onload = function () { im.classList.add('is-ready'); };
            im.onerror = function () { if (fallback && fallback !== im.getAttribute('src')) { var f = fallback; fallback = ''; im.src = FP.leve(f); return; } im.remove(); };
            if (i < 6 || !('IntersectionObserver' in w)) { im.loading = 'lazy'; if (phTab === 'sim') im.setAttribute('fetchpriority', 'high'); im.src = src; return im; }   // lazy: com o painel escondido não pede nada (nem tira largura de banda à imagem principal)
            var io = new IntersectionObserver(function (es) { if (es.some(function (e) { return e.isIntersecting; })) { io.disconnect(); if (!dead) im.src = src; } }, { rootMargin: '240px' });
            io.observe(holder); return im;
        }
        function phSim(list) {
            var g = el('div', 'fp-dp-sim');
            if (!list) { for (var i = 0; i < 6; i++) { var s = el('div', 'fp-dp-sc'); s.appendChild(el('div', 'fp-dp-poster fp-dp-sk')); g.appendChild(s); } return g; }
            list.forEach(function (x, i) {
                var b = el('button', 'fp-dp-sc'); b.type = 'button'; b.setAttribute('data-fp', 'similar'); b.setAttribute('data-id', x.id); b.setAttribute('data-type', x.type); b.setAttribute('aria-label', x.name);
                var po = el('span', 'fp-dp-poster'); po.appendChild(simImg(x.poster, FP.bigPoster(x.poster), i, po)); b.appendChild(po);
                b.appendChild(el('span', 'fp-dp-sn', FP.nm(x)));
                var mm = [x.year, x.rating ? 'IMDb ' + x.rating : ''].filter(Boolean).join(' · '); b.appendChild(el('span', 'fp-dp-sm', mm || '\u00a0'));   // a linha existe sempre: o cartão não cresce quando chega a nota
                b.addEventListener('click', function () { FP.openTitle(x); }); g.appendChild(b);
            });
            return g;
        }
        function phMeasure() {   // "… mais" só quando a sinopse passa das 4 linhas (uma leitura de layout, só ao mostrar/construir o painel)
            var cur = ph && ph.pan.about; if (!cur) return; var p = cur.el.querySelector('.fp-dp-desc'); if (!p) return;
            requestAnimationFrame(function () { if (dead || !p.isConnected || cur.el.hidden) return; p.classList.toggle('is-clamped', p.firstChild.getBoundingClientRect().height > p.clientHeight + 1); });
        }
        function phSelect(key) { if (!ph || phTab === key) return; phTab = key; phTabs(ph.avail); }
        // os botões só se refazem quando a lista muda; escolher um separador só troca atributos e mostra/esconde painéis (instantâneo, sem tocar no que está por cima)
        function phTabs(avail) {
            ph.avail = avail;
            if (avail.indexOf(phTab) < 0) phTab = avail[0] || '';
            phSet('tabs', avail.join(), function () {
                ph.tabs.replaceChildren();
                avail.forEach(function (k) {
                    var b = el('button', 'fp-dp-tab', PH_TABS[k]); b.type = 'button'; b.setAttribute('role', 'tab'); b.setAttribute('data-fp', 'tab-' + k); b.setAttribute('data-t', PH_TABS[k]);
                    b.addEventListener('click', function () { if (k === 'sim') { askSimilar(); if (simH && simH.now) simH.now(); } phSelect(k); });
                    ph.tabs.appendChild(b);
                });
            });
            [].forEach.call(ph.tabs.children, function (b) { var on = b.getAttribute('data-fp') === 'tab-' + phTab; if (b.getAttribute('aria-selected') !== String(on)) b.setAttribute('aria-selected', String(on)); b.tabIndex = on ? 0 : -1; });
            var shown = false;
            if (phTab && !ph.pan[phTab] && ph.lazy[phTab]) phPanel(phTab, ph.lazy[phTab].sig, ph.lazy[phTab].build, true);
            Object.keys(ph.pan).forEach(function (k) { var on = k === phTab; if (ph.pan[k].el.hidden === on) { ph.pan[k].el.hidden = !on; if (on && k === 'about') shown = true; } });
            if (shown) phMeasure();
        }
        // só o painel à vista se constrói na hora; os outros constroem-se em tempo livre (um por vez) ou, se o utilizador for mais rápido, ao escolher o separador
        function phPanel(key, sig, build, now) {
            var cur = ph.pan[key];
            if (cur && cur.sig === sig) return;
            if (!now && key !== phTab) { ph.lazy[key] = { sig: sig, build: build }; if (!cur) { phIdle(); return; } }
            delete ph.lazy[key];
            var n = el('div', 'fp-dp-panel'); n.setAttribute('role', 'tabpanel'); n.setAttribute('data-fp', 'panel-' + key); n.hidden = key !== phTab; n.appendChild(build());
            if (cur) cur.el.replaceWith(n); else ph.panels.appendChild(n);
            ph.pan[key] = { el: n, sig: sig };
            if (key === 'about' && phTab === 'about') phMeasure();
        }
        function phIdle() {
            if (ph.idle) return; var mine = ph;
            function run() { ph.idle = 0; if (dead || ph !== mine) return; var k = Object.keys(ph.lazy)[0]; if (!k) return; var l = ph.lazy[k]; phPanel(k, l.sig, l.build, true); if (Object.keys(ph.lazy).length) phIdle(); }
            ph.idle = w.requestIdleCallback ? w.requestIdleCallback(run, { timeout: 400 }) : setTimeout(run, 120);
        }
        function drawPhone() {
            var m = fullMeta(), isSeries = m.type === 'series' || (m.videos && m.videos.length > 1) || (!meta && type === 'series'), lib = FP.store.item(id);
            var epView = isSeries && meta && urlVideo ? (meta.videos || []).filter(function (v) { return v.id === urlVideo; })[0] || null : null;
            if (!meta && failed) {
                var msg = el('div', 'fp-d-msg'), mi = el('img'); mi.src = '../images/empty.png'; mi.alt = ''; msg.appendChild(mi); msg.appendChild(el('div', 'fp-d-msg-label', FP.t('Não foram encontrados metadados!')));
                ph = null; holder.replaceChildren(msg); return;
            }
            if (!ph || ph.box.parentNode !== holder) { ph = phBuild(); phSig = {}; holder.replaceChildren(ph.box); }
            ph.box.classList.toggle('is-loading', !meta);
            ph.box.classList.toggle('is-ep', !!urlVideo && isSeries);
            phHero(epView);
            // título (do cartão de onde se veio, já em português, até a ficha chegar) e, por cima, o serviço
            var name = FP.lang() === 'pt' ? (nomePt() || m.name || '') : (m.name || FP.nm(hint) || '');   // fora do português: o nome internacional (o do Cinemeta, ou o «en» do cartão até a ficha chegar)
            phSet('title', name, function () { ph.title.textContent = name; ph.title.className = phTitleClass(name.length); ph.title.hidden = !name; ph.tsk.hidden = !!name; });
            if (!meta) {
                phSet('skel', '1', function () {
                    ph.svc.replaceChildren(); ph.info.replaceChildren(); ph.isk.hidden = false; ph.info.hidden = true; ph.ep.hidden = true; ph.play.replaceChildren(); ph.play.disabled = true; ph.onPlay = null;
                    ph.acts.replaceChildren(); for (var i = 0; i < 4; i++) { var s = el('span', 'fp-dp-act'); s.appendChild(el('span', 'fp-dp-ic fp-dp-sk')); ph.acts.appendChild(s); }
                    ph.tabs.replaceChildren(); ph.panels.replaceChildren(); ph.pan = {}; phSig.tabs = null;
                });
                return;
            }
            phSig.skel = null;
            var svcSig = where && where.length ? where.slice(0, 2).map(function (s) { return s.name + s.color; }).join('|') : (whereDone ? 'cine' : '');
            phSet('svc', svcSig, function () {
                ph.svc.replaceChildren();
                if (where && where.length) where.slice(0, 2).forEach(function (sv, i) { if (i) ph.svc.appendChild(el('span', 'fp-d-dot', '·')); var n = el('span', null, sv.name); n.style.color = 'color-mix(in srgb, ' + sv.color + ' 68%, #fff)'; ph.svc.appendChild(n); });
                else if (whereDone) { var cn = el('span', null, 'CineTime'); cn.style.color = '#E9C46A'; ph.svc.appendChild(cn); }
            });
            // ver / continuar (mesmo fluxo de sempre) -> videoId e o que a ação "Fonte" abre
            var st = lib && lib.state, label = 'Ver', rem = '', pct = -1, videoId = id, vobj = null, target = null, ws = null, plain = '';
            if (!isSeries || epView) {
                videoId = epView ? epView.id : id; vobj = epView;
                ws = !FP.hasNative() && !epView ? loadStreams(id) : null;
                if (resumable(st, isSeries, videoId)) { label = 'Continuar'; pct = Math.min(100, st.timeOffset / st.duration * 100); }
                if (ws && !ws.list.length) plain = ws.done ? 'Nenhuma fonte encontrada' : 'A procurar fontes…';
            } else {
                var eps = seriesEpisodes(meta), t = targetEpisode(eps, lib); target = t.v; videoId = t.v ? t.v.id : id; vobj = t.v;
                if (t.v) { var rs = resumable(st, isSeries, t.v.id); label = rs ? 'Continuar' : 'Ver'; rem = '· ' + epLabel(t.v); if (rs) pct = Math.min(100, st.timeOffset / st.duration * 100); }
            }
            wideVid = videoId;   // as fontes deste vídeo, ao chegarem, voltam a desenhar (etiquetas)
            // linha de meta: ano · duração, IMDb, classificação etária, 4K/HDR e PT (só o que se sabe; nada de marcadores)
            var bits = [];
            if (meta.releaseInfo) bits.push(meta.releaseInfo);
            if (!isSeries && meta.runtime) bits.push(fmtRuntime(meta.runtime));
            if (isSeries && meta.videos) { var ss = {}; meta.videos.forEach(function (v) { if (v.season > 0) ss[v.season] = 1; }); var ns = Object.keys(ss).length; if (ns) bits.push(ns + (ns > 1 ? ' temporadas' : ' temporada')); }
            var chips = phChips(videoId), age = phAge(meta), imdb = meta.imdbRating ? String(meta.imdbRating) : '';
            phSet('meta', [bits.join(' · '), imdb, age, chips.join()].join('|'), function () {
                ph.info.replaceChildren();
                if (bits.length) ph.info.appendChild(el('span', 'fp-dp-bits', bits.join(' · ')));
                if (imdb) ph.info.appendChild(el('span', 'fp-dp-chip is-imdb', 'IMDb ' + imdb));
                if (age) ph.info.appendChild(el('span', 'fp-dp-chip', age));
                chips.forEach(function (c) { ph.info.appendChild(el('span', 'fp-dp-chip', c)); });
                ph.info.hidden = !ph.info.firstChild; ph.isk.hidden = true;
            });
            phSet('ep', epView ? epLabel(epView) + (epView.title ? ' · ' + epView.title : '') : '', function () {
                var tx = epView ? epLabel(epView) + (epView.title ? ' · ' + epView.title : '') : ''; ph.ep.textContent = tx; ph.ep.hidden = !tx && !urlVideo; ph.ep.classList.toggle('is-empty', !tx);
            });
            var inLib = FP.store.inLibrary(id);
            phSet('play', [label, rem, pct < 0 ? -1 : Math.round(pct), plain, videoId, ws ? ws.list.length : '', ws && ws.done, target ? target.id : '', isSeries ? 1 : 0, epView ? 1 : 0, FP.hasNative() ? 1 : 0, !vobj && isSeries ? 'x' : ''].join('|'), function () {
                ph.play.replaceChildren();
                if (plain) ph.play.appendChild(document.createTextNode(plain));
                else { ph.play.appendChild(playSvg()); ph.play.appendChild(document.createTextNode(FP.t(label))); if (rem) ph.play.appendChild(el('span', 'fp-dp-rem', rem)); }
                if (pct >= 0 && !plain) { var pb = el('span', 'fp-dp-bar'); pb.setAttribute('aria-hidden', 'true'); pb.style.width = pct.toFixed(1) + '%'; ph.play.appendChild(pb); }
                ph.play.disabled = ws ? !ws.list.length : (isSeries && !epView && !target);
                ph.onPlay = function () {
                    if (ws) { if (ws.list.length) pick(S.ordered(ws.list)[0], id); }
                    if (FP.hasNative() || isSeries || epView) openMain(videoId, vobj, label, isSeries, lib);
                };
            });
            // «Transferir» (só app Android do telemóvel): filme ou o episódio aberto
            if (FP.dl && FP.dl.supported()) phSet('dl', !isSeries || epView ? videoId : '', function () {
                if (!ph.dl) { ph.dl = el('div', 'fp-dp-dl-slot'); ph.play.parentNode.insertBefore(ph.dl, ph.play.nextSibling); }
                ph.dl.replaceChildren(); ph.dl.hidden = isSeries && !epView;
                if (!ph.dl.hidden) ph.dl.appendChild(FP.dl.button(fullMeta(), videoId, vobj, false));
            });
            // quatro ações redondas: ligadas às funções de sempre
            var yt = trailerId(meta);
            var canSeen = !isSeries || !!epView, seen = canSeen && watchedNow(meta, isSeries, epView), noSrc = isSeries && !epView && !target;
            phSet('acts', [inLib, yt || '', canSeen ? seen : 'x', videoId, noSrc, label].join('|'), function () {
                ph.acts.replaceChildren();
                ph.acts.appendChild(phAction(inLib ? 'inlist' : 'later', inLib ? FP.t('Em Mais tarde') : FP.t('Mais tarde'), function () { FP.store.setInLibrary(fullMeta(), !FP.store.inLibrary(id)).catch(function () {}); }, inLib, 'later', inLib ? FP.t('Em Mais tarde') : FP.t('Mais tarde')));
                if (yt) ph.acts.appendChild(phAction('trailer', FP.t('Trailer'), function () { openTrailer(yt, meta.name); }, false, 'trailer'));
                if (canSeen) ph.acts.appendChild(phAction(seen ? 'seenOn' : 'seen', FP.t('Visto'), function () { FP.store.setWatched(fullMeta(), epView ? epView.id : null, !seen, meta.videos).catch(function () {}); }, seen, 'seen', seen ? FP.t('Visto') : FP.t('Marcar como visto')));
                var fb = phAction('source', FP.t('Fonte'), function () { openSheet(videoId, vobj); }, false, 'choose'); fb.disabled = noSrc; ph.acts.appendChild(fb);
            });
            // separadores e painéis: na primeira vez numa tarefa à parte (a parte de cima aparece logo e nenhuma tarefa passa de ~50 ms)
            var parts = function () {
                var genres = metaLinks('Genres'), dir = metaLinks('Directors'), people = phPeople();
                var gtxt = genres.slice(0, 3).map(function (g) { return FP.t(GENRES[g] || g); }).join(', '), dtxt = dir.slice(0, 2).join(', ');
                var wtxt = where && where.length ? where.map(function (s) { return s.name; }).join(', ') : '';
                var desc = (epView && epView.overview) || ptd || (ptdDone ? meta.description : '') || '';
                var hasAbout = !!(desc || gtxt || dtxt || wtxt || !ptdDone), hasSim = !!(sim ? sim.length : (genres.length && sim === null)), showEps = isSeries && !epView;
                var avail = []; if (showEps) avail.push('eps'); if (hasAbout) avail.push('about'); if (hasSim) avail.push('sim'); if (people.length) avail.push('cast');
                if (!phTab && avail.length) phTab = avail[0];
                if (showEps) phPanel('eps', [seasonPick[meta.id], target && target.id, lib && JSON.stringify(lib.state), (meta.videos || []).map(function (v) { return FP.store.episodeWatched(id, v.id, meta.videos) ? 1 : 0; }).join(''), seasonNames && seasonNames[meta.id] ? 'n' : '', locData ? 'l' : ''].join('|'), function () { return episodes(meta, target, lib); });
                else { delete ph.lazy.eps; if (ph.pan.eps) { ph.pan.eps.el.remove(); delete ph.pan.eps; } }
                if (hasAbout) phPanel('about', [desc, ptdDone, gtxt, dtxt, wtxt].join('|'), function () { return phAbout({ desc: desc, genres: gtxt, dir: dtxt, where: wtxt }); });
                else { delete ph.lazy.about; if (ph.pan.about) { ph.pan.about.el.remove(); delete ph.pan.about; } }
                if (hasSim) phPanel('sim', sim ? sim.map(function (x) { return x.id; }).join() : 'wait', function () { return phSim(sim); });
                else { delete ph.lazy.sim; if (ph.pan.sim) { ph.pan.sim.el.remove(); delete ph.pan.sim; } }
                if (people.length) phPanel('cast', people.map(function (p) { return p.name + (p.photo || '') + p.role; }).join('|'), function () { return phCast(people); });
                else { delete ph.lazy.cast; if (ph.pan.cast) { ph.pan.cast.el.remove(); delete ph.pan.cast; } }
                phTabs(avail);
            };
            if (!ph.partsOnce) { ph.partsOnce = true; var mine = ph; ph.pend = parts; setTimeout(function () { var f = mine.pend; mine.pend = null; if (f && !dead && ph === mine) f(); }, 0); }
            else { ph.pend = null; parts(); }
        }
        function metaLinks(cat) {
            var l = (meta.links || []).filter(function (x) { return x.category === cat; }).map(function (x) { return x.name; });
            if (l.length) return l;
            return cat === 'Cast' ? (meta.cast || []) : cat === 'Directors' ? [].concat(meta.director || []) : cat === 'Genres' ? (meta.genres || []) : [];
        }
        // «Marcar temporada como vista» (ou «desmarcar», se já estão todos): só os estreados, uma gravação, com «Anular»
        function seasonButton(m, season) {
            var list = FP.store.airedOfSeason(m.videos, season);
            if (!list.length) return null;
            var all = list.every(function (v) { return FP.store.episodeWatched(id, v, m.videos); });
            var row = el('div', 'fp-d-season-mark'), b = el('button', 'fp-d-season', (all ? '' : '\u2713 ') + FP.t(all ? 'Desmarcar temporada' : 'Marcar temporada como vista'));
            b.type = 'button'; b.setAttribute('data-fp', 'season-mark');
            b.addEventListener('click', function () {
                if (!FP.api.signedIn()) { FP.router.go('#/login'); return; }
                b.disabled = true; seasonPick[m.id] = season;   // fica na temporada marcada (sem isto saltava para a do próximo episódio)
                FP.store.setSeasonWatched(fullMeta(), list, !all, m.videos).then(function (undo) { b.disabled = false; offerUndo(FP.t(all ? 'Temporada desmarcada' : 'Temporada marcada como vista'), undo); }, function () { b.disabled = false; seasonFail(); });
            });
            row.appendChild(b); return row;
        }
        function seasonFail() { FP.toast('error', FP.t('Não foi possível guardar'), FP.t('Verifica a ligação e tenta de novo.')); }
        function hideUndo() { clearTimeout(undoTimer); if (undoBox) { undoBox.remove(); undoBox = null; } }
        function offerUndo(text, undo) {
            if (dead) return;
            hideUndo();
            undoBox = el('div', 'fp-mt-undo'); undoBox.setAttribute('role', 'status'); undoBox.setAttribute('data-fp', 'season-undo'); undoBox.appendChild(el('span', null, text));
            var u = el('button', 'fp-mt-undo-b', FP.t('Anular')); u.type = 'button'; u.setAttribute('data-fp', 'season-undo-btn');
            u.addEventListener('click', function () { hideUndo(); undo().catch(seasonFail); });
            undoBox.appendChild(u); page.appendChild(undoBox); undoTimer = setTimeout(hideUndo, 7000);
        }
        function episodes(m, target, lib, wm) {
            var wrap = el('div', 'fp-d-episodes'), by = {}, list = wm ? FP.pontas(el('div', 'fp-dm-eps')) : wrap;
            (m.videos || []).forEach(function (v) { var sn = v.season == null ? 1 : v.season; (by[sn] = by[sn] || []).push(v); });
            var seasons = Object.keys(by).map(Number).sort(function (a, b) { if (a === 0) return 1; if (b === 0) return -1; return a - b; });
            if (!seasons.length) { wrap.appendChild(el('p', 'fp-d-line', FP.t('Nenhum episódio encontrado.'))); return wrap; }
            var cur = seasonPick[m.id]; if (cur == null || !by[cur]) cur = target && by[target.season] ? target.season : seasons[0];
            if (seasons.length > 1 && !seasonNames) loadSeasonNames().then(function () { if (seasonNames[m.id]) redraw(); });
            if (seasons.length > 1) {
                var chips = FP.pontas(el('div', 'fp-d-seasons'));
                seasons.forEach(function (n) {
                    var c = el('button', 'fp-d-season' + (n === cur ? ' is-active' : ''), n === 0 ? FP.t('Especiais') : FP.t('Temporada {n}', { n: n }) + (seasonName(m.id, n) ? ' \u00b7 ' + seasonName(m.id, n) : '')); c.type = 'button'; c.setAttribute('data-fp', 'season');
                    c.addEventListener('click', function () { seasonPick[m.id] = n; draw(); }); chips.appendChild(c);
                });
                wrap.appendChild(chips);
                requestAnimationFrame(function () { var a = chips.querySelector('.is-active'); if (a) chips.scrollLeft = Math.max(0, a.getBoundingClientRect().left - chips.getBoundingClientRect().left + chips.scrollLeft - 16); });
            }
            var sb = seasonButton(m, cur); if (sb) wrap.appendChild(sb);
            var st = lib && lib.state;
            by[cur].slice().sort(function (a, b) { return (a.episode || 0) - (b.episode || 0); }).forEach(function (v, i) {
                var n = v.episode || i + 1, row = el('button', 'fp-d-ep' + (target && v.id === target.id ? ' is-next' : '')); row.type = 'button'; row.setAttribute('data-fp', 'episode'); row.setAttribute('data-vid', v.id);
                var th = el('span', 'fp-d-ep-thumb');
                if (v.thumbnail) { var im = el('img'); im.alt = ''; im.loading = 'lazy'; im.decoding = 'async'; im.onerror = function () { im.remove(); }; im.src = v.thumbnail; th.appendChild(im); }
                th.appendChild(el('span', 'fp-d-ep-play', '▶'));
                if (st && st.video_id === v.id && st.duration > 0 && st.timeOffset > 5000) { var pb = el('span', 'fp-d-ep-progress'), pf = el('span'); pf.style.width = Math.min(100, st.timeOffset / st.duration * 100).toFixed(1) + '%'; pb.appendChild(pf); th.appendChild(pb); }
                row.appendChild(th);
                var tx = el('span', 'fp-d-ep-text'); var en = el('span', 'fp-d-ep-num', (cur === 0 ? FP.t('Especial {n}', { n: n }) : FP.t('Episódio {n}', { n: n }))); en.setAttribute('data-next', FP.t('próximo')); tx.appendChild(en);
                var nm = realName(v); if (nm) tx.appendChild(el('span', 'fp-d-ep-name', nm));
                var dt = v.released ? fmtDate(v.released) : ''; if (dt) tx.appendChild(el('span', 'fp-d-ep-date', dt));
                if (FP.store.episodeWatched(id, v.id, m.videos)) tx.appendChild(el('span', 'fp-d-ep-seen', '✓ ' + FP.t('Visto')));
                row.appendChild(tx); row.addEventListener('click', function () { if (FP.dl && FP.dl.playIfDownloaded(v.id)) return; openSheet(v.id, v); });
                if (FP.dl && FP.dl.supported() && !wm) { var wr = el('div', 'fp-dl-eprow'); wr.appendChild(row); wr.appendChild(FP.dl.button(m, v.id, v, true)); list.appendChild(wr); }
                else list.appendChild(row);
            });
            if (wm) wrap.appendChild(list);
            return wrap;
        }

        // ---------- ficha larga: "A3+ Central" (imagem em ecrã inteiro, bloco ao centro, fila a espreitar em baixo) ----------
        function fmtLeft(ms) { var n = Math.max(1, Math.round(ms / 60000)); return n >= 60 ? Math.floor(n / 60) + 'h' + (n % 60 ? '\u00a0' + (n % 60) + 'min' : '') : n + '\u00a0min'; }
        function playSvg() { var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path'); sv.setAttribute('viewBox', '0 0 24 24'); sv.setAttribute('width', '16'); sv.setAttribute('height', '16'); sv.setAttribute('aria-hidden', 'true'); pa.setAttribute('d', 'M7 4l13 8-13 8z'); pa.setAttribute('fill', 'currentColor'); sv.appendChild(pa); return sv; }
        // etiquetas de qualidade só a partir das fontes já carregadas do que vai ser visto (nada inventado)
        function qualityBadges(vid, all) {
            var e = streamsFor[vid], list = (e && e.list) || [], out = [];
            if (!list.length) return out;
            var best = 0, bestQ = '', hdr = false, dv = false, a51 = false, atmos = false, ptSub = false, ptAud = false;
            list.forEach(function (st) {
                var p = S.parse(st), txt = (String(st.name || '') + '\n' + String(st.description || st.title || '')).toLowerCase(), h = S.hdr(st);
                // "4K" só se a fonte for 4K de verdade: ampliada conta como "4K (ampliado)" e uma já medida como "não é 4K" conta pela qualidade medida; o HDR/Dolby Vision dessas não conta
                var rk = p.rank, qn = p.quality, fk = p.rank === 4 ? S.res.state(st) : { s: 0, h: 0 };
                if (fk.s === 1) { rk = 3.5; qn = FP.t('4K (ampliado)'); }
                else if (fk.s === 2) { rk = fk.h >= 1000 ? 3 : fk.h >= 700 ? 2 : 1; qn = rk === 3 ? '1080p' : rk === 2 ? '720p' : 'SD'; }
                if (rk > best) { best = rk; bestQ = qn; }
                if (h && !fk.s) { if (/dolby vision|^dv\b/i.test(h)) dv = true; if (/hdr|hlg/i.test(h)) hdr = true; }
                if (/(^|[^a-z0-9])(5\.1|7\.1)([^a-z0-9]|$)/.test(txt)) a51 = true;
                if (/atmos/.test(txt)) atmos = true;
                if (/(legendas?|subs?|subtitles?)[^\n]{0,24}(pt|por|portugu)|(pt|por|portugu)[^\n]{0,24}(legendas?|subs?|subtitles?)/.test(txt)) ptSub = true;
                var lg = S.langs(st); if (lg.indexOf('🇧🇷') >= 0 || lg.indexOf('🇵🇹') >= 0) ptAud = true;
            });
            if (best >= 2) out.push(bestQ);
            if (hdr) out.push('HDR'); if (dv) out.push('Dolby Vision');
            if (atmos) out.push('Atmos'); else if (a51) out.push('5.1');
            if (ptAud) out.push(FP.t('Áudio PT')); if (ptSub) out.push(FP.t('Legendas PT'));
            return all ? out : out.slice(0, 5);
        }
        // "Semelhantes": ui/js/similar.js (lista local imediata + catálogos do Cinemeta com limite de tempo e cache); aqui só se pede e se mostra
        var simH = null;
        function askSimilar() {
            if (simAsked || !meta) return;
            simAsked = true;
            var genres = metaLinks('Genres'); if (!genres.length || !FP.similar) return;
            var pendList = null, pendT = 0, t0 = 0;
            // a lista visível não troca de cartazes enquanto os seus 6 primeiros ainda estão a chegar (no máximo 1,5 s): senão perdem-se e voltam a pedir-se
            function loading() { var im = holder.querySelectorAll('.fp-dp-sim .fp-dp-sc img'); for (var i = 0; i < im.length && i < 6; i++) if (!im[i].complete) return true; return false; }
            function apply() {
                pendT = 0; if (dead || !pendList) return;
                if (sim && sim.length && !wide && loading() && Date.now() - t0 < 1500) { pendT = setTimeout(apply, 120); return; }
                sim = pendList; pendList = null;
                if (wide) simWide(); else { redraw(); warmPosters(sim); }
            }
            simH = FP.similar.ask(meta, genres, function (list) {
                if (dead) return;
                pendList = list; if (!pendT) { t0 = Date.now(); apply(); }
            }, afterHero);
        }
        // os 6 primeiros cartazes aquecem em tempo livre (cache do navegador): ao tocar em Semelhantes já lá estão
        var warmed = {};
        function warmPosters(list) {
            if (!list || !list.length) return;
            afterHero(function () { list.slice(0, 6).forEach(function (x) { if (!x.poster || warmed[x.poster]) return; warmed[x.poster] = 1; var i = new Image(); i.decoding = 'async'; i.src = FP.leve(x.poster); }); });
        }
        // o que é só preparação (cartazes, fotos) espera que a imagem principal da ficha tenha chegado (ou 5 s): numa ligação lenta nunca lhe tira largura de banda
        function afterHero(fn) {
            var t0 = Date.now();
            (function tick() {
                if (dead) return;
                var ready = wide ? !wImg || wImg.classList.contains('is-ready') : !ph || !ph.heroCur || ph.heroOk;
                if (!ready && Date.now() - t0 < 5000) { setTimeout(tick, 150); return; }
                (w.requestIdleCallback || setTimeout)(function () { if (!dead) fn(); });
            })();
        }
        // ecrã largo: a fila muda por dentro (sem refazer a ficha, sem perder a rolagem); só se ainda não existe é que se refaz
        function simWide() {
            var row = holder.querySelector('.fp-dm-rail.is-simrail .fp-dm-row');
            if (row && sim && sim.length) { fillSimRow(row); return; }
            if (sim && sim.length) redraw();
        }
        function fillSimRow(row) {
            var fr = document.createDocumentFragment();
            sim.forEach(function (x) {
                var b = el('button', 'fp-dm-card'); b.type = 'button'; b.setAttribute('data-fp', 'similar'); b.setAttribute('data-id', x.id); b.setAttribute('data-type', x.type); b.setAttribute('aria-label', x.name);
                b.appendChild(FP.img(FP.backdrop(x.id, 'small') || x.background || x.poster, false, x.poster));
                b.appendChild(el('span', 'fp-dm-card-name', FP.nm(x)));
                b.addEventListener('click', function () { FP.openTitle(x); });
                fr.appendChild(b);
            });
            row.replaceChildren(fr);
        }
        function simRow(cls) {
            var rail = el('section', 'fp-dm-rail is-simrail ' + cls); rail.setAttribute('aria-label', FP.t('Semelhantes'));
            rail.appendChild(el('h2', 'fp-dm-h', FP.t('Semelhantes').toUpperCase()));
            var row = FP.pontas(el('div', 'fp-dm-row')); fillSimRow(row);
            rail.appendChild(row); return rail;
        }
        function ensureBg(m) {
            if (!bgLayer) {
                bgLayer = el('div', 'fp-dm-bg'); bgLayer.setAttribute('aria-hidden', 'true');
                bgLayer.appendChild(el('i', 'fp-dm-shade')); bgLayer.appendChild(el('i', 'fp-dm-vig')); wGlow = el('i', 'fp-dm-glow'); bgLayer.appendChild(wGlow);
                if (mac) { dimEl = el('i', 'fp-dm-dim'); bgLayer.appendChild(dimEl); }   // Mac: ao descer para Elenco e Semelhantes a imagem escurece (só opacidade, um rAF por rolagem)
                page.insertBefore(bgLayer, holder);
            }
            bgLayer.hidden = false;
            var src = meta ? (m.background || FP.backdrop(id, 'medium')) : ((hint && hint.background) || '');
            if (src && (!wImg || wSrc !== src)) {   // a mesma imagem entre redesenhos: não pisca
                if (wImg) wImg.remove();
                wSrc = src; var im = wImg = el('img', 'fp-dm-img'); im.alt = ''; im.decoding = 'async'; im.setAttribute('fetchpriority', 'high');
                im.onload = function () { im.classList.add('is-ready'); }; im.onerror = function () { im.remove(); }; im.src = FP.leve(src);
                bgLayer.insertBefore(im, bgLayer.firstChild);
            }
        }
        function drawWide() {
            var m = fullMeta(), isSeries = m.type === 'series' || (m.videos && m.videos.length > 1), lib = FP.store.item(id);
            var epView = isSeries && meta && urlVideo ? (meta.videos || []).filter(function (v) { return v.id === urlVideo; })[0] || null : null;
            ensureBg(m);
            // de que serviço se veio (ou, sem isso, o primeiro onde o título está); sem serviço conhecido não há rótulo nem brilho
            var svc = (FP.origin && FP.origin.id === id ? FP.service(FP.origin.svc) : null) || (where && where[0]) || (meta && whereDone ? FP.service('cinemateca') : null);
            var gc = meta && svc && /^#[0-9a-f]{6}$/i.test(svc.color) ? svc.color : '';
            wGlow.style.background = gc && !mac ? 'radial-gradient(closest-side, ' + gc + '4D, ' + gc + '00)' : 'none';
            var first = meta && !shownOnce; if (meta) shownOnce = true;
            var box = el('div', 'fp-detail fp-dm' + (meta ? '' : ' is-loading') + (first ? ' is-in' : '')); box.id = 'fp-detail';
            var scene = el('section', 'fp-dm-scene'), c = el('div', 'fp-dm-center');
            if (!meta) {
                if (failed) { var msg = el('div', 'fp-d-msg'), mi = el('img'); mi.src = '../images/empty.png'; mi.alt = ''; msg.appendChild(mi); msg.appendChild(el('div', 'fp-d-msg-label', FP.t('Não foram encontrados metadados!'))); holder.replaceChildren(msg); return; }
                ['t', 'i', 'p'].forEach(function (k) { c.appendChild(el('div', 'fp-dm-sk fp-dm-sk-' + k)); });
                scene.appendChild(c); scene.appendChild(cue('')); box.appendChild(scene); holder.replaceChildren(box);
                return;
            }
            if (svc) c.appendChild(el('span', 'fp-dm-presents', FP.t('{s} APRESENTA', { s: svc.name.toUpperCase() })));
            var nm = FP.lang() === 'pt' ? (m.name || '') : (meta ? meta.name || '' : FP.nm(m)), tl = el('h1', 'fp-dm-title' + (!mac && nm.length > 36 ? ' is-l2' : !mac && nm.length > 22 ? ' is-l1' : ''), nm), tbox = null;
            if (mac) {
                // caixa de tamanho fixo: logótipo (encostado ao fundo, centrado) ou, sem ele, o título em texto; nada se mexe quando o logótipo chega
                startLogo(meta);
                tbox = el('div', 'fp-dm-tbox' + (logo.st === 1 ? ' is-logo' : logo.st === 2 ? ' is-text' : ''));
                if (logo.img) tbox.appendChild(logo.img);
                tbox.appendChild(tl); c.appendChild(tbox);
            } else c.appendChild(tl);
            var info = el('div', 'fp-dm-meta'), bits = [];
            if (meta.releaseInfo) bits.push(meta.releaseInfo);
            if (!isSeries && meta.runtime) bits.push(fmtRuntime(meta.runtime));
            if (isSeries && meta.videos) { var ss = {}; meta.videos.forEach(function (v) { if (v.season > 0) ss[v.season] = 1; }); var ns = Object.keys(ss).length; if (ns) bits.push(ns + (ns > 1 ? ' temporadas' : ' temporada')); }
            var genres = metaLinks('Genres'), cast = metaLinks('Cast'), dir = metaLinks('Directors');
            if (genres.length) bits.push(genres.slice(0, 3).map(function (g) { return FP.t(GENRES[g] || g); }).join(', '));
            bits.forEach(function (b) { info.appendChild(el('span', null, b)); });
            if (meta.imdbRating) { var r = el('span', 'fp-d-imdb'); r.appendChild(el('b', null, 'IMDb')); r.appendChild(el('em', null, String(meta.imdbRating))); info.appendChild(r); }
            c.appendChild(info);
            if (epView) c.appendChild(el('div', 'fp-dm-episode', epLabel(epView) + (epView.title ? ' · ' + epView.title : '')));
            // botão principal: o mesmo fluxo da ficha de sempre (abre a janela de fontes; no navegador toca a melhor fonte)
            var play = el('button', 'fp-d-play fp-dm-play'); play.type = 'button'; play.setAttribute('data-fp', 'play');
            var st = lib && lib.state, videoId = id, vobj = null, target = null, label = 'Ver', rem = '', pct = -1, ws = null, plain = '';
            if (!isSeries || epView) {
                videoId = epView ? epView.id : id; vobj = epView;
                ws = !FP.hasNative() && !epView ? loadStreams(id) : null;
                if (resumable(st, isSeries, videoId)) { label = 'Continuar'; rem = '· ' + FP.t('faltam {t}', { t: fmtLeft(st.duration - st.timeOffset) }); pct = Math.min(100, st.timeOffset / st.duration * 100); }
                if (ws && !ws.list.length) plain = ws.done ? 'Nenhuma fonte encontrada' : 'A procurar fontes…';
                if (ws) { play.disabled = !ws.list.length; play.addEventListener('click', function () { if (ws.list.length) pick(S.ordered(ws.list)[0], id); }); }
            } else {
                var eps = seriesEpisodes(meta), t = targetEpisode(eps, lib); target = t.v; videoId = t.v ? t.v.id : id; vobj = t.v;
                if (t.v) { var rs = resumable(st, isSeries, t.v.id); label = rs ? 'Continuar' : 'Ver'; rem = '· ' + epLabel(t.v) + (rs ? ' · ' + FP.t('faltam {t}', { t: fmtLeft(st.duration - st.timeOffset) }) : ''); if (rs) pct = Math.min(100, st.timeOffset / st.duration * 100); }
                play.disabled = !t.v;
            }
            wideVid = videoId;
            if (plain) play.appendChild(document.createTextNode(plain));
            else { play.appendChild(playSvg()); play.appendChild(document.createTextNode(FP.t(label))); if (rem) play.appendChild(el('span', 'fp-dm-rem', rem)); }
            if (pct >= 0 && !plain) { var pb = el('span', 'fp-dm-bar'); pb.setAttribute('aria-hidden', 'true'); pb.style.width = pct.toFixed(1) + '%'; play.appendChild(pb); }
            if (FP.hasNative() || isSeries || epView) play.addEventListener('click', function () { openMain(videoId, vobj, label, isSeries, lib); });
            var qb = qualityBadges(videoId);
            var se = streamsFor[videoId];
            if (qb.length) { var bd = el('div', 'fp-dm-badges'); qb.forEach(function (q) { bd.appendChild(el('span', null, q)); }); c.appendChild(bd); }
            else if (!se || !se.done) c.appendChild(el('div', 'fp-dm-badges is-empty'));   // as fontes ainda chegam: guarda o lugar das etiquetas
            var d = (epView && epView.overview) || ptd || meta.description;
            if (d) {
                var dp = el('p', 'fp-dm-desc' + (expanded ? ' is-open' : ''), d); dp.setAttribute('role', 'button'); dp.tabIndex = 0; dp.setAttribute('aria-expanded', expanded ? 'true' : 'false');
                function toggleDesc() { expanded = !expanded; dp.classList.toggle('is-open', expanded); dp.setAttribute('aria-expanded', expanded ? 'true' : 'false'); }
                dp.addEventListener('click', toggleDesc);
                dp.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); toggleDesc(); } });
                c.appendChild(dp);
            }
            if (cast.length || dir.length) {
                var cr = el('p', 'fp-dm-credits');
                if (cast.length) { cr.appendChild(document.createTextNode(FP.t('Com') + ' ')); cr.appendChild(el('b', null, cast.slice(0, 3).join(', '))); }
                if (cast.length && dir.length) cr.appendChild(document.createTextNode(' · '));
                if (dir.length) { cr.appendChild(document.createTextNode(FP.t('Realização') + ' ')); cr.appendChild(el('b', null, dir.slice(0, 2).join(', '))); }
                c.appendChild(cr);
            }
            c.appendChild(play);
            var acts = el('div', 'fp-d-actions fp-dm-actions'), inLib = FP.store.inLibrary(id);
            acts.appendChild(action(inLib ? 'check' : 'plus', inLib ? FP.t('Em Mais tarde') : FP.t('Mais tarde'), function () { FP.store.setInLibrary(fullMeta(), !FP.store.inLibrary(id)).catch(function () {}); }, inLib, 'later'));
            var yt = trailerId(meta);
            if (yt) acts.appendChild(action('film', FP.t('Trailer'), function () { openTrailer(yt, meta.name); }, false, 'trailer'));
            if (!isSeries || epView) {
                var seen = watchedNow(meta, isSeries, epView);
                acts.appendChild(action(seen ? 'check' : FP.win ? 'eye' : null, FP.t('Visto'), function () {
                    FP.store.setWatched(fullMeta(), epView ? epView.id : null, !seen, meta.videos).catch(function () {});
                }, seen, 'seen'));
            }
            if (!FP.hasNative() || label === 'Continuar') {   // no navegador mantém-se "Escolher fonte"; na app, com «Continuar», «Outra fonte» (o Continuar toca já na fonte de sempre)
                var choose = action('list', FP.hasNative() ? FP.t('Outra fonte') : (isSeries && !epView ? (target ? FP.t('Escolher fonte') + ' · ' + epLabel(target) : FP.t('Escolher fonte')) : FP.t('Escolher fonte')), function () { openSheet(videoId, vobj); }, false, 'choose');
                choose.classList.add('fp-d-choose'); choose.disabled = isSeries && !epView && !target; acts.appendChild(choose);
            }
            c.appendChild(acts);
            scene.appendChild(c);
            // o primeiro ecrã é só a cena (imagem + bloco de informação); as filas começam logo a seguir, fora dele, e um convite no fundo leva à primeira
            var showEps = isSeries && !epView, first = null, firstLabel = '';
            box.appendChild(scene);
            if (mac) {
                // Mac: a página de baixo (sobre a imagem escurecida) tem, por esta ordem, Episódios (séries), Elenco e Semelhantes; o convite diz o que lá está
                var lw = el('div', 'fp-dm-lower'), ppl = phPeople(), hasSim = !!(sim && sim.length);
                if (showEps) {
                    var er = el('section', 'fp-dm-rail is-eps'); er.setAttribute('aria-label', FP.t('Episódios'));
                    var eb = episodes(meta, target, lib, true);
                    if (!eb.querySelector('.fp-d-seasons')) { er.classList.add('no-chips'); er.appendChild(el('h2', 'fp-dm-h', FP.t('Episódios').toUpperCase())); }
                    er.appendChild(eb); lw.appendChild(er);
                }
                if (ppl.length) lw.appendChild(castRail(ppl, ''));
                if (hasSim) lw.appendChild(simRow('is-more'));
                firstLabel = showEps ? FP.t('Episódios') : ppl.length && hasSim ? FP.t('Elenco e semelhantes') : ppl.length ? FP.t('Elenco') : hasSim ? FP.t('Semelhantes') : '';
                if (lw.firstChild) { box.appendChild(lw); first = lw.firstChild; }
                scene.appendChild(cue(first ? firstLabel : ''));
                holder.replaceChildren(box);
                if (titleRO) titleRO.disconnect();
                if (tbox) {
                    fitTitle(tbox);
                    if (w.ResizeObserver) { titleRO = new w.ResizeObserver(function () { if (!dead) fitTitle(tbox); }); titleRO.observe(tbox); }
                    if (document.fonts && document.fonts.status === 'loading') document.fonts.ready.then(function () { if (!dead && tbox.isConnected) fitTitle(tbox); });
                }
                return;
            }
            if (showEps) {
                var rail = el('section', 'fp-dm-rail is-eps'); rail.setAttribute('aria-label', FP.t('Episódios'));
                var ew = episodes(meta, target, lib, true);
                if (!ew.querySelector('.fp-d-seasons')) { rail.classList.add('no-chips'); rail.appendChild(el('h2', 'fp-dm-h', FP.t('Episódios').toUpperCase())); }
                rail.appendChild(ew); box.appendChild(rail); first = rail; firstLabel = FP.t('Episódios');
            } else if (sim && sim.length) { first = simRow('is-sim'); box.appendChild(first); firstLabel = FP.t('Semelhantes'); }
            if (showEps && sim && sim.length) box.appendChild(simRow('is-more'));
            var people = phPeople();
            if (people.length) { var cr2 = castRail(people, showEps ? (sim && sim.length ? ' after-more' : ' after-eps') : (first ? ' after-more' : '')); box.appendChild(cr2); if (!first) { first = cr2; firstLabel = FP.t('Elenco'); } }
            scene.appendChild(cue(first ? firstLabel : ''));   // sem fila (ainda): o convite fica invisível a guardar o lugar, para o bloco não saltar quando as filas chegam
            holder.replaceChildren(box);
        }
        // convite no fundo do primeiro ecrã: texto + seta; clicar (ou Enter/Espaço) desce com scroll suave à primeira fila
        function cue(label) {
            var b = el('button', 'fp-dm-cue' + (label ? '' : ' is-empty')); b.type = 'button'; if (!label) { b.tabIndex = -1; b.setAttribute('aria-hidden', 'true'); label = FP.t('Semelhantes'); } b.setAttribute('data-fp', 'cue'); b.setAttribute('aria-label', FP.t('{l}: descer para ver', { l: label }));
            b.appendChild(el('span', 'fp-dm-cue-t', label));
            var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path');
            sv.setAttribute('viewBox', '0 0 24 24'); sv.setAttribute('class', 'fp-dm-cue-ic'); sv.setAttribute('aria-hidden', 'true');
            pa.setAttribute('d', 'M6 9l6 6 6-6'); pa.setAttribute('fill', 'none'); pa.setAttribute('stroke', 'currentColor'); pa.setAttribute('stroke-width', '2'); pa.setAttribute('stroke-linecap', 'round'); pa.setAttribute('stroke-linejoin', 'round');
            sv.appendChild(pa); b.appendChild(sv);
            b.addEventListener('click', function () {
                var r = holder.querySelector('.fp-dm-rail'); if (!r) return;
                var rm = w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches;
                var top = r.getBoundingClientRect().top + (w.pageYOffset || 0) - Math.max(90, (w.innerHeight - r.offsetHeight) / 2 - 20);
                try { w.scrollTo({ top: Math.max(0, top), behavior: rm ? 'auto' : 'smooth' }); } catch (e) { w.scrollTo(0, Math.max(0, top)); }
            });
            return b;
        }
        function castRail(people, extra) {
            var rail = el('section', 'fp-dm-rail is-cast' + (extra || '')); rail.setAttribute('aria-label', 'Elenco');
            rail.appendChild(el('h2', 'fp-dm-h', 'ELENCO'));
            var row = FP.pontas(el('div', 'fp-dm-row fp-dm-people'));
            people.forEach(function (p) {
                var it = el('button', 'fp-dm-person'); it.type = 'button'; it.setAttribute('data-fp', 'cast'); it.addEventListener('click', function () { FP.searchGo(p.name); }); it.appendChild(personAv(p, 'fp-dp-av fp-dm-av')); it.appendChild(el('span', 'fp-dm-pn', p.name)); if (p.role) it.appendChild(el('span', 'fp-dm-pr', p.role)); row.appendChild(it);
            });
            rail.appendChild(row); return rail;
        }

        // Esc e o botão Voltar da app fecham a janela de fontes (antes o Voltar saía da ficha com a janela aberta)
        function onKey(e) { if (e.key === 'Escape' && sheet && !e.defaultPrevented) { e.preventDefault(); closeSheet(); } }
        document.addEventListener('keydown', onKey);
        var closeFn = FP.closeSheet = function () { if (!sheet) return false; closeSheet(); return true; };
        draw();
        var offLib = FP.on('library', function () { if (!dead) redraw(); });
        function dimNow() { dimQ = 0; if (dead || !dimEl) return; var f = Math.min(1, Math.max(0, (w.pageYOffset || 0) / Math.max(1, (w.innerHeight || 700) * 0.55))); dimEl.style.opacity = f.toFixed(3); }
        function onScroll() { if (mac && !dimQ) dimQ = w.requestAnimationFrame(dimNow); }
        if (mac) w.addEventListener('scroll', onScroll, { passive: true });
        var rzQ = 0;
        function onResize() { if (rzQ || dead) return; rzQ = w.requestAnimationFrame(function () { rzQ = 0; var nw = isWide(); if (!dead && nw !== wide) { wide = nw; draw(); } }); }
        w.addEventListener('resize', onResize);
        // ecrã largo: o bloco de informação está ancorado ao fundo; se as letras ainda estão a chegar, espera por elas (no máximo 700 ms) para o bloco não subir uns pixéis quando entram
        function fontsReady(v) { if (!wide || !document.fonts || document.fonts.status !== 'loading') return v; return Promise.race([document.fonts.ready, new Promise(function (r) { setTimeout(r, 700); })]).then(function () { return v; }); }
        FP.addons.meta(type, id).then(function (m) { if (!dead) startLogo(m); return m; }).then(fontsReady).then(function (m) {
            if (dead) return;
            if (m.type === 'movie' || m.type === 'series') type = m.type;   // a ficha só existia no outro tipo: fontes, Mais tarde e Continuar usam o certo
            metaRaw = m; meta = localized(); redraw();
            // Semelhantes e fotos do elenco: logo que a ficha chega, em tempo livre (nunca antes do primeiro desenho)
            if (w.requestIdleCallback) w.requestIdleCallback(function () { if (!dead) { askSimilar(); askPhotos(); } }, { timeout: 200 }); else setTimeout(function () { if (!dead) { askSimilar(); askPhotos(); } }, 30);
            // as fontes do que vai ser visto começam a chegar já (a janela abre com elas prontas)
            if (m.type === 'movie' || !(m.videos && m.videos.length > 1)) loadStreams(id);
            else { var t = targetEpisode(seriesEpisodes(m), FP.store.item(id)).v; if (t) loadStreams(t.id); }
            if (urlVideo && m.videos) { var v = m.videos.filter(function (x) { return x.id === urlVideo; })[0]; if (v) openSheet(urlVideo, v); }
        }).catch(function () {
            if (dead) return;
            failed = true; redraw();   // como na app atual: o esqueleto fica e aparece a mensagem por baixo
        });
        if (FP.lang() === 'pt') FP.data.ptDesc(id).then(function (d) { ptdDone = true; if (dead) return; if (d) { ptd = d; redraw(); } else if (!wide) redraw(); });
        else FP.data.loc(type, id).then(function (r) { ptdDone = true; if (dead) return; if (r) { locData = r; if (r.description) ptd = r.description; if (metaRaw) meta = localized(); redraw(); } else if (!wide) redraw(); });
        setTimeout(function () { if (!ptdDone && !dead) { ptdDone = true; if (!wide) redraw(); } }, 1200);   // sinopse em português: espera um instante antes de mostrar a original
        FP.data.where(id).then(function (l) { if (dead) return; where = l; whereDone = true; redraw(); }, function () {});
        return {
            el: page,
            destroy: function () { dead = true; hideUndo(); if (mac) w.removeEventListener('scroll', onScroll); if (titleRO) titleRO.disconnect(); if (logo.timer) clearTimeout(logo.timer); if (simH) simH.cancel(); offLib(); w.removeEventListener('resize', onResize); document.documentElement.removeAttribute('data-fp-dw'); document.removeEventListener('keydown', onKey); if (FP.closeSheet === closeFn) FP.closeSheet = null; Object.keys(streamsFor).forEach(function (k) { if (streamsFor[k].cancel) streamsFor[k].cancel(); }); var r = document.getElementById('fp-sheet'); if (r) r.remove(); }
        };
    });
})(window);
