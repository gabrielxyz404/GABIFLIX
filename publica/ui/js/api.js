// A conta: pedidos ao servidor de contas (FP.api). Sem conta, o local.js põe o aparelho por trás destes mesmos métodos.
(function (w) {
    'use strict';
    var FP = w.FP;
    var SESSAO = 'fp.auth2';
    var LEITURAS = { getUser: 1, addonCollectionGet: 1, datastoreGet: 1, datastoreMeta: 1 };

    FP.ls.del('fp.auth'); FP.ls.del('fp.noLegacy');   // sessões de versões antigas

    function sessao() {
        var s = FP.ls.getJSON(SESSAO, null);
        return s && s.key ? s : null;
    }
    function errText(e) {
        var c = e && e.api && e.api.code;
        if (c === 429 || (e && e.status === 429)) return FP.t('Demasiadas tentativas. Tenta daqui a 15 minutos.');
        if (c === 2) return FP.t('E-mail ou palavra-passe errados.');
        if (c === 3) return FP.t('Esta conta não está autorizada no FramePlay.');
        if (c === 4) return FP.t('A palavra-passe tem de ter entre 8 e 200 caracteres.');
        if (c === 5) return FP.t('Já existe uma conta com este e-mail. Usa «Entrar».');
        if (c === 13) return FP.t('Esse código não serve. Confirma-o ou pede um novo.');
        return FP.t('Sem ligação. Tenta outra vez.');
    }

    // o erro vem dentro de um 200 ({ error }); o êxito é { result }
    function pedir(metodo, corpo) {
        return FP.fetchJSON(FP.API_BASE + metodo, {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(corpo),
            strict: false, timeout: 12000, bodyTimeout: 45000, retries: LEITURAS[metodo] ? 1 : 0
        }).then(function (d) {
            if (d && d.error) {
                var e = new Error(d.error.message || 'erro');
                e.api = d.error;
                throw e;
            }
            // nem êxito nem erro: o servidor falhou; não pode passar por «biblioteca vazia»
            if (!d || d.result === undefined) throw new Error('resposta sem resultado');
            return d.result;
        });
    }
    function call(metodo, corpo) {
        var s = sessao();
        if (!s) return Promise.reject(new Error('sem sessão'));
        return pedir(metodo, Object.assign({ authKey: s.key }, corpo)).catch(function (e) {
            // só se a sessão recusada ainda é a que está em uso
            if (e && e.api && e.api.code === 1 && sessao() && sessao().key === s.key) { api.logout(); FP.emit('signedout'); }
            throw e;
        });
    }
    // entrar (com e-mail ou código): guarda a sessão que «monta» devolve
    function entrar(metodo, corpo, monta) {
        return pedir(metodo, corpo).then(function (r) {
            if (!r || !r.authKey) throw new Error('sem chave');
            var s = monta(r);
            FP.ls.setJSON(SESSAO, s);
            return s;
        }).catch(function (e) {
            var fim = new Error(errText(e));
            fim.api = e && e.api; fim.status = e && e.status;
            throw fim;
        });
    }

    function perfil() { return (FP.profiles && FP.profiles.id()) || ''; }
    function dados(metodo, extra) {
        var p = perfil();
        if (!p) return Promise.reject(new Error('sem perfil'));
        return call(metodo, Object.assign({ collection: 'libraryItem', profileId: p }, extra));
    }
    function lista(x) { return Array.isArray(x) ? x : []; }
    function gravar(items) { return dados('datastorePut', { changes: items }); }
    function tipo(metodo, t, campos) { return call(metodo, Object.assign({ type: t }, campos)); }

    function codigoBonito(c) { return (c.match(/.{1,4}/g) || []).join('-'); }

    var api = FP.api = {
        call: call,
        signedIn: function () { return !!sessao(); },
        authKey: function () { var s = sessao(); return s ? s.key : ''; },
        email: function () { var s = sessao(); return (s && s.email) || ''; },
        errText: errText,
        login: function (email, password) {
            return entrar('login', { type: 'Login', email: email, password: password, facebook: false }, function (r) { return { key: r.authKey, email: email }; });
        },
        register: function (email, password) {
            return entrar('register', { type: 'Register', email: email, password: password }, function (r) { return { key: r.authKey, email: email }; });
        },
        logout: function () {
            if (FP.emUso && FP.emUso.stop) FP.emUso.stop();
            [SESSAO, 'fp.lib', 'fp.addons', 'gf-vlc-session'].forEach(FP.ls.del);
            try {
                var chaves = [];
                for (var i = 0; i < w.localStorage.length; i++) chaves.push(w.localStorage.key(i));
                chaves.forEach(function (k) { if (k && k.indexOf('fp.lib.') === 0) FP.ls.del(k); });
            } catch (e) {}
            try { w.sessionStorage.removeItem('fp.perfil'); } catch (e) {}
            if (FP.profiles && FP.profiles.reset) FP.profiles.reset();
        },
        getUser: function () { return tipo('getUser', 'GetUser'); },
        addonCollection: function () {
            return tipo('addonCollectionGet', 'AddonCollectionGet', { update: true }).then(function (r) { return (r && r.addons) || []; });
        },
        addonCollectionSet: function (addons) { return tipo('addonCollectionSet', 'AddonCollectionSet', { addons: addons }); },
        library: function () { return dados('datastoreGet', { ids: [], all: true }).then(lista); },
        libraryItem: function (id) {
            return dados('datastoreGet', { ids: [id], all: false }).then(function (r) { var it = lista(r)[0]; return it && it._id === id ? it : null; });
        },
        libraryPut: function (item) { return gravar([item]); },
        libPutMany: gravar,
        libraryPutMany: gravar,
        profiles: function () { return tipo('profilesGet', 'ProfilesGet'); },
        profileCreate: function (p) { return tipo('profileCreate', 'ProfileCreate', p); },
        profileUpdate: function (id, patch) { return tipo('profileUpdate', 'ProfileUpdate', Object.assign({ id: id }, patch)); },
        profileDelete: function (id) { return tipo('profileDelete', 'ProfileDelete', { id: id }); },

        // ---------- entrada por código (convites) ----------
        cleanCode: function (v) { return String(v || '').toUpperCase().replace(/[\s\-\u00ad\u2010-\u2015\u2212\ufe58\ufe63\uff0d]/g, ''); },
        codeLogin: function (codigo) {
            var limpo = api.cleanCode(codigo);
            return entrar('codeLogin', { type: 'CodeLogin', code: limpo }, function (r) {
                var u = r.user || {};
                return { key: r.authKey, email: '', id: u._id, name: u.name, guest: true, code: codigoBonito(limpo), ver: u.codeVer };
            });
        },
        isGuest: function () { var s = sessao(); return !!(s && s.guest); },
        myCode: function () { var s = sessao(); return (s && s.code) || ''; },
        label: function () { var s = sessao(); return s ? s.email || s.name || FP.t('Convidado') : ''; },
        owner: function () { var s = sessao(); return s ? s.email || s.id || '' : ''; },
        isAdmin: function () { var s = sessao(); return !!(s && s.admin); },
        refreshUser: function () {
            var s = sessao();
            if (!s) return Promise.resolve(null);
            return api.getUser().then(function (u) {
                var agora = sessao();
                if (!agora || agora.key !== s.key || !u) return u;
                var antes = JSON.stringify(agora);
                agora.admin = !!(u.admin || u.isAdmin);
                if (agora.guest) {
                    if (u._id) agora.id = u._id;
                    if (u.name !== undefined) agora.name = u.name;
                    if (u.codeVer !== undefined && u.codeVer !== agora.ver) { delete agora.code; agora.ver = u.codeVer; }
                }
                if (!agora.admin) delete agora.admin;
                if (JSON.stringify(agora) !== antes) FP.ls.setJSON(SESSAO, agora);
                return u;
            });
        },
        inviteCreate: function (note) { return tipo('inviteCreate', 'InviteCreate', { note: note }); },
        inviteList: function () { return tipo('inviteList', 'InviteList'); },
        inviteCancel: function (id) { return tipo('inviteCancel', 'InviteCancel', { id: id }); },
        inviteRename: function (id, note) { return tipo('inviteRename', 'InviteRename', { id: id, note: note }); },
        inviteRenew: function (id, endSessions) { return tipo('inviteRenew', 'InviteRenew', { id: id, endSessions: endSessions }); },
        inviteBlock: function (id) { return tipo('inviteBlock', 'InviteBlock', { id: id }); }
    };
})(window);
