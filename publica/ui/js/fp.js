// Utilitários da app. É o primeiro script a correr: cria window.FP, que os outros completam.
(function (w) {
    'use strict';
    var FP = w.FP = w.FP || {};
    var doc = w.document || document, nav = w.navigator || navigator;
    var ua = String(nav.userAgent || '');
    var raiz = doc.documentElement;

    // ====================== aparelho ======================
    FP.app = ua.indexOf('GabiFlixApp/mac') >= 0 ? 'mac' : ua.indexOf('GabiFlixApp/') >= 0 ? 'android' : '';
    FP.win = ua.indexOf('GabiFlixWin') >= 0;
    raiz.setAttribute('data-fp-app', FP.app || 'web');
    FP.kbd = function (t) { return FP.win ? String(t).replace(/\u2318/g, 'Ctrl+') : t; };
    FP.aria = function (t) { return FP.win ? String(t).replace(/Meta/g, 'Control') : t; };

    // ====================== valores da edição (a montagem troca os dois textos) ======================
    FP.API_BASE = '__FP_CONTAS_API__'; FP.TMDB_URL = '__FP_TMDB__';
    var cinemeta;
    Object.defineProperty(FP, 'CINEMETA', {
        enumerable: true, configurable: true,
        get: function () { return cinemeta !== undefined ? cinemeta : FP.metaBase ? FP.metaBase() : ''; },
        set: function (v) { cinemeta = v; }
    });
    FP.DATA = '../data/';
    FP.dataVer = Math.floor(Date.now() / 864e5);
    FP.SERVICES = [];
    FP.service = function (id) { return FP.SERVICES.filter(function (s) { return s.id === id; })[0] || null; };
    FP.backdrop = function () { return ''; };
    FP.bigPoster = function (u) { return u; };

    // só para as provas no emulador: um servidor de mentira na máquina que o hospeda (o endereço é fixo, de propósito)
    (function () {
        var m = /[?&]fpt=([^&#]+)/.exec(String((w.location && w.location.search) || ''));
        if (!m) return;
        var base = '';
        try { base = decodeURIComponent(m[1]); } catch (e) { return; }
        if (!/^http:\/\/10\.0\.2\.2:\d{1,5}$/.test(base)) return;
        FP.API_BASE = base + '/api/';
        FP.CINEMETA = base;
        try { if (!w.localStorage.getItem('fp.auth2')) w.localStorage.setItem('fp.auth2', JSON.stringify({ key: 'fake-auth-key', email: 'tester@example.com' })); } catch (e) {}
        try { if (!w.sessionStorage.getItem('fp.perfil')) w.sessionStorage.setItem('fp.perfil', 'perfil-teste'); } catch (e) {}
    })();

    // ====================== DOM ======================
    FP.el = function (tag, classe, texto) {
        var n = doc.createElement(tag);
        if (classe) n.className = classe;
        if (texto !== undefined && texto !== null) n.textContent = texto;
        return n;
    };
    var SVG = 'http://www.w3.org/2000/svg';
    FP.svg = function (caminho, tamanho, cheio, traco) {
        var s = doc.createElementNS(SVG, 'svg'), p = doc.createElementNS(SVG, 'path');
        s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('aria-hidden', 'true');
        if (tamanho) { s.setAttribute('width', tamanho); s.setAttribute('height', tamanho); }
        p.setAttribute('d', caminho);
        if (cheio) p.setAttribute('fill', 'currentColor');
        else {
            p.setAttribute('fill', 'none'); p.setAttribute('stroke', 'currentColor'); p.setAttribute('stroke-width', traco || 2.2);
            p.setAttribute('stroke-linecap', 'round'); p.setAttribute('stroke-linejoin', 'round');
        }
        s.appendChild(p);
        return s;
    };
    FP.ICON = {
        play: 'M8 5.2v13.6L19 12z',
        info: 'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 11v5.5M12 7.6h.01',
        back: 'M19 12H5.5M11 6l-6 6 6 6',
        plus: 'M12 5v14M5 12h14',
        check: 'M4.8 12.5 9.8 17.5 19.2 7.2',
        menu: 'M4 7h16M4 12h16M4 17h16',
        close: 'M6 6l12 12M18 6 6 18'
    };
    FP.img = function (src, ansiosa, alternativa) {
        var i = doc.createElement('img'), outra = alternativa && alternativa !== src ? alternativa : '';
        i.alt = ''; i.setAttribute('decoding', 'async');
        if (ansiosa) i.setAttribute('fetchpriority', 'high'); else i.setAttribute('loading', 'lazy');
        i.addEventListener('load', function () { i.classList.add('is-ready'); });
        i.addEventListener('error', function () {
            if (outra) { var o = outra; outra = ''; i.src = o; }
            else i.remove();
        });
        if (src) i.src = src;
        else if (outra) { i.src = outra; outra = ''; }
        else setTimeout(function () { i.remove(); }, 0);   // quem chama só o junta à página depois deste retorno
        return i;
    };
    // põe «fp-vis» enquanto o nó está perto do ecrã (os brilhos de carregamento só se animam então)
    FP.visWatcher = function () {
        var io = w.IntersectionObserver ? new w.IntersectionObserver(function (l) {
            l.forEach(function (e) { e.target.classList.toggle('fp-vis', e.isIntersecting); });
        }, { rootMargin: '120px' }) : null;
        return {
            watch: function (n) { if (io) io.observe(n); else n.classList.add('fp-vis'); },
            unwatch: function (n) { if (io) io.unobserve(n); n.classList.remove('fp-vis'); },
            stop: function () { if (io) io.disconnect(); }
        };
    };

    // ====================== guardar ======================
    var ls = FP.ls = {
        get: function (k) { try { return w.localStorage.getItem(k); } catch (e) { return null; } },
        set: function (k, v) { try { w.localStorage.setItem(k, v); } catch (e) {} },
        del: function (k) { try { w.localStorage.removeItem(k); } catch (e) {} },
        getJSON: function (k, omissao) {
            var s = ls.get(k);
            if (s === null || s === undefined) return omissao;
            try { return JSON.parse(s); } catch (e) { return omissao; }
        },
        setJSON: function (k, v) { try { ls.set(k, JSON.stringify(v)); } catch (e) {} }
    };
    FP.lru = function (max, aoSair) {
        var m = new Map();
        return {
            get: function (k) {
                if (!m.has(k)) return undefined;
                var v = m.get(k); m.delete(k); m.set(k, v);
                return v;
            },
            set: function (k, v) {
                m.delete(k); m.set(k, v);
                while (m.size > max) {
                    var velha = m.keys().next().value;
                    m.delete(velha);
                    if (aoSair) try { aoSair(velha); } catch (e) {}
                }
                return v;
            },
            has: function (k) { return m.has(k); },
            del: function (k) { return m.delete(k); }
        };
    };

    // ====================== eventos ======================
    var ouvintes = {};
    FP.on = function (nome, f) {
        (ouvintes[nome] = ouvintes[nome] || []).push(f);
        return function () {
            var l = ouvintes[nome] || [], i = l.indexOf(f);
            if (i >= 0) l.splice(i, 1);
        };
    };
    FP.emit = function (nome, dado) {
        (ouvintes[nome] || []).slice().forEach(function (f) {
            try { f(dado); } catch (e) { if (w.console) w.console.warn(e); }
        });
    };

    // ====================== pedidos ======================
    var PROPRIAS = { timeout: 1, bodyTimeout: 1, retries: 1, retryDelay: 1, strict: 1, signal: 1 };
    function erroDeTempo() {
        var e = new Error('Failed to fetch');
        e.name = 'TimeoutError'; e.timeout = true;
        return e;
    }
    function cancelado() {
        var e = new Error('The operation was aborted.');
        e.name = 'AbortError';
        return e;
    }
    FP.fetch = function (url, opcoes) {
        opcoes = opcoes || {};
        var init = {}, fora = opcoes.signal, ctl = typeof AbortController === 'function' ? new AbortController() : null;
        Object.keys(opcoes).forEach(function (k) { if (!PROPRIAS[k]) init[k] = opcoes[k]; });
        if (ctl) init.signal = ctl.signal;
        function cortar() { if (ctl) ctl.abort(); }
        return new Promise(function (ok, falha) {
            if (fora && fora.aborted) { falha(cancelado()); return; }
            var t = setTimeout(function () { falha(erroDeTempo()); cortar(); }, opcoes.timeout === undefined ? 7000 : opcoes.timeout);
            if (fora) fora.addEventListener('abort', function () { clearTimeout(t); falha(cancelado()); cortar(); }, { once: true });
            var pedido;
            try { pedido = fetch(url, init); } catch (e) { clearTimeout(t); falha(e); return; }
            pedido.then(function (r) {
                clearTimeout(t);
                r.fpAbort = cortar;
                ok(r);
            }, function (e) { clearTimeout(t); falha(e); });
        });
    };
    function corpo(r, limite) {
        return new Promise(function (ok, falha) {
            var t = setTimeout(function () { falha(erroDeTempo()); if (r.fpAbort) r.fpAbort(); }, limite);
            r.json().then(function (d) { clearTimeout(t); ok(d); }, function (e) {
                clearTimeout(t);
                if (e && !e.status && !r.ok) e.status = r.status;
                falha(e);
            });
        });
    }
    FP.fetchJSON = function (url, opcoes) {
        opcoes = opcoes || {};
        var fora = opcoes.signal, restam = opcoes.retries === undefined ? 1 : opcoes.retries;
        function tenta() {
            return FP.fetch(url, opcoes).then(function (r) {
                if (opcoes.strict !== false && !r.ok) {
                    var e = new Error('HTTP ' + r.status);
                    e.status = r.status;
                    if (r.fpAbort) r.fpAbort();
                    throw e;
                }
                return corpo(r, opcoes.bodyTimeout || 30000);
            }).catch(function (e) {
                var repete = restam > 0 && !(fora && fora.aborted) && (!e || !e.status || e.status >= 500 || e.status === 429);
                if (!repete) throw e;
                restam--;
                return new Promise(function (ok) { setTimeout(ok, opcoes.retryDelay === undefined ? 400 : opcoes.retryDelay); }).then(function () {
                    if (fora && fora.aborted) throw e;
                    return tenta();
                });
            });
        }
        return tenta();
    };
    FP.json = FP.fetchJSON;

    // ====================== ecrã ======================
    FP.phone = function () { return w.innerWidth <= 700 * (FP.scale || 1); };
    FP.form = function () {
        if (FP.phone()) return 'phone';
        if (FP.app === 'mac') return 'desktop';
        if (FP.app === 'android' || (w.matchMedia && w.matchMedia('(pointer: coarse)').matches)) return 'tablet';
        return 'desktop';
    };
    function marcaForma() { raiz.setAttribute('data-fp-form', FP.form()); }
    marcaForma();
    if (w.addEventListener) { w.addEventListener('resize', marcaForma); w.addEventListener('orientationchange', marcaForma); }

    FP.hasNative = function () {
        var p = w.FramePlayNative || w.GabiFlixNative;
        return !!(p && p.playSession);
    };
    FP.today = function () { return new Date().toISOString().slice(0, 10); };
})(window);
