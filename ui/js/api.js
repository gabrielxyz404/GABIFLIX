// Conta FramePlay (servidor próprio, subconjunto compatível da API do Stremio: mesmas chamadas de tv/Conta.java).
// Sessão nova em fp.auth2 (com a base usada). A sessão do Stremio (fp.auth / profile.auth) só serve a migração e a «Copiar de novo»; depois fica de reserva em fp.authSx. Nada escreve no Stremio.
(function (w) {
    'use strict';
    var FP = w.FP, KEY = 'fp.auth2', OLD = 'fp.auth', RES = 'fp.authSx', NOLEG = 'fp.noLegacy', skipped = false, pendingSx = null;   // pendingSx: sessão do Stremio feita agora (só em memória; a palavra-passe do Stremio nunca se guarda)
    var auth = readAuth();

    function readAuth() {
        var own = FP.ls.getJSON(KEY, null);
        if (own && own.key && (!own.base || own.base === FP.API_BASE)) return own;
        return null;
    }
    // sessão do Stremio ainda por migrar (fp.auth, ou a do site antigo em profile.auth)
    function oldSession() {
        if (pendingSx) return pendingSx;
        var o = FP.ls.getJSON(OLD, null);
        if (o && o.key) return { key: o.key, email: o.email || '' };
        if (FP.ls.get(NOLEG)) return null;
        var p = FP.ls.getJSON('profile', null);
        if (p && p.auth && p.auth.key) return { key: p.auth.key, email: (p.auth.user && p.auth.user.email) || '' };
        return null;
    }
    function reserve() { var r = FP.ls.getJSON(RES, null); return r && r.key ? r : null; }
    function errText(e) {
        var c = e && e.api && e.api.code;
        if (c === 2) return 'E-mail ou palavra-passe errados.';
        if (c === 3) return 'Esta conta não está autorizada no FramePlay.';
        if (c === 4) return 'A palavra-passe tem de ter entre 8 e 200 caracteres.';
        if (c === 429) return 'Demasiadas tentativas. Tenta daqui a 15 minutos.';
        if (c === 1) return 'A sessão acabou. Entra outra vez.';
        return 'Sem ligação ou o servidor não respondeu. Tenta de novo.';
    }
    function postTo(base, method, body, retry) {
        // leituras de fundo repetem-se uma vez se a rede falhar; a entrada (login, quem espera ao ecrã) e as gravações (datastorePut...) nunca se repetem sozinhas
        return FP.fetchJSON(base + method, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), strict: false,
            timeout: 12000, bodyTimeout: 45000, retries: retry && /^(getUser|addonCollectionGet|datastoreGet|datastoreMeta)$/.test(method) ? 1 : 0 })
            .then(function (res) {
                if (res && res.error) { var e = new Error(typeof res.error === 'object' ? res.error.message : String(res.error)); e.api = res.error; throw e; }
                return res ? res.result : null;
            }, function (e) {
                // o servidor novo responde 429 com HTTP 429 quando há demasiadas tentativas
                if (e && e.status === 429 && !e.api) e.api = { code: 429 };
                throw e;
            });
    }
    function post(method, body) { return postTo(FP.API_BASE, method, body, true); }
    // chamada com a sessão; se a conta recusar a sessão, sai (volta ao login)
    function call(method, body) {
        if (!auth) return Promise.reject(new Error('sem sessão'));
        var b = Object.assign({ authKey: auth.key }, body);
        return post(method, b).catch(function (e) {
            if (e && e.api && e.api.code === 1) { api.logout(); FP.emit('signedout'); }
            throw e;
        });
    }
    function saveSession(r, email) {
        auth = { key: r.authKey, email: email, base: FP.API_BASE };
        FP.ls.setJSON(KEY, auth); FP.ls.del(NOLEG);
        return auth;
    }
    // lê tudo do Stremio (só leitura) com a chave dada
    function sx(key, method, body) { return postTo(FP.STREMIO_BASE, method, Object.assign({ authKey: key }, body), true).catch(function (e) { if (e && e.api && e.api.code === 1) e.sxExpired = true; throw e; }); }
    // copia addons + biblioteca para a conta nova (a chamada «put» recebe a chave da sessão nova); prog(texto)
    function copyData(sxKey, newKey, prog) {
        var addons, lib;
        prog('A copiar addons…');
        return sx(sxKey, 'addonCollectionGet', { type: 'AddonCollectionGet', update: true }).then(function (r) {
            addons = (r && r.addons) || [];
            prog('A ler Mais tarde e Continuar a ver…');
            return sx(sxKey, 'datastoreGet', { collection: 'libraryItem', ids: [], all: true });
        }).then(function (r) {
            lib = Array.isArray(r) ? r : [];
            return post('addonCollectionSet', { authKey: newKey, type: 'AddonCollectionSet', addons: addons });
        }).then(function () {
            var chain = Promise.resolve(), n = lib.length;
            for (var i = 0; i < n; i += 200) (function (i) {
                chain = chain.then(function () {
                    prog('A copiar Mais tarde e histórico… ' + Math.min(i + 200, n) + ' de ' + n);
                    return post('datastorePut', { authKey: newKey, collection: 'libraryItem', changes: lib.slice(i, i + 200) });
                });
            })(i);
            return chain;
        }).then(function () {
            prog('A conferir…');
            return post('datastoreMeta', { authKey: newKey, collection: 'libraryItem' });
        }).then(function (meta) {
            var have = {}; (Array.isArray(meta) ? meta : []).forEach(function (m) { have[m && m[0]] = 1; });
            var miss = lib.filter(function (it) { return !have[it._id]; }).length;
            if (miss) throw new Error('faltam ' + miss + ' itens');
            return { addons: addons.length, items: lib.length };
        });
    }
    var api = FP.api = {
        call: call,
        signedIn: function () { return !!auth; },
        /** só para o modo escondido de teste de legendas do app Android (a chave pede os addons da conta; nunca sai do aparelho) */
        authKey: function () { return auth ? auth.key : ''; },
        email: function () { return auth ? auth.email : ''; },
        errText: errText,
        login: function (email, password) {
            return post('login', { type: 'Login', email: email, password: password, facebook: false }).then(function (r) {
                if (!r || !r.authKey) throw new Error('sem chave');
                return saveSession(r, email);
            }, function (e) { var x = new Error(errText(e)); x.api = e && e.api; throw x; });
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
        libraryPut: function (item) { return call('datastorePut', { collection: 'libraryItem', changes: [item] }); },

        // ---- migração do Stremio (só leitura no Stremio) ----
        /** há sessão do Stremio por migrar e nenhuma sessão nova */
        migrationPending: function () { return !auth && !skipped && !pendingSx && !!oldSession(); },
        migrationReady: function () { return !auth && !!oldSession(); },
        /** sem sessão guardada: entra no Stremio (só para ler) e segue para a migração */
        stremioLogin: function (email, password) {
            return postTo(FP.STREMIO_BASE, 'login', { type: 'Login', email: email, password: password, facebook: false }, false).then(function (r) {
                if (!r || !r.authKey) throw new Error('sem chave');
                pendingSx = { key: r.authKey, email: email };
            }, function (e) { var x = new Error(e && e.api && e.api.code === 2 ? 'E-mail ou palavra-passe do Stremio errados.' : errText(e)); x.api = e && e.api; throw x; });
        },
        skipMigration: function () { skipped = true; },
        hasReserve: function () { return !!reserve(); },
        /** e-mail da conta Stremio (de getUser) */
        stremioEmail: function () {
            var o = oldSession(); if (!o) return Promise.reject(new Error('sem sessão'));
            return sx(o.key, 'getUser', { type: 'GetUser' }).then(function (u) { return (u && u.email) || o.email || ''; });
        },
        /** passa a conta: regista (ou entra, se já existe) no servidor novo e copia addons + biblioteca; repetir é seguro */
        migrate: function (email, password, prog) {
            var o = oldSession(), sess;
            if (!o) return Promise.reject(new Error('sem sessão'));
            function fim(r) {
                saveSession(sess, email);
                FP.ls.setJSON(RES, o); FP.ls.del(OLD); FP.ls.set(NOLEG, '1'); pendingSx = null;
                return r;
            }
            return post('register', { type: 'Register', email: email, password: password, stremioAuthKey: o.key }).catch(function (e) {
                if (e && e.api && e.api.code === 5) return post('login', { type: 'Login', email: email, password: password, facebook: false });
                throw e;
            }).then(function (r) {
                if (!r || !r.authKey) throw new Error('sem chave');
                sess = r;
                return copyData(o.key, r.authKey, prog);
            }).then(fim, function (e) {
                var x = new Error(e && e.sxExpired ? 'A sessão do Stremio já não é válida. Usa «Entrar com outra conta».' : (e && e.api ? errText(e) : (/faltam/.test(e && e.message) ? 'A cópia ficou incompleta (' + e.message + '). Tenta outra vez.' : errText(e))));
                x.api = e && e.api; throw x;
            });
        },
        /** Definições › Conta: repete a cópia por cima (a _mtime mais recente ganha) */
        recopy: function (prog) {
            var r = reserve();
            if (!r || !auth) return Promise.reject(new Error('sem reserva'));
            return copyData(r.key, auth.key, prog).catch(function (e) {
                var x = new Error(e && e.sxExpired ? 'A sessão de reserva do Stremio já não é válida.' : (e && e.api ? errText(e) : (/faltam/.test(e && e.message) ? 'A cópia ficou incompleta. Tenta outra vez.' : errText(e))));
                x.api = e && e.api; throw x;
            });
        }
    };
})(window);

// várias alterações da biblioteca num só pedido (Mais Tarde: remover ou marcar vários)
(function (w) {
    'use strict';
    var api = w.FP.api;
    api.libraryPutMany = function (items) { return api.call('datastorePut', { collection: 'libraryItem', changes: items }); };
})(window);
