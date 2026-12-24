// Conta FramePlay (servidor próprio, Cloudflare): mesmas chamadas de tv/Conta.java. A sessão antiga (fp.auth, do Stremio) é ignorada e apagada.
(function (w) {
    'use strict';
    var FP = w.FP, KEY = 'fp.auth2';
    FP.ls.del('fp.auth'); FP.ls.del('fp.noLegacy');
    var auth = readAuth();

    function readAuth() {
        var own = FP.ls.getJSON(KEY, null);
        return own && own.key ? own : null;
    }
    function errText(e) {
        var c = e && e.api && e.api.code;
        if (c === 2) return FP.t('E-mail ou palavra-passe errados.');
        if (c === 3) return FP.t('Esta conta não está autorizada no FramePlay.');
        if (c === 4) return FP.t('A palavra-passe tem de ter entre 8 e 200 caracteres.');
        if (c === 5) return FP.t('Já existe uma conta com este e-mail. Usa «Entrar».');
        if (c === 13) return FP.t('Esse código não serve. Confirma-o ou pede um novo.');
        if (c === 14) return FP.t('Esse e-mail não parece certo.');
        if (c === 429 || (e && e.status === 429)) return FP.t('Demasiadas tentativas. Tenta daqui a 15 minutos.');
        return FP.t('Sem ligação. Tenta outra vez.');
    }
    function post(method, body) {
        // leituras de fundo repetem-se uma vez se a rede falhar; a entrada (login, quem espera ao ecrã) e as gravações (datastorePut...) nunca se repetem sozinhas
        return FP.fetchJSON(FP.API_BASE + method, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), strict: false,
            timeout: 12000, bodyTimeout: 45000, retries: /^(getUser|addonCollectionGet|datastoreGet|datastoreMeta)$/.test(method) ? 1 : 0 })
            .then(function (res) {
                if (res && res.error) { var e = new Error(typeof res.error === 'object' ? res.error.message : String(res.error)); e.api = res.error; throw e; }
                return res ? res.result : null;
            });
    }
    // chamada com a sessão; se a conta recusar a sessão, sai (volta ao login)
    function call(method, body) {
        if (!auth) return Promise.reject(new Error('sem sessão'));
        var b = Object.assign({ authKey: auth.key }, body);
        return post(method, b).catch(function (e) {
            if (e && e.api && e.api.code === 1) { api.logout(); FP.emit('signedout'); }
            throw e;
        });
    }
    function enter(method, body, email) {
        return post(method, body).then(function (r) {
            if (!r || !r.authKey) throw new Error('sem chave');
            auth = { key: r.authKey, email: email };
            FP.ls.setJSON(KEY, auth);
            return auth;
        }, function (e) { var x = new Error(errText(e)); x.api = e && e.api; throw x; });
    }
    function pid() { return FP.profiles ? FP.profiles.id() : ''; }
    function lib(b) { var p = pid(); if (!p) return Promise.reject(new Error('sem perfil')); return call('datastoreGet', Object.assign({ collection: 'libraryItem', profileId: p }, b)); }
    function libPut(items) { var p = pid(); if (!p) return Promise.reject(new Error('sem perfil')); return call('datastorePut', { collection: 'libraryItem', profileId: p, changes: items }); }
    var api = FP.api = {
        call: call,
        signedIn: function () { return !!auth; },
        /** só para o modo escondido de teste de legendas do app Android (a chave pede os addons da conta; nunca sai do aparelho) */
        authKey: function () { return auth ? auth.key : ''; },
        email: function () { return auth ? auth.email : ''; },
        errText: errText,
        login: function (email, password) { return enter('login', { type: 'Login', email: email, password: password, facebook: false }, email); },
        register: function (email, password, invite) { var b = { type: 'Register', email: email, password: password }; if (invite) b.invite = invite; return enter('register', b, email); },
        // convites: só o dono os vê (o servidor é que manda; isto só decide se a linha aparece). Fica guardado com a sessão para não piscar.
        isAdmin: function () { return !!(auth && auth.admin); },
        refreshAdmin: function () {
            var mine = auth;
            return api.getUser().then(function (u) {
                if (auth === mine && u && !!u.admin !== !!auth.admin) { auth.admin = !!u.admin; FP.ls.setJSON(KEY, auth); }
                return api.isAdmin();
            });
        },
        inviteCreate: function (note) { return call('inviteCreate', { type: 'InviteCreate', note: note }); },
        inviteList: function () { return call('inviteList', { type: 'InviteList' }); },
        inviteCancel: function (id) { return call('inviteCancel', { type: 'InviteCancel', id: id }); },
        logout: function () {
            if (FP.emUso) FP.emUso.stop();
            auth = null;
            FP.ls.del(KEY);
            FP.ls.del('fp.lib'); FP.ls.del('fp.addons'); FP.ls.del('gf-vlc-session');
            try { sessionStorage.removeItem('fp.perfil'); var ks = []; for (var i = 0; i < localStorage.length; i++) { var k = localStorage.key(i); if (k && k.indexOf('fp.lib.') === 0) ks.push(k); } ks.forEach(function (k) { localStorage.removeItem(k); }); } catch (e) {}
            if (FP.profiles) FP.profiles.reset();
        },
        getUser: function () { return call('getUser', { type: 'GetUser' }); },
        addonCollection: function () { return call('addonCollectionGet', { type: 'AddonCollectionGet', update: true }).then(function (r) { return (r && r.addons) || []; }); },
        addonCollectionSet: function (addons) { return call('addonCollectionSet', { type: 'AddonCollectionSet', addons: addons }); },
        // biblioteca inteira (Mais Tarde e Continuar a ver) DO PERFIL em uso; sem perfil escolhido não há biblioteca (nunca se toca na antiga, sem perfil)
        library: function () { return lib({ ids: [], all: true }).then(function (r) { return Array.isArray(r) ? r : []; }); },
        libraryItem: function (id) { return lib({ ids: [id], all: false }).then(function (r) { return Array.isArray(r) && r[0] && r[0]._id === id ? r[0] : null; }); },
        libraryPut: function (item) { return libPut([item]); },
        // perfis da conta (até 5): cada um com nome, avatar e línguas; a biblioteca é por perfil, os addons são da conta
        profiles: function () { return call('profilesGet', { type: 'ProfilesGet' }); },
        profileCreate: function (p) { return call('profileCreate', Object.assign({ type: 'ProfileCreate' }, p)); },
        profileUpdate: function (id, p) { return call('profileUpdate', Object.assign({ type: 'ProfileUpdate', id: id }, p)); },
        profileDelete: function (id) { return call('profileDelete', { type: 'ProfileDelete', id: id }); },
        libPutMany: function (items) { return libPut(items); }
    };
})(window);

// várias alterações da biblioteca num só pedido (Mais Tarde: remover ou marcar vários)
(function (w) {
    'use strict';
    var api = w.FP.api;
    api.libraryPutMany = function (items) { return api.libPutMany(items); };
})(window);
