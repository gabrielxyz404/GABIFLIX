// Addons (#/addons): ver, juntar, ordenar, testar, configurar e tirar. Os endereços podem levar chaves: nunca aparecem no ecrã.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = document;
    var K_SAUDE = 'fp.addons.saude', K_REMOVIDOS = 'fp.addons.removidos', LIMITE_TESTE = 6000, LIMITE_LER = 8000, LENTO = 2000;

    function local() { return !!(FP.api.local && FP.api.local()); }
    function largoQ() { return !!(w.matchMedia && w.matchMedia('(min-width: 960px)').matches); }
    function base(u) { return String(u || '').split('?')[0].replace(/\/manifest\.json$/i, ''); }
    function nomeDe(a) { var m = a.manifest || {}; return String(m.name || m.id || 'Addon'); }
    function aviso(tipo, titulo, msg) { if (FP.toast) FP.toast(tipo, titulo, msg); }
    function falhouGuardar() { aviso('error', FP.t('Não foi possível guardar'), FP.t('Verifica a ligação e tenta de novo.')); }

    // ---------- o que um addon faz, pelo manifesto ----------
    function recursos(m) { return (m.resources || []).map(function (r) { return typeof r === 'string' ? r : r && r.name; }); }
    function funcoes(m) {
        var r = recursos(m), tem = function (x) { return r.indexOf(x) >= 0; }, out = [];
        if (tem('stream')) out.push('stream');
        if (tem('subtitles')) out.push('subtitles');
        if (tem('catalog') || (m.catalogs && m.catalogs.length)) out.push('catalog');
        if (tem('meta')) out.push('meta');
        return out;
    }
    var ETIQUETA = { stream: 'Fontes', subtitles: 'Legendas', catalog: 'Catálogos', meta: 'Fichas' };
    var COISA = { stream: 'fontes de vídeo', subtitles: 'legendas', catalog: 'catálogos', meta: 'fichas' };
    var TIPO = { movie: 'filmes', series: 'séries', anime: 'anime' };
    function juntar(l) { return l.length < 2 ? l.join('') : l.slice(0, -1).join(', ') + ' ' + FP.t('e') + ' ' + l[l.length - 1]; }
    function tipos(m) { return ['movie', 'series', 'anime'].filter(function (t) { return (m.types || []).indexOf(t) >= 0; }).map(function (t) { return FP.t(TIPO[t]); }); }
    function frase(m) {
        var f = funcoes(m).map(function (x) { return FP.t(COISA[x]); }), t = tipos(m);
        if (!f.length) return FP.t('Sem funções que a app use.');
        return t.length ? FP.t('Traz {que} para {tipos}.', { que: juntar(f), tipos: juntar(t) }) : FP.t('Traz {que}.', { que: juntar(f) });
    }
    function etiquetas(m) {
        var d = el('div', 'fa-etiquetas');
        funcoes(m).forEach(function (x) { d.appendChild(el('span', 'fa-etiqueta', FP.t(ETIQUETA[x]))); });
        return d;
    }
    function iniciais(nome) {
        var p = nome.replace(/[^\p{L}\p{N} ]/gu, ' ').trim().split(/\s+/);
        return ((p[0] || '?').charAt(0) + (p[1] ? p[1].charAt(0) : '')).toUpperCase();
    }
    function logotipo(m) {
        var box = el('span', 'fa-logo'); box.setAttribute('aria-hidden', 'true');
        var txt = el('span', null, iniciais(String(m.name || m.id || '?'))); box.appendChild(txt);
        if (/^https?:\/\//i.test(m.logo || '')) {
            var img = doc.createElement('img'); img.alt = ''; img.referrerPolicy = 'no-referrer'; img.decoding = 'async';
            img.onload = function () {
                var r = img.naturalHeight ? img.naturalWidth / img.naturalHeight : 1;
                if (r > 2.2 || r < 0.45) { img.remove(); return; }
                box.classList.add('tem-img');
            };
            img.onerror = function () { img.remove(); };
            img.src = m.logo; box.appendChild(img);
        }
        return box;
    }

    // ---------- ler um manifesto ----------
    function arrumarEndereco(t) {
        var u = String(t || '').trim().replace(/^stremio:\/\//i, 'https://');
        if (!/^https?:\/\/[^\s]+$/i.test(u)) return '';
        try { var x = new URL(u); return x.hostname ? u : ''; } catch (e) { return ''; }
    }
    function pedir(url, limite) {
        var ctl = new AbortController(), t = setTimeout(function () { ctl.abort(); }, limite);
        return { ctl: ctl, fim: function () { clearTimeout(t); }, resposta: fetch(url, { signal: ctl.signal, credentials: 'omit', cache: 'no-store', referrerPolicy: 'no-referrer' }) };
    }
    function lerManifesto(url) {
        var p = pedir(url, LIMITE_LER);
        function mau(msg) { var e = new Error(msg); e.texto = msg; throw e; }
        return p.resposta.then(function (r) {
            if (r.status >= 500) mau(FP.t('O addon não respondeu.'));
            if (!r.ok) mau(FP.t('Este endereço não é de um addon.'));
            return r.text().then(function (s) {
                var m = null; try { m = JSON.parse(s); } catch (e) {}
                if (!m || typeof m.id !== 'string' || typeof m.name !== 'string' || typeof m.version !== 'string' || !Array.isArray(m.resources) || !Array.isArray(m.types)) mau(FP.t('Este endereço não é de um addon.'));
                return m;
            });
        }).then(function (m) { p.fim(); return m; }, function (e) {
            p.fim();
            if (e && e.texto) throw e;
            var x = new Error('rede'); x.texto = FP.t('O addon não respondeu.'); throw x;
        });
    }

    // ---------- testar ----------
    function saude() { try { var o = JSON.parse(sessionStorage.getItem(K_SAUDE)); return o && o.r ? o : { at: 0, r: {} }; } catch (e) { return { at: 0, r: {} }; } }
    function guardarSaude(o) { try { sessionStorage.setItem(K_SAUDE, JSON.stringify(o)); } catch (e) {} }
    var aTestar = {};   // url -> true, enquanto se espera
    function testarUm(url) {
        var t0 = performance.now(), p = pedir(url, LIMITE_TESTE);
        return p.resposta.then(function (r) {
            var ms = performance.now() - t0; p.fim(); p.ctl.abort();   // só interessa que responde: o corpo não se lê
            return r.ok ? { e: ms >= LENTO ? 'lento' : 'ok', ms: ms } : { e: 'sem' };
        }, function () { p.fim(); return { e: 'sem' }; });
    }

    // ---------- removidos ----------
    function dono() { return local() ? 'aparelho' : FP.api.email(); }
    function removidos() {
        var o = FP.ls.getJSON(K_REMOVIDOS, null);
        return o && o.conta === dono() && Array.isArray(o.l) ? o.l : [];
    }
    function guardarRemovidos(l) { FP.ls.setJSON(K_REMOVIDOS, { conta: dono(), l: l.slice(0, 10) }); }

    // ---------- botões ----------
    function botao(cls, texto, icone, dfp, accao) {
        var b = el('button', cls); b.type = 'button';
        if (dfp) b.setAttribute('data-fp', dfp);
        if (icone) b.appendChild(FP.line(icone, 20));
        if (texto) b.appendChild(el('span', null, texto));
        if (accao) b.addEventListener('click', accao);
        return b;
    }
    function campoEndereco(dfp, rotulo) {
        var i = el('input', 'fa-campo'); i.type = 'url'; i.placeholder = 'https://…/manifest.json'; i.autocomplete = 'off'; i.spellcheck = false;
        i.setAttribute('autocapitalize', 'off'); i.setAttribute('autocorrect', 'off'); i.setAttribute('enterkeyhint', 'go');
        i.setAttribute('aria-label', rotulo); i.setAttribute('data-fp', dfp);
        return i;
    }

    // ====================== juntar ======================
    function formulario(aoJuntar) {
        var f = el('form', 'fa-form'); f.noValidate = true; f.setAttribute('data-fp', 'addons-form');
        var linha = el('div', 'fa-form-linha'), campo = campoEndereco('addons-url', FP.t('Endereço do addon'));
        var ler = botao('fa-b', FP.t('Ler'), null, 'addons-ler'); ler.type = 'submit';
        linha.appendChild(campo); linha.appendChild(ler); f.appendChild(linha);
        var previa = el('div', 'fa-previa'); previa.setAttribute('data-fp', 'addons-previa'); previa.setAttribute('aria-live', 'polite'); f.appendChild(previa);
        var ok = botao('fa-b is-cheio', FP.t('Juntar'), 'plus', 'addons-confirmar'); ok.disabled = true; f.appendChild(ok);
        f.appendChild(el('p', 'fa-nota', FP.t('O endereço pode levar chaves pessoais. Não o partilhes.')));
        var vez = 0, lido = null, ultimo = null, t = 0, aGravar = false;

        function vazio() { previa.replaceChildren(el('p', 'fa-previa-vazia', FP.t('Cola o endereço do addon. Antes de o juntares vês o que ele faz.'))); }
        function erro(msg) { var p = el('p', 'fa-erro', msg); p.setAttribute('data-fp', 'addons-erro'); p.setAttribute('role', 'alert'); previa.replaceChildren(p); }
        function limpa() { lido = null; ok.disabled = true; }
        function mostrar(url, m) {
            var cab = el('div', 'fa-previa-cab'), tx = el('div', 'fa-previa-tx');
            tx.appendChild(el('strong', null, m.name)); tx.appendChild(el('span', null, frase(m)));
            cab.appendChild(logotipo(m)); cab.appendChild(tx);
            previa.replaceChildren(cab, etiquetas(m));
            var h = m.behaviorHints || {}, r = recursos(m);
            if (FP.store.addonInstalled(url)) { previa.appendChild(el('p', 'fa-alerta', local() ? FP.t('Este addon já está neste aparelho.') : FP.t('Este addon já está na conta.'))); return; }
            if (h.configurationRequired) {
                previa.appendChild(el('p', 'fa-alerta', FP.t('Este addon tem de ser configurado primeiro.')));
                previa.appendChild(botao('fa-b', FP.t('Abrir a página'), 'external', 'addons-configurar', function () { FP.openExternal(base(url) + '/configure'); }));
                return;
            }
            if (r.indexOf('player') >= 0 || r.indexOf('library') >= 0) previa.appendChild(el('p', 'fa-alerta', FP.t('Este addon vê o que reproduzes. Junta-o só se confiares nele.')));
            lido = { transportUrl: url, manifest: m };
            ok.disabled = false;
        }
        function carregar() {
            clearTimeout(t);
            var url = arrumarEndereco(campo.value);
            if (url && url === ultimo) return;
            var minha = ++vez; ultimo = url; limpa();
            if (!url) { erro(FP.t('Endereço inválido.')); return; }
            var espera = el('p', 'fa-previa-vazia', FP.t('A ler o addon…')); previa.replaceChildren(espera);
            lerManifesto(url).then(function (m) { if (minha === vez) mostrar(url, m); }, function (e) { if (minha === vez) { ultimo = null; erro(e.texto); } });
        }
        function talvez(pausa) {
            clearTimeout(t);
            var url = arrumarEndereco(campo.value);
            if (url !== ultimo) { vez++; ultimo = null; limpa(); vazio(); }
            if (url && /manifest\.json$/i.test(url.split('?')[0])) t = setTimeout(carregar, pausa);
        }
        campo.addEventListener('input', function (e) { talvez(e.inputType === 'insertFromPaste' || e.inputType === 'insertFromDrop' ? 0 : 700); });
        campo.addEventListener('paste', function () { setTimeout(function () { talvez(0); }, 0); });
        f.addEventListener('submit', function (e) { e.preventDefault(); carregar(); });
        ok.addEventListener('click', function () {
            if (!lido || aGravar) return;
            var a = lido; aGravar = true; ok.disabled = true;
            FP.store.addonInstall(a).then(function () {
                aGravar = false; campo.value = ''; ultimo = null; limpa(); vazio();
                aviso('success', FP.t('Addon juntado'), nomeDe(a));
                if (aoJuntar) aoJuntar(a);
            }, function () { aGravar = false; ok.disabled = false; falhouGuardar(); });
        });
        vazio();
        return { el: f, campo: campo, por: function (url) { campo.value = url; ultimo = null; carregar(); }, parar: function () { vez++; clearTimeout(t); } };
    }

    // ====================== a página ======================
    function vista() {
        var pagina = el('main', 'fa'); pagina.setAttribute('data-fp', 'addons');
        var vivo = true, filtro = '', largo = largoQ(), folhas = [], cartoes = new Map(), erroCarregar = false;

        var cabeca = el('div', 'fa-cabeca');
        var accoes = el('div', 'fa-accoes');
        var juntarB = botao('fa-b is-cheio', FP.t('Juntar'), 'plus', 'addons-add', function () { abrirJuntar(); });
        var testarB = botao('fa-b', FP.t('Testar'), 'pulse', 'addons-testar', testarTodos);
        accoes.appendChild(juntarB); accoes.appendChild(testarB);
        var resumo = el('p', 'fa-resumo'); resumo.setAttribute('data-fp', 'addons-saude'); resumo.setAttribute('role', 'status');
        var contas = el('div', 'fa-contas');
        var FILTROS = [['fonte', 'Fontes', function (f) { return f.indexOf('stream') >= 0; }], ['leg', 'Legendas', function (f) { return f.indexOf('subtitles') >= 0; }],
            ['cat', 'Catálogos e fichas', function (f) { return f.indexOf('catalog') >= 0 || f.indexOf('meta') >= 0; }]];
        var contaB = FILTROS.map(function (x) {
            var b = el('button', 'fa-conta'); b.type = 'button'; b.setAttribute('data-fp', 'stat-' + x[0]); b.setAttribute('aria-pressed', 'false');
            var n = el('b', null, '–'); n.setAttribute('data-fp', 'stat-n-' + x[0]);
            b.appendChild(n); b.appendChild(el('span', null, FP.t(x[1])));
            b.addEventListener('click', function () { filtro = filtro === x[0] ? '' : x[0]; pintar(); });
            contas.appendChild(b);
            return { b: b, n: n, id: x[0], serve: x[2] };
        });
        cabeca.appendChild(accoes); cabeca.appendChild(contas); cabeca.appendChild(resumo);

        var lista = el('div', 'fa-lista');
        var fora = el('section', 'fa-removidos'); fora.setAttribute('data-fp', 'addons-removidos'); fora.hidden = true;
        var coluna = el('div', 'fa-coluna'); coluna.appendChild(cabeca); coluna.appendChild(lista); coluna.appendChild(fora);
        pagina.appendChild(coluna);
        var lado = el('aside', 'fa-lado'), form = null;
        pagina.appendChild(lado);

        function montarLado() {
            if (form) form.parar();
            form = null; lado.textContent = '';
            if (!largo) return;
            lado.appendChild(el('h2', 'fa-h', FP.t('Juntar um addon')));
            form = formulario();
            lado.appendChild(form.el);
        }
        function folha(o) {
            var f = FP.folha(Object.assign({}, o, { aoFechar: function () { folhas.splice(folhas.indexOf(f), 1); if (o.aoFechar) o.aoFechar(); } }));
            folhas.push(f);
            return f;
        }
        function abrirJuntar(url) {
            if (largo) { if (url) form.por(url); form.campo.focus(); return; }
            var forma, f = folha({ titulo: FP.t('Juntar um addon'), classe: 'fa-veu', aoFechar: function () { forma.parar(); } });
            forma = formulario(function () { f.fechar(); });
            f.caixa.appendChild(forma.el);
            f.caixa.appendChild(botao('fa-b is-liso', FP.t('Cancelar'), null, 'addons-cancelar', function () { f.fechar(); }));
            forma.campo.setAttribute('data-foco', '');
            if (url) forma.por(url);
        }

        // ---------- ordenar, configurar, tirar ----------
        function todos() { return (FP.store.addons || []).slice(); }
        function visiveis() {
            var x = contaB.filter(function (c) { return c.id === filtro; })[0];
            return todos().filter(function (a) { return !x || x.serve(funcoes(a.manifest || {})); });
        }
        function mover(url, passo) {
            var v = visiveis(), i = v.map(function (a) { return a.transportUrl; }).indexOf(url), outro = v[i + passo];
            if (i < 0 || !outro) return;
            var l = todos(), u = l.map(function (a) { return a.transportUrl; }), a = u.indexOf(url), b = u.indexOf(outro.transportUrl), x = l[a];
            l[a] = l[b]; l[b] = x;
            FP.store.setAddons(l).catch(falhouGuardar);
        }
        function tirar(a) {
            var f = folha({ titulo: FP.t('Remover {nome}?', { nome: nomeDe(a) }), papel: 'alertdialog' });
            f.caixa.appendChild(el('p', 'fa-texto', local() ? FP.t('Sai deste aparelho.') : FP.t('Sai da conta e deixa de aparecer em todos os teus aparelhos.')));
            var linha = el('div', 'fa-par');
            var nao = botao('fa-b', FP.t('Cancelar'), null, 'addon-remover-cancelar', function () { f.fechar(); });
            nao.setAttribute('data-foco', '');
            linha.appendChild(nao);
            linha.appendChild(botao('fa-b is-perigo', FP.t('Remover'), 'trash', 'addon-remover-confirmar', function () {
                f.fechar(true);
                guardarRemovidos([{ a: a, t: Date.now() }].concat(removidos().filter(function (x) { return x.a.transportUrl !== a.transportUrl; })));
                FP.store.addonUninstall(a.transportUrl).then(function () { if (vivo) pintar(); }, falhouGuardar);
                setTimeout(function () { if (vivo) (largo ? testarB : juntarB).focus({ preventScroll: true }); }, 0);
            }));
            f.caixa.appendChild(linha);
        }
        function configurar(a) {
            var f = folha({ titulo: FP.t('Configurar {nome}', { nome: nomeDe(a) }), aoFechar: function () { vez++; } });
            var vez = 0, passos = el('ol', 'fa-passos');
            function passo(texto, extra) { var li = el('li'); li.appendChild(el('p', 'fa-texto', texto)); if (extra) li.appendChild(extra); passos.appendChild(li); }
            passo(FP.t('Abre a página do addon e escolhe as opções.'), botao('fa-b', FP.t('Abrir a página'), 'external', 'addon-cfg-abrir', function () { FP.openExternal(base(a.transportUrl) + '/configure'); }));
            passo(FP.t('No fim, copia o endereço novo que a página te der.'));
            var campo = campoEndereco('addon-cfg-url', FP.t('Endereço novo'));
            passo(FP.t('Cola-o aqui e guarda. O antigo é substituído no mesmo lugar.'), campo);
            var erro = el('p', 'fa-erro'); erro.setAttribute('data-fp', 'addon-cfg-erro'); erro.setAttribute('role', 'alert');
            var guardar = botao('fa-b is-cheio', FP.t('Guardar'), null, 'addon-cfg-guardar');
            function gravar() {
                var url = arrumarEndereco(campo.value), minha = ++vez;
                erro.textContent = '';
                if (!url) { erro.textContent = FP.t('Endereço inválido.'); campo.focus(); return; }
                guardar.disabled = true;
                lerManifesto(url).then(function (m) {
                    if (minha !== vez) return null;
                    var l = todos(), i = l.map(function (x) { return x.transportUrl; }).indexOf(a.transportUrl);
                    var repetido = l.some(function (x, k) { return k !== i && (x.transportUrl === url || (x.manifest || {}).id === m.id && m.id !== (a.manifest || {}).id); });
                    if (repetido) { erro.textContent = FP.t('Esse addon já está instalado.'); guardar.disabled = false; return null; }
                    if (i < 0) { f.fechar(); return null; }
                    l[i] = { transportUrl: url, manifest: FP.normManifest(m), flags: l[i].flags || {} };
                    f.fechar();
                    return FP.store.setAddons(l).then(function () { aviso('success', FP.t('Configuração guardada'), m.name); }, falhouGuardar);
                }, function (e) { if (minha === vez) { erro.textContent = e.texto; guardar.disabled = false; } });
            }
            guardar.addEventListener('click', gravar);
            campo.addEventListener('keydown', function (e) { if (e.key === 'Enter') { e.preventDefault(); gravar(); } });
            var linha = el('div', 'fa-par');
            linha.appendChild(botao('fa-b', FP.t('Cancelar'), null, 'addon-cfg-cancelar', function () { f.fechar(); }));
            linha.appendChild(guardar);
            f.caixa.appendChild(passos); f.caixa.appendChild(erro); f.caixa.appendChild(linha);
        }

        // ---------- cartões ----------
        function cartao(a) {
            var url = a.transportUrl, m = a.manifest || {}, c = el('article', 'fa-cartao');
            c.setAttribute('data-fp', 'addon-card');
            var cab = el('div', 'fa-c-cab'), tx = el('div', 'fa-c-tx');
            var nome = el('h2', 'fa-nome', nomeDe(a)); nome.setAttribute('data-fp', 'addon-nome');
            tx.appendChild(nome); tx.appendChild(el('p', 'fa-frase', frase(m)));
            cab.appendChild(logotipo(m)); cab.appendChild(tx);
            c.appendChild(cab); c.appendChild(etiquetas(m));
            var pe = el('div', 'fa-pe'), estado = el('span', 'fa-estado'); estado.setAttribute('data-fp', 'addon-estado');
            pe.appendChild(estado);
            function icone(nomeI, rotulo, dfp, accao) {
                var b = botao('fa-ic', '', nomeI, dfp, accao);
                b.setAttribute('aria-label', rotulo + ': ' + nomeDe(a)); b.title = rotulo;
                pe.appendChild(b);
                return b;
            }
            var sobe = icone('up', FP.t('Subir'), 'addon-sobe', function () { if (sobe.getAttribute('aria-disabled') !== 'true') mover(url, -1); });
            var desce = icone('down', FP.t('Descer'), 'addon-desce', function () { if (desce.getAttribute('aria-disabled') !== 'true') mover(url, 1); });
            var h = m.behaviorHints || {};
            if (h.configurable && !h.configurationRequired) icone('sliders', FP.t('Configurar'), 'addon-config', function () { configurar(a); });
            var preso = a.flags && a.flags.protected;
            if (!preso) icone('trash', FP.t('Remover'), 'addon-remover', function () { tirar(a); });
            else {
                // no lugar do «Remover», um cadeado que explica porquê
                var p = icone('lock', FP.t('Protegido: não se pode remover'), 'addon-protegido', function () { aviso('success', nomeDe(a), FP.t('Protegido: não se pode remover')); });
                p.classList.add('fa-preso');
            }
            c.appendChild(pe);
            return { el: c, estado: estado, sobe: sobe, desce: desce, sig: JSON.stringify(a) };
        }
        function pintarEstado(url, c) {
            var r = saude().r[url], e = aTestar[url] ? 'testando' : r ? r.e : 'por';
            var s = r && r.ms != null ? FP.fmtNum(r.ms / 1000, { minimumFractionDigits: 1, maximumFractionDigits: 1 }) : '';
            var texto = e === 'testando' ? FP.t('A testar…') : e === 'ok' ? FP.t('A responder · {s} s', { s: s }) : e === 'lento' ? FP.t('Lento · {s} s', { s: s }) : e === 'sem' ? FP.t('Sem resposta') : FP.t('Por testar');
            c.el.setAttribute('data-estado', e);
            if (c.estado.textContent !== texto) c.estado.textContent = texto;
        }
        function pintarResumo() {
            var l = todos(), o = saude(), n = { ok: 0, lento: 0, sem: 0 };
            l.forEach(function (a) { var r = o.r[a.transportUrl]; if (r) n[r.e]++; });
            var falta = l.some(function (a) { return aTestar[a.transportUrl]; }), t;
            if (falta) t = FP.t('A testar…');
            else if (!(n.ok + n.lento + n.sem)) t = FP.t('Ainda não testaste os addons.');
            else t = [FP.t('{n} a responder', { n: n.ok }), FP.t(n.lento === 1 ? '{n} lento' : '{n} lentos', { n: n.lento }), FP.t('{n} sem resposta', { n: n.sem })].join(', ') + ' · ' + FP.fmtAgo(o.at);
            resumo.textContent = t;
            testarB.setAttribute('aria-disabled', falta ? 'true' : 'false');
            testarB.disabled = !l.length;
        }
        function testarTodos() {
            if (todos().some(function (a) { return aTestar[a.transportUrl]; })) return;
            var o = saude(); o.at = Date.now();
            todos().forEach(function (a) {
                var url = a.transportUrl;
                delete o.r[url]; aTestar[url] = true;
                testarUm(url).then(function (r) {
                    delete aTestar[url];
                    var s = saude(); s.at = Date.now(); s.r[url] = r; guardarSaude(s);
                    if (vivo) { var c = cartoes.get(url); if (c) pintarEstado(url, c); pintarResumo(); }
                });
            });
            guardarSaude(o);
            cartoes.forEach(function (c, url) { pintarEstado(url, c); });
            pintarResumo();
        }

        function mensagem(texto, rotulo, dfp, accao) {
            var d = el('div', 'fa-vazio');
            d.appendChild(el('p', null, texto));
            if (rotulo) d.appendChild(botao('fa-b', rotulo, null, dfp, accao));
            return d;
        }
        function pintarRemovidos() {
            var l = removidos().filter(function (x) { return !FP.store.addonInstalled(x.a.transportUrl); });
            fora.hidden = !l.length || FP.store.addons === null;
            fora.textContent = '';
            if (fora.hidden) return;
            var cab = el('div', 'fa-r-cab');
            cab.appendChild(el('h2', 'fa-h', FP.t('Removidos recentemente')));
            cab.appendChild(botao('fa-b is-liso', FP.t('Limpar'), null, 'removidos-limpar', function () { guardarRemovidos([]); pintarRemovidos(); (largo ? testarB : juntarB).focus({ preventScroll: true }); }));
            fora.appendChild(cab);
            l.forEach(function (x) {
                var d = el('div', 'fa-r'); d.setAttribute('data-fp', 'removido');
                d.appendChild(logotipo(x.a.manifest || {}));
                d.appendChild(el('span', 'fa-r-nome', nomeDe(x.a)));
                var b = botao('fa-b', FP.t('Voltar a juntar'), null, 'removido-voltar', function () {
                    b.disabled = true;
                    FP.store.addonInstall(x.a).then(function () {
                        guardarRemovidos(removidos().filter(function (y) { return y.a.transportUrl !== x.a.transportUrl; }));
                        aviso('success', local() ? FP.t('Voltou a este aparelho') : FP.t('Voltou à conta'), nomeDe(x.a));
                        if (vivo) pintar();
                    }, function () { b.disabled = false; falhouGuardar(); });
                });
                d.appendChild(b); fora.appendChild(d);
            });
        }

        function pintar() {
            var l = FP.store.addons;
            var foco = doc.activeElement, focoCartao = foco && foco.closest && foco.closest('.fa-cartao'), focoDfp = focoCartao && foco.getAttribute('data-fp'), focoUrl = null;
            if (focoCartao) cartoes.forEach(function (c, u) { if (c.el === focoCartao) focoUrl = u; });
            contaB.forEach(function (x) {
                x.n.textContent = l ? String(l.filter(function (a) { return x.serve(funcoes(a.manifest || {})); }).length) : '–';
                x.b.setAttribute('aria-pressed', filtro === x.id ? 'true' : 'false');
            });
            pintarResumo(); pintarRemovidos();
            if (l === null) {
                if (erroCarregar) lista.replaceChildren(mensagem(FP.t('Não foi possível ler os teus addons.'), FP.t('Tentar de novo'), 'addons-tentar', carregar));
                else {
                    var esq = el('div', 'fa-esqueleto'); esq.setAttribute('aria-label', FP.t('A carregar…'));
                    for (var i = 0; i < 3; i++) esq.appendChild(el('div', 'fa-cartao is-osso'));
                    lista.replaceChildren(esq);
                }
                return;
            }
            var v = visiveis(), novos = new Map();
            v.forEach(function (a, i) {
                var c = cartoes.get(a.transportUrl);
                if (!c || c.sig !== JSON.stringify(a)) c = cartao(a);
                novos.set(a.transportUrl, c);
                c.sobe.setAttribute('aria-disabled', i === 0 ? 'true' : 'false');
                c.desce.setAttribute('aria-disabled', i === v.length - 1 ? 'true' : 'false');
                pintarEstado(a.transportUrl, c);
            });
            cartoes = novos;
            if (!l.length) lista.replaceChildren(mensagem(FP.t('Ainda não tens addons. A app não traz nenhum: junta o primeiro com o endereço dele.'), largo ? null : FP.t('Juntar'), 'addons-primeiro', function () { abrirJuntar(); }));
            else if (!v.length) lista.replaceChildren(mensagem(FP.t('Nenhum dos teus addons faz isto.'), FP.t('Ver todos'), 'addons-todos', function () { filtro = ''; pintar(); }));
            else {
                // põe os cartões pela ordem, sem tirar do ecrã os que já estão no sítio
                [].slice.call(lista.children).forEach(function (n) { var fica = false; novos.forEach(function (c) { if (c.el === n) fica = true; }); if (!fica) n.remove(); });
                v.forEach(function (a, i) { var n = novos.get(a.transportUrl).el; if (lista.children[i] !== n) lista.insertBefore(n, lista.children[i] || null); });
                var c = focoUrl && novos.get(focoUrl);
                if (c) { var b = c.el.querySelector('[data-fp="' + focoDfp + '"]'); if (b && doc.activeElement !== b) b.focus({ preventScroll: true }); }
            }
        }
        function carregar() {
            erroCarregar = false; pintar();
            FP.store.addonsNow().then(function () { if (vivo) pintar(); }, function () { erroCarregar = true; if (vivo) pintar(); });
        }

        // #/addons?addon=<endereço>: abre «Juntar» já preenchido e tira o endereço da barra
        function doEndereco() {
            var q = location.hash.indexOf('?');
            var u = q < 0 ? '' : new URLSearchParams(location.hash.slice(q + 1)).get('addon');
            if (q >= 0) history.replaceState(history.state, '', location.pathname + location.search + '#/addons');
            if (u) FP.store.addonsNow().catch(function () {}).then(function () { if (vivo) abrirJuntar(String(u).trim().replace(/^stremio:\/\//i, 'https://')); });
        }
        function redimensionar() { if (largoQ() !== largo) { largo = largoQ(); folhas.slice().forEach(function (f) { f.fechar(true); }); montarLado(); pintar(); } }

        montarLado();
        var largar = FP.on('addons', function () { pintar(); });
        w.addEventListener('resize', redimensionar);
        carregar();
        doEndereco();
        return {
            el: pagina,
            update: function () { doEndereco(); return true; },
            destroy: function () {
                vivo = false; largar(); w.removeEventListener('resize', redimensionar);
                if (form) form.parar();
                folhas.slice().forEach(function (f) { f.fechar(true); });
            }
        };
    }
    FP.router.add('addons', vista);
})(window);
