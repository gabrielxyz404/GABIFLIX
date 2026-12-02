// Addons: os addons instalados (instalar, desinstalar, configurar, partilhar) e os catálogos de addons dos próprios addons.
// A lista vive na conta (addonCollectionGet/Set), por isso o que se muda aqui aparece na app atual e vice-versa.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var TYPE_NAMES = { movie: 'Filme', series: 'Série', channel: 'Canal', tv: 'Canal de TV', other: 'Outro' };
    var TYPE_ORDER = ['movie', 'series', 'channel', 'tv'];
    var CHEV = 'M98 190.06l139.78 163.12a24 24 0 0 0 36.44 0L414 190.06c13.34-15.57 2.28-39.62-18.22-39.62h-279.6c-20.5 0-31.56 24.05-18.18 39.62z';
    var TEXT = {
        loading: 'A carregar o manifesto do addon', loadingFrom: 'A carregar o manifesto do addon de ', failed: 'Não foi possível obter o manifesto do addon de ',
        none: 'Não foram instalados addons!', noneType: 'Não foram instalados addons deste tipo!',
        disclaimer: 'Ao utilizares um addon de terceiros, estarás a fazê-lo por tua conta e risco e sujeito às leis do país onde estás.',
        watch: 'Este addon recebe a tua atividade de visualização: o que reproduzes, pausas e paras, e o que adicionas, removes ou marcas como visto na tua biblioteca. Instala-o apenas se confiares nele.',
        trust: 'Confio neste addon com a minha atividade de visualização'
    };
    function typeName(t) { return TYPE_NAMES[t] || (t ? t.charAt(0).toUpperCase() + t.slice(1) : t); }
    function brand(s) { return typeof s === 'string' ? s.replace(/stremio/gi, 'FramePlay') : s; }
    function baseOf(url) { return String(url || '').replace(/\/manifest\.json.*$/, ''); }
    function typesText(types) { return types.length === 1 ? types[0] : types.slice(0, -1).join(', ') + ' & ' + types[types.length - 1]; }
    function orderTypes(list) {
        var seen = {}, out = [];
        list.forEach(function (t) { if (t && !seen[t]) { seen[t] = 1; out.push(t); } });
        var known = TYPE_ORDER.filter(function (t) { return seen[t]; });
        var other = out.filter(function (t) { return TYPE_ORDER.indexOf(t) < 0 && t !== 'other'; }).sort();
        return known.concat(other, seen.other ? ['other'] : []);
    }
    function hints(m) { return (m && m.behaviorHints) || {}; }
    function needsTrust(m) { return (m.resources || []).some(function (r) { var n = typeof r === 'string' ? r : r && r.name; return n === 'player' || n === 'library'; }); }
    function openExternal(url) { try { var u = new URL(url); w.open(/^https?:$/.test(u.protocol) ? url : 'about:blank', '_blank'); } catch (e) {} }
    function ico(name, cls) { var s = FP.oldIcon(name); if (cls) s.setAttribute('class', cls); return s; }
    function chev(cls) {
        var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
        s.setAttribute('viewBox', '0 0 512 512'); s.setAttribute('aria-hidden', 'true'); s.setAttribute('class', cls); p.setAttribute('d', CHEV); p.setAttribute('fill', 'currentColor'); s.appendChild(p); return s;
    }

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
    function secure(url) { return String(url).replace(/^stremio:\/\//i, 'https://'); }
    var manifests = {};
    function fetchManifest(url) {
        url = secure(url);
        if (manifests[url]) return manifests[url];
        var p = fetch(url).then(function (r) {
            if (!r.ok) throw new Error('Unexpected HTTP status code ' + r.status);
            return r.text();
        }).then(function (t) {
            var m; try { m = JSON.parse(t); } catch (e) { throw new Error('expected value at line 1 column 1'); }
            if (!m || typeof m !== 'object') throw new Error('invalid type: expected struct Manifest');
            ['id', 'name', 'version'].forEach(function (k) { if (typeof m[k] !== 'string') throw new Error('missing field `' + k + '` at line 1 column ' + t.length); });
            if (!Array.isArray(m.resources) || !Array.isArray(m.types)) throw new Error('missing field `' + (Array.isArray(m.resources) ? 'types' : 'resources') + '` at line 1 column ' + t.length);
            return { manifest: normManifest(m), transportUrl: url, flags: { official: false, protected: false } };
        }, function (e) { throw new Error(e && e.message && /^Failed to fetch$|NetworkError|Load failed/i.test(e.message) ? 'Failed to fetch' : (e && e.message) || 'Failed to fetch'); });
        manifests[url] = p; p.catch(function () { delete manifests[url]; });
        return p;
    }
    function fetchCatalog(base, type, id) {
        return fetch(base + '/addon_catalog/' + encodeURIComponent(type) + '/' + encodeURIComponent(id) + '.json').then(function (r) { if (!r.ok) throw new Error('Unexpected HTTP status code ' + r.status); return r.json(); })
            .then(function (j) { return (j && j.addons || []).filter(function (a) { return a && a.manifest && a.transportUrl; }); });
    }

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
        var x = el('div', 'fp-md-x'); x.tabIndex = 0; x.setAttribute('role', 'button'); x.setAttribute('aria-label', 'Fechar'); x.appendChild(ico('ad_close'));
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
    // ---------- a página ----------
    function parseRoute(p) {
        var q = location.hash.indexOf('?'), sp = new URLSearchParams(q < 0 ? '' : location.hash.slice(q + 1));
        return { type: p[0] ? decodeURIComponent(p[0]) : '', url: p[1] ? decodeURIComponent(p[1]) : '', cat: p[2] ? decodeURIComponent(p[2]) : '', addon: sp.get('addon') };
    }
    function pathFor(type, url, cat) { return '#/addons' + (type || url ? '/' + encodeURIComponent(type || 'all') : '') + (url ? '/' + encodeURIComponent(url) + '/' + encodeURIComponent(cat) : ''); }
    function setAddonParam(url) {
        var q = location.hash.indexOf('?'), base = q < 0 ? location.hash : location.hash.slice(0, q), sp = new URLSearchParams(q < 0 ? '' : location.hash.slice(q + 1));
        if (url) sp.set('addon', url); else sp.delete('addon');
        var s = sp.toString(); history.replaceState(history.state, '', location.pathname + location.search + base + (s ? '?' + s : ''));
        w.dispatchEvent(new HashChangeEvent('hashchange'));
    }

    FP.router.add('addons', function (parts) {
        var rt = parseRoute(parts), S = FP.store, page = el('main', 'fp-ad'), bar = el('div', 'fp-ad-bar'), list = null, alive = true, remote = null, remoteState = 'idle', query = '', first = true;
        var addMd = null, shareMd = null, filtMd = null, detMd = null, detKey = '', openMenu = null, detRender = null;
        page.appendChild(bar);

        function closeMenus() { if (openMenu) { var m = openMenu; openMenu = null; m(); } }
        function away(e) { if (openMenu && !e.target.closest('[data-fp-pop]')) closeMenus(); }
        document.addEventListener('click', away, true);
        function esc(e) { if (e.key === 'Escape' && openMenu) { e.preventDefault(); closeMenus(); } }
        document.addEventListener('keydown', esc, true);

        // as listas: instalados + um catálogo por cada addonCatalogs dos instalados
        function catalogs() {
            var out = [];
            (S.addons || []).forEach(function (a) { ((a.manifest && a.manifest.addonCatalogs) || []).forEach(function (c) { out.push({ addon: a, cat: c }); }); });
            return out;
        }
        function installedTypes() { var t = []; (S.addons || []).forEach(function (a) { (a.manifest.types || []).forEach(function (x) { t.push(x); }); }); return orderTypes(t); }

        function select(label, options, current, pick) {
            var sel = el('div', 'fp-lib-select'); sel.setAttribute('data-fp-pop', '1');
            var btn = el('div', 'fp-lib-select-btn'); btn.tabIndex = 0; btn.setAttribute('role', 'button'); btn.setAttribute('aria-haspopup', 'listbox'); btn.setAttribute('aria-expanded', 'false');
            btn.appendChild(el('div', 'fp-lib-select-text', label)); btn.appendChild(chev('fp-lib-select-ico'));
            var dd = el('div', 'fp-lib-dd'); dd.hidden = true; dd.setAttribute('role', 'listbox');
            options.forEach(function (o) {
                var op = el('div', 'fp-lib-opt'); op.tabIndex = 0; op.setAttribute('role', 'option'); op.setAttribute('aria-selected', o.value === current ? 'true' : 'false');
                op.appendChild(el('div', 'fp-lib-opt-label', o.label)); if (o.value === current) op.appendChild(el('i', 'fp-lib-opt-dot'));
                function go() { closeMenus(); pick(o.value); }
                op.addEventListener('click', go); op.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); go(); } });
                dd.appendChild(op);
            });
            function close() { dd.hidden = true; sel.classList.remove('active'); btn.classList.remove('open'); btn.setAttribute('aria-expanded', 'false'); }
            function open() { closeMenus(); dd.hidden = false; sel.classList.add('active'); btn.classList.add('open'); btn.setAttribute('aria-expanded', 'true'); openMenu = close; }
            btn.addEventListener('click', function () { if (dd.hidden) open(); else closeMenus(); });
            btn.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); if (dd.hidden) open(); else closeMenus(); } });
            sel.appendChild(btn); sel.appendChild(dd); return sel;
        }
        // o que o seletor de listas e o de tipos mostram
        function selects() {
            var cats = catalogs(), curCat = rt.url ? rt.url + '|' + rt.cat : '';
            var catOpts = cats.map(function (c) { return { value: c.addon.transportUrl + '|' + c.cat.id + '|' + c.cat.type, label: String(c.cat.name || c.cat.id).toUpperCase() }; }).concat([{ value: '', label: 'Instalados' }]);
            var curVal = '', curLabel = 'Instalados';
            cats.forEach(function (c) { if (c.addon.transportUrl === rt.url && c.cat.id === rt.cat) { curVal = c.addon.transportUrl + '|' + c.cat.id + '|' + c.cat.type; curLabel = String(c.cat.name || c.cat.id).toUpperCase(); } });
            var types = rt.url ? [] : installedTypes();
            var typeOpts = [{ value: '', label: 'Tudo' }].concat(types.map(function (t) { return { value: t, label: typeName(t) }; }));
            var a = select(curLabel, catOpts, curVal, function (v) { if (!v) location.hash = '#/addons'; else { var p = v.split('|'); location.hash = pathFor(p[2], p[0], p[1]); } });
            var b = select(rt.url ? (remoteState === 'err' ? 'All' : 'Tudo') : (rt.type && rt.type !== 'all' ? typeName(rt.type) : 'Tudo'), typeOpts, rt.url ? '' : (rt.type === 'all' ? '' : rt.type), function (v) { location.hash = v ? '#/addons/' + encodeURIComponent(v) : '#/addons'; });
            return [a, b];
        }

        // ---- barra ----
        var sels = el('div', 'fp-ad-sels'), search = el('label', 'fp-ad-search'), input = el('input', 'fp-ad-search-input'), addBtn = el('div', 'fp-ad-add'), filterBtn = el('div', 'fp-ad-filter');
        input.type = 'text'; input.placeholder = 'Pesquisar addons'; input.setAttribute('autocomplete', 'off'); input.setAttribute('data-fp', 'addons-search'); search.appendChild(input); search.appendChild(ico('search_sel', 'fp-ad-search-ico'));
        addBtn.tabIndex = 0; addBtn.setAttribute('role', 'button'); addBtn.setAttribute('title', 'Adicionar addon'); addBtn.setAttribute('data-fp', 'addons-add'); addBtn.appendChild(ico('ad_add', 'fp-ad-add-ico')); addBtn.appendChild(el('div', 'fp-ad-add-label', 'Adicionar addon'));
        filterBtn.tabIndex = 0; filterBtn.setAttribute('role', 'button'); filterBtn.setAttribute('title', 'Todos os filtros'); filterBtn.setAttribute('data-fp', 'addons-filters'); filterBtn.appendChild(ico('ad_filtro', 'fp-ad-filter-ico'));
        function buildBar() {
            sels.replaceChildren.apply(sels, selects());
        }
        bar.appendChild(sels); bar.appendChild(el('div', 'fp-ad-spacing')); bar.appendChild(addBtn); bar.appendChild(search); bar.appendChild(filterBtn);
        buildBar();
        input.addEventListener('input', function () { query = input.value; renderList(); });

        // ---- janelas ----
        function openAdd() {
            if (addMd) return;
            var body = el('div', 'fp-ad-addbody'), inp = el('input', 'fp-ad-url'); inp.type = 'text'; inp.placeholder = 'Colar URL do addon'; inp.setAttribute('data-fp', 'addons-url'); inp.setAttribute('autocomplete', 'off'); inp.setAttribute('spellcheck', 'false');
            body.appendChild(el('div', 'fp-ad-notice', 'Podes adicionar um addon através de um link externo, que aparecerá nos addons instalados.')); body.appendChild(inp);
            function submit() {
                var u; try { u = new URL(inp.value).toString(); } catch (e) { FP.toast('error', 'Failed to parse addon url: ' + inp.value, '', 10000); return; }
                setAddonParam(u);
            }
            inp.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); submit(); } });
            addMd = modal({ cls: 'fp-md-add', title: 'Adicionar addon', body: body, focus: '.fp-ad-url', onClose: function () { addMd = null; },
                buttons: [{ label: 'Cancelar', cls: 'cancel', id: 'addons-cancel', onClick: function () { addMd.close(); } }, { label: 'Adicionar', cls: 'green', id: 'addons-confirm', onClick: submit }] });
        }
        function openShare(a) {
            if (shareMd) return;
            var body = el('div', 'fp-ad-sharebody'), head = el('div', 'fp-ad-dhead'); head.appendChild(logo(a.manifest.logo, 'fp-ad-dlogo'));
            var nm = el('div', 'fp-ad-dname'); nm.appendChild(el('span', 'fp-ad-dn', typeof a.manifest.name === 'string' && a.manifest.name ? brand(a.manifest.name) : a.manifest.id)); if (a.manifest.version) nm.appendChild(el('span', 'fp-ad-dv', 'v.' + a.manifest.version));
            head.appendChild(nm); body.appendChild(head);
            var sp = el('div', 'fp-ad-share'), bts = el('div', 'fp-ad-sbtns'), u = a.transportUrl;
            [['facebook', 'ad_fb', 'https://www.facebook.com/sharer/sharer.php?u=' + u, 'Facebook'], ['x', 'ad_x', 'https://twitter.com/intent/tweet?text=' + u, 'X (Twitter)'], ['reddit', 'ad_reddit', 'https://www.reddit.com/submit?url=' + u, 'Reddit']].forEach(function (s) {
                var b = el('a', 'fp-ad-sbtn is-' + s[0]); b.href = s[2]; b.target = '_blank'; b.rel = 'noopener'; b.title = s[3]; b.appendChild(ico(s[1])); bts.appendChild(b);
            });
            var uc = el('div', 'fp-ad-urlc'), ui = el('input', 'fp-ad-urlt'); ui.type = 'text'; ui.readOnly = true; ui.value = u; ui.tabIndex = -1; ui.addEventListener('click', function () { ui.select(); });
            var cp = el('div', 'fp-ad-copy'); cp.tabIndex = 0; cp.setAttribute('role', 'button'); cp.title = 'Copiar para a área de transferência'; cp.appendChild(ico('ad_link', 'fp-ad-copy-ico')); cp.appendChild(el('div', 'fp-ad-copy-label', 'Copiar'));
            function copy() { ui.select(); try { document.execCommand('copy'); } catch (e) {} FP.toast('success', 'Copied to clipboard', '', 3000); }
            cp.addEventListener('click', copy); cp.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); copy(); } });
            uc.appendChild(ui); uc.appendChild(cp); sp.appendChild(bts); sp.appendChild(uc); body.appendChild(sp);
            shareMd = modal({ cls: 'fp-md-share', title: 'Partilhar addon', body: body, onClose: function () { shareMd = null; } });
            setTimeout(function () { if (shareMd) ui.select(); }, 0);
        }
        function openFilters() {
            if (filtMd) return;
            var body = el('div', 'fp-ad-filtbody'); selects().forEach(function (s) { body.appendChild(s); });
            filtMd = modal({ cls: 'fp-md-filt', title: 'Filtros de addons', body: body, onClose: function () { filtMd = null; } });
        }
        function logo(src, cls) {
            var box = el('div', cls || 'fp-ad-logo'), fall = function () { box.replaceChildren(ico('ad_puzzle', 'fp-ad-puzzle')); };
            if (src) { var im = el('img', 'fp-ad-logo-img'); im.alt = ' '; im.addEventListener('error', fall); im.src = src; box.appendChild(im); } else fall();
            return box;
        }
        // a ficha do addon (?addon=): vem do manifesto remoto, ou do instalado se o remoto falhar
        function openDetails(url) {
            var key = secure(url);
            if (detMd && detKey === key) return;
            if (detMd) detMd.silent();
            detKey = key; var trust = false, local = (S.addons || []).filter(function (a) { return a.transportUrl === key; })[0] || null, remoteDesc = null, state = 'loading', errMsg = '';
            var body = el('div', 'fp-ad-detbody');
            detMd = modal({ cls: 'fp-md-det', title: 'FramePlay Addon', body: body, onClose: function () { detMd = null; detKey = ''; if (alive && rt.addon) setAddonParam(null); }, buttons: [] });
            var md = detMd;
            function render() {
                if (md.closed) return;
                var cur = (S.addons || []).filter(function (a) { return a.transportUrl === key; })[0] || null, show = remoteDesc || cur, m = show && show.manifest;
                body.replaceChildren(); var ckEl = null; var oldck = md.box.querySelector('.fp-ad-check'); if (oldck) oldck.remove();
                var bt = md.box.querySelector('.fp-md-btns'); if (bt) bt.remove();
                var ct = md.box.querySelector('.fp-md-content');
                var bg = md.box.querySelector('.fp-md-bg'); bg.style.backgroundImage = m && m.background ? 'url("' + m.background + '")' : '';
                if (state === 'loading' && !cur) { body.appendChild(el('div', 'fp-ad-detmsg', remoteDesc === null && !first ? TEXT.loadingFrom + key : TEXT.loadingFrom + key)); }
                else if (state === 'err' && !cur) { var d = el('div', 'fp-ad-detmsg', TEXT.failed + key); d.appendChild(el('div', null, 'Failed to fetch: ' + errMsg)); body.appendChild(d); }
                else {
                    var det = el('div', 'fp-ad-det'), t = el('div', 'fp-ad-dhead'); t.appendChild(logo(m.logo, 'fp-ad-dlogo'));
                    var nm = el('div', 'fp-ad-dname'); nm.appendChild(el('span', 'fp-ad-dn', typeof m.name === 'string' && m.name ? brand(m.name) : m.id)); if (m.version) nm.appendChild(el('span', 'fp-ad-dv', 'v.' + m.version));
                    t.appendChild(nm); det.appendChild(t);
                    if (typeof m.description === 'string' && m.description) { var s1 = el('div', 'fp-ad-sec'); s1.appendChild(el('span', 'fp-ad-lab', brand(m.description))); det.appendChild(s1); }
                    var s2 = el('div', 'fp-ad-sec'); s2.appendChild(el('span', 'fp-ad-sech', 'URL:')); s2.appendChild(el('span', 'fp-ad-lab fp-ad-url-lab', key)); det.appendChild(s2);
                    if ((m.types || []).length) { var s3 = el('div', 'fp-ad-sec'); s3.appendChild(el('span', 'fp-ad-sech', 'Tipos suportados: ')); s3.appendChild(el('span', 'fp-ad-lab', typesText(m.types))); det.appendChild(s3); }
                    if (needsTrust(m)) { var s4 = el('div', 'fp-ad-sec fp-ad-watch'); s4.appendChild(ico('ad_eye', 'fp-ad-eye')); s4.appendChild(el('div', 'fp-ad-lab', TEXT.watch)); det.appendChild(s4); }
                    if (!((cur || show).flags && (cur || show).flags.official)) { var s5 = el('div', 'fp-ad-sec'); s5.appendChild(el('div', 'fp-ad-lab fp-ad-disc', TEXT.disclaimer)); det.appendChild(s5); }
                    body.appendChild(det);
                    var ask = !cur && remoteDesc && !hints(remoteDesc.manifest).configurationRequired && needsTrust(remoteDesc.manifest);
                    if (ask) { var ck = el('div', 'fp-ad-check' + (trust ? ' checked' : '')); ck.tabIndex = 0; ck.setAttribute('role', 'checkbox'); ck.setAttribute('aria-checked', trust ? 'true' : 'false');
                        var bx = el('div', 'fp-ad-checkbox'); if (trust) bx.appendChild(ico('ad_tick', 'fp-ad-tick')); ck.appendChild(bx); var lb = el('div', 'fp-ad-check-label'); lb.appendChild(el('span', '', TEXT.trust)); ck.appendChild(lb);
                        function tg() { trust = !trust; render(); }
                        ck.addEventListener('click', tg); ck.addEventListener('keydown', function (e) { if (e.key === ' ' || e.key === 'Enter') { e.preventDefault(); tg(); } });
                        ckEl = ck; }
                }
                var btns = [{ label: 'Cancelar', cls: 'cancel', id: 'addons-det-cancel', onClick: function () { md.close(); } }];
                if (remoteDesc && hints(remoteDesc.manifest).configurable) btns.push({ label: 'Configurar', cls: 'green', id: 'addons-det-config', onClick: function () { openExternal(key.replace('manifest.json', 'configure')); md.close(); } });
                if (cur) btns.push({ label: 'Desinstalar', cls: 'uninstall', id: 'addons-det-uninstall', onClick: function () { S.addonUninstall(key); md.close(); } });
                else if (remoteDesc && !hints(remoteDesc.manifest).configurationRequired) {
                    var blocked = needsTrust(remoteDesc.manifest) && !trust;
                    btns.push({ label: 'Instalar', cls: 'green', id: 'addons-det-install', disabled: blocked, onClick: function () { S.addonInstall(remoteDesc); md.close(); } });
                }
                var wrap = el('div', 'fp-md-btns'); btns.forEach(function (b) {
                    var e = el('div', 'fp-md-btn' + (b.cls ? ' ' + b.cls : '') + (b.disabled ? ' disabled' : '')); e.tabIndex = 0; e.setAttribute('role', 'button'); e.setAttribute('data-fp', b.id); e.appendChild(el('div', 'fp-md-btn-label', b.label));
                    function go(ev) { if (e.classList.contains('disabled')) return; b.onClick(ev); }
                    e.addEventListener('click', go); e.addEventListener('keydown', function (ev) { if (ev.key === 'Enter' || ev.key === ' ') { ev.preventDefault(); go(ev); } }); wrap.appendChild(e);
                });
                if (ckEl) ct.appendChild(ckEl);
                ct.appendChild(wrap);
            }
            detRender = render; render();
            fetchManifest(key).then(function (d) { remoteDesc = d; state = 'ok'; render(); }, function (e) { state = 'err'; errMsg = e.message; render(); });
        }

        // ---- a lista ----
        function card(a, installed, fade) {
            var m = a.manifest, c = el('div', 'fp-ad-card' + (fade ? ' fade' : '')); c.tabIndex = 0; c.setAttribute('role', 'button'); c.setAttribute('data-fp', 'addon-card');
            c.appendChild(logo(m.logo));
            var info = el('div', 'fp-ad-info'); info.appendChild(el('div', 'fp-ad-name', typeof m.name === 'string' ? brand(m.name) : m.id));
            if (m.version) info.appendChild(el('div', 'fp-ad-ver', 'v.' + m.version));
            if ((m.types || []).length) info.appendChild(el('div', 'fp-ad-types', typesText(m.types)));
            if (typeof m.description === 'string' && m.description) info.appendChild(el('div', 'fp-ad-desc', brand(m.description)));
            c.appendChild(info);
            var bx = el('div', 'fp-ad-btns'), act = el('div', 'fp-ad-actions'), bh = hints(m);
            function mk(cls, title, fn, kids) { var b = el('div', cls); b.tabIndex = -1; b.setAttribute('role', 'button'); b.title = title; kids.forEach(function (k) { b.appendChild(k); }); b.addEventListener('click', function (e) { e.stopPropagation(); fn(e); }); return b; }
            if (!bh.configurationRequired && bh.configurable) act.appendChild(mk('fp-ad-cfg', 'Configurar', function () { openExternal(a.transportUrl.replace('manifest.json', 'configure')); }, [ico('ad_config', 'fp-ad-cfg-ico')]));
            var label = installed ? 'Desinstalar' : bh.configurationRequired ? 'Configurar' : 'Instalar';
            act.appendChild(mk(installed ? 'fp-ad-uninst' : 'fp-ad-inst', label, function () {
                if (installed) S.addonUninstall(a.transportUrl);
                else if (bh.configurationRequired) openExternal(a.transportUrl.replace('manifest.json', 'configure'));
                else if (needsTrust(m)) setAddonParam(a.transportUrl);
                else S.addonInstall({ manifest: a.manifest, transportUrl: a.transportUrl, flags: a.flags || { official: false, protected: false } });
            }, [el('div', 'fp-ad-lbl', label)]));
            bx.appendChild(act);
            bx.appendChild(mk('fp-ad-share-btn', 'Partilhar addon', function () { openShare(a); }, [ico('ad_share', 'fp-ad-share-ico'), el('div', 'fp-ad-lbl', 'Partilhar addon')]));
            c.appendChild(bx);
            c.addEventListener('click', function () { setAddonParam(a.transportUrl); });
            c.addEventListener('keydown', function (e) { if (e.key === 'Enter' && e.target === c) { e.preventDefault(); setAddonParam(a.transportUrl); } });
            return c;
        }
        function skeleton() { var box = el('div', 'fp-ad-list'); for (var i = 0; i < 6; i++) { var c = el('div', 'fp-ad-card fp-ad-ph'); c.appendChild(el('div', 'fp-ad-logo fp-ad-ph-logo')); var inf = el('div', 'fp-ad-info'); inf.appendChild(el('div', 'fp-ad-ph-line')); inf.appendChild(el('div', 'fp-ad-ph-line short')); c.appendChild(inf); box.appendChild(c); } return box; }
        function message(t) { return el('div', 'fp-ad-msg', t); }
        function renderList() {
            if (!alive) return;
            var holder;
            if (rt.url) {
                if (remoteState === 'loading' || remoteState === 'idle') holder = skeleton();
                else if (remoteState === 'err') holder = message(remote);
                else {
                    holder = el('div', 'fp-ad-list'); var q = query.toLowerCase();
                    remote.filter(function (a) { return !q || (typeof a.manifest.name === 'string' && a.manifest.name.toLowerCase().indexOf(q) >= 0) || (typeof a.manifest.description === 'string' && a.manifest.description.toLowerCase().indexOf(q) >= 0); })
                        .forEach(function (a) { holder.appendChild(card(a, S.addonInstalled(a.transportUrl), first)); });
                }
            } else if (!S.addons) holder = skeleton();
            else {
                var all = S.addons, types = installedTypes();
                if (!types.length) holder = message(TEXT.noneType);
                else {
                    var byType = all.filter(function (a) { return !rt.type || rt.type === 'all' || (a.manifest.types || []).indexOf(rt.type) >= 0; });
                    if (!byType.length) holder = message(TEXT.noneType);
                    else {
                        holder = el('div', 'fp-ad-list'); var q2 = query.toLowerCase();
                        byType.filter(function (a) { return !q2 || (typeof a.manifest.name === 'string' && a.manifest.name.toLowerCase().indexOf(q2) >= 0) || (typeof a.manifest.description === 'string' && a.manifest.description.toLowerCase().indexOf(q2) >= 0); })
                            .forEach(function (a) { holder.appendChild(card(a, true, first)); });
                    }
                }
            }
            holder.setAttribute('data-fp', 'addons-list');
            if (list) list.replaceWith(holder); else page.appendChild(holder);
            list = holder; first = false;
        }
        function loadRemote() {
            if (!rt.url) return;
            remoteState = 'loading'; var cat = null;
            (S.addons || []).forEach(function (a) { if (a.transportUrl === rt.url) ((a.manifest.addonCatalogs || []).forEach(function (c) { if (c.id === rt.cat) cat = c; })); });
            fetchCatalog(baseOf(rt.url), (cat && cat.type) || rt.type || 'all', rt.cat).then(function (r) { remote = r; remoteState = 'ok'; renderList(); }, function (e) { remote = 'Env: Failed to fetch: ' + e.message; remoteState = 'err'; buildBar(); renderList(); });
        }

        addBtn.addEventListener('click', openAdd); addBtn.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openAdd(); } });
        filterBtn.addEventListener('click', openFilters); filterBtn.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); openFilters(); } });
        function onAddons() { if (!alive) return; buildBar(); renderList(); if (detMd && detRender && !detMd.closed) detRender(); }
        var offAddons = FP.on('addons', onAddons);
        if (!S.addons) S.addonsNow().catch(function () {});
        renderList(); loadRemote();
        function sync() {
            rt = parseRoute(parts);
            if (addMd) addMd.close();
            if (shareMd) shareMd.close();
            query = ''; input.value = '';
            if (rt.addon) openDetails(rt.addon); else if (detMd) detMd.silent(), detMd = null, detKey = '';
            renderList();
        }
        if (rt.addon) openDetails(rt.addon);
        return {
            el: page,
            // só mudou o que vem depois do ? (abrir ou fechar a ficha de um addon): sem reconstruir a página
            update: function () {
                var n = parseRoute(location.hash.replace(/^#\/addons\/?/, '').split('?')[0].split('/').filter(Boolean).map(function (x) { try { return decodeURIComponent(x); } catch (e) { return x; } }));
                if (n.type !== rt.type || n.url !== rt.url || n.cat !== rt.cat) return false;
                sync(); return true;
            },
            destroy: function () {
                alive = false; document.removeEventListener('click', away, true); document.removeEventListener('keydown', esc, true); offAddons();
                [addMd, shareMd, filtMd, detMd].forEach(function (m) { if (m) m.silent(); });
            }
        };
    });
})(window);
