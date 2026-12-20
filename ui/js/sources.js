// Fontes: tradução do nome/descrição (serviço, qualidade, HDR, idiomas) e a ordem das abas e linhas. Mesmas regras de SourcePicker.java / SourceLangs.java / SourceHdr.java.
(function (w) {
    'use strict';
    var FP = w.FP;

    function isTorrent(st) { return !!(st && !st.url && !st.ytId && !st.externalUrl && st.infoHash); }
    // só links diretos tocam (sem Real-Debrid/TorBox um torrent não toca)
    function playable(st) { return !!(st && /^https?:\/\//i.test(st.url || '')); }

    function parse(st) {
        var text = (st.name || '') + ' ' + (st.description || ''), lower = text.toLowerCase();
        var tag = text.match(/\[(RD|TB|AD|PM|DL|OC|ED|PKP)\s*(\+|⚡️?|⬇️?|download)?\]/i);
        var service = '', cached = true;
        if (tag) { service = tag[1].toUpperCase(); cached = !(tag[2] && (tag[2].indexOf('⬇') === 0 || tag[2].toLowerCase() === 'download')); }
        else if (lower.indexOf('real-debrid') >= 0 || lower.indexOf('realdebrid') >= 0) service = 'RD';
        else if (lower.indexOf('torbox') >= 0) service = 'TB';
        var quality = '', rank = 0;
        if (/2160p|\b4k\b|\buhd\b/.test(lower)) { quality = '4K'; rank = 4; }
        else if (/1080p/.test(lower)) { quality = '1080p'; rank = 3; }
        else if (/720p/.test(lower)) { quality = '720p'; rank = 2; }
        else if (/\b480p\b|\b576p\b/.test(lower)) { quality = 'SD'; rank = 1; }
        var addon = String((st.addon && st.addon.name) || '').trim();
        if (!addon) addon = String(st.name || '').replace(/^\s+/, '').split(/\r?\n/)[0].replace(/^\[[^\]]*\]\s*/, '').trim();
        if (!addon) addon = 'Fontes';
        return { service: service, cached: cached, quality: quality, rank: rank, addon: addon };
    }

    // ---- idiomas de áudio (bandeiras) ----
    var L = 'a-z0-9\\u00e0-\\u00ff';
    var NOSUB = '(?![ ._-]*(?:subs?|subtitles?|legendas?|legendad[oa]s?)(?![' + L + ']))';
    function lgWord(alt) { return new RegExp('(?:^|[^' + L + '])(?:' + alt + ')(?![' + L + '])' + NOSUB, 'm'); }
    function lgCode(alt) { return new RegExp('(?:^|[^' + L + ' ])(?:' + alt + ')(?=$|[^' + L + ' ])' + NOSUB, 'm'); }
    function lgRule(flag, strong, weak, code) { return { flag: flag, strong: strong ? lgWord(strong) : null, weak: weak ? lgWord(weak) : null, code: code ? lgCode(code) : null }; }
    var BR = lgRule('🇧🇷', 'pt[-_. ]?br|brazilian|brasileir[oa]|dublad[oa]'), PT = lgRule('🇵🇹', 'pt[-_. ]?pt|portugu[eê]s europeu|european portuguese');
    var PT_WORD = lgWord('portuguese|portugu[eê]s'), PT_CODE = lgCode('por');
    var US = lgRule('🇺🇸', 'en[-_. ]?us|us english|american english'), GB = lgRule('🇬🇧', null, 'english|ingl[eê]s', 'eng');
    var MX = lgRule('🇲🇽', 'latino|latin american'), ES = lgRule('🇪🇸', null, 'spanish|espa[nñ]ol|espanhol|castellano', 'esp|spa');
    var OTHERS = [lgRule('🇫🇷', 'truefrench|vff|vfi|vfq|vf2', 'french|fran[cç]ais|franc[eê]s', 'fre|fra'), lgRule('🇮🇹', null, 'italian|italiano', 'ita'),
        lgRule('🇩🇪', null, 'german|deutsch|alem[aã]o|alem[aá]n', 'ger|deu'), lgRule('🇯🇵', null, 'japanese|jap[oó]n[eê]s|japones', 'jap|jpn'),
        lgRule('🇰🇷', null, 'korean|coreano', 'kor'), lgRule('🇮🇳', null, 'hindi', 'hin'), lgRule('🇷🇺', null, 'russian|russo', 'rus')];
    var MULTI = lgWord('multi(?:[ ._-]?(?:audios?|[aá]udios?|lang(?:uages?)?|idiomas?))?|ml|dual[ ._-]?[aá]udio|dual[ ._-]?lang(?:uage)?');
    // "DL" (dual language) nos releases alemães = alemão + inglês; não confundir com «WEB-DL» nem com o selo [DL] do Debrid-Link
    var WEBDL_TXT = /web[-._ ]?dl/g;
    var SVC_TAG = new RegExp('\\[\\s*(?:rd|tb|ad|pm|dl|oc|ed|pkp)\\s*(?:\\+|\u26a1|\u2b07\\uFE0F?|download|cached)?\\s*\\]|(?:^|[^' + L + '])dl\\s*(?:\\+|\u26a1|\u2b07\\uFE0F?|download)', 'g');
    var DL = lgWord('dl');
    // ano ou SxxEyy: o que vem depois, no nome do ficheiro, já não é o título do filme (onde "German", "Italian"... podem ser parte do nome)
    var RELEASE_MARK = new RegExp('(?:^|[^0-9])(?:19|20)[0-9]{2}(?![0-9])|(?:^|[^' + L + '])s[0-9]{1,2}e[0-9]{1,3}(?![0-9])');
    // códigos de duas letras em MAIÚSCULAS, só entre parênteses/retos ou ligados por / | + , ("[DE]", "DE/EN", "DE+EN"): "de", "it", "es" minúsculos são palavras comuns
    var C2 = '(?:DE|EN|FR|IT|ES|PT)';
    var CODES2 = new RegExp('[\\[(]\\s*(' + C2 + '(?:\\s*[/|+,&-]\\s*' + C2 + ')*)\\s*[\\])]|(?:^|\\s)(' + C2 + '(?:\\s*[/|+,]\\s*' + C2 + ')+)(?=\\s|$|[\\])])', 'gm');
    var CODE_FLAG = { DE: '🇩🇪', EN: '🇬🇧', FR: '🇫🇷', IT: '🇮🇹', ES: '🇪🇸', PT: '🇵🇹' };
    function hit(r, all, weak, words) {
        if (r.strong && r.strong.test(all)) return true;
        if (r.code && r.code.test(all)) return true;
        return !!(words && r.weak && r.weak.test(weak));
    }
    function regional(cp) { return cp >= 0x1F1E6 && cp <= 0x1F1FF; }
    function langs(st) {
        var rawName = String(st.name || ''), rawDesc = String(st.description != null && st.description !== '' ? st.description : (st.title || ''));
        var fn = String((st.behaviorHints && st.behaviorHints.filename) || '');   // o nome do ficheiro conta como a 1.ª linha da descrição
        if (fn && rawDesc.indexOf(fn) < 0) rawDesc = fn + '\n' + rawDesc;
        var n = rawName.toLowerCase(), t = rawDesc.toLowerCase(), all = n + '\n' + t;
        var lines = t.split(/\r?\n/), weak = n + '\n' + (lines.length > 1 ? lines.slice(1).join('\n') : lines[0]);
        if (lines.length > 1) {   // da 1.ª linha só o que vem depois do ano / SxxEyy (as marcas de idioma do nome do ficheiro: "Filme.2020.German.DL.1080p")
            var rm = RELEASE_MARK.exec(lines[0]);
            if (rm) weak += '\n' + lines[0].slice(rm.index + rm[0].length);
        }
        var found = [];
        function add(f) { if (found.indexOf(f) < 0) found.push(f); }
        var raw = Array.from(rawName + '\n' + rawDesc);
        for (var i = 0; i < raw.length - 1; i++) if (regional(raw[i].codePointAt(0)) && regional(raw[i + 1].codePointAt(0))) { add(raw[i] + raw[i + 1]); i++; }
        var cm, rawAll = rawName + '\n' + rawDesc;   // "[DE]", "DE/EN", "DE+EN" (maiúsculas)
        CODES2.lastIndex = 0;
        while ((cm = CODES2.exec(rawAll))) { (cm[1] || cm[2]).split(/[^A-Z]+/).forEach(function (c) { if (CODE_FLAG[c]) add(CODE_FLAG[c]); }); }
        var pt = hit(PT, all, weak, false), br = hit(BR, all, weak, false);
        if (!br && !pt && (PT_WORD.test(weak) || PT_CODE.test(all))) br = true;
        if (br) add(BR.flag);
        if (pt) add(PT.flag);
        var us = hit(US, all, weak, false);
        if (us) add(US.flag);
        if (hit(GB, all, weak, !us)) add(GB.flag);
        var mx = hit(MX, all, weak, false);
        if (mx) add(MX.flag);
        if (hit(ES, all, weak, !mx)) add(ES.flag);
        OTHERS.forEach(function (r) { if (hit(r, all, weak, true)) add(r.flag); });
        // release alemão "DL" = dual language (alemão + inglês)
        if (found.indexOf('🇩🇪') >= 0 && found.indexOf(GB.flag) < 0 && found.indexOf(US.flag) < 0 && DL.test(all.replace(WEBDL_TXT, ' ').replace(SVC_TAG, ' '))) add(GB.flag);
        if (!found.length) return MULTI.test(all) ? 'Multi' : '';
        var out = [];
        [BR.flag, PT.flag].forEach(function (f) { var k = found.indexOf(f); if (k >= 0) { out.push(f); found.splice(k, 1); } });
        out = out.concat(found);
        var txt = out.slice(0, 6).join(' ');
        if (out.length > 6) txt += ' +' + (out.length - 6);
        return txt;
    }

    /** "🇧🇷 🇬🇧 +2" / "Multi" / "" -> ["PT-BR", "EN"] (o "+N" não tem código: fica de fora). Mesmos códigos de SourceTags.langCodes (TV) */
    var FLAG_CODE = { '🇧🇷': 'PT-BR', '🇵🇹': 'PT', '🇬🇧': 'EN', '🇺🇸': 'EN', '🇪🇸': 'ES', '🇲🇽': 'ES', '🇦🇷': 'ES', '🇫🇷': 'FR', '🇮🇹': 'IT', '🇩🇪': 'DE', '🇦🇹': 'DE', '🇨🇭': 'DE', '🇯🇵': 'JA', '🇰🇷': 'KO', '🇮🇳': 'HI', '🇷🇺': 'RU', '🇳🇱': 'NL', '🇵🇱': 'PL', '🇹🇷': 'TR' };
    function langCodes(flags) {
        var out = [];
        if (!flags) return out;
        if (flags === 'Multi') return ['Multi'];
        String(flags).split(' ').forEach(function (f) { var c = FLAG_CODE[f]; if (c && out.indexOf(c) < 0) out.push(c); });
        return out;
    }
    // ---- HDR ----
    function hdrWord(alt) { return new RegExp('(?:^|[^a-z0-9\\u00e0-\\u00ff])(?:' + alt + ')(?![a-z0-9\\u00e0-\\u00ff])', 'm'); }
    var DV = hdrWord('dv|dovi|dolby[ ._-]?vision'), H10P = hdrWord('hdr10(?:\\+|[ ._-]?plus)'), H10 = hdrWord('hdr10'), HANY = hdrWord('hdr'), HLG = hdrWord('hlg');
    function hdr(st) {
        var all = (String(st.name || '') + '\n' + String(st.description || '')).toLowerCase(), h = '';
        if (H10P.test(all)) h = 'HDR10+'; else if (H10.test(all)) h = 'HDR10'; else if (HANY.test(all)) h = 'HDR';
        if (DV.test(all)) return h ? 'DV + ' + h : 'Dolby Vision';
        return h || (HLG.test(all) ? 'HLG' : '');
    }
    // ---- 4K de verdade ou ampliado ----
    // As MESMAS regras de android/.../SourceRes.java (TV, leitor do Android) e mac/Sources/SourceRes.swift; casos reais em tools/fontes-fixtures/res4k.json.
    // upscaled: o nome/descrição diz que o 4K foi ampliado; claims4k: diz 4K; isNot4k: o leitor mediu a imagem (menos de 2000 px de altura e de 3000 de largura).
    // key + memória: "esta fonte disse 4K e não era" (só o nome do ficheiro normalizado, o tamanho em MB e a altura medida; nunca endereços), no aparelho.
    var RW = 'a-z0-9\\u00e0-\\u00ff', RB = '(?:^|[^' + RW + '])', RE = '(?![' + RW + '])', RS = '[ ._\\-]*';
    var UPSCALED = new RegExp(RB + '(?:up' + RS + 'scal(?:e|ed|er|ing)|up' + RS + '(?:res|rez)(?:ed|olution)?|up' + RS + '(?:sampl(?:e|ed|ing)|convert(?:ed|ing)?)|ai' + RS +
        '(?:enhanc(?:e|ed|ement)|remaster(?:ed)?|restor(?:ed|ation)|upscal(?:e|ed|ing)|4k|2160p)|(?:fake|faux|pseudo)' + RS + '(?:4k|uhd|2160p)|topaz' + RS + '(?:video' + RS +
        ')?ai|gigapixel|esrgan|waifu2x)' + RE, 'i');
    var FROM_HD = new RegExp(RB + '(?:480p|576p|720p|1080[pi]|f?hd|full' + RS + 'hd|sd)' + RS + '(?:to|into|upto|up' + RS + 'to|->|=>|\\u2192|\\u2794)' + RS + '(?:2160p|4k|uhd)' + RE, 'i');
    var CLAIM4K = new RegExp(RB + '(?:2160p|4k|uhd)' + RE, 'i');
    var EXT = /\.(?:mkv|mp4|avi|m4v|mov|ts|webm|wmv|mpg|mpeg)\s*$/i, SIZE_TXT = /(\d+(?:[.,]\d+)?)\s*(GiB|GB|MiB|MB)/i;
    function resText(a) { var o = []; for (var i = 0; i < a.length; i++) if (a[i] != null && a[i] !== '') o.push(String(a[i])); return o.join('\n'); }
    function upscaled() { var t = resText(arguments); return UPSCALED.test(t) || FROM_HD.test(t); }
    function claims4k() { return CLAIM4K.test(resText(arguments)); }
    function isNot4k(w, h) { return w > 0 && h > 0 && h < 2000 && w < 3000; }
    /** nome do ficheiro (ou a 1.ª linha da descrição) só com letras e algarismos, sem extensão, e o tamanho em MB; '' se não há nome */
    function resKey(filename, title, sizeBytes) {
        var f = String(filename || '').trim(), t = String(title || '');
        if (!f) { var nl = t.indexOf('\n'); f = (nl >= 0 ? t.slice(0, nl) : t).trim(); }
        f = f.replace(EXT, '');
        var n = f.toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 120);
        if (!n) return '';
        var mb = 0;
        if (sizeBytes > 0) mb = Math.round(sizeBytes / 1048576);
        else { var m = SIZE_TXT.exec(t); if (m) { var v = parseFloat(m[1].replace(',', '.')); if (!isNaN(v)) mb = Math.round(m[2].toLowerCase().charAt(0) === 'g' ? v * 1024 : v); } }
        return n + '|' + mb;
    }
    /** a chave de um stream do addon (o filename e o videoSize dos behaviorHints, senão a descrição) */
    function streamKey(st) {
        var h = (st && st.behaviorHints) || {};
        return resKey(h.filename || '', String(st && (st.description != null && st.description !== '' ? st.description : st.title) || ''), +h.videoSize || 0);
    }
    var MEM_CAP = 400, MEM_KEY = 'fp-not4k', memCache = null;
    function memLoad() {
        if (memCache) return memCache;
        try { var a = JSON.parse(w.localStorage.getItem(MEM_KEY) || '[]'); memCache = Array.isArray(a) ? a : []; } catch (e) { memCache = []; }
        return memCache;
    }
    function memSave(a) { memCache = a; try { w.localStorage.setItem(MEM_KEY, JSON.stringify(a)); } catch (e) {} }
    try { w.addEventListener('storage', function (ev) { if (ev && ev.key === MEM_KEY) memCache = null; }); } catch (e) {}
    /** a altura medida da fonte (0 = nunca medida) */
    function measured(key) { if (!key) return 0; var a = memLoad(); for (var i = a.length - 1; i >= 0; i--) if (a[i] && a[i][0] === key) return a[i][1] | 0; return 0; }
    /** regista (ou atualiza) a altura medida; as mais antigas saem depois de 400 */
    function remember(key, height) {
        height = height | 0; if (!key || height <= 0) return false;
        var a = memLoad(), cur = 0, out = [];
        a.forEach(function (e) { if (e && e[0] === key) cur = e[1] | 0; else if (e) out.push(e); });
        if (cur === height) return false;
        out.push([key, height]); memSave(out.slice(-MEM_CAP)); return true;
    }
    // o leitor nativo avisa a página (telemóvel: ao voltar do filme; Mac: logo que mede): window.gfNot4k([[chave, altura], ...])
    w.gfNot4k = function (list) { var ch = false; try { (list || []).forEach(function (e) { if (e && remember(String(e[0] || ''), e[1])) ch = true; }); } catch (e) {} if (ch && FP.emit) FP.emit('not4k'); };
    /** 0 = nativo ou sem 4K; 1 = 4K ampliado; 2 = o leitor já mediu: não é 4K (devolve também a altura medida em .h) */
    function state(st) {
        var n = String((st && st.name) || ''), d = String((st && (st.description != null && st.description !== '' ? st.description : st.title)) || ''), h = (st && st.behaviorHints) || {};
        if (!claims4k(n, d)) return { s: 0, h: 0 };
        var mh = measured(streamKey(st));
        if (mh > 0 && mh < 2000) return { s: 2, h: mh };
        return { s: upscaled(n, d, h.filename) ? 1 : 0, h: 0 };
    }
    var RES = { state: state, upscaled: upscaled, claims4k: claims4k, isNot4k: isNot4k, key: resKey, streamKey: streamKey, measured: measured, remember: remember };

    var SVC = { RD: 'Real-Debrid', TB: 'TorBox', AD: 'AllDebrid', PM: 'Premiumize', DL: 'Debrid-Link', OC: 'Offcloud', ED: 'EasyDebrid', PKP: 'PikPak' };
    function serviceLabel(code) { return code && SVC.hasOwnProperty(code) ? SVC[code] : 'Direto'; }

    // abas: nomes dos addons pela ordem em que aparecem; linhas: da melhor qualidade para a pior, empate mantém a ordem do addon
    function tabs(list) {
        var names = [];
        list.forEach(function (st) { if (!st || isTorrent(st)) return; var a = parse(st).addon; if (names.indexOf(a) < 0) names.push(a); });
        return names;
    }
    function rows(list, tab) {
        var r = [];
        list.forEach(function (st, i) {
            if (!st || isTorrent(st)) return;
            var p = parse(st);
            if (p.addon === tab) r.push({ st: st, i: i, p: p });
        });
        r.sort(function (a, b) { return (b.p.rank - a.p.rank) || (a.i - b.i); });
        return r;
    }
    // fontes sem link http direto (YouTube, página externa, outro esquema): abrem fora do player
    function external(st) {
        if (!st) return '';
        if (st.externalUrl) return String(st.externalUrl);
        if (st.ytId) return 'https://www.youtube.com/watch?v=' + encodeURIComponent(st.ytId);
        return st.url ? String(st.url) : '';
    }
    var HEAVY = /\b(DTS|TrueHD|E-?AC-?3|AC-?3|DDP?\+?(\s?[257]\.[01])?|Dolby\s?Digital|Atmos)\b/i;
    // lista simples (sem player nativo): fontes com link direto primeiro, torrents no fim
    function ordered(list) { return list.map(function (st, i) { return { st: st, i: i }; }).sort(function (a, b) { return ((isTorrent(a.st) ? 1 : 0) - (isTorrent(b.st) ? 1 : 0)) || (a.i - b.i); }).map(function (x) { return x.st; }); }
    FP.sources = { res: RES, external: external, heavy: HEAVY, ordered: ordered, isTorrent: isTorrent, playable: playable, parse: parse, langs: langs, langCodes: langCodes, hdr: hdr, serviceLabel: serviceLabel, tabs: tabs, rows: rows };
})(window);
