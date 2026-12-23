// «Ler capa» (só telemóvel Android): a app abre a câmara, lê o título no próprio aparelho e entrega-o aqui em window.gfCover. Daqui para a frente é a pesquisa
// de sempre: um só título que bate bem abre a ficha; com dúvida mostra até 3; sem nada, o ecrã «Não reconheci a capa».
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, read = '';

    function native() { var N = w.FramePlayNative || w.GabiFlixNative; return FP.app === 'android' && N && typeof N.lerCapa === 'function' ? N : null; }
    function supported() { var N = native(); return !!(N && N.temCapa()); }

    function open() {
        var N = native(); if (!N) return;
        N.lerCapa(JSON.stringify({
            title: FP.t('Ler capa'), reading: FP.t('A ler…'), readingOf: FP.t('A ler:'), hint: FP.t('Aponta ao cartaz ou à capa. A ficha abre sozinha.'),
            weak: FP.t('Pouca luz ou capa tremida'), write: FP.t('Escrever o nome'), close: FP.t('Fechar'),
            denied: FP.t('Sem acesso à câmara não consigo ler a capa. Podes permitir nas definições do telemóvel.'), settings: FP.t('Abrir definições')
        }));
    }

    function button() {
        var b = el('button', 'fp-cover-btn'); b.type = 'button'; b.setAttribute('aria-label', FP.t('Ler capa')); b.setAttribute('data-fp', 'cover-open');
        var ns = 'http://www.w3.org/2000/svg', sv = document.createElementNS(ns, 'svg'), pa = document.createElementNS(ns, 'path');
        sv.setAttribute('viewBox', '0 0 24 24'); sv.setAttribute('aria-hidden', 'true');
        pa.setAttribute('d', 'M4 8h3l1.6-2.2h6.8L17 8h3v11H4zM12 10.2a3.3 3.3 0 1 0 0 6.6 3.3 3.3 0 0 0 0-6.6z');
        sv.appendChild(pa); b.appendChild(sv); b.addEventListener('click', open); return b;
    }

    function write() {
        FP.router.go('#/search');
        setTimeout(function () { if (FP.searchInput) FP.searchInput.focus(); }, 150);
    }

    // o que a câmara devolve: {title} lido, {failed} (não conseguiu ler) ou {write} («Escrever o nome»)
    w.gfCover = function (r) {
        if (!r) return;
        if (r.write) { write(); return; }
        read = String(r.title || '').trim().slice(0, 80);
        if (location.hash === '#/capa') FP.router.refresh(); else location.hash = '#/capa';
    };

    // semelhança entre o que se leu e um nome (0..1): igual, ou quase (distância de edição); os espaços não contam (a leitura junta e separa letras)
    function sim(a, b) {
        a = a.replace(/ /g, ''); b = b.replace(/ /g, '');
        if (!a || !b) return 0;
        if (a === b) return 1;
        var row = [], i, j;
        for (j = 0; j <= b.length; j++) row[j] = j;
        for (i = 1; i <= a.length; i++) {
            var diag = row[0]; row[0] = i;
            for (j = 1; j <= b.length; j++) { var t = row[j]; row[j] = Math.min(t + 1, row[j - 1] + 1, diag + (a[i - 1] === b[j - 1] ? 0 : 1)); diag = t; }
        }
        return 1 - row[b.length] / Math.max(a.length, b.length);
    }
    // {open: título} quando só um bate bem; {choose: [até 3]} na dúvida; {} sem nada parecido. A ordem da pesquisa (os populares primeiro) desempata
    function match(title, items, alt) {
        var k = FP.titleKey(title);
        var scored = items.map(function (m, i) {
            var names = (alt && alt[m.id]) || [FP.titleKey(m.name || '')];
            return { m: m, i: i, s: Math.max.apply(null, names.map(function (n) { var s = sim(k, n); return s < 1 && k.length < 6 ? Math.min(s, 0.8) : s; })) };
        }).sort(function (a, b) { return b.s - a.s || a.i - b.i; });
        var good = scored.filter(function (x) { return x.s >= 0.9; });
        if (good.length === 1) return { open: good[0].m };
        var near = (good.length ? good : scored.filter(function (x) { return x.s >= 0.6; })).slice(0, 3);
        return near.length ? { choose: near.map(function (x) { return x.m; }) } : {};
    }

    function href(m) { return '#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id); }
    function action(text, cls, fn, id) { var b = el('button', 'fp-cv-btn ' + cls, text); b.type = 'button'; b.setAttribute('data-fp', id); b.addEventListener('click', fn); return b; }
    function row(m) {
        var a = el('a', 'fp-cv-row'); a.href = href(m); a.setAttribute('data-fp', 'cover-choice');
        var img = el('img'), urls = FP.posterChain(m); img.alt = '';
        img.onerror = function () { var u = urls.shift(); if (u) img.src = u; else img.style.visibility = 'hidden'; };
        img.onerror();
        var t = el('span', 'fp-cv-row-t'); t.appendChild(el('span', 'fp-cv-row-n', FP.nm(m)));
        var y = String(m.releaseInfo || m.year || '').slice(0, 4);
        t.appendChild(el('span', 'fp-cv-row-s', FP.t(m.type === 'series' ? 'Série' : 'Filme') + (y ? ' · ' + y : '')));
        a.appendChild(img); a.appendChild(t); return a;
    }
    function failed(box) {
        box.replaceChildren(el('h1', 'fp-cv-h', FP.t('Não reconheci a capa')), el('p', 'fp-cv-p', FP.t('Aproxima, evita reflexos e mostra o título inteiro.')));
        var lab = el('label', 'fp-cv-label', FP.t('Ou escreve o nome')), inp = el('input', 'fp-cv-input');
        inp.type = 'text'; inp.value = read; inp.setAttribute('data-fp', 'cover-name'); lab.appendChild(inp);
        function go() { if (inp.value.trim()) FP.searchGo(inp.value.trim()); else inp.focus(); }
        inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); go(); } });
        box.appendChild(lab);
        if (supported()) box.appendChild(action(FP.t('Tentar outra vez'), 'is-primary', open, 'cover-retry'));
        box.appendChild(action(FP.t('Procurar pelo nome'), '', go, 'cover-search'));
    }

    FP.router.add('capa', function () {
        var page = el('main', 'fp-cv'), box = el('div', 'fp-cv-box'), alive = true, title = read;
        page.appendChild(box); box.setAttribute('aria-live', 'polite');
        if (!title) failed(box);
        else {
            box.appendChild(el('p', 'fp-cv-p', FP.t('A procurar «{t}»…', { t: title })));
            FP.searchOnce(title).then(function (r) {
                if (!alive) return;
                var m = match(title, r.items, r.alt);
                if (m.open) { read = ''; location.replace(href(m.open)); return; }   // replace: o Voltar da ficha leva à pesquisa, não a este ecrã
                if (!m.choose) { failed(box); return; }
                box.replaceChildren(el('h1', 'fp-cv-h', FP.t('Qual destes é?')), el('p', 'fp-cv-p', FP.t('Li «{t}»', { t: title })));
                m.choose.forEach(function (x) { box.appendChild(row(x)); });
                box.appendChild(action(FP.t('Nenhum, tirar outra'), '', open, 'cover-none'));
            }).catch(function () { if (alive) failed(box); });
        }
        return { el: page, destroy: function () { alive = false; } };
    });

    FP.cover = { supported: supported, button: button, open: open, match: match };
})(window);
