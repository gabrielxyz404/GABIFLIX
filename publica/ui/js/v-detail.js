// A ficha de um filme ou de uma série: rota #/detail/<tipo>/<id>[/<vídeo>].
// Dois desenhos com a mesma ordem: largo (cena em ecrã inteiro e um bloco de informação; o resto vem a seguir) e estreito (imagem, ações, separadores).
// Cada zona só se refaz quando os dados dela mudam, e o que está por cima não anda quando chegam dados.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el, doc = document, raiz = doc.documentElement;

    var SVG = {
        trailer: 'M4.5 5.5h15v13h-15zM10 9.2v5.6l4.6-2.8z',
        fonte: 'M12 4.5 20 9l-8 4.5L4 9zM4 14l8 4.5 8-4.5',
        baixo: 'M6.5 9.5 12 15l5.5-5.5',
        esq: 'M14.5 6 8.5 12l6 6',
        dir: 'M9.5 6l6 6-6 6',
        olho: 'M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12zM12 8.8a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 1 0 0-6.4z',
        olhoCheio: 'M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12zM12 8.4a3.6 3.6 0 1 0 0 7.2 3.6 3.6 0 1 0 0-7.2zM12 10.4a1.6 1.6 0 1 1 0 3.2 1.6 1.6 0 1 1 0-3.2z'
    };
    var folha = null;   // a janela de fontes aberta: { fechar }
    FP.closeSheet = function () {
        if (!folha) return false;
        folha.fechar();
        return true;
    };

    function t(s, v) { return FP.t(s, v); }
    function largo() { var s = FP.scale || 1; return w.innerWidth >= 900 * s && w.innerHeight >= 560 * s; }
    function temLeitor() { return FP.hasNative(); }
    function calmo() { return w.matchMedia && w.matchMedia('(prefers-reduced-motion: reduce)').matches; }
    function https(u) { return typeof u === 'string' && /^https?:\/\//i.test(u) ? u : ''; }
    function lista(x) { return Array.isArray(x) ? x : typeof x === 'string' && x ? x.split(',').map(function (s) { return s.trim(); }) : []; }
    function icone(caminho, tam, cheio) { return FP.svg(caminho, tam || 20, cheio, 2); }
    function botao(classe, dfp) {
        var b = el('button', classe); b.type = 'button';
        if (dfp) b.setAttribute('data-fp', dfp);
        return b;
    }
    // refaz o conteúdo de um nó só quando a chave muda; quem tinha o foco (marcado com data-k) volta a tê-lo
    function zona(no, chave, fazer) {
        if (no._k === chave) return false;
        var a = doc.activeElement, k = a && no.contains(a) && a.getAttribute('data-k');
        no._k = chave;
        no.textContent = '';
        fazer(no);
        if (k) [].some.call(no.querySelectorAll('[data-k]'), function (n) { if (n.getAttribute('data-k') !== k) return false; n.focus({ preventScroll: true }); return true; });
        return true;
    }

    // ====================== dados do título ======================
    function minutos(m) {
        var h = Math.floor(m / 60), r = m % 60;
        return h ? h + 'h' + (r ? ' ' + r + 'min' : '') : r + 'min';
    }
    function duracao(s) {
        var m = /^\s*(\d+)\s*(min|mins|minutes|m)?\.?\s*$/i.exec(String(s || ''));
        return m ? (Number(m[1]) ? minutos(Number(m[1])) : '') : String(s || '').trim();
    }
    function ligacoes(m, categoria, outros) {
        var l = lista(m && m.links).filter(function (x) { return x && x.category === categoria && x.name; }).map(function (x) { return x.name; });
        for (var i = 0; !l.length && i < outros.length; i++) l = lista(m && m[outros[i]]).filter(Boolean);
        return l.map(String);
    }
    function generos(m) {
        return ligacoes(m, 'Genres', ['genres', 'genre']).slice(0, 3).map(function (g) { return FP.genre ? FP.genre(g) : t(g); });
    }
    function classificacao(m) {
        var x = m.certification || m.rated || m.contentRating || m.ageRating || (m.app_extras && m.app_extras.certification);
        x = String(x || '').trim();
        return x && x.length <= 8 && !/^(n\/a|not rated|unrated|none)$/i.test(x) ? x : '';
    }
    function pessoas(m) {
        var fotos = {};
        var extras = (m && m.app_extras) || {};
        lista(extras.cast).concat(lista(extras.directors)).forEach(function (p) {
            if (p && p.name && /^https:\/\//i.test(p.photo || '')) fotos[p.name] = p.photo;
        });
        var visto = {}, out = [];
        function juntar(nomes, max, papel) {
            var n = 0;
            nomes.forEach(function (nome) {
                nome = String(nome).trim();
                if (!nome || visto[nome.toLowerCase()] || n >= max) return;
                visto[nome.toLowerCase()] = 1; n++;
                out.push({ nome: nome, papel: papel, foto: fotos[nome] || '' });
            });
        }
        var atores = ligacoes(m, 'Cast', ['cast']), real = ligacoes(m, 'Directors', ['director', 'directors']);
        juntar(atores, 8, '');
        juntar(real, 2, 'Realizador');
        return { todas: out, atores: atores.slice(0, 3), real: real.slice(0, 2) };
    }
    function numeroDe(v) { return v.episode != null ? v.episode : v.number != null ? v.number : 0; }
    function epocaDe(v) { return v.season != null ? v.season : 1; }
    function porOrdem(a, b) { return epocaDe(a) - epocaDe(b) || numeroDe(a) - numeroDe(b); }
    function diaDe(v) { return String(v.released || v.firstAired || '').slice(0, 10); }
    function porEstrear(v) { var d = diaDe(v); return !!d && d > FP.today(); }
    function nomeEp(v) {
        var n = String((v && (v.name || v.title)) || '').trim();
        return !n || /^\d+$/.test(n) || /^(episode|epis[oó]dio|[eé]pisode|folge|ep\.?|cap[ií]tulo|chapter)\s*#?\s*\d+$/i.test(n) ? '' : n;
    }
    function etiqueta(v) { return v ? 'T' + epocaDe(v) + ':E' + numeroDe(v) : ''; }
    // «2 fev. 2025»: em português o navegador daria só números
    function dataCurta(dia) {
        var d = new Date(dia + 'T12:00:00');
        if (isNaN(d)) return '';
        if (FP.lang() !== 'pt') return FP.fmtDate(d);
        return d.getDate() + ' ' + FP.fmtDate(d, { month: 'short' }) + ' ' + d.getFullYear();
    }
    function idTrailer(m) {
        if (!m) return '';
        var a = (m.trailerStreams || [])[0], id = (a && (a.ytId || a.yt)) || ((m.trailers || [])[0] || {}).source;
        return /^[A-Za-z0-9_-]{6,20}$/.test(String(id || '')) ? String(id) : '';
    }

    // ====================== qualidade (só do que as fontes dizem) ======================
    function qualidade(fontes) {
        var S = FP.sources, melhor = 0, hdr = false, dv = false, atmos = false, cinco = false, audioPt = false, legPt = false;
        if (!S || !S.parse) return [];
        (fontes || []).forEach(function (f) {
            try {
                var texto = (f.name || '') + '\n' + (f.description || f.title || '') + '\n' + ((f.behaviorHints && f.behaviorHints.filename) || '');
                var q = S.parse(f).rank, e = S.res && S.res.state ? S.res.state(f) : null, falso = !!e && (e.s === 1 || e.s === 2), v = 0;
                if (e && e.s === 1) v = 3.5;
                else if (e && e.s === 2) v = e.h >= 1000 ? 3 : e.h >= 700 ? 2 : 1;
                else v = q;
                if (v > melhor) melhor = v;
                if (!falso && S.hdr) {
                    var h = S.hdr(f) || '';
                    if (h.indexOf('HDR') >= 0) hdr = true;
                    if (h.indexOf('Dolby Vision') >= 0 || h.indexOf('DV') >= 0) dv = true;
                }
                if (/\batmos\b/i.test(texto)) atmos = true;
                if (/(^|[^\d])[57]\.1(?!\d)/.test(texto)) cinco = true;
                if (S.langs && S.langCodes && S.langCodes(S.langs(f)).indexOf('PT') >= 0) audioPt = true;
                if (/\b(legendas?|legendado|subs?|subtitles?)\b[^\n|]{0,10}?\b(pt(?!-?br)(-?pt)?|por|portugu[eê]s|portuguese)\b|\b(pt(-?pt)?|por|portuguese)[ ._-]?(subs?|subtitles?|legendas)\b/i.test(texto)) legPt = true;
            } catch (x) {}
        });
        var res = melhor === 4 ? '4K' : melhor === 3.5 ? t('4K (ampliado)') : melhor === 3 ? '1080p' : melhor === 2 ? '720p' : '';
        var todas = [];
        if (res) todas.push({ x: res, curto: melhor >= 3.5 });
        if (hdr) todas.push({ x: 'HDR', curto: true });
        if (dv) todas.push({ x: 'Dolby Vision', curto: !hdr });
        if (atmos) todas.push({ x: 'Atmos' }); else if (cinco) todas.push({ x: '5.1' });
        if (audioPt) todas.push({ x: t('Áudio PT') });
        if (legPt) todas.push({ x: t('Legendas PT'), curto: true, breve: 'PT' });
        return todas;
    }

    // ====================== a vista ======================
    function ficha(partes) {
        var tipo = partes[0], id = partes[1], doEndereco = partes[2] || '';
        if (!tipo || !id) return null;
        var dica = (FP.hint && FP.hint[id]) || null;
        var meta = null, falhou = false, sinopsePt = null, sinopseOk = false, onde = [], morto = false;
        var fontes = {}, desligar = [], relogios = [], ui = null, emLargo = largo();
        var epoca = null, separador = null, aberta = false, imagem = { url: '', nivel: 0 }, logo = { estado: '' };
        var agendado = 0, abriuDoEndereco = false, avisado = {};
        var chaveEpoca = 'fp.d.season.' + id;
        try { var g = w.sessionStorage.getItem(chaveEpoca); if (g !== null) epoca = Number(g); } catch (e) {}

        var main = el('main', 'fp-d'); main.id = 'fp-detail'; main.setAttribute('data-fp', 'detail');
        var vigia = FP.visWatcher();

        // ---------- derivados ----------
        function videos() { return (meta && meta.videos) || []; }
        function serie() { return tipo === 'series' || videos().length > 1; }
        function episodios() {
            var v = videos().filter(function (x) { return x && x.id; });
            var normais = v.filter(function (x) { return epocaDe(x) > 0; });
            return (normais.length ? normais : v).slice().sort(porOrdem);
        }
        function epocas() {
            var s = [];
            videos().forEach(function (v) { if (v && v.id && s.indexOf(epocaDe(v)) < 0) s.push(epocaDe(v)); });
            return s.sort(function (a, b) { return (a === 0) - (b === 0) || a - b; });   // «Especiais» no fim
        }
        function videoDe(vid) { return videos().filter(function (v) { return v.id === vid; })[0] || null; }
        function item() { return (FP.store && FP.store.item(id)) || null; }
        function nome() {
            var pt = FP.lang() === 'pt';
            return (pt && dica && dica.name) || (meta && meta.name) || FP.nm(dica) || (dica && dica.name) || '';
        }
        function alvo() {
            if (!serie()) return doEndereco || (meta && meta.behaviorHints && meta.behaviorHints.defaultVideoId) || id;
            if (doEndereco) return doEndereco;
            if (!meta) return '';
            var it = item(), eps = episodios();
            if (it) {
                var p = FP.store.plan(it, videos());
                if (p.kind !== 'NONE' && p.videoId && videoDe(p.videoId)) return p.videoId;
                if (it.state.video_id && videoDe(it.state.video_id)) return it.state.video_id;
            }
            return eps.length ? eps[0].id : '';
        }
        function retomar(vid) {
            var it = item();
            if (!it || !vid) return false;
            var s = it.state, filme = !serie();
            return s.timeOffset > 5000 && s.duration > 0 && (filme || s.video_id === vid) && !FP.continuar.isDone(s, filme);
        }
        function paraTocar() {
            var m = Object.assign({}, dica, meta);
            m.id = id; m.type = tipo; m.name = nome(); m.poster = (meta && meta.poster) || (dica && dica.poster) || '';
            return m;
        }
        function sinopse() { return sinopseOk ? String(sinopsePt || (meta && meta.description) || '').trim() : ''; }
        function factos() {
            var m = meta || dica || {}, out = [];
            var ano = String(m.releaseInfo || m.year || '').trim();
            if (ano) out.push(ano.replace(/-\s*$/, '\u2013'));
            if (!serie()) { var d = duracao(m.runtime); if (d) out.push(d); }
            else {
                var n = epocas().filter(function (s) { return s > 0; }).length;
                if (n) out.push(n === 1 ? t('1 temporada') : t('{n} temporadas', { n: n }));
            }
            var nota = m.imdbRating || ligacoes(m, 'imdb', [])[0];
            if (nota) out.push('IMDb ' + nota);
            var c = classificacao(m);
            if (c) out.push({ classe: c });
            return out;
        }
        function linhaEpisodio(vid) {
            var v = videoDe(vid);
            if (!v) return '';
            return [etiqueta(v), nomeEp(v)].filter(Boolean).join(' \u00b7 ');
        }

        // ---------- redesenho ----------
        function agendar() {
            if (agendado || morto) return;
            agendado = setTimeout(function () { agendado = 0; desenhar(); }, 0);
        }
        function depois(ms, f) { relogios.push(setTimeout(function () { if (!morto) f(); }, ms)); }

        // ---------- fontes ----------
        function pedirFontes(vid) {
            if (!vid || fontes[vid] || !meta) return;
            var f = fontes[vid] = { lista: [], fim: false, cala: null };
            function chegou(l, fim) {
                if (morto) return;
                f.lista = l; f.fim = fim;
                if (folha && folha.video === vid) folha.actualizar();
                if (vid === alvo()) { if (fim) aquecer(vid, l); agendar(); }
            }
            FP.store.addonsNow().then(function (addons) {
                if (!morto) f.cala = FP.addons.streams(addons || [], tipo, vid, chegou);
            }, function () { chegou([], true); });
        }
        // avisa o leitor do endereço que o «Continuar» vai abrir
        function aquecer(vid, l) {
            if (avisado[vid] || !item() || !FP.store.warmContinue) return;
            if (!serie() && !retomar(vid)) return;
            if (FP.store.warmContinue({ id: id, type: tipo }, vid, l)) avisado[vid] = true;
        }

        // ---------- tocar ----------
        function escolher(fonte, vid) {
            var passou = false;
            if (FP.player.play(paraTocar(), vid, fonte, Date.now())) passou = true;
            else if (temLeitor() && fonte && !/^https?:\/\//i.test(fonte.url || '') && FP.sources && FP.sources.external && FP.sources.external(fonte)) {
                FP.openExternal(FP.sources.external(fonte));
                passou = true;
            }
            if (passou) { FP.closeSheet(); return; }
            var aviso = temLeitor() ? t('Esta fonte não tem um link direto que o player consiga abrir.')
                : t('O leitor de vídeo no browser ainda não está disponível nesta versão. Usa a app FramePlay no Mac ou no telemóvel para ver.');
            if (!folha || folha.video !== vid) abrirJanela(vid, false);
            if (folha) folha.aviso(aviso);
        }
        function ordenadas(l) { return FP.sources && FP.sources.ordered ? FP.sources.ordered(l) : l; }
        function tocarPrincipal() {
            var vid = alvo();
            if (!vid || !meta) return;
            if (!temLeitor() && !serie()) {
                var f = fontes[vid];
                if (f && f.lista.length) escolher(ordenadas(f.lista)[0], vid);
                return;
            }
            if (FP.dl && FP.dl.playIfDownloaded(vid)) return;
            if (temLeitor() && (retomar(vid) || (serie() && item() && FP.store.latestSourceOfSeries(id)))) {
                FP.store.resumeDirect(paraTocar(), vid, function () { if (!morto) abrirJanela(vid, false); });
            } else abrirJanela(vid, !temLeitor());
        }

        // ---------- janela de fontes ----------
        function subtituloDe(vid) {
            if (serie()) return linhaEpisodio(vid);
            var m = meta || dica || {};
            return [m.releaseInfo || m.year, duracao(m.runtime)].filter(Boolean).join(' \u00b7 ');
        }
        function abrirJanela(vid, sozinho) {
            if (!vid || morto) return;
            FP.closeSheet();
            pedirFontes(vid);
            if (temLeitor() && !sozinho && FP.fontesView) janelaCartoes(vid);
            else janelaSimples(vid, sozinho);
        }
        function janelaCartoes(vid) {
            var caixa = el('div'); caixa.id = 'fp-sheet';
            doc.body.appendChild(caixa);
            var vista, aberta = true;
            function fechar() {
                if (!aberta) return;
                aberta = false; folha = null;
                doc.removeEventListener('keydown', tecla);
                if (vista) vista.destroy();
                caixa.remove();
            }
            function tecla(e) { if (e.key === 'Escape' && !e.defaultPrevented) { e.preventDefault(); fechar(); } }
            vista = FP.fontesView({
                root: caixa, title: nome(), sub: subtituloDe(vid), backdrop: (meta && meta.background) || '',
                onPick: function (f) { escolher(f, vid); }, onClose: fechar, onAddons: function () { fechar(); FP.router.go('#/addons'); }
            });
            if (vista.root && !vista.root.isConnected) caixa.appendChild(vista.root);
            doc.addEventListener('keydown', tecla);
            folha = {
                video: vid, fechar: fechar,
                actualizar: function () { var f = fontes[vid]; if (f) vista.update(f.lista, f.fim); },
                aviso: function (s) { vista.setNotice(s); }
            };
            folha.actualizar();
        }
        function janelaSimples(vid, sozinho) {
            var estado = { auto: sozinho, aviso: '', desde: Date.now() }, relogio = 0;
            var f = FP.folha({
                titulo: sozinho ? t('Preparando…') : t('Escolher fonte'), classe: 'fp-d-folha',
                aoFechar: function () { clearTimeout(relogio); folha = null; }
            });
            f.raiz.id = 'fp-sheet';
            var x = botao('fp-d-folha-x', 'sheet-close'); x.setAttribute('aria-label', t('Fechar')); x.appendChild(icone(FP.ICON.close));
            x.addEventListener('click', function () { f.fechar(); });
            var sub = el('p', 'fp-d-folha-sub', [nome(), subtituloDe(vid)].filter(Boolean).join(' \u00b7 '));
            var aviso = el('p', 'fp-d-folha-aviso'); aviso.setAttribute('role', 'alert');
            var linhas = el('div', 'fp-d-folha-l'), fim = el('div', 'fp-d-folha-fim'); fim.setAttribute('role', 'status');
            [x, sub, aviso, linhas, fim].forEach(function (n) { f.caixa.appendChild(n); });
            var titulo = f.caixa.querySelector('.fx-folha-t');
            function tentar() {
                var d = fontes[vid];
                if (!estado.auto || !d) return;
                if (d.lista.length && (d.fim || Date.now() - estado.desde >= 6000)) {
                    estado.auto = false;
                    if (titulo) titulo.textContent = t('Escolher fonte');
                    escolher(ordenadas(d.lista)[0], vid);
                } else if (d.fim) {
                    estado.auto = false;
                    if (titulo) titulo.textContent = t('Escolher fonte');
                }
            }
            function actualizar() {
                var d = fontes[vid] || { lista: [], fim: false }, l = ordenadas(d.lista);
                aviso.textContent = estado.aviso; aviso.hidden = !estado.aviso;
                zona(linhas, l.map(function (s) { return s.url || s.infoHash || s.name; }).join('|'), function (no) {
                    l.forEach(function (s, i) {
                        var b = botao('fp-d-fonte', 'sheet-source'); b.setAttribute('data-k', 's' + i);
                        b.appendChild(el('b', null, s.name || (s.addon && s.addon.name) || ''));
                        if (s.description) b.appendChild(el('span', null, s.description));
                        if (FP.sources && FP.sources.isTorrent && FP.sources.isTorrent(s)) b.appendChild(el('em', null, t('Torrent: sem ligação direta, não toca')));
                        else if (FP.phone() && FP.sources && FP.sources.heavy && FP.sources.heavy.test((s.name || '') + ' ' + (s.description || ''))) b.appendChild(el('em', null, t('O áudio pode não tocar no telemóvel')));
                        b.addEventListener('click', function () { escolher(s, vid); });
                        no.appendChild(b);
                    });
                });
                zona(fim, d.fim ? (l.length ? 'ok' : 'vazio') : (l.length ? 'mais' : 'procura'), function (no) {
                    if (!d.fim) { no.appendChild(el('p', null, l.length ? t('A procurar mais fontes…') : t('A procurar fontes…'))); return; }
                    if (l.length) return;
                    no.appendChild(el('p', 'fp-d-folha-nada', t('Nenhuma fonte encontrada.')));
                    no.appendChild(el('p', null, t('As fontes vêm dos seus addons.')));
                    var a = botao('fp-d-sec', 'sheet-addons'); a.textContent = t('Abrir Addons');
                    a.addEventListener('click', function () { f.fechar(); FP.router.go('#/addons'); });
                    no.appendChild(a);
                });
                tentar();
            }
            folha = { video: vid, fechar: f.fechar, actualizar: actualizar, aviso: function (s) { estado.aviso = s; actualizar(); } };
            if (sozinho) relogio = setTimeout(function () { if (folha && folha.video === vid) tentar(); }, 6050);
            actualizar();
        }

        // ---------- as outras ações ----------
        function comSessao() {
            if (FP.api.signedIn()) return true;
            FP.router.go('#/login');
            return false;
        }
        function falhaGravar() { if (FP.toast) FP.toast('error', t('Não foi possível guardar'), t('Verifica a ligação e tenta de novo.')); }
        function maisTarde() {
            if (!comSessao()) return;
            FP.store.setInLibrary(paraTocar(), !FP.store.inLibrary(id)).catch(falhaGravar);
            agendar();
        }
        function visto() {
            if (serie()) return doEndereco ? FP.store.episodeWatched(id, doEndereco, videos()) : false;
            var it = item();
            return !!it && (it.state.flaggedWatched > 0 || it.state.timesWatched > 0);
        }
        function marcarVisto() {
            if (!comSessao()) return;
            FP.store.setWatched(paraTocar(), serie() ? doEndereco : null, !visto(), videos()).catch(falhaGravar);
            agendar();
        }
        function trailer() {
            var yt = idTrailer(meta), nat = w.FramePlayNative || w.GabiFlixNative;
            if (!yt) return;
            if (FP.app === 'mac' && nat && nat.playTrailer) { try { nat.playTrailer(yt, nome()); return; } catch (e) {} }
            else if (FP.app === 'android' && FP.trailer && FP.trailer.open(yt, nome())) return;
            FP.openExternal('https://www.youtube.com/watch?v=' + encodeURIComponent(yt));
        }

        // ---------- «Anular» ----------
        var anular = null;
        function largarAnular() { if (anular) { clearTimeout(anular.t); anular.no.remove(); anular = null; } }
        function avisarAnular(texto, desfaz) {
            largarAnular();
            var no = el('div', 'fp-d-undo'); no.setAttribute('role', 'status'); no.setAttribute('data-fp', 'season-undo');
            no.appendChild(el('span', null, texto));
            var b = botao('fp-d-undo-b', 'season-undo-btn'); b.textContent = t('Anular');
            b.addEventListener('click', function () {
                largarAnular();
                Promise.resolve(desfaz()).catch(falhaGravar);
                if (ui && ui.marcar && !ui.marcar.hidden) ui.marcar.focus({ preventScroll: true });
            });
            no.appendChild(b);
            doc.body.appendChild(no);
            anular = { no: no, t: setTimeout(largarAnular, 7000) };
        }
        function marcarTemporada() {
            if (!comSessao()) return;
            var ids = FP.store.airedOfSeason(videos(), ui.epocaActual);
            if (!ids.length) return;
            var todas = ids.every(function (v) { return FP.store.episodeWatched(id, v, videos()); });
            epoca = ui.epocaActual;   // o alvo passa à temporada seguinte; a vista fica na que se marcou
            FP.store.setSeasonWatched(paraTocar(), ids, !todas, videos()).then(function (desfaz) {
                if (morto) return;
                avisarAnular(todas ? t('Temporada desmarcada') : t('Temporada marcada como vista'), desfaz);
                agendar();
            }, falhaGravar);
            agendar();
        }

        // ====================== construção ======================
        function construir() {
            var u = { epocaActual: null };
            main.textContent = '';
            main.className = 'fp-d ' + (emLargo ? 'is-wide' : 'is-narrow') + (FP.app === 'mac' ? ' is-mac' : '');
            raiz.setAttribute(emLargo ? 'data-fp-dw' : 'data-fp-dp', '1');
            raiz.removeAttribute(emLargo ? 'data-fp-dp' : 'data-fp-dw');

            u.fundo = el('div', 'fp-d-bg'); u.fundo.setAttribute('aria-hidden', 'true');
            u.marca = el('span', 'fp-d-mono'); u.fundo.appendChild(u.marca);
            u.imgs = el('div', 'fp-d-imgs'); u.fundo.appendChild(u.imgs);
            u.fundo.appendChild(el('div', 'fp-d-shade'));
            u.titulo = el('h1', 'fp-d-title');
            u.factos = el('div', 'fp-d-facts');
            u.generos = el('p', 'fp-d-genres');
            u.episodio = el('p', 'fp-d-epline'); u.episodio.hidden = !doEndereco;
            u.qual = el('div', 'fp-d-qual');
            u.principal = botao('fp-d-play', 'play');
            u.principal.appendChild(icone(FP.ICON.play, 20, true));
            u.pTexto = el('span', 'fp-d-play-t'); u.principal.appendChild(u.pTexto);
            u.pResta = el('span', 'fp-d-play-left'); u.principal.appendChild(u.pResta);
            u.pBarra = el('span', 'fp-d-play-bar'); u.pBarra.appendChild(el('i')); u.principal.appendChild(u.pBarra);
            u.principal.addEventListener('click', tocarPrincipal);
            u.acoes = el('div', 'fp-d-acts');
            function acao(dfp, f) {
                var b = botao('fp-d-act', dfp);
                b._ic = el('span', 'fp-d-act-ic'); b._tx = el('span', 'fp-d-act-t');
                b.appendChild(b._ic); b.appendChild(b._tx);
                b.addEventListener('click', f);
                u.acoes.appendChild(b);
                return b;
            }
            u.later = acao('later', maisTarde);
            u.trailer = acao('trailer', trailer);
            u.seen = acao('seen', marcarVisto);
            u.fonte = acao('choose', function () { abrirJanela(alvo(), false); });

            // episódios
            u.epocas = el('div', 'fp-d-seasons'); u.epocas.setAttribute('role', 'group'); u.epocas.setAttribute('aria-label', t('Temporadas'));
            u.marcar = botao('fp-d-sec fp-d-mark', 'season-mark'); u.marcar.addEventListener('click', marcarTemporada);
            u.eps = el('div', 'fp-d-eps');
            u.cast = el('div', 'fp-d-people');

            if (emLargo) construirLargo(u); else construirEstreito(u);
            imagem = { url: '', nivel: 0 };
            ui = u;
        }
        // uma fila horizontal com setas para o rato
        function fila(trilho, classe) {
            var caixa = el('div', 'fp-d-track ' + (classe || ''));
            function seta(cls, caminho, sentido, rotulo) {
                var b = botao('fp-d-arrow ' + cls); b.tabIndex = -1; b.setAttribute('aria-label', rotulo); b.appendChild(icone(caminho));
                b.hidden = true;
                b.addEventListener('click', function () { trilho.scrollBy({ left: sentido * Math.max(240, trilho.clientWidth * 0.8), behavior: calmo() ? 'auto' : 'smooth' }); });
                return b;
            }
            var a = seta('is-prev', SVG.esq, -1, t('Anterior')), s = seta('is-next', SVG.dir, 1, t('Seguinte'));
            function ver() {
                a.hidden = trilho.scrollLeft < 4;
                s.hidden = trilho.scrollLeft + trilho.clientWidth > trilho.scrollWidth - 4;
            }
            trilho.addEventListener('scroll', ver, { passive: true });
            trilho.addEventListener('keydown', function (e) {
                if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
                var l = [].slice.call(trilho.querySelectorAll('button')), i = l.indexOf(doc.activeElement);
                if (i < 0) return;
                e.preventDefault();
                var n = l[i + (e.key === 'ArrowRight' ? 1 : -1)];
                if (n) n.focus();
            });
            trilho._ver = ver;
            caixa.appendChild(trilho); caixa.appendChild(a); caixa.appendChild(s);
            return caixa;
        }
        function construirLargo(u) {
            var primeiro = el('section', 'fp-d-first'), bloco = el('div', 'fp-d-info');
            u.sinopse = botao('fp-d-desc', 'more'); u.sinopse.hidden = true;
            u.sinopse.addEventListener('click', function () { aberta = !aberta; u.sinopse.classList.toggle('is-open', aberta); u.sinopse.setAttribute('aria-expanded', String(aberta)); });
            u.com = el('p', 'fp-d-with');
            [u.titulo, u.factos, u.generos, u.episodio, u.qual, u.sinopse, u.com, u.principal, u.acoes].forEach(function (n) { bloco.appendChild(n); });
            u.cue = botao('fp-d-cue', 'cue'); u.cueT = el('span'); u.cue.appendChild(u.cueT); u.cue.appendChild(icone(SVG.baixo));
            u.cue.style.visibility = 'hidden';
            u.cue.addEventListener('click', function () {
                var alvoFila = !u.filaEps.hidden ? u.filaEps : u.filaCast;
                var y = alvoFila.getBoundingClientRect().top + (w.scrollY || 0) - 72;
                w.scrollTo({ top: y, behavior: calmo() ? 'auto' : 'smooth' });
                var b = alvoFila.querySelector('button');
                if (b) b.focus({ preventScroll: true });
            });
            primeiro.appendChild(bloco); primeiro.appendChild(u.cue);

            u.filaEps = el('section', 'fp-d-row'); u.filaEps.hidden = true; u.filaEps.setAttribute('aria-label', t('Episódios'));
            var cab = el('div', 'fp-d-row-head'); cab.appendChild(el('h2', null, t('Episódios'))); cab.appendChild(u.marcar);
            u.filaEps.appendChild(cab); u.filaEps.appendChild(fila(u.epocas, 'is-seasons')); u.filaEps.appendChild(fila(u.eps, 'is-eps'));
            var nomeElenco = FP.app === 'mac' ? t('Elenco') : t('Elenco e realização');
            u.filaCast = el('section', 'fp-d-row'); u.filaCast.hidden = true; u.filaCast.setAttribute('aria-label', nomeElenco);
            u.filaCast.appendChild(el('h2', null, nomeElenco)); u.filaCast.appendChild(fila(u.cast, 'is-cast'));
            [u.fundo, primeiro, u.filaEps, u.filaCast].forEach(function (n) { main.appendChild(n); });
        }
        function construirEstreito(u) {
            var topo = el('section', 'fp-d-hero'), cab = el('div', 'fp-d-head'), corpo = el('div', 'fp-d-body');
            cab.appendChild(u.titulo); cab.appendChild(u.factos);
            topo.appendChild(u.fundo); topo.appendChild(cab);
            u.abas = el('div', 'fp-d-tabs'); u.abas.setAttribute('role', 'tablist');
            u.aba = {}; u.painel = {};
            [['eps', 'Episódios'], ['about', 'Sobre'], ['cast', 'Elenco']].forEach(function (a) {
                var k = a[0], b = botao('fp-d-tab', 'tab-' + k); b.textContent = t(a[1]);
                b.id = 'fp-d-tab-' + k; b.setAttribute('role', 'tab'); b.setAttribute('aria-controls', 'fp-d-panel-' + k);
                b.addEventListener('click', function () { separador = k; verSeparador(); });
                u.abas.appendChild(b); u.aba[k] = b;
                var p = el('div', 'fp-d-panel is-' + k); p.id = 'fp-d-panel-' + k; p.setAttribute('data-fp', 'panel-' + k);
                p.setAttribute('role', 'tabpanel'); p.setAttribute('aria-labelledby', b.id);
                u.painel[k] = p;
            });
            u.abas.addEventListener('keydown', function (e) {
                if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
                var l = ['eps', 'about', 'cast'].filter(function (k) { return !u.aba[k].hidden; }), i = l.indexOf(separador);
                e.preventDefault();
                separador = l[(i + (e.key === 'ArrowRight' ? 1 : -1) + l.length) % l.length];
                verSeparador(); u.aba[separador].focus();
            });
            u.painel.eps.appendChild(u.epocas); u.painel.eps.appendChild(u.marcar); u.painel.eps.appendChild(u.eps);
            u.sinopse = el('p', 'fp-d-desc');
            u.mais = botao('fp-d-more', 'more'); u.mais.textContent = t('… mais'); u.mais.hidden = true;
            u.mais.addEventListener('click', function () {
                aberta = !aberta;
                u.sinopse.classList.toggle('is-open', aberta);
                u.mais.textContent = aberta ? t('menos') : t('… mais'); u.mais.setAttribute('aria-expanded', String(aberta));
            });
            u.info = el('dl', 'fp-d-dl');
            u.painel.about.appendChild(u.sinopse); u.painel.about.appendChild(u.mais); u.painel.about.appendChild(u.info);
            u.painel.cast.appendChild(u.cast);
            [u.qual, u.episodio, u.principal, u.acoes, u.abas, u.painel.eps, u.painel.about, u.painel.cast].forEach(function (n) { corpo.appendChild(n); });
            main.appendChild(topo); main.appendChild(corpo);
        }
        function verSeparador() {
            var comEps = serie() && !doEndereco;
            ui.aba.eps.hidden = !comEps;
            var k = separador || (comEps ? 'eps' : 'about');
            if (k === 'eps' && !comEps) k = 'about';
            separador = separador && k;
            Object.keys(ui.aba).forEach(function (n) {
                var on = n === k;
                ui.aba[n].setAttribute('aria-selected', String(on)); ui.aba[n].tabIndex = on ? 0 : -1;
                ui.painel[n].hidden = !on;
            });
            if (k === 'about') medirSinopse();
        }
        function medirSinopse() {
            if (!ui || !ui.mais || aberta) return;
            var s = ui.sinopse;
            ui.mais.hidden = !(s.scrollHeight > s.clientHeight + 1);
        }

        // ====================== desenho ======================
        function desenhar() {
            if (morto) return;
            if (falhou) { erro(); return; }
            var u = ui, m = meta || dica || {}, n = nome(), vid = alvo(), eSerie = serie();
            main.setAttribute('aria-busy', String(!meta));

            desenharImagem(m);
            desenharTitulo(n);
            var f = factos();
            zona(u.factos, JSON.stringify([f, !!meta]), function (no) {
                f.forEach(function (x) { no.appendChild(x.classe ? el('span', 'fp-d-cert', x.classe) : el('span', null, x)); });
                if (!f.length && !meta) esqueleto(no, 'fp-d-sk is-line', 1);
            });
            var g = generos(m);
            if (emLargo) { u.generos.textContent = g.join(', '); u.generos.hidden = !g.length; }
            u.episodio.hidden = !doEndereco;
            if (doEndereco) u.episodio.textContent = linhaEpisodio(doEndereco) || '\u00a0';

            var d = fontes[vid], q = d ? qualidade(d.lista) : [];
            if (emLargo) q = q.slice(0, 5); else q = q.filter(function (x) { return x.curto; });
            zona(u.qual, q.map(function (x) { return x.x; }).join('|'), function (no) {
                q.forEach(function (x) {
                    var s = el('span', 'fp-d-badge', !emLargo && x.breve ? x.breve : x.x);
                    if (!emLargo && x.breve) { s.title = x.x; s.setAttribute('aria-label', x.x); s.setAttribute('role', 'img'); }
                    no.appendChild(s);
                });
            });

            desenharPrincipal(vid, eSerie, d);
            desenharAcoes(vid, eSerie);

            var p = pessoas(m), txt = sinopse();
            if (emLargo) {
                u.sinopse.hidden = !txt;
                if (u.sinopse.textContent !== txt) u.sinopse.textContent = txt;
                u.sinopse.setAttribute('aria-expanded', String(aberta));
                zona(u.com, p.atores.join('|') + '/' + p.real.join('|'), function (no) {
                    if (p.atores.length) no.appendChild(el('span', null, t('Com {nomes}', { nomes: p.atores.join(', ') })));
                    if (p.real.length) no.appendChild(el('span', null, t('Realização') + ': ' + p.real.join(', ')));
                });
                u.com.hidden = !p.atores.length && !p.real.length;
            } else {
                zona(u.sinopse, !sinopseOk || !meta ? 'espera' : 't:' + txt, function (no) {
                    if (!sinopseOk || !meta) esqueleto(no, 'fp-d-sk is-line', 3);
                    else no.textContent = txt || t('Sem sinopse.');
                });
                zona(u.info, JSON.stringify([g, p.real, onde]), function (no) {
                    function par(k, v) { if (!v) return; no.appendChild(el('dt', null, k)); no.appendChild(el('dd', null, v)); }
                    par(t('Géneros'), g.join(', '));
                    par(t('Realização'), p.real.join(', '));
                    par(t('Onde'), onde.map(function (x) { return (x && x.name) || x; }).filter(function (x) { return typeof x === 'string'; }).join(', '));
                });
            }
            desenharElenco(p.todas);
            desenharEpisodios(eSerie, vid);
            if (emLargo) {
                u.filaEps.hidden = !eSerie;
                u.filaCast.hidden = !p.todas.length;
                u.cueT.textContent = eSerie ? t('Episódios') : t('Elenco');
                u.cue.style.visibility = eSerie || p.todas.length ? '' : 'hidden';
                [u.epocas, u.eps, u.cast].forEach(function (x) { if (x._ver) x._ver(); });
            } else verSeparador();

            if (meta) {
                pedirFontes(vid);
                if (vid && item()) aquecer(vid);
                if (doEndereco && !abriuDoEndereco) { abriuDoEndereco = true; abrirJanela(doEndereco, false); }
            }
        }
        function esqueleto(no, classe, n) {
            for (var i = 0; i < n; i++) {
                var s = el('span', classe); s.setAttribute('aria-hidden', 'true');
                no.appendChild(s); vigia.watch(s);
            }
        }
        function erro() {
            FP.closeSheet();
            main.className = 'fp-d is-error';
            main.textContent = '';
            var c = el('div', 'fp-nf'); c.appendChild(FP.img('../images/empty.png', true));
            c.appendChild(el('h1', 'fp-nf-label', t('Não foram encontrados metadados!')));
            var b = botao('fp-d-sec', 'back'); b.textContent = t('Voltar'); b.addEventListener('click', function () { FP.router.back(); });
            c.appendChild(b); main.appendChild(c);
        }
        // a imagem só se troca por uma melhor, e só depois de carregada
        function desenharImagem(m) {
            var u = ui, ret = !emLargo && w.innerHeight >= w.innerWidth, c = [];
            var v = doEndereco && videoDe(doEndereco);
            if (v && https(v.thumbnail) && !emLargo) c.push({ url: v.thumbnail, nivel: 5 });
            function junta(o, base) {
                if (!o) return;
                var fundo = https(o.background), cartaz = https(o.poster);
                if (ret) { if (cartaz) c.push({ url: cartaz, nivel: base + 1 }); if (fundo) c.push({ url: fundo, nivel: base }); }
                else { if (fundo) c.push({ url: fundo, nivel: base + 1 }); if (cartaz) c.push({ url: cartaz, nivel: base - 1, cartaz: true }); }
            }
            junta(meta, 3); junta(dica, 2);
            c.sort(function (a, b) { return b.nivel - a.nivel; });
            u.marca.textContent = nome().charAt(0).toUpperCase();
            tentarImagem(c, 0);
        }
        function tentarImagem(c, i) {
            var x = c[i], u = ui;
            if (!x || x.nivel <= imagem.nivel || x.url === imagem.url) return;
            if (imagem.aCarregar === x.url) return;
            imagem.aCarregar = x.url;
            var img = el('img'); img.alt = ''; img.decoding = 'async';
            img.onload = function () {
                if (morto || ui !== u || x.nivel <= imagem.nivel) return;
                imagem.url = x.url; imagem.nivel = x.nivel;
                img.className = 'is-ready' + (x.cartaz ? ' is-poster' : '');
                var velhas = [].slice.call(u.imgs.children);
                u.imgs.appendChild(img);
                setTimeout(function () { velhas.forEach(function (n) { n.remove(); }); }, calmo() ? 0 : 320);
            };
            img.onerror = function () {
                if (morto || ui !== u) return;
                imagem.aCarregar = '';
                c.splice(i, 1);
                tentarImagem(c, i);
            };
            img.src = x.url;
        }
        function desenharTitulo(n) {
            var u = ui, url = FP.app === 'mac' && emLargo && meta && /^https:\/\//i.test(meta.logo || '') ? meta.logo : '';
            u.titulo.classList.toggle('is-long', n.length > 24);
            u.titulo.classList.toggle('is-xl', n.length > 48);
            if (url && !logo.estado) {
                logo.estado = 'espera';
                var img = el('img', 'fp-d-logo');
                img.onload = function () { if (!morto) { logo.estado = 'ok'; logo.no = img; agendar(); } };
                img.onerror = function () { if (!morto) { logo.estado = 'nao'; agendar(); } };
                img.src = url;
                depois(1200, function () { if (logo.estado === 'espera') { logo.estado = 'tarde'; agendar(); } });
            }
            if (url && logo.estado === 'ok') {
                zona(u.titulo, 'logo', function (no) { logo.no.alt = n; no.appendChild(logo.no); });
                return;
            }
            var escondido = url && logo.estado === 'espera';
            zona(u.titulo, (escondido ? '?' : '') + (n || (meta ? '' : '…')), function (no) {
                if (!n && !meta) { esqueleto(no, 'fp-d-sk is-title', 1); return; }
                var s = el('span', 'fp-d-title-t', n); s.title = n;
                if (escondido) s.style.opacity = '0';
                no.appendChild(s);
            });
            if (emLargo) caber();
        }
        // no largo: o maior corpo em que o título caiba em duas linhas
        function caber() {
            var s = ui.titulo.querySelector('.fp-d-title-t');
            if (!s || !s.isConnected) return;
            var tam = [60, 52, 44, 36, 30], i = 0, chave = s.textContent + '|' + ui.titulo.clientWidth;
            if (s._cabe === chave) return;
            s._cabe = chave;
            do { s.style.fontSize = tam[i] + 'px'; } while (++i < tam.length && s.scrollHeight > tam[i - 1] * 1.08 * 2 + 4);
        }
        function desenharPrincipal(vid, eSerie, d) {
            var u = ui, continuar = !!meta && retomar(vid), v = eSerie ? videoDe(vid) : null;
            var texto = continuar ? t('Continuar') : t('Ver'), desligado = !meta || !vid;
            if (v) texto += ' \u00b7 ' + etiqueta(v);
            if (meta && !eSerie && !temLeitor()) {
                if (!d || !d.lista.length) { desligado = true; texto = d && d.fim ? t('Nenhuma fonte encontrada') : t('A procurar fontes…'); continuar = false; }
            }
            u.principal.disabled = desligado;
            if (u.pTexto.textContent !== texto) u.pTexto.textContent = texto;
            var s = continuar ? item().state : null;
            u.pBarra.hidden = !continuar;
            if (s) u.pBarra.firstChild.style.width = Math.max(3, Math.min(100, s.timeOffset * 100 / s.duration)) + '%';
            var resta = s && emLargo ? t('faltam {t}', { t: minutos(Math.max(1, Math.round((s.duration - s.timeOffset) / 60000))) }) : '';
            u.pResta.textContent = resta; u.pResta.hidden = !resta;
        }
        function pinta(b, caminho, texto, ligado, cheio) {
            var k = caminho + texto + ligado;
            if (b._k === k) return;
            b._k = k;
            b._ic.textContent = ''; b._ic.appendChild(icone(caminho, 20, cheio));
            b._tx.textContent = texto;
            if (ligado !== undefined) b.setAttribute('aria-pressed', String(ligado));
            b.classList.toggle('is-on', !!ligado);
        }
        function desenharAcoes(vid, eSerie) {
            var u = ui, it = item(), na = FP.store.inLibrary(id);
            pinta(u.later, na ? FP.ICON.check : FP.ICON.plus, na ? t('Em Mais tarde') : t('Mais tarde'), !!na);
            u.later.disabled = !meta && !dica;
            var yt = idTrailer(meta);
            pinta(u.trailer, SVG.trailer, 'Trailer');
            u.trailer.hidden = !!meta && !yt;
            u.trailer.style.visibility = meta ? '' : 'hidden';
            var comVisto = !eSerie || !!doEndereco, v = comVisto && !!it && !!visto();
            u.seen.hidden = !comVisto;
            pinta(u.seen, v ? SVG.olhoCheio : SVG.olho, t('Visto'), v, v);
            u.seen.disabled = !meta;
            var rotulo = t('Fonte'), mostra = true;
            if (emLargo) {
                if (FP.app) { rotulo = t('Outra fonte'); mostra = !!meta && retomar(vid); }
                else {
                    var ve = eSerie ? videoDe(vid) : null;
                    rotulo = t('Escolher fonte') + (ve ? ' \u00b7 ' + etiqueta(ve) : '');
                }
            }
            pinta(u.fonte, SVG.fonte, rotulo);
            u.fonte.hidden = !mostra;
            u.fonte.disabled = !meta || !vid;
        }
        function desenharElenco(l) {
            zona(ui.cast, meta ? JSON.stringify(l) : 'espera', function (no) {
                if (!meta) { esqueleto(no, 'fp-d-sk is-person', 4); return; }
                if (!l.length) { if (!emLargo) no.appendChild(el('p', 'fp-d-empty', t('Sem informação sobre o elenco.'))); return; }
                var semFoto = [];
                l.forEach(function (p, i) {
                    var b = botao('fp-d-person', 'cast'); b.setAttribute('data-k', 'p' + i);
                    var av = el('span', 'fp-d-av');
                    av.appendChild(el('span', null, p.nome.split(/\s+/).map(function (x) { return x.charAt(0); }).slice(0, 2).join('').toUpperCase()));
                    if (p.foto) av.appendChild(FP.img(p.foto, false)); else semFoto.push(p.nome);
                    av.setAttribute('aria-hidden', 'true');
                    var tx = el('span', 'fp-d-person-t'); tx.appendChild(el('b', null, p.nome));
                    if (p.papel) tx.appendChild(el('small', null, t(p.papel)));
                    b.appendChild(av); b.appendChild(tx);
                    b.addEventListener('click', function () { if (FP.searchGo) FP.searchGo(p.nome); });
                    no.appendChild(b);
                });
                if (FP.people && semFoto.length) semFoto.forEach(function (n) { FP.people.resolve(n); });
            });
        }
        function desenharEpisodios(eSerie, vid) {
            var u = ui;
            if (!eSerie) return;
            var ss = epocas(), v = videoDe(vid);
            var actual = epoca !== null && ss.indexOf(epoca) >= 0 ? epoca : v ? epocaDe(v) : ss[0];
            u.epocaActual = actual;
            var mudouFichas = zona(u.epocas, ss.join(','), function (no) {
                ss.forEach(function (s) {
                    var b = botao('fp-d-chip', 'season'); b.setAttribute('data-k', 't' + s); b.setAttribute('data-season', s);
                    b.textContent = s === 0 ? t('Especiais') : t('Temporada {n}', { n: s });
                    b.addEventListener('click', function () {
                        epoca = s;
                        try { w.sessionStorage.setItem(chaveEpoca, s); } catch (e) {}
                        desenhar();
                    });
                    no.appendChild(b);
                });
            });
            u.epocas.hidden = !ss.length;
            [].forEach.call(u.epocas.children, function (b) {
                b.setAttribute('aria-pressed', String(Number(b.getAttribute('data-season')) === actual));
            });
            if (mudouFichas || u.epocas._sel !== actual) {
                u.epocas._sel = actual;
                requestAnimationFrame(function () { mostrarNaFila(u.epocas, u.epocas.querySelector('[aria-pressed=true]')); });
            }

            var doAno = videos().filter(function (x) { return x && x.id && epocaDe(x) === actual; }).sort(porOrdem);
            var chave = !meta ? 'espera' : actual + ':' + doAno.map(function (x) { return x.id; }).join(',');
            var mudou = zona(u.eps, chave, function (no) {
                if (!meta) { esqueleto(no, 'fp-d-sk is-ep', 4); return; }
                if (!doAno.length) { no.appendChild(el('p', 'fp-d-empty', t('Nenhum episódio encontrado.'))); return; }
                doAno.forEach(function (ep) { no.appendChild(cartaoEpisodio(ep)); });
            });
            var it = item();
            [].forEach.call(u.eps.children, function (c) {
                if (c._ep) actualizarEpisodio(c, c._ep, it, vid);
            });
            if (mudou && emLargo) {
                u.eps.scrollLeft = 0;
                requestAnimationFrame(function () { mostrarNaFila(u.eps, u.eps.querySelector('.is-next'), true); });
            }
            var estreados = meta ? FP.store.airedOfSeason(videos(), actual) : [];
            u.marcar.hidden = !estreados.length;
            if (estreados.length) {
                var todas = estreados.every(function (x) { return FP.store.episodeWatched(id, x, videos()); });
                u.marcar.textContent = todas ? t('Desmarcar temporada') : t('Marcar temporada como vista');
            }
        }
        // rola só a fila (nunca a página) até o nó ficar à vista
        function mostrarNaFila(trilho, no, aoInicio) {
            if (!no || !trilho.isConnected) return;
            var a = no.getBoundingClientRect(), b = trilho.getBoundingClientRect();
            if (aoInicio || a.left < b.left || a.right > b.right) trilho.scrollLeft += a.left - b.left - (aoInicio ? parseFloat(w.getComputedStyle(trilho).paddingLeft) || 0 : 48);
            if (trilho._ver) trilho._ver();
        }
        function cartaoEpisodio(ep) {
            var b = botao('fp-d-ep', 'episode'); b.setAttribute('data-vid', ep.id); b.setAttribute('data-k', 'e' + ep.id);
            var mini = el('span', 'fp-d-thumb');
            mini.appendChild(el('span', 'fp-d-thumb-n', numeroDe(ep)));
            if (https(ep.thumbnail)) mini.appendChild(FP.img(ep.thumbnail, false));
            var barra = el('span', 'fp-d-thumb-bar'); barra.appendChild(el('i')); barra.hidden = true; mini.appendChild(barra);
            var txt = el('span', 'fp-d-ep-t');
            var num = el('span', 'fp-d-ep-n', epocaDe(ep) === 0 ? t('Especial {n}', { n: numeroDe(ep) }) : t('Episódio {n}', { n: numeroDe(ep) }));
            var prox = el('span', 'fp-d-ep-next', t('Próximo')); prox.hidden = true;
            var linha = el('span', 'fp-d-ep-h'); linha.appendChild(num); linha.appendChild(prox);
            txt.appendChild(linha);
            var n = nomeEp(ep);
            if (n) txt.appendChild(el('span', 'fp-d-ep-name', n));
            var rodape = el('span', 'fp-d-ep-f');
            var dia = diaDe(ep);
            if (dia) rodape.appendChild(el('span', null, dataCurta(dia)));
            if (porEstrear(ep)) { rodape.appendChild(el('span', 'fp-d-ep-soon', t('Por estrear'))); b.classList.add('is-soon'); }
            var ja = el('span', 'fp-d-ep-seen', '\u2713 ' + t('Visto')); ja.hidden = true; rodape.appendChild(ja);
            txt.appendChild(rodape);
            b.appendChild(mini); b.appendChild(txt);
            b.addEventListener('click', function () {
                if (FP.dl && FP.dl.playIfDownloaded(ep.id)) return;
                abrirJanela(ep.id, false);
            });
            b._ep = ep; b._partes = { barra: barra, prox: prox, ja: ja };
            return b;
        }
        function actualizarEpisodio(c, ep, it, vid) {
            var p = c._partes, viu = FP.store.episodeWatched(id, ep.id, videos());
            var s = it && it.state, meio = !!s && s.video_id === ep.id && s.timeOffset > 0 && s.duration > 0 && !FP.continuar.isDone(s, false);
            p.ja.hidden = !viu;
            c.classList.toggle('is-seen', !!viu);
            p.barra.hidden = !meio;
            if (meio) p.barra.firstChild.style.width = Math.max(3, Math.min(100, s.timeOffset * 100 / s.duration)) + '%';
            p.prox.hidden = ep.id !== vid;
            c.classList.toggle('is-next', ep.id === vid);
        }

        // ====================== arranque ======================
        function aoRolar() {
            // no estreito a barra só ganha fundo quando o título lá chega
            var barra = doc.querySelector('.fx-topo'), passou = !!ui && !emLargo && !!barra && ui.titulo.getBoundingClientRect().top < barra.getBoundingClientRect().bottom;
            if (passou) raiz.setAttribute('data-fp-d-barra', ''); else raiz.removeAttribute('data-fp-d-barra');
            if (ui && emLargo && FP.app === 'mac') ui.fundo.style.setProperty('--fp-d-dim', Math.min(0.75, (w.scrollY || 0) / w.innerHeight).toFixed(3));
        }
        function aoMudarForma() {
            if (falhou) return;
            var l = largo();
            if (l !== emLargo) { emLargo = l; construir(); }
            desenhar();
        }
        var tempoForma = 0;
        function aoRedimensionar() { clearTimeout(tempoForma); tempoForma = setTimeout(aoMudarForma, 100); }

        construir();
        w.addEventListener('resize', aoRedimensionar);
        w.addEventListener('scroll', aoRolar, { passive: true });
        desligar.push(FP.on('library', agendar), FP.on('not4k', agendar));

        FP.addons.meta(tipo, id).then(function (m) {
            if (morto) return;
            meta = m || {};
            if (meta.type === 'movie' || meta.type === 'series') tipo = meta.type;
            depois(1200, function () { if (!sinopseOk) { sinopseOk = true; desenhar(); } });
            desenhar();
        }, function () {
            if (morto) return;
            falhou = true; desenhar();
        });
        var pedeSinopse = FP.lang() === 'pt' ? FP.data.ptDesc(id) : FP.data.loc(tipo, id);
        Promise.resolve(pedeSinopse).then(function (d) {
            if (morto) return;
            sinopsePt = d && typeof d === 'object' ? d.description || null : d;
            sinopseOk = true; agendar();
        }, function () { sinopseOk = true; agendar(); });
        Promise.resolve(FP.data.where(id)).then(function (l) { if (!morto && l && l.length) { onde = l; agendar(); } }, function () {});

        return {
            el: main,
            route: 'detail',
            shown: function () {
                desenhar();
                // as letras podem chegar depois da primeira medida do título
                if (doc.fonts && doc.fonts.ready) doc.fonts.ready.then(function () {
                    var s = !morto && emLargo && ui.titulo.querySelector('.fp-d-title-t');
                    if (s) { s._cabe = null; caber(); }
                });
            },
            destroy: function () {
                morto = true;
                clearTimeout(agendado); clearTimeout(tempoForma);
                relogios.forEach(clearTimeout);
                Object.keys(fontes).forEach(function (k) { if (fontes[k].cala) fontes[k].cala(); });
                FP.closeSheet();
                largarAnular();
                desligar.forEach(function (f) { f(); });
                w.removeEventListener('resize', aoRedimensionar);
                w.removeEventListener('scroll', aoRolar);
                vigia.stop();
                raiz.removeAttribute('data-fp-dw'); raiz.removeAttribute('data-fp-dp'); raiz.removeAttribute('data-fp-d-barra');
            }
        };
    }

    FP.router.add('detail', ficha);
})(window);
