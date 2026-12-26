// Janela de fontes "Cartões por qualidade" (telemóvel e Mac/computador; a TV tem a sua em SourcePicker.java).
// Cabeçalho com o título e "Tocar a melhor"; por baixo uma fila por qualidade (4K, 1080p, 720p, Outras) de cartões que se arrastam para o lado.
// As fontes chegam aos poucos (um addon de cada vez): cada uma entra no grupo certo SEM recriar os cartões que já lá estão e sem mexer no que o
// utilizador está a tocar, a apontar com o rato ou com o foco (âncora: o cartão e a fila ficam exatamente onde estavam).
// Regras de interpretação/ordem: ui/js/fontes.js (iguais às da TV). Desenho: css/fontes.css.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, F = FP.fontes;
    var BUSY_MS = 1500, GAP_MAX = 2000, CHUNK = 8;
    var reduce = w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches;

    function plural(n) { return n === 1 ? FP.t('1 fonte') : FP.t('{n} fontes', { n: n }); }
    // as linhas de F.* (as da TV, em português) mostram-se na língua escolhida: cada pedaço separado por « · » passa por FP.t (o que não se conhece fica como está)
    function tm(t) { return FP.lang() === 'en' ? String(t || '').replace(/(\d),(\d)/g, '$1.$2') : t; }   // tamanho com vírgula decimal (18,4 GB): em inglês, ponto
    function tl(t) { return String(t || '').split(' · ').map(function (x) { return FP.t(x); }).join(' · '); }

    // o: { root, title, sub, backdrop, onPick(st), onClose(), onAddons() }  ->  { update(list, done), setNotice(text), destroy() }
    FP.fontesView = function (o) {
        var root = o.root, dead = false, prevFocus = document.activeElement;
        var entries = new Map();            // stream -> { it, node }
        var groupsBy = {};                  // qualidade -> { sec, count, row, prev, next }
        var best = null, done = false, pending = null, notice = '', firstFocused = false, rafId = 0, deferT = 0, deferSince = 0;
        var pointerDown = false, lastScroll = 0, lastInput = 0, hoverCard = null, touchCard = null, touchT = 0;
        var ro = null, bodySt = 0, sortPhase = 0, sortT = 0, sortRaw = null, sortedSet = new Set();   // posições de rolagem conhecidas pelos eventos (ler scrollLeft/scrollTop a cada atualização obrigava a calcular o layout)

        // ---------- estrutura (uma vez) ----------
        root.replaceChildren();
        var panel = el('div', 'fp-fs-panel'); panel.setAttribute('role', 'dialog'); panel.setAttribute('aria-modal', 'true'); panel.setAttribute('aria-label', FP.t('Escolher fonte'));
        if (o.backdrop) {
            var bg = el('img', 'fp-fs-bg'); bg.alt = ''; bg.setAttribute('aria-hidden', 'true'); bg.decoding = 'async'; bg.onload = function () { bg.classList.add('is-ready'); }; bg.onerror = function () { bg.remove(); }; bg.src = o.backdrop;
            panel.appendChild(bg);
        }
        panel.appendChild(el('div', 'fp-fs-shade'));
        var head = el('header', 'fp-fs-head');
        head.appendChild(el('span', 'fp-fs-kicker', FP.t('Escolher fonte')));
        var close = el('button', 'fp-fs-close'); close.type = 'button'; close.setAttribute('aria-label', FP.t('Fechar')); close.setAttribute('data-fp', 'fs-close');
        close.appendChild(FP.svg(FP.ICON.close, 22, false, '2.4')); close.addEventListener('click', function () { o.onClose(); });
        head.appendChild(close);
        F.setAudioPref(FP.profiles ? FP.profiles.audioLang() : FP.settings.get('audioLang') || '');   // língua do áudio do perfil em uso (Definições): as fontes com ela vão à frente
        F.setTitle(o.title);   // desempate por "outra versão" (marca no nome que o título não traz)
        var h1 = el('h1', 'fp-fs-title'); h1.appendChild(el('span', 'fp-fs-name', o.title || FP.t('Fontes')));
        if (o.sub) h1.appendChild(el('span', 'fp-fs-sub', o.sub));
        head.appendChild(h1);
        var bestBtn = el('button', 'fp-fs-best is-off'); bestBtn.type = 'button'; bestBtn.setAttribute('data-fp', 'best'); bestBtn.setAttribute('aria-disabled', 'true');
        bestBtn.appendChild(FP.svg(FP.ICON.play, 20, true)); bestBtn.appendChild(el('span', null, FP.t('Tocar a melhor')));
        bestBtn.addEventListener('click', function () { if (best) choose(best, true); });
        head.appendChild(bestBtn);
        panel.appendChild(head);
        // «em uso» noutro aparelho (emuso.js): aviso por cima das fontes e cartões marcados; um Real-Debrid ocupado não abre (o TorBox cheio pede confirmação)
        var banner = el('div', 'fp-fs-inuse'); banner.setAttribute('role', 'alert'); banner.hidden = true; panel.appendChild(banner);
        var busyKey = '', lastRaw = null, confirmEl = null, touched = false, asking = false;
        F.setBusy({});
        function askUse() { FP.emUso.fetch().then(function (s) { if (!dead) setUse(s); }); }
        var useT = setInterval(askUse, 25000);   // quando o outro aparelho acaba, a janela desbloqueia sozinha
        function setUse(s) {
            banner.textContent = s.banner; banner.hidden = !s.banner;
            var k = Object.keys(s.busy).sort().join();
            if (k === busyKey) return;
            busyKey = k; F.setBusy(s.busy);
            entries.forEach(function (en) { if (en.node) paintUse(en.node, en.it); });
            if (lastRaw) { if (!touched) { firstFocused = false; var a = document.activeElement; if (a && root.contains(a) && a.classList.contains('fp-fs-card')) a.blur(); hoverCard = touchCard = null; } pending = lastRaw; schedule(); }
        }
        function stateHtml(it) {
            var state = F.stateLabel(it), bolt = /^⚡/.test(state);
            return F.inUse(it) ? esc(FP.t('Em uso')) : (bolt ? BOLT : '') + esc(FP.t(state.replace(/^⚡\s*/, '')));
        }
        function paintUse(node, it) {
            var used = F.inUse(it);
            node.classList.toggle('is-inuse', used);
            node.querySelector('.fp-fs-state').innerHTML = stateHtml(it);
            node.setAttribute('aria-label', node.getAttribute('data-label') + (used ? ', ' + FP.t('Em uso') : ''));
        }
        // um Real-Debrid não abre enquanto outro aparelho o usa: pergunta-se outra vez nesse momento (a informação da janela pode ter até 25 s)
        function choose(it, isBest) {
            if (confirmEl || asking) return;
            if (it.service !== 'RD') {
                if (F.inUse(it)) dialog(FP.emUso.confirmText(), function () { pickSt(it); }); else pickSt(it);
                return;
            }
            asking = true;
            FP.emUso.fresh().then(function (s) {
                asking = false; if (dead) return;
                setUse(s);
                if (!s.busy.RD) { pickSt(it); return; }
                // «Tocar a melhor»: a informação nova pode ter posto outra à frente
                var other = isBest ? F.best(Array.from(entries.values(), function (en) { return en.it; }).filter(audOk)) : null;
                if (other && other.service !== 'RD' && !F.inUse(other)) pickSt(other); else dialog(s.banner);
            });
        }
        // com «yes» é uma confirmação (Cancelar / Continuar); sem ele, só um aviso com «OK»
        function dialog(text, yes) {
            var back = document.activeElement;
            var box = confirmEl = el('div', 'fp-fs-confirm'), card = el('div', 'fp-fs-confirm-box'); card.setAttribute('role', 'alertdialog'); card.setAttribute('aria-modal', 'true');
            card.appendChild(el('p', null, text));
            var row = el('div', 'fp-fs-confirm-row'), no = el('button', 'fp-fs-confirm-no', FP.t(yes ? 'Cancelar' : 'OK')), ok = yes ? el('button', 'fp-fs-confirm-yes', FP.t('Continuar')) : null;
            no.type = 'button'; row.appendChild(no); if (ok) { ok.type = 'button'; row.appendChild(ok); } card.appendChild(row); box.appendChild(card); panel.appendChild(box);
            function shut() { confirmEl = null; box.remove(); document.removeEventListener('keydown', key, true); }
            function cancel() { shut(); if (back && back.isConnected) back.focus(); }
            function key(e) {
                if (!box.isConnected) { document.removeEventListener('keydown', key, true); return; }
                if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); cancel(); }
                else if (/^Arrow|^Tab$/.test(e.key)) { e.preventDefault(); e.stopPropagation(); (ok && document.activeElement === no ? ok : no).focus(); }
            }
            document.addEventListener('keydown', key, true);
            no.addEventListener('click', cancel);
            if (ok) ok.addEventListener('click', function () { shut(); yes(); });
            box.addEventListener('click', function (e) { if (e.target === box) shut(); });
            no.focus();
        }
        // ---------- filtro pela língua do áudio: «Todos» e só as línguas que estas fontes têm, com quantas são. A escolha fica para o perfil (e o leitor abre nessa língua) ----------
        var AUD_K = 'fp.fsaud.' + ((FP.profiles && FP.profiles.id()) || ''), aud = String(FP.ls.get(AUD_K) || ''), audSig = '', audHave = {};
        var NOME = { 'PT': 'Português', 'PT-BR': 'Português (Brasil)', 'EN': 'Inglês', 'DE': 'Alemão', 'FR': 'Francês', 'ES': 'Espanhol', 'IT': 'Italiano', 'JA': 'Japonês', 'KO': 'Coreano', 'HI': 'Hindi', 'RU': 'Russo', 'Multi': 'Várias línguas' };
        var bar = el('div', 'fp-fs-aud'); bar.setAttribute('role', 'radiogroup'); bar.setAttribute('aria-label', FP.t('Língua do áudio')); bar.hidden = true; panel.appendChild(bar);
        function audOk(it) { return !aud || it.langs.indexOf(aud) >= 0; }
        function audSet(c) {
            if (c === aud) return;
            aud = c; audSig = ''; if (c) FP.ls.set(AUD_K, c); else FP.ls.del(AUD_K);
            entries.forEach(function (en) { if (!audOk(en.it)) { if (en.node) { en.node.remove(); en.node = null; } en.ok = false; } });
            hoverCard = touchCard = null; clearTimeout(sortT); sortPhase = 0; sortRaw = null; body.scrollTop = 0;
            Object.keys(groupsBy).forEach(function (k) { groupsBy[k].row.classList.remove('is-sort'); groupsBy[k].row.scrollLeft = 0; });
            if (lastRaw) { pending = lastRaw; schedule(); } drawAud();
        }
        // conta as fontes de cada língua (as que se mostram: 4K e 1080p); a escolhida fica sempre à vista enquanto se procura
        function audCount(items, isDone) {
            var h = {}; F.visible(items, isDone).forEach(function (it) { it.langs.forEach(function (c) { h[c] = (h[c] || 0) + 1; }); }); audHave = h;
            if (isDone && aud && !h[aud]) { notFound = aud; aud = ''; } else if (aud) notFound = '';
            drawAud();
        }
        var notFound = '';   // a língua guardada não existe neste título: mostram-se todas, e diz-se
        function drawAud() {
            var pref = F.audioPref(), rank = function (c) { return c === aud ? 0 : pref && (c.toLowerCase() === pref || (pref === 'pt' && c === 'PT-BR')) ? 1 : c === 'Multi' ? 3 : 2; };
            var cs = Object.keys(audHave); if (aud && cs.indexOf(aud) < 0) cs.push(aud);
            // a ordem não muda enquanto se procura: as que chegam vão para o fim (nada foge debaixo do dedo)
            var old = [].map.call(bar.querySelectorAll('.fp-fs-ac'), function (b) { return b.dataset.v; }).filter(function (c) { return cs.indexOf(c) >= 0; });
            cs = old.concat(cs.filter(function (c) { return old.indexOf(c) < 0; }).sort(function (a, b) { return rank(a) - rank(b) || (audHave[b] || 0) - (audHave[a] || 0); }));
            var sig = aud + '|' + notFound + '|' + cs.map(function (c) { return c + (audHave[c] || 0); }).join(); if (sig === audSig) return; audSig = sig;
            bar.hidden = !cs.length || (cs.length === 1 && !aud && !notFound);
            var had = document.activeElement && bar.contains(document.activeElement) ? document.activeElement.dataset.v : null;
            bar.replaceChildren(el('span', 'fp-fs-al', FP.t('Áudio')));
            [''].concat(cs).forEach(function (c) {
                var on = c === aud, b = el('button', 'fp-fs-ac' + (on ? ' is-on' : ''), c ? FP.t(NOME[c] || c) : FP.t('Todos')); b.type = 'button'; b.dataset.v = c; b.setAttribute('data-fp', 'fs-aud'); b.setAttribute('role', 'radio'); b.setAttribute('aria-checked', on ? 'true' : 'false'); if (!c) b.classList.add('is-todos');
                if (c && audHave[c]) b.appendChild(el('i', null, String(audHave[c])));
                b.addEventListener('click', function () { notFound = ''; audSet(on ? '' : c); });
                bar.appendChild(b); if (had === c) b.focus({ preventScroll: true });
            });
            if (notFound) bar.appendChild(el('span', 'fp-fs-an', FP.t('Sem fontes em {a}: mostram-se todas', { a: FP.t(NOME[notFound] || notFound) })));
        }
        function pickSt(it) { FP.audioFiltro = aud && aud !== 'Multi' ? aud.slice(0, 2).toLowerCase() : ''; o.onPick(it.st); }   // o leitor abre já nesta língua, se a fonte trouxer várias

        var body = el('div', 'fp-fs-body'); body.tabIndex = -1;
        var groupsEl = el('div', 'fp-fs-groups'); body.appendChild(groupsEl);
        var status = el('div', 'fp-fs-status'); status.setAttribute('role', 'status'); body.appendChild(status);
        panel.appendChild(body); root.appendChild(panel);

        // ---------- cartões ----------
        function esc(t) { return String(t).replace(/[&<>"]/g, function (c) { return c === '&' ? '&amp;' : c === '<' ? '&lt;' : c === '>' ? '&gt;' : '&quot;'; }); }
        var BOLT = '<svg class="fp-fs-bolt" viewBox="0 0 24 24" width="14" height="14" aria-hidden="true"><path d="M13 3L5 13.5h6L10 21l8-10.5h-6z"/></svg>';
        function makeCard(it) {
            var b = el('button', 'fp-fs-card' + (it.cached ? ' is-ready' : '') + (reduce ? '' : ' is-new')); b.type = 'button'; b.setAttribute('data-fp', 'source');
            var svc = F.serviceName(it.service), kind = F.kindLine(it), meta = tm(F.metaLine(it, it.langs.length > 0)), state = F.stateLabel(it), bolt = /^⚡/.test(state), lg = F.langLine(it);
            var shownState = FP.t(state.replace(/^⚡\s*/, '')), shownKind = kind === 'Sem detalhes' ? '' : tl(kind);   // «Sem detalhes» não diz nada: a linha desaparece (as regras de F.* são as da TV e não mudam)
            var shownLang = lg ? FP.t('Áudio') + ' ' + lg : '';   // a língua do áudio ("Áudio DE/EN"); sem informação, sem etiqueta
            // um só innerHTML (textos escapados): bem mais barato do que criar 6 nós por cartão quando chegam dezenas de fontes
            b.innerHTML = '<span class="fp-fs-ctop"><span class="fp-fs-addon">' + esc(it.addon || FP.t('Fonte')) + '</span><span class="fp-fs-state">' + (bolt ? BOLT : '') + esc(shownState) + '</span></span>' +
                (shownKind ? '<span class="fp-fs-kind">' + esc(shownKind) + '</span>' : '') + (shownLang ? '<span class="fp-fs-lang">' + esc(shownLang) + '</span>' : '') + '<span class="fp-fs-meta">' + esc([svc, meta].filter(Boolean).join(' · ')) + '</span>';
            b.setAttribute('data-label', [svc, it.addon, tl(F.groupOf(it.gRank)), shownState, shownKind, shownLang, meta].filter(Boolean).join(', '));
            paintUse(b, it);
            b.addEventListener('click', function () { choose(it); });   // sempre ESTA fonte (não a posição, que muda quando chegam outras)
            if (!reduce) b.addEventListener('animationend', function () { b.classList.remove('is-new'); });
            return b;
        }
        function makeGroup(g) {
            var sec = el('section', 'fp-fs-group'); sec.setAttribute('data-rank', String(g.rank));
            var hd = el('div', 'fp-fs-ghead'), lab = el('h2', 'fp-fs-glabel', tl(g.label)), count = el('span', 'fp-fs-gcount');
            hd.appendChild(lab); hd.appendChild(count); sec.appendChild(hd);
            var wrap = el('div', 'fp-fs-wrap'), row = el('div', 'fp-fs-row');
            var ph = el('div', 'fp-fs-skr'); ph.setAttribute('aria-hidden', 'true'); for (var c = 0; c < 3; c++) ph.appendChild(el('div', 'fp-fs-skc'));   // lugar reservado enquanto se procura: a fila não muda de sítio quando as fontes chegam
            var prev = navBtn('prev', row), next = navBtn('next', row);
            wrap.appendChild(prev); wrap.appendChild(ph); wrap.appendChild(row); wrap.appendChild(next); sec.appendChild(wrap);
            row.addEventListener('scroll', function () { lastScroll = Date.now(); gr.sl = row.scrollLeft; navState(gr); trimSoon(); }, { passive: true });
            var gr = { sec: sec, count: count, row: row, ph: ph, prev: prev, next: next, n: -1, sl: 0 };
            if (typeof ResizeObserver === 'function') { if (!ro) ro = new ResizeObserver(function (es) { es.forEach(function (e) { var r = e.target.__gr; if (r) navState(r); }); }); row.__gr = gr; ro.observe(row); }
            return gr;
        }
        function navBtn(dir, row) {
            var b = el('button', 'fp-fs-nav is-' + dir); b.type = 'button'; b.tabIndex = -1; b.setAttribute('aria-hidden', 'true'); b.setAttribute('data-fp', 'fs-' + dir);
            b.appendChild(FP.svg(dir === 'prev' ? FP.ICON.back : 'M9 5l7 7-7 7', 20, false, '2.6'));
            b.addEventListener('click', function () { row.scrollBy({ left: (dir === 'prev' ? -1 : 1) * Math.max(240, row.clientWidth * 0.8), behavior: reduce ? 'auto' : 'smooth' }); });
            return b;
        }
        function navState(gr) {
            var r = gr.row, more = r.scrollWidth > r.clientWidth + 2 && r.scrollLeft + r.clientWidth < r.scrollWidth - 2, less = r.scrollLeft > 2;
            gr.sec.setAttribute('data-more', more ? '1' : '0'); gr.sec.setAttribute('data-less', less ? '1' : '0');
        }
        function navAll() {   // primeiro lê tudo, depois escreve (ler e escrever às voltas obrigava a recalcular o layout por fila)
            var ks = Object.keys(groupsBy), v = ks.map(function (k) { var r = groupsBy[k].row; return [r.scrollWidth > r.clientWidth + 2 && r.scrollLeft + r.clientWidth < r.scrollWidth - 2, r.scrollLeft > 2]; });
            ks.forEach(function (k, i) { var sec = groupsBy[k].sec; sec.setAttribute('data-more', v[i][0] ? '1' : '0'); sec.setAttribute('data-less', v[i][1] ? '1' : '0'); });
        }

        // ---------- âncoras: o que o utilizador toca/aponta/foca não se mexe ----------
        function cardIn(n) { return n && n.isConnected && root.contains(n) && n.classList.contains('fp-fs-card') ? n : null; }
        function pinned() {   // o cartão que manda: foco; com o dedo em baixo, o do dedo; depois o do rato; por fim o último tocado (ainda recente)
            var a = document.activeElement;
            return cardIn(a && a.classList && a.classList.contains('fp-fs-card') ? a : null) || (pointerDown && cardIn(touchCard)) || cardIn(hoverCard) || cardIn(touchCard);
        }
        function snapshot() {
            var pin = pinned(), snap = { pin: pin, rows: [], sec: null };
            if (!pin && !bodySt && !Object.keys(groupsBy).some(function (k) { return groupsBy[k].sl > 0; })) return snap;   // nada seguro nem rolado: não há o que ancorar (e nenhum layout a calcular)
            var bt = body.getBoundingClientRect().top;
            Object.keys(groupsBy).forEach(function (k) {
                var gr = groupsBy[k], a = null;
                if (pin && pin.parentNode === gr.row) a = pin;
                else if (gr.sl > 0) { var rr = gr.row.getBoundingClientRect(), kids = gr.row.children; for (var i = 0; i < kids.length; i++) if (kids[i].getBoundingClientRect().right > rr.left + 1) { a = kids[i]; break; } }
                if (a) snap.rows.push({ row: gr.row, a: a, x: a.getBoundingClientRect().left });
            });
            var sa = null;
            if (pin) sa = pin.closest('.fp-fs-group');
            else if (bodySt > 0) { var secs = groupsEl.children; for (var j = 0; j < secs.length; j++) if (secs[j].getBoundingClientRect().bottom > bt + 1) { sa = secs[j]; break; } }
            if (sa) snap.sec = { n: sa, y: sa.getBoundingClientRect().top };
            return snap;
        }
        function restore(snap) {
            snap.rows.forEach(function (r) {
                if (!r.a.isConnected) return;
                var d = r.a.getBoundingClientRect().left - r.x;
                if (Math.abs(d) <= 0.5) return;
                var row = r.row, want = row.scrollLeft + d;
                room(row, '--tail', function () { return row.scrollWidth - row.clientWidth; }, want);   // a fila era mais curta que o ecrã: dá espaço para o cartão ficar no mesmo sítio
                row.scrollLeft = want;
            });
            if (snap.sec && snap.sec.n.isConnected) {
                var dy = snap.sec.n.getBoundingClientRect().top - snap.sec.y;
                if (Math.abs(dy) > 0.5) {
                    var wantY = body.scrollTop + dy;
                    room(groupsEl, '--vtail', function () { return body.scrollHeight - body.clientHeight; }, wantY);
                    body.scrollTop = wantY;
                }
            }
            if (snap.pin && snap.pin.isConnected && document.activeElement !== snap.pin && snap.hadFocus) { try { snap.pin.focus({ preventScroll: true }); } catch (e) {} }
        }
        // aumenta o espaço de reserva até a rolagem máxima chegar a "want" (o conteúdo pode ser mais curto que o ecrã: 2 voltas chegam)
        function room(node, prop, maxFn, want) {
            for (var i = 0; i < 3; i++) {
                var gap = want - maxFn();
                if (gap <= 0.5) return;
                node.style.setProperty(prop, Math.ceil((parseFloat(node.style.getPropertyValue(prop)) || 0) + gap) + 'px');
            }
        }
        // quando já não há nada seguro (sem foco, rato ou dedo), o espaço extra sai se o utilizador não precisar dele para a posição em que está
        var trimT = 0;
        function trimSoon() { clearTimeout(trimT); trimT = setTimeout(trim, 400); }
        function trim() {
            if (dead || pinned() || pointerDown) return;
            Object.keys(groupsBy).forEach(function (k) {
                var r = groupsBy[k].row, t = parseFloat(r.style.getPropertyValue('--tail')) || 0;
                if (t && r.scrollLeft <= r.scrollWidth - t - r.clientWidth) r.style.removeProperty('--tail');
            });
            var v = parseFloat(groupsEl.style.getPropertyValue('--vtail')) || 0;
            if (v && body.scrollTop <= body.scrollHeight - v - body.clientHeight) groupsEl.style.removeProperty('--vtail');
        }

        // ---------- atualização ----------
        function busy() { return pointerDown || Date.now() - lastScroll < 120; }
        function schedule() {
            if (dead || rafId || deferT) return;
            if (busy() && (deferSince || (deferSince = Date.now())) && Date.now() - deferSince < GAP_MAX) { deferT = setTimeout(function () { deferT = 0; schedule(); }, 90); return; }
            deferSince = 0;
            rafId = w.requestAnimationFrame(function () { rafId = 0; if (!dead) apply(); });
        }
        function apply() {
            if (sortPhase === 1) return;   // as filas estão tapadas a ser arrumadas: o que chegar espera pelo fim
            var raw = pending; if (!raw) return;
            var seen = new Set(), cur = [], all = [], secs;
            raw.list.forEach(function (st) {
                if (!F.usable(st)) return;
                var en = entries.get(st); if (!en) { en = { it: F.parse(st), node: null, ok: false }; entries.set(st, en); }
                seen.add(st); all.push(en);
            });
            // secções 4K e 1080p, as 5 melhores de cada; 720p e abaixo só aparecem se não houver mais nada (e só quando a procura acabou: não aparecem para desaparecer logo a seguir)
            audCount(all.map(function (en) { return en.it; }), raw.done);
            if (aud) all = all.filter(function (en) { return audOk(en.it); });
            secs = F.sections(all.map(function (en) { return en.it; }), raw.done);
            var vis = new Set(); secs.forEach(function (sc) { sc.items.forEach(function (it) { vis.add(it); }); });
            // enquanto procura, o que já está à vista não sai (nada se mexe debaixo dos olhos); só no fim ficam as 5 melhores de cada secção (a fila arruma-se tapada, como antes)
            if (!raw.done) all.forEach(function (en) { if (en.ok && F.high(en.it) && !vis.has(en.it)) { var ss = secs.filter(function (sc) { return sc.rank === F.secRank(en.it); })[0]; if (ss) { ss.items = ss.items.concat([en.it]); vis.add(en.it); } } });
            // o cartão em que o utilizador está (foco, rato ou dedo) não desaparece nem que chegue uma fonte melhor que o tire das 5 primeiras: fica no fim da secção até largar
            var pn = pinned(), pe = pn && all.filter(function (en) { return en.node === pn; })[0];
            if (pe && !vis.has(pe.it)) { var ps = secs.filter(function (sc) { return sc.rank === F.secRank(pe.it); })[0]; if (ps) { ps.items = ps.items.concat([pe.it]); vis.add(pe.it); } }
            all.forEach(function (en) { if (vis.has(en.it)) cur.push(en); else { if (en.node) { en.node.remove(); en.node = null; } en.ok = false; } });
            entries.forEach(function (en, st) { if (!seen.has(st)) { if (en.node) en.node.remove(); entries.delete(st); } });
            // as fontes novas entram aos poucos (as melhores primeiro): dezenas de cartões de uma vez seriam uma tarefa longa
            var fresh = cur.filter(function (en) { return !en.ok; });
            fresh.sort(function (x, y) { return F.compareBest(y.it, x.it); });
            fresh.slice(0, CHUNK).forEach(function (en) { en.ok = true; });
            var more = fresh.length > CHUNK;
            if (more) { if (!rafId) rafId = w.requestAnimationFrame(function () { rafId = 0; if (!dead) apply(); }); } else pending = null;   // o resto da mesma chegada segue sem nova espera
            done = raw.done && !more;
            var shown = cur.filter(function (en) { return en.ok; });
            var byIt = new Map(); shown.forEach(function (en) { byIt.set(en.it, en); });
            var items = shown.map(function (en) { return en.it; });
            best = F.best(cur.map(function (en) { return en.it; }));
            var inShown = new Set(items), groups = secs.map(function (sc) { return { rank: sc.rank, label: sc.label, total: sc.total, items: sc.items.filter(function (it) { return inShown.has(it); }) }; }).filter(function (g) { return g.items.length; });
            if (!done) [4, 3].forEach(function (r) { if (!groups.some(function (g) { return g.rank === r; })) groups.push({ rank: r, label: F.groupOf(r), items: [] }); });   // enquanto procura: 4K e 1080p com lugar reservado
            groups.sort(function (a, b) { return b.rank - a.rank; });

            // Enquanto procura, as fontes novas entram no fim da fila (nada do que se vê muda de sítio). Só no fim a fila fica por ordem de qualidade:
            // se alguma tem de mudar, tapa-se (esmorece), arruma-se e destapa-se, em vez de os cartões saltarem à vista.
            if (done && sortPhase === 0 && groups.some(function (g) {
                var gr = groupsBy[g.rank]; if (!gr) return false;
                return g.items.some(function (it, i) { var nd = byIt.get(it).node, cur = gr.row.children[i]; return cur && cur !== nd; });
            })) {
                pending = raw; sortRaw = raw; done = false; sortPhase = 1; sortedSet = new Set();
                Object.keys(groupsBy).forEach(function (k) { groupsBy[k].row.classList.add('is-sort'); });
                clearTimeout(sortT); sortT = setTimeout(function () { sortPhase = 2; schedule(); }, reduce ? 0 : 170);
                return;
            }
            if (sortPhase === 2 && !sortedSet.size && groups.length) sortedSet.add(groups[0].rank);   // arruma-se uma fila por quadro (tudo de uma vez era um quadro lento)
            var snap = snapshot(), act = document.activeElement; snap.hadFocus = !!(snap.pin && act === snap.pin);
            var want = {}; groups.forEach(function (g) { want[g.rank] = 1; });
            Object.keys(groupsBy).forEach(function (k) { if (!want[k]) { groupsBy[k].sec.remove(); if (ro) ro.unobserve(groupsBy[k].row); delete groupsBy[k]; } });
            groups.forEach(function (g, gi) {
                var gr = groupsBy[g.rank] || (groupsBy[g.rank] = makeGroup(g));
                var ref = groupsEl.children[gi]; if (ref !== gr.sec) groupsEl.insertBefore(gr.sec, ref || null);
                if (gr.n !== g.items.length || gr.t !== g.total) { gr.n = g.items.length; gr.t = g.total; gr.count.textContent = gr.n ? (g.total > gr.n ? FP.t('{n} de {t} fontes', { n: gr.n, t: g.total }) : plural(gr.n)) : FP.t('a procurar…'); gr.row.hidden = !gr.n; gr.ph.hidden = !!gr.n; }
                var nodes = g.items.map(function (it) { var en = byIt.get(it); if (!en.node) en.node = makeCard(it); return en.node; });
                if (!done || (sortPhase === 2 && !sortedSet.has(g.rank))) {   // a procurar: os que já estão ficam onde estão, os novos vão para o fim
                    var inG = new Set(nodes), kept = Array.prototype.filter.call(gr.row.children, function (c) { return inG.has(c); }), ks = new Set(kept);
                    nodes = kept.concat(nodes.filter(function (nd) { return !ks.has(nd); }));
                }
                nodes.forEach(function (nd, ci) { var rc = gr.row.children[ci]; if (rc !== nd) gr.row.insertBefore(nd, rc || null); });
                while (gr.row.children.length > nodes.length) gr.row.lastChild.remove();
            });
            // botão e estado (a linha de "a procurar" muda a altura: faz parte da mesma operação para a âncora a absorver)
            var has = items.length > 0;
            bestBtn.classList.toggle('is-off', !best); bestBtn.setAttribute('aria-disabled', best ? 'false' : 'true');
            drawStatus(has);
            restore(snap);
            navAll();
            if (sortPhase === 2) {
                var nxt = groups.filter(function (g) { return !sortedSet.has(g.rank); })[0];
                if (nxt) { sortedSet.add(nxt.rank); pending = sortRaw; schedule(); return; }
            }
            if (sortPhase === 2) { sortPhase = 0; sortRaw = null; w.requestAnimationFrame(function () { w.requestAnimationFrame(function () { Object.keys(groupsBy).forEach(function (k) { groupsBy[k].row.classList.remove('is-sort'); }); }); }); }
            if (!firstFocused && items.length) { firstFocused = true; focusFirst(); }
        }
        function drawStatus(has) {
            status.replaceChildren();
            if (notice) { var nt = el('div', 'fp-fs-notice', notice); status.appendChild(nt); }
            if (!done) { var ld = el('div', 'fp-fs-loading'); ld.appendChild(el('span', 'fp-sheet-spin')); ld.appendChild(document.createTextNode(has ? FP.t('Procurando mais fontes…') : FP.t('A procurar fontes…'))); status.appendChild(ld); }
            else if (!has) {
                var em = el('div', 'fp-fs-empty'); em.appendChild(el('div', 'fp-fs-empty-t', FP.t('Nenhuma fonte disponível.'))); em.appendChild(el('div', 'fp-fs-empty-s', FP.t('Verifica o Real-Debrid/TorBox nos addons.')));
                var go = el('button', 'fp-sheet-addons', FP.t('Abrir Addons')); go.type = 'button'; go.addEventListener('click', function () { o.onAddons(); }); em.appendChild(go); status.appendChild(em);
            }
        }
        // no computador, com rato/teclado, a primeira fonte já fica com o foco (como na TV); no telemóvel nada (não há foco visível no toque)
        function focusFirst() {
            var act = document.activeElement;
            if (act && root.contains(act) && act !== close) return;
            if (!(w.matchMedia && w.matchMedia('(hover: hover) and (pointer: fine)').matches)) return;
            var c = body.querySelector('.fp-fs-card'); if (c) { try { c.focus({ preventScroll: true }); } catch (e) {} }
        }

        // ---------- entradas do utilizador ----------
        root.addEventListener('pointerdown', function (e) {
            pointerDown = true; lastInput = Date.now();
            var c = e.target.closest && e.target.closest('.fp-fs-card'); if (c) { touchCard = c; clearTimeout(touchT); }
        }, true);
        function up() { pointerDown = false; lastInput = Date.now(); clearTimeout(touchT); touchT = setTimeout(function () { touchCard = null; }, BUSY_MS); }
        root.addEventListener('pointerup', up, true); root.addEventListener('pointercancel', up, true);
        root.addEventListener('pointerover', function (e) { if (e.pointerType === 'mouse') { var c = e.target.closest && e.target.closest('.fp-fs-card'); if (c) hoverCard = c; } });
        root.addEventListener('pointerout', function (e) { if (e.pointerType === 'mouse' && hoverCard && !(e.relatedTarget && hoverCard.contains(e.relatedTarget))) hoverCard = null; });
        body.addEventListener('scroll', function () { lastScroll = Date.now(); bodySt = body.scrollTop; trimSoon(); }, { passive: true });
        root.addEventListener('focusout', trimSoon); root.addEventListener('pointerout', trimSoon);
        root.addEventListener('wheel', function () { lastScroll = Date.now(); }, { passive: true });
        root.addEventListener('click', function (e) { if (e.target === root) o.onClose(); });

        function chipOn() { return bar.hidden ? null : bar.querySelector('.fp-fs-ac.is-on'); }
        function cards(row) { return Array.prototype.slice.call(row.children); }
        function focusCard(n) { if (n) { n.focus(); return true; } return false; }
        function nearest(row, cx) {
            var best = null, bd = 1e9; cards(row).forEach(function (c) { var r = c.getBoundingClientRect(), d = Math.abs((r.left + r.right) / 2 - cx); if (d < bd) { bd = d; best = c; } }); return best;
        }
        root.addEventListener('keydown', function (e) {
            if (e.defaultPrevented || e.altKey || e.ctrlKey || e.metaKey) return;
            var t = document.activeElement, k = e.key;
            if (k === 'Tab') {   // o foco não sai da janela
                var f = Array.prototype.slice.call(panel.querySelectorAll('button:not([disabled]):not([tabindex="-1"])'));
                if (!f.length) return;
                if (e.shiftKey && t === f[0]) { e.preventDefault(); f[f.length - 1].focus(); } else if (!e.shiftKey && t === f[f.length - 1]) { e.preventDefault(); f[0].focus(); }
                return;
            }
            if (k !== 'ArrowLeft' && k !== 'ArrowRight' && k !== 'ArrowUp' && k !== 'ArrowDown' && k !== 'Home' && k !== 'End') return;
            var card = t && t.classList && t.classList.contains('fp-fs-card') ? t : null, moved = false;
            if (card) {
                var row = card.parentNode, kids = cards(row), i = kids.indexOf(card), sec = row.closest('.fp-fs-group');
                if (k === 'ArrowRight') moved = focusCard(kids[i + 1]) || true;
                else if (k === 'ArrowLeft') moved = focusCard(kids[i - 1]) || true;
                else if (k === 'Home') moved = focusCard(kids[0]);
                else if (k === 'End') moved = focusCard(kids[kids.length - 1]);
                else {
                    var cr = card.getBoundingClientRect(), cx = (cr.left + cr.right) / 2;
                    var other = k === 'ArrowDown' ? sec.nextElementSibling : sec.previousElementSibling;
                    if (other) moved = focusCard(nearest(other.querySelector('.fp-fs-row'), cx));
                    else if (k === 'ArrowUp') moved = focusCard(chipOn() || bestBtn) || true;
                    else moved = true;
                }
            } else if (t && t.classList.contains('fp-fs-ac')) {
                if (k === 'ArrowRight' || k === 'ArrowLeft') { var sb = k === 'ArrowRight' ? t.nextElementSibling : t.previousElementSibling; moved = true; if (sb && sb.classList.contains('fp-fs-ac')) focusCard(sb); }
                else if (k === 'ArrowDown') moved = focusCard(body.querySelector('.fp-fs-card')); else if (k === 'ArrowUp') moved = focusCard(bestBtn);
            } else if (t === bestBtn && k === 'ArrowDown') moved = focusCard(chipOn() || body.querySelector('.fp-fs-card'));
            else if ((t === bestBtn || t === close) && (k === 'ArrowLeft' || k === 'ArrowRight')) { moved = focusCard(t === bestBtn ? close : bestBtn); }
            if (moved) e.preventDefault();
        });

        root.addEventListener('keydown', function () { touched = true; }, true); root.addEventListener('pointerdown', function () { touched = true; }, true);
        drawStatus(false);
        askUse();
        return {
            update: function (list, d) { if (dead) return; pending = lastRaw = { list: list || [], done: !!d }; schedule(); },
            setNotice: function (n) { n = n || ''; if (n === notice) return; notice = n; if (!dead) { var snap = snapshot(); snap.hadFocus = !!(snap.pin && document.activeElement === snap.pin); drawStatus(entries.size > 0); restore(snap); } },
            destroy: function () {
                dead = true; clearInterval(useT); F.setBusy({}); cancelAnimationFrame(rafId); clearTimeout(deferT); clearTimeout(touchT); clearTimeout(trimT); clearTimeout(sortT); if (ro) { ro.disconnect(); ro = null; }
                if (prevFocus && prevFocus.isConnected && prevFocus.focus && root.contains(document.activeElement)) { try { prevFocus.focus({ preventScroll: true }); } catch (e) {} }
            },
            root: panel
        };
    };
})(window);
