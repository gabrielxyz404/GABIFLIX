// Barra de cima (cápsula de vidro), barra de baixo do celular, menu e pequenos utilitários de interface (segurar para o menu do Continuar a ver).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, root = document.documentElement;
    var H = w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfmac;
    function sendMac(cmd) { try { if (H) H.postMessage({ cmd: cmd }); } catch (e) {} }

    // ícones próprios do menu: traço de 1.75px, pontas redondas
    var LINE = {
        fs: 'M4 9V6.5A2.5 2.5 0 0 1 6.5 4H9M15 4h2.5A2.5 2.5 0 0 1 20 6.5V9M20 15v2.5a2.5 2.5 0 0 1-2.5 2.5H15M9 20H6.5A2.5 2.5 0 0 1 4 17.5V15',
        settings: 'M4 7h8M18 7h2M4 17h2M12 17h8M15 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM9 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z',
        addons: 'M5.8 4h2.4A1.8 1.8 0 0 1 10 5.8v2.4A1.8 1.8 0 0 1 8.2 10H5.8A1.8 1.8 0 0 1 4 8.2V5.8A1.8 1.8 0 0 1 5.8 4zM5.8 14h2.4a1.8 1.8 0 0 1 1.8 1.8v2.4A1.8 1.8 0 0 1 8.2 20H5.8A1.8 1.8 0 0 1 4 18.2v-2.4A1.8 1.8 0 0 1 5.8 14zM15.8 4h2.4A1.8 1.8 0 0 1 20 5.8v2.4a1.8 1.8 0 0 1-1.8 1.8h-2.4A1.8 1.8 0 0 1 14 8.2V5.8A1.8 1.8 0 0 1 15.8 4zM17 14v6M14 17h6',
        refresh: 'M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 4.5v4h-4',
        clock: 'M12 4.5a7.5 7.5 0 1 0 0 15 7.5 7.5 0 0 0 0-15zM12 8.2V12l2.6 1.6',
        logout: 'M14 4.5h2.5A2.5 2.5 0 0 1 19 7v10a2.5 2.5 0 0 1-2.5 2.5H14M10 8l-4 4 4 4M6 12h9',
        go: 'M9 6l6 6-6 6',
        close: 'M6 6l12 12M18 6L6 18',
        list: 'M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01',
        play: 'M8 5.5l10 6.5-10 6.5z',
        user: 'M12 4.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7zM5 20a7 7 0 0 1 14 0',
        keyboard: 'M5 6h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM7 10h.01M11 10h.01M15 10h.01M7 14h10',
        globe: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM4 12h16M12 4c2.2 2.2 3.2 4.9 3.2 8S14.2 17.8 12 20c-2.2-2.2-3.2-4.9-3.2-8S9.8 6.2 12 4z',
        zoom: 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-4-4M11 8v6M8 11h6',
        eye: 'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z',
        gamepad: 'M7 8h10a4 4 0 0 1 4 4v1.5a3 3 0 0 1-5.2 2L14.5 14h-5l-1.3 1.5A3 3 0 0 1 3 13.5V12a4 4 0 0 1 4-4zM8 11v3M6.5 12.5h3M16 11.5h.01M18 13.5h.01',
        subs: 'M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM7 12h3M13 12h4M7 15.5h6M16 15.5h1',
        size: 'M4 18l4.5-12L13 18M5.7 14h5.6M16 11h4M18 11v7',
        palette: 'M12 4a8 8 0 1 0 0 16c1.4 0 2-1 1.5-2-.6-1.2.2-2.5 1.6-2.5H17a3 3 0 0 0 3-3C20 7.5 16.4 4 12 4zM8 11h.01M11 8h.01M15 9h.01',
        layers: 'M12 4l8 4-8 4-8-4 8-4zM4 12l8 4 8-4M4 16l8 4 8-4',
        outline: 'M6 4h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM9 15l3-6 3 6',
        film: 'M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM8 4v16M16 4v16M4 9h4M16 9h4M4 15h4M16 15h4',
        audio: 'M4 10v4h3.5L12 18V6L7.5 10H4zM15.5 9a4 4 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11',
        waves: 'M3 12h2M7 8v8M11 5v14M15 8v8M19 10v4',
        seek: 'M5 7l6 5-6 5V7zM13 7l6 5-6 5V7z',
        seekshort: 'M7 7l5 5-5 5M13 7l5 5-5 5',
        bg: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM10 9l5 3-5 3V9z',
        next: 'M6 6l8 6-8 6V6zM18 6v12',
        timer: 'M12 6a7.5 7.5 0 1 0 0 15 7.5 7.5 0 0 0 0-15zM12 10v4M9.5 3h5M18 6.5l1.2-1.2',
        external: 'M10 5H6.5A2.5 2.5 0 0 0 4 7.5v10A2.5 2.5 0 0 0 6.5 20h10a2.5 2.5 0 0 0 2.5-2.5V14M14 4h6v6M20 4l-9 9'
    };
    FP.line = function (name, size) {
        var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path');
        sv.setAttribute('viewBox', '0 0 24 24'); sv.setAttribute('aria-hidden', 'true'); if (size) { sv.setAttribute('width', size); sv.setAttribute('height', size); }
        pa.setAttribute('d', LINE[name]); pa.setAttribute('fill', 'none'); pa.setAttribute('stroke', 'currentColor'); pa.setAttribute('stroke-width', '1.75'); pa.setAttribute('stroke-linecap', 'round'); pa.setAttribute('stroke-linejoin', 'round');
        sv.appendChild(pa); return sv;
    };

    FP.longPress = function (node, fn) {
        var timer = null, x = 0, y = 0;
        function cancel() { clearTimeout(timer); timer = null; }
        node.addEventListener('pointerdown', function (e) {
            if (e.button) return; x = e.clientX; y = e.clientY; cancel();
            timer = setTimeout(function () { timer = null; if (navigator.vibrate) try { navigator.vibrate(15); } catch (er) {} fn(); }, 500);
        });
        node.addEventListener('pointermove', function (e) { if (timer && Math.abs(e.clientX - x) + Math.abs(e.clientY - y) > 12) cancel(); });
        ['pointerup', 'pointercancel', 'pointerleave'].forEach(function (ev) { node.addEventListener(ev, cancel); });
        node.addEventListener('contextmenu', function (e) { e.preventDefault(); });
    };

    // menu do Continuar a ver (segurar um cartão)
    FP.continueMenu = function (item, card) {
        var old = document.getElementById('fp-cw-menu'); if (old) old.remove();
        var rootEl = el('div', 'fp-sheet'); rootEl.id = 'fp-cw-menu';
        function close() { rootEl.classList.add('is-closing'); setTimeout(function () { rootEl.remove(); }, 180); }
        rootEl.addEventListener('click', function (e) { if (e.target === rootEl) close(); });
        var c = el('div', 'fp-sheet-card fp-cw-card'); c.setAttribute('role', 'dialog');
        var head = el('div', 'fp-sheet-head'), tt = el('div', 'fp-sheet-titles');
        tt.appendChild(el('div', 'fp-sheet-title', item.name || 'Título')); tt.appendChild(el('div', 'fp-sheet-sub', 'Continuar a ver')); head.appendChild(tt);
        var x = el('button', 'fp-sheet-close', '✕'); x.type = 'button'; x.setAttribute('aria-label', 'Fechar'); x.addEventListener('click', close); head.appendChild(x); c.appendChild(head);
        var list = el('div', 'fp-sheet-list');
        var rm = el('button', 'fp-sheet-item fp-cw-remove'); rm.type = 'button'; rm.setAttribute('data-fp', 'cw-remove');
        rm.appendChild(el('span', 'fp-sheet-q', 'Remover de Continuar a ver')); rm.appendChild(el('span', 'fp-sheet-d', 'A linha do tempo volta para o início.'));
        rm.addEventListener('click', function () { FP.store.rewind(item._id).catch(function () {}); close(); });
        list.appendChild(rm);
        var cancel = el('button', 'fp-sheet-item fp-cw-cancel'); cancel.type = 'button'; cancel.appendChild(el('span', 'fp-sheet-q', 'Cancelar')); cancel.addEventListener('click', close); list.appendChild(cancel);
        c.appendChild(list); rootEl.appendChild(c); document.body.appendChild(rootEl);
    };

    // ---------- barra de cima ----------
    // ícones de 512x512 (Ionicons, MIT)
    var ICON_SVG = {
        home: '<path d="M260.393 99a7.98 7.98 0 0 0-5.55-2.25c-2.072 0-4.063.81-5.55 2.25L64.49 275.49a8 8 0 0 0-1.851 2.64c-.429 1-.651 2.07-.649 3.17V447a32.13 32.13 0 0 0 9.41 22.68 32.1 32.1 0 0 0 22.691 9.42h96.501c4.27 0 8.366-1.71 11.385-4.73a16.07 16.07 0 0 0 4.715-11.38V326.5a8.07 8.07 0 0 1 2.35-5.66 8.07 8.07 0 0 1 5.651-2.34h80.301c2.12.01 4.151.85 5.65 2.34a8.07 8.07 0 0 1 2.35 5.66v136.49c-.002 2.13.412 4.22 1.22 6.16a15.9 15.9 0 0 0 3.49 5.23 15.9 15.9 0 0 0 5.226 3.5c1.954.81 4.049 1.22 6.164 1.22H415.5c8.5-.01 16.66-3.39 22.68-9.42 6.02-6.02 9.4-14.18 9.41-22.68V281.3c0-1.1-.22-2.17-.64-3.17a7.9 7.9 0 0 0-1.86-2.64z" fill="currentColor"/>',
        clock: '<path d="M256 64C150 64 64 150 64 256s86 192 192 192 192-86 192-192S362 64 256 64Z" fill="none" stroke="currentColor" stroke-miterlimit="10" stroke-width="32"/><path d="M256 128v144h96" fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round" stroke-width="32"/>',
        search: '<path d="M221.095 64A156.94 156.94 0 0 0 115.7 104.71a156.97 156.97 0 0 0-50.755 100.94 157 157 0 0 0 30.177 108.88 157.02 157.02 0 0 0 95.476 60.41c38.22 7.58 77.897.69 111.315-19.36a156.943 156.943 0 0 0 61.152-201.75 157 157 0 0 0-81.841-77.89A156.9 156.9 0 0 0 221.095 64Z" fill="none" stroke="currentColor" stroke-miterlimit="10" stroke-width="32"/><path d="m338.297 338.3 109.7 109.7" fill="none" stroke="currentColor" stroke-linecap="round" stroke-miterlimit="10" stroke-width="32"/>',
        gear: '<path d="m456.69 242.3-26.1-4.2a8.2 8.2 0 0 1-4.4-2.3 8.36 8.36 0 0 1-2.2-4.5c-.5-3.2-1-6.4-1.7-9.5-.31-1.66-.1-3.37.6-4.9a8.57 8.57 0 0 1 3.3-3.7l23.1-12.8a7.77 7.77 0 0 0 3.8-4.21c.68-1.82.72-3.84.1-5.69l-4-11a8.16 8.16 0 0 0-3.69-4.3 8.04 8.04 0 0 0-5.71-.7l-25.9 5c-1.69.29-3.43.09-5-.6a7.34 7.34 0 0 1-3.6-3.5q-2.25-4.2-4.8-8.4a8.18 8.18 0 0 1-1.2-4.91c.13-1.74.79-3.37 1.9-4.69l17.3-19.91a8.4 8.4 0 0 0 2.2-5.19c.09-1.98-.59-3.92-1.9-5.4l-7.5-9a7.87 7.87 0 0 0-5-2.8c-1.93-.29-3.9.19-5.5 1.3l-22.7 13.59a8.1 8.1 0 0 1-4.8 1.11 7.4 7.4 0 0 1-4.6-2c-2.4-2.1-4.9-4.2-7.4-6.21a8.25 8.25 0 0 1-2.7-4.2c-.45-1.65-.38-3.39.2-4.99l9.4-24.81c.8-1.8.9-3.85.29-5.72a8.13 8.13 0 0 0-3.59-4.47l-10.2-5.9a7.83 7.83 0 0 0-5.6-.9 8.1 8.1 0 0 0-4.8 3.1l-16.6 20.8a6.93 6.93 0 0 1-3.8 2.7 7.63 7.63 0 0 1-4.7-.2s-5.6-2.3-9.8-3.7a8.17 8.17 0 0 1-3.98-2.97 8.1 8.1 0 0 1-1.52-4.73l.4-26.4c.1-1.99-.5-3.93-1.7-5.5a8.64 8.64 0 0 0-4.9-3l-11.6-2.01c-1.94-.28-3.92.11-5.6 1.11a8.13 8.13 0 0 0-3.5 4.5l-8.6 25.1c-.58 1.6-1.63 3-3 4a7.56 7.56 0 0 1-4.81 1.4h-9.79c-1.7 0-3.37-.49-4.8-1.4a7.88 7.88 0 0 1-3-4l-8.6-25.1a7.9 7.9 0 0 0-3.5-4.5c-1.68-1-3.67-1.39-5.6-1.11L213.69 52a8.15 8.15 0 0 0-4.91 3 8.4 8.4 0 0 0-1.69 5.5l.4 26.4a8.2 8.2 0 0 1-1.51 4.8 8.45 8.45 0 0 1-3.99 3c-2.31.9-7.3 2.8-9.7 3.69-2.8 1-6.1.2-8.8-2.89l-16.51-20.3a8.1 8.1 0 0 0-4.79-3.1 7.82 7.82 0 0 0-5.6.9l-10.2 5.9c-1.71.96-3 2.53-3.61 4.4-.6 1.87-.5 3.9.31 5.7l9.4 24.79c.62 1.6.69 3.37.2 5.01-.45 1.64-1.4 3.1-2.7 4.2-2.5 2-5.01 4.1-7.41 6.19a8.6 8.6 0 0 1-4.59 2c-1.69.2-3.38-.19-4.81-1.09l-22.39-13.8a7.6 7.6 0 0 0-5.5-1.2c-1.95.31-3.71 1.3-5.01 2.8l-7.49 9a8.14 8.14 0 0 0-1.91 5.4c.07 1.93.86 3.8 2.21 5.19l17.3 19.91c1.1 1.29 1.77 2.9 1.89 4.59.11 1.73-.31 3.43-1.19 4.91-1.71 2.7-3.3 5.5-4.81 8.4a7.96 7.96 0 0 1-3.6 3.4c-1.55.73-3.3.98-4.99.69l-25.9-4.99c-1.9-.48-3.89-.23-5.61.7a8.37 8.37 0 0 0-3.79 4.29l-4 11.01a7.4 7.4 0 0 0 .1 5.7 8.08 8.08 0 0 0 3.8 4.2l23.1 12.8c1.52.81 2.71 2.12 3.4 3.7.71 1.53.89 3.26.5 4.9-.6 3.2-1.21 6.29-1.71 9.5-.21 1.7-.98 3.28-2.19 4.49a8.16 8.16 0 0 1-4.4 2.31l-26.11 4.19c-1.91.25-3.7 1.18-4.99 2.6a8.65 8.65 0 0 0-2.11 5.3v11.71c-.01 1.96.71 3.85 2.03 5.32a7.92 7.92 0 0 0 5.07 2.58l26.11 4.2c1.67.28 3.2 1.09 4.4 2.29a8.3 8.3 0 0 1 2.19 4.51c.5 3.19 1.01 6.4 1.71 9.49.31 1.67.1 3.38-.6 4.91a9.1 9.1 0 0 1-3.3 3.7l-23.1 12.8a7.68 7.68 0 0 0-3.8 4.2 8.45 8.45 0 0 0-.1 5.7l4 10.99c.67 1.83 2 3.36 3.69 4.31 1.76.93 3.78 1.17 5.71.7l25.9-5.01c1.68-.29 3.43-.08 4.99.6a7.66 7.66 0 0 1 3.6 3.51c1.51 2.79 3.1 5.6 4.81 8.4.9 1.46 1.32 3.19 1.19 4.9a8.24 8.24 0 0 1-1.89 4.69l-17.3 20.01a8.36 8.36 0 0 0-2.21 5.2c-.09 1.98.6 3.91 1.91 5.4l7.49 9a7.9 7.9 0 0 0 5.01 2.8 7.7 7.7 0 0 0 5.5-1.31l22.69-13.59a8.35 8.35 0 0 1 4.81-1.1c1.71.16 3.32.86 4.6 2 2.39 2.1 4.9 4.19 7.4 6.19a8 8 0 0 1 2.7 4.21 8.6 8.6 0 0 1-.2 5l-9.4 24.8c-.81 1.8-.91 3.83-.3 5.69.6 1.88 1.88 3.44 3.6 4.41l10.2 5.9c1.69.99 3.68 1.31 5.6.9a8.14 8.14 0 0 0 4.8-3.11l16.8-20.59c2.1-2.6 5.5-3.71 8.2-2.6 3.4 1.4 5.7 2.2 9.9 3.6 1.62.54 3.03 1.58 3.99 2.99 1 1.4 1.52 3.09 1.51 4.81l-.4 26.39c-.1 1.99.5 3.94 1.69 5.51 1.23 1.55 2.96 2.63 4.91 2.99l11.6 2c1.93.3 3.92-.09 5.6-1.09a8.17 8.17 0 0 0 3.5-4.5l8.6-25a8.5 8.5 0 0 1 3-4.01 7.6 7.6 0 0 1 4.8-1.39h9.8c1.7 0 3.37.49 4.8 1.39 1.41.98 2.46 2.39 3 4.01l8.6 25a7.9 7.9 0 0 0 3.5 4.5c1.68 1 3.66 1.39 5.6 1.09l11.6-2a8.25 8.25 0 0 0 4.9-3 8.17 8.17 0 0 0 1.7-5.5l-.4-26.39c-.01-1.72.51-3.41 1.5-4.81a8.5 8.5 0 0 1 4-2.99c4.2-1.4 7-2.5 9.6-3.51 1.42-.64 3.01-.79 4.52-.4 1.51.38 2.84 1.27 3.78 2.51l17 20.9a8.14 8.14 0 0 0 4.8 3.1c1.91.41 3.91.09 5.6-.9l10.2-5.9a8.2 8.2 0 0 0 3.6-4.4c.6-1.87.5-3.9-.3-5.7l-9.4-24.8a7.73 7.73 0 0 1-.2-5 8.96 8.96 0 0 1 2.7-4.2c2.5-2 5-4.1 7.4-6.2 1.3-1.1 2.9-1.81 4.6-2.01 1.68-.2 3.38.19 4.8 1.11l22.6 13.69a7.54 7.54 0 0 0 5.5 1.2c1.94-.31 3.71-1.3 5-2.79l7.5-9a8.14 8.14 0 0 0 1.9-5.41c-.05-1.94-.83-3.8-2.2-5.19l-17.3-19.91a7.85 7.85 0 0 1-1.9-4.59c-.11-1.72.31-3.43 1.2-4.9 1.7-2.7 3.3-5.51 4.8-8.4a8.64 8.64 0 0 1 3.61-3.5c1.55-.73 3.29-.98 4.99-.71l25.9 5.01c1.89.47 3.89.23 5.61-.7 1.74-.92 3.1-2.46 3.79-4.31l4-10.99c.72-1.84.68-3.89-.1-5.7a8.12 8.12 0 0 0-3.8-4.2l-23.1-12.8a7.7 7.7 0 0 1-3.4-3.7 7.82 7.82 0 0 1-.5-5c.6-3.2 1.2-6.3 1.7-9.5.22-1.7.98-3.29 2.2-4.5a8.2 8.2 0 0 1 4.4-2.3l26.1-4.2a8.1 8.1 0 0 0 5-2.6 8.67 8.67 0 0 0 2.1-5.3V250c-.1-1.95-.89-3.78-2.2-5.21a8 8 0 0 0-5-2.49M255.99 112c31.92 0 62.96 10.63 88.2 30.2a144 144 0 0 1 51.2 77.89c.58 2.37.62 4.83.1 7.21-.52 2.36-1.55 4.56-3 6.5-1.48 1.91-3.4 3.47-5.6 4.5a15.6 15.6 0 0 1-7 1.6h-105.2c-2.84-.01-5.62-.77-8.09-2.19a16.5 16.5 0 0 1-5.92-5.91l-52.09-91.7a16.75 16.75 0 0 1-2.1-7c-.1-2.46.31-4.91 1.2-7.2.91-2.29 2.4-4.32 4.29-5.9a15.9 15.9 0 0 1 6.4-3.4 159 159 0 0 1 37.61-4.6M111.98 256c-.02-19.29 3.83-38.36 11.32-56.12a143.8 143.8 0 0 1 32.29-47.28 17.2 17.2 0 0 1 6.2-3.8c2.32-.79 4.77-1.02 7.2-.7 2.44.3 4.77 1.2 6.79 2.6 2.02 1.37 3.69 3.18 4.91 5.3l52.19 91.9c1.39 2.39 2.11 5.13 2.11 7.9.02 2.77-.71 5.5-2.11 7.9l-52.69 91.69a14.9 14.9 0 0 1-5.01 5.31c-2.07 1.3-4.38 2.17-6.79 2.59-2.42.33-4.9.09-7.2-.69-2.31-.81-4.43-2.11-6.2-3.8a143.2 143.2 0 0 1-32-47.1c-7.25-17.69-11-36.6-11.01-55.7m144.01 144c-12.89.02-25.74-1.62-38.21-4.91-2.38-.59-4.56-1.76-6.39-3.39a15.65 15.65 0 0 1-4.2-5.9c-.96-2.29-1.37-4.74-1.21-7.21.16-2.46.88-4.85 2.11-7l52.59-91.49a16.07 16.07 0 0 1 5.87-5.88c2.45-1.41 5.22-2.14 8.04-2.12h105.4c2.43-.02 4.82.53 7 1.6 3.28 1.61 5.91 4.29 7.45 7.6 1.55 3.31 1.92 7.04 1.05 10.6a144 144 0 0 1-51.24 77.93c-25.26 19.56-56.32 30.19-88.26 30.17" style="fill: currentcolor;"></path>',
        fs: '<path d="M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>'
    };
    function icon(name, size) {
        var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        s.setAttribute('viewBox', name === 'fs' ? '0 0 24 24' : '0 0 512 512'); s.setAttribute('width', size); s.setAttribute('height', size); s.setAttribute('aria-hidden', 'true');
        s.innerHTML = ICON_SVG[name]; return s;
    }
    // "Atualizar" do menu: apaga as cópias guardadas, revalida o essencial e recarrega (como na app atual)
    FP.update = function () {
        if (w.__fpUpdating) return;
        w.__fpUpdating = true;
        try { var N = w.GabiFlixNative; if (N && typeof N.checkUpdate === 'function' && /GabiFlixApp\//.test(navigator.userAgent) && !/GabiFlixApp\/mac/.test(navigator.userAgent)) N.checkUpdate(); } catch (e) {}
        var o = el('div', 'fp-updating'); o.setAttribute('role', 'status');
        var box = el('div', 'fp-updating-box'); box.appendChild(el('span', 'fp-updating-spin')); box.appendChild(el('span', null, 'A atualizar o FramePlay…')); o.appendChild(box); document.body.appendChild(o);
        var tasks = [];
        if ('serviceWorker' in navigator) tasks.push(navigator.serviceWorker.getRegistrations().then(function (r) { return Promise.all(r.map(function (x) { return x.unregister(); })); }).catch(function () {}));
        if (w.caches && caches.keys) tasks.push(caches.keys().then(function (k) { return Promise.all(k.map(function (x) { return caches.delete(x); })); }).catch(function () {}));
        ['index.html', '../index.html'].forEach(function (f) { tasks.push(fetch(f, { cache: 'no-cache' }).catch(function () {})); });
        var done = false;
        function go() { if (done) return; done = true; location.replace(location.pathname + '?u=' + Date.now() + location.hash); }
        Promise.all(tasks).then(go, go);
        setTimeout(go, 8000);
    };
    var top, nfTitle, titleEl, logoBox, backBtn, menuPop, bnav, searchBar, homeBtn, svcSlot, svcNode = null;
    // Mac: "Pesquisar" no cabeçalho do Início vira o próprio campo (o mesmo FP.searchInput e o mesmo motor de v-search.js); inline = campo ativo no cabeçalho
    var inline = false, inlineSearched = false, inlineTimer = 0;
    // os ícones da barra de navegação mudam de desenho quando o separador está escolhido (como na app atual)
    var ICON_SEL = { home: ['home', 'home_out'], search: ['search_sel', 'search'], clock: ['clock', 'clock'], gear: ['menu_gear', 'gear'] };
    function setIcon(a, n, on, size) {
        var want = ICON_SEL[n] ? ICON_SEL[n][on ? 0 : 1] : n;
        var cur = a.querySelector('svg'); if (cur && cur.getAttribute('data-ic') === want) return;
        var ni = FP.oldIcon(want, size); ni.setAttribute('data-ic', want);
        if (cur) cur.replaceWith(ni); else a.insertBefore(ni, a.firstChild);
    }
    function applySvc() {
        if (!svcSlot) return;
        svcSlot.replaceChildren(); if (svcNode) { svcSlot.appendChild(el('i', 'fp-top-sep')); svcSlot.appendChild(svcNode); }
        svcSlot.hidden = !svcNode;
    }
    // página de um serviço (Mac): o logótipo (ou o nome) do serviço vai para o topo; null tira-o
    FP.topSvc = function (node) { svcNode = node || null; applySvc(); };
    function build() {
        top = el('nav', 'fp-top'); top.hidden = true;
        logoBox = el('div', 'fp-logo');
        var img = el('img', 'fp-logo-img'); img.src = '../images/symbol.png'; img.alt = ''; img.width = 35; img.height = 35; img.style.opacity = 1;
        titleEl = el('span', 'fp-logo-title', 'Início');
        logoBox.appendChild(img); logoBox.appendChild(titleEl);
        backBtn = el('button', 'fp-top-btn fp-top-back'); backBtn.type = 'button'; backBtn.setAttribute('aria-label', 'Voltar'); backBtn.appendChild(FP.svg(FP.ICON.back, 24)); backBtn.addEventListener('click', FP.router.back);
        (function () { var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path'); sv.setAttribute('viewBox', '0 0 512 512'); sv.setAttribute('class', 'fp-nf-back'); sv.setAttribute('aria-hidden', 'true'); pa.setAttribute('d', 'M328 112 184 255.999l144 144'); pa.setAttribute('fill', 'none'); pa.setAttribute('stroke', 'currentColor'); pa.setAttribute('stroke-width', '48'); pa.setAttribute('stroke-linecap', 'round'); pa.setAttribute('stroke-linejoin', 'round'); sv.appendChild(pa); backBtn.appendChild(sv); })();
        nfTitle = el('h2', 'fp-nf-title', 'Página não encontrada!'); nfTitle.hidden = true;
        searchBar = el('div', 'fp-search-bar');
        var sin = el('input', 'fp-search-input'); sin.type = 'text'; sin.setAttribute('autocomplete', 'off'); sin.setAttribute('autocorrect', 'off'); sin.spellcheck = false; sin.placeholder = 'Pesquisa ou cola o link'; sin.setAttribute('aria-label', 'Pesquisar'); sin.setAttribute('data-fp', 'search-input');
        sin.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); FP.searchGo(sin.value); } });
        searchBar.appendChild(sin); FP.searchInput = sin;
        var space = el('div', 'fp-top-space');
        var fs = el('button', 'fp-top-btn fp-top-fs'); fs.type = 'button'; fs.setAttribute('aria-label', 'Ecrã inteiro'); fs.title = 'Ecrã inteiro'; fs.appendChild(icon('fs', 24)); fs.addEventListener('click', function () { if (FP.app === 'mac') sendMac('fullscreen'); else try { if (document.fullscreenElement) document.exitFullscreen(); else document.documentElement.requestFullscreen(); } catch (e) {} });
        var menu = el('button', 'fp-top-btn fp-top-menu'); menu.type = 'button'; menu.setAttribute('aria-label', 'Menu'); menu.setAttribute('aria-expanded', 'false'); menu.appendChild(el('i', 'fp-burger'));
        menuPop = el('div', 'fp-menu'); menuPop.hidden = true; menuPop.setAttribute('role', 'menu');
        function closeMenu() { top.classList.remove('is-menu-open'); menuPop.hidden = true; menu.setAttribute('aria-expanded', 'false'); menu.classList.remove('is-open'); document.removeEventListener('click', away, true); document.removeEventListener('keydown', onKey, true); }
        // toque/clique fora fecha o menu sem accionar o que estava por baixo
        function away(e) { if (!menuPop.contains(e.target) && !menu.contains(e.target)) { e.preventDefault(); e.stopPropagation(); closeMenu(); } }
        function onKey(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closeMenu(); try { menu.focus(); } catch (er) {} } }
        FP.closeMenu = function () { if (menuPop.hidden) return false; closeMenu(); return true; };
        w.addEventListener('hashchange', closeMenu);
        menu.addEventListener('click', function (e) {
            if (!menuPop.hidden) { closeMenu(); return; }
            FP.menuV(menuPop, closeMenu);
            top.classList.add('is-menu-open'); menuPop.hidden = false; menu.setAttribute('aria-expanded', 'true'); menu.classList.add('is-open'); document.addEventListener('click', away, true); document.addEventListener('keydown', onKey, true);
            if (e.detail === 0) { var f = menuPop.querySelector('[role=menuitem]'); if (f) f.focus(); }
        });
        // Mac: sem barra lateral; o cubo da app fica no topo, à esquerda (leva ao Início), e na página de um serviço o logótipo dele vem a seguir, depois de um separador
        homeBtn = el('button', 'fp-top-home'); homeBtn.type = 'button'; homeBtn.setAttribute('aria-label', 'Início'); homeBtn.title = 'Início'; homeBtn.setAttribute('data-fp', 'top-home'); homeBtn.hidden = true;
        var hi = el('img', 'fp-top-home-img'); hi.src = '../images/symbol.png'; hi.alt = ''; hi.width = 35; hi.height = 35; hi.draggable = false; hi.style.opacity = 1; homeBtn.appendChild(hi);
        homeBtn.addEventListener('click', function () { if (location.hash === '#/' || location.hash === '' || location.hash === '#') { try { w.scrollTo(0, 0); } catch (e) {} } else FP.router.go('#/'); });
        svcSlot = el('span', 'fp-top-svc'); svcSlot.hidden = true; applySvc();
        top.appendChild(backBtn); top.appendChild(nfTitle); top.appendChild(homeBtn); top.appendChild(svcSlot); top.appendChild(logoBox); top.appendChild(searchBar); top.appendChild(space); if (FP.app === 'mac' || (!FP.app && !FP.phone())) top.appendChild(fs); top.appendChild(menu); top.appendChild(menuPop);
        // Início do Mac: o cabeçalho diz "Pesquisar" (abre a pesquisa)
        function openSearch() { if (FP.app === 'mac') enterInline(); else FP.router.go('#/search'); }
        logoBox.addEventListener('click', function () { if (logoBox.classList.contains('is-search')) openSearch(); });
        logoBox.addEventListener('keydown', function (e) { if ((e.key === 'Enter' || e.key === ' ') && logoBox.classList.contains('is-search')) { e.preventDefault(); openSearch(); } });
        function setInline(on) { inline = on; if (on) root.setAttribute('data-fp-inline', '1'); else { root.removeAttribute('data-fp-inline'); inlineSearched = false; clearTimeout(inlineTimer); } }
        function enterInline() { if (!inline) { setInline(true); sin.value = ''; } try { sin.focus(); } catch (er) {} }
        // sair: o campo esvazia e volta a dizer "Pesquisar"; se já estava nos resultados, volta ao Início (sem nova entrada no histórico)
        function exitInline() {
            if (!inline) return; var onSearch = /^#\/search(\?|$)/.test(location.hash);
            setInline(false); sin.value = ''; try { sin.blur(); } catch (er) {}
            if (onSearch) { root.setAttribute('data-fp-leaving', '1'); location.replace('#/'); }   // o campo some já (sem um quadro da pílula centrada até a rota mudar)
        }
        function liveGo() {
            if (!inline) return; var v = sin.value, h = '#/search' + (v.trim() ? '?' + new URLSearchParams({ search: v }).toString() : '');
            if (/^#\/search(\?|$)/.test(location.hash)) { if (location.hash !== h) { history.replaceState(history.state, '', h); FP.router.refresh(); } }
            else if (v.trim()) location.hash = h;
        }
        sin.addEventListener('input', function (e) { if (!inline || e.isComposing) return; clearTimeout(inlineTimer); inlineTimer = setTimeout(liveGo, 220); });
        sin.addEventListener('compositionend', function () { if (inline) { clearTimeout(inlineTimer); inlineTimer = setTimeout(liveGo, 220); } });
        sin.addEventListener('blur', function () { if (inline && !sin.value) setTimeout(function () { if (inline && !sin.value && document.activeElement !== sin) exitInline(); }, 0); });
        // Esc (tecla real ou o que o Voltar da app dispara): sai do campo antes de tudo o resto
        document.addEventListener('keydown', function (e) { if (e.key === 'Escape' && inline) { e.preventDefault(); e.stopPropagation(); exitInline(); } }, true);
        FP._inlineOff = function () { if (inline) setInline(false); };
        FP._inlineRoute = function (route) {
            if (!inline) return;
            if (route === 'search') inlineSearched = true;
            else if (!(route === 'home' && !inlineSearched)) setInline(false);
        };
        // arrastar a janela do Mac pelo cabeçalho; duplo clique = zoom
        document.addEventListener('mousedown', function (e) {
            if (e.button !== 0 || !H || !top.contains(e.target) || e.target.closest('button,a,input,[role=button]')) return;
            sendMac(e.detail >= 2 ? 'zoom' : 'drag');
        }, true);

        bnav = el('nav', 'fp-bnav'); bnav.hidden = true; bnav.setAttribute('aria-label', 'Navegação');
        [['home', 'Início', '#/'], ['clock', 'Mais Tarde', '#/library'], ['search', 'Pesquisar', '#/search']].forEach(function (t) {
            var a = el('a', 'fp-tab' + (t[2] === '#/' ? ' selected' : '')); a.href = t[2]; a.setAttribute('data-fp', 'tab-' + t[0]);
            a.appendChild(FP.oldIcon(t[0])); a.appendChild(el('span', 'fp-tab-label', t[1]));
            a.addEventListener('click', function (e) { e.preventDefault(); FP.router.go(t[2]); });
            bnav.appendChild(a);
        });
        var side = el('div', 'fp-side'); side.hidden = true;
        if (!FP.app) {
            // navegador: barra vertical só com ícones (Início, Mais Tarde, Pesquisar, Definições)
            side.className = 'fp-side fp-side-web'; side.setAttribute('aria-label', 'Navegação');
            [['home', 'Início', '#/'], ['clock', 'Mais Tarde', '#/library'], ['search', 'Pesquisar', '#/search'], ['gear', 'Definições', '#/settings']].forEach(function (t) {
                var a = el('a', 'fp-side-link' + (t[2] === '#/' ? ' selected' : '')); a.href = t[2]; a.title = t[1]; a.setAttribute('data-fp', 'side-' + t[0]); a.tabIndex = -1;
                a.appendChild(FP.oldIcon(t[0], 30.8));
                a.addEventListener('click', function (e) { e.preventDefault(); FP.router.go(t[2]); });
                a.classList.toggle('selected', false); side.appendChild(a);
            });
        }   // Mac: já não há barra lateral (o cubo e a navegação estão no topo e no menu)
        document.body.insertBefore(top, document.body.firstChild); document.body.appendChild(bnav); document.body.appendChild(side);
        FP._side = side;
    }
    // chamado pelo router a cada rota
    FP.shell = function (route, signedIn) {
        if (!top) build();
        root.removeAttribute('data-fp-leaving');
        top.hidden = route === 'login';
        var nf = route === 'notfound'; top.classList.toggle('is-nf', nf); nfTitle.hidden = !nf;
        var home = route === 'home' || route === '' || route === 'servico';
        var mac = !FP.phone();
        root.setAttribute('data-fp-route', route || 'home');
        top.classList.toggle('is-home', home);
        top.classList.toggle('is-detail', route === 'detail');
        var cfg = route === 'settings', lib = route === 'library', srch = route === 'search', adn = route === 'addons' || route === 'discover', dsc = route === 'discover';
        backBtn.hidden = (home || (cfg && mac) || lib || srch || adn);
        logoBox.hidden = !(home || cfg || lib || srch || adn) || (FP.app === 'mac' && route === 'servico');
        var showHome = FP.app === 'mac' && mac && !nf && route !== 'login' && route !== 'detail';
        homeBtn.hidden = !showHome; svcSlot.hidden = !(svcNode && showHome && route === 'servico');
        if (route !== 'servico' && svcNode) { svcNode = null; applySvc(); }
        if (FP._inlineRoute) FP._inlineRoute(route === '' ? 'home' : route);
        var isSearch = (home && mac && route !== 'servico' && !!FP.app) || (srch && inline && FP.app === 'mac');
        logoBox.classList.toggle('is-search', isSearch);
        titleEl.hidden = route === 'servico' || (srch && !isSearch) || dsc;
        if (isSearch) { logoBox.setAttribute('role', 'button'); logoBox.tabIndex = 0; logoBox.setAttribute('aria-label', 'Pesquisar'); titleEl.textContent = 'Pesquisar'; }
        else { logoBox.removeAttribute('role'); logoBox.removeAttribute('tabindex'); logoBox.removeAttribute('aria-label'); titleEl.textContent = cfg ? 'Definições' : lib ? 'Mais Tarde' : adn ? 'Addons' : 'Início'; }
        bnav.hidden = route === 'login' || mac || !(home || lib || srch || adn);
        // Pesquisar e Mais Tarde: como na app atual, o Tab vai do campo/lista aos filtros e aos cartões (os botões do cabeçalho e da barra de baixo não entram na sequência)
        [].forEach.call(document.querySelectorAll('.fp-top-btn, .fp-tab'), function (b) { if (lib || srch || adn) b.tabIndex = -1; else b.removeAttribute('tabindex'); });
        var cur = adn ? '' : lib ? 'clock' : srch ? 'search' : 'home';
        [].forEach.call(bnav.querySelectorAll('.fp-tab'), function (a) { var n = a.getAttribute('data-fp').slice(4), on = n === cur; a.classList.toggle('selected', on); setIcon(a, n, on, 23.8); });
        FP._side.hidden = route === 'login' || nf || !mac || FP.app === 'mac';
        var scur = adn ? '' : cfg ? 'gear' : lib ? 'clock' : srch ? 'search' : 'home';
        [].forEach.call(FP._side.querySelectorAll('.fp-side-link'), function (a) { var n = a.getAttribute('data-fp').slice(5), on = n === scur; a.classList.toggle('selected', on); setIcon(a, n, on, 30.8); });
    };
})(window);
