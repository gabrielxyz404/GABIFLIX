// Início das apps («A · Cinema»): o primeiro ecrã é o destaque (carrossel de 5 recomendações) com os logótipos dos serviços e o que ficou a meio por cima da imagem;
// no telemóvel o que ficou a meio é um carrossel nesse ecrã; no Mac e no tablet é um cartão ao lado dos serviços (três linhas à vista, o resto a rolar). Não há nada por baixo. Estilos em css/inicio.css, css/mac.css e css/inicio-a.css (tudo sob .fp-ini).
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    var ART = { netflix: 'na', hbo: 'na', appletv: 'na', clarovideo: 'na' };   // «Em alta na Netflix» / «Em alta no Disney+»
    var DARK_ON = { appletv: 1, globoplay: 1, cinemateca: 1 };                  // serviços de cor clara: texto preto sobre a cor
    var GENRE_NAMES = ['Ação e aventura', 'Animação', 'Comédia', 'Crime', 'Documentário', 'Drama', 'Família', 'Fantasia', 'História', 'Terror', 'Música e musical', 'Reality show', 'Romance', 'Ficção científica', 'Desporto', 'Thriller e mistério', 'Guerra', 'Western'];
    var SEARCH = 'M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14zM20 20l-3.5-3.5';
    var ICO_PLUS = 'M12 5v14M5 12h14', ICO_CHECK = 'M5 12.5l4.5 4.5L19 7.5', ICO_INFO = 'M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17zM12 11v5M12 8h.01';
    var NS = 'http://www.w3.org/2000/svg';

    // trabalho pesado do arranque (desenhar os cartões e o vidro do painel em canvas) espera que a abertura animada saia: a camada tapa-o de qualquer maneira e a thread principal ocupada atrasava o fim da animação (WebKit: 2,26 s)
    var root0 = document.documentElement;
    function afterOpening(fn) {
        if (!root0.hasAttribute('data-ab') || !w.MutationObserver) { fn(); return; }
        var mo = new MutationObserver(function () { if (!root0.hasAttribute('data-ab')) { mo.disconnect(); fn(); } });
        mo.observe(root0, { attributes: true, attributeFilter: ['data-ab'] });
        setTimeout(function () { mo.disconnect(); fn(); }, 3000);   // rede de segurança (fn é idempotente nos dois usos)
    }

    // ---------- logótipo: só o nome, «Frame» a branco e «Play» a #F2434D, em Poppins 700 (sem o cubo) ----------
    function logo() {
        var a = el('button', 'fp-ini-logo'); a.type = 'button'; a.setAttribute('aria-label', FP.t('FramePlay, voltar ao topo')); a.setAttribute('translate', 'no'); a.setAttribute('data-fp', 'ini-logo');
        var wm = el('span', 'fp-ini-wm'); wm.setAttribute('aria-hidden', 'true'); wm.appendChild(el('span', 'fp-ini-wm-a', 'Frame')); wm.appendChild(el('span', 'fp-ini-wm-b', 'Play'));
        a.appendChild(wm);
        return a;
    }

    // ---------- página ----------
    FP.inicio = function () {
        var mac = !FP.phone(), root = document.documentElement;
        root.setAttribute('data-fp-ini', mac ? 'mac' : 'phone');
        var page = el('main', 'fp-ini ' + (mac ? 'fp-ini-mac' : 'fp-ini-phone')); page.setAttribute('data-fp', 'inicio');
        var cleanups = [], alive = true;
        function later(fn) { cleanups.push(fn); }

        // ---- topo fixo: menu (esquerda) e nome FramePlay (centro); a pesquisa está na barra de baixo; sem botão de voltar, sem desfoque ----
        var top = el('header', 'fp-ini-top'); top.setAttribute('data-fp', 'ini-top');
        var menuBtn = el('button', 'fp-ini-round fp-ini-menubtn'); menuBtn.type = 'button'; menuBtn.setAttribute('aria-label', FP.t('Menu')); menuBtn.setAttribute('aria-haspopup', 'menu'); menuBtn.setAttribute('aria-expanded', 'false'); menuBtn.appendChild(FP.svg(FP.ICON.menu, 20, false, 1.8));
        var menuPop = el('div', 'fp-menu'); menuPop.hidden = true; menuPop.setAttribute('role', 'menu');
        function closeMenu() { menuPop.hidden = true; menuBtn.setAttribute('aria-expanded', 'false'); menuBtn.classList.remove('is-open'); document.removeEventListener('click', away, true); document.removeEventListener('keydown', onKey, true); }
        function away(e) { if (!menuPop.contains(e.target) && !menuBtn.contains(e.target)) { e.preventDefault(); e.stopPropagation(); closeMenu(); } }
        function onKey(e) { if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); closeMenu(); try { menuBtn.focus(); } catch (er) {} } }
        menuBtn.addEventListener('click', function (e) {
            if (!menuPop.hidden) { closeMenu(); return; }
            FP.menuV(menuPop, closeMenu); menuPop.hidden = false; menuBtn.setAttribute('aria-expanded', 'true'); menuBtn.classList.add('is-open');
            document.addEventListener('click', away, true); document.addEventListener('keydown', onKey, true);
            if (e.detail === 0) { var f = menuPop.querySelector('[role=menuitem]'); if (f) f.focus(); }
        });
        w.addEventListener('hashchange', closeMenu);
        var prevClose = FP.closeMenu;   // o Voltar da app fecha primeiro o menu aberto
        FP.closeMenu = function () { if (!menuPop.hidden) { closeMenu(); return true; } return prevClose ? prevClose() : false; };
        later(function () { closeMenu(); w.removeEventListener('hashchange', closeMenu); FP.closeMenu = prevClose; });
        var lg = logo(); lg.addEventListener('click', function () { try { w.scrollTo({ top: 0, behavior: 'smooth' }); } catch (e) { w.scrollTo(0, 0); } });
        if (mac) {   // Mac: nome à esquerda, campo de pesquisa ao centro e menu à direita; o DOM segue a ordem visual (o Tab vai da esquerda para a direita)
            var find = el('a', 'fp-ini-find'); find.href = '#/search'; find.setAttribute('data-fp', 'ini-find'); find.setAttribute('aria-label', FP.t('Pesquisar filmes e séries'));
            if (FP.app === 'mac') find.setAttribute('aria-keyshortcuts', FP.aria('Meta+F'));
            find.appendChild(FP.svg(SEARCH, 18, false, 1.8)); find.appendChild(el('span', 'fp-ini-find-t', FP.t('Pesquisar filmes e séries')));
            if (FP.app === 'mac') { var fk = el('kbd', 'fp-kbd fp-ini-find-k', FP.kbd('\u2318F')); fk.setAttribute('aria-hidden', 'true'); find.appendChild(fk); }
            find.addEventListener('click', function (e) { e.preventDefault(); FP.router.go('#/search'); });
            top.appendChild(lg); if (FP.trailers && !FP.offline) { var tl = el('button', 'fp-sur-pill is-trailers'); tl.type = 'button'; tl.setAttribute('data-fp', 'ini-trailers'); tl.appendChild(FP.svg(FP.trailers.icon, 18, false, 1.8)); tl.appendChild(el('span', null, 'Trailers')); tl.addEventListener('click', function () { FP.router.go('#/trailers'); }); top.appendChild(tl); } if (FP.surpresa && !FP.offline) top.appendChild(FP.surpresa.entry(true)); top.appendChild(find); top.appendChild(menuBtn); top.appendChild(menuPop);
        } else {
            top.appendChild(menuBtn); top.appendChild(menuPop); top.appendChild(lg);   // o painel logo a seguir ao botão: o Tab entra nele
            if (FP.surpresa && !FP.offline) {   // «Surpresa» à mão no primeiro ecrã (o cartão continua mais abaixo)
                var shf = el('button', 'fp-ini-round fp-ini-shuffle'); shf.type = 'button'; shf.setAttribute('data-fp', 'ini-surpresa-top'); shf.setAttribute('aria-label', FP.t('Surpresa')); shf.appendChild(FP.svg(SHUFFLE, 20, false, 1.8));
                shf.addEventListener('click', FP.surpresa.open); top.appendChild(shf);
            }
        }
        // Mac: o cabeçalho arrasta a janela (e o duplo clique faz zoom), como o da app
        var H = w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfmac;
        if (H) top.addEventListener('mousedown', function (e) { if (e.button !== 0 || e.target.closest('button,a,input,[role=button],.fp-menu')) return; try { H.postMessage({ cmd: e.detail >= 2 ? 'zoom' : 'drag' }); } catch (er) {} });
        page.appendChild(top);

        // ---- destaque: um filme em alta de cada serviço, a rodar ----
        var heroEl = hero(mac);

        // ---- fila de serviços ----
        var svcSec = el('section', 'fp-ini-sec fp-ini-rail'); svcSec.setAttribute('aria-label', FP.t('Os teus serviços'));
        svcSec.appendChild(el('h2', 'fp-ini-h', FP.t('Os teus serviços')));
        var svcTrack = el('div', 'fp-ini-track fp-ini-svcs'), svcBtns = [];
        FP.homeServices.visible().forEach(function (s) {
            var b = el('button', 'fp-nv-svc fp-ini-svc'); b.type = 'button'; b.setAttribute('data-service', s.id); b.setAttribute('aria-label', s.name);
            b.style.setProperty('--nv-fg', s.fg); b.style.setProperty('--nv-b', s.color);
            var name = el('span', 'fp-ini-svc-name', s.name);
            b.appendChild(name);
            FP.logos.when(s.id, function (lg2) {   // o logótipo no lugar do nome; sem ele (ou se o ficheiro falhar) fica o nome
                if (!lg2 || !alive) return;
                var im = FP.logos.img(lg2, function () { name.hidden = false; b.classList.remove('has-logo'); });
                im.style.setProperty('--a', String(lg2.a || 1));
                b.insertBefore(im, name); name.hidden = true; b.classList.add('has-logo');
            });
            b.addEventListener('pointerdown', function () { FP.data.home(s.id).catch(function () {}); }, { passive: true });   // o catálogo já vai a caminho
            b.addEventListener('click', function () { FP.router.go('#/servico/' + s.id); });
            svcTrack.appendChild(b); svcBtns.push({ b: b, c: s.color });
        });
        svcSec.appendChild(svcTrack);

        // ---- o que ficou a meio, por cima do destaque: no telemóvel um carrossel (um cartão de cada vez), no Mac três linhas à vista e o resto a rolar no próprio cartão ----
        var now = el('section', 'fp-ini-now'), nowSig = ''; now.hidden = true; now.setAttribute('aria-labelledby', 'fp-ini-now-h');
        var nowH = el('h2', 'fp-ini-now-h', FP.t('Continuar a ver')); nowH.id = 'fp-ini-now-h'; now.appendChild(nowH);
        var nowBox = el('div', 'fp-ini-now-list'); now.appendChild(nowBox);
        function paintNow() {
            var list = FP.store.continueItems().slice(0, 12), k = list.map(function (it) { var c = FP.store.card(it); return [it._id, c.line2, Math.round(c.pct), FP.nm({ id: it._id, name: it.name })].join('~'); }).join('|');
            now.hidden = !list.length; page.classList.toggle('has-now', !!list.length);
            if (k === nowSig) { [].forEach.call(nowBox.children, function (n, i) { n._it = list[i]; selo(n); }); return; }   // a biblioteca troca os objetos: a linha guarda o atual
            var had = nowBox.contains(document.activeElement) ? [].indexOf.call(nowBox.children, document.activeElement) : -1;
            var x = nowBox.scrollLeft, y = nowBox.scrollTop;
            nowSig = k; nowBox.textContent = '';
            list.forEach(function (it) { nowBox.appendChild(nowRow(it)); selo(nowBox.lastChild); });
            nowBox.classList.toggle('is-many', list.length > 1); nowBox.scrollLeft = x; nowBox.scrollTop = y;
            if (had >= 0 && nowBox.children.length) nowBox.children[Math.min(had, nowBox.children.length - 1)].focus();
        }
        function selo(n) { FP.progressBadge(n.firstChild, n._it); }   // o selo «1/3» das séries, na miniatura
        paintNow(); later(FP.on('library', paintNow));

        var first = el('div', 'fp-ini-first'); first.appendChild(heroEl); first.appendChild(svcSec); first.appendChild(now); page.appendChild(first);
        if (mac) {   // Mac: ← → ↑ ↓ andam pelo destaque, pelos serviços e pelas linhas de Continuar a ver; Enter abre. O mosaico só cresce com o foco do teclado enquanto a última interação foi do teclado
            var svcs = [].slice.call(svcTrack.querySelectorAll('.fp-ini-svc')), gridIndex = 0;
            svcs.forEach(function (b, i) { b.addEventListener('focus', function () { gridIndex = i; }); });
            var kbdOn = function (e) { if (e.key === 'Tab' || e.key.indexOf('Arrow') === 0) page.classList.add('is-kbd'); };
            var kbdOff = function (e) { if (e.pointerType !== 'touch' && page.classList.contains('is-kbd')) page.classList.remove('is-kbd'); };
            var keys = function (e) {
                if (!page.isConnected || e.metaKey || e.ctrlKey || e.altKey || e.shiftKey || e.key.indexOf('Arrow') !== 0) return;
                var t = e.target; if (t && (t.tagName === 'INPUT' || t.isContentEditable)) return;
                if (page.querySelector('.fp-menu:not([hidden])') || document.querySelector('.fp-sur')) return;   // com o menu aberto, as setas são do menu
                var rs = [[].slice.call(heroEl.querySelectorAll('.fp-ini-btn:not(:disabled)')).filter(function (b) { return b.offsetParent !== null; }), svcs].concat([].slice.call(now.querySelectorAll('.fp-ini-nowrow')).filter(function (b) { return b.offsetParent !== null; }).map(function (b) { return [b]; })).filter(function (r) { return r.length; });
                var ae = document.activeElement, r = -1, i = -1, k;
                for (k = 0; k < rs.length; k++) { i = rs[k].indexOf(ae); if (i >= 0) { r = k; break; } }
                if (r < 0) { e.preventDefault(); var h = rs[1] || rs[0]; if (h) h[Math.max(0, Math.min(h.length - 1, gridIndex))].focus(); return; }
                var to = null;
                if (e.key === 'ArrowRight') to = rs[r][Math.min(rs[r].length - 1, i + 1)];
                else if (e.key === 'ArrowLeft') to = rs[r][Math.max(0, i - 1)];
                else if (e.key === 'ArrowDown' && r + 1 < rs.length) to = rs[r + 1][Math.min(rs[r + 1].length - 1, r === 0 ? gridIndex : i)];
                else if (e.key === 'ArrowUp' && r > 0) to = rs[r - 1][Math.min(rs[r - 1].length - 1, r === 1 ? 0 : i)];
                e.preventDefault(); if (to) { try { to.focus(); to.scrollIntoView({ block: 'nearest', inline: 'nearest' }); } catch (er) {} }
            };
            document.addEventListener('keydown', kbdOn, true); document.addEventListener('keydown', keys, true); document.addEventListener('pointermove', kbdOff, true); document.addEventListener('pointerdown', kbdOff, true);
            later(function () { document.removeEventListener('keydown', kbdOn, true); document.removeEventListener('keydown', keys, true); document.removeEventListener('pointermove', kbdOff, true); document.removeEventListener('pointerdown', kbdOff, true); });
        }
        {   // topo transparente sobre a imagem, 100 % opaco ao rolar (só troca uma classe)
            var solid = false;
            var onScroll = function () { var s2 = (w.scrollY || 0) > 24; if (s2 !== solid) { solid = s2; top.classList.toggle('is-solid', s2); } };
            w.addEventListener('scroll', onScroll, { passive: true }); later(function () { w.removeEventListener('scroll', onScroll); }); onScroll();
        }

        return {
            el: page,
            destroy: function () {
                alive = false; heroEl._stop();
                cleanups.splice(0).forEach(function (f) { try { f(); } catch (e) {} });
                root.removeAttribute('data-fp-ini');
            }
        };
    };

    var SHUFFLE = 'M3 7h3.5c1.5 0 2.6.7 3.4 1.9l4.2 6.2c.8 1.2 1.9 1.9 3.4 1.9H21M3 17h3.5c1.5 0 2.6-.7 3.4-1.9M14.1 8.9C14.9 7.7 16 7 17.5 7H21M18.5 4.5 21 7l-2.5 2.5M18.5 14.5 21 17l-2.5 2.5';
    function nowRow(item) {
        var b = el('button', 'fp-ini-nowrow'); b.type = 'button'; b.setAttribute('data-fp', 'now'); b.setAttribute('data-id', item._id); b._it = item;
        var k = FP.store.card(item), name = FP.nm({ id: item._id, name: item.name }) || FP.t('Título');
        b.setAttribute('aria-label', [FP.t('Continuar'), name, k.line2].filter(Boolean).join(', '));
        var th = el('span', 'fp-ini-now-th'); th.appendChild(FP.img(FP.backdrop(item._id, 'small') || item.poster, false));
        if (k.pct >= 0) { var bar = el('span', 'fp-ini-now-bar'), f = el('i'); f.style.width = Math.max(3, k.pct).toFixed(1) + '%'; bar.appendChild(f); th.appendChild(bar); }
        var tx = el('span', 'fp-ini-now-tx'); tx.appendChild(el('span', 'fp-ini-now-name', name)); if (k.line2) tx.appendChild(el('span', 'fp-ini-now-sub', k.line2));
        var go = el('span', 'fp-ini-now-go'); go.appendChild(FP.svg('M7 4.5v15l13-7.5z', 14, true));
        b.appendChild(th); b.appendChild(tx); b.appendChild(go);
        var pressed = false;
        FP.longPress(b, function () { pressed = true; FP.continueMenu(b._it, b); });
        b.addEventListener('click', function (e) { if (pressed) { pressed = false; e.preventDefault(); return; } FP.resume(b._it); });
        return b;
    }

    // cartões de serviço: o vidro (gradientes, brilho, borda e sombras interiores) desenha-se UMA vez num canvas e fica como uma só imagem de fundo por cartão; assim a fila rola
    // sem pintar camadas de gradiente e sombras a cada quadro (no Android a fila de serviços era a parte mais pesada da Início)
    function rgb(hex) { var n = parseInt(hex.slice(1), 16); return [(n >> 16) & 255, (n >> 8) & 255, n & 255]; }
    function mix(a, b, t) { return [Math.round(a[0] * t + b[0] * (1 - t)), Math.round(a[1] * t + b[1] * (1 - t)), Math.round(a[2] * t + b[2] * (1 - t))]; }
    function css(c, a) { return 'rgba(' + c[0] + ',' + c[1] + ',' + c[2] + ',' + (a == null ? 1 : a) + ')'; }
    function bakeCards(list, later) {
        var base = [13, 14, 20], R = 20, KEY = 'fp.cards.1';   // KEY: sobe o número se o desenho mudar
        // as 9 imagens (PNG) guardam-se no aparelho por tamanho e densidade: nos arranques seguintes não há canvas nem codificação PNG (o desenho é idêntico, é a mesma imagem)
        var saved = FP.ls.getJSON(KEY, null), dirty = false;
        function paint() {
            var dpr = Math.min(3, Math.max(1, w.devicePixelRatio || 1));
            list.forEach(function (it) {
                var b = it.b, cw = b.offsetWidth, ch = b.offsetHeight; if (!cw || !ch) return;
                if (b._baked === cw + 'x' + ch) return; b._baked = cw + 'x' + ch;
                var sig = cw + 'x' + ch + '@' + dpr;
                if (saved && saved.s === sig && saved.u && saved.u[it.c]) { b.style.backgroundImage = 'url(' + saved.u[it.c] + ')'; b.classList.add('is-baked'); return; }
                try {
                    var cv = document.createElement('canvas'); cv.width = Math.round(cw * dpr); cv.height = Math.round(ch * dpr); var g = cv.getContext('2d'); g.scale(dpr, dpr);
                    var c = rgb(it.c), rr = function (x, y, ww, hh, r) { g.beginPath(); g.moveTo(x + r, y); g.arcTo(x + ww, y, x + ww, y + hh, r); g.arcTo(x + ww, y + hh, x, y + hh, r); g.arcTo(x, y + hh, x, y, r); g.arcTo(x, y, x + ww, y, r); g.closePath(); };
                    rr(0.5, 0.5, cw - 1, ch - 1, R - 0.5); g.save(); g.clip();
                    var lg = g.createLinearGradient(0, 0, 0, ch); lg.addColorStop(0, css(mix(c, base, 0.26))); lg.addColorStop(1, css(mix(c, base, 0.12))); g.fillStyle = lg; g.fillRect(0, 0, cw, ch);
                    var rg = g.createRadialGradient(cw / 2, ch * 1.18, 0, cw / 2, ch * 1.18, cw * 0.6); rg.addColorStop(0, css(c, 0.78)); rg.addColorStop(0.74, css(c, 0)); g.save(); g.translate(0, 0); g.fillStyle = rg; g.fillRect(0, 0, cw, ch); g.restore();
                    var sh = g.createLinearGradient(0, 0, cw * 0.55, ch * 1.1); sh.addColorStop(0, 'rgba(255,255,255,0.2)'); sh.addColorStop(0.46, 'rgba(255,255,255,0.03)'); sh.addColorStop(0.7, 'rgba(255,255,255,0)'); g.fillStyle = sh; g.fillRect(0, 0, cw, ch);
                    var gl = g.createLinearGradient(0, ch, 0, ch - 26); gl.addColorStop(0, css(c, 0.4)); gl.addColorStop(1, css(c, 0)); g.fillStyle = gl; g.fillRect(0, ch - 26, cw, 26);   // brilho interior em baixo
                    var tl = g.createLinearGradient(0, 1, 0, 3); tl.addColorStop(0, 'rgba(255,255,255,0.4)'); tl.addColorStop(1, 'rgba(255,255,255,0)'); g.fillStyle = tl; g.fillRect(0, 1, cw, 2);   // fio claro em cima
                    g.restore(); rr(0.5, 0.5, cw - 1, ch - 1, R - 0.5); g.lineWidth = 1; g.strokeStyle = css(mix(c, [255, 255, 255], 0.52 * 0.78 + 0.22 * 0.0), 0.55); g.stroke();
                    var url = cv.toDataURL('image/png'); b.style.backgroundImage = 'url(' + url + ')'; b.classList.add('is-baked');
                    if (!saved || saved.s !== sig) saved = { s: sig, u: {} };
                    saved.u[it.c] = url; dirty = true;
                } catch (e) { b.classList.remove('is-baked'); }
            });
            if (dirty) { dirty = false; FP.ls.setJSON(KEY, saved); }
        }
        var tries = 0, waiting = 0; (function wait() { if (!list[0].b.offsetWidth && tries++ < 30) { requestAnimationFrame(wait); return; } if (root0.hasAttribute('data-ab')) { if (!waiting) { waiting = 1; afterOpening(function () { waiting = 0; paint(); }); } return; } paint(); })();
        var mq = w.matchMedia ? w.matchMedia('(min-width: 701px)') : null; if (mq && mq.addEventListener) { mq.addEventListener('change', paint); later(function () { mq.removeEventListener('change', paint); }); }
    }

    // vidro do painel: a mesma imagem do destaque, na mesma posição e escala, desfocada e escurecida UMA vez num canvas pequeno (em vez de um filtro num elemento grande, que pesava ao trocar de destaque)
    var BLUR = 22, K = 0.5, POS = { phone: 0.6, mac: 0.7 };
    function bake(bg, panel, cv, mac) {
        if (root0.hasAttribute('data-ab')) { if (!cv._wait) { cv._wait = 1; afterOpening(function () { cv._wait = 0; bake(bg, panel, cv, mac); }); } return; }
        try {
            var iw = bg.naturalWidth, ih = bg.naturalHeight, pw = panel.offsetWidth, ph = panel.offsetHeight, bw = bg.offsetWidth, bh = bg.offsetHeight; if (!iw || !pw || !bw) return;
            var pad = Math.ceil(BLUR * 2.5), sc = Math.max(bw / iw, bh / ih), ox = bg.offsetLeft + (bw - iw * sc) * (mac ? POS.mac : POS.phone), oy = bg.offsetTop + (bh - ih * sc) * 0.25;
            var px = panel.offsetLeft + panel.clientLeft - pad, py = panel.offsetTop + panel.clientTop - pad;   // canto do painel, com a margem que o desfoque também lê
            var cw = Math.max(1, Math.round(panel.clientWidth * K)), ch = Math.max(1, Math.round(panel.clientHeight * K));
            var big = document.createElement('canvas'); big.width = Math.round(cw + 2 * pad * K); big.height = Math.round(ch + 2 * pad * K);
            var g = big.getContext('2d'), live = 'filter' in g;
            if (live) g.filter = 'blur(' + (BLUR * K) + 'px) saturate(1.25)' + (mac ? ' brightness(0.7)' : '');
            else g.imageSmoothingQuality = 'high';
            g.drawImage(bg, 0, 0, iw, ih, (ox - px) * K, (oy - py) * K, iw * sc * K, ih * sc * K);
            cv.width = cw; cv.height = ch; var c = cv.getContext('2d'); c.imageSmoothingQuality = 'high';
            if (live) c.drawImage(big, pad * K, pad * K, cw, ch, 0, 0, cw, ch);
            else {   // sem filtro no canvas (WebKit antigo): desfoque por reduções e ampliações sucessivas
                var cur = big, sz = [big.width, big.height], n, step;
                for (n = 0; n < 3; n++) {   // reduz a metade 3 vezes e volta a ampliar a metade 3 vezes: cada passo é suave, sem blocos
                    step = document.createElement('canvas'); step.width = Math.max(2, Math.round(cur.width / 2)); step.height = Math.max(2, Math.round(cur.height / 2));
                    var sg = step.getContext('2d'); sg.imageSmoothingQuality = 'high'; sg.drawImage(cur, 0, 0, step.width, step.height); cur = step;
                }
                for (n = 0; n < 3; n++) {
                    step = document.createElement('canvas'); step.width = n === 2 ? sz[0] : cur.width * 2; step.height = n === 2 ? sz[1] : cur.height * 2;
                    var ug = step.getContext('2d'); ug.imageSmoothingQuality = 'high'; ug.drawImage(cur, 0, 0, step.width, step.height); cur = step;
                }
                g.clearRect(0, 0, big.width, big.height); g.drawImage(cur, 0, 0);
                c.drawImage(big, pad * K, pad * K, cw, ch, 0, 0, cw, ch);
                if (mac) { c.fillStyle = 'rgba(0,0,0,0.3)'; c.fillRect(0, 0, cw, ch); }
            }
            cv.classList.add('is-baked');
        } catch (e) { cv.remove(); }
    }

    // ---------- destaque ----------
    function hero(mac) {
        var box = el('section', 'fp-ini-hero is-loading'); box.setAttribute('aria-label', FP.t('Destaque')); box.setAttribute('aria-roledescription', 'carrossel'); box.setAttribute('data-fp', 'ini-hero');
        var N = 5, idx = -1, timer = 0, busy = 0, first = true, steps = 0, onScreen = true, touching = false, stopped = false;   // carrossel de 5: as sugestões do dia para este perfil (os destaques dos serviços ficam nas páginas deles)
        var SUG = { id: '', name: '', color: '#F2434D', fg: '#fff' }, sug = null, slides = [0, 1, 2, 3, 4].map(function () { return { s: SUG, p: null }; });
        function titulo(i) {
            if (!sug) sug = FP.sugestoesHoje ? FP.sugestoesHoje() : Promise.resolve(null);
            return sug.then(function (l) { return (l && l[i]) || null; });
        }
        var stage = el('div', 'fp-ini-stage'); box.appendChild(stage);
        var pager = el('div', 'fp-ini-pager'), pts = []; pager.setAttribute('role', 'group'); pager.setAttribute('aria-label', FP.t('Escolher destaque'));
        slides.forEach(function (sl, i) {
            var d = el('button', 'fp-ini-pg'); d.type = 'button'; var lb = FP.t('Destaque {i} de {n}: {s}', { i: i + 1, n: N, s: sl.s.name }); d.setAttribute('aria-label', lb); d.setAttribute('data-label', lb);
            d.addEventListener('click', function () { go(i, i >= idx ? 1 : -1, true); }); pts.push(d); pager.appendChild(d);
        });
        if (N > 1) box.appendChild(pager);
        function src(m) { return m.background || FP.backdrop(m.id) || ''; }
        // o JustWatch serve o mesmo fundo em vários tamanhos: fica o de 1440 também no telemóvel (o de 718 tinha de ser ampliado umas 6 vezes para encher um ecrã a 3x e ficava desfocado)
        function sized(u, n) { return u && /images\.justwatch\.com\/backdrop\/\d+\/s\d+\/img/.test(u) ? u.replace(/\/s\d+\/img/, '/s' + n + '/img') : u; }
        function shown(m) { return FP.cartazDe(m) || FP.fotoDe(m) || FP.leve(sized(src(m), w.innerWidth > 700 ? 1920 : 1440)); }
        // cartaz ao alto (telemóvel) ou, se ele falhar, a foto larga de sempre: a classe muda com a imagem que lá está
        function marca(im, m) { var u = im.getAttribute('src'), c = !!m.cz && (u === m.cz || u === FP.cartazDe(m)), s = im.closest('.fp-ini-slide'); im.classList.toggle('is-cz', c); if (s) s.classList.toggle('is-cartaz', c);
            // foto larga das sugestões (computador e tablet deitado): o ponto que deixa as caras inteiras e fora do texto, medido por tools/build-sugestoes.py
            var l = !c && m.wx >= 0 && m.wx <= 100 && w.innerWidth > 700; im.style.left = l ? -m.wx / 4 + '%' : ''; if (l) im.style.objectPosition = '50% ' + m.wy + '%'; }
        // a sugestão de cada lugar; espera pela imagem (até 4 s) para o painel não aparecer antes dela
        var hiPri = true;
        function load(i) {
            var sl = slides[i];
            if (!sl.p) sl.p = titulo(i).then(function (m) {
                if (pts[i]) { if (!m) pts[i].hidden = true; else { var lb = FP.t('Destaque {i} de {n}: {s}', { i: i + 1, n: N, s: sl.s.name || FP.nm(m) }); pts[i].setAttribute('aria-label', lb); pts[i].setAttribute('data-label', lb); } }
                if (!m || !src(m)) return null;
                return new Promise(function (res) {
                    var im = new Image(), done = false; im.className = 'fp-ini-bg'; im.alt = ''; im.draggable = false; im.decoding = 'async'; if (hiPri) { hiPri = false; im.setAttribute('fetchpriority', 'high'); }   // a primeira imagem tem prioridade; este mesmo elemento é o que fica no destaque (um só pedido por imagem)
                    sl.im = im;
                    function fin(ok) { if (!done) { done = true; res(ok === false ? null : m); } }
                    /* i === 0: o primeiro destaque do próximo arranque; o index.html pede já a imagem (preload) */ im.onload = function () { if (i === 0 && im.currentSrc === shown(m)) FP.ls.set('fp.hero0', shown(m)); fin(true); }; im.onerror = function () { if (im.src !== src(m) && src(m)) { im.src = src(m); marca(im, m); } else fin(false); }; setTimeout(function () { fin(true); }, 4000);   // se o tamanho pedido não existir, tenta a imagem original
                    im.src = shown(m);
                });
            });
            return sl.p;
        }
        function laterBtn(m) {
            var b = el('button', 'fp-ini-btn is-later'); b.type = 'button'; b.setAttribute('data-fp', 'hero-later');
            var ic = null, tx = el('span', 'fp-ini-btn-t');
            function paint() {
                var on = FP.store.inLibrary(m.id), label = on ? FP.t('Em Mais tarde') : FP.t('Mais tarde');
                b.classList.toggle('is-on', on); b.setAttribute('aria-pressed', on ? 'true' : 'false'); tx.textContent = label; b.setAttribute('aria-label', label); b.title = label;
                var nic = FP.svg(on ? ICO_CHECK : ICO_PLUS, 18, false, 2);
                if (ic) b.replaceChild(nic, ic); else b.insertBefore(nic, tx);
                ic = nic;
            }
            b.appendChild(tx); paint();
            b.addEventListener('click', function () { FP.store.setInLibrary({ id: m.id, type: m.type, name: m.name, poster: m.poster }, !FP.store.inLibrary(m.id)).catch(function () {}); });
            var off = FP.on('library', paint); b._off = off;
            return b;
        }
        var off = [], alive_ = function () { return box.isConnected; }, later_rm = null;
        // o destaque seguinte é montado e desenhado (imagem descodificada, vidro, painel) escondido, antes da troca; a troca só mostra o que já está pronto
        function build(i, m) {
            var s = slides[i].s;
            var sl = el('div', 'fp-ini-slide is-next'); sl.setAttribute('role', 'group'); sl.setAttribute('aria-roledescription', 'diapositivo'); sl.setAttribute('aria-label', (i + 1) + ' de ' + N);
            var url = src(m), small = shown(m), bg = slides[i].im;
            if (!bg) { bg = el('img', 'fp-ini-bg'); bg.alt = ''; bg.draggable = false; bg.decoding = 'async'; bg.onerror = function () { if (small !== url && bg.getAttribute('src') !== url) { bg.src = url; FP.foca(bg, m, url); marca(bg, m); } else bg.remove(); }; bg.src = small; }
            FP.foca(bg, m, bg.getAttribute('src'));
            bg.onload = function () { if (cv) bake(bg, panel, cv, mac); }; sl.appendChild(bg);   // reaproveita o elemento já carregado na pré-carga: nada é pedido duas vezes   // um só pedido por imagem, no tamanho do ecrã
            var panel = el('div', 'fp-ini-panel');
            var cv = null;
            // sem vidro em canvas (telemóvel e Mac): o texto fica diretamente sobre a imagem, com um degradê estático por baixo (css)
            var badges = el('div', 'fp-ini-badges');
            var tag;
            if (s === SUG) tag = el('span', 'fp-ini-tag is-sug', m.porque ? FP.t(m.porque.kind === 'later' ? 'Porque guardaste {a}' : 'Porque viste {a}', { a: m.porque.name }) : FP.t(m.novo ? 'Para começares' : 'Escolhido para ti'));
            else { tag = el('span', 'fp-ini-tag', FP.lang() === 'pt' ? 'Em alta ' + (ART[s.id] || 'no') + ' ' : FP.t('Em alta em') + ' '); var tsv = el('span', 'fp-ini-tag-svc', s.name); tsv.style.setProperty('--ini-fg', s.fg); tag.appendChild(tsv); }
            badges.appendChild(tag);
            if (m.type === 'movie' || m.type === 'series') badges.appendChild(el('span', 'fp-ini-badge', m.type === 'series' ? FP.t('Série') : FP.t('Filme')));
            panel.appendChild(badges);
            var nmv = FP.nm(m), len = nmv.length;
            panel.appendChild(el('h2', 'fp-ini-title' + (len > 34 ? ' is-xl' : len > 20 ? ' is-long' : ''), nmv));
            var gn = (m.g || []).slice(0, 2).map(function (k) { return FP.t(GENRE_NAMES[k]); }).filter(Boolean);
            var meta = [m.releaseInfo, m.type === 'series' ? FP.t('Série') : FP.t('Filme')].concat(gn).filter(Boolean).join(' · ');
            if (meta) panel.appendChild(el('div', 'fp-ini-meta', meta));
            var act = el('div', 'fp-ini-actions');
            var play = el('button', 'fp-ini-btn is-primary'); play.type = 'button'; play.setAttribute('data-fp', 'hero-play'); play.appendChild(FP.svg('M7 4.5v15l13-7.5z', 14, true)); play.appendChild(el('span', null, FP.t('Ver')));
            var info = el('button', 'fp-ini-btn is-info'); info.type = 'button'; info.setAttribute('data-fp', 'hero-info'); info.setAttribute('aria-label', FP.t('Detalhes')); info.title = FP.t('Detalhes'); info.appendChild(FP.svg(ICO_INFO, 18, false, 2)); info.appendChild(el('span', 'fp-ini-btn-t', FP.t('Detalhes')));
            play.addEventListener('click', function () { FP.openTitle(m, s.id); }); info.addEventListener('click', function () { FP.openTitle(m, s.id); });
            panel.querySelector('.fp-ini-title').addEventListener('click', function () { FP.openTitle(m, s.id); });   // tocar ou clicar no título abre a ficha (o botão «i» já não aparece)
            act.appendChild(play); var lb = laterBtn(m); act.appendChild(lb); act.appendChild(info); panel.appendChild(act);
            sl.appendChild(panel); sl._bake = function () { if (cv && bg.naturalWidth) bake(bg, panel, cv, mac); };
            sl._off = lb._off; sl._bg = bg; marca(bg, m); stage.appendChild(sl); if (bg.complete && bg.naturalWidth) sl._bake();
            return sl;
        }
        function show(i, m) {
            var s = slides[i].s, old = stage.querySelector('.fp-ini-slide:not(.is-next)'), sl = slides[i].sl || build(i, m), bg = sl._bg; slides[i].sl = null;
            box.style.setProperty('--ini-svc', s.color);
            if (old && old._off) old._off();
            slides.forEach(function (o, k) { if (o.sl && k !== i) { if (o.sl._off) o.sl._off(); o.sl.remove(); o.sl = null; } });   // montados e já não precisos (a pessoa foi para outro)
            sl.classList.remove('is-next');   // troca seca, sem fade (um fade de um destaque do tamanho do ecrã dava ~1 s de quadros lentos no Android): o novo fica por cima e o antigo sai quando a imagem nova está pintada
            if (old) { var gone = function () { if (old.parentNode) old.remove(); }; if (bg.complete && bg.naturalWidth) requestAnimationFrame(function () { requestAnimationFrame(gone); }); else { bg.addEventListener('load', function () { requestAnimationFrame(gone); }); setTimeout(gone, 1500); } }
            for (var k = 0; k < pts.length; k++) { pts[k].classList.toggle('is-on', k === i); pts[k].setAttribute('aria-current', k === i ? 'true' : 'false'); }
            if (first) { first = false; }
            if (!box._ro && w.ResizeObserver) { var rw = 0; box._ro = new ResizeObserver(function () { var t = box.offsetWidth * 10000 + box.offsetHeight; if (t !== rw) { rw = t; [].forEach.call(stage.querySelectorAll('.fp-ini-slide'), function (c) { if (c._bake) c._bake(); }); } }); box._ro.observe(box); }   // a janela mudou de tamanho: o vidro refaz-se uma vez
        }
        function go(i, dir, user) {
            var tries = 0, my = ++busy;
            if (user) restart();
            (function next(j) {
                j = (j + N) % N;
                load(j).then(function (m) {
                    if (my !== busy) return;
                    if (!m) {
                        if (++tries < N) next(j + (dir || 1));
                        else { box.classList.remove('is-loading'); box.classList.add('is-empty'); stage.replaceChildren(emptyHero()); }
                        return;
                    }
                    idx = j; box.classList.remove('is-loading'); show(j, m);
                    var nx = (j + (dir || 1) + N) % N;   // prepara já o seguinte, fora do quadro da troca
                    load(nx).then(function (m2) { setTimeout(function () { if (my === busy && m2 && alive_() && !slides[nx].sl && idx !== nx) slides[nx].sl = build(nx, m2); }, 300); });
                });
            })(i);
        }
        function emptyHero() { var p = el('div', 'fp-ini-panel'); p.appendChild(el('span', 'fp-ini-tag', 'FramePlay')); p.appendChild(el('h2', 'fp-ini-title', FP.t('Escolhe um serviço'))); return p; }
        // roda de 8 em 8 s; no telemóvel e no tablet pára depois de uma volta inteira (volta ao primeiro e fica) e um toque pede uma volta nova; no Mac e no Windows não pára. Só há relógio com o destaque
        // à vista: escondida a janela ou fora do ecrã, não há temporizador nenhum (retoma ao voltar). Quieto com o rato em cima dos botões do destaque (não da imagem, que enche a janela: o rato estava sempre em cima e nunca mudava; no toque o :hover fica preso
        // no último sítio tocado e parava o destaque para sempre), o dedo em baixo, o foco do teclado ou o menu aberto.
        var reduced = function () { return w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches; };
        var canHover = w.matchMedia ? w.matchMedia('(hover: hover)') : null;
        function kbdFocus() { try { return !!box.querySelector(':focus-visible'); } catch (e) { return box.contains(document.activeElement); } }   // só o foco do teclado (um toque num botão deixa-o focado e parava o destaque)
        function held() { return touching || (canHover && canHover.matches && !!box.querySelector('.fp-ini-actions:hover')) || kbdFocus() || !!document.querySelector('.fp-ini-top .fp-menu:not([hidden])'); }
        function arm() {
            clearTimeout(timer); timer = 0;
            if (N < 2 || stopped || (steps >= N && !(canHover && canHover.matches)) || reduced() || document.hidden || !onScreen || !box.isConnected) return;
            timer = setTimeout(function () {
                timer = 0;
                if (!box.isConnected) return;
                if (!held()) { steps++; go(idx + 1, 1, false); }
                arm();
            }, 8000);
        }
        function restart() { steps = 0; arm(); }
        var diaIni = FP.today(), aoAlto = w.innerHeight > w.innerWidth * 1.1;
        function refaz() { slides.forEach(function (o, k) { if (o.sl) { if (o.sl._off) o.sl._off(); o.sl.remove(); } o.sl = o.p = o.im = null; o.s = SUG; if (pts[k]) pts[k].hidden = false; }); go(Math.max(0, idx), 1, true); }
        // o tablet rodou: ao alto é o cartaz, deitado é a foto larga
        var onGira = function () { var a = w.innerHeight > w.innerWidth * 1.1; if (a !== aoAlto) { aoAlto = a; if (w.innerWidth > 700 || w.innerHeight > 700) refaz(); } };
        w.addEventListener('resize', onGira);
        var onVis = function () {
            if (!document.hidden && FP.today() !== diaIni && box.isConnected) {   // a app ficou aberta de um dia para o outro: sugestões novas
                diaIni = FP.today(); sug = null; idx = 0; refaz();
            }
            arm();
        };
        document.addEventListener('visibilitychange', onVis);
        // «Reduzir movimento» (A11): o destaque não roda sozinho; se a preferência mudar com a página aberta, o relógio pára ou volta logo
        var rmq = w.matchMedia ? w.matchMedia('(prefers-reduced-motion: reduce)') : null;
        if (rmq && rmq.addEventListener) { rmq.addEventListener('change', onVis); later_rm = function () { rmq.removeEventListener('change', onVis); }; }
        var heroIO = null;
        if ('IntersectionObserver' in w) { heroIO = new IntersectionObserver(function (es) { onScreen = es[es.length - 1].isIntersecting; arm(); }, { threshold: 0.1 }); heroIO.observe(box); }
        // deslizar com o dedo: para o lado muda de destaque; para cima/baixo continua a rolar a página
        var sx = 0, sy = 0, down = false, swiped = 0;
        box.addEventListener('pointerdown', function (e) { if (e.pointerType === 'mouse') return; down = true; touching = true; sx = e.clientX; sy = e.clientY; }, { passive: true });
        var lift = function () { touching = false; };
        box.addEventListener('pointerup', lift, { passive: true });
        box.addEventListener('pointerup', function (e) {
            if (!down) return; down = false;
            var dx = e.clientX - sx, dy = e.clientY - sy;
            if (Math.abs(dx) > 40 && Math.abs(dx) > Math.abs(dy) * 1.2) { swiped = Date.now(); go(idx + (dx < 0 ? 1 : -1), dx < 0 ? 1 : -1, true); }
        }, { passive: true });
        box.addEventListener('pointercancel', function () { down = false; touching = false; }, { passive: true });
        box.addEventListener('click', function (e) { if (Date.now() - swiped < 400) { e.preventDefault(); e.stopPropagation(); } }, true);
        go(0, 1, false); restart();
        box._stop = function () { stopped = true; clearTimeout(timer); timer = 0; steps = N; if (later_rm) later_rm(); document.removeEventListener('visibilitychange', onVis); w.removeEventListener('resize', onGira); if (heroIO) heroIO.disconnect(); if (box._ro) box._ro.disconnect(); busy++; slides.forEach(function (o) { if (o.sl && o.sl._off) o.sl._off(); }); var cur = stage.querySelector('.fp-ini-slide:not(.is-next)'); if (cur && cur._off) cur._off(); };
        return box;
    }
})(window);
