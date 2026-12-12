// Trailer DENTRO da app (telemóvel Android): sobreposição com o leitor incorporado do YouTube (youtube-nocookie.com/embed) e botão de fechar.
// Nada sai para o navegador: a moldura do leitor não tem "allow-popups" nem "allow-top-navigation" (os links do próprio YouTube ficam sem efeito);
// se o vídeo não pode ser incorporado (erros 101, 150, 152, 153) mostra uma mensagem aqui, com "Abrir no YouTube" só se o utilizador carregar.
// Voltar (gfBack -> Escape) fecha o trailer e deixa a ficha como estava. O ecrã inteiro e a rotação são do leitor (botão do YouTube) + WebChromeClient na app.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var YT_ID = /^[A-Za-z0-9_-]{6,20}$/, API = 'https://www.youtube.com/iframe_api', EMBED = 'https://www.youtube-nocookie.com/embed/', START_MS = 15000;
    var cur = null;

    function close() {
        if (!cur) return false;
        var c = cur; cur = null;
        clearTimeout(c.timer);
        try { if (c.player && c.player.destroy) c.player.destroy(); } catch (e) {}
        document.removeEventListener('keydown', c.onKey, true);
        w.removeEventListener('hashchange', c.onHash);
        c.box.remove();
        document.documentElement.removeAttribute('data-fp-trailer');
        try { if (c.opener && c.opener.focus) c.opener.focus({ preventScroll: true }); } catch (e) {}
        return true;
    }

    function message(c, text, canOpen) {
        clearTimeout(c.timer);
        if (c.failed) return;
        c.failed = true;
        try { if (c.player && c.player.destroy) c.player.destroy(); } catch (e) {}
        c.stage.textContent = '';
        var m = el('div', 'fp-tr-msg'); m.setAttribute('role', 'alert');
        m.appendChild(el('p', 'fp-tr-msg-t', text));
        if (canOpen) {
            var b = el('button', 'fp-tr-open', 'Abrir no YouTube'); b.type = 'button'; b.setAttribute('data-fp', 'trailer-open');
            b.addEventListener('click', function () { w.open('https://www.youtube.com/watch?v=' + encodeURIComponent(c.yt), '_blank'); });   // só por escolha do utilizador
            m.appendChild(b);
        }
        c.stage.appendChild(m);
    }

    function onError(c, code) {
        if (code === 100) return message(c, 'Este trailer já não está disponível.', false);
        if (code === 101 || code === 150 || code === 152 || code === 153) return message(c, 'Este trailer não pode ser visto dentro da app.', true);
        message(c, 'Não foi possível tocar o trailer.', true);
    }

    function start(c) {
        var ifr = c.ifr;
        function make() {
            try {
                c.player = new w.YT.Player(ifr, { events: {
                    onReady: function () { clearTimeout(c.timer); c.ready = true; try { c.player.playVideo(); } catch (e) {} },
                    onStateChange: function (e) { if (e && (e.data === 1 || e.data === 3)) { c.started = true; clearTimeout(c.timer); } },
                    onError: function (e) { if (cur === c) onError(c, e && e.data); }
                } });
            } catch (e) { message(c, 'Não foi possível tocar o trailer.', true); }
        }
        c.timer = setTimeout(function () { if (cur === c && !c.started) message(c, 'O trailer demorou demasiado a abrir.', true); }, START_MS);
        if (w.YT && w.YT.Player) return make();
        var prev = w.onYouTubeIframeAPIReady;
        w.onYouTubeIframeAPIReady = function () { if (typeof prev === 'function') try { prev(); } catch (e) {} if (cur === c) make(); };
        var s = document.createElement('script'); s.src = API; s.async = true;
        s.onerror = function () { if (cur === c) message(c, 'Sem ligação ao YouTube. Tenta de novo mais tarde.', true); };
        document.head.appendChild(s);
    }

    // abre o trailer do YouTube com este id; devolve false se o id não serve (quem chama usa então o caminho antigo)
    FP.trailer = {
        open: function (yt, name) {
            yt = String(yt || '');
            if (!YT_ID.test(yt)) return false;
            close();
            var box = el('div', 'fp-tr'); box.setAttribute('role', 'dialog'); box.setAttribute('aria-modal', 'true'); box.setAttribute('aria-label', 'Trailer' + (name ? ' de ' + name : '')); box.setAttribute('data-fp', 'trailer-view');
            var head = el('div', 'fp-tr-head');
            head.appendChild(el('div', 'fp-tr-title', name ? name + ' · Trailer' : 'Trailer'));
            var x = el('button', 'fp-tr-close'); x.type = 'button'; x.setAttribute('aria-label', 'Fechar trailer'); x.setAttribute('data-fp', 'trailer-close'); x.appendChild(FP.line('close'));
            head.appendChild(x);
            var stage = el('div', 'fp-tr-stage');
            var ifr = document.createElement('iframe');
            ifr.className = 'fp-tr-frame'; ifr.title = 'Trailer'; ifr.setAttribute('data-fp', 'trailer-frame');
            ifr.setAttribute('allow', 'autoplay; fullscreen; picture-in-picture; encrypted-media');
            ifr.setAttribute('allowfullscreen', '');
            ifr.setAttribute('referrerpolicy', 'strict-origin-when-cross-origin');
            ifr.setAttribute('sandbox', 'allow-scripts allow-same-origin allow-presentation');
            var origin = /^https?:/.test(location.protocol) ? location.origin : '';
            ifr.src = EMBED + yt + '?autoplay=1&playsinline=1&rel=0&modestbranding=1&iv_load_policy=3&cc_load_policy=0&fs=1&enablejsapi=1' + (origin ? '&origin=' + encodeURIComponent(origin) : '');
            stage.appendChild(ifr);
            box.appendChild(head); box.appendChild(stage);
            var c = cur = { yt: yt, box: box, stage: stage, ifr: ifr, opener: document.activeElement };
            c.onKey = function (e) { if (e.key === 'Escape') { e.preventDefault(); e.stopImmediatePropagation(); close(); } };
            c.onHash = function () { close(); };
            document.addEventListener('keydown', c.onKey, true);
            w.addEventListener('hashchange', c.onHash);
            x.addEventListener('click', close);
            document.body.appendChild(box);
            document.documentElement.setAttribute('data-fp-trailer', '1');
            try { x.focus({ preventScroll: true }); } catch (e) {}
            start(c);
            return true;
        },
        close: close,
        isOpen: function () { return !!cur; }
    };
})(window);
