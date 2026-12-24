// Rotas por «#/nome/parte/…?consulta». Cada vista regista uma fábrica que devolve { el, destroy?, update?, shown?, route? }.
(function (w) {
    'use strict';
    var FP = w.FP, doc = w.document;
    var fabricas = {}, rolagens = {}, caixa = null, vista = null, caminho = null, volta = 0;
    var COMO_INICIO = { metadetails: 1, intro: 1, continuewatching: 1, discover: 1 };

    function parte(s) { try { return decodeURIComponent(s); } catch (e) { return s; } }
    function ler(hash) {
        var h = String(hash || '').replace(/^#\/?/, ''), q = h.indexOf('?');
        var c = (q < 0 ? h : h.slice(0, q)).replace(/\/+$/, ''), partes = c ? c.split('/').map(parte) : [];
        return { caminho: c, nome: partes.shift() || '', partes: partes, consulta: q < 0 ? '' : h.slice(q + 1) };
    }
    function iguais(a, b) { return a === b || ((a === '' || a === '#') && (b === '#/' || b === '#')) || (a === '#/' && b === ''); }

    // uma ligação para instalar um addon (?addon=…) leva sempre aos Addons
    function ligacaoDeAddon() {
        var l = w.location, hash = String(l.hash || ''), pagina = new URLSearchParams(l.search || ''), r = ler(hash);
        var daPagina = pagina.get('addon'), daRota = new URLSearchParams(r.consulta).get('addon');
        if (!daPagina && !daRota) return;
        if (!daPagina && r.nome === 'addons') return;
        var novo = /^#\/addons\?addon=/.test(hash) ? hash : '#/addons?addon=' + encodeURIComponent(daRota || daPagina);
        pagina['delete']('addon');
        var q = pagina.toString();
        w.history.replaceState(null, '', l.pathname + (q ? '?' + q : '') + novo);
    }

    // para onde desviar, se a rota não pode abrir assim
    function guarda(r) {
        var api = FP.api;
        if (!api) return '';
        var sessao = api.signedIn();
        if (r.nome === 'login' && sessao && !(api.local && api.local())) return '#/';
        if (r.nome === 'perfis' && !sessao) return '#/login';
        if (sessao && FP.profiles && !FP.profiles.id() && r.nome !== 'perfis' && r.nome !== 'login') {
            FP.profiles.after = w.location.hash;
            return '#/perfis';
        }
        return '';
    }

    function desfazer() {
        if (!vista) return;
        if (vista.destroy) try { vista.destroy(); } catch (e) { if (w.console) w.console.warn(e); }
        vista = null;
    }
    function fabrica(nome, partes) {
        var f = fabricas[nome];
        return f ? f(partes) : null;
    }

    function desenhar() {
        if (!caixa) return;
        ligacaoDeAddon();
        var r = ler(w.location.hash);
        if (r.caminho === caminho && vista && vista.update && vista.update()) return;
        var meu = ++volta;
        if (caminho !== null && vista) rolagens[caminho] = w.scrollY || 0;
        desfazer();
        caminho = r.caminho;
        if (COMO_INICIO[r.nome]) r = { caminho: r.caminho, nome: '', partes: [], consulta: '' };
        var desvio = guarda(r);
        if (desvio) { caminho = null; w.location.replace(desvio); return; }
        var v = fabrica(r.nome, r.partes), nome = r.nome;
        if (meu !== volta) { if (v && v.destroy) v.destroy(); return; }
        if (!v) {
            nome = r.nome ? 'notfound' : '';
            v = fabrica(nome, []);
        }
        if (meu !== volta) { if (v && v.destroy) v.destroy(); return; }
        vista = v || null;
        caixa.textContent = '';
        if (v && v.el) caixa.appendChild(v.el);
        if (FP.shell) FP.shell((v && v.route) || nome || 'home', !!(FP.api && FP.api.signedIn()));
        w.scrollTo(0, rolagens[caminho] || 0);
        if (v && v.shown) v.shown();
    }

    FP.router = {
        add: function (nome, f) { fabricas[nome] = f; },
        start: function (no) {
            caixa = no;
            if (w.history && 'scrollRestoration' in w.history) w.history.scrollRestoration = 'manual';
            w.addEventListener('hashchange', desenhar);
            desenhar();
        },
        go: function (hash) {
            if (iguais(w.location.hash, hash)) desenhar();
            else w.location.hash = hash;
        },
        back: function () {
            if (w.history.length > 1 && ler(w.location.hash).caminho !== '') w.history.back();
            else FP.router.go('#/');
        },
        refresh: desenhar
    };
})(window);
