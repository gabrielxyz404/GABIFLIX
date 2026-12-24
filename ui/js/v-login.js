// Ecrã de entrada: três separadores sempre à vista (Entrar, Criar conta, Código de convite) e um botão principal em cada um. A sessão fica guardada.
// Ao lado (ou em cima) dos campos, o destaque do dia que a app já tem (data/destaques.json); por baixo dele há sempre uma ilustração própria, que é o que se vê sem rede.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var CODE_LEN = 12;
    var EYE = 'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM12 9.2a2.8 2.8 0 1 0 0 5.6 2.8 2.8 0 0 0 0-5.6z';
    var EYE_OFF = 'M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12zM4 4l16 16';
    var PASTE = 'M9 4.5h6v2.5H9zM9 5.5H6.5A1.5 1.5 0 0 0 5 7v12.5A1.5 1.5 0 0 0 6.500 21h11a1.5 1.5 0 0 0 1.500-1.500V7a1.5 1.500 0 0 0-1.500-1.500H15';
    var BACK = 'M15 5l-7 7 7 7';
    // cinema ao ar livre ao anoitecer, desenhado aqui: não pede nada à rede e ocupa o mesmo espaço que a imagem
    var ART = '<svg viewBox="0 0 1200 900" preserveAspectRatio="xMidYMid slice" aria-hidden="true" focusable="false">'
        + '<defs><linearGradient id="lg-sky" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#141a33"/><stop offset=".62" stop-color="#33385c"/><stop offset=".8" stop-color="#8a5560"/></linearGradient></defs>'
        + '<rect width="1200" height="900" fill="url(#lg-sky)"/>'
        + '<g fill="#dfe3f2"><circle cx="110" cy="90" r="2.500"/><circle cx="260" cy="210" r="2"/><circle cx="420" cy="70" r="2"/><circle cx="905" cy="120" r="2.500"/><circle cx="1085" cy="60" r="2"/><circle cx="1010" cy="255" r="2"/><circle cx="170" cy="330" r="1.500"/></g>'
        + '<path d="M0 610Q260 520 520 600T1200 560V900H0z" fill="#1b1d30"/>'
        + '<rect x="404" y="262" width="392" height="230" rx="10" fill="#e9e6de"/><path d="M566 332v90l78-45z" fill="#E50914"/>'
        + '<path d="M448 492v150M752 492v150" stroke="#0e0f18" stroke-width="12"/>'
        + '<path d="M0 690Q330 615 640 672T1200 650V900H0z" fill="#0e0f18"/>'
        + '<g fill="#232539"><circle cx="420" cy="712" r="25"/><path d="M378 790q4-52 42-52t42 52z"/><circle cx="520" cy="728" r="22"/><path d="M484 796q4-46 36-46t36 46z"/><circle cx="742" cy="708" r="24"/><path d="M702 784q4-50 40-50t40 50z"/></g></svg>';
    // o destaque do primeiro serviço que o tiver (data/destaques.json, os mesmos dados do Início); sem rede fica a ilustração
    function photo(box) {
        var list = (FP.SERVICES || []).slice(0, 5);
        (function next(i) {
            if (!list[i] || !FP.data || !FP.data.trend) return;
            FP.data.trend(list[i].id).then(function (m) {
                var u = m && m.background;
                if (!u) { next(i + 1); return; }
                var small = w.innerWidth <= 700 && w.innerHeight > w.innerWidth;
                var sized = /images\.justwatch\.com\/backdrop\/\d+\/s\d+\/img/.test(u) ? u.replace(/\/s\d+\/img/, '/s' + (small ? 718 : 1440) + '/img') : u;
                var im = el('img', 'lg-photo'); im.alt = ''; im.draggable = false; im.decoding = 'async';
                im.onload = function () { im.classList.add('is-ready'); };
                im.onerror = function () { if (im.getAttribute('src') !== u) im.src = u; else im.remove(); };
                im.src = sized; box.appendChild(im);
            }, function () { next(i + 1); });
        })(0);
    }
    // de onde se veio (para o «Voltar»: no Mac e no Windows não há botão do sistema à vista). A rota dos perfis não conta: sem sessão devolve para aqui.
    var from = '';
    w.addEventListener('hashchange', function (e) {
        if (!/#\/login/.test(e.newURL || '')) return;
        var h = (e.oldURL || '').split('#')[1] || '';
        from = /^\/(login|perfis)/.test(h) ? '' : '#' + (h || '/');
    });

    // limpa o que se escreveu ou colou: maiúsculas, sem hífenes nem espaços; se vier a frase de partilha inteira, tira de lá o código
    function codeOf(text) {
        var t = String(text || ''), m = /(?:^|[^A-Za-z0-9])([A-Za-z0-9]{4})[\-\u2010-\u2015]([A-Za-z0-9]{4})[\-\u2010-\u2015]([A-Za-z0-9]{4})(?![A-Za-z0-9])/.exec(t);
        if (m && t.length > 14) t = m[1] + m[2] + m[3];
        return FP.api.cleanCode(t).replace(/[^A-Z0-9]/g, '');
    }

    FP.router.add('login', function () {
        var page = el('main', 'lg'), busy = false, panes = {}, tabs = {}, order = ['entrar', 'criar', 'convite'], cur = 'entrar';

        var art = el('div', 'lg-art'), pic = el('div', 'lg-pic'); pic.setAttribute('aria-hidden', 'true'); pic.innerHTML = ART; art.appendChild(pic); photo(pic);
        art.appendChild(el('div', 'lg-veil'));
        var brand = el('div', 'lg-brand');
        var wm = el('h1', 'fp-ini-wm fp-login-wm'); wm.setAttribute('aria-label', 'FramePlay'); wm.setAttribute('translate', 'no'); wm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); wm.appendChild(el('span', 'fp-ini-wm-b', 'Play'));
        brand.appendChild(wm); brand.appendChild(el('p', 'lg-line', FP.t('Os teus filmes e séries, num só sítio'))); art.appendChild(brand);
        if (from) {
            var back = button('lg-back', 'login-back'); back.setAttribute('aria-label', FP.t('Voltar')); back.title = FP.t('Voltar'); back.appendChild(FP.svg(BACK, 24, false, 2));
            back.addEventListener('click', function () { FP.router.back(); });
            art.appendChild(back);
        }

        var panel = el('div', 'lg-panel'), box = el('div', 'lg-box'), list = el('div', 'lg-tabs'); list.setAttribute('role', 'tablist');
        panel.appendChild(box); box.appendChild(list);
        page.appendChild(art); page.appendChild(panel);

        function button(cls, fp, text) { var b = el('button', cls, text); b.type = 'button'; if (fp) b.setAttribute('data-fp', fp); return b; }

        function select(id, focus) {
            if (busy) return;
            // o e-mail escrito num separador passa para o outro
            var a = panes[cur].fields.email, b = panes[id].fields.email;
            if (a && b && a !== b && a.i.value) b.i.value = a.i.value;
            cur = id;
            order.forEach(function (k) {
                var on = k === id;
                tabs[k].setAttribute('aria-selected', on ? 'true' : 'false'); tabs[k].tabIndex = on ? 0 : -1;
                panes[k].form.hidden = !on;
                if (!on) panes[k].reset();
            });
            if (focus) tabs[id].focus();
        }

        function pane(id, title, submitText, busyText) {
            var tab = button('lg-tab', 'tab-' + id, FP.t(title)); tab.id = 'lg-tab-' + id; tab.setAttribute('role', 'tab'); tab.setAttribute('aria-controls', 'lg-pane-' + id);
            tab.addEventListener('click', function () { select(id); });
            list.appendChild(tab); tabs[id] = tab;
            var form = el('form', 'lg-form'); form.id = 'lg-pane-' + id; form.method = 'post'; form.setAttribute('novalidate', ''); form.setAttribute('role', 'tabpanel'); form.setAttribute('aria-labelledby', tab.id);
            var formErr = el('div', 'lg-err lg-err-form'); formErr.setAttribute('role', 'alert'); formErr.setAttribute('data-fp', id === 'entrar' ? 'login-error' : id === 'criar' ? 'reg-error' : 'code-error'); formErr.hidden = true;
            var btn = el('button', 'lg-go'); btn.type = 'submit'; btn.setAttribute('data-fp', id === 'entrar' ? 'login-submit' : id === 'criar' ? 'reg-submit' : 'code-submit');
            var spin = el('span', 'lg-spin'); spin.setAttribute('aria-hidden', 'true'); var label = el('span', 'lg-go-t', FP.t(submitText)); btn.appendChild(spin); btn.appendChild(label);
            var p = panes[id] = { form: form, fields: {}, btn: btn, formErr: formErr };
            p.clear = function (key) {
                var f = p.fields[key]; if (!f) return;
                f.er.hidden = true; f.er.textContent = ''; f.i.removeAttribute('aria-invalid'); f.wrap.classList.remove('is-bad'); formErr.hidden = true;
                if (f.help) f.i.setAttribute('aria-describedby', f.help.id); else f.i.removeAttribute('aria-describedby');
            };
            p.bad = function (key, msg) {
                var f = p.fields[key]; f.er.textContent = msg; f.er.hidden = false; f.wrap.classList.add('is-bad');
                f.i.setAttribute('aria-invalid', 'true'); f.i.setAttribute('aria-describedby', f.er.id + (f.help ? ' ' + f.help.id : ''));
            };
            p.reset = function () { Object.keys(p.fields).forEach(p.clear); formErr.hidden = true; if (p.hide) p.hide(); };
            p.setBusy = function (on) {
                busy = on; btn.classList.toggle('is-busy', on); btn.setAttribute('aria-busy', on ? 'true' : 'false'); label.textContent = FP.t(on ? busyText : submitText);
                Object.keys(p.fields).forEach(function (k) { p.fields[k].i.readOnly = on; });
                list.classList.toggle('is-busy', on);
            };
            // envia; o erro da conta aparece junto ao campo a que diz respeito (onde = { código: campo }) ou por cima do botão
            p.send = function (promise, onde) {
                p.setBusy(true);
                promise().then(function () { p.setBusy(false); FP.store.start(); FP.router.go('#/'); }, function (ex) {
                    p.setBusy(false);
                    var key = onde && ex && ex.api && onde[ex.api.code], msg = (ex && ex.message) || FP.t('Sem ligação. Tenta outra vez.');
                    if (key) { p.bad(key, msg); try { p.fields[key].i.focus(); } catch (x) {} return; }
                    formErr.textContent = msg; formErr.hidden = false;
                });
            };
            return p;
        }

        function field(p, key, o) {
            var wrap = el('div', 'lg-f'), id = 'lg-' + o.id, lb = el('label', 'lg-l', FP.t(o.label)); lb.setAttribute('for', id);
            var row = el('div', 'lg-in'), i = el('input'); i.type = o.type; i.id = id; i.name = o.name; i.setAttribute('autocomplete', o.auto); i.setAttribute('data-fp', o.fp);
            if (o.type === 'email') { i.autocapitalize = 'none'; i.spellcheck = false; i.setAttribute('inputmode', 'email'); }
            var er = el('div', 'lg-err'); er.id = id + '-err'; er.setAttribute('role', 'alert'); er.hidden = true;
            i.addEventListener('input', function () { p.clear(key); });
            row.appendChild(i); wrap.appendChild(lb); wrap.appendChild(row);
            var help = null;
            if (o.help) { help = el('div', 'lg-help', FP.t(o.help)); help.id = id + '-help'; wrap.appendChild(help); i.setAttribute('aria-describedby', help.id); }
            wrap.appendChild(er); p.form.appendChild(wrap);
            p.fields[key] = { i: i, er: er, wrap: wrap, row: row, help: help };
            return p.fields[key];
        }
        // olho: mostra ou esconde a(s) palavra(s)-passe
        function eye(p, inputs, fp) {
            var b = button('lg-eye', fp), shown = false;
            function paint() {
                inputs.forEach(function (i) { i.type = shown ? 'text' : 'password'; if (shown) { i.autocapitalize = 'none'; i.spellcheck = false; } });
                var t = FP.t(shown ? 'Esconder palavra-passe' : 'Mostrar palavra-passe'); b.setAttribute('aria-label', t); b.title = t; b.setAttribute('aria-pressed', shown ? 'true' : 'false');
                b.replaceChildren(FP.svg(shown ? EYE_OFF : EYE, 20, false, 1.8));
            }
            b.addEventListener('pointerdown', function (e) { if (document.activeElement && inputs.indexOf(document.activeElement) >= 0) e.preventDefault(); });   // não fecha o teclado
            b.addEventListener('click', function () { shown = !shown; paint(); });
            p.hide = function () { if (shown) { shown = false; paint(); } };
            paint(); return b;
        }
        function checkEmail(p, v) {
            if (!v) { p.bad('email', FP.t('Escreve o teu e-mail.')); return false; }
            if (!/^\S+@\S+\.\S+$/.test(v)) { p.bad('email', FP.t('Esse e-mail não parece certo.')); return false; }
            return true;
        }
        function focusFirst(p, keys) { for (var i = 0; i < keys.length; i++) if (p.fields[keys[i]].i.getAttribute('aria-invalid')) { try { p.fields[keys[i]].i.focus(); } catch (x) {} return true; } return false; }

        // ---------- Entrar ----------
        var pe = pane('entrar', 'Entrar', 'Entrar', 'A entrar…');
        var em = field(pe, 'email', { id: 'email', name: 'email', fp: 'login-email', type: 'email', label: 'E-mail', auto: 'username' });
        var pw = field(pe, 'pass', { id: 'pass', name: 'password', fp: 'login-pass', type: 'password', label: 'Palavra-passe', auto: 'current-password' });
        pw.row.appendChild(eye(pe, [pw.i], 'login-eye'));
        pe.form.appendChild(pe.formErr); pe.form.appendChild(pe.btn);
        pe.form.addEventListener('submit', function (e) {
            e.preventDefault(); if (busy) return;
            var v = em.i.value.trim(); pe.reset(); checkEmail(pe, v);
            if (!pw.i.value) pe.bad('pass', FP.t('Escreve a palavra-passe.'));
            if (focusFirst(pe, ['email', 'pass'])) return;
            pe.send(function () { return FP.api.login(v, pw.i.value); });
        });

        // ---------- Criar conta (o servidor só aceita e-mails autorizados) ----------
        var pc = pane('criar', 'Criar conta', 'Criar conta', 'A criar a conta…');
        pc.form.appendChild(el('p', 'lg-help lg-rule', FP.t('Só os e-mails autorizados podem criar conta.')));
        var cem = field(pc, 'email', { id: 'reg-email', name: 'email', fp: 'reg-email', type: 'email', label: 'E-mail', auto: 'username' });
        var cpw = field(pc, 'pass', { id: 'reg-pass', name: 'password', fp: 'reg-pass', type: 'password', label: 'Palavra-passe', auto: 'new-password', help: 'Pelo menos 8 caracteres.' });
        var cco = field(pc, 'conf', { id: 'reg-conf', name: 'confirm-password', fp: 'reg-conf', type: 'password', label: 'Confirmar palavra-passe', auto: 'new-password' });
        cpw.row.appendChild(eye(pc, [cpw.i, cco.i], 'reg-eye'));
        pc.form.appendChild(pc.formErr); pc.form.appendChild(pc.btn);
        var toCode = button('lg-link', 'reg-to-code', FP.t('Tenho um código de convite'));
        toCode.addEventListener('click', function () { select('convite', true); });
        pc.form.appendChild(toCode);
        pc.form.addEventListener('submit', function (e) {
            e.preventDefault(); if (busy) return;
            var v = cem.i.value.trim(); pc.reset(); checkEmail(pc, v);
            if (!cpw.i.value) pc.bad('pass', FP.t('Escreve a palavra-passe.'));
            else if (cpw.i.value.length < 8) pc.bad('pass', FP.t('Mínimo de 8 caracteres.'));
            else if (cco.i.value !== cpw.i.value) pc.bad('conf', FP.t('As palavras-passe não são iguais.'));
            if (focusFirst(pc, ['email', 'pass', 'conf'])) return;
            pc.send(function () { return FP.api.register(v, cpw.i.value); }, { 3: 'email', 4: 'pass', 5: 'email' });
        });

        // ---------- Código de convite ----------
        // um só campo (colar, teclado e leitor de ecrã funcionam como em qualquer campo), desenhado em 3 grupos de 4
        var pk = pane('convite', 'Código de convite', 'Entrar com o código', 'A entrar…');
        var co = field(pk, 'code', { id: 'code', name: 'invite-code', fp: 'login-code', type: 'text', label: 'O teu código', auto: 'off', help: 'O código é a tua conta: não precisas de e-mail nem de palavra-passe.' });
        var input = co.i;
        input.autocapitalize = 'characters'; input.spellcheck = false; input.setAttribute('autocorrect', 'off'); input.setAttribute('enterkeyhint', 'go');
        co.row.className = 'lg-code';
        var cells = [], groups = [];
        for (var g = 0; g < 3; g++) {
            if (g) { var dash = el('span', 'lg-dash'); dash.setAttribute('aria-hidden', 'true'); co.row.appendChild(dash); }
            var gr = el('span', 'lg-gr'); gr.setAttribute('aria-hidden', 'true');
            for (var c = 0; c < 4; c++) { var cell = el('span', 'lg-ch'); gr.appendChild(cell); cells.push(cell); }
            co.row.appendChild(gr); groups.push(gr);
        }
        function paintCode() {
            var v = input.value, on = document.activeElement === input, pos = on ? Math.min(input.selectionStart == null ? v.length : input.selectionStart, CODE_LEN - 1) : -1;
            cells.forEach(function (x, i) { x.textContent = v.charAt(i); x.classList.toggle('is-cur', i === pos && i >= v.length); x.classList.toggle('is-at', i === pos && i < v.length); });
            groups.forEach(function (x, i) { x.classList.toggle('is-on', pos >= 0 && Math.floor(pos / 4) === i); });
        }
        function setCode(v, caret) {
            v = v.slice(0, CODE_LEN);
            if (input.value !== v) input.value = v;
            if (document.activeElement === input) try { var p = Math.min(caret, v.length); input.setSelectionRange(p, p); } catch (x) {}
            paintCode();
        }
        function tidy() {
            var raw = input.value, at = input.selectionStart == null ? raw.length : input.selectionStart, v = codeOf(raw);
            setCode(v, at >= raw.length ? v.length : codeOf(raw.slice(0, at)).length);
        }
        function insert(text) {
            var add = codeOf(text), a = input.selectionStart, b = input.selectionEnd, v = input.value;
            if (document.activeElement !== input || a == null) a = b = v.length;
            pk.clear('code');
            if (add.length >= CODE_LEN) setCode(add, CODE_LEN); else setCode(v.slice(0, a) + add + v.slice(b), a + add.length);
        }
        input.addEventListener('input', tidy);
        input.addEventListener('paste', function (e) {
            var t = e.clipboardData && e.clipboardData.getData('text');
            if (!t) return;   // deixa o sistema colar; o «input» arruma a seguir
            e.preventDefault(); insert(t);
        });
        ['focus', 'blur', 'click', 'keyup', 'select'].forEach(function (n) { input.addEventListener(n, paintCode); });
        input.addEventListener('focus', function () { setTimeout(paintCode, 0); });
        co.row.appendChild(input);
        var head = el('div', 'lg-codehead'), lbl = co.wrap.firstChild; head.appendChild(lbl);
        var paste = button('lg-paste', 'code-paste'); paste.appendChild(FP.svg(PASTE, 18, false, 1.8)); paste.appendChild(el('span', null, FP.t('Colar'))); head.appendChild(paste);
        co.wrap.insertBefore(head, co.row);
        var hint = el('div', 'lg-help lg-hint'); hint.setAttribute('role', 'status'); hint.setAttribute('data-fp', 'code-hint'); co.wrap.insertBefore(hint, co.help);
        // sem permissão (ou sem a função, como em algumas apps): o campo fica com o foco e diz-se como colar à mão
        function manual() {
            try { input.focus(); } catch (x) {}
            hint.textContent = w.matchMedia && w.matchMedia('(pointer: coarse)').matches ? FP.t('Mantém o dedo no campo e escolhe «Colar».')
                : FP.t('Carrega em {k} para colar.', { k: FP.win ? 'Ctrl+V' : /Mac|iPhone|iPad/.test(navigator.userAgent) ? '\u2318V' : 'Ctrl+V' });
        }
        paste.addEventListener('click', function () {
            if (busy) return;
            hint.textContent = '';
            var cb = navigator.clipboard;
            if (!cb || !cb.readText) { manual(); return; }
            cb.readText().then(function (t) {
                if (!codeOf(t)) { manual(); return; }
                pk.clear('code'); setCode(codeOf(t), CODE_LEN);
            }, manual);
        });
        input.addEventListener('input', function () { hint.textContent = ''; });
        pk.hide = function () { hint.textContent = ''; };
        pk.form.appendChild(pk.formErr); pk.form.appendChild(pk.btn);
        pk.form.addEventListener('submit', function (e) {
            e.preventDefault(); if (busy) return;
            pk.reset();
            var n = input.value.length;
            if (n !== CODE_LEN) { pk.bad('code', FP.t(n ? 'O código tem 12 letras e números.' : 'Escreve o teu código.')); try { input.focus(); } catch (x) {} return; }
            pk.send(function () { return FP.api.codeLogin(input.value); }, { 13: 'code' });
        });

        order.forEach(function (k) { box.appendChild(panes[k].form); });
        list.addEventListener('keydown', function (e) {
            var i = order.indexOf(cur), n = e.key === 'ArrowRight' ? (i + 1) % 3 : e.key === 'ArrowLeft' ? (i + 2) % 3 : e.key === 'Home' ? 0 : e.key === 'End' ? 2 : -1;
            if (n < 0) return;
            e.preventDefault(); select(order[n], true);
        });
        select('entrar');
        paintCode();

        // forma do ecrã: ao lado um do outro quando é largo; com o teclado aberto a imagem encolhe e o campo e o botão ficam à vista.
        // A largura decide a forma e o teclado só tira altura (por isso um tablet ao alto não passa a «deitado» ao escrever).
        var lastW = 0, fullH = 0, raf = 0;
        function typing() { var a = document.activeElement; return !!(a && a.tagName === 'INPUT' && page.contains(a)); }
        function shape() {
            var W = w.innerWidth, H = w.innerHeight, vv = w.visualViewport, seen = vv ? Math.min(H, vv.height * vv.scale) : H;
            if (W !== lastW) { lastW = W; fullH = H; } else if (H > fullH || !typing()) fullH = H;
            var split = W >= 640 && W > fullH;
            var kb = typing() && fullH - seen > 120;
            page.classList.toggle('is-split', split); page.classList.toggle('is-tall', !split && W >= 600); page.classList.toggle('is-kb', kb);
            page.style.setProperty('--lg-under', Math.max(0, Math.round(H - seen)) + 'px');   // teclado que tapa a página sem a encolher
            if (kb) reveal();
        }
        function reveal() {
            cancelAnimationFrame(raf);
            raf = requestAnimationFrame(function () {
                var a = document.activeElement; if (!typing()) return;
                var vv = w.visualViewport, H = vv ? vv.height : w.innerHeight, f = a.closest('.lg-f').getBoundingClientRect(), b = panes[cur].btn.getBoundingClientRect();
                var need = b.bottom + 12 - H;   // o botão principal à vista, sem empurrar o campo para fora
                need = Math.min(need, f.top - 8);
                if (need > 0 || f.top < 8) w.scrollBy(0, f.top < 8 ? f.top - 8 : need);
            });
        }
        function later() { setTimeout(shape, 60); }
        w.addEventListener('resize', shape); if (w.visualViewport) w.visualViewport.addEventListener('resize', shape);
        page.addEventListener('focusin', later); page.addEventListener('focusout', later);
        shape();

        // sem foco automático: no telemóvel abria logo o teclado por cima do ecrã
        return { el: page, destroy: function () { cancelAnimationFrame(raf); w.removeEventListener('resize', shape); if (w.visualViewport) w.visualViewport.removeEventListener('resize', shape); } };
    });
})(window);
