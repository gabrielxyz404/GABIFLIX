// Arranque: estado em cache primeiro (a Início abre já), depois a rede em segundo plano.
(function (w) {
    'use strict';
    var FP = w.FP;
    FP.store.start();
    FP.on('signedout', function () { FP.router.go('#/login'); });
    // Voltar (botão da app Android, Esc e ⌘[ no Mac). Fecha primeiro o que estiver aberto por cima (menu, janela de fontes, menus de opções, janelas dos addons);
    // se não havia nada: no Android responde 'none' e a app faz o Voltar normal da página; no Mac a própria página volta uma tela (a app do Mac não faz mais nada
    // com a resposta e engole o Esc, por isso os menus e as janelas também se fecham por aqui). No Início não faz nada. Devolve true quando tratou.
    function closePop() {
        var e = new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', bubbles: true, cancelable: true });
        document.dispatchEvent(e);
        return e.defaultPrevented;   // quem fechou algo (menu de opções, janela de um addon, janela de fontes) marca-o com preventDefault
    }
    w.gfBack = function () {
        if ((FP.closeMenu && FP.closeMenu()) || (FP.closeSheet && FP.closeSheet())) return true;
        if (closePop()) return true;
        if (FP.app !== 'mac') return 'none';
        var path = location.hash.replace(/^#/, '').split('?')[0];
        if (path === '' || path === '/') return true;   // Início: não há para onde voltar
        FP.router.back();
        return true;
    };
    // ganchos do app do Mac (main.swift): a tela de abertura sai quando o site já desenhou algo (e a letra já chegou, para não piscar atrás dela);
    // em ecrã inteiro o cabeçalho deixa de reservar o espaço dos botões da janela; ⌘R / "Atualizar" corre o mesmo caminho do menu do site
    w.gfMacReady = function () {
        return !!document.querySelector('#view > *') && !(document.fonts && document.fonts.status === 'loading');
    };
    w.gfMacFullscreen = function (on) { document.documentElement.toggleAttribute('data-fp-fs', !!on); };
    w.gfUpdateApp = function () { if (FP.update) FP.update(); };
    // antes do toque: ao pairar (rato), tocar ou focar (teclado) numa capa, a ficha vai a caminho (ficha, sinopse, serviços e imagem); a Pesquisa aquece o índice
    (function () {
        var timer = 0, saveData = !!(navigator.connection && navigator.connection.saveData);
        function titleOf(e) {
            var t = e.target && e.target.closest ? e.target.closest('[data-id][data-type], a[href^="#/detail/"]') : null;
            if (!t) return null;
            var ty = t.getAttribute('data-type'), id = t.getAttribute('data-id');
            if (!ty || !id) { var m = /^#\/detail\/([^/?]+)\/([^/?]+)/.exec(t.getAttribute('href') || ''); if (m) { try { ty = decodeURIComponent(m[1]); id = decodeURIComponent(m[2]); } catch (er) { return null; } } }
            return ty && id ? { type: ty, id: id } : null;
        }
        function warm(t) { try { FP.addons.prefetch(t.type, t.id); } catch (er) {} }
        function isSearchEntry(e) { return !!(e.target && e.target.closest && e.target.closest('[data-fp=tab-search], [data-fp=side-search], .fp-logo.is-search, .fp-search-input')); }
        // o dedo que começa a rolar uma fila cancela o pedido (pointercancel): só se pede o que provavelmente vai ser aberto
        function early(e, wait) {
            if (isSearchEntry(e)) { if (FP.searchWarm) FP.searchWarm(); return; }
            if (saveData) return;
            var t = titleOf(e); if (!t) return;
            clearTimeout(timer); timer = setTimeout(function () { warm(t); }, wait);
        }
        document.addEventListener('pointerover', function (e) { if (e.pointerType === 'mouse') early(e, 140); }, { passive: true });
        ['pointerout', 'pointercancel', 'pointerup'].forEach(function (n) { document.addEventListener(n, function (e) { if (n !== 'pointerup' || e.pointerType === 'mouse') clearTimeout(timer); }, { passive: true }); });
        document.addEventListener('pointerdown', function (e) { early(e, e.pointerType === 'mouse' ? 0 : 60); }, { passive: true, capture: true });
        document.addEventListener('focusin', function (e) { early(e, 140); }, { passive: true });
        // com o ecrã já a mostrar, aquece o "em que serviços está" (8 listas pequenas, pedidas uma vez por hora): a primeira ficha abre sem esperar por elas
        var slow = navigator.connection && /(^|-)2g|3g/.test(navigator.connection.effectiveType || '');
        if (!saveData && !slow) setTimeout(function () { var f = function () { if (document.hidden) return; try { FP.data.where('tt0'); } catch (er) {} }; if (w.requestIdleCallback) w.requestIdleCallback(f, { timeout: 8000 }); else f(); }, 5000);   // em tempo livre, depois de a Início assentar (8 pedidos e ~32 000 chaves); fica de fora com a app em segundo plano; a ficha pede-o na mesma se for antes
    })();
    // Mac, M4: dica (title) em todos os botões só com ícone (usa o aria-label), posta ao pairar
    if (/GabiFlixApp\/mac/.test(navigator.userAgent) || document.documentElement.getAttribute('data-fp-app') === 'mac') (function () {
        document.addEventListener('pointerover', function (e) {
            var b = e.target && e.target.closest ? e.target.closest('button[aria-label], a[aria-label]') : null;
            if (!b || b.title || b.classList.contains('fp-poster') || b.classList.contains('fp-s-item') || b.closest('.fp-mt-row')) return;
            if ((b.textContent || '').trim().length > 1) return;   // tem texto à vista: não precisa
            b.title = b.getAttribute('aria-label');
        }, { passive: true });
    })();
    // Mac, M5: clique direito numa capa abre o menu Ver / Mais tarde / Visto
    if (/GabiFlixApp\/mac/.test(navigator.userAgent) || document.documentElement.getAttribute('data-fp-app') === 'mac') (function () {
        var open = null;
        function close() { if (open) { var o = open; open = null; document.removeEventListener('keydown', o.key, true); o.root.remove(); } }
        document.addEventListener('contextmenu', function (e) {
            var t = e.target && e.target.closest ? e.target.closest('.fp-poster[data-id][data-type], .fp-s-item[href^="#/detail/"]') : null;
            if (!t) return;
            var id = t.getAttribute('data-id'), ty = t.getAttribute('data-type');
            if (!id) { var m = /^#\/detail\/([^/?]+)\/([^/?]+)/.exec(t.getAttribute('href') || ''); if (m) { ty = decodeURIComponent(m[1]); id = decodeURIComponent(m[2]); } }
            if (!id || !ty) return;
            e.preventDefault(); close();
            var im = t.querySelector('img'), meta = { id: id, type: ty, name: t.getAttribute('aria-label') || '', poster: im && im.src || '' };
            var inLib = FP.store.inLibrary(id), seen = false;
            var root = FP.el('div', 'fp-mt-layer is-pop is-in'), scrim = FP.el('div', 'fp-mt-scrim'), box = FP.el('div', 'fp-mt-pop'); box.setAttribute('role', 'menu'); box.setAttribute('aria-label', meta.name || 'Ações');
            var btns = [];
            [['Ver', function () { location.hash = '#/detail/' + encodeURIComponent(ty) + '/' + encodeURIComponent(id); }],
             [inLib ? 'Tirar de Mais tarde' : 'Mais tarde', function () { FP.store.setInLibrary(meta, !inLib).catch(function () {}); }],
             ['Marcar como visto', function () { FP.store.setWatched(meta, null, true, []).catch(function () {}); }]].forEach(function (x) {
                var b = FP.el('button', 'fp-mt-mi'); b.type = 'button'; b.setAttribute('role', 'menuitem'); b.appendChild(FP.el('span', 'fp-mt-mi-l', x[0]));
                b.addEventListener('click', function (ev) { ev.stopPropagation(); close(); x[1](); }); box.appendChild(b); btns.push(b);
            });
            root.appendChild(scrim); root.appendChild(box); document.body.appendChild(root);
            var bw = box.offsetWidth, bh = box.offsetHeight;
            box.style.left = Math.max(8, Math.min(e.clientX, innerWidth - bw - 8)) + 'px'; box.style.top = Math.max(8, Math.min(e.clientY, innerHeight - bh - 8)) + 'px';
            function key(ev) { if (ev.key === 'Escape') { ev.preventDefault(); ev.stopPropagation(); close(); return; } var i = btns.indexOf(document.activeElement); if (ev.key === 'ArrowDown') { ev.preventDefault(); btns[(i + 1) % btns.length].focus(); } else if (ev.key === 'ArrowUp') { ev.preventDefault(); btns[(i <= 0 ? btns.length : i) - 1].focus(); } }
            document.addEventListener('keydown', key, true); scrim.addEventListener('click', close); scrim.addEventListener('contextmenu', function (ev) { ev.preventDefault(); close(); });
            open = { root: root, key: key }; btns[0].focus({ preventScroll: true });
        });
    })();
    FP.router.start(document.getElementById('view'));
    var l = document.getElementById('boot'); if (l) l.remove();
    if (w.performance && performance.mark) performance.mark('fp-interactive');
})(window);
