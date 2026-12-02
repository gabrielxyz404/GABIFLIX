// Avisos (toasts) no canto de cima à direita, iguais aos da app atual: ícone, título, mensagem e fechar.
(function (w) {
    'use strict';
    var FP = w.FP, box = null;
    var X = 'M150 150L362 362M362 150L150 362', OK = 'M130 270L220 360L390 170';
    function icon(color, d, opacity) {
        if (d === X && FP.oldIcon) { var o = FP.oldIcon('ad_close'); o.setAttribute('class', 'fp-toast-icon fp-toast-x'); return o; }
        var ns = 'http://www.w3.org/2000/svg', s = document.createElementNS(ns, 'svg'), p = document.createElementNS(ns, 'path');
        s.setAttribute('viewBox', '0 0 512 512'); s.setAttribute('class', 'fp-toast-icon'); s.setAttribute('aria-hidden', 'true');
        p.setAttribute('d', d); p.setAttribute('fill', 'none'); p.setAttribute('stroke', 'currentColor'); p.setAttribute('stroke-width', '40'); p.setAttribute('stroke-linecap', 'round');
        s.appendChild(p); return s;
    }
    FP.toast = function (kind, title, message, timeout) {
        if (!box) { box = FP.el('div', 'fp-toasts'); document.body.appendChild(box); }
        var t = FP.el('div', 'fp-toast is-' + kind); t.tabIndex = -1; t.setAttribute('role', 'alert');
        var ic = FP.el('div', 'fp-toast-ic'); ic.appendChild(icon(null, kind === 'success' ? OK : X));
        var info = FP.el('div', 'fp-toast-info'); info.appendChild(FP.el('div', 'fp-toast-title', title)); if (message) info.appendChild(FP.el('div', 'fp-toast-msg', message));
        var cl = FP.el('div', 'fp-toast-close'); cl.appendChild(icon(null, X));
        t.appendChild(ic); t.appendChild(info); t.appendChild(cl);
        function gone() { if (t.parentNode) t.remove(); }
        t.addEventListener('click', gone);
        box.appendChild(t);
        setTimeout(gone, timeout || 4000);
    };
})(window);
