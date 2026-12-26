// Início: a das apps está em v-inicio.js; aqui ficam abrir um título, retomar (Continuar a ver), o cartão de Continuar a ver e a Início do navegador.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var abriu = 0;
    FP.openTitle = function (m, svc) {
        if (!m || !m.id || !m.type) return;
        if (Date.now() - abriu < 500 && /^#\/detail\//.test(location.hash)) return;   // duas capas tocadas quase ao mesmo tempo abriam duas fichas, e era preciso voltar duas vezes
        abriu = Date.now();
        FP.hint = FP.hint || {}; FP.hint[m.id] = m;
        FP.origin = svc ? { id: m.id, svc: String(svc) } : null;   // de que serviço se veio (a ficha larga usa-o no rótulo e no brilho)
        FP.router.go('#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id));
    };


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
            S.resumeDirect(meta, it._id, function () { openEpisodeSources(meta, it._id); });   // a mesma fonte no minuto onde parou; sem fonte igual, a janela de fontes
            return;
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
        S.resumeDirect(meta, vid, function () { openEpisodeSources(meta, vid); });
    }

    // selo das séries nas capas (Mais tarde e Continuar a ver): anel + «4/10», ou «Vista» com a temporada toda vista. Fica por cima da capa: nada muda de sítio quando chega
    var seenIO = 'IntersectionObserver' in window ? new IntersectionObserver(function (es) {
        es.forEach(function (e) { if (e.isIntersecting) { seenIO.unobserve(e.target); if (e.target._progId) FP.store.wantVideos(e.target._progId); } });
    }, { rootMargin: '120px' }) : null;
    // põe (ou tira) o selo em «box»; devolve o progresso, para quem também mostra a temporada por baixo do nome
    FP.progressBadge = function (box, it) {
        var old = box.querySelector(':scope > .fp-prog'), p = it.type === 'series' ? FP.store.progressOf(it) : null;
        if (it.type === 'series' && !p && !FP.store.videosOf(it._id)) {
            if (old && box._progId === it._id) return null;   // a lista saiu da memória: o selo que está fica, e volta a pedir-se quando a capa se vir
            box._progId = it._id; if (seenIO) seenIO.observe(box); else FP.store.wantVideos(it._id);
        }
        if (!p) { if (old && box._progId !== it._id) old.remove(); return null; }
        box._progId = it._id;
        var all = p.seen >= p.total, label = all ? FP.t('Vista') : p.seen + '/' + p.total, sig = it._id + '|' + label;
        if (old && old._sig === sig) return p;
        var b = el('span', 'fp-prog' + (all ? ' is-done' : '')), ic = el('i'); b._sig = sig; b.setAttribute('data-fp', 'prog');
        b.setAttribute('aria-label', all ? FP.t('Temporada {n} vista', { n: p.season }) : FP.t('Temporada {n}: {a} de {b} episódios vistos', { n: p.season, a: p.seen, b: p.total }));
        if (!all) ic.style.setProperty('--p', Math.round(p.seen * 100 / p.total) + '%');
        b.appendChild(ic); b.appendChild(el('span', null, label));
        if (old) old.replaceWith(b); else box.appendChild(b);
        return p;
    };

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
        b.setAttribute('aria-label', [FP.nm({ id: it._id, name: it.name }) || FP.t('Título'), k.line2, k.badge].filter(Boolean).join(', '));
        if (it.type) b.setAttribute('data-type', it.type); else b.removeAttribute('data-type');
        setText(b.querySelector('.fp-nv-wide-name'), FP.nm({ id: it._id, name: it.name }));
        setText(b.querySelector('.fp-nv-wide-sub'), k.line2);
        setText(b.querySelector('.fp-nv-wide-badge'), k.badge);
        var bar = b.querySelector('.fp-nv-bar'); bar.hidden = k.pct < 0;
        bar.querySelector('i').style.width = Math.max(3, k.pct).toFixed(1) + '%';
        FP.progressBadge(b, it);
    }

    // navegador: a Início de sempre, com um cartão por serviço (o CineTime em largura total)
    var WEB = { netflix: ['#e50914'], disney: ['#3aa3ff'], prime: ['#1ba8e0'], hbo: ['#a36bff'], appletv: ['#f5f5f7'], paramount: ['#2f7dff'], globoplay: ['#c8d23a', ['#f5c518', '#3ecf6b']], clarovideo: ['#ff2a2a'], cinemateca: ['#e9c46a'] };
    function webHome() {
        var page = el('main', 'fp-svcpage fp-homeweb'), grid = el('div', 'fp-grid');
        FP.homeServices.visible().forEach(function (s) {
            var w = WEB[s.id], color = w[0], g = w[1], wide = s.id === 'cinemateca';
            var b = el('button', 'fp-card' + (wide ? ' is-wide' : '')); b.type = 'button'; b.setAttribute('data-service', s.id);
            b.style.setProperty('--gf-brand', color);
            if (g) b.style.setProperty('--gf-grad', 'linear-gradient(90deg, ' + g.join(', ') + ')');
            b.style.setProperty('--gf-tint1', g ? g[0] : color); b.style.setProperty('--gf-tint2', g ? g[1] : color);
            b.appendChild(el('span', 'fp-card-name' + (g ? ' fp-grad-text' : ''), s.name));
            b.appendChild(el('span', 'fp-card-hint', wide ? FP.t('Cinema, clássicos e o que não está nos streamings') : FP.t('Ver catálogo')));
            b.addEventListener('pointerdown', function () { FP.data.home(s.id).catch(function () {}); }, { passive: true });
            b.addEventListener('click', function () { FP.router.go('#/servico/' + s.id); });
            grid.appendChild(b);
        });
        page.appendChild(grid);
        return { el: page };
    }

    // Início das apps (telemóvel e Mac): o desenho novo está em v-inicio.js; aqui ficam o cartão de Continuar a ver e o retomar, que ele usa
    FP.continueCard = continueCard; FP.continueUpdate = updateContinue;
    FP.router.add('', function () { return FP.app ? FP.inicio() : webHome(); });
})(window);
