// Edição pública, «Trailers» (#/trailers): os trailers dos títulos que os addons da pessoa dão. A lista mostra a imagem do título; tocar abre o leitor do YouTube
// inteiro (FP.trailer), sem nada por cima dele. Sem trailers não há entrada no menu.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var FILM = 'M4 6h16v12H4zM10 9.5v5l4.5-2.5z';

    function card(t) {
        var b = el('button', 'fp-pub-trl'); b.type = 'button'; b.setAttribute('data-fp', 'pub-trailer'); b.setAttribute('aria-label', FP.t('Trailer de {n}', { n: t.name }));
        var box = el('span', 'fp-pub-trl-img'); box.appendChild(el('span', 'fp-pub-ph', t.name)); if (t.image) box.appendChild(FP.img(t.image, false));
        var tx = el('span', 'fp-pub-trl-tx'); tx.appendChild(FP.svg(FILM, 18, false, 1.8)); tx.appendChild(el('span', null, t.name));
        b.appendChild(box); b.appendChild(tx);
        b.addEventListener('click', function () { if (!FP.trailer.open(t.yt, t.name)) w.open('https://www.youtube.com/watch?v=' + encodeURIComponent(t.yt), '_blank'); });
        return b;
    }
    function view() {
        var page = el('main', 'fp-pub-trls'); page.setAttribute('data-fp', 'trailers'); var alive = true;
        var msg = el('p', 'fp-pub-empty-s', FP.t('A carregar…')); page.appendChild(msg);
        FP.pub.trailers().then(function (l) {
            if (!alive) return;
            msg.textContent = l.length ? '' : FP.t('Os teus addons não dão trailers.'); msg.hidden = !!l.length;
            l.forEach(function (t) { page.appendChild(card(t)); });
        });
        return { el: page, destroy: function () { alive = false; if (FP.trailer) FP.trailer.close(); } };
    }
    FP.router.add('trailers', view);
    FP.pubTrailers = { icon: FILM };
})(window);
