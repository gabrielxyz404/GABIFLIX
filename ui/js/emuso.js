// «Em uso»: o Real-Debrid só aceita 1 reprodução de cada vez por conta (o TorBox 5) e a conta é partilhada. Aqui pergunta-se o que está a tocar nos
// outros aparelhos (para a janela de fontes avisar) e, no Mac, diz-se o que este está a tocar. Nunca para nada do que os outros veem; com o Real-Debrid ocupado a janela não abre
// fontes Real-Debrid. Sem rede não há aviso nem bloqueio.
// No telemóvel Android o início e o fim são registados pela própria app (tv/EmUso.java): a página só lhe entrega a identidade com o vídeo.
// No Mac o leitor é uma janela por cima desta: a app chama window.gfPlayerState(aberto, nome, descrição) ao abrir, de 10 em 10 s e ao fechar.
(function (w) {
    'use strict';
    var FP = w.FP, TB_MAX = 5, BEAT = 55000, ID_KEY = 'fp.deviceId';

    function deviceId() {
        var id = FP.ls.get(ID_KEY);
        if (!id) { id = ''; for (var i = 0; i < 4; i++) id += Math.random().toString(36).slice(2, 8); FP.ls.set(ID_KEY, id); }
        return id;
    }
    function device() { return FP.app === 'mac' ? 'mac' : FP.app === 'android' ? 'phone' : 'web'; }
    function profile() { return (FP.profiles && FP.profiles.current()) || { id: (FP.profiles && FP.profiles.id()) || '', name: '' }; }
    function identity() {
        if (!FP.api.signedIn()) return null;
        var p = profile();
        return { authKey: FP.api.authKey(), profileId: p.id, profileName: p.name || '', device: device(), deviceId: deviceId() };
    }
    /** 'rd', 'tb' ou '': o mesmo reconhecimento das etiquetas dos cartões */
    function providerOf(st) {
        var s = st ? FP.fontes.parse(st).service : '';
        return s === 'RD' ? 'rd' : s === 'TB' ? 'tb' : '';
    }

    // ---------- o que os outros estão a ver ----------
    function state(list) {
        var rd = list.filter(function (u) { return u.provider === 'rd'; }), tb = list.filter(function (u) { return u.provider === 'tb'; });
        var busy = {};
        if (rd.length >= 1) busy.RD = true;
        if (tb.length >= TB_MAX) busy.TB = true;
        var banner = busy.RD && busy.TB ? FP.t('O Real-Debrid e o TorBox estão em uso.')
            : busy.RD ? FP.t('O Real-Debrid está em uso. Escolhe uma fonte TorBox.')
                : busy.TB ? FP.t('O TorBox está em uso (5 reproduções). Escolhe uma fonte Real-Debrid.') : '';
        return { busy: busy, banner: banner };
    }
    function fetchState() {
        if (!FP.api.signedIn()) return Promise.resolve(state([]));
        return FP.api.call('playingList', { type: 'PlayingList', deviceId: deviceId() })
            .then(function (r) {
                // a transferência deste telemóvel regista-se para os outros verem; aqui não conta como «outro aparelho» (pausa quando se vê por Real-Debrid)
                var mine = (FP.dl && FP.dl.emUsoTitle()) || '';
                return state(((r && r.playing) || []).filter(function (u) { return !mine || u.title !== mine; }));
            }, function () { return state([]); });
    }
    /** o que está em uso NESTE momento (antes de bloquear ou de tocar às cegas): responde em 1,5 s no máximo; sem resposta, nada em uso */
    function fresh() {
        return Promise.race([fetchState(), new Promise(function (ok) { setTimeout(function () { ok(state([])); }, 1500); })]);
    }
    /** «Continuar»: o serviço desta fonte está cheio? */
    function check(st) {
        var p = providerOf(st);
        if (!p || !FP.api.signedIn()) return Promise.resolve(false);
        return fresh().then(function (s) { return !!s.busy[p.toUpperCase()]; });
    }
    function confirmText() { return FP.t('O TorBox já está em uso noutro aparelho e pode não funcionar. Continuar?'); }

    // ---------- o que este Mac está a ver ----------
    var ses = null, queue = Promise.resolve();
    function chain(fn) { queue = queue.then(fn).catch(function () {}); }
    function call(method, body) { return FP.api.call(method, body); }
    function sendStart(s) {
        var i = identity(); if (!i) return;
        return call('playingStart', { type: 'PlayingStart', provider: s.provider, profileId: i.profileId, profileName: i.profileName, device: i.device, deviceId: i.deviceId, title: s.title })
            .then(function (r) { s.playId = r && r.playId; });
    }
    function begin(st, title) {
        var p = providerOf(st);
        if (!p) { stop(); return; }
        var s = ses = { provider: p, title: String(title || ''), playId: null, last: Date.now() };
        chain(function () { return sendStart(s); });
    }
    function beat() {
        var s = ses; if (!s) return;
        s.last = Date.now();
        chain(function () {
            if (!s.playId) return sendStart(s);
            return call('playingBeat', { type: 'PlayingBeat', playId: s.playId }).then(function (r) { if (!r || !r.ok) return sendStart(s); });
        });
    }
    function stop() {
        var s = ses; ses = null;
        if (s) chain(function () { return s.playId ? call('playingStop', { type: 'PlayingStop', playId: s.playId }) : null; });
    }
    var lastTitle = '';
    w.gfPlayerState = function (open, name, desc) {
        if (!open) { stop(); return; }
        var p = providerOf({ name: name, description: desc });
        if (!p) { stop(); return; }
        if (!ses || ses.provider !== p) begin({ name: name, description: desc }, lastTitle);
        else if (Date.now() - ses.last >= BEAT) beat();
    };
    w.addEventListener('pagehide', stop);

    FP.emUso = { identity: identity, providerOf: providerOf, state: state, fetch: fetchState, fresh: fresh, check: check, confirmText: confirmText, stop: stop,
        begin: function (st, title) { lastTitle = String(title || ''); begin(st, title); } };
})(window);
