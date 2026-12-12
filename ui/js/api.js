// Conta (api.strem.io): as mesmas chamadas de tv/Conta.java. Fica atrás deste módulo para a conta FramePlay própria entrar depois sem mexer nas vistas.
(function (w) {
    'use strict';
    var FP = w.FP, KEY = 'fp.auth', NOLEG = 'fp.noLegacy';
    var auth = readAuth();

    // sessão: a nossa; se não houver, aproveita a do site atual (mesma origem) para não pedir o login outra vez
    function readAuth() {
        var own = FP.ls.getJSON(KEY, null);
        if (own && own.key) return own;
        if (FP.ls.get(NOLEG)) return null;
        var p = FP.ls.getJSON('profile', null);
        if (p && p.auth && p.auth.key) return { key: p.auth.key, email: (p.auth.user && p.auth.user.email) || '', legacy: true };
        return null;
    }
    function errText(e) {
        var s = e && typeof e === 'object' ? (e.message || '') : String(e || '');
        if (/password|user|credential|email/i.test(s)) return FP.t('E-mail ou palavra-passe incorretos.');
        return FP.t('Não foi possível entrar. Verifica a ligação e tenta de novo.');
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
            if (e && e.api && (e.api.code === 1 || /session/i.test(e.message || ''))) { api.logout(); FP.emit('signedout'); }
            throw e;
        });
    }
    var api = FP.api = {
        call: call,
        signedIn: function () { return !!auth; },
        /** só para o modo escondido de teste de legendas do app Android (a chave pede os addons da conta; nunca sai do aparelho) */
        authKey: function () { return auth ? auth.key : ''; },
        email: function () { return auth ? auth.email : ''; },
        login: function (email, password) {
            return post('login', { type: 'Login', email: email, password: password, facebook: false }).then(function (r) {
                if (!r || !r.authKey) throw new Error('sem chave');
                auth = { key: r.authKey, email: email };
                FP.ls.setJSON(KEY, auth); FP.ls.del(NOLEG);
                return auth;
            }, function (e) { var x = new Error(e.api && e.api.message ? e.api.message : errText(e)); x.type = e.api && e.api.type || ''; throw x; });
        },
        logout: function () {
            auth = null;
            FP.ls.del(KEY); FP.ls.set(NOLEG, '1');
            FP.ls.del('fp.lib'); FP.ls.del('fp.addons'); FP.ls.del('gf-vlc-session');
        },
        getUser: function () { return call('getUser', { type: 'GetUser' }); },
        addonCollection: function () { return call('addonCollectionGet', { type: 'AddonCollectionGet', update: true }).then(function (r) { return (r && r.addons) || []; }); },
        addonCollectionSet: function (addons) { return call('addonCollectionSet', { type: 'AddonCollectionSet', addons: addons }); },
        // biblioteca inteira (Mais Tarde e Continuar a ver)
        library: function () { return call('datastoreGet', { collection: 'libraryItem', ids: [], all: true }).then(function (r) { return Array.isArray(r) ? r : []; }); },
        libraryItem: function (id) { return call('datastoreGet', { collection: 'libraryItem', ids: [id], all: false }).then(function (r) { return Array.isArray(r) && r[0] && r[0]._id === id ? r[0] : null; }); },
        libraryPut: function (item) { return call('datastorePut', { collection: 'libraryItem', changes: [item] }); }
    };
})(window);

// várias alterações da biblioteca num só pedido (Mais Tarde: remover ou marcar vários)
(function (w) {
    'use strict';
    var api = w.FP.api;
    api.libraryPutMany = function (items) { return api.call('datastorePut', { collection: 'libraryItem', changes: items }); };
})(window);
