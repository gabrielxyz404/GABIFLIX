// Edição pública: usar SEM conta. Addons, perfis, lista e progresso ficam neste aparelho, por trás dos mesmos métodos de FP.api que a conta usa; o resto da app
// não sabe a diferença. A conta passa a servir só para sincronizar: ao entrar, o que está no aparelho sobe para a conta e só depois sai daqui.
(function (w) {
    'use strict';
    var FP = w.FP, api = FP.api;
    var A = 'fp.local.addons', P = 'fp.local.perfis', LIB = 'fp.local.lib.';
    var real = api.signedIn, orig = {};
    Object.keys(api).forEach(function (k) { orig[k] = api[k]; });
    function local() { return !real(); }
    function get(k, d) { var v = FP.ls.getJSON(k, null); return v == null ? d : v; }
    function set(k, v) { FP.ls.setJSON(k, v); }
    function ok(v) { return Promise.resolve(v); }
    function inicial() { return [{ id: 'l1', name: FP.t('Eu'), avatar: 'a1', appLang: 'auto', audioLang: '', subLang: '', created: new Date().toISOString() }]; }
    function perfis() { var l = get(P, null); if (!l || !l.length) { l = inicial(); set(P, l); } return l; }
    function pid() { return FP.profiles ? FP.profiles.id() : ''; }
    function ler() { var p = pid(); if (!p) return Promise.reject(new Error('sem perfil')); return ok(get(LIB + p, {})); }
    function gravar(items) {
        return ler().then(function (m) { items.forEach(function (it) { if (it && it._id) m[it._id] = it; }); set(LIB + pid(), m); return { success: true }; });
    }
    var meu = {
        signedIn: function () { return true; },
        email: function () { return FP.t('Neste aparelho'); },
        authKey: function () { return ''; },
        label: function () { return FP.t('Neste aparelho'); },
        owner: function () { return ''; },
        logout: function () {},
        getUser: function () { return ok(null); },
        refreshUser: function () { return ok(); },   // (ramo convites) sem isto gravava-se uma sessão vazia e a app julgava-se com conta
        addonCollection: function () { return ok(get(A, [])); },
        addonCollectionSet: function (list) { set(A, list); return ok({ success: true }); },
        library: function () { return ler().then(function (m) { return Object.keys(m).map(function (k) { return m[k]; }); }); },
        libraryItem: function (id) { return ler().then(function (m) { return m[id] || null; }); },
        libraryPut: function (item) { return gravar([item]); },
        libPutMany: gravar,
        libraryPutMany: gravar,
        profiles: function () { return ok({ profiles: perfis(), max: 5 }); },
        profileCreate: function (p) {
            var l = perfis(); if (l.length >= 5) return Promise.reject(new Error('Profile limit reached'));
            var n = Object.assign({ appLang: 'auto', audioLang: '', subLang: '' }, p, { id: 'l' + Date.now().toString(36), created: new Date().toISOString() });
            l.push(n); set(P, l); return ok(n);
        },
        profileUpdate: function (id, patch) {
            var l = perfis(), p = l.filter(function (x) { return x.id === id; })[0];
            if (!p) return Promise.reject(new Error('perfil'));
            Object.assign(p, patch); set(P, l); return ok(p);
        },
        profileDelete: function (id) { set(P, perfis().filter(function (x) { return x.id !== id; })); FP.ls.del(LIB + id); return ok({ success: true }); }
    };
    Object.keys(meu).forEach(function (k) { api[k] = function () { return (local() ? meu[k] : orig[k]).apply(api, arguments); }; });
    api.local = local;

    // ---------- a conta abre: o que está no aparelho sobe, sem apagar nada da conta ----------
    function idade(it) { return String((it && (it._mtime || (it.state && it.state.lastWatched))) || ''); }
    function temDados() { return get(A, []).length > 0 || (get(P, []) || []).some(function (p) { return Object.keys(get(LIB + p.id, {})).length > 0; }); }
    function sobeAddons() {
        var meus = get(A, []);
        if (!meus.length) return ok();
        return orig.addonCollection().then(function (la) {
            var ha = {}; la.forEach(function (a) { ha[a.transportUrl] = 1; });
            var novos = meus.filter(function (a) { return !ha[a.transportUrl]; });
            return novos.length ? orig.addonCollectionSet(la.concat(novos)) : null;
        }).then(function () { FP.ls.del(A); });
    }
    function sobePerfil(p, conta) {
        var meus = get(LIB + p.id, {}), ids = Object.keys(meus);
        if (!ids.length) return ok();
        var destino = conta.filter(function (x) { return x.name === p.name; })[0];
        var achar = destino ? ok(destino) : conta.length >= 5 ? ok(conta[0]) : orig.profileCreate({ name: p.name, avatar: p.avatar, appLang: p.appLang, audioLang: p.audioLang, subLang: p.subLang }).then(function (n) { conta.push(n); return n; });
        return achar.then(function (d) {
            var b = { collection: 'libraryItem', profileId: d.id };
            return api.call('datastoreGet', Object.assign({ ids: [], all: true }, b)).then(function (rem) {
                var r = {}; (rem || []).forEach(function (it) { r[it._id] = it; });
                var muda = ids.filter(function (id) { return !r[id] || idade(meus[id]) > idade(r[id]); }).map(function (id) { return meus[id]; });
                return muda.length ? api.call('datastorePut', Object.assign({ changes: muda }, b)) : null;
            });
        }).then(function () { FP.ls.del(LIB + p.id); });
    }
    var subindo = null;
    function sobe() {
        if (local() || !temDados()) return ok();
        if (subindo) return subindo;
        subindo = sobeAddons().then(function () { return orig.profiles(); }).then(function (r) {
            var conta = ((r && r.profiles) || []).slice();
            return (get(P, []) || []).reduce(function (fila, p) { return fila.then(function () { return sobePerfil(p, conta); }); }, ok());
        }).then(function () { FP.ls.del(P); subindo = null; }, function (e) { subindo = null; throw e; });   // falhou: fica tudo aqui e tenta-se no próximo arranque
        return subindo;
    }
    api.sync = sobe;
    function esquece() { if (FP.profiles) FP.profiles.reset(); if (FP.store) { FP.store.addons = null; FP.store.lib = null; } FP.ls.del('fp.addons'); }
    // codeLogin é a entrada só com código (sem e-mail), que chega com o ramo dos convites
    ['login', 'register', 'codeLogin'].forEach(function (k) {
        if (!orig[k]) return;
        api[k] = function () {
            return orig[k].apply(api, arguments).then(function (auth) {
                esquece();
                return sobe().catch(function () {}).then(function () { if (FP.store) FP.store.refreshAddons().catch(function () {}); return auth; });
            });
        };
    });

    // arranque sem conta: os perfis são os do aparelho; com um só, entra-se logo nele
    if (local()) {
        var l = perfis(), atual = '';
        set('fp.perfis', l);
        try { atual = sessionStorage.getItem('fp.perfil') || ''; if (!l.some(function (p) { return p.id === atual; })) { if (l.length === 1) sessionStorage.setItem('fp.perfil', l[0].id); else sessionStorage.removeItem('fp.perfil'); } } catch (e) {}
    } else setTimeout(function () { sobe().catch(function () {}); }, 1500);
})(window);
