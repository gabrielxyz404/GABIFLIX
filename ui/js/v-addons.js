// Addons: o painel dos addons da conta. Contadores por função, estado de cada addon (e "Testar"), ordem, configurar, adicionar por endereço e remover com confirmação.
// A lista vive na conta (addonCollectionGet/Set), por isso o que se muda aqui vale no telemóvel, no Mac e na TV.
// Os endereços dos addons levam as chaves do utilizador: nunca aparecem no ecrã, em avisos nem em registos, e não há "Partilhar".
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    function hints(m) { return (m && m.behaviorHints) || {}; }
    function needsTrust(m) { return (m.resources || []).some(function (r) { var n = typeof r === 'string' ? r : r && r.name; return n === 'player' || n === 'library'; }); }
    function openExternal(url) { try { var u = new URL(url); w.open(/^https?:$/.test(u.protocol) ? url : 'about:blank', '_blank'); } catch (e) {} }

    // ---------- manifestos ----------
    // o manifesto como a conta o guarda (mesmos campos e valores por omissão)
    function normExtra(e) { return (e || []).map(function (x) { return { name: x.name, isRequired: !!x.isRequired, options: x.options || [], optionsLimit: x.optionsLimit || 1 }; }); }
    function normManifest(m) {
        var bh = m.behaviorHints || {};
        return {
            id: m.id, version: m.version, name: m.name, contactEmail: m.contactEmail || null, description: m.description || null, logo: m.logo || null, background: m.background || null,
            types: m.types || [], resources: m.resources || [], idPrefixes: m.idPrefixes || null,
            catalogs: (m.catalogs || []).map(function (c) { return { id: c.id, type: c.type, name: c.name || null, extra: normExtra(c.extra) }; }),
            addonCatalogs: (m.addonCatalogs || []).map(function (c) { return { id: c.id, type: c.type, name: c.name || null, extraRequired: [], extraSupported: [] }; }),
            behaviorHints: { adult: !!bh.adult, p2p: !!bh.p2p, configurable: !!bh.configurable, configurationRequired: !!bh.configurationRequired, epgProvider: !!bh.epgProvider }
        };
    }
    FP.normManifest = normManifest;

    // ---------- janelas ----------
    var stack = [];
    document.addEventListener('keydown', function (e) {
        var top = stack[stack.length - 1]; if (!top) return;
        if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); top.close(); }
        else if (e.key === 'Tab') {
            var f = [top.box].concat([].filter.call(top.box.querySelectorAll('a[href],button,input,[tabindex]'), function (x) { return x.tabIndex >= 0 && !x.disabled && x.offsetParent !== null; }));
            if (!f.length) return;
            var i = f.indexOf(document.activeElement);
            if (e.shiftKey && i <= 0) { e.preventDefault(); f[f.length - 1].focus(); } else if (!e.shiftKey && (i < 0 || i === f.length - 1)) { e.preventDefault(); f[0].focus(); }
        }
    }, true);
    // { cls, title, body (nó), buttons [{label, cls, disabled, onClick}], onClose, background, focus: 'input' }
    function modal(o) {
        var ov = el('div', 'fp-md ' + (o.cls || '')), box = el('div', 'fp-md-box'); box.tabIndex = 0; box.setAttribute('role', 'dialog'); box.setAttribute('aria-modal', 'true'); box.setAttribute('aria-label', o.title);
        var bg = el('div', 'fp-md-bg'); if (o.background) bg.style.backgroundImage = 'url("' + o.background + '")';
        var x = el('div', 'fp-md-x'); x.tabIndex = 0; x.setAttribute('role', 'button'); x.setAttribute('aria-label', FP.t('Fechar')); x.appendChild(FP.line('close'));
        var ct = el('div', 'fp-md-content'), title = el('div', 'fp-md-title', o.title), body = el('div', 'fp-md-body'), bts = el('div', 'fp-md-btns');
        box.appendChild(bg); box.appendChild(x); ct.appendChild(title); body.appendChild(o.body); ct.appendChild(body);
        var btnEls = [];
        (o.buttons || []).forEach(function (b) {
            var bt = el('div', 'fp-md-btn' + (b.cls ? ' ' + b.cls : ''), null); bt.tabIndex = 0; bt.setAttribute('role', 'button'); bt.setAttribute('data-fp', b.id || '');
            bt.appendChild(el('div', 'fp-md-btn-label', b.label));
            if (b.disabled) bt.classList.add('disabled');
            function go(e) { if (bt.classList.contains('disabled')) return; b.onClick(e); }
            bt.addEventListener('click', go); bt.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go(e); } });
            bts.appendChild(bt); btnEls.push(bt);
        });
        if (btnEls.length) ct.appendChild(bts);
        box.appendChild(ct); ov.appendChild(box);
        var h = { el: ov, box: box, buttons: btnEls, body: body, closed: false, close: function () { if (h.closed) return; h.closed = true; var i = stack.indexOf(h); if (i >= 0) stack.splice(i, 1); ov.remove(); if (o.onClose) o.onClose(); }, silent: function () { h.closed = true; var i = stack.indexOf(h); if (i >= 0) stack.splice(i, 1); ov.remove(); } };
        x.addEventListener('click', h.close); x.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); h.close(); } });
        ov.addEventListener('mousedown', function (e) { if (e.target === ov) h.close(); });
        document.body.appendChild(ov); stack.push(h);
        if (o.focus) { var f = box.querySelector(o.focus); if (f) f.focus(); }
        return h;
    }

    FP.modal = modal;

    // ---------- papéis, textos e logótipos ----------
    var IC = {
        fonte: 'M8 5.5l10 6.5-10 6.5z', leg: 'M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM7 12h3M13 12h4M7 15.5h6M16 15.5h1',
        cat: 'M5 4h5v5H5zM14 4h5v5h-5zM5 14h5v5H5zM14 14h5v5h-5z', ficha: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM12 11v5M12 8v.1',
        cfg: 'M4 7h8M18 7h2M4 17h2M12 17h8M15 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5zM9 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5z',
        lixo: 'M5 7h14M10 7V5h4v2M7 7l1 12h8l1-12M10.5 11v5M13.5 11v5', mais: 'M12 5v14M5 12h14', cima: 'M6 14l6-6 6 6', baixo: 'M6 10l6 6 6-6',
        link: 'M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1', check: 'M5 12.5l4.5 4.5L19 7.5',
        cadeado: 'M7 11V8a5 5 0 0 1 10 0v3M6 11h12v9H6z', pulso: 'M3 12h4l2.5-6 4 12 2.5-6h5', x: 'M6 6l12 12M18 6L6 18',
        ext: 'M10 5H6.5A2.5 2.5 0 0 0 4 7.5v10A2.5 2.5 0 0 0 6.5 20h10a2.5 2.5 0 0 0 2.5-2.5V14M14 4h6v6M20 4l-9 9', volta: 'M4 9h11a5 5 0 0 1 0 10H8M4 9l4-4M4 9l4 4'
    };
    function icon(n, s) { var e = FP.svg(IC[n], s || 20, false, '1.8'); e.setAttribute('class', 'fp-ap-i'); return e; }
    var PAPEL = { fonte: FP.t('Fontes'), leg: FP.t('Legendas'), cat: FP.t('Catálogos'), ficha: FP.t('Fichas') };
    var GRUPO = { fonte: FP.t('Fontes'), leg: FP.t('Legendas'), cat: FP.t('Catálogos e fichas') };
    function noop() {}
    function hash(s) { var h = 2166136261; s = String(s); for (var i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); } return (h >>> 0).toString(36); }
    function secure(url) { return String(url).replace(/^stremio:\/\//i, 'https://'); }
    function nomeDe(m) { var n = typeof m.name === 'string' && m.name.trim() ? m.name.trim() : m.id; return String(n || FP.t('Addon')).replace(/stremio/gi, 'FramePlay'); }
    function recursos(m) { return (m.resources || []).map(function (r) { return typeof r === 'string' ? r : r && r.name; }); }
    // para que serve: vem do manifesto (stream = Fontes, subtitles = Legendas, catalog = Catálogos, meta = Fichas)
    function papeis(m) {
        var r = recursos(m), out = [];
        if (r.indexOf('stream') >= 0) out.push('fonte');
        if (r.indexOf('subtitles') >= 0) out.push('leg');
        if (r.indexOf('catalog') >= 0 || (m.catalogs || []).length) out.push('cat');
        if (r.indexOf('meta') >= 0) out.push('ficha');
        return out;
    }
    function noGrupo(m, g) { var p = papeis(m); return g === 'cat' ? (p.indexOf('cat') >= 0 || p.indexOf('ficha') >= 0) : p.indexOf(g) >= 0; }
    var TIPOS = { movie: FP.t('filmes'), series: FP.t('séries'), anime: FP.t('anime') };   // os outros (other, channel, tv...) não aparecem
    function juntar(a) { return a.length < 2 ? (a[0] || '') : a.slice(0, -1).join(', ') + ' e ' + a[a.length - 1]; }
    function cap(s) { return s ? s.charAt(0).toUpperCase() + s.slice(1) : s; }
    function tipos(m) { return juntar(Object.keys(TIPOS).filter(function (k) { return (m.types || []).indexOf(k) >= 0; }).map(function (k) { return TIPOS[k]; })); }
    // frases que se conhecem (tradução) e, nas outras, uma frase gerada pelo papel; a descrição do autor (em inglês) não se mostra
    var CONHECIDAS = [
        [/^the official addon for movie and series catalogs/i, FP.t('Catálogos e fichas de filmes e séries.')],
        [/^provides torrent streams from scraped torrent providers/i, FP.t('Procura fontes de vídeo (torrents) para filmes e séries.')],
        [/^opensubtitles v3 addon/i, FP.t('Dá legendas do OpenSubtitles em muitas línguas.')]
    ];
    function frase(m) {
        var d = typeof m.description === 'string' ? m.description.trim() : '', i;
        for (i = 0; i < CONHECIDAS.length; i++) if (CONHECIDAS[i][0].test(d)) return CONHECIDAS[i][1];
        var p = papeis(m), t = tipos(m), partes = [];
        if (p.indexOf('fonte') >= 0) partes.push(FP.t('procura fontes de vídeo'));
        if (p.indexOf('leg') >= 0) partes.push(FP.t('dá legendas'));
        if (p.indexOf('cat') >= 0) partes.push(FP.t('acrescenta listas de títulos'));
        if (p.indexOf('ficha') >= 0) partes.push(partes.length ? FP.t('dá a informação dos títulos') : FP.t('dá a informação dos títulos: sinopse, elenco e episódios'));
        if (!partes.length) return FP.t('Addon sem função que o FramePlay reconheça.');
        var s = cap(juntar(partes));
        if (t && !/:/.test(s)) s += ' para ' + t;
        return s + '.';
    }
    function tag(r) { var t = el('span', 'fp-ap-tag is-' + r); t.appendChild(icon(r, 14)); t.appendChild(document.createTextNode(PAPEL[r])); return t; }
    function iniciais(n) {
        var p = n.split(/[\s\-_.]+/).filter(Boolean);
        return (p.length > 1 ? p[0].charAt(0) + p[1].charAt(0) : n.replace(/[^0-9A-Za-zÀ-ÿ]/g, '').slice(0, 2)).toUpperCase();
    }
    // mosaico do logótipo: fundo de meio-tom com contorno claro, para o escuro e o claro se lerem; sem imagem, ou com imagem muito larga, as iniciais
    function tile(a, cls) {
        var m = a.manifest, nome = nomeDe(m), t = el('span', 'fp-ap-tile' + (cls ? ' ' + cls : '')), logo = typeof m.logo === 'string' && /^https?:\/\//i.test(m.logo) ? m.logo : '';
        t.setAttribute('aria-hidden', 'true');
        function letras() {
            var h = parseInt(hash(nome), 36) % 360;
            t.classList.remove('is-logo'); t.classList.add('is-ini'); t.style.background = 'linear-gradient(145deg,hsl(' + h + ',38%,31%),hsl(' + h + ',40%,19%))'; t.replaceChildren(el('span', '', iniciais(nome)));
        }
        if (!logo) { letras(); return t; }
        t.classList.add('is-logo');
        var im = new Image(); im.alt = ''; im.decoding = 'async'; im.referrerPolicy = 'no-referrer';
        im.onerror = letras;
        im.onload = function () { var r = im.naturalWidth / (im.naturalHeight || 1); if (im.naturalWidth && (r > 2.6 || r < 0.38)) letras(); };
        im.src = logo; t.appendChild(im);
        return t;
    }

    // ---------- ler um addon pelo endereço ----------
    // erros em português: 'bad' = o endereço não é de um addon; 'net' = não respondeu
    function lerManifesto(url) {
        url = secure(url);
        return FP.fetchJSON(url, { timeout: 8000, bodyTimeout: 8000, retries: 0 }).then(function (m) {
            var ok = m && typeof m === 'object' && ['id', 'name', 'version'].every(function (k) { return typeof m[k] === 'string'; }) && Array.isArray(m.resources) && Array.isArray(m.types);
            if (!ok) { var e = new Error('x'); e.kind = 'bad'; throw e; }
            return { manifest: FP.normManifest(m), transportUrl: url, flags: { official: false, protected: false } };
        }, function (e) { var x = new Error('x'); x.kind = (e && e.status >= 400 && e.status < 500) || (e && e.name === 'SyntaxError') ? 'bad' : 'net'; throw x; });
    }
    function textoErro(e) { return e && e.kind === 'bad' ? FP.t('Este endereço não é de um addon.') : FP.t('O addon não respondeu.'); }
    function urlValido(v) {
        v = String(v || '').trim(); if (!v) return '';
        try { var u = new URL(secure(v)); return /^https?:$/.test(u.protocol) ? u.toString() : ''; } catch (e) { return ''; }
    }

    // ---------- estado (testar) ----------
    var LENTO = 2000, LIMITE = 6000, TKEY = 'fp.addons.teste', RKEY = 'fp.addons.removidos';
    function lerTeste() { try { var d = JSON.parse(sessionStorage.getItem(TKEY)); return d && typeof d === 'object' ? d : {}; } catch (e) { return {}; } }
    function gravarTeste(d) { try { sessionStorage.setItem(TKEY, JSON.stringify(d)); } catch (e) {} }
    function seg(ms) { return (ms / 1000).toFixed(1).replace('.', ',') + ' s'; }
    function ha(t) { var s = (Date.now() - t) / 1000; return s < 45 ? FP.t('agora') : s < 3600 ? FP.t('há {0} min', Math.max(1, Math.round(s / 60))) : s < 86400 ? FP.t('há {0} h', Math.round(s / 3600)) : FP.t('há {0} d', Math.round(s / 86400)); }
    function classe(r) { return !r ? 'novo' : !r.ok ? 'sem' : r.ms >= LENTO ? 'lento' : 'ok'; }

    // ---------- os últimos 10 removidos (só neste aparelho, ligados à conta que os removeu) ----------
    function dono() { return hash(String(FP.api.email ? FP.api.email() : '')); }
    function lerRem() { var d = FP.ls.getJSON(RKEY, null); return d && d.u === dono() && Array.isArray(d.l) ? d.l.filter(function (x) { return x && x.a && x.a.transportUrl && x.a.manifest; }) : []; }
    function gravarRem(l) { if (l.length) FP.ls.setJSON(RKEY, { u: dono(), l: l.slice(0, 10) }); else FP.ls.del(RKEY); }

    // um aviso de cada vez: com vários empilhados, os que ficam mexem-se quando um sai
    function aviso(tipo, titulo, msg, ms) { [].forEach.call(document.querySelectorAll('.fp-toast'), function (t) { t.remove(); }); FP.toast(tipo, titulo, msg, ms); }

    // ---------- gravar a lista na conta, pela ordem em que está ----------
    var fila = Promise.resolve();
    function guardar(list) {
        list = list.map(function (a) { return { manifest: FP.normManifest(a.manifest), transportUrl: a.transportUrl, flags: { official: !!(a.flags && a.flags.official), protected: !!(a.flags && a.flags.protected) } }; });
        var S = FP.store; S.addons = list; S.addonsReady = true; FP.ls.setJSON('fp.addons', list); FP.emit('addons');
        var p = fila.then(function () { return FP.api.addonCollectionSet(list); });
        fila = p.then(noop, noop);
        return p.then(function () { return true; }, function () { S.refreshAddons().catch(noop); aviso('error', FP.t('Não foi possível guardar a alteração.'), FP.t('Tenta de novo.'), 5000); return false; });
    }

    // ---------- folhas (de baixo no telemóvel, ao centro no Mac) ----------
    // { titulo, cls, corpo, botoes: [{ rot, cls, id, fn }], foco, onClose }
    function folha(o) {
        var ov = el('div', 'fp-ap-veil'), box = el('div', 'fp-ap-sheet ' + (o.cls || '')), back = document.activeElement, reduz = w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches;
        box.tabIndex = -1; box.setAttribute('role', 'dialog'); box.setAttribute('aria-modal', 'true'); box.setAttribute('aria-label', o.titulo);
        var head = el('div', 'fp-ap-sh-h'), x = el('button', 'fp-ap-x'); x.type = 'button'; x.setAttribute('aria-label', FP.t('Fechar')); x.appendChild(icon('x', 20));
        box.appendChild(el('div', 'fp-ap-handle')); head.appendChild(el('h2', '', o.titulo)); head.appendChild(x); box.appendChild(head); box.appendChild(o.corpo);
        var btns = null;
        if (o.botoes && o.botoes.length) {
            btns = el('div', 'fp-ap-sh-b');
            o.botoes.forEach(function (b) { var e = el('button', 'fp-ap-pill ' + (b.cls || 'g'), b.rot); e.type = 'button'; if (b.id) e.setAttribute('data-fp', b.id); e.addEventListener('click', function () { if (!e.disabled) b.fn(h, e); }); b.el = e; btns.appendChild(e); });
            box.appendChild(btns);
        }
        ov.appendChild(box);
        var h = { el: ov, box: box, closed: false, botoes: o.botoes || [], close: function () {
            if (h.closed) return; h.closed = true; var i = stack.indexOf(h); if (i >= 0) stack.splice(i, 1);
            if (o.onClose) o.onClose();
            if (reduz) ov.remove(); else { ov.classList.add('is-out'); setTimeout(function () { ov.remove(); }, 200); }
            if (back && back.focus && document.body.contains(back)) try { back.focus({ preventScroll: true }); } catch (e) {}
        } };
        x.addEventListener('click', h.close);
        ov.addEventListener('click', function (e) { if (e.target === ov) h.close(); });
        document.body.appendChild(ov); stack.push(h);
        requestAnimationFrame(function () { ov.classList.add('is-in'); });
        var f = o.foco ? box.querySelector(o.foco) : box.querySelector('input'); (f || box).focus({ preventScroll: true });
        return h;
    }

    // ---------- adicionar por endereço (a folha do telemóvel e a coluna do Mac usam o mesmo formulário) ----------
    function formAdd(opt) {
        var S = FP.store, raiz = el('div', 'fp-ap-add'), campo = el('label', 'fp-ap-field'), inp = el('input'), slot = el('div', 'fp-ap-slot'), btn = el('button', 'fp-ap-pill w fp-ap-addbtn', FP.t('Adicionar à conta'));
        var desc = null, tok = 0, tm = 0, ocupado = false;
        inp.type = 'text'; inp.placeholder = FP.t('Cola aqui o endereço do addon'); inp.setAttribute('data-fp', 'addons-url'); inp.setAttribute('inputmode', 'url'); inp.setAttribute('autocomplete', 'off'); inp.setAttribute('autocapitalize', 'off'); inp.setAttribute('autocorrect', 'off'); inp.setAttribute('spellcheck', 'false'); inp.setAttribute('aria-label', FP.t('Endereço do addon'));
        campo.appendChild(icon('link', 18)); campo.appendChild(inp);
        btn.type = 'button'; btn.setAttribute('data-fp', 'addons-confirmar');
        slot.setAttribute('aria-live', 'polite');
        raiz.appendChild(campo); raiz.appendChild(slot); raiz.appendChild(btn); raiz.appendChild(el('p', 'fp-ap-nota', FP.t('O endereço acaba em manifest.json. Não o partilhes: pode levar as tuas chaves.')));
        // a caixa da pré-visualização tem sempre a mesma altura: nada se mexe quando a resposta chega
        function dica() { slot.replaceChildren(el('div', 'fp-ap-vazio', FP.t('O addon aparece aqui antes de o adicionares.'))); }
        function erro(t) { slot.replaceChildren(el('div', 'fp-ap-vazio is-erro', t)); slot.firstChild.setAttribute('data-fp', 'addons-erro'); inp.setAttribute('aria-invalid', 'true'); }
        function pintar() {
            var m = desc.manifest, ja = S.addonInstalled(desc.transportUrl), cfg = hints(m).configurationRequired, c = el('div', 'fp-ap-prev'), tx = el('div', 'fp-ap-prev-t'), ts = el('div', 'fp-ap-tags');
            c.setAttribute('data-fp', 'addons-previa'); tx.appendChild(el('div', 'fp-ap-nome', nomeDe(m))); papeis(m).forEach(function (r) { ts.appendChild(tag(r)); });
            var t = tipos(m); if (t) ts.appendChild(el('span', 'fp-ap-tag is-n', cap(t))); tx.appendChild(ts);
            c.appendChild(tile(desc, 'is-md')); c.appendChild(tx); var ok = el('span', 'fp-ap-prev-ok'); ok.appendChild(icon('check', 20)); c.appendChild(ok);
            slot.replaceChildren(c);
            var nota = cfg ? FP.t('Este addon tem de ser configurado primeiro, na página dele. ') : ja ? FP.t('Este addon já está na conta.') : needsTrust(m) ? FP.t('Este addon vê o que reproduzes. Junta-o só se confiares nele.') : '';
            if (nota) {
                var p = el('p', 'fp-ap-aviso', nota);
                if (cfg) { var ab = el('button', 'fp-ap-link', FP.t('Abrir a página')); ab.type = 'button'; ab.addEventListener('click', function () { openExternal(desc.transportUrl.replace('manifest.json', 'configure')); }); p.appendChild(ab); }
                slot.appendChild(p);
            }
            btn.disabled = !!(cfg || ja);
        }
        function ler(u) {
            var my = ++tok; desc = null; btn.disabled = false;
            var l = el('div', 'fp-ap-vazio'); l.appendChild(el('i', 'fp-ap-spin')); l.appendChild(document.createTextNode(FP.t('A ler o addon…'))); slot.replaceChildren(l);
            lerManifesto(u).then(function (d) { if (my !== tok) return; desc = d; pintar(); }, function (e) { if (my !== tok) return; erro(textoErro(e)); });
        }
        function ir() {
            var u = urlValido(inp.value);
            if (!u) { clearTimeout(tm); tok++; desc = null; btn.disabled = false; erro(FP.t('Endereço inválido.')); inp.focus({ preventScroll: true }); return; }
            if (!desc || desc.transportUrl !== u) { clearTimeout(tm); ler(u); return; }
            if (ocupado || btn.disabled) return;
            ocupado = true; btn.disabled = true; var d = desc;
            S.addonInstall(d).then(function () { ocupado = false; if (!document.body.contains(raiz)) return; api.reset(); if (opt.onDone) opt.onDone(nomeDe(d.manifest)); }, function () { ocupado = false; btn.disabled = false; erro(FP.t('Não foi possível adicionar. Tenta de novo.')); });
        }
        btn.addEventListener('click', ir);
        inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); ir(); } });
        inp.addEventListener('input', function (e) {
            clearTimeout(tm); tok++; desc = null; btn.disabled = false; inp.removeAttribute('aria-invalid');
            var u = urlValido(inp.value);
            if (!inp.value.trim()) dica(); else if (u && /\/manifest\.json(\?.*)?$/i.test(u)) tm = setTimeout(function () { ler(u); }, e && e.inputType === 'insertFromPaste' ? 60 : 450);
        });
        var api = { el: raiz, input: inp, reset: function () { clearTimeout(tm); tok++; desc = null; btn.disabled = false; inp.value = ''; inp.removeAttribute('aria-invalid'); dica(); }, setUrl: function (u) { inp.value = u; inp.dispatchEvent(new Event('input')); } };
        dica();
        return api;
    }

    // ---------- a página ----------
    function parseAddonParam() {
        var q = location.hash.indexOf('?'); return q < 0 ? '' : (new URLSearchParams(location.hash.slice(q + 1)).get('addon') || '');
    }
    function limparParam() {
        var q = location.hash.indexOf('?'); if (q < 0) return;
        history.replaceState(history.state, '', location.pathname + location.search + location.hash.slice(0, q));
    }
    function pill(rot, ic, cls, id) {
        var b = el('button', 'fp-ap-pill ' + cls); b.type = 'button'; if (id) b.setAttribute('data-fp', id);
        if (ic) b.appendChild(icon(ic, 17)); b.appendChild(el('span', '', rot)); return b;
    }

    FP.router.add('addons', function () {
        var S = FP.store, alive = true, filtro = '', testando = null, resultados = lerTeste(), foco = null, carregou = !!S.addons, falhou = false, tick = 0;
        var reduz = w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches;
        var page = el('main', 'fp-ap'), col = el('div', 'fp-ap-col'), rail = el('aside', 'fp-ap-rail');
        var head = el('div', 'fp-ap-h'), btnAdd = pill(FP.t('Adicionar'), 'mais', 'w', 'addons-add');
        head.appendChild(el('h1', '', FP.t('Os teus addons'))); head.appendChild(btnAdd);
        var stats = el('div', 'fp-ap-stats'); stats.setAttribute('role', 'group'); stats.setAttribute('aria-label', FP.t('Filtrar por função'));
        var saude = el('div', 'fp-ap-health'), sDot = el('i', 'fp-ap-dot'), sTx = el('div', 'fp-ap-htx'), sT = el('b', ''), sS = el('span', ''), btnTest = pill(FP.t('Testar'), 'pulso', 'g', 'addons-testar');
        sTx.setAttribute('aria-live', 'polite'); sT.setAttribute('data-fp', 'addons-saude'); sTx.appendChild(sT); sTx.appendChild(sS); saude.appendChild(sDot); saude.appendChild(sTx); saude.appendChild(btnTest);
        var lh = el('div', 'fp-ap-lh'), lhK = el('span', 'fp-ap-kick'), lhN = el('span', 'fp-ap-lhn'), grid = el('div', 'fp-ap-grid'); grid.setAttribute('data-fp', 'addons-list');
        lh.appendChild(lhK); lh.appendChild(lhN);
        col.appendChild(head); col.appendChild(stats); col.appendChild(saude); col.appendChild(lh); col.appendChild(grid);
        // coluna do Mac: adicionar (sempre à vista) e removidos recentemente
        var railAdd = el('section', 'fp-ap-card fp-ap-railadd'); railAdd.appendChild(el('h3', '', FP.t('Adicionar addon')));
        var formRail = formAdd({ onDone: function (n) { aviso('success', FP.t('Addon adicionado'), n, 3500); } }); railAdd.appendChild(formRail.el);
        var remBox = el('section', 'fp-ap-card fp-ap-rem'); remBox.setAttribute('data-fp', 'addons-removidos');
        rail.appendChild(railAdd); rail.appendChild(remBox); page.appendChild(col); page.appendChild(rail);

        function visiveis() { return (S.addons || []).filter(function (a) { return !filtro || noGrupo(a.manifest, filtro); }); }

        // ---- contadores ----
        function pintarStats() {
            var n = { fonte: 0, leg: 0, cat: 0 }; (S.addons || []).forEach(function (a) { Object.keys(n).forEach(function (g) { if (noGrupo(a.manifest, g)) n[g]++; }); });
            stats.replaceChildren();
            ['fonte', 'leg', 'cat'].forEach(function (g) {
                var b = el('button', 'fp-ap-stat is-' + g + (filtro === g ? ' is-on' : '')); b.type = 'button'; b.setAttribute('aria-pressed', filtro === g ? 'true' : 'false'); b.setAttribute('data-fp', 'stat-' + g);
                b.appendChild(icon(g, 22)); var num = el('b', '', String(n[g])); num.setAttribute('data-fp', 'stat-n-' + g); b.appendChild(num); b.appendChild(el('span', 'fp-ap-sl', GRUPO[g]));
                b.addEventListener('click', function () { filtro = filtro === g ? '' : g; pintarStats(); pintarLista(); });
                stats.appendChild(b);
            });
        }
        // ---- estado e "Testar" ----
        function pintarSaude() {
            if (!alive) return;
            var lista = S.addons || [], c = { ok: 0, lento: 0, sem: 0, novo: 0 }, ult = 0;
            lista.forEach(function (a) { var r = resultados[hash(a.transportUrl)], k = classe(r); c[k]++; if (r) ult = Math.max(ult, r.t); });
            var feitos = c.ok + c.lento + c.sem, partes = [];
            if (c.ok) partes.push(c.ok + ' a responder'); if (c.lento) partes.push(c.lento + (c.lento > 1 ? ' lentos' : ' lento')); if (c.sem) partes.push(c.sem + ' sem resposta');
            var dot = 'novo', t, s;
            if (testando) { t = FP.t('A testar os addons…'); s = FP.t('Pedido leve ao endereço de cada um.'); dot = 'testando'; }
            else if (!lista.length) { t = carregou ? FP.t('Sem addons para testar') : FP.t('A carregar…'); s = carregou ? FP.t('Adiciona um addon para começar.') : ''; }
            else if (!feitos) { t = FP.t('Ainda não testaste os addons'); s = FP.t('Toca em Testar para ver se respondem.'); }
            else { t = partes.join(', '); s = c.novo ? FP.t('Testado {0} · {1} por testar', ha(ult), c.novo) : FP.t('Testado {0}', ha(ult)); dot = c.sem ? 'sem' : c.lento ? 'lento' : 'ok'; }
            sT.textContent = t; sS.textContent = s; sDot.className = 'fp-ap-dot is-' + dot;
            btnTest.disabled = !lista.length || !!testando; btnTest.setAttribute('aria-busy', testando ? 'true' : 'false'); btnTest.lastChild.textContent = testando ? FP.t('A testar…') : FP.t('Testar');
        }
        function estadoTexto(a) {
            var h = hash(a.transportUrl), r = resultados[h], k = testando && testando[h] ? 'testando' : classe(r);
            return { k: k, t: k === 'testando' ? FP.t('A testar…') : k === 'novo' ? FP.t('Por testar') : k === 'sem' ? FP.t('Sem resposta') : FP.t(k === 'lento' ? 'Lento · {0}' : 'A responder · {0}', seg(r.ms)) };
        }
        function pintarEstado(a) {
            var c = grid.querySelector('[data-key="' + hash(a.transportUrl) + '"]'); if (!c) return;
            var e = estadoTexto(a), st = c.querySelector('.fp-ap-st'); st.replaceChildren(el('i', 'fp-ap-dot is-' + e.k), document.createTextNode(e.t)); c.setAttribute('data-estado', e.k);
        }
        function testar() {
            var lista = (S.addons || []).slice(); if (testando || !lista.length) return;
            testando = {}; lista.forEach(function (a) { testando[hash(a.transportUrl)] = 1; });
            pintarSaude(); lista.forEach(pintarEstado);
            Promise.all(lista.map(function (a) {
                var h = hash(a.transportUrl), t0 = performance.now();
                // pedido leve: só o manifest.json, sem cookies, com tempo-limite; o corpo nem se lê
                return FP.fetch(secure(a.transportUrl), { timeout: LIMITE, cache: 'no-store', credentials: 'omit' }).then(function (r) { try { if (r.fpAbort) r.fpAbort(); } catch (e) {} return { ok: r.ok, ms: performance.now() - t0 }; }, function () { return { ok: false, ms: LIMITE }; })
                    .then(function (res) { resultados[h] = { ok: res.ok ? 1 : 0, ms: Math.round(res.ms), t: Date.now() }; if (testando) delete testando[h]; if (alive) { pintarEstado(a); } });
            })).then(function () { testando = null; var vivos = {}; (S.addons || []).forEach(function (a) { vivos[hash(a.transportUrl)] = resultados[hash(a.transportUrl)]; }); resultados = {}; Object.keys(vivos).forEach(function (k) { if (vivos[k]) resultados[k] = vivos[k]; }); gravarTeste(resultados); pintarSaude(); });
        }

        // ---- a lista ----
        function botao(cls, act, rot, ic, fn, off) {
            var b = el('button', 'fp-ap-icb ' + cls); b.type = 'button'; b.setAttribute('data-act', act); b.setAttribute('data-fp', 'addon-' + act); b.setAttribute('aria-label', rot); b.title = rot; b.appendChild(icon(ic, 20));
            if (off) b.setAttribute('aria-disabled', 'true'); else b.addEventListener('click', fn);
            return b;
        }
        function cartao(a, i, n) {
            var m = a.manifest, k = hash(a.transportUrl), c = el('article', 'fp-ap-card fp-ap-ad'), t = el('div', 'fp-ap-t'), tx = el('div', 'fp-ap-tx'), e = estadoTexto(a), prot = !!(a.flags && a.flags.protected);
            c.setAttribute('data-key', k); c.setAttribute('data-fp', 'addon-card'); c.setAttribute('data-estado', e.k);
            var nm = el('h3', 'fp-ap-nome', nomeDe(m)); nm.setAttribute('data-fp', 'addon-nome'); tx.appendChild(nm);
            var st = el('div', 'fp-ap-st'); st.setAttribute('data-fp', 'addon-estado'); st.appendChild(el('i', 'fp-ap-dot is-' + e.k)); st.appendChild(document.createTextNode(e.t)); tx.appendChild(st);
            t.appendChild(tile(a)); t.appendChild(tx); c.appendChild(t);
            c.appendChild(el('p', 'fp-ap-d', frase(m)));
            var b = el('div', 'fp-ap-b'), tags = el('div', 'fp-ap-tags'); papeis(m).forEach(function (r) { tags.appendChild(tag(r)); }); b.appendChild(tags);
            var nome = nomeDe(m);
            if (hints(m).configurable && !hints(m).configurationRequired) b.appendChild(botao('', 'config', FP.t('Configurar {0}', nome), 'cfg', function () { configurar(a); }));
            b.appendChild(botao('', 'sobe', FP.t('Subir {0} na ordem', nome), 'cima', function () { mover(k, -1); }, i === 0));
            b.appendChild(botao('', 'desce', FP.t('Descer {0} na ordem', nome), 'baixo', function () { mover(k, 1); }, i === n - 1));
            if (prot) { var l = el('span', 'fp-ap-icb is-lock'); l.setAttribute('data-fp', 'addon-protegido'); l.title = FP.t('Protegido pela conta: não se pode remover'); l.setAttribute('role', 'img'); l.setAttribute('aria-label', FP.t('Protegido pela conta: não se pode remover')); l.appendChild(icon('cadeado', 20)); b.appendChild(l); }
            else b.appendChild(botao('is-r', 'remover', FP.t('Remover {0}', nome), 'lixo', function () { pedirRemover(a); }));
            c.appendChild(b);
            return c;
        }
        function esqueleto() { var out = []; for (var i = 0; i < 4; i++) { var c = el('div', 'fp-ap-card fp-ap-ad fp-ap-sk'); c.appendChild(el('i', 'fp-ap-sk-a')); c.appendChild(el('i', 'fp-ap-sk-b')); out.push(c); } return out; }
        function pintarLista() {
            if (!alive) return;
            var antes = {}; [].forEach.call(grid.children, function (c) { var k = c.getAttribute('data-key'); if (k) antes[k] = c.getBoundingClientRect(); });
            var vis = visiveis(), total = (S.addons || []).length, nodes;
            lhK.textContent = FP.t('{0} · por ordem', filtro ? FP.t(GRUPO[filtro]) : FP.t('Instalados')); lhN.textContent = !carregou ? '' : filtro ? FP.t('{0} de {1}', vis.length, total) : FP.tn('{0} addon', '{0} addons', total);
            if (!carregou) nodes = esqueleto();
            else if (falhou && !S.addons) { var f = el('div', 'fp-ap-msg'); f.appendChild(el('p', '', FP.t('Não foi possível carregar os addons.'))); var r = pill(FP.t('Tentar de novo'), null, 'g', 'addons-tentar'); r.addEventListener('click', carregar); f.appendChild(r); nodes = [f]; }
            else if (!total) nodes = [el('p', 'fp-ap-msg', FP.t('Ainda não tens addons. Toca em Adicionar e cola o endereço de um addon.'))];
            else if (!vis.length) nodes = [el('p', 'fp-ap-msg', FP.t('Nenhum addon com esta função.'))];
            else nodes = vis.map(function (a, i) { return cartao(a, i, vis.length); });
            grid.replaceChildren.apply(grid, nodes);
            if (!reduz) [].forEach.call(grid.children, function (c) {
                var k = c.getAttribute('data-key'), o = k && antes[k]; if (!o || !c.animate) return;
                var n = c.getBoundingClientRect(), dx = o.left - n.left, dy = o.top - n.top;
                if (Math.abs(dx) > 1 || Math.abs(dy) > 1) c.animate([{ transform: 'translate(' + dx + 'px,' + dy + 'px)' }, { transform: 'none' }], { duration: 240, easing: 'cubic-bezier(.3,.7,.2,1)' });
            });
            if (foco) { // o foco fica no botão que se carregou (ou no outro, se chegou ao fim)
                var cc = grid.querySelector('[data-key="' + foco.k + '"]'), bb = cc && cc.querySelector('[data-act="' + foco.act + '"]:not([aria-disabled])');
                if (cc && !bb) bb = cc.querySelector('[data-act="' + (foco.act === 'sobe' ? 'desce' : 'sobe') + '"]:not([aria-disabled])');
                if (bb) bb.focus({ preventScroll: true }); foco = null;
            }
        }
        function mover(k, dir) {
            var vis = visiveis(), i = -1; vis.forEach(function (a, x) { if (hash(a.transportUrl) === k) i = x; });
            var j = i + dir; if (i < 0 || j < 0 || j >= vis.length) return;
            var list = (S.addons || []).slice(), p = list.indexOf(vis[i]), q = list.indexOf(vis[j]); list[p] = vis[j]; list[q] = vis[i];
            foco = { k: k, act: dir < 0 ? 'sobe' : 'desce' }; guardar(list);
        }

        // ---- remover (com confirmação) e voltar a adicionar ----
        function pedirRemover(a) {
            var nome = nomeDe(a.manifest), corpo = el('div', 'fp-ap-conf');
            corpo.appendChild(el('p', 'fp-ap-conf-a', FP.t('Sai da conta em todos os aparelhos, incluindo a TV.')));
            corpo.appendChild(el('p', 'fp-ap-conf-b', FP.t('Fica em «Removidos recentemente» neste aparelho, para o voltares a adicionar com um toque.')));
            folha({ titulo: FP.t('Remover o {0}?', nome), cls: 'is-conf', corpo: corpo, foco: '[data-fp="addon-remover-cancelar"]', botoes: [
                { rot: FP.t('Cancelar'), cls: 'g', id: 'addon-remover-cancelar', fn: function (h) { h.close(); } },
                { rot: FP.t('Remover'), cls: 'd', id: 'addon-remover-confirmar', fn: function (h) { h.close(); remover(a); } }] });
        }
        function remover(a) {
            var rem = lerRem().filter(function (x) { return x.a.transportUrl !== a.transportUrl; });
            rem.unshift({ t: Date.now(), a: { manifest: a.manifest, transportUrl: a.transportUrl, flags: a.flags || { official: false, protected: false } } }); gravarRem(rem);
            S.addonUninstall(a.transportUrl).then(function (ok) { if (ok) aviso('success', FP.t('Addon removido'), nomeDe(a.manifest), 3500); pintarRemovidos(); });
            pintarRemovidos();
        }
        function pintarRemovidos() {
            if (!alive) return;
            var rem = lerRem().filter(function (x) { return !S.addonInstalled(x.a.transportUrl); });
            remBox.hidden = !rem.length; remBox.replaceChildren(); if (!rem.length) return;
            var h = el('div', 'fp-ap-rem-h'); h.appendChild(el('span', 'fp-ap-kick', FP.t('Removidos recentemente')));
            var lim = el('button', 'fp-ap-link', FP.t('Limpar')); lim.type = 'button'; lim.setAttribute('data-fp', 'removidos-limpar'); lim.addEventListener('click', function () { gravarRem([]); pintarRemovidos(); }); h.appendChild(lim); remBox.appendChild(h);
            rem.forEach(function (x) {
                var r = el('div', 'fp-ap-rem-r'), tx = el('div', 'fp-ap-tx');
                r.setAttribute('data-fp', 'removido'); tx.appendChild(el('div', 'fp-ap-nome', nomeDe(x.a.manifest))); tx.appendChild(el('div', 'fp-ap-st', FP.t('Removido {0}', ha(x.t))));
                var b = el('button', 'fp-ap-pill g fp-ap-mini'); b.type = 'button'; b.setAttribute('data-fp', 'removido-voltar'); b.appendChild(icon('volta', 16)); b.appendChild(el('span', '', FP.t('Voltar a adicionar'))); b.setAttribute('aria-label', FP.t('Voltar a adicionar {0}', nomeDe(x.a.manifest)));
                b.addEventListener('click', function () {
                    b.disabled = true;
                    S.addonInstall(x.a).then(function () { gravarRem(lerRem().filter(function (y) { return y.a.transportUrl !== x.a.transportUrl; })); aviso('success', FP.t('Voltou à conta'), nomeDe(x.a.manifest), 3500); pintarRemovidos(); }, function () { b.disabled = false; });
                });
                r.appendChild(tile(x.a, 'is-sm')); r.appendChild(tx); r.appendChild(b); remBox.appendChild(r);
            });
        }

        // ---- configurar: a configuração faz-se na página do próprio addon; o endereço novo entra no lugar do antigo, na mesma posição ----
        function configurar(a) {
            var nome = nomeDe(a.manifest), corpo = el('div', 'fp-ap-cfg'), passos = el('ol', 'fp-ap-passos'), est = el('div', 'fp-ap-slot is-cfg'), campo = el('label', 'fp-ap-field'), inp = el('input'), tok = 0, ocupado = false;
            corpo.appendChild(el('p', 'fp-ap-cfg-s', FP.t('A configuração faz-se na página do próprio addon.')));
            [FP.t('Abre a página do addon e escolhe as tuas opções.'), FP.t('No fim, copia o endereço novo que ele te dá.'), FP.t('Cola-o aqui: fica no lugar do antigo, na mesma posição.')].forEach(function (t, i) { var li = el('li'); li.appendChild(el('b', '', String(i + 1))); li.appendChild(el('span', '', t)); passos.appendChild(li); });
            inp.type = 'text'; inp.placeholder = FP.t('Cola aqui o endereço novo'); inp.setAttribute('data-fp', 'addon-cfg-url'); inp.setAttribute('inputmode', 'url'); inp.setAttribute('autocomplete', 'off'); inp.setAttribute('autocapitalize', 'off'); inp.setAttribute('spellcheck', 'false'); inp.setAttribute('aria-label', FP.t('Endereço novo do addon'));
            campo.appendChild(icon('link', 18)); campo.appendChild(inp); est.setAttribute('aria-live', 'polite');
            corpo.appendChild(passos); corpo.appendChild(campo); corpo.appendChild(est);
            function erro(t) { est.replaceChildren(el('p', 'fp-ap-erro', t)); est.firstChild.setAttribute('data-fp', 'addon-cfg-erro'); inp.setAttribute('aria-invalid', 'true'); }
            inp.addEventListener('input', function () { tok++; est.replaceChildren(); inp.removeAttribute('aria-invalid'); });
            var hf = folha({ titulo: FP.t('Configurar o {0}', nome), cls: 'is-cfgs', corpo: corpo, botoes: [
                { rot: FP.t('Cancelar'), cls: 'g', id: 'addon-cfg-cancelar', fn: function (h) { h.close(); } },
                { rot: FP.t('Abrir a página'), cls: 'g', id: 'addon-cfg-abrir', fn: function () { openExternal(a.transportUrl.replace('manifest.json', 'configure')); } },
                { rot: FP.t('Guardar'), cls: 'w', id: 'addon-cfg-guardar', fn: guardarCfg }] });
            hf.botoes[1].el.prepend(icon('ext', 16));
            function guardarCfg(h, bt) {
                var u = urlValido(inp.value); if (ocupado) return;
                if (!u) { erro(FP.t('Endereço inválido.')); return; }
                if (u !== a.transportUrl && S.addonInstalled(u)) { erro(FP.t('Já tens um addon com este endereço.')); return; }
                var my = ++tok; ocupado = true; bt.disabled = true; var l = el('p', 'fp-ap-ler'); l.appendChild(el('i', 'fp-ap-spin')); l.appendChild(document.createTextNode(FP.t('A ler o addon…'))); est.replaceChildren(l);
                lerManifesto(u).then(function (d) {
                    ocupado = false; bt.disabled = false; if (my !== tok || h.closed) return;
                    var list = (S.addons || []).slice(), i = -1; list.forEach(function (x, k) { if (x.transportUrl === a.transportUrl) i = k; });
                    if (i < 0) { h.close(); return; }
                    d.flags = a.flags || d.flags; list[i] = d; h.close(); guardar(list).then(function (ok) { if (ok) aviso('success', FP.t('Configuração guardada'), nomeDe(d.manifest), 3500); });
                }, function (e) { ocupado = false; bt.disabled = false; if (my === tok) erro(textoErro(e)); });
            }
        }

        // ---- adicionar (folha, no telemóvel; no Mac o cabeçalho leva ao campo da coluna) ----
        var addH = null;
        function abrirAdd(url) {
            var rail1 = getComputedStyle(railAdd).display !== 'none';
            if (rail1) { railAdd.scrollIntoView({ block: 'nearest', behavior: reduz ? 'auto' : 'smooth' }); formRail.input.focus({ preventScroll: true }); if (url) formRail.setUrl(url); return; }
            if (addH && !addH.closed) return;
            var f = formAdd({ onDone: function (n) { if (addH) addH.close(); aviso('success', FP.t('Addon adicionado'), n, 3500); } });
            addH = folha({ titulo: FP.t('Adicionar addon'), cls: 'is-add', corpo: f.el, onClose: function () { addH = null; } });
            if (url) f.setUrl(url);
        }
        btnAdd.addEventListener('click', function () { abrirAdd(); });
        btnTest.addEventListener('click', testar);

        function onAddons() { if (!alive) return; carregou = true; pintarStats(); pintarLista(); pintarSaude(); pintarRemovidos(); }
        var off = FP.on('addons', onAddons);
        function carregar() { falhou = false; S.addonsNow().then(function () { carregou = true; onAddons(); }, function () { carregou = true; falhou = !S.addons; onAddons(); }); }
        pintarStats(); pintarSaude(); pintarLista(); pintarRemovidos();
        if (!S.addons) carregar();
        tick = setInterval(function () { pintarSaude(); }, 30000);
        // ?addon=<endereço> (ligação para instalar um addon): abre o formulário já com o endereço e tira-o logo do endereço da página
        function doParam() { var u = parseAddonParam(); if (!u) return false; limparParam(); setTimeout(function () { if (alive) abrirAdd(secure(u)); }, 0); return true; }
        doParam();
        return {
            el: page,
            update: function () { doParam(); return true; },
            destroy: function () { alive = false; clearInterval(tick); off(); stack.slice().forEach(function (h) { if (h.box && h.box.classList.contains('fp-ap-sheet')) { h.closed = true; h.el.remove(); } }); stack = stack.filter(function (h) { return !(h.box && h.box.classList.contains('fp-ap-sheet')); }); }
        };
    });
})(window);
