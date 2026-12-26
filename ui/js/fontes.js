// Fontes (janela "Cartões por qualidade"): interpretação do texto de cada fonte, grupos por qualidade e a melhor fonte.
// É a MESMA lógica de android/.../tv/SourceItem.java (TV): se mudar uma, mude a outra. As duas leem os mesmos casos em
// tools/fontes-fixtures/fixtures.json (SourceItemFixturesTest.java e tools/fontes-fixtures/fontes.test.js).
// Tudo sai do TEXTO do stream (nome + descrição): "[RD+] Torrentio 4k", "RD⚡ Comet", "TB download", "Real-Debrid", "TorBox"...
// Nada vem de chaves nem de endereços. O que não se reconhece fica vazio (e não aparece).
// Sem lookbehind (os WebViews/WKWebView mais antigos não o aceitam): "(?<![W])x" escreve-se "(?:^|[^W])x".
(function (w) {
    'use strict';
    var FP = w.FP;

    var W = 'a-z0-9\\u00e0-\\u00ff';
    var B = '(?:^|[^' + W + '])', E = '(?![' + W + '])';       // antes / depois de uma palavra inteira
    function rx(src) { return new RegExp(src, 'i'); }
    var SVC_BRACKET = rx('\\[\\s*(RD|TB|AD|PM|DL|OC|ED|PKP)\\s*(\\+|⚡|⬇\\uFE0F?|download|cached)?\\s*\\]');
    var SVC_LOOSE = rx(B + '(RD|TB|AD|PM|DL)\\s*(\\+|⚡|⬇\\uFE0F?|download)(?![' + W + '+])');
    var SVC_START = rx('^\\s*(RD|TB)' + E);
    var SIZE = rx('(\\d+(?:[.,]\\d+)?)\\s*(GB|GiB|MB|MiB)(?![a-z])');
    var PT = rx('🇧🇷|🇵🇹|\\bdublado\\b|\\bdual\\b|pt[-_. ]?br|\\bportugu');
    // "legendas ... pt" (o "pt" tem de ser palavra: 1 a 24 letras entre as duas, a última não alfanumérica) ou "pt ... legendas"
    var SUBS_PT = rx('(legendas?|subs?|subtitles?)(?:[^\\n]{0,23}[^' + W + '\\n])(pt|por|portugu)|' + B + '(pt|por|portugu)[^\\n]{0,24}(legendas?|subs?|subtitles?)');
    var Q4K = rx(B + '(2160p|4k|uhd)' + E);
    var Q1080 = rx(B + '(1080[pi]|fullhd|fhd)' + E);
    var Q720 = rx(B + '720p' + E);
    var QSD = rx(B + '(480p|576p|sd|dvdrip|dvdscr|cam|camrip|telesync)' + E);
    var ATMOS = rx('atmos');
    var CH71 = /(?:^|[^0-9])7[. ]1(?![0-9])/, CH51 = /(?:^|[^0-9])5[. ]1(?![0-9])/, CH20 = /(?:^|[^0-9])2[. ]0(?![0-9])/;
    var TRUEHD = rx('true[ ._-]?hd');
    var DTS = rx(B + 'dts' + E);
    var REMUX = rx('remux');
    var BLURAY = rx('blu[-. ]?ray|bdrip|brrip|' + B + 'bd(?:25|50|remux)?' + E);
    var WEBDL = rx('web[-. ]?dl'), WEBRIP = rx('web[-. ]?rip'), WEB = rx(B + 'web' + E);
    var HDTV = rx('hdtv|pdtv'), DVD = rx('dvd[-. ]?rip|dvdscr');
    var HEVC = rx(B + '(x265|h[. ]?265|hevc)' + E), AV1 = rx(B + 'av1' + E);
    var UNCACHED = rx('uncached|not[ -]cached|' + B + 'download' + E);
    var CACHED = rx(B + '(cached|instant|imediato)' + E);

    var UPACC = /[\u00c0-\u00d6\u00d8-\u00de]/g;
    function txt(v) { return String(v == null ? '' : v); }

    // st: { name, description } (ou title). Devolve a fonte interpretada.
    function parse(st) {
        var name = txt(st && st.name).replace(/\n/g, ' ').trim();
        var title = txt(st && (st.description != null && st.description !== '' ? st.description : st.title)).trim();
        var rawName = name, rawTitle = title, low = (name + '\n' + title).toLowerCase();
        // o Java não dobra maiúsculas acentuadas ("É" não é letra para ele); o /i do JS dobra: trocam-se por um separador para as duas lerem igual
        name = name.replace(UPACC, '\u00b7'); title = title.replace(UPACC, '\u00b7');
        var all = name + '\n' + title;
        var it = { st: st, addon: txt(st && st.addon && st.addon.name).trim(), service: '', cached: false, quality: '', qRank: 0, sizeGb: 0, pt: false,
            hdrFmt: '', audio: '', langs: [], subsPt: false, type: '', upscaled: false, not4k: false, measuredH: 0, key: '', gRank: 0, qEff: 0, verText: rawName + ' ' + rawTitle };
        // serviço de debrid e se já está pronto
        var flag = null, m;
        if ((m = SVC_BRACKET.exec(all))) { it.service = m[1].toUpperCase(); flag = m[2]; }
        else if ((m = SVC_LOOSE.exec(name))) { it.service = m[1].toUpperCase(); flag = m[2]; }
        else if ((m = SVC_START.exec(name))) it.service = m[1].toUpperCase();
        else if (low.indexOf('real-debrid') >= 0 || low.indexOf('realdebrid') >= 0 || low.indexOf('real debrid') >= 0) it.service = 'RD';
        else if (low.indexOf('torbox') >= 0) it.service = 'TB';
        else if (low.indexOf('alldebrid') >= 0 || low.indexOf('all-debrid') >= 0) it.service = 'AD';
        else if (low.indexOf('premiumize') >= 0) it.service = 'PM';
        else if (low.indexOf('debrid-link') >= 0 || low.indexOf('debridlink') >= 0) it.service = 'DL';
        if (flag != null) {
            var f = flag.toLowerCase();
            it.cached = !(f.indexOf('⬇') === 0 || f === 'download');
        } else if (UNCACHED.test(name)) it.cached = false;
        else it.cached = true;   // um link direto sem marca de "a descarregar" já toca
        if (flag == null && CACHED.test(all)) it.cached = true;
        // qualidade
        if (Q4K.test(all)) { it.quality = '4K'; it.qRank = 4; }
        else if (Q1080.test(all)) { it.quality = '1080p'; it.qRank = 3; }
        else if (Q720.test(all)) { it.quality = '720p'; it.qRank = 2; }
        else if (QSD.test(all)) { it.quality = 'SD'; it.qRank = 1; }
        // tamanho (primeiro valor com unidade: primeiro na descrição, depois no nome)
        var z = SIZE.exec(title) || SIZE.exec(name);
        if (z) {
            var v = parseFloat(z[1].replace(',', '.'));
            if (!isNaN(v)) it.sizeGb = z[2].toUpperCase().charAt(0) === 'M' ? v / 1024 : v;
        }
        var vs = st && st.behaviorHints && +st.behaviorHints.videoSize;   // sem tamanho no texto: o do addon (bytes)
        if (!(it.sizeGb > 0) && vs > 0) it.sizeGb = vs / 1073741824;
        it.pt = PT.test(all);
        it.langs = st ? FP.sources.langCodes(FP.sources.langs(st)) : [];   // a língua do áudio (PT-BR, EN, DE...; "Multi"); vazio = não se sabe (as mesmas regras de SourceLangs.java)
        it.subsPt = SUBS_PT.test(all);
        // áudio
        var ch = CH71.test(all) ? '7.1' : CH51.test(all) ? '5.1' : CH20.test(all) ? '2.0' : '';
        if (ATMOS.test(all)) it.audio = ch ? 'Atmos ' + ch : 'Atmos';
        else if (ch) it.audio = ch;
        else if (TRUEHD.test(all)) it.audio = 'TrueHD';
        else if (DTS.test(all)) it.audio = 'DTS';
        // origem
        var ty = '';
        if (REMUX.test(all)) ty = 'REMUX';
        else if (BLURAY.test(all)) ty = 'BluRay';
        else if (WEBDL.test(all)) ty = 'WEB-DL';
        else if (WEBRIP.test(all)) ty = 'WEBRip';
        else if (WEB.test(all)) ty = 'WEB';
        else if (HDTV.test(all)) ty = 'HDTV';
        else if (DVD.test(all)) ty = 'DVDRip';
        if (ty !== 'REMUX') {
            if (HEVC.test(all)) ty = ty ? ty + ' x265' : 'x265';
            else if (AV1.test(all)) ty = ty ? ty + ' AV1' : 'AV1';
        }
        it.type = ty;
        it.hdrFmt = FP.sources.hdr({ name: rawName, description: rawTitle });   // as mesmas regras de SourceHdr.java
        // 4K de verdade, ampliado, ou já medido pelo leitor como "não é 4K" (mesmas regras de SourceRes.java)
        if (it.qRank === 4) {
            var R = FP.sources.res;
            it.key = R.streamKey(st);
            it.measuredH = R.measured(it.key);
            it.not4k = it.measuredH > 0 && it.measuredH < 2000;
            it.upscaled = !it.not4k && R.upscaled(rawName, rawTitle, st && st.behaviorHints && st.behaviorHints.filename);
        }
        applyTier(it);
        return it;
    }
    /** onde a fonte fica: gRank = fila (4, 3.5 "4K (ampliado)", 3, 2, 0) e qEff = qualidade para ordenar; "não é 4K" desce para a qualidade medida */
    function applyTier(it) {
        var q = it.qRank;
        if (it.not4k) q = it.measuredH >= 1000 ? 3 : it.measuredH >= 700 ? 2 : 1;
        it.qEff = it.upscaled ? 3.5 : q;
        it.gRank = it.upscaled ? 3.5 : groupRank(q);
    }

    // ---------- texto do cartão ----------
    var SVC = { RD: 'Real-Debrid', TB: 'TorBox', AD: 'AllDebrid', PM: 'Premiumize', DL: 'Debrid-Link', OC: 'Offcloud', ED: 'EasyDebrid', PKP: 'PikPak' };
    function serviceName(code) { return SVC.hasOwnProperty(code) ? SVC[code] : ''; }
    function stateLabel(it) { return it.cached ? '⚡ Imediato' : 'A preparar'; }
    function join(p) { return p.join(' · '); }
    /** "HDR · Atmos 5.1 · legendas PT": o que mais pesa na escolha; em 4K sem HDR diz "SDR" */
    function kindLine(it) {
        var p = [];
        if (it.not4k) p.push('não é 4K');
        if (it.hdrFmt) p.push(it.hdrFmt); else if (it.qRank === 4 && !it.not4k) p.push('SDR');
        if (it.audio) p.push(it.audio);
        if (it.subsPt) p.push('legendas PT');
        return p.length ? join(p) : 'Sem detalhes';
    }
    /** "WEB-DL · 18,4 GB · PT" (noPt: sem o "PT": o cartão mostra as línguas à parte, em langLine) */
    function metaLine(it, noPt) {
        var p = [];
        if (it.type) p.push(it.type);
        var sz = sizeLabel(it.sizeGb);
        if (sz) p.push(sz);
        if (it.pt && !noPt) p.push('PT');
        return join(p);
    }
    /** as línguas do áudio, "DE/EN" ou "Multi"; vazio se a fonte não diz (nada se inventa) */
    function langLine(it) { return it.langs.join('/'); }

    // ---------- língua do áudio preferida e o filtro de qualidade (as mesmas regras de SourceItem.java) ----------
    var audioPref = '';
    /** "" (nenhuma), "pt", "en", "de", "es", "fr" ou "it": as fontes com essa língua vão à frente e "Tocar a melhor" prefere-as */
    function setAudioPref(c) { audioPref = String(c || '').toLowerCase(); }
    function langMatch(it) {
        if (!audioPref) return false;
        for (var i = 0; i < it.langs.length; i++) { var c = it.langs[i]; if (c.toLowerCase() === audioPref || (audioPref === 'pt' && c === 'PT-BR')) return true; }
        return false;
    }
    /** 4K (também o ampliado) ou 1080p */
    function high(it) { return it.qEff >= 3; }
    /** as fontes a mostrar: só 4K e 1080p; se não houver nenhuma, as restantes (720p, SD, CAM e as sem resolução conhecida) para não ficar sem nada, mas só quando a procura acabou
     *  (para um 720p que chega primeiro não aparecer e desaparecer logo a seguir) */
    function visible(items, done) {
        var hi = items.filter(high);
        return hi.length || !done ? hi : items.slice();
    }
    /** "18,4 GB", "4 GB", "850 MB"; vazio se o addon não disse o tamanho. Arredonda como o Java (meio para cima sobre o valor decimal) */
    function sizeLabel(gb) {
        if (!(gb > 0)) return '';
        if (gb < 1) return Math.round(gb * 1024) + ' MB';
        var r = Number(Math.round(Number(gb + 'e1')) + 'e-1');
        var s = r.toFixed(1);
        if (s.slice(-2) === '.0') s = s.slice(0, -2);
        return s.replace('.', ',') + ' GB';
    }

    // ---------- grupos e a melhor fonte ----------
    /** título do grupo: 4K, 1080p, 720p e "Outras" (SD e desconhecidas) */
    function groupOf(q) { return q === 3.5 ? '4K (ampliado)' : q >= 4 ? '4K' : q === 3 ? '1080p' : q === 2 ? '720p' : 'Outras'; }
    function groupRank(q) { return q >= 2 ? q : 0; }
    function hdrRank(it) {
        var h = it.hdrFmt;
        if (h.indexOf('DV +') === 0) return 5;
        if (h === 'HDR10+' || h === 'Dolby Vision') return 4;
        if (h === 'HDR10') return 3;
        if (h === 'HDR') return 2;
        return h ? 1 : 0;
    }
    function audioRank(it) {
        var a = it.audio;
        if (a.indexOf('Atmos') === 0) return 4;
        if (a === '7.1') return 3;
        if (a === '5.1' || a === 'TrueHD' || a === 'DTS') return 2;
        return a ? 1 : 0;
    }
    /** 0 = tamanho razoável; 1 = pequeno demais para a qualidade; 2 = enorme (REMUX de 40+ GB engasga um Fire TV Stick) */
    function sizeTier(it) {
        if (!(it.sizeGb > 0)) return 0;
        if (it.sizeGb > 40) return 2;
        var q = it.not4k ? Math.floor(it.qEff) : it.qRank;
        var min = q >= 4 ? 6 : q === 3 ? 1.5 : q === 2 ? 0.6 : 0;
        return it.sizeGb < min ? 1 : 0;
    }
    /** o quanto o tamanho se afasta do «bom» (maior = pior): 0 = dentro do ideal (1080p 4–15 GB, 4K 15–40 GB), 1 = desconhecido, 2 = acima do ideal, 3 = abaixo do mínimo (pouco débito) */
    function sizeFit(it) {
        if (!(it.sizeGb > 0)) return 1;
        var q = it.not4k ? Math.floor(it.qEff) : it.qRank;
        var min = q >= 4 ? 15 : q === 3 ? 4 : q === 2 ? 0.6 : 0, max = q >= 4 ? 40 : q === 3 ? 15 : q === 2 ? 4 : 1e9;
        return it.sizeGb < min ? 3 : it.sizeGb > max ? 2 : 0;
    }
    function cmp(a, b) { return a < b ? -1 : a > b ? 1 : 0; }
    // os serviços em uso noutro aparelho ({RD:true}; ver emuso.js): essas fontes ficam para trás e «Tocar a melhor» prefere o outro debrid. As mesmas regras em SourceItem.java
    var busy = {}, anyBusy = false;
    function setBusy(b) { busy = b || {}; anyBusy = !!(busy.RD || busy.TB); }
    function inUse(it) { return !!busy[it.service]; }
    function otherDebrid(it) { return (it.service === 'RD' || it.service === 'TB') && !inUse(it); }
    // "outra versão": o nome da fonte traz uma marca de recorte (Director's Cut, Extended, "Rocky vs Drago"...) que o título do catálogo não traz. Só desempata (depois de
    // qualidade, tamanho, HDR e áudio), nunca muda a preferência de qualidade. Mesmas marcas de SourceVersion.java/.swift (vetores em tools/versao-fonte).
    var VER_MARK = /(?:^|[^a-z0-9])(director'?s?[ ._-]?cut|extended|unrated|uncut|final[ ._-]?cut|redux|ultimate[ ._-]?(?:cut|edition)|special[ ._-]?edition|vs\.?|versus|remaster(?:ed)?|imax)(?![a-z0-9])/g;
    var ctxTitle = '';
    function normV(x) { return String(x || '').toLowerCase().replace(/\u2019/g, "'").replace(/_/g, ' '); }
    /** a marca de outra versão do texto da fonte que o título não traz ('' = nenhuma) */
    function versionMark(text, title) {
        var s = normV(text), t = normV(title), m;
        VER_MARK.lastIndex = 0;
        while ((m = VER_MARK.exec(s))) {
            var g = m[1] === 'vs.' ? 'vs' : m[1];
            if (t.indexOf(g.replace(/\./g, ' ').trim()) < 0) return g;
        }
        return '';
    }
    /** o título do catálogo da janela de fontes aberta (vazio = sem desempate por versão) */
    function setTitle(t) { ctxTitle = String(t || ''); }
    function otherVer(it) { return !!ctxTitle && !!it.verText && versionMark(it.verText, ctxTitle) !== ''; }
    /** positivo se a é melhor que b: pronta na hora, qualidade, tamanho razoável, HDR, áudio, sem marca de outra versão, e por fim a mais pequena */
    function compareBest(a, b) {
        if (inUse(a) !== inUse(b)) return inUse(a) ? -1 : 1;
        if (a.cached !== b.cached) return a.cached ? 1 : -1;
        if (anyBusy && otherDebrid(a) !== otherDebrid(b)) return otherDebrid(a) ? 1 : -1;
        var la = langMatch(a), lb = langMatch(b);
        if (la !== lb) return la ? 1 : -1;   // a língua do áudio preferida vem antes da qualidade (só há 4K/1080p à vista)
        if (a.qEff !== b.qEff) return cmp(a.qEff, b.qEff);
        var ta = sizeFit(a), tb = sizeFit(b);
        if (ta !== tb) return cmp(tb, ta);
        if (hdrRank(a) !== hdrRank(b)) return cmp(hdrRank(a), hdrRank(b));
        if (audioRank(a) !== audioRank(b)) return cmp(audioRank(a), audioRank(b));
        var oa = otherVer(a), ob = otherVer(b);
        if (oa !== ob) return oa ? -1 : 1;
        // mesmo encaixe de tamanho: dentro do ideal (ou abaixo dele) a maior (mais débito); acima do ideal a mais pequena (mais perto dele)
        return ta === 2 ? cmp(b.sizeGb, a.sizeGb) : cmp(a.sizeGb, b.sizeGb);
    }

    // ---------- as secções da janela de fontes: «4K» e «1080p», no máximo 5 fontes cada ----------
    // O critério de «melhor» é UM SÓ, o de compareBest (e «Tocar a melhor» usa-o): fonte pronta na hora > língua do áudio preferida > qualidade > tamanho razoável
    // (nada de remuxes enormes) > Dolby Vision/HDR10+/HDR > áudio (Atmos/TrueHD > 7.1 > 5.1/DTS > estéreo) > sem marca de outra versão > em 4K a maior, nas outras a mais pequena.
    // Fontes quase iguais (mesmas etiquetas e tamanho ±1 %) contam como uma. As mesmas regras em SourceItem.sections (TV).
    var TOP_N = 5;
    function secRank(it) { var q = it.qEff; return q >= 4 ? 4 : q >= 3 ? 3 : q >= 2 ? 2 : 0; }
    function nearDup(a, b) {
        if (inUse(a) !== inUse(b) || a.not4k !== b.not4k || a.quality !== b.quality || a.hdrFmt !== b.hdrFmt || a.audio !== b.audio || a.langs.join(',') !== b.langs.join(',') || a.type !== b.type || a.cached !== b.cached) return false;
        var x = a.sizeGb, y = b.sizeGb;
        if (!(x > 0) || !(y > 0)) return !(x > 0) && !(y > 0);
        return Math.abs(x - y) <= 0.01 * Math.max(x, y);
    }
    /** [{ rank, label, total, items }]: 4K, 1080p (ou 720p e Outras, se não houver nenhuma das duas); cada uma com as 5 melhores; as quase-repetidas só entram se sobrarem lugares */
    function sections(items, done) {
        var vis = visible(items, done), out = [];
        [4, 3, 2, 0].forEach(function (r) {
            var l = vis.filter(function (it) { return secRank(it) === r; });
            if (!l.length) return;
            l = l.map(function (it, i) { return { it: it, i: i }; }).sort(function (x, y) { return compareBest(y.it, x.it) || x.i - y.i; }).map(function (x) { return x.it; });
            var top = [], used = l.filter(inUse).length;   // as em uso vêm no fim da ordem: guardam-se até 2 lugares para continuarem à vista (marcadas, ainda escolhíveis)
            l.forEach(function (it) {
                if (top.length >= TOP_N || (!inUse(it) && top.length >= TOP_N - Math.min(2, used))) return;
                if (!top.some(function (t) { return nearDup(t, it); })) top.push(it);
            });
            // sobram lugares: entram também as quase iguais (servem de reserva se a primeira falhar, e o número de fontes bate certo), pela mesma ordem
            if (top.length < Math.min(TOP_N, l.length)) { l.forEach(function (it) { if (top.length < TOP_N && top.indexOf(it) < 0) top.push(it); }); top = l.filter(function (it) { return top.indexOf(it) >= 0; }); }
            out.push({ rank: r, label: r === 4 ? '4K' : r === 3 ? '1080p' : r === 2 ? '720p' : 'Outras', total: l.length, items: top });
        });
        return out;
    }
    /** a melhor de todas (a primeira em caso de empate); null se a lista é vazia */
    function best(list) {
        var b = null;
        (list || []).forEach(function (x) { if (b === null || compareBest(x, b) > 0) b = x; });
        return b;
    }
    /** fontes (já interpretadas) nos grupos 4K, 1080p, 720p, Outras (vazios não aparecem); cada grupo da melhor para a pior, empate mantém a ordem de chegada */
    function groups(items) {
        var out = [];
        [4, 3.5, 3, 2, 0].forEach(function (r) {
            var l = items.filter(function (it) { return it.gRank === r; });
            if (!l.length) return;
            out.push({ rank: r, label: groupOf(r), items: l.slice().sort(function (x, y) { return compareBest(y, x); }) });
        });
        return out;
    }
    /** só as fontes que tocam: link direto http(s) (torrents sem Real-Debrid/TorBox não tocam) (links da internet, que abrem o navegador, não são fontes) */
    function usable(st) { return !!st && /^https?:\/\//i.test(st.url || '') && !st.externalUrl && !st.ytId; }

    FP.fontes = { applyTier: applyTier, parse: parse, serviceName: serviceName, stateLabel: stateLabel, kindLine: kindLine, metaLine: metaLine, langLine: langLine, setAudioPref: setAudioPref, audioPref: function () { return audioPref; }, langMatch: langMatch, high: high, visible: visible, sections: sections, secRank: secRank, sizeLabel: sizeLabel, groupOf: groupOf, groupRank: groupRank,
        hdrRank: hdrRank, audioRank: audioRank, sizeTier: sizeTier, sizeFit: sizeFit, compareBest: compareBest, setBusy: setBusy, inUse: inUse, setTitle: setTitle, versionMark: versionMark, best: best, groups: groups, usable: usable };
})(window);
