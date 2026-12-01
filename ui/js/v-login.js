// Ecrã de entrada: e-mail + palavra-passe. A sessão fica guardada.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    FP.router.add('login', function () {
        var page = el('main', 'fp-login');
        var logo = el('img', 'fp-login-logo'); logo.src = '../images/icon_196x196.png'; logo.alt = ''; logo.width = 84; logo.height = 84;
        var form = el('form', 'fp-login-form');
        form.setAttribute('novalidate', '');
        form.appendChild(el('h1', 'fp-login-title', 'FramePlay'));
        form.appendChild(el('p', 'fp-login-sub', 'Entra com a tua conta para ver os teus filmes e séries.'));
        function field(type, name, label, auto) {
            var l = el('label', 'fp-field'); l.appendChild(el('span', null, label));
            var i = el('input'); i.type = type; i.name = name; i.autocomplete = auto; i.required = true; i.setAttribute('aria-label', label);
            if (type === 'email') { i.autocapitalize = 'none'; i.spellcheck = false; i.setAttribute('inputmode', 'email'); }
            l.appendChild(i); form.appendChild(l); return i;
        }
        var email = field('email', 'email', 'E-mail', 'username'), pass = field('password', 'password', 'Palavra-passe', 'current-password');
        var err = el('p', 'fp-login-err'); err.setAttribute('role', 'alert'); err.hidden = true;
        var btn = el('button', 'fp-btn fp-btn-main fp-login-btn', 'Entrar'); btn.type = 'submit';
        form.appendChild(err); form.appendChild(btn);
        form.addEventListener('submit', function (e) {
            e.preventDefault();
            var em = email.value.trim(), pw = pass.value;
            if (!em || !pw) { err.textContent = 'Indica o e-mail e a palavra-passe.'; err.hidden = false; return; }
            btn.disabled = true; btn.textContent = 'A entrar…'; err.hidden = true;
            FP.api.login(em, pw).then(function () { FP.store.start(); FP.router.go('#/'); }, function (ex) {
                err.textContent = ex.message; err.hidden = false; btn.disabled = false; btn.textContent = 'Entrar';
            });
        });
        var box = el('div', 'fp-login-box'); box.appendChild(logo); box.appendChild(form); page.appendChild(box);
        return { el: page, shown: function () { try { email.focus({ preventScroll: true }); } catch (e) {} } };
    });
})(window);
