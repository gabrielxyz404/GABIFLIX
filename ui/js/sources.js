// Fontes: tradução do nome/descrição (serviço, qualidade, HDR, idiomas) e a ordem das abas e linhas. Mesmas regras de detail.js / SourcePicker.java / SourceLangs.java / SourceHdr.java.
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
    var OTHERS = [lgRule('🇫🇷', null, 'french|fran[cç]ais|franc[eê]s', 'fre|fra|vff|vfq'), lgRule('🇮🇹', null, 'italian|italiano', 'ita'),
        lgRule('🇩🇪', null, 'german|deutsch|alem[aã]o', 'ger|deu'), lgRule('🇯🇵', null, 'japanese|jap[oó]n[eê]s|japones', 'jap|jpn'),
        lgRule('🇰🇷', null, 'korean|coreano', 'kor'), lgRule('🇮🇳', null, 'hindi', 'hin'), lgRule('🇷🇺', null, 'russian|russo', 'rus')];
    var MULTI = lgWord('multi(?:[ ._-]?(?:audios?|[aá]udios?|lang(?:uages?)?|idiomas?))?');
    function hit(r, all, weak, words) {
        if (r.strong && r.strong.test(all)) return true;
        if (r.code && r.code.test(all)) return true;
        return !!(words && r.weak && r.weak.test(weak));
    }
    function regional(cp) { return cp >= 0x1F1E6 && cp <= 0x1F1FF; }
    function langs(st) {
        var rawName = String(st.name || ''), rawDesc = String(st.description || '');
        var n = rawName.toLowerCase(), t = rawDesc.toLowerCase(), all = n + '\n' + t;
        var lines = t.split(/\r?\n/), weak = n + '\n' + (lines.length > 1 ? lines.slice(1).join('\n') : lines[0]);
        var found = [];
        function add(f) { if (found.indexOf(f) < 0) found.push(f); }
        var raw = Array.from(rawName + '\n' + rawDesc);
        for (var i = 0; i < raw.length - 1; i++) if (regional(raw[i].codePointAt(0)) && regional(raw[i + 1].codePointAt(0))) { add(raw[i] + raw[i + 1]); i++; }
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
        if (!found.length) return MULTI.test(all) ? 'Multi' : '';
        var out = [];
        [BR.flag, PT.flag].forEach(function (f) { var k = found.indexOf(f); if (k >= 0) { out.push(f); found.splice(k, 1); } });
        out = out.concat(found);
        var txt = out.slice(0, 6).join(' ');
        if (out.length > 6) txt += ' +' + (out.length - 6);
        return txt;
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
    // fontes sem link http direto (YouTube, página externa, outro esquema): abrem fora do player, como na app atual
    function external(st) {
        if (!st) return '';
        if (st.externalUrl) return String(st.externalUrl);
        if (st.ytId) return 'https://www.youtube.com/watch?v=' + encodeURIComponent(st.ytId);
        return st.url ? String(st.url) : '';
    }
    var HEAVY = /\b(DTS|TrueHD|E-?AC-?3|AC-?3|DDP?\+?(\s?[257]\.[01])?|Dolby\s?Digital|Atmos)\b/i;
    // lista simples (sem player nativo): fontes com link direto primeiro, torrents no fim
    function ordered(list) { return list.map(function (st, i) { return { st: st, i: i }; }).sort(function (a, b) { return ((isTorrent(a.st) ? 1 : 0) - (isTorrent(b.st) ? 1 : 0)) || (a.i - b.i); }).map(function (x) { return x.st; }); }
    FP.sources = { external: external, heavy: HEAVY, ordered: ordered, isTorrent: isTorrent, playable: playable, parse: parse, langs: langs, hdr: hdr, serviceLabel: serviceLabel, tabs: tabs, rows: rows };
})(window);
