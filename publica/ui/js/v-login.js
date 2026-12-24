// Entrada da edição pública: só um código de convite, sem e-mail nem palavra-passe. Sem servidor de contas, publica.js mostra «ainda não estão abertas» em vez deste ecrã.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    function limpo(v) { return String(v || '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 12); }
    FP.router.add('login', function () {
        var page = el('main', 'fp-pub-empty fp-en'); page.setAttribute('data-fp', 'pub-entrar');
        page.appendChild(el('h1', 'fp-pub-empty-t', FP.t('Entrar com código')));
        var ajuda = el('p', 'fp-pub-empty-s', FP.t('Escreve ou cola o código que te deram.')); ajuda.id = 'fp-en-ajuda'; page.appendChild(ajuda);
        var f = el('form', 'fp-en-form'), c = el('input', 'fp-en-campo'), erro = el('p', 'fp-en-erro'), b = el('button', 'fp-pub-btn', FP.t('Entrar'));
        c.type = 'text'; c.placeholder = 'XXXX-XXXX-XXXX'; c.autocomplete = 'off'; c.spellcheck = false; c.setAttribute('autocapitalize', 'characters');
        c.setAttribute('aria-label', FP.t('Código')); c.setAttribute('aria-describedby', 'fp-en-ajuda'); c.setAttribute('data-fp', 'login-code');
        c.addEventListener('input', function () { c.value = (limpo(c.value).match(/.{1,4}/g) || []).join('-'); erro.textContent = ''; });
        erro.setAttribute('role', 'alert'); b.type = 'submit';
        f.appendChild(c); f.appendChild(erro); f.appendChild(b); page.appendChild(f);
        var ocupado = false;
        f.addEventListener('submit', function (e) {
            e.preventDefault();
            if (ocupado) return;
            if (limpo(c.value).length !== 12) { erro.textContent = FP.t('O código tem 12 letras e números.'); c.focus(); return; }
            if (!FP.api.codeLogin) { erro.textContent = FP.t('As contas ainda não estão abertas'); return; }
            ocupado = true; b.disabled = true; b.textContent = FP.t('A entrar…');
            FP.api.codeLogin(c.value).then(function () { FP.store.start(); FP.router.go('#/'); }, function (ex) {
                ocupado = false; b.disabled = false; b.textContent = FP.t('Entrar');
                erro.textContent = (ex && ex.message) || FP.t('Sem ligação. Tenta outra vez.');
            });
        });
        var sem = el('button', 'fp-en-sem', FP.t('Continuar sem conta')); sem.type = 'button'; sem.addEventListener('click', function () { FP.router.go('#/'); }); page.appendChild(sem);
        return { el: page };
    });
})(window);
