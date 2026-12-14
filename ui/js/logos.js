// Logótipos dos serviços. Um único sítio: privado/servicos/mapa.json (id -> ficheiro) na pasta da versão privada.
// Sem a pasta (versão pública), ou sem um dos ficheiros, quem chama volta ao que já mostrava (a letra ou o nome).
// O CineTime tem logótipo próprio (ui/img/cinetime.svg), que não depende da pasta privada.
(function (w) {
    'use strict';
    var FP = w.FP, cur = document.currentScript, el = FP.el;
    var CT_ASPECT = 5.08;   // largura/altura de ui/img/cinetime.svg
    var PRIV = cur && cur.src ? new URL('../../privado/servicos/', cur.src).href : '';
    var OWN = cur && cur.src ? { cinemateca: { url: new URL('../img/cinetime.svg', cur.src).href, a: CT_ASPECT } } : {};
    var map = null, waiting = [];

    function done(m) { map = m || {}; var q = waiting; waiting = []; q.forEach(function (f) { f(); }); }
    if (PRIV) {
        try {
            fetch(PRIV + 'mapa.json').then(function (r) { return r.ok ? r.json() : null; }).then(function (j) { done(j); }, function () { done(null); });
        } catch (e) { done(null); }
    } else done(null);

    // { url, a } (a = largura/altura do desenho) ou null
    function find(id) {
        if (OWN[id]) return OWN[id];
        var m = map && map[id];
        return m && m.web ? { url: PRIV + m.web, a: m.a || 1 } : null;
    }
    // chama cb(logo|null) já, se o mapa chegou, ou assim que chegar (o tamanho do sítio é fixo: nada mexe quando o logótipo entra)
    function when(id, cb) {
        if (map) cb(find(id)); else waiting.push(function () { cb(find(id)); });
    }
    // <img> do logótipo; se o ficheiro falhar, onMiss() (a imagem sai)
    function img(lg, onMiss) {
        var i = document.createElement('img');
        i.className = 'fp-lg'; i.alt = ''; i.decoding = 'async'; i.draggable = false;
        i.setAttribute('data-a', String(lg.a)); i.style.aspectRatio = String(lg.a);
        i.onerror = function () { i.remove(); if (onMiss) onMiss(); };
        i.src = lg.url;
        return i;
    }
    // põe o logótipo do serviço em host; sem ele, chama miss(host) (por omissão não faz nada)
    function put(host, id, miss) {
        when(id, function (lg) {
            if (!lg) { if (miss) miss(host); return; }
            host.appendChild(img(lg, function () { if (miss) miss(host); }));
            host.classList.add('has-logo');
        });
    }
    // Peso visual: os desenhos têm proporções e densidades de tinta muito diferentes (a fração da caixa que é tinta: ~0,19 num traço fino como o Disney+, ~0,50 num bloco como o HBO Max),
    // por isso uma altura única, ou uma largura única, deixa uns enormes e outros pequenos. fit() dá a cada logótipo a mesma área ótica, S = √(l·a) corrigida pela densidade (só em parte: DENS_K),
    // e depois limita a altura (hMax) e a largura (wMax). A densidade de cada ficheiro mede-se com tools/logos-medir.py; sem ela usa-se a de referência, e a proporção (a) vem sempre do mapa.
    var DENS = { netflix: .436, globoplay: .355, disney: .187, hbo: .502, paramount: .290, clarovideo: .264, prime: .247, appletv: .422, cinemateca: .35 }, DENS_REF = .34, DENS_K = .2;
    // o: { S: área ótica em px, hMax, wMax } -> { w, h } em px
    function fit(lg, id, o) {
        var a = lg.a > 0 ? lg.a : 1, d = DENS[id] > 0 ? DENS[id] : DENS_REF;
        var h = o.S * Math.pow(DENS_REF / d, DENS_K) / Math.sqrt(a), w = h * a;
        if (h > o.hMax) { h = o.hMax; w = h * a; }
        if (w > o.wMax) { w = o.wMax; h = w / a; }
        return { w: w, h: h };
    }
    FP.logos = { find: find, when: when, img: img, put: put, fit: fit };
})(window);
