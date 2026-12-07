// Início: destaque (recomendações dos serviços), serviços e Continuar a ver. Phone: serviços no topo; Mac: destaque primeiro.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, gridIndex = 0, ART = { netflix: 'NA', hbo: 'NA', appletv: 'NA', clarovideo: 'NA' };

    FP.openTitle = function (m, svc) {
        if (!m || !m.id || !m.type) return;
        FP.hint = FP.hint || {}; FP.hint[m.id] = m;
        FP.origin = svc ? { id: m.id, svc: String(svc) } : null;   // de que serviço se veio (a ficha larga usa-o no rótulo e no brilho)
        FP.router.go('#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id));
    };

    function greeting() { var h = new Date().getHours(); return h >= 5 && h < 12 ? 'Bom dia' : (h >= 12 && h < 20 ? 'Boa tarde' : 'Boa noite'); }

    // Retomar, como na Netflix: o filme toca no minuto onde parou; a série vai direto ao episódio certo (FP.store.plan): a meio de um episódio abre o player no
    // minuto onde parou com a fonte guardada; um episódio por começar toca do início com a fonte «igual» à do episódio anterior (mesmo addon, qualidade e
    // grupo: FP.continuar.matchNext); sem fonte igual abre logo a janela de fontes desse episódio, não a ficha. Sem player nativo (navegador) abre a ficha.
    FP.resume = resume;
    function openEpisodeSources(meta, vid) {
        FP.hint = FP.hint || {}; FP.hint[meta.id] = meta; FP.origin = null;
        FP.router.go('#/detail/' + encodeURIComponent(meta.type) + '/' + encodeURIComponent(meta.id) + '/' + encodeURIComponent(vid));
    }
    var resuming = 0;
    function resume(it) {
        var meta = { id: it._id, type: it.type, name: it.name, poster: it.poster };
        if (!FP.hasNative()) { FP.openTitle(meta); return; }
        var S = FP.store;
        if (it.type === 'movie') {
            var src = S.savedSource(it._id);
            if (src && FP.player.play(meta, it._id, src)) return;
            openEpisodeSources(meta, it._id); return;   // a janela de fontes do filme
        }
        var p = S.plan(it);
        if (p.kind === 'NEED_VIDEOS') {
            var my = ++resuming;
            S.loadVideos(it._id, it.type).then(function () { if (my !== resuming) return; var q = S.plan(it); if (q.kind === 'NEED_VIDEOS') FP.openTitle(meta); else go(it, meta, q); });
            return;
        }
        go(it, meta, p);
    }
    function go(it, meta, p) {
        var S = FP.store, vid = p.videoId;
        if (p.kind === 'NONE' || !vid) { FP.openTitle(meta); return; }
        var videos = S.videosOf(it._id);
        if (videos) meta.videos = videos;
        var saved = S.savedSource(vid);
        if (saved && FP.player.play(meta, vid, saved)) return;
        var ref = S.latestSourceOfSeries(it._id, vid);
        if (!ref) { openEpisodeSources(meta, vid); return; }
        // a fonte «igual»: o addon da fonte de antes responde de uma vez; chegou uma igual já é a melhor, senão espera pelos outros
        var C = FP.continuar, cur = C.srcOf(ref.addon && ref.addon.name, ref.name, ref.description, ref.url, ref.behaviorHints && ref.behaviorHints.filename, ref.behaviorHints && ref.behaviorHints.videoSize);
        var done = false, last = [], cancel = null, timer = 0;
        function finish() {
            if (done) return; done = true; clearTimeout(timer); if (cancel) cancel();
            var m = pickSame(last);
            if (m && FP.player.play(meta, vid, m.stream)) return;
            openEpisodeSources(meta, vid);
        }
        function pickSame(list) {
            var cands = list.filter(function (s) { return s.url && /^https?:/.test(s.url); }).map(function (s) {
                var c = C.srcOf(s.addon && s.addon.name, s.name, s.description, s.url, s.behaviorHints && s.behaviorHints.filename, s.behaviorHints && s.behaviorHints.videoSize); c.stream = s; return c;
            });
            return C.matchNext(cur, cands);
        }
        S.addonsNow().then(function (addons) {
            if (done) return;
            cancel = FP.addons.streams(addons, it.type, vid, function (list, end) { if (done) return; last = list; if (pickSame(list) || end) finish(); });
            timer = setTimeout(finish, 8000);
        }, function () { finish(); });
    }

    // O cartão guarda o item atual em b._it (a biblioteca troca os objetos a cada atualização): quem reaproveita o cartão só o põe em dia
    function continueCard(it) {
        var b = el('button', 'fp-nv-wide'); b.type = 'button'; b.setAttribute('data-fp', 'continue'); b.setAttribute('data-id', it._id);
        b.appendChild(FP.img(FP.backdrop(it._id, 'small') || it.poster, false));
        var txt = el('span', 'fp-nv-wide-txt'); txt.appendChild(el('span', 'fp-nv-wide-name')); txt.appendChild(el('span', 'fp-nv-wide-sub')); txt.appendChild(el('span', 'fp-nv-wide-badge')); b.appendChild(txt);
        var bar = el('span', 'fp-nv-bar'), fill = el('i'); bar.appendChild(fill); b.appendChild(bar);
        var pressed = false;
        FP.longPress(b, function () { pressed = true; FP.continueMenu(b._it, b); });
        b.addEventListener('click', function (e) { if (pressed) { pressed = false; e.preventDefault(); return; } resume(b._it); });
        updateContinue(b, it);
        return b;
    }
    function setText(n, t) { if (n.textContent !== t) n.textContent = t; n.hidden = !t; }
    function updateContinue(b, it) {
        b._it = it;
        var k = FP.store.card(it);
        b.setAttribute('aria-label', [it.name || 'Título', k.line2, k.badge].filter(Boolean).join(', '));
        if (it.type) b.setAttribute('data-type', it.type); else b.removeAttribute('data-type');
        setText(b.querySelector('.fp-nv-wide-name'), it.name || '');
        setText(b.querySelector('.fp-nv-wide-sub'), k.line2);
        setText(b.querySelector('.fp-nv-wide-badge'), k.badge);
        var bar = b.querySelector('.fp-nv-bar'); bar.hidden = k.pct < 0;
        bar.querySelector('i').style.width = Math.max(3, k.pct).toFixed(1) + '%';
    }

    function hero(page, mac, onFirst) {
        var box = el('section', 'fp-nv-hero is-loading'); box.setAttribute('aria-label', 'Destaque');
        var N = FP.SERVICES.length, idx = -1, timer = 0, busy = 0, first = true;
        var slides = FP.SERVICES.map(function (s) { return { s: s, p: null, meta: null }; });
        var slide = el('div', 'fp-nv-slide'); box.appendChild(slide);
        var bar = el('div', 'fp-nv-pager'), pts = [];
        function arrow(dir, label, d) {
            var b = el('button', 'fp-nv-arrow'); b.type = 'button'; b.setAttribute('aria-label', label); b.appendChild(FP.svg(d, 18)); b.addEventListener('click', function () { go(idx + dir, dir, true); }); return b;
        }
        if (mac) bar.appendChild(arrow(-1, 'Destaque anterior', 'M15 5l-7 7 7 7'));
        slides.forEach(function (sl, i) {
            var d = el('button', 'fp-nv-pg'); d.type = 'button'; d.setAttribute('aria-label', 'Destaque ' + (i + 1) + ': ' + sl.s.name);
            d.addEventListener('click', function () { go(i, i >= idx ? 1 : -1, true); }); pts.push(d); bar.appendChild(d);
        });
        if (mac) bar.appendChild(arrow(1, 'Destaque seguinte', 'M9 5l7 7-7 7'));
        box.appendChild(bar);
        function src(m) { return !mac && m.poster ? FP.bigPoster(m.poster) : (m.background || FP.backdrop(m.id)); }
        function load(i) {
            var sl = slides[i];
            if (!sl.p) sl.p = FP.data.trend(sl.s.id).then(function (m) { sl.meta = m; if (m) { var im = new Image(); im.decoding = 'async'; im.src = src(m); } return m; });
            return sl.p;
        }
        function show(i) {
            var sl = slides[i], m = sl.meta, old = slide.querySelector('.fp-nv-img');
            var frag = document.createDocumentFragment();
            var tall = !mac && m.poster ? FP.bigPoster(m.poster) : '';
            var wide = m.background || FP.backdrop(m.id);
            var fr = el('div', 'fp-nv-img' + (tall ? ' is-tall' : '')); fr.appendChild(FP.img(tall || wide, true, tall ? wide : '')); frag.appendChild(fr);
            var copy = el('div', 'fp-nv-copy');
            var tagTxt = 'EM ALTA ' + (ART[sl.s.id] || 'NO') + ' ' + sl.s.name.toUpperCase();
            var tag = el('span', 'fp-nv-tag', tagTxt); tag.style.color = sl.s.fg; copy.appendChild(tag);
            FP.logos.when(sl.s.id, function (lg) {   // «EM ALTA NO» + logótipo do serviço (sem logótipo fica o texto de sempre)
                if (!lg) return;
                tag.textContent = ''; tag.classList.add('has-logo');
                tag.appendChild(el('span', null, 'EM ALTA ' + (ART[sl.s.id] || 'NO')));
                var li = FP.logos.img(lg, function () { tag.textContent = tagTxt; tag.classList.remove('has-logo'); }); tag.appendChild(li);
                tag.appendChild(el('span', 'fp-lg-sr', sl.s.name));
            });
            copy.appendChild(el('h2', 'fp-nv-title', m.name || ''));
            var act = el('div', 'fp-nv-actions');
            var main = el('button', 'fp-nv-btn is-main'); main.type = 'button'; main.setAttribute('data-fp', 'hero-play'); main.appendChild(FP.svg(FP.ICON.play, 16, true)); main.appendChild(document.createTextNode('Ver'));
            main.addEventListener('click', function () { FP.openTitle(m, sl.s.id); });
            var more = el('button', 'fp-nv-btn' + (mac ? '' : ' is-round')); more.type = 'button';
            if (mac) more.textContent = 'Detalhes'; else { more.setAttribute('aria-label', 'Detalhes'); more.appendChild(FP.svg(FP.ICON.info, 20)); }
            more.addEventListener('click', function () { FP.openTitle(m, sl.s.id); });
            act.appendChild(main); act.appendChild(more); copy.appendChild(act); frag.appendChild(copy);
            slide.replaceChildren(frag);
            if (old) {   // a imagem anterior fica por baixo até a nova chegar (sem piscar para o fundo)
                old.classList.add('is-old'); slide.insertBefore(old, slide.firstChild);
                var img = slide.querySelector('.fp-nv-img:not(.is-old) img'), rm = function () { if (old.parentNode) old.remove(); };
                if (img) { img.addEventListener('load', function () { setTimeout(rm, 250); }); img.addEventListener('error', rm); }
                setTimeout(rm, 2500);
            }
            for (var k = 0; k < pts.length; k++) pts[k].classList.toggle('is-on', k === i);
            if (first) { first = false; if (onFirst) onFirst(); }
        }
        function go(i, dir, user) {
            var tries = 0, my = ++busy;
            if (user) restart();
            (function next(j) {
                j = (j + N) % N;
                load(j).then(function (m) {
                    if (my !== busy) return;
                    if (!m) { if (++tries < N) next(j + (dir || 1)); else { box.classList.remove('is-loading'); box.classList.add('is-empty'); slide.replaceChildren(emptyHero()); } return; }
                    idx = j; box.classList.remove('is-loading'); show(j); load((j + (dir || 1) + N) % N);
                });
            })(i);
        }
        function emptyHero() { var c = el('div', 'fp-nv-copy'); c.appendChild(el('span', 'fp-nv-tag', 'FRAMEPLAY')); c.appendChild(el('h2', 'fp-nv-title', 'Escolhe um serviço')); return c; }
        function restart() {
            clearInterval(timer);
            timer = setInterval(function () {
                if (!box.isConnected) { clearInterval(timer); return; }
                if (document.hidden || box.matches(':hover') || box.matches(':active') || box.contains(document.activeElement)) return;
                go(idx + 1, 1, false);
            }, 8000);
        }
        // deslizar com o dedo: para o lado muda de destaque; para cima/baixo continua a rolar a página
        var sx = 0, sy = 0, down = false, swiped = 0;
        box.addEventListener('pointerdown', function (e) { if (e.pointerType === 'mouse') return; down = true; sx = e.clientX; sy = e.clientY; }, { passive: true });
        box.addEventListener('pointerup', function (e) {
            if (!down) return; down = false;
            var dx = e.clientX - sx, dy = e.clientY - sy;
            if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy) * 1.2) { swiped = Date.now(); go(idx + (dx < 0 ? 1 : -1), dx < 0 ? 1 : -1, true); }
        }, { passive: true });
        box.addEventListener('pointercancel', function () { down = false; }, { passive: true });
        box.addEventListener('click', function (e) { if (Date.now() - swiped < 400) { e.preventDefault(); e.stopPropagation(); } }, true);
        go(0, 1, false); restart();
        box._stop = function () { clearInterval(timer); busy++; };
        return box;
    }

    // navegador: a Início de sempre, com um cartão por serviço (o CineTime em largura total)
    var WEB = { netflix: ['#e50914'], disney: ['#3aa3ff'], prime: ['#1ba8e0'], hbo: ['#a36bff'], appletv: ['#f5f5f7'], paramount: ['#2f7dff'], globoplay: ['#c8d23a', ['#f5c518', '#3ecf6b']], clarovideo: ['#ff2a2a'], cinemateca: ['#e9c46a'] };
    function webHome() {
        var page = el('main', 'fp-svcpage fp-homeweb'), grid = el('div', 'fp-grid');
        FP.SERVICES.forEach(function (s) {
            var w = WEB[s.id], color = w[0], g = w[1], wide = s.id === 'cinemateca';
            var b = el('button', 'fp-card' + (wide ? ' is-wide' : '')); b.type = 'button'; b.setAttribute('data-service', s.id);
            b.style.setProperty('--gf-brand', color);
            if (g) b.style.setProperty('--gf-grad', 'linear-gradient(90deg, ' + g.join(', ') + ')');
            b.style.setProperty('--gf-tint1', g ? g[0] : color); b.style.setProperty('--gf-tint2', g ? g[1] : color);
            b.appendChild(el('span', 'fp-card-name' + (g ? ' fp-grad-text' : ''), s.name));
            b.appendChild(el('span', 'fp-card-hint', wide ? 'Cinema, clássicos e o que não está nos streamings' : 'Ver catálogo'));
            b.addEventListener('pointerdown', function () { FP.data.home(s.id).catch(function () {}); }, { passive: true });
            b.addEventListener('click', function () { FP.router.go('#/servico/' + s.id); });
            grid.appendChild(b);
        });
        page.appendChild(grid);
        return { el: page };
    }

    FP.router.add('', function () {
        if (!FP.app) return webHome();
        var mac = !FP.phone();
        var page = el('main', 'fp-nova ' + (mac ? 'fp-nova-mac' : 'fp-nova-phone') + ' fp-v2');
        var svcs = [], svcBox = el('div', 'fp-nv-svcs');
        FP.SERVICES.forEach(function (s, i) {
            var b = el('button', 'fp-nv-svc'); b.type = 'button'; b.setAttribute('data-service', s.id); b.setAttribute('aria-label', s.name);
            b.style.setProperty('--nv-fg', s.fg); b.style.setProperty('--nv-bg', s.bg);
            b.style.setProperty('--nv-b', s.color);
            // logótipo do serviço (privado/servicos); sem ele, o nome (Mac) ou a letra (telemóvel) de sempre
            if (mac) FP.logos.put(b, s.id, function () { b.textContent = s.name; });
            else { var dot = el('span', 'fp-nv-dot'); FP.logos.put(dot, s.id, function () { dot.textContent = s.name.charAt(0); }); b.appendChild(dot); b.appendChild(el('span', 'fp-nv-svc-name', s.short)); }
            b.addEventListener('pointerdown', function () { FP.data.home(s.id).catch(function () {}); }, { passive: true });   // o catálogo já vai a caminho
            b.addEventListener('click', function () { gridIndex = i; FP.router.go('#/servico/' + s.id); });
            b.addEventListener('focus', function () { gridIndex = i; });
            svcs.push(b); svcBox.appendChild(b);
        });
        var svcSec = el('section', 'fp-nv-sec'); svcSec.setAttribute('aria-label', 'Serviços');
        if (mac) svcSec.appendChild(el('h3', 'fp-nv-h', 'Os teus serviços'));
        svcSec.appendChild(svcBox);
        var cwSec = el('section', 'fp-nv-sec fp-nv-cw'); cwSec.hidden = true;
        var cwBox = el('div', 'fp-nv-row'); cwSec.appendChild(el('h3', 'fp-nv-h', 'Continuar a ver')); cwSec.appendChild(cwBox);
        // a fila só muda o que mudou: os cartões que já lá estão ficam (a imagem não volta a esmaecer, o dedo e o foco não se perdem), só a barra e a ordem se põem em dia
        var cwNodes = {};
        function paintContinue() {
            var list = FP.store.continueItems().slice(0, 12), want = {};
            list.forEach(function (it) { want[it._id] = 1; });
            Object.keys(cwNodes).forEach(function (id) { if (!want[id]) { cwNodes[id].remove(); delete cwNodes[id]; } });
            var ref = cwBox.firstChild;
            list.forEach(function (it) {
                var n = cwNodes[it._id];
                if (n) updateContinue(n, it); else n = cwNodes[it._id] = continueCard(it);
                if (n === ref) ref = ref.nextSibling; else cwBox.insertBefore(n, ref);
            });
            cwSec.hidden = !list.length; page.classList.toggle('has-cw', !!list.length);
        }
        paintContinue();
        var heroEl = hero(page, mac, function () { if (mac) focusStart(); });
        if (mac) { var head = el('header', 'fp-nv-head'); head.appendChild(el('h1', 'fp-nv-greet', greeting())); page.appendChild(head); page.appendChild(heroEl); page.appendChild(svcSec); }
        else { page.appendChild(svcSec); page.appendChild(heroEl); }
        page.appendChild(cwSec);
        var off = FP.on('library', paintContinue);
        requestAnimationFrame(function () { if (!mac) { var c = svcs[gridIndex]; if (gridIndex > 1 && c) svcBox.scrollLeft = Math.max(0, c.offsetLeft - 40); } else focusStart(); });
        // Mac: nenhum mosaico recebe foco sozinho (o primeiro ficava aumentado sem o rato lá); a primeira seta dá o foco ao serviço (ver keys)
        function focusStart() {}
        // o mosaico só cresce com o foco do teclado enquanto a última interação foi do teclado (Tab ou setas); qualquer movimento ou clique do rato tira o aumento
        function kbdOn(e) { if (e.key === 'Tab' || e.key.indexOf('Arrow') === 0) page.classList.add('is-kbd'); }
        function kbdOff(e) { if (e.pointerType === 'touch') return; if (page.classList.contains('is-kbd')) page.classList.remove('is-kbd'); }
        if (mac) { document.addEventListener('keydown', kbdOn, true); document.addEventListener('pointermove', kbdOff, true); document.addEventListener('pointerdown', kbdOff, true); }
        // Mac: ← → ↑ ↓ andam pelo destaque, pelos serviços e pelas capas; Enter abre
        function keys(e) {
            if (!page.isConnected || e.metaKey || e.ctrlKey || e.altKey || e.shiftKey || !mac) return;
            var t = e.target; if (t && (t.tagName === 'INPUT' || t.isContentEditable)) return;
            if (e.key.indexOf('Arrow') !== 0) return;
            var rs = [[].slice.call(page.querySelectorAll('.fp-nv-hero .fp-nv-btn:not(:disabled)')), svcs, [].slice.call(page.querySelectorAll('.fp-nv-cw .fp-nv-wide'))].filter(function (r) { return r.length; });
            var ae = document.activeElement, r = -1, i = -1, k;
            for (k = 0; k < rs.length; k++) { i = rs[k].indexOf(ae); if (i >= 0) { r = k; break; } }
            if (r < 0) { e.preventDefault(); var h = rs[1] || rs[0]; if (h) h[Math.max(0, Math.min(h.length - 1, gridIndex))].focus(); return; }
            var to = null;
            if (e.key === 'ArrowRight') to = rs[r][Math.min(rs[r].length - 1, i + 1)];
            else if (e.key === 'ArrowLeft') to = rs[r][Math.max(0, i - 1)];
            else if (e.key === 'ArrowDown' && r + 1 < rs.length) to = rs[r + 1][Math.min(rs[r + 1].length - 1, r === 0 ? gridIndex : i)];
            else if (e.key === 'ArrowUp' && r > 0) to = rs[r - 1][Math.min(rs[r - 1].length - 1, r === 1 ? 0 : i)];
            e.preventDefault(); if (to) { try { to.focus(); to.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch (er) {} }
        }
        document.addEventListener('keydown', keys, true);
        return { el: page, destroy: function () { off(); heroEl._stop(); document.removeEventListener('keydown', keys, true); document.removeEventListener('keydown', kbdOn, true); document.removeEventListener('pointermove', kbdOff, true); document.removeEventListener('pointerdown', kbdOff, true); } };
    });
})(window);
