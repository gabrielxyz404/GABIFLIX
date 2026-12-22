// Rotas por # (#/ , #/login , #/servico/<id> , #/detail/<tipo>/<id>[/<episódio>]). Cada vista devolve { el, destroy }. A rolagem volta ao sítio ao regressar.
(function (w) {
    'use strict';
    var FP = w.FP, routes = [], cur = null, mount = null, scrolls = {}, lastKey = '', token = 0, OLD = { metadetails: 1, intro: 1, continuewatching: 1, discover: 1 };

    function parse() {
        var h = location.hash.replace(/^#/, '') || '/';
        var q = h.indexOf('?'), path = q < 0 ? h : h.slice(0, q);
        return { path: path, parts: path.split('/').filter(Boolean).map(function (x) { try { return decodeURIComponent(x); } catch (e) { return x; } }) };
    }
    // ligação para instalar um addon: ?addon=<endereço> (no endereço ou depois do #/…) abre o formulário dos Addons já com o endereço
    function addonLink() {
        var q = location.hash.indexOf('?'), u = (q < 0 ? '' : new URLSearchParams(location.hash.slice(q + 1)).get('addon')) || new URLSearchParams(location.search).get('addon');
        if (!u || /^#\/addons(\?|$)/.test(location.hash) && q >= 0) return false;
        var sp = new URLSearchParams(location.search); sp.delete('addon'); var rest = sp.toString();
        history.replaceState(history.state, '', location.pathname + (rest ? '?' + rest : '') + '#/addons?addon=' + encodeURIComponent(u));
        return true;
    }
    function render() {
        addonLink();
        var r = parse(), key = r.path;
        // mesma página, só mudou o que vem depois do ? : a vista atualiza-se sem se reconstruir
        if (cur && cur.update && key === lastKey && cur.update()) return;
        if (lastKey) scrolls[lastKey] = w.scrollY;
        var my = ++token;
        if (cur && cur.destroy) { try { cur.destroy(); } catch (e) {} }
        cur = null;
        // endereços de antes (metadetails, intro, continuewatching, discover) já não têm página: caem no Início
        var name = r.parts[0] || ''; if (OLD[name]) name = '';
        if (FP.api.signedIn() && name === 'login') { location.replace('#/'); return; }
        // «Quem está a ver?»: com sessão e sem perfil escolhido nesta janela, tudo passa primeiro pelo ecrã dos perfis (a ligação pedida fica para depois)
        if (name === 'perfis' && !FP.api.signedIn()) { location.replace('#/login'); return; }
        if (FP.api.signedIn() && FP.profiles && !FP.profiles.id() && name !== 'perfis' && name !== 'login') { FP.profiles.after = location.hash; location.replace('#/perfis'); return; }
        // sem rede (cópia da app): escolhido o perfil, o que há para ver são as transferências
        if (FP.offline && FP.api.signedIn() && FP.profiles.id() && name !== 'transferencias' && name !== 'perfis') { location.replace('#/transferencias'); return; }
        var view = null;
        for (var i = 0; i < routes.length && !view; i++) { var m = name === routes[i].name ? routes[i] : null; if (m) view = m.fn(r.parts.slice(1)); }
        if (!view) view = routes.filter(function (x) { return x.name === (name ? 'notfound' : ''); })[0].fn([]);
        if (my !== token) return;
        cur = view;
        mount.replaceChildren(view.el);
        FP.shell(view.route || name || 'home', FP.api.signedIn());
        lastKey = key;
        var y = scrolls[key] || 0;
        w.scrollTo(0, y);
        if (view.shown) view.shown();
    }
    FP.router = {
        // a rota de nome '' é a Início (a que vale quando o endereço não corresponde a nenhuma)
        add: function (name, fn) { routes.push({ name: name, fn: fn }); },
        start: function (el) { mount = el; w.addEventListener('hashchange', render); render(); },
        go: function (hash) { if (location.hash === hash) render(); else location.hash = hash; },
        back: function () { if (history.length > 1 && lastKey !== '/') history.back(); else FP.router.go('#/'); },
        refresh: render
    };
})(window);
