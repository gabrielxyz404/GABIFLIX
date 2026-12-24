// Abrir e retomar um título, o cartão de «Continuar a ver» e o selo das séries. A rota do Início é a de v-inicio.js (FP.inicio).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    function morada(tipo, id, video) {
        return '#/detail/' + encodeURIComponent(tipo) + '/' + encodeURIComponent(id) + (video ? '/' + encodeURIComponent(video) : '');
    }
    FP.openTitle = function (m, origem) {
        if (!m || !m.id || !m.type) return;
        FP.hint = FP.hint || {};
        FP.hint[m.id] = m;
        FP.origin = origem ? { id: m.id, svc: origem } : null;
        FP.router.go(morada(m.type, m.id));
    };

    var pedido = 0;
    FP.resume = function (item) {
        if (!item || !item._id || !item.type) return;
        var id = item._id, meta = { id: id, type: item.type, name: item.name, poster: item.poster };
        var meu = ++pedido, de = w.location.hash;
        function ficha() { FP.openTitle(meta); }
        if (!FP.hasNative()) { ficha(); return; }
        function toca(m, video) {
            FP.store.resumeDirect(m, video, function () {
                FP.hint = FP.hint || {};
                FP.hint[id] = meta;
                FP.origin = null;
                FP.router.go(morada(item.type, id, video));
            });
        }
        if (item.type === 'movie') { toca(meta, id); return; }
        function segue(plano, videos) {
            if (plano.kind === 'NEED_VIDEOS' || plano.kind === 'NONE' || !plano.videoId) { ficha(); return; }
            toca(Object.assign({ videos: videos || [] }, meta), plano.videoId);
        }
        var plano = FP.store.plan(item);
        if (plano.kind !== 'NEED_VIDEOS') { segue(plano, FP.store.videosOf(id)); return; }
        function vale() { return meu === pedido && w.location.hash === de; }
        FP.store.loadVideos(id, item.type).then(function (l) {
            if (vale()) segue(FP.store.plan(item, l), l);
        }, function () { if (vale()) ficha(); });
    };

    // ====================== selo das séries ======================
    var vigia = null, espera = typeof WeakMap === 'function' ? new WeakMap() : null;
    function pedirPerto(caixa, item) {
        if (!w.IntersectionObserver || !espera) { FP.store.wantVideos(item._id, item.type); return; }
        if (!vigia) vigia = new w.IntersectionObserver(function (l) {
            l.forEach(function (e) {
                if (!e.isIntersecting) return;
                var it = espera.get(e.target);
                vigia.unobserve(e.target);
                if (it) FP.store.wantVideos(it._id, it.type);
            });
        }, { rootMargin: '120px' });
        espera.set(caixa, item);
        vigia.unobserve(caixa);   // voltar a observar dá a resposta outra vez (a lista pode ter falhado antes)
        vigia.observe(caixa);
    }
    function seloDe(caixa) {
        return [].filter.call(caixa.children, function (n) { return n.classList.contains('fp-prog'); })[0] || null;
    }
    FP.progressBadge = function (caixa, item) {
        var antigo = seloDe(caixa);
        if (!item || item.type !== 'series') { if (antigo) antigo.remove(); return null; }
        var p = FP.store.progressOf(item);
        if (!p) {
            if (antigo && antigo.getAttribute('data-de') !== item._id) { antigo.remove(); antigo = null; }
            if (!FP.store.videosOf(item._id)) pedirPerto(caixa, item);
            else if (antigo) antigo.remove();
            return null;
        }
        var toda = p.seen >= p.total;
        var texto = toda ? FP.t('Vista') : p.seen + '/' + p.total;
        var rotulo = toda ? FP.t('Temporada {n} vista', { n: p.season }) : FP.t('Temporada {n}: {a} de {b} episódios vistos', { n: p.season, a: p.seen, b: p.total });
        var chave = [item._id, texto, rotulo].join('|');
        if (antigo && antigo._chave === chave) return p;
        var selo = el('span', 'fp-prog' + (toda ? ' is-done' : ''));
        selo.setAttribute('data-fp', 'prog'); selo.setAttribute('data-de', item._id);
        selo.setAttribute('role', 'img'); selo.setAttribute('aria-label', rotulo);
        var anel = el('i'); anel.style.setProperty('--p', Math.round(p.seen * 100 / p.total));
        selo.appendChild(anel); selo.appendChild(el('span', null, texto));
        selo._chave = chave;
        if (antigo) caixa.replaceChild(selo, antigo); else caixa.appendChild(selo);
        return p;
    };

    // ====================== cartão «Continuar a ver» ======================
    function escreve(n, texto) { if (n.textContent !== texto) n.textContent = texto; n.hidden = !texto; }
    FP.continueUpdate = function (botao, item) {
        botao._it = item;
        botao.setAttribute('data-id', item._id); botao.setAttribute('data-type', item.type);
        var k = FP.store.card(item), nome = FP.nm({ id: item._id, name: item.name }) || item.name || '';
        var src = FP.backdrop(item._id, 'small') || item.poster || '';
        if (botao._src !== src) {
            botao._src = src;
            var velha = botao.querySelector('img');
            if (velha) velha.remove();
            if (src) botao.insertBefore(FP.img(src, false), botao.firstChild);
        }
        var p = botao._partes;
        escreve(p.nome, nome); escreve(p.sub, k.line2 || ''); escreve(p.selo, k.badge || '');
        p.barra.hidden = !(k.pct >= 0);
        p.cheio.style.width = k.pct >= 0 ? Math.max(3, k.pct) + '%' : '0';
        botao.setAttribute('aria-label', [nome, k.line2, k.badge].filter(Boolean).join(', '));
        FP.progressBadge(botao, item);
        return botao;
    };
    FP.continueCard = function (item) {
        var b = el('button', 'fp-nv-wide'); b.type = 'button'; b.setAttribute('data-fp', 'continue');
        var txt = el('span', 'fp-nv-wide-txt'), p = b._partes = {
            nome: el('span', 'fp-nv-wide-name'), sub: el('span', 'fp-nv-wide-sub'), selo: el('span', 'fp-nv-wide-badge'),
            barra: el('span', 'fp-nv-bar'), cheio: el('i')
        };
        txt.appendChild(p.nome); txt.appendChild(p.sub); txt.appendChild(p.selo);
        p.barra.appendChild(p.cheio);
        b.appendChild(txt); b.appendChild(p.barra);
        var longa = false;
        b.addEventListener('pointerdown', function () { longa = false; });
        b.addEventListener('keydown', function () { longa = false; });
        b.addEventListener('click', function () { if (longa) { longa = false; return; } FP.resume(b._it); });
        if (FP.longPress) FP.longPress(b, function () { longa = true; FP.continueMenu(b._it, b); });
        return FP.continueUpdate(b, item);
    };

    FP.router.add('', function () { return FP.inicio(); });
})(window);
