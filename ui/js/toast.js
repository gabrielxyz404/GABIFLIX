// Avisos (toasts) no canto de cima à direita: ícone, título, mensagem e fechar.
(function (w) {
    'use strict';
    var FP = w.FP, box = null;
    // ícones de traço (os mesmos do resto da app): X para erro e fechar, visto para sucesso
    function icon(name) { var s = FP.line(name); s.setAttribute('class', 'fp-toast-icon'); return s; }
    FP.toast = function (kind, title, message, timeout) {
        if (!box) { box = FP.el('div', 'fp-toasts'); document.body.appendChild(box); }
        var t = FP.el('div', 'fp-toast is-' + kind); t.tabIndex = -1; t.setAttribute('role', 'alert');
        var ic = FP.el('div', 'fp-toast-ic'); ic.appendChild(icon(kind === 'success' ? 'check' : 'close'));
        var info = FP.el('div', 'fp-toast-info'); info.appendChild(FP.el('div', 'fp-toast-title', title)); if (message) info.appendChild(FP.el('div', 'fp-toast-msg', message));
        var cl = FP.el('div', 'fp-toast-close'); cl.appendChild(icon('close'));
        t.appendChild(ic); t.appendChild(info); t.appendChild(cl);
        function gone() { if (t.parentNode) t.remove(); }
        t.addEventListener('click', gone);
        box.appendChild(t);
        setTimeout(gone, timeout || 4000);
    };
})(window);
