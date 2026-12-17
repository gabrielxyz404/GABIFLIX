// Avisos (toasts) no canto de cima à direita: ícone, título, mensagem e fechar (botão a sério). Região de estado educada (não interrompe o leitor de ecrã); ficam 5 s (erros 7 s), param com o dedo ou o foco por cima.
(function (w) {
    'use strict';
    var FP = w.FP, box = null;
    // ícones de traço (os mesmos do resto da app): X para erro e fechar, visto para sucesso
    function icon(name) { var s = FP.line(name); s.setAttribute('class', 'fp-toast-icon'); return s; }
    FP.toast = function (kind, title, message, timeout) {
        if (!box) { box = FP.el('div', 'fp-toasts'); document.body.appendChild(box); }
        var t = FP.el('div', 'fp-toast is-' + kind); t.setAttribute('role', 'status'); t.setAttribute('aria-live', 'polite'); t.setAttribute('aria-atomic', 'true');
        var ic = FP.el('div', 'fp-toast-ic'); ic.setAttribute('aria-hidden', 'true'); ic.appendChild(icon(kind === 'success' ? 'check' : 'close'));
        var info = FP.el('div', 'fp-toast-info'); info.appendChild(FP.el('div', 'fp-toast-title', title)); if (message) info.appendChild(FP.el('div', 'fp-toast-msg', message));
        var cl = FP.el('button', 'fp-toast-close'); cl.type = 'button'; cl.setAttribute('aria-label', FP.t('Fechar aviso')); cl.appendChild(icon('close'));
        t.appendChild(ic); t.appendChild(info); t.appendChild(cl);
        var timer = 0, left = Math.max(timeout || 0, kind === 'error' ? 7000 : 5000), t0 = 0;
        function gone() { clearTimeout(timer); if (t.parentNode) t.remove(); }
        function run() { t0 = Date.now(); clearTimeout(timer); timer = setTimeout(gone, left); }
        function hold() { clearTimeout(timer); left = Math.max(2000, left - (Date.now() - t0)); }
        t.addEventListener('click', gone);
        cl.addEventListener('click', function (e) { e.stopPropagation(); gone(); });
        t.addEventListener('pointerenter', hold); t.addEventListener('pointerleave', run); t.addEventListener('focusin', hold); t.addEventListener('focusout', run);
        box.appendChild(t); run();
    };
})(window);
