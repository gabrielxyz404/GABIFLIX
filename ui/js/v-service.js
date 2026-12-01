// Catálogo de um serviço: Top 10, em alta, brasileiros e uma fila por género (dados de data/<serviço>-home.json).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    function poster(m, n) {
        var b = el('button', 'fp-poster'); b.type = 'button'; b.setAttribute('aria-label', m.name || 'Título'); b.setAttribute('data-fp', 'poster'); b.setAttribute('data-id', m.id);
        b.appendChild(FP.img(m.poster || FP.backdrop(m.id), false));
        if (n) b.appendChild(el('span', 'fp-order', String(n)));
        b.addEventListener('click', function () { FP.openTitle(m); });
        return b;
    }
    function section(title, metas, numbered) {
        if (!metas || !metas.length) return null;
        var s = el('section', 'fp-sec'); s.appendChild(el('h3', 'fp-h', title));
        var r = el('div', 'fp-row'); metas.slice(0, 40).forEach(function (m, i) { r.appendChild(poster(m, numbered ? i + 1 : 0)); });
        s.appendChild(r); return s;
    }

    FP.router.add('servico', function (p) {
        var s = FP.service(p[0]);
        if (!s) return { el: el('main') };
        var page = el('main', 'fp-svcpage'); page.style.setProperty('--fg', s.fg);
        var body = el('div', 'fp-svcbody'); page.appendChild(body);
        body.appendChild(el('p', 'fp-muted', 'A carregar…'));
        FP.data.home(s.id).then(function (h) {
            var parts = h.cine
                ? [section('Nos cinemas', h.cinemas), section('Clássicos', h.classicos), section('Filmes', h.movie), section('Séries', h.series)]
                : [section('Top 10 em alta', h.top10, true), section('Filmes em alta', h.movie), section('Séries em alta', h.series), section('Filmes brasileiros', h.brMovie), section('Séries brasileiras', h.brSeries)]
                    .concat((h.genres || []).map(function (g) { return section(g.title, g.metas); }));
            parts = parts.filter(Boolean);
            if (!parts.length) { body.replaceChildren(el('p', 'fp-muted', 'Nenhum título encontrado.')); return; }
            body.replaceChildren.apply(body, parts);
        }).catch(function () {
            var r = el('div', 'fp-empty'); r.appendChild(el('p', null, 'Não foi possível carregar o catálogo.'));
            var b = el('button', 'fp-btn', 'Tentar de novo'); b.type = 'button'; b.addEventListener('click', FP.router.refresh); r.appendChild(b); body.replaceChildren(r);
        });
        return { el: page };
    });
})(window);
