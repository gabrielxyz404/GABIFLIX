// Passar a conta do Stremio para o FramePlay. Dois ecrãs no estilo do de entrar:
//  #/migrar-stremio: sem sessão guardada, e-mail + palavra-passe do Stremio (só para ler; nunca se guarda);
//  #/migrar: «Passar a tua conta para o FramePlay»: e-mail da conta Stremio + palavra-passe nova (2 vezes, mínimo 8) → copia addons e biblioteca → entra.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    function page(sub) {
        var pg = el('main', 'fp-intro lg'), bg = el('div', 'lg-bg'); bg.setAttribute('aria-hidden', 'true'); pg.appendChild(bg);
        var head = el('div', 'fp-intro-head'), lb = el('div', 'fp-intro-logo-box'), wm = el('h1', 'fp-ini-wm fp-login-wm'); wm.setAttribute('aria-label', 'FramePlay'); wm.setAttribute('translate', 'no');
        wm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); wm.appendChild(el('span', 'fp-ini-wm-b', 'Play')); lb.appendChild(wm); head.appendChild(lb);
        head.appendChild(el('p', 'lg-line', sub));
        var content = el('div', 'fp-intro-content'), form = el('form', 'fp-intro-form'); form.setAttribute('novalidate', ''); content.appendChild(form);
        pg.appendChild(head); pg.appendChild(content);
        return { pg: pg, form: form, content: content };
    }
    function field(form, key, type, label, auto, val) {
        var wrap = el('div', 'lg-f'), id = 'mg-' + key, l = el('label', 'lg-l', label); l.setAttribute('for', id);
        var i = el('input', 'fp-intro-input'); i.type = type; i.id = id; i.name = key; i.autocomplete = auto; i.setAttribute('data-fp', 'mig-' + key);
        if (type === 'email') { i.autocapitalize = 'none'; i.spellcheck = false; i.setAttribute('inputmode', 'email'); }
        if (val) { i.value = val; }
        wrap.appendChild(l); wrap.appendChild(i); form.appendChild(wrap); return i;
    }
    function errBox(form) { var e = el('div', 'lg-err lg-err-form'); e.setAttribute('role', 'alert'); e.setAttribute('data-fp', 'mig-error'); e.hidden = true; form.appendChild(e); return e; }
    function button(form, text) { var b = el('button', 'fp-intro-btn'); b.type = 'submit'; b.setAttribute('data-fp', 'mig-submit'); var sp = el('span', 'lg-spin'); sp.setAttribute('aria-hidden', 'true'); b.appendChild(sp); var lb = el('span', 'fp-intro-btn-label', text); b.appendChild(lb); form.appendChild(b); return { b: b, lb: lb }; }
    function busy(b, inputs, on, txt, idle) { b.b.classList.toggle('is-busy', on); b.b.setAttribute('aria-busy', on ? 'true' : 'false'); b.lb.textContent = on ? txt : idle; inputs.forEach(function (i) { i.readOnly = on; }); }
    function link(content, text, fn, attr) { var s = el('button', 'fp-intro-skip', text); s.type = 'button'; if (attr) s.setAttribute('data-fp', attr); s.addEventListener('click', fn); content.appendChild(s); }

    FP.router.add('migrar-stremio', function () {
        var p = page('Entra com a tua conta do Stremio só para copiar os teus dados'), form = p.form;
        var em = field(form, 'email', 'email', 'E-mail do Stremio', 'username'), pw = field(form, 'pass', 'password', 'Palavra-passe do Stremio', 'current-password');
        var err = errBox(form), b = button(form, 'Continuar'), on = false;
        var note = el('p', 'lg-line', 'A palavra-passe do Stremio só é usada agora para ler a conta. Não fica guardada.'); note.style.cssText = 'font-size:13px;margin-top:10px'; form.appendChild(note);
        form.addEventListener('submit', function (e) {
            e.preventDefault(); if (on) return; err.hidden = true;
            var m = em.value.trim(); if (!m || !pw.value) { err.textContent = 'Escreve o e-mail e a palavra-passe do Stremio.'; err.hidden = false; return; }
            on = true; busy(b, [em, pw], true, 'A entrar…', 'Continuar');
            FP.api.stremioLogin(m, pw.value).then(function () { pw.value = ''; FP.router.go('#/migrar'); }, function (x) { on = false; busy(b, [em, pw], false, '', 'Continuar'); err.textContent = x.message; err.hidden = false; });
        });
        link(p.content, 'Voltar a entrar', function () { FP.api.skipMigration(); FP.router.go('#/login'); }, 'mig-back');
        return { el: p.pg, route: 'login' };
    });

    FP.router.add('migrar', function () {
        if (!FP.api.migrationReady()) { location.replace('#/login'); return { el: el('div') }; }
        var p = page('Passar a tua conta para o FramePlay'), form = p.form;
        var info = el('p', 'lg-line', 'Vamos copiar os teus addons, o Mais tarde, o Continuar a ver e o histórico. Escolhe uma palavra-passe nova para o FramePlay.'); info.style.cssText = 'font-size:14px;margin-bottom:6px'; form.appendChild(info);
        var em = field(form, 'email', 'email', 'E-mail da conta', 'username'); em.readOnly = true; em.setAttribute('data-fp', 'mig-email');
        var pw = field(form, 'pass', 'password', 'Palavra-passe nova (mínimo 8)', 'new-password'), pw2 = field(form, 'pass2', 'password', 'Repete a palavra-passe', 'new-password');
        var err = errBox(form), prog = el('div', 'lg-line'); prog.setAttribute('data-fp', 'mig-progress'); prog.setAttribute('role', 'status'); prog.style.cssText = 'font-size:14px;margin-top:8px'; form.appendChild(prog);
        var b = button(form, 'Passar a conta'), on = false;
        FP.api.stremioEmail().then(function (m) { em.value = m; }, function (x) { err.textContent = x.sxExpired ? 'A sessão do Stremio já não é válida. Usa «Entrar com outra conta».' : 'Não consegui ler a conta do Stremio. Verifica a ligação e tenta de novo.'; err.hidden = false; });
        form.addEventListener('submit', function (e) {
            e.preventDefault(); if (on) return; err.hidden = true;
            if (!em.value) { err.textContent = 'Ainda estou a ler a conta do Stremio. Espera um momento.'; err.hidden = false; return; }
            if (pw.value.length < 8) { err.textContent = 'A palavra-passe tem de ter pelo menos 8 caracteres.'; err.hidden = false; try { pw.focus(); } catch (x) {} return; }
            if (pw.value !== pw2.value) { err.textContent = 'As duas palavras-passe não são iguais.'; err.hidden = false; try { pw2.focus(); } catch (x) {} return; }
            on = true; busy(b, [pw, pw2], true, 'A passar…', 'Passar a conta'); prog.textContent = 'A começar…';
            FP.api.migrate(em.value, pw.value, function (t) { prog.textContent = t; }).then(function () {
                on = false; prog.textContent = 'Pronto.'; FP.store.lib = null; FP.store.addons = null; FP.store.start(); FP.router.go('#/');
            }, function (x) {
                on = false; busy(b, [pw, pw2], false, '', 'Tentar outra vez'); prog.textContent = '';
                err.textContent = x.api && x.api.code === 3 ? 'Esta conta não está autorizada no FramePlay.' : x.message; err.hidden = false;
            });
        });
        link(p.content, 'Entrar com outra conta', function () { FP.api.skipMigration(); FP.router.go('#/login'); }, 'mig-other');
        return { el: p.pg, route: 'login' };
    });
})(window);
