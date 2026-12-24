// Fontes: o que se lê do texto de cada fonte (serviço, qualidade, HDR, línguas do áudio, 4K verdadeiro).
// É a mesma interpretação da TV e dos leitores: os casos estão em tools/fontes-fixtures e em publica/especificacao/contrato.json.
// Sem lookbehind (os WebViews mais antigos não o aceitam).
(function (w) {
    'use strict';
    var FP = w.FP;

    function texto(v) { return String(v == null ? '' : v); }
    function nomeDe(f) { return texto(f && f.name); }
    function descDe(f) { return texto(f && (f.description || f.title)); }
    function ficheiroDe(f) { return texto(f && f.behaviorHints && f.behaviorHints.filename); }
    function tudo(f) { return nomeDe(f) + '\n' + descDe(f); }

    // ====================== o que toca e o que não ======================
    function isTorrent(f) { return !!(f && f.infoHash && !f.url && !f.ytId && !f.externalUrl); }
    function playable(f) { return /^https?:\/\//i.test(texto(f && f.url)); }
    function external(f) {
        if (!f) return '';
        if (f.externalUrl) return f.externalUrl;
        if (f.ytId) return 'https://www.youtube.com/watch?v=' + encodeURIComponent(f.ytId);
        return f.url || '';
    }

    // ====================== serviço, qualidade, addon ======================
    var SERVICOS = { RD: 'Real-Debrid', TB: 'TorBox', AD: 'AllDebrid', PM: 'Premiumize', DL: 'Debrid-Link', OC: 'Offcloud', ED: 'EasyDebrid', PKP: 'PikPak' };
    var SELO = /\[\s*(RD|TB|AD|PM|DL|OC|ED|PKP)\s*(\+|⚡\uFE0F?|⬇\uFE0F?|download)?\s*\]/i;
    var SELO_NO_INICIO = new RegExp('^' + SELO.source + '\\s*', 'i');

    function parse(f) {
        var t = tudo(f), m = SELO.exec(t), service = '', marca = '';
        if (m) { service = m[1].toUpperCase(); marca = texto(m[2]).toLowerCase(); }
        else if (/real-?debrid/i.test(t)) service = 'RD';
        else if (/torbox/i.test(t)) service = 'TB';
        var quality = '', rank = 0;
        if (/\b(2160p|4k|uhd)\b/i.test(t)) { quality = '4K'; rank = 4; }
        else if (/\b1080p\b/i.test(t)) { quality = '1080p'; rank = 3; }
        else if (/\b720p\b/i.test(t)) { quality = '720p'; rank = 2; }
        else if (/\b(480p|576p)\b/i.test(t)) { quality = 'SD'; rank = 1; }
        var addon = texto(f && f.addon && f.addon.name) || nomeDe(f).trim().split('\n')[0].replace(SELO_NO_INICIO, '').trim() || 'Fontes';
        return { service: service, cached: !(marca.indexOf('⬇') === 0 || marca === 'download'), quality: quality, rank: rank, addon: addon };
    }
    function serviceLabel(c) { return Object.prototype.hasOwnProperty.call(SERVICOS, c) ? SERVICOS[c] : 'Direto'; }

    function tabs(lista) {
        var out = [];
        (lista || []).forEach(function (f) { if (isTorrent(f)) return; var a = parse(f).addon; if (out.indexOf(a) < 0) out.push(a); });
        return out;
    }
    function rows(lista, aba) {
        var out = [];
        (lista || []).forEach(function (f, i) {
            if (isTorrent(f)) return;
            var p = parse(f);
            if (p.addon === aba) out.push({ st: f, i: i, p: p });
        });
        return out.sort(function (a, b) { return b.p.rank - a.p.rank || a.i - b.i; });
    }
    function ordered(lista) {
        var l = lista || [];
        return l.filter(function (f) { return !isTorrent(f); }).concat(l.filter(isTorrent));
    }

    var heavy = /\b(dts|true[ ._-]?hd|e-?ac-?3|ac-?3|dd[p+]?[ ._]?[1-7]\.[0-9]|dolby[ ._-]?digital|atmos)/i;

    // ====================== HDR ======================
    function hdr(f) {
        var t = tudo(f), base = '';
        if (/\bhdr10(\+|plus\b)/i.test(t)) base = 'HDR10+';
        else if (/\bhdr10\b/i.test(t)) base = 'HDR10';
        else if (/\bhdr\b/i.test(t)) base = 'HDR';
        if (/\b(dv|dovi|dolby[ ._-]?vision)\b/i.test(t)) return base ? 'DV + ' + base : 'Dolby Vision';
        return base || (/\bhlg\b/i.test(t) ? 'HLG' : '');
    }

    // ====================== línguas do áudio ======================
    var CODIGO_DA_BANDEIRA = { '🇧🇷': 'PT-BR', '🇵🇹': 'PT', '🇬🇧': 'EN', '🇺🇸': 'EN', '🇪🇸': 'ES', '🇲🇽': 'ES', '🇦🇷': 'ES', '🇫🇷': 'FR', '🇮🇹': 'IT',
        '🇩🇪': 'DE', '🇦🇹': 'DE', '🇨🇭': 'DE', '🇯🇵': 'JA', '🇰🇷': 'KO', '🇮🇳': 'HIN', '🇷🇺': 'RU', '🇳🇱': 'NL', '🇵🇱': 'PL', '🇹🇷': 'TR' };
    var BANDEIRA_DA_SIGLA = { DE: '🇩🇪', EN: '🇬🇧', FR: '🇫🇷', IT: '🇮🇹', ES: '🇪🇸', PT: '🇵🇹' };
    // a palavra não conta quando o que vem a seguir diz que são legendas
    var SEM_LEGENDAS = '(?![a-z0-9à-ÿ])(?![ ._\\-\\[\\]()]*(?:subs?|subtitles|legendas|legendado|sdh)(?![a-z]))';
    function palavra(fonte) { return new RegExp('(?:^|[^a-z0-9à-ÿ])(?:' + fonte + ')' + SEM_LEGENDAS, 'i'); }
    // «fortes»: contam em todo o texto; «nomes»: só onde não podem ser o título do filme
    function regra(codigo, bandeira, fortes, nomes) { return { codigo: codigo, bandeira: bandeira, fortes: fortes && palavra(fortes), nomes: nomes && palavra(nomes) }; }
    var REGRAS = [
        regra('PT-BR', '🇧🇷', 'pt[-_. ]?br|brasileiro|dublado', 'brazilian'),
        regra('PT', '🇵🇹', 'pt[-_. ]?pt|portugu[eê]s europeu', ''),
        regra('PT-GEN', '', 'por', 'portuguese'),
        regra('EN', '🇺🇸', 'en[-_. ]?us', ''),
        regra('EN', '🇬🇧', 'eng', 'english|ingl[eê]s'),
        regra('ES', '🇲🇽', 'latino', ''),
        regra('ES', '🇪🇸', 'esp|spa', 'spanish|español|castellano'),
        regra('FR', '🇫🇷', 'truefrench|vff|vfi|vfq|vf2|fre|fra', 'french'),
        regra('IT', '🇮🇹', 'ita', 'italian|italiano'),
        regra('DE', '🇩🇪', 'ger|deu', 'german|deutsch'),
        regra('JA', '🇯🇵', 'jpn', 'japanese'),
        regra('KO', '🇰🇷', 'kor', 'korean'),
        regra('HIN', '🇮🇳', 'hin', 'hindi'),
        regra('RU', '🇷🇺', 'rus', 'russian')
    ];
    var SIGLA = '(?:DE|EN|FR|IT|ES|PT)';
    var LIGADAS = new RegExp('(?:^|[^A-Za-z0-9])(' + SIGLA + '(?:\\s*[\\/|+,&\\-]\\s*' + SIGLA + ')+)(?![A-Za-z0-9])|[\\[(](' + SIGLA + ')[\\])]', 'g');

    function langs(f) {
        var desc = descDe(f).split('\n'), nome = nomeDe(f), ficheiro = ficheiroDe(f);
        var primeiras = [desc[0]];
        if (ficheiro && descDe(f).indexOf(ficheiro) < 0) primeiras.push(ficheiro);
        var inteiro = [nome].concat(primeiras, desc.slice(1)).join('\n');
        // para os nomes de línguas, das primeiras linhas só conta o que vem depois do ano ou de SxxEyy
        var semTitulo = [nome].concat(primeiras.map(function (l) {
            var m = /(?:^|[^0-9])(?:19|20)\d\d(?![0-9p])|s\d{1,2}[ ._-]?e\d{1,3}/i.exec(l);
            return m ? l.slice(m.index + m[0].length) : '';
        }), desc.slice(1)).join('\n');

        var bandeiras = [], codigos = [];
        function juntar(codigo, bandeira) {
            if (codigos.indexOf(codigo) >= 0) return;
            codigos.push(codigo); bandeiras.push(bandeira);
        }
        (inteiro.match(/\ud83c[\udde6-\uddff]\ud83c[\udde6-\uddff]/g) || []).forEach(function (b) { if (CODIGO_DA_BANDEIRA[b]) juntar(CODIGO_DA_BANDEIRA[b], b); });
        var m;
        LIGADAS.lastIndex = 0;
        while ((m = LIGADAS.exec(inteiro))) (m[1] || m[2]).match(/[A-Z]{2}/g).forEach(function (s) { juntar(s, BANDEIRA_DA_SIGLA[s]); });
        var dePortugal = codigos.indexOf('PT') >= 0;
        REGRAS.forEach(function (r) {
            if (!((r.fortes && r.fortes.test(inteiro)) || (r.nomes && r.nomes.test(semTitulo)))) return;
            if (r.codigo === 'PT') dePortugal = true;
            if (r.codigo === 'PT-GEN') { if (dePortugal) juntar('PT', '🇵🇹'); else juntar('PT-BR', '🇧🇷'); }
            else juntar(r.codigo, r.bandeira);
        });
        // alemão com «DL» solto (dual language) traz também inglês; «WEB-DL» não é isto
        if (codigos.indexOf('DE') >= 0 && /(?:^|[ ._])DL(?=$|[ ._])/m.test(inteiro.replace(/web[ ._-]?dl/gi, ''))) juntar('EN', '🇬🇧');
        if (!bandeiras.length) return /(?:^|[^a-z0-9])(multi|dual[ ._-]?audio|ml)(?![a-z0-9])/i.test(inteiro) ? 'Multi' : '';
        var peso = function (b) { return b === '🇧🇷' ? 0 : b === '🇵🇹' ? 1 : 2; };
        var ord = bandeiras.map(function (b, i) { return { b: b, i: i }; }).sort(function (a, b) { return peso(a.b) - peso(b.b) || a.i - b.i; }).map(function (x) { return x.b; });
        return ord.slice(0, 6).join(' ') + (ord.length > 6 ? ' +' + (ord.length - 6) : '');
    }
    function langCodes(s) {
        if (s === 'Multi') return ['Multi'];
        var out = [];
        texto(s).split(' ').forEach(function (b) { var c = CODIGO_DA_BANDEIRA[b]; if (c && out.indexOf(c) < 0) out.push(c); });
        return out;
    }

    // ====================== 4K verdadeiro ou ampliado ======================
    var MEMORIA = 'fp-not4k', MAX_MEMORIA = 400, memoria = null;
    var AMPLIADO = new RegExp([
        'up[ ._-]?scal(?:e|ed|ing)', 'up[ ._-]?res(?:ed|sed)?(?![a-z])', 'up[ ._-]?sampl', 'up[ ._-]?convert',
        '(?:^|[^a-z])ai[ ._-]?(?:enhanced?|remaster(?:ed)?|restored?|upscaled?|4k)(?![a-z])',
        '(?:fake|faux|pseudo)[ ._-]?4k', 'topaz[ ._-]?(?:video|ai|enhance|upscale)', 'gigapixel', 'esrgan', 'waifu2x',
        '(?:720|1080)p?[ ._-]*(?:to|->|→|>)[ ._-]*(?:4k|2160p?)'
    ].join('|'), 'i');

    function claims4k(nome, titulo) { return /\b(2160p|4k|uhd)\b/i.test(texto(nome) + '\n' + texto(titulo)); }
    function upscaled(nome, titulo, ficheiro) {
        return AMPLIADO.test([nome, titulo, ficheiro].map(texto).join('\n'));
    }
    function isNot4k(largura, altura) { return largura > 0 && altura > 0 && altura < 2000 && largura < 3000; }

    function key(ficheiro, txt, bytes) {
        var base = texto(ficheiro) || texto(txt).split('\n')[0];
        base = base.trim().replace(/\.(mkv|mp4|avi|m4v|mov|wmv|webm|ts|m2ts|mpg|mpeg|flv|iso)$/i, '').toLowerCase().replace(/[^a-z0-9]/g, '').slice(0, 120);
        if (!base) return '';
        var mb = bytes > 0 ? Math.round(bytes / 1048576) : 0;
        if (!mb) {
            var z = /(\d+(?:[.,]\d+)?)\s*(GB|GiB|MB|MiB)(?![a-z])/i.exec(texto(txt));
            if (z) mb = Math.round(parseFloat(z[1].replace(',', '.')) * (z[2].charAt(0).toUpperCase() === 'G' ? 1024 : 1));
        }
        return base + '|' + mb;
    }
    function streamKey(f) { return key(ficheiroDe(f), descDe(f), +(f && f.behaviorHints && f.behaviorHints.videoSize) || 0); }

    function carregar() {
        if (memoria) return memoria;
        var l = null;
        try { l = JSON.parse(w.localStorage.getItem(MEMORIA)); } catch (e) { l = null; }
        memoria = Array.isArray(l) ? l.filter(Array.isArray) : [];
        return memoria;
    }
    function measured(k) {
        var l = carregar();
        for (var i = l.length - 1; i >= 0; i--) if (l[i][0] === k) return l[i][1];
        return 0;
    }
    function remember(k, altura) {
        altura = Math.round(+altura);
        if (!k || !(altura > 0) || measured(k) === altura) return false;
        memoria = carregar().filter(function (x) { return x[0] !== k; }).concat([[k, altura]]).slice(-MAX_MEMORIA);
        try { w.localStorage.setItem(MEMORIA, JSON.stringify(memoria)); } catch (e) { /* cheio: fica só em memória */ }
        return true;
    }
    // s: 0 normal, 1 ampliado, 2 medido abaixo de 4K (h = altura medida)
    function state(f) {
        if (!claims4k(nomeDe(f), descDe(f))) return { s: 0, h: 0 };
        var h = measured(streamKey(f));
        if (h > 0 && h < 2000) return { s: 2, h: h };
        return { s: upscaled(nomeDe(f), descDe(f), ficheiroDe(f)) ? 1 : 0, h: 0 };
    }

    // o leitor diz o que mediu
    w.gfNot4k = function (lista) {
        var mudou = false;
        (lista || []).forEach(function (x) { if (x && remember(x[0], x[1])) mudou = true; });
        if (mudou && FP.emit) FP.emit('not4k');
    };
    if (w.addEventListener) w.addEventListener('storage', function (e) { if (!e.key || e.key === MEMORIA) memoria = null; });

    FP.sources = {
        isTorrent: isTorrent, playable: playable, external: external, parse: parse, serviceLabel: serviceLabel,
        tabs: tabs, rows: rows, ordered: ordered, heavy: heavy, hdr: hdr, langs: langs, langCodes: langCodes,
        res: { state: state, upscaled: upscaled, claims4k: claims4k, isNot4k: isNot4k, key: key, streamKey: streamKey, measured: measured, remember: remember }
    };
})(window);
