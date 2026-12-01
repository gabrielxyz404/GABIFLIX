// Definições (desenho próprio do FramePlay). Cada opção lê e grava o mesmo sítio que a app atual: profile.settings no localStorage (stremio-core).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    // ---------- armazenamento (o mesmo objeto que o stremio-core usa) ----------
    var DEFAULTS = { interfaceLanguage: 'pt-PT', interfaceScale: 100, hideSpoilers: false, gamepadSupport: false, playerType: null, bingeWatching: true, playInBackground: true,
        nextVideoNotificationDuration: 35000, audioLanguage: 'eng', subtitlesLanguage: 'por', subtitlesSize: 100, subtitlesTextColor: '#FFFFFFFF', subtitlesBackgroundColor: '#00000000',
        subtitlesOutlineColor: '#000000', assSubtitlesStyling: false, seekTimeDuration: 10000, seekShortTimeDuration: 3000, surroundSound: false };
    function readProfile() { return FP.ls.getJSON('profile', null); }
    FP.settings = {
        get: function (k) { var p = readProfile(), s = p && p.settings; return s && s[k] !== undefined ? s[k] : DEFAULTS[k]; },
        set: function (k, v) {
            var p = readProfile(); if (!p) p = { settings: {} }; if (!p.settings) p.settings = {};
            p.settings[k] = v; FP.ls.setJSON('profile', p); FP.emit && FP.emit('settings', k);
        }
    };

    // ---------- listas de opções ----------
    var LANGS = [['', 'Nenhum'], ['por', 'Português'], ['eng', 'English'], ['spa', 'Español'], ['fra', 'Français'], ['deu', 'Deutsch'], ['ita', 'Italiano'], ['nld', 'Nederlands'], ['rus', 'Русский'], ['jpn', '日本語']];
    function secs(list) { return list.map(function (s) { return [s * 1000, s + ' segundos']; }); }
    var COLORS = { text: ['#FFFFFFFF', '#FFFF00FF', '#00FF00FF', '#00FFFFFF', '#FF6B6BFF'], bg: ['#00000000', '#000000FF', '#00000099', '#FFFFFFFF'], outline: ['#000000', '#FFFFFF', '#FF0000', '#0000FF'] };

    var SECTIONS = [
        { id: 'conta', title: 'Conta', blocks: [{ type: 'account' }] },
        { id: 'interface', title: 'Interface', blocks: [{ title: 'Aspeto', rows: [
            { k: 'interfaceLanguage', label: 'Idioma', t: 'select', opts: [['pt-BR', 'Português Brazil'], ['en-US', 'English'], ['pt-PT', 'Português']] },
            { k: 'interfaceScale', label: 'Zoom da interface', t: 'seg', opts: [[75, '75%'], [100, '100%'], [125, '125%'], [150, '150%'], [175, '175%']] },
            { k: 'hideSpoilers', label: 'Desfocar a imagem de episódios não vistos', t: 'toggle' },
            { k: 'gamepadSupport', label: 'Ativar suporte para comandos de jogo', t: 'toggle' }] }] },
        { id: 'leitor', title: 'Leitor', blocks: [
            { title: 'Legendas', rows: [
                { k: 'subtitlesLanguage', label: 'Idioma predefinido das legendas', t: 'select', opts: LANGS, nullAs: '' },
                { k: 'subtitlesSize', label: 'Tamanho predefinido das legendas', t: 'select', opts: [[50, '50%'], [75, '75%'], [100, '100%'], [125, '125%'], [150, '150%'], [175, '175%'], [200, '200%'], [250, '250%']] },
                { k: 'subtitlesTextColor', label: 'Cor das legendas', t: 'color', opts: COLORS.text },
                { k: 'subtitlesBackgroundColor', label: 'Cor de fundo das legendas', t: 'color', opts: COLORS.bg },
                { k: 'subtitlesOutlineColor', label: 'Cor de contorno das legendas', t: 'color', opts: COLORS.outline },
                { k: 'assSubtitlesStyling', label: 'Legendas ASS', t: 'toggle' }] },
            { title: 'Áudio', rows: [
                { k: 'audioLanguage', label: 'Faixa de áudio predefinida', t: 'select', opts: LANGS.slice(1) },
                { k: 'surroundSound', label: 'Som surround', t: 'toggle' }] },
            { title: 'Controlos', rows: [
                { k: 'seekTimeDuration', label: 'As teclas de seta avançam/retrocedem no tempo', t: 'select', opts: secs([3, 5, 10, 15, 20, 30]) },
                { k: 'seekShortTimeDuration', label: 'As teclas de seta avançam/retrocedem no tempo quando a tecla Shift é premida', t: 'select', opts: secs([1, 2, 3, 5, 10]) },
                { k: 'playInBackground', label: 'Reproduzir em segundo plano', t: 'toggle' }] },
            { title: 'Reprodução automática', rows: [
                { k: 'bingeWatching', label: 'Reproduzir o próximo episódio automaticamente', t: 'toggle' },
                { k: 'nextVideoNotificationDuration', label: 'Duração do pop-up do próximo vídeo', t: 'select', opts: secs([0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60]) }] },
            { title: 'Avançadas', rows: [
                { k: 'playerType', label: 'Reproduzir num leitor externo', t: 'select', opts: [['', 'Desativado']], nullAs: '' }] }] },
        { id: 'atalhos', title: 'Atalhos', blocks: [{ type: 'keys' }] }
    ];
    var KEYS = [['Geral', [['Zoom da interface', '⌘ +  ⌘ -  ⌘ 0'], ['Navegar entre menus', '1 – 6'], ['Ir para a pesquisa', '0'], ['Navegar no histórico', 'Retrocesso'], ['Ecrã inteiro', 'F'], ['Mostrar atalhos', 'Ctrl /']]],
        ['Leitor', [['Reproduzir / pausa', 'Espaço'], ['Avançar / retroceder', '→  ←'], ['Volume', '↑  ↓'], ['Som', 'M'], ['Tamanho das legendas', '-  ='], ['Atraso das legendas', 'G  H'], ['Velocidade', '[  ]'], ['Escala do vídeo', 'V'], ['Legendas', 'C']]]];

    // ---------- controlos ----------
    function toggle(row) {
        var b = el('button', 'fp-set-toggle'); b.type = 'button'; b.setAttribute('role', 'switch'); b.setAttribute('data-fp', 'set-' + row.k);
        function paint() { var on = !!FP.settings.get(row.k); b.setAttribute('aria-checked', on ? 'true' : 'false'); b.classList.toggle('is-on', on); }
        b.appendChild(el('span', 'fp-set-knob')); paint();
        b.addEventListener('click', function () { FP.settings.set(row.k, !FP.settings.get(row.k)); paint(); });
        return b;
    }
    function select(row) {
        var wrap = el('div', 'fp-set-select'), s = el('select'); s.setAttribute('data-fp', 'set-' + row.k); s.setAttribute('aria-label', row.label);
        var cur = FP.settings.get(row.k); if (cur == null) cur = row.nullAs != null ? row.nullAs : '';
        var has = false; row.opts.forEach(function (o) { var op = el('option', '', o[1]); op.value = String(o[0]); if (String(o[0]) === String(cur)) has = true; s.appendChild(op); });
        if (!has) { var ex = el('option', '', String(cur)); ex.value = String(cur); s.appendChild(ex); }
        s.value = String(cur);
        s.addEventListener('change', function () {
            var o = row.opts.filter(function (x) { return String(x[0]) === s.value; })[0], v = o ? o[0] : s.value;
            if (v === '' && row.nullAs != null) v = null;
            FP.settings.set(row.k, v);
        });
        wrap.appendChild(s); wrap.appendChild(FP.line('go', 16)); return wrap;
    }
    function seg(row) {
        var g = el('div', 'fp-set-seg'); g.setAttribute('role', 'radiogroup'); g.setAttribute('data-fp', 'set-' + row.k);
        function paint() { var cur = FP.settings.get(row.k); [].forEach.call(g.children, function (c) { var on = String(c.dataset.v) === String(cur); c.classList.toggle('is-on', on); c.setAttribute('aria-checked', on ? 'true' : 'false'); }); }
        row.opts.forEach(function (o) { var b = el('button', 'fp-set-seg-b', o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.addEventListener('click', function () { FP.settings.set(row.k, o[0]); paint(); }); g.appendChild(b); });
        paint(); return g;
    }
    function css(c) { return c.length === 9 ? 'rgba(' + parseInt(c.slice(1, 3), 16) + ',' + parseInt(c.slice(3, 5), 16) + ',' + parseInt(c.slice(5, 7), 16) + ',' + (parseInt(c.slice(7, 9), 16) / 255).toFixed(2) + ')' : c; }
    function color(row) {
        var g = el('div', 'fp-set-colors'); g.setAttribute('data-fp', 'set-' + row.k);
        function paint() { var cur = String(FP.settings.get(row.k)).toUpperCase(); [].forEach.call(g.children, function (c) { var on = c.dataset.v === cur; c.classList.toggle('is-on', on); c.setAttribute('aria-checked', on ? 'true' : 'false'); }); }
        row.opts.forEach(function (c) { var b = el('button', 'fp-set-sw'); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = c; b.setAttribute('aria-label', c); b.appendChild(el('i')).style.background = css(c); b.addEventListener('click', function () { FP.settings.set(row.k, c); paint(); }); g.appendChild(b); });
        paint(); return g;
    }

    function account() {
        var c = el('div', 'fp-set-account'), av = el('div', 'fp-menu-avatar'), d = el('div', 'fp-set-acc-d'), si = FP.api.signedIn();
        av.classList.toggle('is-anon', !si);
        d.appendChild(el('div', 'fp-menu-mail', si ? (FP.api.email() || 'Conta') : 'Utilizador anónimo'));
        var out = el('button', 'fp-menu-logout'); out.type = 'button'; out.setAttribute('data-fp', 'set-logout'); out.appendChild(FP.line('logout')); out.appendChild(document.createTextNode(si ? 'Terminar sessão' : 'Iniciar sessão'));
        out.addEventListener('click', function () { if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        d.appendChild(out); c.appendChild(av); c.appendChild(d); return c;
    }
    function keys() {
        var f = document.createDocumentFragment();
        KEYS.forEach(function (g) {
            var card = el('div', 'fp-set-card'); card.appendChild(el('h3', 'fp-set-h3', g[0]));
            g[1].forEach(function (r) { var row = el('div', 'fp-set-row fp-set-keyrow'); row.appendChild(el('span', 'fp-set-label', r[0])); row.appendChild(el('kbd', 'fp-set-kbd', r[1])); card.appendChild(row); });
            f.appendChild(card);
        });
        return f;
    }
    function row(r) {
        var d = el('div', 'fp-set-row'); d.appendChild(el('label', 'fp-set-label', r.label));
        var ctl = r.t === 'toggle' ? toggle(r) : r.t === 'select' ? select(r) : r.t === 'seg' ? seg(r) : color(r);
        d.classList.add('is-' + r.t); d.appendChild(ctl); return d;
    }

    // ---------- variantes de desenho (?menu=a|b) ----------
    var META = {
        interfaceLanguage: ['globe', 'Idioma dos menus e dos textos da aplicação.'], interfaceScale: ['zoom', 'Aumenta ou diminui tudo o que vês no ecrã.'],
        hideSpoilers: ['eye', 'Esconde as imagens dos episódios que ainda não viste.'], gamepadSupport: ['gamepad', 'Navega pela aplicação com um comando de jogo.'],
        subtitlesLanguage: ['subs', 'Idioma escolhido por defeito quando há legendas.'], subtitlesSize: ['size', 'Tamanho do texto das legendas.'],
        subtitlesTextColor: ['palette', 'Cor do texto das legendas.'], subtitlesBackgroundColor: ['layers', 'Fundo atrás do texto das legendas.'],
        subtitlesOutlineColor: ['outline', 'Contorno à volta das letras.'], assSubtitlesStyling: ['film', 'Usa o estilo original das legendas ASS.'],
        audioLanguage: ['audio', 'Faixa de áudio escolhida por defeito.'], surroundSound: ['waves', 'Mantém o som surround quando o vídeo o tem.'],
        seekTimeDuration: ['seek', 'Salto das setas ← e →.'], seekShortTimeDuration: ['seekshort', 'Salto das setas quando carregas em Shift.'],
        playInBackground: ['bg', 'Continua a reproduzir com a app em segundo plano.'], bingeWatching: ['next', 'Passa ao episódio seguinte sozinho.'],
        nextVideoNotificationDuration: ['timer', 'Quanto tempo o aviso do próximo vídeo fica no ecrã.'], playerType: ['external', 'Abre os vídeos noutra aplicação.']
    };
    function ctl(r) { return r.t === 'toggle' ? toggle(r) : r.t === 'select' ? select(r) : r.t === 'seg' ? seg(r) : color(r); }
    function accountActions(cls) {
        var f = document.createDocumentFragment();
        [['Exportar dados', 'Recebe uma cópia dos dados da tua conta.', 'external'], ['Subscrever calendário', 'Os próximos episódios no teu calendário.', 'timer']].forEach(function (a) {
            var c = el('button', cls); c.type = 'button'; var ic = el('span', 'fp-sa-ic'); ic.appendChild(FP.line(a[2])); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', a[0])); c.appendChild(el('span', 'fp-sa-d', a[1])); f.appendChild(c);
        });
        return f;
    }

    // A: separadores em pílulas + cartões grandes
    function buildA() {
        var page = el('div', 'fp-set fp-sa'), tabs = el('div', 'fp-sa-tabs'), body = el('div', 'fp-sa-body'), cur = null;
        tabs.setAttribute('role', 'tablist');
        function show(id) {
            cur = id; [].forEach.call(tabs.children, function (t) { var on = t.dataset.id === id; t.classList.toggle('is-on', on); t.setAttribute('aria-selected', on ? 'true' : 'false'); });
            body.replaceChildren();
            var sec = SECTIONS.filter(function (x) { return x.id === id; })[0];
            sec.blocks.forEach(function (b) {
                if (b.type === 'account') {
                    var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card fp-sa-wide'); c.appendChild(account()); g.appendChild(c); g.appendChild(accountActions('fp-sa-card fp-sa-act')); body.appendChild(g);
                } else if (b.type === 'keys') {
                    var g2 = el('div', 'fp-sa-grid'); KEYS.forEach(function (k) { var c = el('div', 'fp-sa-card'); c.appendChild(el('h3', 'fp-set-h3', k[0])); k[1].forEach(function (r) { var rw = el('div', 'fp-set-row fp-set-keyrow'); rw.appendChild(el('span', 'fp-set-label', r[0])); rw.appendChild(el('kbd', 'fp-set-kbd', r[1])); c.appendChild(rw); }); g2.appendChild(c); }); body.appendChild(g2);
                } else {
                    body.appendChild(el('h3', 'fp-sa-h3', b.title));
                    var grid = el('div', 'fp-sa-grid');
                    b.rows.forEach(function (r) {
                        var m = META[r.k] || ['settings', ''], c = el('div', 'fp-sa-card' + (r.t === 'toggle' ? ' is-toggle' : '')), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'); ic.appendChild(FP.line(m[0])); top.appendChild(ic);
                        if (r.t === 'toggle') top.appendChild(toggle(r)); c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', r.label)); c.appendChild(el('div', 'fp-sa-d', m[1]));
                        if (r.t !== 'toggle') { var cw = el('div', 'fp-sa-ctl'); cw.appendChild(ctl(r)); c.appendChild(cw); }
                        grid.appendChild(c);
                    });
                    body.appendChild(grid);
                }
            });
        }
        SECTIONS.forEach(function (s) { var t = el('button', 'fp-sa-tab', s.title); t.type = 'button'; t.setAttribute('role', 'tab'); t.dataset.id = s.id; t.setAttribute('data-fp', 'tab-' + s.id); t.addEventListener('click', function () { show(s.id); }); tabs.appendChild(t); });
        page.appendChild(tabs); page.appendChild(body); show((/[?&]sec=(\w+)/.exec(location.hash + location.search) || [])[1] || 'conta');
        return { el: page, destroy: function () {} };
    }

    // B: largura toda, títulos grandes e pré-visualização das legendas
    function buildB() {
        var page = el('div', 'fp-set fp-sb'), off = FP.on('settings', paint), prev, cap;
        function outline(c) { return [[-1, -1], [1, -1], [-1, 1], [1, 1], [0, 2], [0, -2]].map(function (d) { return d[0] + 'px ' + d[1] + 'px 0 ' + css(c); }).join(','); }
        function paint() {
            if (!cap) return;
            var sz = Number(FP.settings.get('subtitlesSize')) || 100, bg = FP.settings.get('subtitlesBackgroundColor');
            cap.style.color = css(String(FP.settings.get('subtitlesTextColor'))); cap.style.background = css(String(bg)); cap.style.fontSize = (1.05 * sz / 100) + 'rem'; cap.style.textShadow = outline(String(FP.settings.get('subtitlesOutlineColor')));
        }
        SECTIONS.forEach(function (s) {
            var sec = el('section', 'fp-sb-sec'); sec.appendChild(el('h2', 'fp-sb-h2', s.title));
            s.blocks.forEach(function (b) {
                if (b.type === 'account') { var c = el('div', 'fp-sb-group'); c.appendChild(account()); c.appendChild(accountActions('fp-sb-row fp-sb-act')); sec.appendChild(c); }
                else if (b.type === 'keys') KEYS.forEach(function (k) { var g = el('div', 'fp-sb-group'); g.appendChild(el('h3', 'fp-sb-h3', k[0])); k[1].forEach(function (r) { var rw = el('div', 'fp-sb-row'); rw.appendChild(el('span', 'fp-sb-t', r[0])); rw.appendChild(el('kbd', 'fp-set-kbd', r[1])); g.appendChild(rw); }); sec.appendChild(g); });
                else {
                    var g3 = el('div', 'fp-sb-group'); g3.appendChild(el('h3', 'fp-sb-h3', b.title));
                    if (b.title === 'Legendas') { prev = el('div', 'fp-sb-prev'); cap = el('span', 'fp-sb-cap', 'Esta é uma legenda de exemplo'); prev.appendChild(cap); g3.appendChild(prev); }
                    b.rows.forEach(function (r) {
                        var rw = el('div', 'fp-sb-row is-' + r.t), tx = el('div', 'fp-sb-tx'); tx.appendChild(el('span', 'fp-sb-t', r.label)); tx.appendChild(el('span', 'fp-sb-d', (META[r.k] || [])[1] || ''));
                        rw.appendChild(tx); rw.appendChild(ctl(r)); g3.appendChild(rw);
                    });
                    sec.appendChild(g3);
                }
            });
            page.appendChild(sec);
        });
        paint();
        return { el: page, destroy: function () { off(); } };
    }

    FP.router.add('settings', function () {
        if (FP.VAR === 'a') return buildA();
        if (FP.VAR === 'b') return buildB();
        var page = el('div', 'fp-set'), nav = el('nav', 'fp-set-nav'), body = el('div', 'fp-set-body');
        nav.setAttribute('aria-label', 'Secções das definições');
        var links = {};
        SECTIONS.forEach(function (s) {
            var a = el('a', 'fp-set-navlink', s.title); a.href = '#/settings'; a.setAttribute('data-fp', 'nav-' + s.id);
            a.addEventListener('click', function (e) { e.preventDefault(); var t = document.getElementById('fp-set-' + s.id); if (t) w.scrollTo({ top: t.getBoundingClientRect().top + w.scrollY - 100, behavior: 'smooth' }); });
            nav.appendChild(a); links[s.id] = a;
            var sec = el('section', 'fp-set-sec'); sec.id = 'fp-set-' + s.id; sec.appendChild(el('h2', 'fp-set-h2', s.title));
            s.blocks.forEach(function (b) {
                if (b.type === 'account') { var c = el('div', 'fp-set-card'); c.appendChild(account()); sec.appendChild(c); }
                else if (b.type === 'keys') sec.appendChild(keys());
                else { var card = el('div', 'fp-set-card'); card.appendChild(el('h3', 'fp-set-h3', b.title)); b.rows.forEach(function (r) { card.appendChild(row(r)); }); sec.appendChild(card); }
            });
            body.appendChild(sec);
        });
        links.conta.classList.add('is-on');
        var ver = el('div', 'fp-set-version', 'Versão do FramePlay: ' + (FP.app === 'mac' ? 'Mac' : FP.app === 'android' ? 'Android' : 'Web')); nav.appendChild(ver);
        page.appendChild(nav); page.appendChild(body);
        function spy() { var cur = SECTIONS[0].id; SECTIONS.forEach(function (s) { var t = document.getElementById('fp-set-' + s.id); if (t && t.getBoundingClientRect().top < 140) cur = s.id; }); Object.keys(links).forEach(function (k) { links[k].classList.toggle('is-on', k === cur); }); }
        w.addEventListener('scroll', spy, { passive: true });
        return { el: page, destroy: function () { w.removeEventListener('scroll', spy); } };
    });
})(window);
