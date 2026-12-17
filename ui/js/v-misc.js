// Página não encontrada (qualquer endereço que a app não conhece).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    FP.router.add('notfound', function () {
        var page = el('main', 'fp-nf'), im = el('img'); im.src = '../images/empty.png'; im.alt = ' ';
        page.appendChild(im); page.appendChild(el('div', 'fp-nf-label', FP.t('Página não encontrada!')));
        return { el: page, route: 'notfound', destroy: function () {} };
    });
})(window);
