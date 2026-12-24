// Página não encontrada (rota «notfound»).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    FP.router.add('notfound', function () {
        var no = el('main', 'fp-nf'); no.setAttribute('data-fp', 'notfound');
        var img = el('img'); img.src = '../images/empty.png'; img.alt = '';
        no.appendChild(img); no.appendChild(el('div', 'fp-nf-label', FP.t('Página não encontrada!')));
        return { el: no, route: 'notfound' };
    });
})(window);
