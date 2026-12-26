// FramePlay UI própria: base comum (utilitários, eventos, armazenamento seguro). Código nosso, sem build: scripts clássicos servidos tal como estão.
(function (w) {
    'use strict';
    var FP = w.FP = {};
    var ua = navigator.userAgent;
    FP.app = /GabiFlixApp\/mac/.test(ua) ? 'mac' : (/GabiFlixApp\//.test(ua) ? 'android' : '');
    document.documentElement.setAttribute('data-fp-app', FP.app || 'web');
    // app de Windows: apresenta-se como o Mac (mesmo desenho largo e mesma ponte) com «GabiFlixWin»; só muda as teclas mostradas
    FP.win = /GabiFlixWin/.test(ua);
    FP.kbd = function (k) { return FP.win ? k.replace('\u2318', 'Ctrl+') : k; };
    FP.aria = function (k) { return FP.win ? k.replace('Meta', 'Control') : k; };

    // dados do site (catálogos diários, sinopses em português): pasta ../data/ ao lado desta UI; a versão do endereço muda por dia (o servidor revalida em 10 min)
    FP.DATA = '../data/';
    FP.dataVer = Math.floor(Date.now() / 86400000);
    FP.CINEMETA = 'https://v3-cinemeta.strem.io';
    FP.API_BASE = 'https://frameplay-contas.frameplay-casa.workers.dev/api/';
    // só para os testes automáticos no emulador: ?fpt=http://10.0.2.2:<porta> aponta a conta, os metadados e a sessão para um servidor de teste local
    try {
        var tm = /[?&]fpt=(http:\/\/10\.0\.2\.2:\d+)/.exec(location.search);
        if (tm) { FP.API_BASE = tm[1] + '/api/'; FP.CINEMETA = tm[1]; if (!localStorage.getItem('fp.auth2')) localStorage.setItem('fp.auth2', JSON.stringify({ key: 'fake-auth-key', email: 'tester@example.com' })); if (!sessionStorage.getItem('fp.perfil')) sessionStorage.setItem('fp.perfil', 'perfil-teste'); }
    } catch (e) {}

    // brilho de carregamento só enquanto o cartão está (quase) no ecrã: centenas de capas fora do ecrã a animar gastavam estilo a cada imagem
    // w = FP.visWatcher(); w.watch(no) liga/desliga a classe fp-vis; w.stop() larga tudo (ao sair da vista)
    FP.visWatcher = function () {
        var io = null;
        if ('IntersectionObserver' in w) io = new IntersectionObserver(function (es) { es.forEach(function (e) { e.target.classList.toggle('fp-vis', e.isIntersecting); }); }, { rootMargin: '120px' });
        return {
            watch: function (n) { if (io) io.observe(n); else n.classList.add('fp-vis'); },
            unwatch: function (n) { if (io) io.unobserve(n); },
            stop: function () { if (io) { io.disconnect(); io = null; } }
        };
    };

    FP.el = function (tag, cls, text) {
        var e = document.createElement(tag);
        if (cls) e.className = cls;
        if (text != null) e.textContent = text;
        return e;
    };
    FP.svg = function (d, size, fill, sw) {
        var ns = 'http://www.w3.org/2000/svg', s = document.createElementNS(ns, 'svg'), p = document.createElementNS(ns, 'path');
        s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('width', size); s.setAttribute('height', size); s.setAttribute('aria-hidden', 'true');
        p.setAttribute('d', d);
        if (fill) p.setAttribute('fill', 'currentColor');
        else { p.setAttribute('fill', 'none'); p.setAttribute('stroke', 'currentColor'); p.setAttribute('stroke-width', sw || '2.2'); p.setAttribute('stroke-linecap', 'round'); p.setAttribute('stroke-linejoin', 'round'); }
        s.appendChild(p);
        return s;
    };
    FP.ICON = { play: 'M7 4l13 8-13 8z', info: 'M12 11v6M12 7.2v.1', back: 'M15 5l-7 7 7 7', plus: 'M12 5v14M5 12h14', check: 'M5 12.5l4.5 4.5L19 7.5', menu: 'M4 7h16M4 12h16M4 17h16', close: 'M6 6l12 12M18 6L6 18' };

    // armazenamento do navegador: pode falhar (janela privada, dados bloqueados); a página funciona sem ele
    FP.ls = {
        get: function (k) { try { return localStorage.getItem(k); } catch (e) { return null; } },
        set: function (k, v) { try { localStorage.setItem(k, v); } catch (e) {} },
        del: function (k) { try { localStorage.removeItem(k); } catch (e) {} },
        getJSON: function (k, d) { try { var v = JSON.parse(localStorage.getItem(k)); return v == null ? d : v; } catch (e) { return d; } },
        setJSON: function (k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
    };

    // cache com limite (a mais antiga sai): c = FP.lru(max, aoSair?); c.get(k) (renova), c.set(k, v), c.has(k), c.del(k)
    FP.lru = function (max, onDrop) {
        var m = new Map();
        return {
            get: function (k) { if (!m.has(k)) return undefined; var v = m.get(k); m.delete(k); m.set(k, v); return v; },
            has: function (k) { return m.has(k); },
            set: function (k, v) { m.delete(k); m.set(k, v); while (m.size > max) { var o = m.keys().next().value; m.delete(o); if (onDrop) { try { onDrop(o); } catch (e) {} } } return v; },
            del: function (k) { m.delete(k); }
        };
    };

    // eventos simples entre módulos
    var subs = {};
    FP.on = function (n, f) { (subs[n] = subs[n] || []).push(f); return function () { subs[n] = (subs[n] || []).filter(function (x) { return x !== f; }); }; };
    FP.emit = function (n, a) { (subs[n] || []).slice().forEach(function (f) { try { f(a); } catch (e) { if (w.console) console.warn('FP evento ' + n, e); } }); };

    // ---------- pedidos com tempo-limite ----------
    // Uma ligação pendurada deixava "A carregar…" para sempre: sem erro e sem "Tentar de novo". Aqui o pedido tem limite até chegarem os cabeçalhos
    // (timeout, 7 s por omissão; o descarregamento do corpo, que pode ser lento mas anda, tem o seu: bodyTimeout, 30 s) e, nas leituras, uma nova tentativa
    // (retries; só em falha de rede, tempo-limite ou erro 5xx/429). Quem cancela por fora (signal) nunca é repetido. O erro de tempo-limite chama-se TimeoutError.
    var KNOWN = { timeout: 1, bodyTimeout: 1, retries: 1, retryDelay: 1, strict: 1, signal: 1 };
    function timeoutError() { var e = new Error('Failed to fetch'); e.name = 'TimeoutError'; e.timeout = true; return e; }
    // um pedido (sem repetição): rejeita com TimeoutError se os cabeçalhos não chegarem a tempo; a resposta traz fpAbort() para cortar o corpo
    FP.fetch = function (url, o) {
        o = o || {};
        var init = {}, ctl = typeof AbortController === 'function' ? new AbortController() : null, ext = o.signal, t = 0, onExt = null;
        Object.keys(o).forEach(function (k) { if (!KNOWN[k]) init[k] = o[k]; });
        if (ctl) {
            init.signal = ctl.signal;
            if (ext) { if (ext.aborted) ctl.abort(); else { onExt = function () { ctl.abort(); }; ext.addEventListener('abort', onExt); } }
        }
        function done() { clearTimeout(t); if (onExt) ext.removeEventListener('abort', onExt); }
        return new Promise(function (resolve, reject) {
            t = setTimeout(function () { if (ctl) ctl.abort(); reject(timeoutError()); }, o.timeout || 7000);
            fetch(url, init).then(function (r) { clearTimeout(t); if (onExt) ext.removeEventListener('abort', onExt); if (ctl) r.fpAbort = function () { ctl.abort(); }; resolve(r); }, function (e) { done(); reject(e); });
        });
    };
    function readJSON(r, ms) {
        return new Promise(function (resolve, reject) {
            var t = setTimeout(function () { try { if (r.fpAbort) r.fpAbort(); } catch (e) {} reject(timeoutError()); }, ms);
            r.json().then(function (v) { clearTimeout(t); resolve(v); }, function (e) { clearTimeout(t); reject(e); });
        });
    }
    // pedido de JSON: HTTP != 2xx é erro (strict:false deixa passar para a API da conta, que responde 200 com o erro dentro)
    FP.fetchJSON = function (url, o) {
        o = o || {};
        var retries = o.retries != null ? o.retries : 1, strict = o.strict !== false, gap = o.retryDelay || 400;
        function run(n) {
            return FP.fetch(url, o).then(function (r) {
                if (strict && !r.ok) { var e = new Error('HTTP ' + r.status); e.status = r.status; throw e; }
                return readJSON(r, o.bodyTimeout || 30000);
            }).catch(function (e) {
                var again = n < retries && !(o.signal && o.signal.aborted) && (!e.status || e.status >= 500 || e.status === 429);
                if (!again) throw e;
                return new Promise(function (ok) { setTimeout(ok, gap); }).then(function () { return run(n + 1); });
            });
        }
        return run(0);
    };
    FP.json = function (url, o) { return FP.fetchJSON(url, o); };
    FP.phone = function () { return w.innerWidth <= 700 * (FP.scale || 1); };
    // formato da janela: «phone» (<= 700 px), «tablet» (app Android ou ecrã de toque, acima de 700 px) ou «desktop» (Mac e rato); o CSS usa html[data-fp-form] para o tablet reaproveitar o desenho largo do Mac
    FP.form = function () {
        if (FP.phone()) return 'phone';
        if (FP.app === 'mac') return 'desktop';
        var touch = false; try { touch = !!(w.matchMedia && w.matchMedia('(pointer: coarse)').matches); } catch (e) {}
        return FP.app === 'android' || touch ? 'tablet' : 'desktop';
    };
    (function () {
        var cur = '';
        function setForm() { var f = FP.form(); if (f !== cur) { cur = f; document.documentElement.setAttribute('data-fp-form', f); } }
        setForm(); w.addEventListener('resize', setForm); w.addEventListener('orientationchange', setForm);
    })();
    FP.hasNative = function () { return !!((w.FramePlayNative || w.GabiFlixNative) && typeof (w.FramePlayNative || w.GabiFlixNative).playSession === 'function'); };
    FP.today = function () { return new Date().toISOString().slice(0, 10); };

    // serviços de streaming (com as cores de cada um)
    FP.SERVICES = [
        { id: 'netflix', name: 'Netflix', short: 'Netflix', color: '#e50914', fg: '#FF6B73', bg: '#2A0C10' },
        { id: 'disney', name: 'Disney+', short: 'Disney+', color: '#3aa3ff', fg: '#6FB6FF', bg: '#0A1A38' },
        { id: 'prime', name: 'Prime Video', short: 'Prime', color: '#1ba8e0', fg: '#4FD1E8', bg: '#0A2A2C' },
        { id: 'hbo', name: 'HBO Max', short: 'HBO Max', color: '#a36bff', fg: '#B98CFF', bg: '#1C0F38' },
        { id: 'appletv', name: 'Apple TV+', short: 'Apple TV+', color: '#f5f5f7', fg: '#F4F4F6', bg: '#202027' },
        { id: 'paramount', name: 'Paramount+', short: 'Paramount+', color: '#2f7dff', fg: '#5B9BFF', bg: '#0A1A44' },
        { id: 'globoplay', name: 'Globoplay', short: 'Globoplay', color: '#c8d23a', fg: '#E3D25A', bg: '#26240C' },
        { id: 'clarovideo', name: 'Claro Video', short: 'Claro', color: '#ff2a2a', fg: '#FF6B5E', bg: '#2C110E' },
        { id: 'cinemateca', name: 'CineTime', short: 'CineTime', color: '#e9c46a', fg: '#E7C07A', bg: '#2A2213' }
    ];
    FP.service = function (id) { return FP.SERVICES.filter(function (s) { return s.id === id; })[0] || null; };
    // Definições > «Serviços no Início»: quais aparecem e por que ordem, neste aparelho e por perfil. Um serviço novo entra no fim, ligado
    function svcKey() { return 'fp.ini.svc.' + ((FP.profiles && FP.profiles.id()) || ''); }
    FP.homeServices = {
        all: function () {
            var v = FP.ls.getJSON(svcKey()) || {}, order = v.order || [], off = v.off || [];
            var at = function (s) { var i = order.indexOf(s.id); return i < 0 ? order.length + FP.SERVICES.indexOf(s) : i; };
            var l = FP.SERVICES.slice().sort(function (a, b) { return at(a) - at(b); }).map(function (s) { return { s: s, on: off.indexOf(s.id) < 0 }; });
            if (!l.some(function (x) { return x.on; })) l.forEach(function (x) { x.on = true; });
            return l;
        },
        save: function (l) { FP.ls.setJSON(svcKey(), { order: l.map(function (x) { return x.s.id; }), off: l.filter(function (x) { return !x.on; }).map(function (x) { return x.s.id; }) }); },
        visible: function () { return FP.homeServices.all().filter(function (x) { return x.on; }).map(function (x) { return x.s; }); }
    };

    // imagem com esmaecer ao chegar; se falhar tenta a alternativa e depois desiste (o cartão fica sem imagem, não partido)
    FP.img = function (src, eager, fallback) {
        var img = document.createElement('img');
        img.alt = ''; img.decoding = 'async';
        if (eager) img.setAttribute('fetchpriority', 'high'); else img.loading = 'lazy';
        img.onload = function () { img.classList.add('is-ready'); };
        img.onerror = function () {
            if (fallback && fallback !== img.getAttribute('src')) { var f = fallback; fallback = ''; img.src = FP.leve(f); return; }
            img.remove();
        };
        if (src) img.src = FP.leve(src); else img.remove();
        return img;
    };
    /* As capas e as fotos do JustWatch vêm em JPEG, mas o mesmo endereço também as dá em formatos leves (medido: capa 62 KB, 23 KB em AVIF; foto do destaque 331 KB, 194 KB em WebP).
       As fotos grandes ficam em WebP, porque em AVIF perdiam detalhe. O endereço de origem (o que se guarda na conta e o que a TV lê) nunca muda: só o que vai para o <img>.
       O AVIF só se usa depois de este aparelho provar que o abre (fica anotado; até lá, WebP). */
    var AVIF = false; try { AVIF = localStorage.getItem('fp.avif') === '1'; } catch (e) {}
    (function () { if (AVIF) return; var t = new Image(); t.onload = function () { if (t.width === 1 || t.width === 2) { AVIF = true; try { localStorage.setItem('fp.avif', '1'); } catch (e) {} } };
        t.src = 'data:image/avif;base64,AAAAIGZ0eXBhdmlmAAAAAGF2aWZtaWYxbWlhZk1BMUIAAADybWV0YQAAAAAAAAAoaGRscgAAAAAAAAAAcGljdAAAAAAAAAAAAAAAAGxpYmF2aWYAAAAADnBpdG0AAAAAAAEAAAAeaWxvYwAAAABEAAABAAEAAAABAAABGgAAAB0AAAAoaWluZgAAAAAAAQAAABppbmZlAgAAAAABAABhdjAxQ29sb3IAAAAAamlwcnAAAABLaXBjbwAAABRpc3BlAAAAAAAAAAIAAAACAAAAEHBpeGkAAAAAAwgICAAAAAxhdjFDgQ0MAAAAABNjb2xybmNseAACAAIAAYAAAAAXaXBtYQAAAAAAAAABAAEEAQKDBAAAACVtZGF0EgAKCBgANogQEAwgMg8f8D///8WfhwB8+ErK42A='; })();
    var JW = /^(https:\/\/images\.justwatch\.com\/(poster|backdrop)\/\d+\/s\d+\/img)$/;
    FP.leve = function (u) { var m = typeof u === 'string' && JW.exec(u); return m ? m[1] + (m[2] === 'poster' && AVIF ? '.avif' : '.webp') : u; };
    // no telemóvel vê-se uma fatia ao alto: usa-se a foto mais nítida (hd) e o ponto que apanha as caras (fx, de 0 a 100), medidos por tools/fotos-destaque.py. No tablet e no computador a foto vê-se toda: «background» já é a melhor foto larga
    FP.fotoDe = function (m) { return (m && window.innerWidth <= 700 && /^https:\/\//.test(m.hd || '') && m.hd) || ''; };
    // o cartaz grande (cz) das sugestões da Início, para o telemóvel e o tablet ao alto: já nasce ao alto, por isso enche a largura sem cortar nada dos lados
FP.cartazDe = function (m) {
        if (!m || !(window.innerWidth <= 700 || window.innerHeight > window.innerWidth * 1.1) || !/^https:\/\//.test(m.cz || '')) return '';
        return window.innerWidth > 700 ? m.cz.replace(/^(https:\/\/image\.tmdb\.org\/t\/p\/)w1280\//, '$1w1920/') : m.cz;   // tablet ao alto: 1600 pontos ou mais de largura
    };
    // a foto larga de um destaque em ecrã grande: as que ainda não foram medidas pedem-se ao menos no tamanho maior (o JustWatch dá 1440 de origem e também tem 1920)
    FP.grande = function (u) { return u && window.innerWidth > 700 ? u.replace(/^(https:\/\/images\.justwatch\.com\/backdrop\/\d+\/)s\d+(\/img)/, '$1s1920$2') : u; };
    FP.foca = function (im, m, foto) { im.style.objectPosition = foto && m && foto === m.hd && m.fx >= 0 && m.fx <= 100 ? m.fx + '% 25%' : ''; };
    // se a versão leve falhar, volta-se ao JPEG de sempre antes de quem a pediu dar por ela
    window.addEventListener('error', function (e) {
        var t = e.target, m = t && t.tagName === 'IMG' && /^(https:\/\/images\.justwatch\.com\/.*\/img)\.(avif|webp)$/.exec(t.getAttribute('src') || '');
        if (m) { e.stopImmediatePropagation(); t.src = m[1]; }
    }, true);
    /* As pontas de uma fila que desliza desvanecem-se (css/pontas.css) só do lado em que ainda há mais para ver. Quem diz o que se vê é o browser (a primeira e a última peça,
       vistas de dentro da fila): nada corre a cada passo da rolagem nem se mede a página. As filas enchem-se depois de criadas, por isso as peças confirmam-se quando mudam. */
    FP.pontas = function (fila, dona) {
        if (!('IntersectionObserver' in window) || !('MutationObserver' in window)) return fila;
        var a = null, z = null, io = null;
        var onde = dona || fila; onde.classList.add(dona ? 'fp-pontas-cor' : 'fp-pontas');   // com «dona» (a secção de fundo liso) é um degradê por cima da fila; sem ela, uma máscara na própria fila
        function escolhe() {
            var x = fila.firstElementChild, y = fila.lastElementChild; if (x === a && y === z) return;
            if (!io) io = new IntersectionObserver(function (es) {
                es.forEach(function (e) { if (!e.rootBounds || !e.rootBounds.width) return; var falta = e.intersectionRatio < 0.97; if (e.target === a) onde.classList.toggle('tem-antes', falta); if (e.target === z) onde.classList.toggle('tem-depois', falta); });
            }, { root: fila, rootMargin: '400px 0px', threshold: [0, 0.97] });
            io.disconnect(); a = x; z = y; if (a) io.observe(a); if (z && z !== a) io.observe(z);
        }
        new MutationObserver(escolhe).observe(fila, { childList: true }); escolhe();
        return fila;
    };
    FP.bigPoster = function (u) {
        return u ? u.replace(/(images\.justwatch\.com\/poster\/\d+\/)s\d+(\/img)/, '$1s718$2').replace(/(images\.metahub\.space\/poster\/)(small|medium)(\/)/, '$1large$3') : u;
    };
    FP.backdrop = function (id, size) { return /^tt\d+/.test(id || '') ? 'https://images.metahub.space/background/' + (size || 'medium') + '/' + encodeURIComponent(id) + '/img' : ''; };
})(window);
