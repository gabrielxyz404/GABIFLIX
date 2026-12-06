// Definições (desenho próprio do FramePlay). Cada opção lê e grava o mesmo sítio e com os mesmos valores que a app atual: profile.settings no localStorage (stremio-core).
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
            p.settings[k] = v; FP.ls.setJSON('profile', p); FP.emit('settings', k);
        }
    };

    // plataforma como a app atual a vê (nome do sistema em minúsculas)
    function platform() {
        if (FP.app === 'mac') return 'macos'; if (FP.app === 'android') return 'android';
        var u = navigator.userAgent;
        if (/iPhone|iPad|iPod/.test(u)) return 'ios'; if (/Android/.test(u)) return 'android'; if (/Windows/.test(u)) return 'windows'; if (/Macintosh|Mac OS X/.test(u)) return 'macos'; if (/Linux/.test(u)) return 'linux';
        return 'unknown';
    }
    FP.platform = platform;

    // ---------- listas de opções (as da app atual) ----------
    var cmp = function (a, b) { return a.label.localeCompare(b.label); };
    function userCodes() {
        var cur = FP.settings.get('interfaceLanguage'), e = FP.IFACE_LANGS.filter(function (x) { return x.codes[0] === cur || x.codes[1] === cur; })[0];
        return e ? e.codes : [cur];
    }
    function sortLangs(opts) {
        var t = userCodes(), i = -1;
        opts.forEach(function (o, k) { if (i >= 0) return; var e = FP.IFACE_LANGS.filter(function (x) { return x.name === o.label; })[0]; if (e && t.some(function (c) { return e.codes.indexOf(c) >= 0; })) i = k; });
        if (i < 0) return opts.slice().sort(cmp);
        return [opts[i]].concat(opts.filter(function (o, k) { return k !== i; }).sort(cmp));
    }
    function pair(list) { return list.map(function (o) { return [o.value, o.label]; }); }
    function langOpts() { return sortLangs(Object.keys(FP.LANGNAMES).map(function (c) { return { value: c, label: FP.LANGNAMES[c] }; })); }
    function secs(list) { return list.map(function (ms) { return [ms, ms === 0 ? 'Desativado' : (ms / 1000) + ' segundos']; }); }
    var SEEK = [3000, 5000, 10000, 15000, 20000, 30000], NEXT = [0, 5000, 10000, 15000, 20000, 25000, 30000, 35000, 40000, 45000, 50000, 55000, 60000, 65000, 70000, 75000, 80000, 85000, 90000];
    var PLAYERS = [['', 'Desativado', ['ios', 'visionos', 'android', 'windows', 'linux', 'macos']], ['choose', 'Permitir a escolha', ['android']], ['vlc', 'VLC', ['ios', 'visionos', 'android', 'windows']],
        ['mpv', 'MPV', ['macos']], ['iina', 'IINA', ['macos']], ['mxplayer', 'MX Player', ['android']], ['justplayer', 'Just Player', ['android']], ['outplayer', 'Outplayer', ['ios', 'visionos']],
        ['moonplayer', 'Moonplayer (VisionOS)', ['visionos']], ['cineultra', 'CineUltra', ['visionos']], ['infuse', 'Infuse', ['ios', 'visionos', 'macos']], ['vidhub', 'Vidhub', ['ios']],
        ['m3u', 'M3U Playlist', ['ios', 'visionos', 'android', 'windows', 'linux', 'macos']]];
    function players() { var p = platform(); return PLAYERS.filter(function (x) { return x[2].indexOf(p) >= 0; }).map(function (x) { return [x[0], x[1]]; }); }
    var COLORS = { text: ['#FFFFFFFF', '#FFFF00FF', '#00FF00FF', '#00FFFFFF', '#FF6B6BFF'], bg: ['#00000000', '#000000FF', '#00000099', '#FFFFFFFF'], outline: ['#000000', '#FFFFFF', '#FF0000', '#0000FF'] };

    var SECTIONS = [
        { id: 'conta', title: 'Conta', blocks: [{ type: 'account' }] },
        { id: 'interface', title: 'Interface', blocks: [{ title: 'Aspeto', rows: [
            { k: 'interfaceLanguage', label: 'Idioma', t: 'select', opts: function () { return pair(sortLangs(FP.IFACE_LANGS.map(function (l) { return { value: l.codes[0], label: l.name }; }))); } },
            { k: 'interfaceScale', label: 'Zoom da interface', t: 'seg', opts: [[75, '75%'], [100, '100%'], [125, '125%'], [150, '150%'], [175, '175%']] },
            { k: 'hideSpoilers', label: 'Desfocar a imagem de episódios não vistos', t: 'toggle' },
            { k: 'gamepadSupport', label: 'Ativar suporte para comandos de jogo', t: 'toggle' }] }] },
        { id: 'leitor', title: 'Leitor', blocks: [
            { title: 'Legendas', rows: [
                { k: 'subtitlesLanguage', label: 'Idioma predefinido das legendas', t: 'select', opts: function () { return [[null, 'Nenhum']].concat(pair(langOpts())); } },
                { k: 'subtitlesSize', label: 'Tamanho predefinido das legendas', t: 'select', opts: [75, 100, 125, 150, 175, 200, 250].map(function (n) { return [n, n + '%']; }) },
                { k: 'subtitlesTextColor', label: 'Cor das legendas', t: 'color', opts: COLORS.text },
                { k: 'subtitlesBackgroundColor', label: 'Cor de fundo das legendas', t: 'color', opts: COLORS.bg },
                { k: 'subtitlesOutlineColor', label: 'Cor de contorno das legendas', t: 'color', opts: COLORS.outline },
                { k: 'assSubtitlesStyling', label: 'Legendas ASS', t: 'toggle' }] },
            { title: 'Áudio', rows: [
                { k: 'audioLanguage', label: 'Faixa de áudio predefinida', t: 'select', opts: function () { return pair(langOpts()); } },
                { k: 'surroundSound', label: 'Som surround', t: 'toggle' }] },
            { title: 'Controlos', rows: [
                { k: 'seekTimeDuration', label: 'As teclas de seta avançam/retrocedem no tempo', t: 'select', opts: secs(SEEK) },
                { k: 'seekShortTimeDuration', label: 'As teclas de seta avançam/retrocedem no tempo quando a tecla Shift é premida', t: 'select', opts: secs(SEEK) },
                { k: 'playInBackground', label: 'Reproduzir em segundo plano', t: 'toggle', disabled: true }] },
            { title: 'Reprodução automática', rows: [
                { k: 'bingeWatching', label: 'Reproduzir o próximo episódio automaticamente', t: 'toggle' },
                { k: 'nextVideoNotificationDuration', label: 'Duração do pop-up do próximo vídeo', t: 'select', opts: secs(NEXT) }] },
            { title: 'Avançadas', rows: [
                { k: 'playerType', label: 'Reproduzir num leitor externo', t: 'select', opts: players }] },
            { type: 'subtest' }] },
        { id: 'atalhos', title: 'Atalhos', blocks: [{ type: 'keys' }] }
    ];
    // atalhos (os mesmos da app atual); {M} = ⌘ no Mac, Ctrl nos outros
    var KEYS = [['Geral', [['Zoom da interface', '{M} + -  ou  {M} + +  ou  {M} + 0'], ['Navegar entre menus', '1  para  6'], ['Ir para a pesquisa', '0'], ['Navegar no histórico', 'Retrocesso  ou  Ctrl + Retrocesso'],
            ['Entrar/sair do modo de ecrã inteiro', 'F'], ['Mostrar atalhos', 'Ctrl + /'], ['Guia do comando', 'Ctrl + G']]],
        ['Leitor', [['Reproduzir/colocar em pausa', 'Espaço'], ['Avançar', '→  ou  ⇧ Shift + →'], ['Retroceder', '←  ou  ⇧ Shift + ←'], ['Ajustar volume', '↑  ou  ↓'], ['Ativar/desativar o som', 'M'],
            ['Ajustar o tamanho das legendas', '-  ou  ='], ['Ajustar o atraso das legendas', 'G  ou  H'], ['Ajustar velocidade de reprodução', '[  ou  ]'], ['Alternar escala de vídeo', 'V'], ['Ativar/desativar legendas', 'C'],
            ['Mostrar/ocultar o menu das legendas', 'S'], ['Mostrar/ocultar o menu do áudio', 'A'], ['Mostrar/ocultar o menu de informações', 'I'], ['Mostrar/ocultar o menu de velocidade de reprodução', 'R'],
            ['Mostrar/ocultar o menu de estatísticas', 'D'], ['Reproduzir seguinte', '⇧ Shift + N'], ['Sair de ecrã inteiro / Voltar atrás', 'Esc']]]];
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

    // ---------- controlos ----------
    function toggle(row) {
        var b = el('button', 'fp-set-toggle'); b.type = 'button'; b.setAttribute('role', 'switch'); b.setAttribute('data-fp', 'set-' + row.k);
        function paint() { var on = !!FP.settings.get(row.k); b.setAttribute('aria-checked', on ? 'true' : 'false'); b.classList.toggle('is-on', on); }
        b.appendChild(el('span', 'fp-set-knob')); paint();
        if (row.disabled) { b.disabled = true; b.setAttribute('aria-disabled', 'true'); b.classList.add('is-disabled'); }
        b.addEventListener('click', function () { FP.settings.set(row.k, !FP.settings.get(row.k)); paint(); });
        return b;
    }
    function select(row) {
        var wrap = el('div', 'fp-set-select'), s = el('select'); s.setAttribute('data-fp', 'set-' + row.k); s.setAttribute('aria-label', row.label);
        var opts = typeof row.opts === 'function' ? row.opts() : row.opts, cur = FP.settings.get(row.k), key = function (v) { return v === null || v === undefined ? '' : String(v); };
        var has = false; opts.forEach(function (o) { var op = el('option', '', o[1]); op.value = key(o[0]); if (key(o[0]) === key(cur)) has = true; s.appendChild(op); });
        if (!has) { var ex = el('option', '', key(cur)); ex.value = key(cur); s.appendChild(ex); }
        s.value = key(cur);
        s.addEventListener('change', function () { var o = opts.filter(function (x) { return key(x[0]) === s.value; })[0]; FP.settings.set(row.k, o ? o[0] : s.value); });
        wrap.appendChild(s); wrap.appendChild(FP.line('go', 16)); return wrap;
    }
    function seg(row) {
        var g = el('div', 'fp-set-seg'); g.setAttribute('role', 'radiogroup'); g.setAttribute('data-fp', 'set-' + row.k);
        function paint() { var cur = FP.normScale ? FP.normScale(FP.settings.get(row.k)) : FP.settings.get(row.k); [].forEach.call(g.children, function (c) { var on = String(c.dataset.v) === String(cur); c.classList.toggle('is-on', on); c.setAttribute('aria-checked', on ? 'true' : 'false'); }); }
        row.opts.forEach(function (o) { var b = el('button', 'fp-set-seg-b', o[1]); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = o[0]; b.addEventListener('click', function () { FP.settings.set(row.k, o[0]); paint(); }); g.appendChild(b); });
        paint(); return g;
    }
    function css(c) { c = String(c); return c.length === 9 ? 'rgba(' + parseInt(c.slice(1, 3), 16) + ',' + parseInt(c.slice(3, 5), 16) + ',' + parseInt(c.slice(5, 7), 16) + ',' + (parseInt(c.slice(7, 9), 16) / 255).toFixed(2) + ')' : c; }
    function norm(c) { c = String(c).toUpperCase(); return c.length === 7 ? c + 'FF' : c; }
    function color(row) {
        var g = el('div', 'fp-set-colors'), pop = el('div', 'fp-set-colorpop'), pick = el('input'), alpha = el('input'), custom, wrap = el('div', 'fp-set-colorwrap');
        g.setAttribute('data-fp', 'set-' + row.k); pop.hidden = true;
        pick.type = 'color'; pick.setAttribute('aria-label', 'Cor'); pick.setAttribute('data-fp', 'set-' + row.k + '-pick'); alpha.type = 'range'; alpha.min = 0; alpha.max = 255; alpha.setAttribute('aria-label', 'Transparência'); alpha.setAttribute('data-fp', 'set-' + row.k + '-alpha');
        function hex2(n) { return ('0' + Number(n).toString(16)).slice(-2); }
        function apply() { FP.settings.set(row.k, pick.value.toLowerCase() + hex2(alpha.value)); paint(); }
        pick.addEventListener('input', apply); alpha.addEventListener('input', apply);
        function paint() {
            var cur = norm(FP.settings.get(row.k)), known = row.opts.some(function (c) { return norm(c) === cur; });
            [].forEach.call(g.children, function (c) { if (c === custom) return; var on = norm(c.dataset.v) === cur; c.classList.toggle('is-on', on); c.setAttribute('aria-checked', on ? 'true' : 'false'); });
            custom.classList.toggle('is-on', !known); custom.setAttribute('aria-checked', !known ? 'true' : 'false'); custom.dataset.v = cur;
            custom.firstChild.style.background = known ? '' : css(cur); custom.firstChild.classList.toggle('is-rainbow', known);
            pick.value = '#' + cur.slice(1, 7).toLowerCase(); alpha.value = parseInt(cur.slice(7, 9), 16);
        }
        row.opts.forEach(function (c) { var b = el('button', 'fp-set-sw'); b.type = 'button'; b.setAttribute('role', 'radio'); b.dataset.v = c; b.setAttribute('aria-label', c); b.appendChild(el('i')).style.background = css(c); b.addEventListener('click', function () { FP.settings.set(row.k, c); pop.hidden = true; paint(); }); g.appendChild(b); });
        custom = el('button', 'fp-set-sw is-custom'); custom.type = 'button'; custom.setAttribute('role', 'radio'); custom.setAttribute('aria-label', 'Outra cor'); custom.setAttribute('data-fp', 'set-' + row.k + '-custom'); custom.appendChild(el('i'));
        custom.addEventListener('click', function () { pop.hidden = !pop.hidden; }); g.appendChild(custom);
        pop.appendChild(pick); pop.appendChild(alpha); wrap.appendChild(g); wrap.appendChild(pop); paint(); return wrap;
    }

    function ctl(r) { return r.t === 'toggle' ? toggle(r) : r.t === 'select' ? select(r) : r.t === 'seg' ? seg(r) : color(r); }

    // ---------- conta ----------
    function openExternal(url) { try { var u = new URL(url); w.open(/^https?:$/.test(u.protocol) ? url : 'about:blank', '_blank'); } catch (e) {} }
    FP.settingsActions = {
        exportData: function () {
            return FP.api.call('dataExport', { type: 'DataExport' }).then(function (r) {
                if (!r || !r.exportId) throw new Error('sem exportId');
                openExternal(new URL('../data-export/' + encodeURIComponent(r.exportId) + '/export.json', FP.API_BASE).href);
            }).catch(function () { FP.toast('error', 'Erro', 'Não foi possível exportar os dados.'); });
        },
        calendar: function () {
            function go(id) { if (!id) { FP.toast('error', 'Erro', 'Inicia sessão para subscrever o calendário.'); return; } openExternal('https://www.strem.io/calendar/' + id + '.ics'); FP.toast('success', 'O ficheiro do calendário foi transferido. Importa-o para a tua aplicação de calendário.', '', 25000); }
            var p = readProfile(), id = p && p.auth && p.auth.user && p.auth._id;
            id = p && p.auth && p.auth.user && p.auth.user._id;
            if (id) return go(id);
            return FP.api.getUser().then(function (u) { go(u && u._id); }, function () { go(null); });
        }
    };
    function account() {
        var c = el('div', 'fp-set-account'), av = el('div', 'fp-menu-avatar'), d = el('div', 'fp-set-acc-d'), si = FP.api.signedIn();
        av.classList.toggle('is-anon', !si);
        d.appendChild(el('div', 'fp-menu-mail', si ? (FP.api.email() || 'Conta') : 'Utilizador anónimo'));
        var out = el('button', 'fp-menu-logout'); out.type = 'button'; out.setAttribute('data-fp', 'set-logout'); out.appendChild(FP.line('logout')); out.appendChild(document.createTextNode(si ? 'Terminar sessão' : 'Iniciar sessão'));
        out.addEventListener('click', function () { if (FP.api.signedIn()) { FP.api.logout(); FP.store.lib = null; FP.store.addons = null; } FP.router.go('#/login'); });
        d.appendChild(out); c.appendChild(av); c.appendChild(d); return c;
    }
    // versão do app no fim da conta; 7 toques seguidos abrem o modo escondido "Teste de legendas" (só no app Android, onde existe a ponte nativa)
    function versionLine() {
        var m = /GabiFlixApp\/([\w.\-]+)/.exec(navigator.userAgent), v = el('div', 'fp-sa-d', 'FramePlay' + (m ? ' ' + m[1] : '')), n = 0, t0 = 0;
        v.setAttribute('data-fp', 'set-version'); v.style.cssText = 'text-align:center;opacity:.55;padding:18px 0;user-select:none;touch-action:manipulation';
        v.addEventListener('pointerup', function () {
            var now = Date.now(); if (now - t0 > 3000) n = 0; t0 = now; n++;
            if (n < 7) return; n = 0; openSubtitleTest();
        });
        return v;
    }
    // abre o "Teste de legendas" da app Android (a ponte nativa só existe lá: telemóvel e TV)
    function hasSubtitleTest() { var N = w.GabiFlixNative; return !!(N && typeof N.openSubtitleTest === 'function'); }
    function openSubtitleTest() { if (hasSubtitleTest()) w.GabiFlixNative.openSubtitleTest(FP.api.authKey ? FP.api.authKey() : ''); }
    // cartão visível do Teste de legendas, no separador Leitor (só dentro da app Android)
    function subtitleTestCard() {
        var g = el('div', 'fp-sa-grid'), c = el('button', 'fp-sa-card fp-sa-act'), ic = el('span', 'fp-sa-ic');
        g.style.marginTop = '14px'; c.type = 'button'; c.setAttribute('data-fp', 'set-subtest'); c.style.touchAction = 'manipulation';
        ic.appendChild(FP.line('subs')); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', 'Teste de legendas')); c.appendChild(el('span', 'fp-sa-d', 'Mede a sincronização automática das legendas em vários títulos.'));
        c.addEventListener('click', openSubtitleTest); g.appendChild(c); return g;
    }
    function accountActions() {
        var f = document.createDocumentFragment();
        [['Exportar dados', 'Recebe uma cópia dos dados da tua conta.', 'external', 'set-export', 'exportData'], ['Subscrever calendário', 'Os próximos episódios no teu calendário.', 'timer', 'set-calendar', 'calendar']].forEach(function (a) {
            var c = el('button', 'fp-sa-card fp-sa-act'); c.type = 'button'; c.setAttribute('data-fp', a[3]); var ic = el('span', 'fp-sa-ic'); ic.appendChild(FP.line(a[2])); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', a[0])); c.appendChild(el('span', 'fp-sa-d', a[1]));
            c.addEventListener('click', function () { FP.settingsActions[a[4]](); }); f.appendChild(c);
        });
        return f;
    }
    function keysGrid() {
        var g = el('div', 'fp-sa-grid'), mod = platform() === 'macos' ? '⌘' : 'Ctrl';
        KEYS.forEach(function (k) { var c = el('div', 'fp-sa-card'); c.appendChild(el('h3', 'fp-set-h3', k[0])); k[1].forEach(function (r) { var rw = el('div', 'fp-set-row fp-set-keyrow'); rw.appendChild(el('span', 'fp-set-label', r[0])); rw.appendChild(el('kbd', 'fp-set-kbd', r[1].replace(/\{M\}/g, mod))); c.appendChild(rw); }); g.appendChild(c); });
        return g;
    }

    // ---------- página: pílulas em cima e cartões grandes ----------
    FP.router.add('settings', function () {
        var page = el('div', 'fp-set fp-sa'), tabs = el('div', 'fp-sa-tabs'), body = el('div', 'fp-sa-body');
        tabs.setAttribute('role', 'tablist');
        function show(id) {
            [].forEach.call(tabs.children, function (t) { var on = t.dataset.id === id; t.classList.toggle('is-on', on); t.setAttribute('aria-selected', on ? 'true' : 'false'); });
            body.replaceChildren();
            SECTIONS.filter(function (x) { return x.id === id; })[0].blocks.forEach(function (b) {
                if (b.type === 'account') { var g = el('div', 'fp-sa-grid'), c = el('div', 'fp-sa-card fp-sa-wide'); c.appendChild(account()); g.appendChild(c); g.appendChild(accountActions()); body.appendChild(g); body.appendChild(versionLine()); }
                else if (b.type === 'keys') body.appendChild(keysGrid());
                else if (b.type === 'subtest') { if (hasSubtitleTest()) body.appendChild(subtitleTestCard()); }
                else {
                    body.appendChild(el('h3', 'fp-sa-h3', b.title));
                    var grid = el('div', 'fp-sa-grid');
                    b.rows.forEach(function (r) {
                        var m = META[r.k] || ['settings', ''], c = el('div', 'fp-sa-card' + (r.t === 'toggle' ? ' is-toggle' : '')), top = el('div', 'fp-sa-top'), ic = el('span', 'fp-sa-ic'); ic.appendChild(FP.line(m[0])); top.appendChild(ic);
                        if (r.t === 'toggle') top.appendChild(toggle(r));
                        c.appendChild(top); c.appendChild(el('div', 'fp-sa-t', r.label)); c.appendChild(el('div', 'fp-sa-d', m[1]));
                        if (r.t !== 'toggle') { var cw = el('div', 'fp-sa-ctl'); cw.appendChild(ctl(r)); c.appendChild(cw); }
                        grid.appendChild(c);
                    });
                    body.appendChild(grid);
                }
            });
        }
        SECTIONS.forEach(function (s) { var t = el('button', 'fp-sa-tab', s.title); t.type = 'button'; t.setAttribute('role', 'tab'); t.dataset.id = s.id; t.setAttribute('data-fp', 'tab-' + s.id); t.addEventListener('click', function () { show(s.id); }); tabs.appendChild(t); });
        page.appendChild(tabs); page.appendChild(body); show((/[?&]sec=(\w+)/.exec(location.hash) || [])[1] || 'conta');
        return { el: page, destroy: function () {} };
    });
})(window);
