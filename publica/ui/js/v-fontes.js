// Janela «Escolher fonte»: cartões por qualidade (FP.fontesView). Quem a abre é a ficha, só nas apps com leitor nativo.
// Cada cartão põe em grande o que se percebe (tamanho e língua do áudio); o resto fica em «Mais detalhes».
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = w.document;
    var CADA = 25000, POR_QUADRO = 8, PARADO = 120, MAX_ESPERA = 2000, DETALHES = 'fp.fontes.detalhes';

    function quadro(f) { return w.requestAnimationFrame ? w.requestAnimationFrame(f) : setTimeout(f, 16); }
    function media(q) { return !!(w.matchMedia && w.matchMedia(q).matches); }
    // os textos de FP.fontes traduzem-se pedaço a pedaço
    function traduzir(s) {
        return String(s || '').split(' · ').map(function (p) {
            var raio = p.indexOf('⚡ ') === 0, t = FP.t(raio ? p.slice(2) : p);
            if (FP.lang && FP.lang() === 'en') t = t.replace(/(\d),(\d)/g, '$1.$2');
            return (raio ? '⚡ ' : '') + t;
        }).join(' · ');
    }
    function contagem(n, total) { return total > n ? FP.t('{n} de {t} fontes', { n: n, t: total }) : n === 1 ? FP.t('1 fonte') : FP.t('{n} fontes', { n: n }); }

    FP.fontesView = function (o) {
        var F = FP.fontes;
        var lidas = new Map(), itens = [], acabou = false, lista = [];
        var secoes = {}, cartoes = new Map(), todas = {}, ocupado = {}, aviso = '';
        var vivo = true, mexeu = false, dedo = false, rolouEm = 0, esperaDesde = 0, pendente = 0, sobre = null, comFoco = false, aCriar = 0;
        var antes = doc.activeElement;

        var audio = (FP.profiles && FP.profiles.audioLang ? FP.profiles.audioLang() : '') || (FP.settings && FP.settings.get('audioLang')) || '';
        F.setAudioPref(audio); F.setTitle(o.title || '');

        // ---------- estrutura ----------
        var raiz = el('div', 'fv'); raiz.setAttribute('data-fp', 'fontes');
        var caixa = el('div', 'fv-caixa'); caixa.setAttribute('role', 'dialog'); caixa.setAttribute('aria-modal', 'true'); caixa.setAttribute('aria-label', FP.t('Escolher fonte')); caixa.tabIndex = -1;
        var corpo = el('div', 'fv-corpo'), topo = el('header', 'fv-topo');
        if (o.backdrop) {
            var fundo = el('img', 'fv-fundo'); fundo.alt = '';
            fundo.addEventListener('error', function () { fundo.remove(); });
            fundo.src = o.backdrop; topo.appendChild(fundo);
        }
        function botao(classe, texto, dfp) { var b = el('button', classe, texto); b.type = 'button'; b.setAttribute('data-fp', dfp); return b; }
        var fechar = botao('fv-fechar', null, 'fs-close'); fechar.setAttribute('aria-label', FP.t('Fechar')); fechar.appendChild(FP.line('close', 20));
        topo.appendChild(fechar);
        topo.appendChild(el('p', 'fv-rotulo', FP.t('Escolher fonte')));
        topo.appendChild(el('h2', 'fv-titulo', o.title || ''));
        if (o.sub) topo.appendChild(el('p', 'fv-sub', o.sub));
        var accoes = el('div', 'fv-accoes');
        var melhor = botao('fv-melhor', null, 'best'); melhor.appendChild(FP.line('play', 18)); melhor.appendChild(el('span', null, FP.t('Tocar a melhor'))); melhor.disabled = true;
        var maisInfo = botao('fv-detalhes', FP.t('Mais detalhes'), 'fs-details');
        accoes.appendChild(melhor); accoes.appendChild(maisInfo); topo.appendChild(accoes);
        var emUso = el('p', 'fv-aviso'); emUso.hidden = true; emUso.setAttribute('role', 'status');
        var zona = el('div', 'fv-secoes'), estado = el('div', 'fv-estado'); estado.setAttribute('role', 'status');
        var calco = el('div', 'fv-calco'); calco.setAttribute('aria-hidden', 'true');
        corpo.appendChild(topo); corpo.appendChild(emUso); corpo.appendChild(zona); corpo.appendChild(estado); corpo.appendChild(calco);
        caixa.appendChild(corpo); raiz.appendChild(caixa);
        (o.root || doc.body).appendChild(raiz);

        function detalhes(sim) {
            raiz.classList.toggle('com-detalhes', sim);
            maisInfo.setAttribute('aria-pressed', sim ? 'true' : 'false');
            maisInfo.textContent = sim ? FP.t('Menos detalhes') : FP.t('Mais detalhes');
        }
        var querDetalhes = false;
        try { querDetalhes = w.sessionStorage.getItem(DETALHES) === '1'; } catch (e) {}
        detalhes(querDetalhes);
        maisInfo.addEventListener('click', function () {
            querDetalhes = !querDetalhes; detalhes(querDetalhes);
            try { w.sessionStorage.setItem(DETALHES, querDetalhes ? '1' : '0'); } catch (e) {}
        });
        fechar.addEventListener('click', function () { if (o.onClose) o.onClose(); });
        raiz.addEventListener('click', function (e) { if (e.target === raiz && o.onClose) o.onClose(); });

        // ---------- cartões ----------
        function preencher(b, it) {
            var estadoF = F.stateLabel(it), tipo = F.kindLine(it), lingua = F.langLine(it), usado = F.inUse(it), temLinguas = !!lingua;
            var tamanho = traduzir(F.sizeLabel(it.sizeGb)), servico = FP.sources.serviceLabel(it.service);
            var meta = traduzir(F.metaLine(it, temLinguas));
            var extra = [it.type, it.pt && !temLinguas ? 'PT' : ''].filter(Boolean).map(traduzir);
            b.textContent = '';
            var cima = el('span', 'fv-c-estado' + (it.cached ? ' is-ja' : ''), traduzir(estadoF));
            if (usado) cima.appendChild(el('span', 'fv-c-uso', FP.t('Em uso')));
            b.appendChild(cima);
            b.appendChild(el('span', 'fv-c-tamanho' + (tamanho ? '' : ' is-vazio'), tamanho || FP.t('Tamanho desconhecido')));
            if (lingua) b.appendChild(el('span', 'fv-c-lingua', FP.t('Áudio') + ' ' + traduzir(lingua)));
            if (it.not4k) b.appendChild(el('span', 'fv-c-alerta', FP.t('não é 4K')));
            var resto = el('span', 'fv-c-resto');
            if (tipo !== 'Sem detalhes') resto.appendChild(el('span', null, traduzir(tipo)));
            resto.appendChild(el('span', null, [servico].concat(extra).join(' · ')));
            resto.appendChild(el('span', 'fv-c-addon', it.addon));
            b.appendChild(resto);
            b.classList.toggle('is-uso', usado);
            b.setAttribute('aria-label', [servico, it.addon, traduzir(F.groupOf(it.qEff)), traduzir(estadoF).replace('⚡ ', ''), tipo === 'Sem detalhes' ? '' : traduzir(tipo),
                lingua ? FP.t('Áudio') + ' ' + traduzir(lingua) : '', meta, usado ? FP.t('Em uso') : ''].filter(Boolean).join(', '));
        }
        function cartao(it) {
            var b = cartoes.get(it);
            if (b) return b;
            b = botao('fv-cartao', null, 'source');
            b._it = it;
            preencher(b, it);
            b.addEventListener('click', function () { escolher(it, false); });
            cartoes.set(it, b);
            return b;
        }

        // ---------- secções ----------
        function secao(rank) {
            var s = secoes[rank];
            if (s) return s;
            var no = el('section', 'fv-sec'), cab = el('div', 'fv-sec-cab'), h = el('h3', 'fv-sec-t', rank === 4 ? '4K' : rank === 3 ? '1080p' : rank === 2 ? '720p' : FP.t('Outras'));
            var n = el('span', 'fv-sec-n'), ver = botao('fv-ver', '', 'fs-all'), calha = el('div', 'fv-calha'), fila = el('div', 'fv-fila');
            var ant = botao('fv-seta is-ant', null, 'fs-prev'), seg = botao('fv-seta is-seg', null, 'fs-next');
            ant.tabIndex = seg.tabIndex = -1; ant.hidden = seg.hidden = true;
            ant.setAttribute('aria-label', FP.t('Anteriores')); seg.setAttribute('aria-label', FP.t('Seguintes'));
            ant.appendChild(FP.line('back', 20)); seg.appendChild(FP.line('go', 20));
            no.setAttribute('aria-label', h.textContent);
            cab.appendChild(h); cab.appendChild(n); cab.appendChild(ver);
            calha.appendChild(ant); calha.appendChild(fila); calha.appendChild(seg);
            no.appendChild(cab); no.appendChild(calha);
            ver.hidden = true;
            ver.addEventListener('click', function () { todas[rank] = !todas[rank]; mexeu = true; desenhar(true); });
            [[ant, -1], [seg, 1]].forEach(function (x) {
                x[0].addEventListener('click', function () { fila.scrollBy({ left: x[1] * Math.max(240, fila.clientWidth * .8), behavior: media('(prefers-reduced-motion: reduce)') ? 'auto' : 'smooth' }); });
            });
            fila.addEventListener('scroll', function () { rolouEm = Date.now(); setas(s); }, { passive: true });
            var depois = [4, 3, 2, 0].filter(function (r) { return r < rank && secoes[r]; })[0];
            zona.insertBefore(no, depois === undefined ? null : secoes[depois].no);
            return (s = secoes[rank] = { rank: rank, no: no, fila: fila, n: n, ver: ver, ant: ant, seg: seg });
        }
        function setas(s) {
            var f = s.fila, inteira = !todas[s.rank];
            s.ant.hidden = !(inteira && f.scrollLeft > 4);
            s.seg.hidden = !(inteira && f.scrollLeft + f.clientWidth < f.scrollWidth - 4);
        }
        function preso() {
            var a = doc.activeElement;
            if (a && a._it && raiz.contains(a)) return a;
            return sobre && sobre.isConnected ? sobre : null;
        }
        // o que está à frente dos olhos não muda de sítio
        function ancora() {
            var n = preso();
            if (!n) Object.keys(secoes).some(function (k) {
                var f = secoes[k].fila;
                if (f.scrollLeft <= 0) return false;
                n = [].filter.call(f.children, function (c) { return c._it && c.offsetLeft + c.offsetWidth > f.scrollLeft; })[0];
                return !!n;
            });
            return n ? { n: n, r: n.getBoundingClientRect() } : null;
        }
        function repor(a) {
            if (!a || !a.n.isConnected) return;
            var r = a.n.getBoundingClientRect(), fila = a.n.parentNode, dx = r.left - a.r.left, dy = r.top - a.r.top;
            if (dx) fila.scrollLeft += dx;
            if (!dy) return;
            var falta = dy - (corpo.scrollHeight - corpo.clientHeight - corpo.scrollTop);
            if (falta > 0) calco.style.height = (calco.offsetHeight + falta) + 'px';
            corpo.scrollTop += dy;
        }

        function alvo() {
            var vis = F.sections(itens, acabou), por = {};
            vis.forEach(function (s) { por[s.rank] = s; });
            var visiveis = F.visible(itens, acabou);
            var ranks = [4, 3, 2, 0].filter(function (r) { return por[r] || (!acabou && (r >= 3 || secoes[r])); });
            return ranks.map(function (r) {
                var daSec = visiveis.filter(function (it) { return F.secRank(it) === r; });
                var quer = por[r] ? por[r].items : [];
                if (todas[r]) quer = daSec.slice().sort(function (a, b) { return F.compareBest(b, a); });
                return { rank: r, quer: quer, total: daSec.length };
            });
        }
        // mete os cartões na fila, alguns por quadro, sem nunca os recriar
        function encher(s, ordem) {
            var novos = 0, falta = false, ref = s.fila.firstChild;
            while (ref && !ref._it) { var x = ref.nextSibling; ref.remove(); ref = x; }
            ref = s.fila.firstChild;
            ordem.forEach(function (it) {
                var b = cartoes.get(it);
                if (!b) {
                    if (aCriar >= POR_QUADRO) { falta = true; return; }
                    aCriar++; novos++; b = cartao(it); b.classList.add('is-novo');
                }
                if (b !== ref) s.fila.insertBefore(b, ref); else ref = b.nextSibling;
            });
            return falta;
        }
        function desenhar(ja) {
            if (!vivo) return;
            var planos = alvo(), a = ancora(), seguro = preso(), falta = false, quer = {};
            aCriar = 0;
            planos.forEach(function (p) { quer[p.rank] = true; });
            Object.keys(secoes).forEach(function (k) {
                var s = secoes[k];
                if (quer[k] || (seguro && s.fila.contains(seguro))) return;
                s.no.remove(); delete secoes[k];
            });
            var arrumar = [];
            planos.forEach(function (p) {
                var s = secao(p.rank);
                var aVista = [].map.call(s.fila.children, function (c) { return c._it; }).filter(Boolean);
                var ordem;
                if (!acabou) ordem = aVista.concat(p.quer.filter(function (it) { return aVista.indexOf(it) < 0; }));
                else {
                    ordem = p.quer.slice();
                    // o cartão onde a pessoa está nunca desaparece debaixo dela
                    if (seguro && s.fila.contains(seguro) && ordem.indexOf(seguro._it) < 0) ordem.push(seguro._it);
                }
                var fica = aVista.filter(function (it) { return ordem.indexOf(it) >= 0; });
                var mudou = fica.some(function (it, i) { return ordem[i] !== it; });
                if (acabou && !ja && mudou && !media('(prefers-reduced-motion: reduce)')) arrumar.push({ s: s, ordem: ordem });
                aVista.forEach(function (it) { if (ordem.indexOf(it) < 0) cartoes.get(it).remove(); });
                if (!arrumar.length || arrumar[arrumar.length - 1].s !== s) falta = encher(s, ordem) || falta;
                s.fila.classList.toggle('is-toda', !!todas[p.rank]);
                // vazia e ainda à procura: três esqueletos
                var vazia = !s.fila.querySelector('.fv-cartao');
                if (!vazia) [].slice.call(s.fila.querySelectorAll('.fv-osso, .fv-espera')).forEach(function (n) { n.remove(); });
                else if (!acabou && !s.fila.firstChild) {
                    for (var i = 0; i < 3; i++) s.fila.appendChild(el('span', 'fv-osso'));
                    s.fila.appendChild(el('span', 'fv-espera', FP.t('a procurar…')));
                } else if (acabou) s.fila.textContent = '';
                var n = s.fila.querySelectorAll('.fv-cartao').length;
                s.n.textContent = ordem.length ? contagem(n || ordem.length, p.total) : '';
                s.ver.hidden = !(todas[p.rank] || p.total > n && n > 0);
                s.ver.textContent = todas[p.rank] ? FP.t('Ver só as melhores') : FP.t('Ver todas');
                s.ver.setAttribute('aria-expanded', todas[p.rank] ? 'true' : 'false');
            });
            if (arrumar.length) {
                arrumar.forEach(function (x) { x.s.fila.classList.add('is-a-arrumar'); });
                setTimeout(function passo() {
                    if (!vivo) return;
                    var x = arrumar.shift();
                    if (!x) return;
                    var an = ancora();
                    aCriar = 0;
                    var resta = encher(x.s, x.ordem);
                    repor(an); setas(x.s);
                    x.s.fila.classList.remove('is-a-arrumar');
                    if (resta) pedir();
                    quadro(passo);
                }, 140);
            }
            repor(a);
            melhor.disabled = !itens.length;
            pintarEstado();
            Object.keys(secoes).forEach(function (k) { setas(secoes[k]); });
            if (falta) quadro(function () { desenhar(true); });
            focarPrimeira();
        }
        function pedir() {
            if (pendente || !vivo) return;
            esperaDesde = esperaDesde || Date.now();
            (function tenta() {
                if (!vivo) return;
                var agora = Date.now();
                if ((dedo || agora - rolouEm < PARADO) && agora - esperaDesde < MAX_ESPERA) { pendente = setTimeout(tenta, 60); return; }
                pendente = 0; esperaDesde = 0;
                desenhar(false);
            })();
        }
        function focarPrimeira() {
            if (comFoco || !media('(pointer: fine)')) return;
            var b = zona.querySelector('.fv-cartao');
            if (!b) return;
            comFoco = true;
            if (!raiz.contains(doc.activeElement) || doc.activeElement === caixa) b.focus({ preventScroll: true });
        }
        function pintarEstado() {
            estado.textContent = '';
            if (aviso) estado.appendChild(el('p', 'fv-aviso', aviso));
            if (!acabou) {
                var p = el('p', 'fv-procura'); p.appendChild(el('i', 'fv-roda'));
                p.appendChild(el('span', null, itens.length ? FP.t('Procurando mais fontes…') : FP.t('A procurar fontes…')));
                estado.appendChild(p);
            } else if (!itens.length) {
                var v = el('div', 'fv-nada');
                v.appendChild(el('strong', null, FP.t('Nenhuma fonte disponível.')));
                v.appendChild(el('span', null, FP.t('Verifica os teus addons.')));
                var b = botao('fv-melhor', FP.t('Abrir Addons'), 'fs-addons');
                b.addEventListener('click', function () { if (o.onAddons) o.onAddons(); });
                v.appendChild(b); estado.appendChild(v);
            }
        }

        // ---------- escolher ----------
        function perguntar(texto, botoesDe) {
            var f = FP.folha({ titulo: FP.t('Escolher fonte'), classe: 'fv-pergunta', papel: 'alertdialog' });
            f.caixa.appendChild(el('p', 'fv-texto', texto));
            var l = el('div', 'fv-respostas');
            botoesDe.forEach(function (x, i) {
                var b = botao(i === botoesDe.length - 1 ? 'fv-melhor' : 'fv-detalhes', x[0], x[1]);
                if (i === botoesDe.length - 1) b.setAttribute('data-foco', '');
                b.addEventListener('click', function () { f.fechar(); if (x[2]) x[2](); });
                l.appendChild(b);
            });
            f.caixa.appendChild(l);
        }
        var aEscolher = false;
        function tocar(it) { if (o.onPick) o.onPick(it.st); }
        function escolher(it, pelaMelhor) {
            if (aEscolher || !vivo) return;
            mexeu = true;
            if (it.service !== 'RD') {
                if (!F.inUse(it)) { tocar(it); return; }
                perguntar(FP.emUso ? FP.emUso.confirmText() : '', [[FP.t('Cancelar'), 'fs-cancel'], [FP.t('Continuar'), 'fs-confirm', function () { tocar(it); }]]);
                return;
            }
            if (!FP.emUso) { tocar(it); return; }
            aEscolher = true;
            FP.emUso.fresh().then(function (s) {
                aEscolher = false;
                if (!vivo) return;
                aplicar(s);
                if (!s.busy.RD) { tocar(it); return; }
                var outra = pelaMelhor ? F.best(itens) : null;
                if (outra && outra !== it && outra.service !== 'RD' && !F.inUse(outra)) { tocar(outra); return; }
                perguntar(s.banner, [['OK', 'fs-ok']]);
            }, function () { aEscolher = false; if (vivo) tocar(it); });
        }
        melhor.addEventListener('click', function () { var b = F.best(itens); if (b) escolher(b, true); });

        function aplicar(s) {
            var mudou = !!s.busy.RD !== !!ocupado.RD || !!s.busy.TB !== !!ocupado.TB;
            ocupado = s.busy;
            emUso.textContent = s.banner || ''; emUso.hidden = !s.banner;
            if (!mudou) return;
            F.setBusy(ocupado);
            cartoes.forEach(function (b, it) { preencher(b, it); });
            if (!mexeu) pedir();
        }
        function perguntarUso() { if (FP.emUso) FP.emUso.fetch().then(function (s) { if (vivo) aplicar(s); }, function () {}); }
        var relogio = setInterval(perguntarUso, CADA);
        perguntarUso();

        // ---------- dedo, rato e teclado ----------
        function pegou(e) { var b = e.target.closest && e.target.closest('.fv-cartao'); sobre = b || null; }
        raiz.addEventListener('pointerdown', function (e) { dedo = true; mexeu = true; pegou(e); });
        function largou() { dedo = false; }
        doc.addEventListener('pointerup', largou); doc.addEventListener('pointercancel', largou);
        raiz.addEventListener('pointerover', function (e) { if (e.pointerType === 'mouse') pegou(e); });
        raiz.addEventListener('pointerleave', function () { sobre = null; });
        corpo.addEventListener('scroll', function () { rolouEm = Date.now(); }, { passive: true });
        function focaveis() { return [].filter.call(caixa.querySelectorAll('button'), function (b) { return !b.disabled && b.tabIndex >= 0 && b.offsetParent !== null; }); }
        function focar(b) {
            if (!b) return;
            b.focus({ preventScroll: true });
            b.scrollIntoView({ block: 'nearest', inline: 'nearest' });
        }
        function tecla(e) {
            if (!vivo || doc.querySelector('.fv-pergunta')) return;
            var a = doc.activeElement, k = e.key;
            if (k === 'Tab') {
                var f = focaveis(), i = f.indexOf(a);
                if (e.shiftKey && i <= 0) { e.preventDefault(); focar(f[f.length - 1]); }
                else if (!e.shiftKey && (i < 0 || i === f.length - 1)) { e.preventDefault(); focar(f[0]); }
                return;
            }
            if (!/^(Arrow(Left|Right|Up|Down)|Home|End)$/.test(k)) return;
            mexeu = true;
            if (a === melhor || a === fechar || a === maisInfo) {
                e.preventDefault();
                if (k === 'ArrowDown') focar(zona.querySelector('.fv-cartao') || a);
                else if (k === 'ArrowUp') focar(fechar);
                else if (k === 'ArrowLeft') focar(a === fechar ? maisInfo : melhor);
                else if (k === 'ArrowRight') focar(a === melhor && !maisInfo.hidden ? maisInfo : fechar);
                return;
            }
            if (!a || !a._it) return;
            e.preventDefault();
            var fila = [].slice.call(a.parentNode.querySelectorAll('.fv-cartao')), j = fila.indexOf(a);
            if (k === 'ArrowLeft') focar(fila[j - 1]);
            else if (k === 'ArrowRight') focar(fila[j + 1]);
            else if (k === 'Home') focar(fila[0]);
            else if (k === 'End') focar(fila[fila.length - 1]);
            else {
                var filas = [].filter.call(zona.querySelectorAll('.fv-fila'), function (x) { return x.querySelector('.fv-cartao'); });
                var onde = filas.indexOf(a.parentNode), x = a.getBoundingClientRect();
                // numa secção aberta («ver todas») há várias linhas: primeiro anda-se dentro dela
                var passo = k === 'ArrowUp' ? -1 : 1;
                var candidatos = fila.filter(function (c) { return (c.getBoundingClientRect().top - x.top) * passo > 4; });
                if (!candidatos.length) {
                    var viz = filas[onde + passo];
                    if (!viz) { if (passo < 0) focar(melhor); return; }
                    candidatos = [].slice.call(viz.querySelectorAll('.fv-cartao'));
                }
                var perto = null, d = Infinity;
                var linha = candidatos.reduce(function (t, c) { var y = c.getBoundingClientRect().top; return passo > 0 ? Math.min(t, y) : Math.max(t, y); }, passo > 0 ? Infinity : -Infinity);
                candidatos.forEach(function (c) {
                    var r = c.getBoundingClientRect(), dist = Math.abs(r.left - x.left);
                    if (Math.abs(r.top - linha) < 4 && dist < d) { d = dist; perto = c; }
                });
                focar(perto);
            }
        }
        doc.addEventListener('keydown', tecla);
        function medir() { Object.keys(secoes).forEach(function (k) { setas(secoes[k]); }); }
        w.addEventListener('resize', medir);

        desenhar(true);
        setTimeout(function () { if (vivo && !raiz.contains(doc.activeElement)) caixa.focus({ preventScroll: true }); }, 0);

        return {
            root: raiz,
            update: function (novas, fim) {
                if (!vivo) return;
                lista = novas || [];
                itens = lista.filter(F.usable).map(function (st) {
                    // uma fonte é a mesma pelo endereço, mesmo que a lista chegue com objetos novos
                    var chave = st.url + '\n' + (st.name || '') + '\n' + (st.addon && st.addon.name || '');
                    var it = lidas.get(chave);
                    if (!it) lidas.set(chave, it = F.parse(st));
                    return it;
                }).filter(function (it, i, a) { return a.indexOf(it) === i; });
                acabou = !!fim;
                pedir();
            },
            setNotice: function (t) { aviso = t || ''; if (vivo) { pintarEstado(); if (aviso) estado.scrollIntoView({ block: 'nearest' }); } },
            destroy: function () {
                if (!vivo) return;
                vivo = false;
                clearInterval(relogio); clearTimeout(pendente);
                F.setBusy({});
                doc.removeEventListener('keydown', tecla);
                doc.removeEventListener('pointerup', largou); doc.removeEventListener('pointercancel', largou);
                w.removeEventListener('resize', medir);
                raiz.remove();
                if (antes && antes.isConnected && antes.focus) antes.focus({ preventScroll: true });
            }
        };
    };
})(window);
