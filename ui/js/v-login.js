// Ecrã de entrada: igual ao da app atual (logótipo, e-mail, palavra-passe, "Iniciar sessão" e "Agora não"). A sessão fica guardada; os erros vêm num aviso, como hoje.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    FP.router.add('login', function () {
        var page = el('main', 'fp-intro');
        var head = el('div', 'fp-intro-head'), lb = el('div', 'fp-intro-logo-box');
        var logo = el('img', 'fp-intro-logo'); logo.src = '../images/logo.png'; logo.alt = ''; lb.appendChild(logo); head.appendChild(lb);
        var content = el('div', 'fp-intro-content'), form = el('form', 'fp-intro-form'); form.setAttribute('novalidate', '');
        function input(type, ph, auto) {
            var i = el('input', 'fp-intro-input'); i.type = type; i.placeholder = ph; i.autocomplete = auto; i.setAttribute('aria-label', ph);
            if (type === 'email') { i.autocapitalize = 'none'; i.spellcheck = false; i.setAttribute('inputmode', 'email'); }
            form.appendChild(i); return i;
        }
        var email = input('email', 'E-mail', 'username'), pass = input('password', 'Palavra-passe', 'current-password');
        var btn = el('button', 'fp-intro-btn'); btn.type = 'submit'; btn.appendChild(el('span', 'fp-intro-btn-label', 'Iniciar sessão'));
        form.appendChild(btn);
        var busy = false;
        form.addEventListener('submit', function (e) {
            e.preventDefault();
            if (busy) return;
            var em = email.value.trim(), pw = pass.value;
            if (!em || !pw) { FP.toast('error', 'UserAuthenticated', 'Invalid email or password'); return; }
            busy = true;
            FP.api.login(em, pw).then(function () { busy = false; FP.store.start(); FP.router.go('#/'); }, function (ex) {
                busy = false; FP.toast('error', 'UserAuthenticated', ex.message);   // igual à app atual: o título é o nome do evento
            });
        });
        var skip = el('button', 'fp-intro-skip', 'Agora não'); skip.type = 'button';
        skip.addEventListener('click', function () { FP.router.go('#/'); });
        content.appendChild(form); content.appendChild(skip);
        page.appendChild(head); page.appendChild(content);
        return { el: page, shown: function () { try { email.focus({ preventScroll: true }); } catch (e) {} } };
    });
})(window);
