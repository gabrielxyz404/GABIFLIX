// Aviso de versão nova dentro das apps (Android, Mac e Windows): folha no telemóvel, janela no tablet e no computador.
// A página só mostra: quem procura, transfere, confere e instala é a app, com o que ela própria leu da publicação oficial (a página nunca lhe passa endereços).
// Só existe nas apps que têm N.updateCheck; nas antigas e no browser não faz nada (e nas antigas fica o diálogo nativo).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = document;
    var N = w.FramePlayNative || w.GabiFlixNative;
    if (!N || typeof N.updateCheck !== 'function') return;

    var EVERY = 30 * 60 * 1000, RESUME = 60 * 1000, IDLE = 1500, DAY = 24 * 60 * 60 * 1000, LATER = 'fp.upd.later', MANUAL = 'fp.upd.manual';
    var info = null, mode = 'offer', progress = null, box = null, aside = false, asked = 0, lastCheck = 0, lastInput = Date.now(), playerAt = 0, before = null;
    var manual = false;
    try { manual = sessionStorage.getItem(MANUAL) === '1'; sessionStorage.removeItem(MANUAL); } catch (e) {}

    // textos cuja tradução não é a da mesma palavra noutro sítio da app («Atualizar» do menu, «Mais tarde» da biblioteca)
    function tx(pt, key) { return FP.lang() === 'pt' ? pt : FP.t(key); }

    function check() {
        lastCheck = Date.now();
        try { N.updateCheck(FP.lang()); } catch (e) {}
    }

    // No Mac e no Windows o leitor é outra janela: a app avisa que está aberto de 10 em 10 s (ui/js/emuso.js)
    var player = w.gfPlayerState;
    w.gfPlayerState = function (open, name, desc) {
        playerAt = open ? Date.now() : 0;
        if (player) player(open, name, desc);
    };
    function watching() { return (playerAt && Date.now() - playerAt < 25000) || (FP.trailer && FP.trailer.isOpen()); }

    function busy() {
        var a = doc.activeElement;
        if (a && /^(INPUT|TEXTAREA|SELECT)$/.test(a.tagName)) return true;
        var open = doc.querySelectorAll('.fp-sheet, .fp-tr, .fp-sur, .fp-menu, .fp-updating, [role="dialog"], [aria-modal="true"]');
        for (var i = 0; i < open.length; i++) if ((!box || !box.contains(open[i])) && open[i].getClientRects().length) return true;
        return false;
    }
    function atHome() { var p = location.hash.replace(/^#/, '').split('?')[0]; return p === '' || p === '/'; }
    function postponed() {
        var l = FP.ls.getJSON(LATER, null);
        return !!(l && l.build === info.build && l.until > Date.now() && l.until <= Date.now() + DAY);
    }
    function tick() {
        if (box || !info || doc.visibilityState === 'hidden' || Date.now() - lastInput < IDLE) return;
        if (!FP.api.signedIn() || !FP.profiles.id() || watching() || busy()) return;
        if (mode === 'progress') { if (!aside) show(); return; }
        if (!manual && (!atHome() || (mode === 'offer' && (postponed() || asked === info.build)))) return;
        show();
    }

    function button(cls, fp, label, fn) {
        var b = el('button', 'fp-av-btn' + (cls ? ' ' + cls : ''), label); b.type = 'button'; b.setAttribute('data-fp', fp); b.addEventListener('click', fn); return b;
    }
    function mb(n) { return Math.round(n / 1048576); }

    function close() {
        if (!box) return;
        box.remove(); box = null;
        doc.removeEventListener('keydown', onKey, true);
        if (before && before.isConnected && before.focus) before.focus({ preventScroll: true });
    }
    // «Mais tarde» cala só esta versão, um dia
    function later() {
        if (info) FP.ls.setJSON(LATER, { build: info.build, until: Date.now() + DAY });
        manual = false; mode = 'offer'; close();
    }
    function background() { aside = true; close(); }
    function start() {
        mode = 'progress'; aside = false; manual = false;
        progress = { done: 0, total: info.size || 0 };
        render();
        try { N.updateStart(); } catch (e) { fail(); }
    }
    function fail() { mode = 'error'; aside = false; if (box) render(); }

    function onKey(e) {
        if (e.key === 'Escape') {
            e.preventDefault(); e.stopPropagation();
            if (mode === 'progress') background(); else later();
        } else if (e.key === 'Tab') {
            box.classList.add('is-keys');   // o contorno de foco só para quem anda pelo teclado
            var f = box.querySelectorAll('button'), first = f[0], last = f[f.length - 1];
            if (!box.contains(doc.activeElement) || doc.activeElement === (e.shiftKey ? first : last)) { e.preventDefault(); (e.shiftKey ? last : first).focus(); }
        }
    }

    function bar() {
        var wrap = el('div', 'fp-av-prog'), track = el('div', 'fp-av-bar'), fill = el('i'), nums = el('div', 'fp-av-nums'), a = el('span'), b = el('span');
        track.setAttribute('role', 'progressbar'); track.setAttribute('aria-valuemin', '0'); track.setAttribute('aria-valuemax', '100'); track.setAttribute('aria-label', FP.t('A transferir'));
        track.appendChild(fill); nums.appendChild(a); nums.appendChild(b); wrap.appendChild(track); wrap.appendChild(nums);
        return wrap;
    }
    function paint() {
        if (!box || !progress) return;
        var track = box.querySelector('.fp-av-bar'); if (!track) return;
        var t = progress.total, pct = t > 0 ? Math.max(0, Math.min(100, Math.floor(progress.done * 100 / t))) : 0, nums = box.querySelectorAll('.fp-av-nums span');
        track.firstChild.style.width = pct + '%'; track.setAttribute('aria-valuenow', String(pct));
        nums[0].textContent = t > 0 ? FP.t('{a} de {b} MB', { a: mb(progress.done), b: mb(t) }) : '';
        nums[1].textContent = t > 0 ? pct + '%' : '';
    }

    function render() {
        var body = box.querySelector('.fp-av-body');
        body.replaceChildren();
        var title = el('h2', null, mode === 'progress' ? FP.t('A transferir') : FP.t('Nova versão')); title.id = 'fp-av-title'; body.appendChild(title);
        if (info.size > 0 && mode === 'offer') body.appendChild(el('p', 'fp-av-sub', mb(info.size) + ' MB'));
        if (mode === 'error') { var p = el('p', 'fp-av-sub', FP.t('Não foi possível transferir a atualização.')); p.setAttribute('role', 'alert'); body.appendChild(p); }
        var notes = (info.notes || []).slice(0, 4);
        if (notes.length && mode !== 'error') {
            var ul = el('ul', 'fp-av-list');
            notes.forEach(function (n) { ul.appendChild(el('li', null, String(n))); });
            body.appendChild(ul);
        }
        var row = el('div', 'fp-av-btns');
        if (mode === 'progress') {
            body.appendChild(bar());
            row.appendChild(button('is-sec', 'aviso-fundo', FP.t('Continuar em segundo plano'), background));
        } else {
            row.appendChild(button('is-quiet', 'aviso-depois', tx('Mais tarde', 'aviso.depois'), later));
            row.appendChild(button('', 'aviso-atualizar', mode === 'error' ? FP.t('Tentar de novo') : tx('Atualizar', 'aviso.atualizar'), start));
        }
        body.appendChild(row);
        paint();
        var main = row.lastChild; main.focus({ preventScroll: true });
    }

    function show() {
        before = doc.activeElement;
        box = el('div', 'fp-av'); box.setAttribute('data-fp', 'aviso');
        var sheet = el('div', 'fp-av-sheet'); sheet.setAttribute('role', 'dialog'); sheet.setAttribute('aria-modal', 'true'); sheet.setAttribute('aria-labelledby', 'fp-av-title');
        var grab = el('div', 'fp-av-grab'), crop = el('div', 'fp-av-crop'); grab.setAttribute('aria-hidden', 'true'); crop.setAttribute('aria-hidden', 'true');
        sheet.appendChild(grab); sheet.appendChild(crop); sheet.appendChild(el('div', 'fp-av-body')); box.appendChild(sheet);
        doc.body.appendChild(box);
        doc.addEventListener('keydown', onKey, true);
        render();
    }

    // o que a app diz: offer, none, nocheck (não deu para procurar), progress, installing, error
    w.gfUpdate = function (m) {
        if (!m) return;
        if (m.state === 'offer') {
            if (mode === 'progress') return;
            if (info && info.build !== m.build) { mode = 'offer'; close(); }
            info = m;
            tick();
        } else if (m.state === 'none' || m.state === 'nocheck') {
            if (m.state === 'none' && mode !== 'progress') { info = null; mode = 'offer'; close(); }
            if (manual && !info) {
                manual = false;
                if (m.state === 'none') FP.toast('success', FP.t('O FramePlay já está na versão mais recente.'));
                else FP.toast('error', FP.t('Sem acesso às versões agora. Tente mais tarde.'));
            }
        } else if (m.state === 'progress') {
            if (!info) info = { build: m.build, size: m.total, notes: [] };
            if (mode !== 'progress') { mode = 'progress'; if (box) render(); }
            progress = { done: m.done, total: m.total };
            paint();
        } else if (m.state === 'installing') {
            // o instalador é do sistema: se a pessoa o cancelar, o aviso só volta quando a app abrir outra vez
            if (info) asked = info.build;
            mode = 'offer'; aside = false; close();
        } else if (m.state === 'error') {
            if (info) fail();
        }
    };

    ['pointerdown', 'touchstart', 'keydown', 'wheel', 'scroll'].forEach(function (t) {
        w.addEventListener(t, function () { lastInput = Date.now(); }, { capture: true, passive: true });
    });
    function back() { if (doc.visibilityState !== 'hidden' && Date.now() - lastCheck >= RESUME) check(); }
    doc.addEventListener('visibilitychange', back);
    w.addEventListener('focus', back);
    FP.on('signedout', close);
    setInterval(function () {
        if (doc.visibilityState !== 'hidden' && Date.now() - lastCheck >= EVERY) check();
        tick();
    }, 500);
    check();
})(window);
