// Armazenamento (FP.store): addons e biblioteca do perfil, em memória e com cópia no aparelho. Grava pela FP.api (sem conta, local.js escreve no aparelho).
// Regra que manda em tudo: antes de gravar um título relê-se o que lá está, para nunca apagar o que se viu depois noutro aparelho.
(function (w) {
    'use strict';
    var FP = w.FP, C = FP.continuar;
    var K_ADDONS = 'fp.addons', K_LIB = 'fp.lib.', K_PEND = 'fp.lib.pend.', K_SRC = 'fp.src';
    var MAX_CACHE = 300, MAX_SRC = 80, MAX_VIDEOS = 40, MAX_WANT = 24;
    var SRC_FRESH_MS = 2 * 3600 * 1000, RESUME_TIMEOUT = 8000, REFRESH_GAP = 5 * 60000;

    var epoca = 0;        // muda quando muda o perfil ou a conta: respostas pedidas antes já não valem
    var revAddons = 0;    // cada alteração local dos addons: uma leitura pedida antes não a pode desfazer
    var escritos = {}, serie = 0;   // id -> número da última gravação local (uma leitura em curso não a pisa)

    function pid() { return (FP.profiles && FP.profiles.id()) || ''; }
    function quem() { return (FP.api.authKey ? FP.api.authKey() : '') || ''; }
    function copia(o) { return o == null ? o : JSON.parse(JSON.stringify(o)); }
    function isoDe(t) { return new Date(t).toISOString(); }
    function agoraIso() { return isoDe(Date.now()); }
    function hoje() { return FP.today(); }
    function semRede(e) { return !!e && !e.api && !(e.status >= 400 && e.status < 500 && e.status !== 429) && !/sem (perfil|sess)/.test(e.message || ''); }

    var S = FP.store = { addons: null, lib: null, addonsReady: false, libReady: false, SRC_FRESH_MS: SRC_FRESH_MS };

    // ====================== mapa de vistos ======================
    // "<id do último visto>:<posição dele + 1>:<bits, deflate, base64>"; bit i = episódio i por (temporada, episódio)

    function ordem(videos) {
        return (videos || []).map(function (v, i) { return { v: v, i: i }; }).filter(function (x) { return x.v && x.v.id; })
            .sort(function (a, b) { return (a.v.season || 0) - (b.v.season || 0) || numero(a.v) - numero(b.v) || a.i - b.i; })
            .map(function (x) { return x.v.id; });
    }
    function numero(v) { return v.episode != null ? v.episode : v.number || 0; }

    // descompressor deflate (RFC 1951), síncrono: os mapas são pequenos e o ecrã precisa da resposta já
    function inflar(b, inicio) {
        var pos = inicio * 8, out = [];
        function bit() { if ((pos >> 3) >= b.length) throw new Error('curto'); var x = (b[pos >> 3] >> (pos & 7)) & 1; pos++; return x; }
        function bits(n) { var x = 0, i; for (i = 0; i < n; i++) x |= bit() << i; return x; }
        function arvore(comp) {
            var cont = [], tab = {}, code = 0, prox = [], i;
            for (i = 0; i < 16; i++) cont[i] = 0;
            comp.forEach(function (l) { if (l) cont[l]++; });
            for (i = 1; i < 16; i++) { code = (code + cont[i - 1]) << 1; prox[i] = code; }
            comp.forEach(function (l, s) { if (l) tab[l + ':' + prox[l]++] = s; });
            return tab;
        }
        function simbolo(t) { var c = 0, l; for (l = 1; l < 16; l++) { c = (c << 1) | bit(); var s = t[l + ':' + c]; if (s !== undefined) return s; } throw new Error('codigo'); }
        var LB = [3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258];
        var LE = [0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0];
        var DB = [1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577];
        var DE = [0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13];
        var fim = 0;
        while (!fim) {
            fim = bit();
            var tipo = bits(2), lit, dist, i;
            if (tipo === 0) {
                pos = (pos + 7) & ~7;
                var n = bits(16); if ((bits(16) ^ 0xffff) !== n) throw new Error('bloco');
                for (i = 0; i < n; i++) out.push(bits(8));
                continue;
            }
            if (tipo === 3) throw new Error('tipo');
            if (tipo === 1) {
                var fl = [], fd = [];
                for (i = 0; i < 288; i++) fl[i] = i < 144 ? 8 : i < 256 ? 9 : i < 280 ? 7 : 8;
                for (i = 0; i < 30; i++) fd[i] = 5;
                lit = arvore(fl); dist = arvore(fd);
            } else {
                var nl = bits(5) + 257, nd = bits(5) + 1, nc = bits(4) + 4, ord = [16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15], cl = [];
                for (i = 0; i < 19; i++) cl[i] = 0;
                for (i = 0; i < nc; i++) cl[ord[i]] = bits(3);
                var ct = arvore(cl), comp = [];
                while (comp.length < nl + nd) {
                    var s = simbolo(ct), rep = 1, val = s;
                    if (s === 16) { if (!comp.length) throw new Error('rep'); val = comp[comp.length - 1]; rep = 3 + bits(2); }
                    else if (s === 17) { val = 0; rep = 3 + bits(3); }
                    else if (s === 18) { val = 0; rep = 11 + bits(7); }
                    while (rep--) comp.push(val);
                }
                lit = arvore(comp.slice(0, nl)); dist = arvore(comp.slice(nl, nl + nd));
            }
            for (;;) {
                var c = simbolo(lit);
                if (c === 256) break;
                if (c < 256) out.push(c);
                else {
                    c -= 257; if (c >= LB.length) throw new Error('comprimento');
                    var len = LB[c] + bits(LE[c]), d = simbolo(dist), atras = DB[d] + bits(DE[d]);
                    if (!(atras <= out.length)) throw new Error('distancia');
                    while (len--) out.push(out[out.length - atras]);
                }
                if (out.length > 65536) throw new Error('grande');
            }
        }
        return out;
    }
    function adler(a) { var x = 1, y = 0, i; for (i = 0; i < a.length; i++) { x = (x + a[i]) % 65521; y = (y + x) % 65521; } return ((y << 16) | x) >>> 0; }
    // escrita: deflate em blocos sem compressão, com o cabeçalho zlib (qualquer leitor de deflate os lê)
    function desinflado(a) {
        var out = [0x78, 0x01], i = 0;
        do {
            var p = a.slice(i, i + 65535), n = p.length;
            i += n;
            out.push(i >= a.length ? 1 : 0, n & 255, n >> 8, ~n & 255, (~n >> 8) & 255);
            out = out.concat(p);
        } while (i < a.length);
        var k = adler(a);
        out.push(k >>> 24, (k >>> 16) & 255, (k >>> 8) & 255, k & 255);
        return out;
    }
    function lerBytes(txt) {
        if (!/^[A-Za-z0-9+/]+={0,2}$/.test(txt) || txt.length % 4) return null;
        var s = atob(txt), b = [], i;
        for (i = 0; i < s.length; i++) b.push(s.charCodeAt(i));
        var zlib = (b[0] & 15) === 8 && ((b[0] << 8) | b[1]) % 31 === 0;
        try {
            var r = inflar(b, zlib ? 2 : 0);
            if (zlib) { var n = b.length, k = adler(r); if (b[n - 4] !== k >>> 24 || b[n - 3] !== ((k >>> 16) & 255) || b[n - 2] !== ((k >>> 8) & 255) || b[n - 1] !== (k & 255)) return null; }
            return r;
        } catch (e) { return null; }
    }
    // {id: 1} dos vistos; {} sem mapa; null quando o texto não se lê sem dúvida contra esta lista de episódios
    function lerVistos(txt, videos) {
        if (!txt) return {};
        var m = /^(.+):([1-9]\d{0,5}):([^:]+)$/.exec(txt);
        if (!m) return null;
        var ids = ordem(videos), n = +m[2], desvio = 0;
        if (ids[n - 1] !== m[1]) {
            // a lista mudou antes da âncora (p. ex. entrou um especial): os bits andam o mesmo que ela andou
            var onde = ids.indexOf(m[1]);
            if (onde < 0) return null;
            desvio = onde - (n - 1);
        }
        var b = lerBytes(m[3]);
        if (!b || b.length * 8 < n) return null;
        var out = {}, i;
        for (i = 0; i < n; i++) if (ids[i + desvio] !== undefined && b[i >> 3] & (1 << (i & 7))) out[ids[i + desvio]] = 1;
        return out;
    }
    function escreverVistos(mapa, videos) {
        var ids = ordem(videos), ult = -1, i;
        for (i = 0; i < ids.length; i++) if (mapa[ids[i]]) ult = i;
        if (ult < 0) return null;
        var b = [];
        for (i = 0; i <= ult >> 3; i++) b[i] = 0;
        for (i = 0; i <= ult; i++) if (mapa[ids[i]]) b[i >> 3] |= 1 << (i & 7);
        return ids[ult] + ':' + (ult + 1) + ':' + btoa(String.fromCharCode.apply(null, desinflado(b)));
    }
    // põe ou tira «ids» no mapa do item; devolve os que mudaram, ou null se o mapa não se pode mexer (fica como estava)
    function marcar(it, videos, ids, visto) {
        var m = lerVistos(it.state.watched, videos);
        if (!m || !videos || !videos.length) return null;
        var existe = {}; ordem(videos).forEach(function (id) { existe[id] = 1; });
        var mudados = ids.filter(function (id) { return existe[id] && !!m[id] !== !!visto; });
        if (!mudados.length) return mudados;
        mudados.forEach(function (id) { if (visto) m[id] = 1; else delete m[id]; });
        it.state.watched = escreverVistos(m, videos);
        return mudados;
    }
    S.watched = { read: lerVistos, write: escreverVistos };

    // ====================== itens ======================

    function estadoNovo() {
        return { lastWatched: null, timeWatched: 0, timeOffset: 0, overallTimeWatched: 0, timesWatched: 0, flaggedWatched: 0, duration: 0, video_id: null, watched: null, noNotif: false };
    }
    function novoItem(meta) {
        var bh = meta.behaviorHints || {}, id = meta.id || meta._id, t = agoraIso();
        var def = bh.defaultVideoId || (meta.type === 'movie' && (meta.behaviorHints || meta.videos) ? id : null);
        return { _id: id, name: meta.name || '', type: meta.type, poster: meta.poster || '', posterShape: 'poster', removed: true, temp: true, _ctime: t, _mtime: t,
            behaviorHints: { defaultVideoId: def, featuredVideoId: bh.featuredVideoId || null, hasScheduledVideos: !!bh.hasScheduledVideos }, state: estadoNovo() };
    }
    function sao(it) {
        if (!it || !it._id) return null;
        it.state = Object.assign(estadoNovo(), it.state);
        return it;
    }
    function eFilme(it) { var v = it.state && it.state.video_id; return it.type === 'movie' || (it.type !== 'series' && (!v || v === it._id)); }
    function naLista(it) { return !!it && !it.removed && !it.temp; }
    function visivel(it) { return !it.removed || !!it.temp; }
    function visto(it) { var s = it.state; return s.flaggedWatched > 0 || s.timesWatched > 0; }
    function lw(it) { return String((it && it.state && it.state.lastWatched) || ''); }
    // o que manda: o visto mais tarde; empate, o gravado mais tarde
    function maisRecente(a, b) {
        if (!a) return b; if (!b) return a;
        if (lw(a) !== lw(b)) return lw(a) > lw(b) ? a : b;
        return String(b._mtime || '') > String(a._mtime || '') ? b : a;
    }
    function porRecente(a, b) { var x = lw(a) || String(a._mtime || ''), y = lw(b) || String(b._mtime || ''); return x < y ? 1 : x > y ? -1 : 0; }

    S.item = function (id) { return (S.lib && S.lib[id]) || null; };
    S.inLibrary = function (id) { return naLista(S.item(id)); };

    // ====================== cópias no aparelho ======================

    S.libKey = function () { var p = pid(); return p ? K_LIB + p : ''; };
    function guardarCopia() {
        var k = S.libKey();
        if (!k || !S.lib) return;
        var l = Object.keys(S.lib).map(function (id) { return S.lib[id]; }).filter(function (it) { return naLista(it) || (it.state && it.state.timeOffset > 0); });
        l.sort(porRecente);
        FP.ls.setJSON(k, l.slice(0, MAX_CACHE));
    }
    function pendentes(p) { return p ? FP.ls.getJSON(K_PEND + p, {}) || {} : {}; }
    function guardarPendentes(p, m) { if (!p) return; if (Object.keys(m).length) FP.ls.setJSON(K_PEND + p, m); else FP.ls.del(K_PEND + p); }
    function juntarPendente(p, it) { var m = pendentes(p); m[it._id] = it; guardarPendentes(p, m); }
    function largarPendente(p, it) {
        var m = pendentes(p);
        if (m[it._id] && String(m[it._id]._mtime || '') <= String(it._mtime || '')) { delete m[it._id]; guardarPendentes(p, m); }
    }

    function copiaDaBiblioteca() {
        var k = S.libKey(), l = k ? FP.ls.getJSON(k, null) : null, pend = pendentes(pid());
        if (!l && !Object.keys(pend).length) return null;
        var m = {};
        (Array.isArray(l) ? l : []).forEach(function (it) { if (sao(it)) m[it._id] = it; });
        Object.keys(pend).forEach(function (id) { var it = sao(pend[id]); if (it) m[id] = maisRecente(m[id], it); });
        return m;
    }
    S.loadCache = function () {
        var a = FP.ls.getJSON(K_ADDONS, null);
        if (Array.isArray(a)) S.addons = a;
        var m = copiaDaBiblioteca();
        if (m) S.lib = m;
    };

    function emMemoria(it) {
        if (!S.lib) S.lib = {};
        S.lib[it._id] = it;
        escritos[it._id] = ++serie;
    }
    function avisar() { FP.emit('library'); }

    // ====================== gravar e reler ======================

    var filas = {};
    function naFila(chave, f) {
        var p = (filas[chave] || Promise.resolve()).then(f, f);
        filas[chave] = p.catch(function () {});
        return p;
    }
    // relê o título: o do servidor, a não ser que o deste aparelho tenha sido visto depois (ou ainda esteja por enviar)
    function reler(id) {
        var p = pid(), local = copia(S.item(id)), pend = copia(pendentes(p)[id] || null);
        var meu = maisRecente(local, pend);
        return FP.api.libraryItem(id).then(function (srv) {
            sao(srv);
            if (!srv) return meu;
            return meu && lw(meu) > lw(srv) ? meu : srv;
        }, function () { return meu; });
    }
    // grava itens do perfil «p»; sem rede ficam pendentes (e conta como feito), recusado pelo servidor relê tudo e falha
    function enviar(p, itens) {
        if (!p) return Promise.resolve();
        if (pid() !== p) { itens.forEach(function (it) { juntarPendente(p, it); }); return Promise.resolve(); }
        var pedido = itens.length === 1 ? FP.api.libraryPut(itens[0]) : FP.api.libraryPutMany(itens);
        return pedido.then(function () { itens.forEach(function (it) { largarPendente(p, it); }); }, function (e) {
            if (semRede(e)) { itens.forEach(function (it) { juntarPendente(p, it); }); return; }
            itens.forEach(function (it) { delete escritos[it._id]; });
            S.refreshLibrary().catch(function () {});
            throw e;
        });
    }
    // altera um título: o ecrã muda já; depois relê-se, aplica-se outra vez sobre o que lá está e grava-se. «muda» tem de dar o mesmo se correr duas vezes
    function alterar(id, meta, muda) {
        var p = pid(), ep = epoca;
        if (!p) return Promise.resolve();
        var ja = copia(S.item(id)) || (meta ? novoItem(meta) : null);
        if (!ja) return Promise.resolve();
        var antes = copia(ja);
        if (muda(ja) === false) return Promise.resolve();
        ja._mtime = agoraIso();
        emMemoria(ja); guardarCopia(); avisar();
        return naFila(id, function () {
            if (ep !== epoca) { juntarPendente(p, ja); return null; }
            return reler(id).then(function (base) {
                // o «reler» devolve o estado deste aparelho quando o servidor não tem nada: aí já vai alterado
                base = base && base._mtime !== ja._mtime ? base : antes;
                var it = copia(base);
                if (muda(it) === false) return null;
                it._mtime = agoraIso();
                if (ep === epoca) { emMemoria(it); guardarCopia(); avisar(); }
                return enviar(p, [it]);
            });
        });
    }

    S.setInLibrary = function (meta, sim) {
        var id = meta.id || meta._id, quando = agoraIso();
        return alterar(id, meta, function (it) {
            if (sim) {
                if (!naLista(it)) it._ctime = quando;
                it.removed = false; it.temp = false;
            } else { it.removed = true; it.temp = it.state.timeOffset > 0; }
            if (!it.name && meta.name) it.name = meta.name;
            if (!it.poster && meta.poster) it.poster = meta.poster;
        });
    };
    S.rewind = function (id) {
        return alterar(id, null, function (it) { it.state.timeOffset = 0; delete it.state.credits; });
    };

    S.flushPending = function () {
        var p = pid();
        if (!p) return Promise.resolve();
        if (S._aEnviar && S._aEnviar.p === p) return S._aEnviar.v;
        var lista = pendentes(p), ids = Object.keys(lista);
        var v = ids.reduce(function (fila, id) {
            return fila.then(function () {
                var it = lista[id];
                if (pid() !== p) return null;
                return FP.api.libraryItem(id).then(function (srv) {
                    if (srv && lw(srv) > lw(it)) { largarPendente(p, it); return null; }
                    if (pid() !== p) return null;
                    return FP.api.libraryPut(it).then(function () { largarPendente(p, it); });
                }).catch(function (e) { if (!semRede(e)) largarPendente(p, it); });
            });
        }, Promise.resolve()).then(function () { S._aEnviar = null; }, function () { S._aEnviar = null; });
        S._aEnviar = { p: p, v: v };
        return v;
    };

    var aLerLib = null;
    S.refreshLibrary = function () {
        var p = pid(), ep = epoca, k = quem(), marca = serie;
        if (!p) return Promise.resolve(S.lib || {});
        if (aLerLib && aLerLib.ep === ep && aLerLib.k === k && aLerLib.marca === marca) return aLerLib.v;
        var v = FP.api.library().then(function (lista) {
            if (ep !== epoca || k !== quem() || p !== pid()) return S.lib || {};
            var m = {}, pend = pendentes(p), mudou = false;
            (lista || []).forEach(function (it) { if (sao(it)) m[it._id] = it; });
            Object.keys(pend).forEach(function (id) {
                var it = sao(pend[id]);
                if (m[id] && (!it || maisRecente(it, m[id]) !== it)) { delete pend[id]; mudou = true; } else if (it) m[id] = it;
            });
            if (mudou) guardarPendentes(p, pend);
            // gravado aqui depois de esta leitura ter saído: fica o daqui
            if (S.lib) Object.keys(S.lib).forEach(function (id) { if (escritos[id] > marca) m[id] = S.lib[id]; });
            S.lib = m; S.libReady = true;
            guardarCopia(); avisar();
            return m;
        });
        aLerLib = { ep: ep, k: k, marca: marca, v: v };
        function solta() { if (aLerLib && aLerLib.v === v) aLerLib = null; }
        v.then(solta, solta);
        return v;
    };

    S.switchProfile = function () {
        epoca++;
        S.lib = null; S.libReady = false; escritos = {};
        if (!pid()) { avisar(); return Promise.resolve(); }
        var copiaLocal = copiaDaBiblioteca();
        if (copiaLocal) S.lib = copiaLocal;
        avisar();
        if (!FP.api.signedIn()) return Promise.resolve();
        var v = S.refreshLibrary().then(function () { return S.flushPending(); }).catch(function () {});
        // com cópia no aparelho não se espera pela rede
        return copiaLocal ? Promise.resolve() : v;
    };

    var ligado = false, ultima = 0;
    function actualizar() {
        ultima = Date.now();
        S.refreshAddons().catch(function () {});
        S.refreshLibrary().then(function () { return S.flushPending(); }).catch(function () {});
    }
    S.start = function () {
        S.loadCache();
        if (FP.api.signedIn()) actualizar();
        if (ligado) return;
        ligado = true;
        if (w.document && w.document.addEventListener) w.document.addEventListener('visibilitychange', function () {
            if (w.document.visibilityState === 'visible' && FP.api.signedIn() && Date.now() - ultima >= REFRESH_GAP) actualizar();
        });
        if (w.addEventListener) w.addEventListener('online', function () { if (FP.api.signedIn()) S.flushPending(); });
    };

    // ====================== addons ======================

    // o conjunto fixo de campos que a conta e a TV guardam (armazenamento.md)
    FP.normManifest = function (m) {
        m = m || {};
        var ou = function (v) { return v === undefined || v === '' ? null : v; };
        var lista = function (v) { return Array.isArray(v) ? v : []; };
        var texto = function (v) { return String(v == null ? '' : v); };
        var objetos = function (v) { return lista(v).filter(function (x) { return x && typeof x === 'object'; }); };
        function extras(c) {
            // forma curta antiga (extraSupported/extraRequired): passa para «extra», senão perdia-se a pesquisa do catálogo
            var l = objetos(c.extra);
            if (!Array.isArray(c.extra)) {
                var obrigatorios = lista(c.extraRequired), nomes = lista(c.extraSupported);
                l = nomes.concat(obrigatorios.filter(function (n) { return nomes.indexOf(n) < 0; })).map(function (n) {
                    return { name: n, isRequired: obrigatorios.indexOf(n) >= 0, options: n === 'genre' ? c.genres : [] };
                });
            }
            return l.map(function (e) { return { name: texto(e.name), isRequired: !!e.isRequired, options: lista(e.options), optionsLimit: e.optionsLimit > 0 ? e.optionsLimit : 1 }; });
        }
        var h = m.behaviorHints || {};
        return {
            id: texto(m.id), version: texto(m.version), name: texto(m.name || m.id),
            contactEmail: ou(m.contactEmail), description: ou(m.description), logo: ou(m.logo), background: ou(m.background),
            types: lista(m.types), resources: lista(m.resources), idPrefixes: Array.isArray(m.idPrefixes) ? m.idPrefixes : null,
            catalogs: objetos(m.catalogs).map(function (c) { return { id: c.id, type: c.type, name: ou(c.name), extra: extras(c) }; }),
            addonCatalogs: objetos(m.addonCatalogs).map(function (c) { return { id: c.id, type: c.type, name: ou(c.name), extraRequired: [], extraSupported: [] }; }),
            behaviorHints: { adult: !!h.adult, p2p: !!h.p2p, configurable: !!h.configurable, configurationRequired: !!h.configurationRequired, epgProvider: !!h.epgProvider }
        };
    };
    function norm(a) {
        var f = a.flags || {};
        return Object.assign({}, a, { manifest: FP.normManifest(a.manifest), flags: Object.assign({}, f, { official: !!f.official, protected: !!f.protected }) });
    }
    function porAddons(l) {
        S.addons = l;
        FP.ls.setJSON(K_ADDONS, l);
        FP.emit('addons');
    }
    var aLerAddons = null;
    S.refreshAddons = function () {
        var ep = epoca, k = quem(), rev = revAddons;
        if (aLerAddons && aLerAddons.k === k && aLerAddons.rev === rev) return aLerAddons.v;
        var v = FP.api.addonCollection().then(function (l) {
            if (k !== quem()) return S.addons || [];
            if (rev !== revAddons) return S.addons || l || [];
            S.addonsReady = true;
            porAddons(l || []);
            return S.addons;
        });
        aLerAddons = { k: k, rev: rev, ep: ep, v: v };
        function solta() { if (aLerAddons && aLerAddons.v === v) aLerAddons = null; }
        v.then(solta, solta);
        return v;
    };
    S.addonsNow = function () { return S.addons !== null ? Promise.resolve(S.addons) : S.refreshAddons(); };
    S.addonInstalled = function (url) { return (S.addons || []).some(function (a) { return a.transportUrl === url; }); };

    function gravarAddons(l) {
        return FP.api.addonCollectionSet(l).catch(function (e) {
            revAddons++;
            return S.refreshAddons().catch(function () {}).then(function () { throw e; });
        });
    }
    // grava a lista inteira (ordenar, configurar): o ecrã muda já e as gravações saem uma de cada vez
    S.setAddons = function (lista) {
        revAddons++;
        porAddons(lista.slice());
        var l = S.addons;
        return naFila(' addons', function () { return gravarAddons(l); });
    };
    // juntar e tirar partem da lista que está no servidor, para não apagar o que se juntou noutro aparelho
    function sobreServidor(muda) {
        return naFila(' addons', function () {
            var k = quem();
            return FP.api.addonCollection().catch(function (e) { if (S.addons === null) throw e; return S.addons; }).then(function (l) {
                if (k !== quem()) throw new Error('mudou de conta');
                var nova = muda((l || []).slice());
                if (!nova) return false;
                revAddons++;
                S.addonsReady = true;
                porAddons(nova);
                return gravarAddons(nova).then(function () { return true; });
            });
        });
    }
    S.addonInstall = function (desc) {
        return sobreServidor(function (l) {
            var i = l.map(function (a) { return a.transportUrl; }).indexOf(desc.transportUrl);
            var a = norm(i < 0 ? desc : Object.assign({}, l[i], desc, { flags: l[i].flags }));
            if (i < 0) l.push(a); else l[i] = a;
            return l;
        });
    };
    S.addonUninstall = function (url) {
        function preso(a) { return a.transportUrl === url && a.flags && a.flags.protected; }
        if ((S.addons || []).some(preso)) return Promise.resolve(false);
        return sobreServidor(function (l) { return l.some(preso) ? null : l.filter(function (a) { return a.transportUrl !== url; }); });
    };

    // ====================== episódios ======================

    var videos = FP.lru(MAX_VIDEOS), aPedir = {}, falhou = {}, fila = [], activos = 0;
    S.videosOf = function (id) { var v = videos.get(id); return v && v.length ? v : null; };
    S.loadVideos = function (id, tipo) {
        if (videos.has(id)) return Promise.resolve(videos.get(id));
        if (aPedir[id]) return aPedir[id];
        var p = aPedir[id] = Promise.resolve().then(function () { return FP.addons.meta(tipo || 'series', id); }).then(function (m) {
            var l = (m && m.videos) || [];
            delete aPedir[id];
            videos.set(id, l);
            if (l.length) avisar();
            return l;
        }, function (e) { delete aPedir[id]; falhou[id] = Date.now(); throw e; });
        return p;
    };
    function proximoPedido() {
        while (activos < 2 && fila.length) {
            var x = fila.shift();
            activos++;
            S.loadVideos(x.id, x.tipo).catch(function () {}).then(function () { activos--; proximoPedido(); });
        }
    }
    S.wantVideos = function (id, tipo) {
        if (videos.has(id) || aPedir[id] || Date.now() - (falhou[id] || 0) < 60000 || fila.some(function (x) { return x.id === id; })) return;
        var it = S.item(id);
        fila.push({ id: id, tipo: tipo || (it && it.type) || 'series' });
        proximoPedido();
    };
    function vistosDe(it, l) { return lerVistos(it.state.watched, l); }
    S.plan = function (it, lista) {
        var l = lista || S.videosOf(it._id), filme = eFilme(it);
        return C.plan(filme ? 'movie' : 'series', it._id, it.state, l, filme ? null : vistosDe(it, l), hoje());
    };
    S.episodeWatched = function (id, video, lista) {
        var it = S.item(id), l = lista || S.videosOf(id);
        if (!it || !it.state.watched) return false;
        var m = vistosDe(it, l);
        return !!(m && m[video && video.id || video]);
    };
    S.card = function (it) {
        var filme = eFilme(it), k = C.card(filme ? 'movie' : 'series', it.state, S.plan(it), S.videosOf(it._id));
        if (k.badge) k.badge = FP.t(k.badge);
        return k;
    };
    S.progressOf = function (it) {
        var l = it && S.videosOf(it._id);
        if (!l) return null;
        var m = vistosDe(it, l);
        if (!m) return null;
        var p = S.plan(it, l), r = C.seasonProgress(l, m, p.kind === 'NONE' ? null : p.videoId, hoje());
        // por começar não se diz nada: só a partir do primeiro visto
        return r && r.total > 0 && r.seen > 0 ? r : null;
    };
    S.progressPct = function (it) {
        var s = it && it.state;
        return s && s.duration > 0 && s.timeOffset > 0 ? Math.min(100, s.timeOffset * 100 / s.duration) : 0;
    };

    // ---------- Continuar a ver ----------
    var acertados = {};
    function depois(chave, f) {
        if (acertados[chave]) return;
        acertados[chave] = 1;
        setTimeout(function () { var p = f(); if (p) p.catch(function () { delete acertados[chave]; }); }, 0);
    }
    // o guardado já tinha acabado: passa ao seguinte na conta (e o acabado fica visto)
    function passarAoSeguinte(it, l, de, para) {
        depois(pid() + '|' + it._id + '|' + de, function () {
            return alterar(it._id, null, function (x) {
                if (x.state.video_id !== de) return false;
                marcar(x, l, [de], true);
                x.state.video_id = para; x.state.timeOffset = 1; x.state.timeWatched = 0; x.state.duration = 0; delete x.state.credits;
            });
        });
    }
    S.continueItems = function () {
        var out = [], pedidos = 0;
        Object.keys(S.lib || {}).map(function (id) { return S.lib[id]; })
            .filter(function (it) { return it.state && it.state.timeOffset > 0 && visivel(it) && it.type !== 'other'; })
            .sort(porRecente)
            .forEach(function (it) {
                if (eFilme(it)) {
                    if (!C.isDone(it.state, true)) out.push(it);
                    else depois(pid() + '|' + it._id + '|visto', function () {
                        return alterar(it._id, null, function (x) {
                            if (!C.isDone(x.state, true)) return false;
                            if (!x.state.flaggedWatched) { x.state.flaggedWatched = 1; x.state.timesWatched = (x.state.timesWatched || 0) + 1; }
                            x.state.timeOffset = 0; delete x.state.credits;
                        });
                    });
                    return;
                }
                var l = S.videosOf(it._id);
                if (!l && pedidos < MAX_WANT) { pedidos++; S.wantVideos(it._id, it.type); }
                var p = S.plan(it, l);
                if (p.kind === 'NONE') return;
                if (p.kind === 'NEXT' && p.advancedFrom && p.advancedFrom === it.state.video_id) passarAoSeguinte(it, l, p.advancedFrom, p.videoId);
                out.push(it);
            });
        return out;
    };

    S.resumeFor = function (id, videoId) {
        var it = S.item(id);
        if (!it) return 0;
        var s = it.state;
        if ((s.video_id || id) !== videoId || !(s.timeOffset >= C.MIN_RESUME_MS) || C.isDone(s, eFilme(it))) return 0;
        return s.timeOffset;
    };
    S.resumeVideo = function (id) {
        var it = S.item(id);
        if (!it) return null;
        var p = S.plan(it);
        return p.kind === 'NONE' ? null : p.videoId;
    };

    // ====================== progresso ======================

    // o leitor deu um ponto: actualiza o item. «agora» é quando se viu; «creditos» é onde começa o genérico (ms)
    S.applyProgress = function (it, meta, lista, videoId, tempo, duracao, acabou, agora, dia, creditos) {
        var s = it.state = Object.assign(estadoNovo(), it.state), mesmo = s.video_id === videoId;
        var somar = Math.max(0, tempo - (mesmo ? s.timeOffset : 0));
        if (!mesmo) s.timeWatched = 0;
        s.timeWatched += somar; s.overallTimeWatched += somar;
        s.lastWatched = typeof agora === 'number' ? isoDe(agora) : agora;
        s.duration = duracao || (mesmo ? s.duration : 0);
        s.video_id = videoId; s.timeOffset = tempo;
        if (creditos > 0) s.credits = { v: videoId, ms: creditos }; else if (!s.credits || s.credits.v !== videoId) delete s.credits;
        var filme = it.type === 'movie' || (it.type !== 'series' && videoId === it._id);
        if (acabou || C.isDone(s, filme)) {
            delete s.credits;
            if (filme) {
                s.flaggedWatched = 1; s.timesWatched = (s.timesWatched || 0) + 1; s.timeOffset = 0;
                it.removed = true; it.temp = false;
            } else {
                var l = lista && lista.length ? lista : null;
                if (l) marcar(it, l, [videoId], true);
                var seg = l ? C.nextEpisodeId(l, videoId, dia) : null;
                if (seg) { s.video_id = seg; s.timeOffset = 1; s.timeWatched = 0; s.duration = 0; }
                else if (l) s.timeOffset = 0;
                else s.timeOffset = s.duration || tempo;
            }
        }
        if (it.removed && !it.temp && s.timeOffset > 0) it.temp = true;
        it._mtime = agoraIso();
        return it;
    };
    S.saveProgress = function (meta, videoId, tempo, duracao, acabou, extra) {
        var p = pid(), ep = epoca, at = (extra && extra.at) || Date.now(), creditos = (extra && extra.credits) || 0;
        if (!p || !meta || !meta.id) return Promise.resolve();
        var listaP = meta.type !== 'series' ? Promise.resolve(null)
            : meta.videos && meta.videos.length ? Promise.resolve(meta.videos)
                : S.loadVideos(meta.id, meta.type).catch(function () { return null; });
        return naFila(meta.id, function () {
            return listaP.then(function (l) {
                if (ep !== epoca) return null;
                return reler(meta.id).then(function (base) {
                    if (ep !== epoca) return null;
                    var it = copia(base) || novoItem(meta);
                    if (lw(it) > isoDe(at)) {   // outro aparelho gravou depois: o ponto dele fica
                        var fim = acabou || C.isDone({ timeOffset: tempo, duration: duracao, video_id: videoId, credits: creditos > 0 ? { v: videoId, ms: creditos } : null }, meta.type === 'movie');
                        if (!fim || meta.type === 'movie') return null;
                        var m = marcar(it, l, [videoId], true);
                        if (!m || !m.length) return null;
                        it._mtime = agoraIso();
                    } else S.applyProgress(it, meta, l, videoId, tempo, duracao, acabou, at, hoje(), creditos);
                    emMemoria(it); guardarCopia(); avisar();
                    return enviar(p, [it]);
                });
            });
        });
    };

    // ====================== vistos ======================

    function lista(meta, l) {
        if (l && l.length) return Promise.resolve(l);
        return S.loadVideos(meta.id || meta._id, meta.type).catch(function () { return []; });
    }
    S.setWatched = function (meta, videoId, sim, l) {
        var id = meta.id || meta._id;
        if (!videoId) return alterar(id, meta, function (it) {
            var s = it.state;
            if (sim) { if (!visto(it)) s.timesWatched = 1; s.flaggedWatched = 1; s.timeOffset = 0; delete s.credits; }
            else { s.flaggedWatched = 0; s.timesWatched = 0; }
        });
        return lista(meta, l).then(function (ll) {
            return alterar(id, meta, function (it) { if (!marcar(it, ll, [videoId], sim)) return false; });
        });
    };
    S.airedOfSeason = function (l, temporada) {
        var dia = hoje();
        return (l || []).filter(function (v) { var r = String((v && (v.released || v.firstAired)) || '').slice(0, 10); return v && v.id && v.season === temporada && !(r && r > dia); })
            .sort(function (a, b) { return numero(a) - numero(b); }).map(function (v) { return v.id; });
    };
    var PONTEIRO = ['video_id', 'timeOffset', 'timeWatched', 'duration', 'lastWatched'];
    S.setSeasonWatched = function (meta, ids, sim, l) {
        var id = meta.id || meta._id, p = pid(), ep = epoca, quando = agoraIso(), dia = hoje();
        var feito = { bits: [], antes: null, depois: null };
        function nada() { return Promise.resolve(); }
        if (!p) return Promise.resolve(nada);
        return lista(meta, l).then(function (ll) {
            return naFila(id, function () {
                return reler(id).then(function (base) {
                    if (ep !== epoca) return nada;
                    var it = copia(base) || novoItem(meta), s = it.state;
                    var mudados = marcar(it, ll, ids, sim);
                    if (!mudados) throw new Error('mapa de vistos ilegível');
                    var antes = { temp: it.temp };
                    PONTEIRO.forEach(function (k) { antes[k] = s[k]; });
                    var vistos = lerVistos(s.watched, ll) || {};
                    if (sim) {
                        var aMeio = s.timeOffset >= C.MIN_RESUME_MS && s.video_id && ids.indexOf(s.video_id) < 0 && !vistos[s.video_id] && !C.isDone(s, false);
                        if (!aMeio) {
                            var seg = ids[ids.length - 1];
                            do { seg = C.nextEpisodeId(ll, seg, dia); } while (seg && vistos[seg]);
                            if (seg) { s.video_id = seg; s.timeOffset = 1; s.timeWatched = 0; s.duration = 0; s.lastWatched = quando; if (it.removed) it.temp = true; }
                            else s.timeOffset = 0;
                        }
                    } else if (!Object.keys(vistos).length && !(s.timeOffset >= C.MIN_RESUME_MS)) s.timeOffset = 0;
                    var mudou = PONTEIRO.some(function (k) { return antes[k] !== s[k]; }) || antes.temp !== it.temp;
                    if (!mudados.length && !mudou) return nada;
                    feito.bits = mudados; feito.antes = antes; feito.depois = { temp: it.temp };
                    PONTEIRO.forEach(function (k) { feito.depois[k] = s[k]; });
                    it._mtime = agoraIso();
                    emMemoria(it); guardarCopia(); avisar();
                    return enviar(p, [it]).then(function () { return anular; });
                });
            });
            function anular() {
                if (ep !== epoca) return Promise.resolve();
                return alterar(id, meta, function (it) {
                    var s = it.state;
                    marcar(it, ll, feito.bits, !sim);
                    // o ponto só volta atrás se ninguém lhe mexeu entretanto
                    if (PONTEIRO.every(function (k) { return s[k] === feito.depois[k]; })) {
                        PONTEIRO.forEach(function (k) { s[k] = feito.antes[k]; });
                        it.temp = feito.antes.temp;
                    }
                });
            }
        });
    };

    // ====================== em lote ======================

    // relê a biblioteca uma vez, aplica a cada título e grava tudo num só pedido
    function emLote(ids, muda) {
        var p = pid(), ep = epoca;
        ids = ids.filter(function (id) { return S.item(id); });
        if (!p || !ids.length) return Promise.resolve();
        var antes = {};
        ids.forEach(function (id) { antes[id] = copia(S.item(id)); });
        ids.forEach(function (id) { var it = copia(antes[id]); muda(it); it._mtime = agoraIso(); emMemoria(it); });
        guardarCopia(); avisar();
        return naFila(' lote', function () {
            return Promise.all(ids.map(function (id) { return filas[id]; })).then(function () {
                return FP.api.library().then(function (l) { var m = {}; (l || []).forEach(function (it) { if (sao(it)) m[it._id] = it; }); return m; }, function () { return {}; });
            }).then(function (srv) {
                if (ep !== epoca) return null;
                var itens = ids.map(function (id) {
                    var meu = antes[id], base = srv[id] && !(lw(meu) > lw(srv[id])) ? srv[id] : meu, it = copia(base);
                    muda(it); it._mtime = agoraIso(); emMemoria(it);
                    return it;
                });
                guardarCopia(); avisar();
                return enviar(p, itens);
            });
        });
    }
    S.libSetRemovedMany = function (ids, removido) {
        return emLote(ids, function (it) { it.removed = !!removido; it.temp = !!removido && it.state.timeOffset > 0; });
    };
    S.libSeenOut = function (ids) {
        var snaps = ids.map(function (id) { return copia(S.item(id)); }).filter(Boolean);
        var done = emLote(ids, function (it) {
            var s = it.state;
            if (!visto(it)) s.timesWatched = 1;
            s.flaggedWatched = 1; s.timeOffset = 0; delete s.credits;
            it.removed = true; it.temp = false;
        });
        return { snaps: snaps, done: done };
    };
    S.libRestoreMany = function (snaps) {
        var por = {};
        (snaps || []).forEach(function (x) { por[x._id] = x; });
        return emLote(Object.keys(por), function (it) {
            var x = por[it._id];
            it.removed = x.removed; it.temp = x.temp;
            it.state.flaggedWatched = x.state.flaggedWatched; it.state.timesWatched = x.state.timesWatched;
            if (!(lw(it) > lw(x))) { it.state.timeOffset = x.state.timeOffset; if (x.state.credits) it.state.credits = x.state.credits; }
        });
    };

    // ====================== fontes ======================

    function fontes() { var m = FP.ls.getJSON(K_SRC, {}); return m && typeof m === 'object' ? m : {}; }
    S.rememberSource = function (videoId, f) {
        if (!videoId || !f || !/^https?:\/\//i.test(f.url || '')) return;
        var m = fontes();
        m[videoId] = { url: f.url, name: f.name || '', description: f.description || '', behaviorHints: f.behaviorHints || {}, addon: f.addon || null, t: Date.now() };
        var k = Object.keys(m).sort(function (a, b) { return m[a].t - m[b].t; });
        while (k.length > MAX_SRC) delete m[k.shift()];
        FP.ls.setJSON(K_SRC, m);
    };
    S.savedSource = function (videoId) { return fontes()[videoId] || null; };
    S.latestSourceOfSeries = function (serieId, excepto) {
        var m = fontes(), best = null;
        Object.keys(m).forEach(function (k) { if (k !== excepto && k.indexOf(serieId + ':') === 0 && (!best || m[k].t > best.t)) best = m[k]; });
        return best;
    };

    function paraComparar(f) {
        var h = f.behaviorHints || {};
        return C.srcOf(f.addon && f.addon.name, f.name, f.description, f.url, h.filename, h.videoSize);
    }
    // a fonte, entre «lista», que é a mesma que «ref»
    function igual(ref, l) {
        var cands = (l || []).filter(function (f) { return f && f.url; }).map(function (f) { var c = paraComparar(f); c.fonte = f; return c; });
        var m = C.matchNext(paraComparar(ref), cands);
        return m ? m.fonte : null;
    }
    function referencia(meta, videoId) { return S.savedSource(videoId) || (meta.type === 'series' ? S.latestSourceOfSeries(meta.id, videoId) : null); }
    function fresca(videoId) { var f = S.savedSource(videoId); return f && Date.now() - f.t < SRC_FRESH_MS ? f : null; }

    var pedidoDeRetoma = 0;
    S.resumeDirect = function (meta, videoId, recurso) {
        var meu = ++pedidoDeRetoma, clique = Date.now(), acabado = false, parar = null, t = 0, rota = w.location && w.location.hash;
        function vale() { return meu === pedidoDeRetoma && !acabado && (!w.location || w.location.hash === rota); }
        function largar() { clearTimeout(t); if (parar) { parar(); parar = null; } }
        function desistir() { if (!vale()) return; acabado = true; largar(); recurso(); }
        function tocar(f) {
            if (!vale()) return;
            acabado = true; largar();
            var ocupado = FP.emUso && FP.emUso.check ? FP.emUso.check(f) : Promise.resolve(false);
            ocupado.catch(function () { return false; }).then(function (sim) {
                if (meu !== pedidoDeRetoma) return;
                if (sim || !FP.player.play(meta, videoId, f, clique)) recurso();
            });
        }
        var ja = fresca(videoId);
        if (ja) { tocar(ja); return; }
        var ref = referencia(meta, videoId);
        if (!ref) { desistir(); return; }
        t = setTimeout(desistir, RESUME_TIMEOUT);
        S.addonsNow().then(function (addons) {
            if (!vale()) return;
            var cancelar = FP.addons.streams(addons, meta.type, videoId, function (l, fim) {
                var f = igual(ref, l);
                if (f) tocar(f); else if (fim) desistir();
            });
            if (acabado) cancelar(); else parar = cancelar;
        }, desistir);
    };
    // na app: o leitor prepara já o endereço que o «Continuar» vai abrir
    S.warmContinue = function (meta, videoId, l) {
        var N = w.FramePlayNative || w.GabiFlixNative;
        if (!FP.app || !N || typeof N.warm !== 'function') return false;
        var f = fresca(videoId);
        if (!f && l) { var ref = referencia(meta, videoId); f = ref && igual(ref, l); }
        if (!f || !/^https?:\/\//i.test(f.url || '')) return false;
        try { N.warm(f.url); } catch (e) { return false; }
        return true;
    };
})(window);
