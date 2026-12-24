// Arranque. É o último script: liga o armazenamento, o «Voltar» das apps, a antecipação, o menu de botão direito no Mac e as rotas.
(function (w) {
    'use strict';
    var FP = w.FP, doc = w.document, el = FP.el;

    // ====================== arranque dos dados ======================
    if (FP.store) FP.store.start();
    if (FP.api && FP.api.signedIn() && FP.profiles && FP.profiles.id()) {
        var carga = FP.profiles.load();
        if (carga && carga.catch) carga.catch(function () {});
    }
    FP.on('profile-gone', function () { FP.router.go('#/perfis'); });
    FP.on('signedout', function () { FP.router.go('#/login'); });

    // ====================== pontes com as apps ======================
    // Voltar do Android; Esc e ⌘[ no Mac. Devolve true se tratou, 'none' se não há nada a fechar (a app decide)
    w.gfBack = function () {
        if (FP.closeMenu && FP.closeMenu()) return true;
        // com a pergunta do «em uso» aberta, o Escape abaixo fecha só a pergunta e a janela de fontes fica
        if (!doc.querySelector('.fv-pergunta') && FP.closeSheet && FP.closeSheet()) return true;
        var tecla = new w.KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', bubbles: true, cancelable: true });
        doc.dispatchEvent(tecla);
        if (tecla.defaultPrevented) return true;
        if (FP.app !== 'mac') return 'none';
        var h = w.location.hash;
        if (h && h !== '#' && h !== '#/') FP.router.back();
        return true;
    };
    w.gfMacReady = function () {
        var v = doc.getElementById('view');
        return !!(v && v.firstChild && !(doc.fonts && doc.fonts.status === 'loading'));
    };
    w.gfMacFullscreen = function (sim) {
        if (sim) doc.documentElement.setAttribute('data-fp-fs', '');
        else doc.documentElement.removeAttribute('data-fp-fs');
    };
    w.gfUpdateApp = function () { if (FP.update) FP.update(); };

    // ====================== antecipar a ficha ======================
    var alvo = null, relogio = 0;
    function tituloDe(n) {
        var c = n && n.closest && n.closest('[data-id][data-type], a[href*="#/detail/"]');
        if (!c) return null;
        if (c.hasAttribute('data-id') && c.hasAttribute('data-type')) return { no: c, tipo: c.getAttribute('data-type'), id: c.getAttribute('data-id') };
        var m = /#\/detail\/([^/?]+)\/([^/?]+)/.exec(c.getAttribute('href') || '');
        if (!m) return null;
        try { return { no: c, tipo: decodeURIComponent(m[1]), id: decodeURIComponent(m[2]) }; } catch (e) { return null; }
    }
    function cancelar() { clearTimeout(relogio); relogio = 0; alvo = null; }
    function antecipar(e, espera) {
        var t = tituloDe(e.target);
        if (!t) return;
        var poupa = w.navigator.connection && w.navigator.connection.saveData;
        if (poupa) return;
        cancelar();
        alvo = t.no;
        relogio = setTimeout(function () { relogio = 0; if (FP.addons) FP.addons.prefetch(t.tipo, t.id); }, espera);
    }
    doc.addEventListener('pointerover', function (e) {
        if (e.pointerType !== 'mouse') return;
        var t = tituloDe(e.target);
        if (t && t.no !== alvo) antecipar(e, 140);
    }, true);
    doc.addEventListener('pointerdown', function (e) { antecipar(e, e.pointerType === 'mouse' ? 0 : 60); }, true);
    doc.addEventListener('focusin', function (e) { antecipar(e, 140); }, true);
    doc.addEventListener('pointerout', function (e) { if (alvo && !(e.relatedTarget && alvo.contains(e.relatedTarget))) cancelar(); }, true);
    doc.addEventListener('pointercancel', cancelar, true);
    doc.addEventListener('pointerup', function (e) { if (e.pointerType === 'mouse') cancelar(); }, true);

    // ====================== Mac: clique direito numa capa ======================
    var menu = null;
    function fecharCtx(devolver) {
        if (!menu) return false;
        var m = menu; menu = null;
        doc.removeEventListener('keydown', m.tecla, true);
        doc.removeEventListener('pointerdown', m.fora, true);
        w.removeEventListener('hashchange', m.sair);
        w.removeEventListener('scroll', m.sair);
        w.removeEventListener('resize', m.sair);
        m.no.remove();
        if (devolver && m.antes && m.antes.isConnected) m.antes.focus({ preventScroll: true });
        return true;
    }
    function abrirCtx(cartao, t, x, y) {
        fecharCtx(false);
        var img = cartao.querySelector('img');
        var meta = { id: t.id, type: t.tipo, name: cartao.getAttribute('aria-label') || '', poster: (img && img.getAttribute('src')) || '' };
        var no = el('div', 'fp-ctx'); no.setAttribute('role', 'menu'); no.setAttribute('aria-label', meta.name); no.setAttribute('data-fp', 'ctx');
        function opcao(texto, dfp, accao) {
            var b = el('button', 'fp-ctx-i', texto); b.type = 'button'; b.setAttribute('role', 'menuitem'); b.setAttribute('data-fp', dfp); b.tabIndex = -1;
            b.addEventListener('click', function () {
                fecharCtx(true);
                var p = accao();
                if (p && p.catch) p.catch(function () {});
            });
            no.appendChild(b);
        }
        var guardado = FP.store.inLibrary(t.id);
        opcao(FP.t('Ver'), 'ctx-ver', function () { FP.openTitle(meta); });
        opcao(guardado ? FP.t('Tirar de Mais tarde') : FP.t('Mais tarde'), 'ctx-later', function () { return FP.store.setInLibrary(meta, !guardado); });
        opcao(FP.t('Marcar como visto'), 'ctx-seen', function () { return FP.store.setWatched(meta, null, true); });
        var m = menu = { no: no, antes: doc.activeElement };
        m.fora = function (e) { if (!no.contains(e.target)) fecharCtx(false); };
        m.sair = function () { fecharCtx(false); };
        m.tecla = function (e) {
            if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); fecharCtx(true); return; }
            if (e.key === 'Tab') { e.preventDefault(); fecharCtx(true); return; }
            var passo = e.key === 'ArrowDown' ? 1 : e.key === 'ArrowUp' ? -1 : 0;
            if (!passo) return;
            e.preventDefault(); e.stopPropagation();
            var l = no.children, i = [].indexOf.call(l, doc.activeElement);
            l[(i + passo + l.length) % l.length].focus();
        };
        doc.body.appendChild(no);
        var escala = FP.scale || 1, larg = w.innerWidth / escala, alt = w.innerHeight / escala;
        no.style.left = Math.max(8, Math.min(x / escala, larg - no.offsetWidth - 8)) + 'px';
        no.style.top = Math.max(8, Math.min(y / escala, alt - no.offsetHeight - 8)) + 'px';
        doc.addEventListener('keydown', m.tecla, true);
        doc.addEventListener('pointerdown', m.fora, true);
        w.addEventListener('hashchange', m.sair);
        w.addEventListener('scroll', m.sair, { passive: true });
        w.addEventListener('resize', m.sair);
        no.firstChild.focus({ preventScroll: true });
    }
    if (FP.app === 'mac') doc.addEventListener('contextmenu', function (e) {
        var c = e.target.closest && e.target.closest('.fp-poster[data-id][data-type], [data-fp="search-item"][href*="#/detail/"]');
        var t = c && tituloDe(c);
        if (!t) return;
        e.preventDefault();
        abrirCtx(c, t, e.clientX, e.clientY);
    });

    // ====================== rotas ======================
    FP.router.start(doc.getElementById('view'));
    var boot = doc.getElementById('boot');
    if (boot) boot.remove();
    if (w.performance && w.performance.mark) w.performance.mark('fp-interactive');
})(window);
