// Avisos da edição pública: uma faixa em baixo, ao centro, uma de cada vez. FP.toast(tipo, título, mensagem, tempo mínimo).
(function (w) {
    'use strict';
    var FP = w.FP, atual = null, fim = 0;
    function fechar() { clearTimeout(fim); if (atual) atual.remove(); atual = null; }
    FP.toast = function (tipo, titulo, mensagem, minimo) {
        fechar();
        var dura = Math.max(minimo || 0, tipo === 'error' ? 7000 : 5000);
        var a = atual = FP.el('div', 'fp-av is-' + tipo); a.setAttribute('role', 'status');
        var txt = FP.el('div', 'fp-av-txt'); txt.appendChild(FP.el('strong', null, titulo)); if (mensagem) txt.appendChild(FP.el('span', null, mensagem));
        var x = FP.el('button', 'fp-av-x'); x.type = 'button'; x.setAttribute('aria-label', FP.t('Fechar aviso')); x.appendChild(FP.line('close', 18)); x.addEventListener('click', fechar);
        a.appendChild(txt); a.appendChild(x);
        function contar() { clearTimeout(fim); fim = setTimeout(fechar, dura); }
        function parar() { clearTimeout(fim); }
        a.addEventListener('pointerenter', parar); a.addEventListener('pointerleave', contar); a.addEventListener('focusin', parar); a.addEventListener('focusout', contar);
        document.body.appendChild(a); contar();
    };
})(window);
