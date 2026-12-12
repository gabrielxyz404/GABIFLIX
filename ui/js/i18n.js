// Língua da interface: português (PT-PT), English, Español, Français, Deutsch.
// A CHAVE de cada texto é o texto em português (catálogo único i18n/*.txt, dicionários gerados em i18n-<língua>.js): sem tradução aparece o português.
// Por omissão a língua do sistema se for uma das 5, senão português. A escolha (Definições > Idioma) fica em FP.settings ('lang') e é dita às apps nativas
// (Android: GabiFlixNative.setLanguage; Mac: webkit.messageHandlers.gfLang) para os textos nativos acompanharem. Muda-se recarregando a página.
// Também aqui: "língua de legendas preferida" (FASE 1: só a tabela; o motor de legendas ainda não a usa), igual a IdiomaLegendas.java e Idioma.swift.
(function (w) {
    'use strict';
    var FP = w.FP, LANGS = ['pt', 'en', 'es', 'fr', 'de'], DICT = {}, BCP = { pt: 'pt-PT', en: 'en', es: 'es-ES', fr: 'fr-FR', de: 'de-DE' };
    var NAMES = { pt: 'Português', en: 'English', es: 'Español', fr: 'Français', de: 'Deutsch' };

    function norm(c) {
        var m = /^[a-z]+/.exec(String(c == null ? '' : c).trim().toLowerCase());
        return m && LANGS.indexOf(m[0]) >= 0 ? m[0] : null;
    }
    function systemLang() {
        var l = (w.navigator && (w.navigator.languages && w.navigator.languages[0] || w.navigator.language)) || '';
        return norm(l) || 'pt';
    }
    var stored = null;
    try { stored = norm(FP.settings.get('lang')); } catch (e) {}
    var lang = stored || systemLang();
    try { document.documentElement.lang = BCP[lang]; } catch (e) {}

    var I = FP.i18n = {
        LANGS: LANGS, NAMES: NAMES, norm: norm, systemLang: systemLang,
        add: function (l, d) { DICT[l] = d; },
        lang: function () { return lang; },
        locale: function () { return BCP[lang]; },
        name: function (c) { return NAMES[norm(c) || 'pt']; },
        chosen: function () { return !!stored; },
        // muda a língua: guarda, avisa a app nativa e recarrega (os ecrãs desenham os textos ao abrir)
        set: function (c) {
            var n = norm(c); if (!n) return false;
            var changed = n !== lang;
            try { FP.settings.set('lang', n); } catch (e) {}
            I.tellNative(n);
            if (changed) { try { w.location.reload(); } catch (e) {} }
            return changed;
        },
        tellNative: function (n) {
            try { var N = w.GabiFlixNative; if (N && typeof N.setLanguage === 'function') N.setLanguage(n); } catch (e) {}
            try { var H = w.webkit && w.webkit.messageHandlers && w.webkit.messageHandlers.gfLang; if (H) H.postMessage(n); } catch (e) {}
        }
    };

    function fmt(s, a) {
        if (!a || !a.length) return s;
        return s.replace(/\{(\d+)\}/g, function (m, i) { return a[i] !== undefined ? String(a[i]) : m; });
    }
    // texto na língua ativa; FP.t('Remover {0}', nome)
    FP.t = function (pt) {
        var d = DICT[lang], s = pt;
        if (d && lang !== 'pt' && Object.prototype.hasOwnProperty.call(d, pt)) s = d[pt];
        return fmt(s, arguments.length > 1 ? Array.prototype.slice.call(arguments, 1) : null);
    };
    // singular/plural: FP.tn('{0} título', '{0} títulos', n); em francês o 0 também é singular
    FP.tn = function (one, many, n) {
        var sing = n === 1 || (lang === 'fr' && n === 0);
        return FP.t(sing ? one : many, n);
    };

    // ---------- língua de legendas preferida (fase 1: só a tabela e a função, ainda não ligadas ao motor de legendas) ----------
    var PREF = { pt: ['pt-PT', 'pt-BR'], es: ['es-ES', 'es-419'], en: ['en'], fr: ['fr-FR', 'fr-CA'], de: ['de'] };
    var CODES = {
        'pt-PT': ['por', 'pt', 'pt-pt', 'ptpt'], 'pt-BR': ['pob', 'pt-br', 'ptbr', 'ptb'],
        'es-ES': ['spa', 'es', 'es-es', 'spn'], 'es-419': ['spl', 'es-419', 'es-la', 'es-mx', 'es-ar', 'eslatam'],
        'en': ['eng', 'en', 'en-us', 'en-gb', 'en-au'], 'fr-FR': ['fre', 'fra', 'fr', 'fr-fr'], 'fr-CA': ['fr-ca', 'frc', 'frca'],
        'de': ['ger', 'deu', 'de', 'de-de', 'de-at', 'de-ch']
    };
    I.subtitles = {
        // etiquetas regionais por ordem: pt→[pt-PT,pt-BR]; es→[es-ES,es-419]; en→[en]; fr→[fr-FR,fr-CA]; de→[de]
        preferred: function (ui) { return (PREF[norm(ui == null ? lang : ui) || 'pt']).slice(); },
        codes: function (tag) { return (CODES[tag] || []).slice(); },
        // 0 = variante principal, 1 = secundária, -1 = o código do addon não é desta língua
        rank: function (ui, addonLang) {
            var l = String(addonLang == null ? '' : addonLang).trim().toLowerCase().replace(/_/g, '-');
            if (!l) return -1;
            var p = I.subtitles.preferred(ui);
            for (var i = 0; i < p.length; i++) if (CODES[p[i]].indexOf(l) >= 0) return i;
            return -1;
        }
    };
})(window);
