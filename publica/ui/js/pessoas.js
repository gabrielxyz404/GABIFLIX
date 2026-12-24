// Edição pública: sem fotos de pessoas de fontes externas (cada imagem tem a sua própria licença). Mesma forma que o js/pessoas.js da privada.
(function (w) {
    'use strict';
    w.FP.people = {
        isPerson: function () { return false; },
        key: function (n) { return String(n || '').trim().toLowerCase(); },
        cached: function () { return ''; }, resolve: function () {}, hint: function () {}
    };
})(window);
