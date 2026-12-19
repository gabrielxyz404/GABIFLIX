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
    var api = FP.api = {
        call: call,
        signedIn: function () { return !!auth; },
        /** só para o modo escondido de teste de legendas do app Android (a chave pede os addons da conta; nunca sai do aparelho) */
        authKey: function () { return auth ? auth.key : ''; },
        email: function () { return auth ? auth.email : ''; },
        errText: errText,
        login: function (email, password) { return enter('login', { type: 'Login', email: email, password: password, facebook: false }, email); },
        register: function (email, password) { return enter('register', { type: 'Register', email: email, password: password }, email); },
        logout: function () {
            auth = null;
            FP.ls.del(KEY);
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
