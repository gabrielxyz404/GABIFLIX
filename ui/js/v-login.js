// Ecrã de entrada: logótipo FramePlay, uma linha, campos com etiqueta, "Entrar" com estado de carregamento, erros ao lado do campo e "Agora não". A sessão fica guardada.
// O fundo é um mosaico estático de capas do catálogo (data/*-home.json), escurecido, sem desfoque; sem capas (offline) fica só o fundo escuro.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    function mosaic(box) {
        var seen = {}, urls = [];
        Promise.all(['netflix', 'disney', 'hbo', 'prime'].map(function (s) { return FP.data.home(s).catch(function () { return null; }); })).then(function (hs) {
            hs.forEach(function (h) { if (!h) return; (h.top10 || []).concat(h.movie || []).concat(h.series || []).forEach(function (m) { if (m && m.poster && !seen[m.poster] && urls.length < 60) { seen[m.poster] = 1; urls.push(m.poster); } }); });
            // intercala os serviços (as listas vêm por serviço) para o mosaico não ficar com uma só origem
            urls = urls.filter(function (u, i) { return i % 3 === 0 || i % 5 === 0; }).slice(0, 24);
            var frag = document.createDocumentFragment();
            urls.forEach(function (u) {
                var im = el('img', 'lg-p'); im.alt = ''; im.decoding = 'async'; im.draggable = false;
                im.onload = function () { im.classList.add('is-ready'); }; im.onerror = function () { im.remove(); };
                im.src = u; frag.appendChild(im);
            });
            if (box.isConnected || box.parentNode) box.appendChild(frag);
        });
    }
    FP.router.add('login', function () {
        var page = el('main', 'fp-intro lg'), bg = el('div', 'lg-bg'); bg.setAttribute('aria-hidden', 'true'); page.appendChild(bg); mosaic(bg);
        var head = el('div', 'fp-intro-head'), lb = el('div', 'fp-intro-logo-box');
        var lwm = el('h1', 'fp-ini-wm fp-login-wm'); lwm.setAttribute('aria-label', 'FramePlay'); lwm.setAttribute('translate', 'no'); lwm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); lwm.appendChild(el('span', 'fp-ini-wm-b', 'Play')); lb.appendChild(lwm); head.appendChild(lb);   // só o nome «Frame»+«Play» (sem o cubo), como no Início; igual em todas as apps
        head.appendChild(el('p', 'lg-line', FP.t('Os teus filmes e séries, num só sítio')));
        var content = el('div', 'fp-intro-content'), form = el('form', 'fp-intro-form'); form.setAttribute('novalidate', '');
        var fields = {};
        function field(key, type, label, auto) {
            var wrap = el('div', 'lg-f'), id = 'lg-' + key, lb2 = el('label', 'lg-l', label); lb2.setAttribute('for', id);
            var i = el('input', 'fp-intro-input'); i.type = type; i.id = id; i.name = key; i.autocomplete = auto; i.setAttribute('data-fp', 'login-' + key);
            if (type === 'email') { i.autocapitalize = 'none'; i.spellcheck = false; i.setAttribute('inputmode', 'email'); }
            var er = el('div', 'lg-err'); er.id = id + '-err'; er.setAttribute('role', 'alert'); er.hidden = true;
            i.addEventListener('input', function () { clear(key); });
            wrap.appendChild(lb2); wrap.appendChild(i); wrap.appendChild(er); form.appendChild(wrap); fields[key] = { i: i, er: er }; return i;
        }
        function clear(key) { var f = fields[key]; f.er.hidden = true; f.er.textContent = ''; f.i.removeAttribute('aria-invalid'); if (key === 'code') f.i.setAttribute('aria-describedby', 'lg-code-help'); else f.i.removeAttribute('aria-describedby'); f.i.classList.remove('is-bad'); formErr.hidden = true; }
        function bad(key, msg) { var f = fields[key]; f.er.textContent = msg; f.er.hidden = false; f.i.setAttribute('aria-invalid', 'true'); f.i.setAttribute('aria-describedby', f.er.id); f.i.classList.add('is-bad'); }
        var email = field('email', 'email', FP.t('E-mail'), 'username'), pass = field('pass', 'password', FP.t('Palavra-passe'), 'current-password'), conf = field('conf', 'password', FP.t('Confirmar palavra-passe'), 'new-password');
        // «Tenho um código»: quem foi convidado não tem e-mail nem palavra-passe, só o código (um campo e «Entrar»)
        var code = field('code', 'text', FP.t('Código'), 'off'); code.autocapitalize = 'characters'; code.spellcheck = false; code.maxLength = 24; code.placeholder = 'XXXX-XXXX-XXXX'; code.setAttribute('autocorrect', 'off');
        var codeHelp = el('div', 'lg-help', FP.t('Escreve ou cola o código que te deram.')); codeHelp.id = 'lg-code-help'; code.parentNode.insertBefore(codeHelp, fields.code.er); code.setAttribute('aria-describedby', codeHelp.id);
        var creating = false, byCode = false; fields.conf.i.parentNode.hidden = true; code.parentNode.hidden = true;
        var formErr = el('div', 'lg-err lg-err-form'); formErr.setAttribute('role', 'alert'); formErr.setAttribute('data-fp', 'login-error'); formErr.hidden = true; form.appendChild(formErr);
        var btn = el('button', 'fp-intro-btn'); btn.type = 'submit'; btn.setAttribute('data-fp', 'login-submit');
        var spin = el('span', 'lg-spin'); spin.setAttribute('aria-hidden', 'true'); btn.appendChild(spin);
        var label = el('span', 'fp-intro-btn-label', FP.t('Entrar')); btn.appendChild(label);
        form.appendChild(btn);
        var busy = false;
        function setBusy(on) { busy = on; btn.classList.toggle('is-busy', on); btn.setAttribute('aria-busy', on ? 'true' : 'false'); label.textContent = on ? FP.t(creating ? 'A criar a conta…' : 'A entrar…') : FP.t(creating ? 'Criar conta' : 'Entrar'); email.readOnly = pass.readOnly = conf.readOnly = code.readOnly = on; }
        function setMode(c) {
            creating = c; fields.conf.i.parentNode.hidden = !c; conf.value = ''; clear('email'); clear('pass'); clear('conf');
            pass.autocomplete = c ? 'new-password' : 'current-password'; label.textContent = FP.t(c ? 'Criar conta' : 'Entrar'); toggle.textContent = FP.t(c ? 'Já tenho conta' : 'Criar conta');
            page.classList.toggle('is-create', c);
            alt.hidden = c;
        }
        function setByCode(on) {
            if (creating) setMode(false);
            byCode = on; clear('email'); clear('pass'); clear('code');
            email.parentNode.hidden = pass.parentNode.hidden = on; code.parentNode.hidden = !on; toggle.hidden = on;
            alt.textContent = FP.t(on ? 'Entrar com e-mail' : 'Tenho um código');
            page.classList.toggle('is-code', on);
        }
        form.addEventListener('submit', function (e) {
            e.preventDefault();
            if (busy) return;
            if (byCode) { sendCode(); return; }
            var em = email.value.trim(), pw = pass.value, first = null;
            clear('email'); clear('pass'); clear('conf');
            if (!em) { bad('email', FP.t('Escreve o teu e-mail.')); first = email; } else if (!/^\S+@\S+\.\S+$/.test(em)) { bad('email', FP.t('Esse e-mail não parece certo.')); first = email; }
            if (!pw) { bad('pass', FP.t('Escreve a palavra-passe.')); first = first || pass; }
            if (creating && pw && pw.length < 8) { bad('pass', FP.t('Mínimo de 8 caracteres.')); first = first || pass; }
            if (creating && pw && conf.value !== pw) { bad('conf', FP.t('As palavras-passe não são iguais.')); first = first || conf; }
            if (first) { try { first.focus(); } catch (x) {} return; }
            setBusy(true);
            FP.api[creating ? 'register' : 'login'](em, pw).then(function () { setBusy(false); FP.store.start(); FP.router.go('#/'); }, function (ex) {
                setBusy(false); formErr.textContent = (ex && ex.message) || FP.t('Sem ligação. Tenta outra vez.'); formErr.hidden = false;
            });
        });
        function sendCode() {
            clear('code');
            var n = FP.api.cleanCode(code.value).length;
            if (n !== 12) { bad('code', FP.t(n ? 'O código tem 12 letras e números.' : 'Escreve o teu código.')); try { code.focus(); } catch (x) {} return; }
            setBusy(true);
            FP.api.codeLogin(code.value).then(function () { setBusy(false); FP.store.start(); FP.router.go('#/'); }, function (ex) {
                setBusy(false);
                if (ex && ex.api && ex.api.code === 13) { bad('code', ex.message); try { code.focus(); } catch (x) {} return; }
                formErr.textContent = (ex && ex.message) || FP.t('Sem ligação. Tenta outra vez.'); formErr.hidden = false;
            });
        }
        var alt = el('button', 'lg-alt', FP.t('Tenho um código')); alt.type = 'button'; alt.setAttribute('data-fp', 'login-code-mode');
        alt.addEventListener('click', function () { if (!busy) { setByCode(!byCode); if (byCode) try { code.focus(); } catch (x) {} } });
        var toggle = el('button', 'fp-intro-skip', FP.t('Criar conta')); toggle.type = 'button'; toggle.setAttribute('data-fp', 'login-toggle');
        toggle.addEventListener('click', function () { if (!busy) setMode(!creating); });
        var skip = el('button', 'fp-intro-skip', FP.t('Continuar sem conta')); skip.type = 'button';
        skip.addEventListener('click', function () { FP.router.go('#/'); });
        content.appendChild(form); content.appendChild(alt); content.appendChild(toggle); content.appendChild(skip);
        page.appendChild(head); page.appendChild(content);
        // sem foco automático: no telemóvel abria logo o teclado por cima do ecrã
        return { el: page };
    });
})(window);
