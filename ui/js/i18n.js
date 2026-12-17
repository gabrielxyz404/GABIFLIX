// Língua da interface: português (padrão, o texto da própria chave), inglês, espanhol, francês e alemão.
// FP.t('Texto em português', { n: 3 }) devolve o texto na língua escolhida; sem tradução (ou em português) devolve o próprio texto, por isso nunca há ecrã vazio.
// {n} no texto é substituído por vars.n. Os dicionários vivem em js/i18n/<lg>.js (FPL.<lg> = { 'texto em pt': 'texto' }); só o da língua escolhida é carregado
// (o <script> de index.html escolhe-o antes de tudo; ao trocar na app, carrega-se e a vista atual desenha-se de novo). Não traduz títulos, sinopses, legendas nem addons.
(function (w) {
    'use strict';
    var FP = w.FP, LANGS = ['pt', 'en', 'es', 'fr', 'de'], LOC = { pt: 'pt-PT', en: 'en-GB', es: 'es-ES', fr: 'fr-FR', de: 'de-DE' };
    var NAMES = { pt: 'Português', en: 'English', es: 'Español', fr: 'Français', de: 'Deutsch' };
    var KEY = 'fp.lang', lang = 'pt', dict = null;

    function pick(pref) {
        if (LANGS.indexOf(pref) >= 0) return pref;
        var l = (navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || 'pt']);
        for (var i = 0; i < l.length; i++) { var c = String(l[i] || '').slice(0, 2).toLowerCase(); if (LANGS.indexOf(c) >= 0) return c; }
        return 'pt';
    }
    function pref() { try { return localStorage.getItem(KEY) || 'auto'; } catch (e) { return 'auto'; } }
    function use(l) {
        lang = l; dict = l === 'pt' ? null : ((w.FPL || {})[l] || null);
        document.documentElement.setAttribute('lang', LOC[l]);
    }
    FP.t = function (k, v) {
        var s = dict && dict[k] !== undefined ? dict[k] : k;
        if (v) s = s.replace(/\{(\w+)\}/g, function (m, n) { return v[n] !== undefined ? v[n] : m; });
        return s;
    };
    FP.lang = function () { return lang; };
    FP.locale = function () { return LOC[lang]; };
    FP.langs = LANGS; FP.langName = function (l) { return NAMES[l]; };
    FP.langPref = pref;
    // data (dia, mês curto, ano) e número na língua escolhida
    FP.fmtDate = function (d, o) { var x = d instanceof Date ? d : new Date(d); if (isNaN(x)) return ''; try { return new Intl.DateTimeFormat(LOC[lang], o || { day: 'numeric', month: 'short', year: 'numeric' }).format(x); } catch (e) { return x.toDateString(); } };
    FP.fmtNum = function (n, o) { try { return new Intl.NumberFormat(LOC[lang], o).format(n); } catch (e) { return String(n); } };
    // «agora», «há 5 min», «há 2 dias»…: ts em ms
    FP.fmtAgo = function (ts) {
        var s = Math.round((Date.now() - ts) / 1000), u, n;
        if (s < 45) u = ['second', 0]; else if (s < 3600) u = ['minute', Math.max(1, Math.round(s / 60))]; else if (s < 86400) u = ['hour', Math.round(s / 3600)]; else if (s < 2592000) u = ['day', Math.round(s / 86400)]; else if (s < 31536000) u = ['month', Math.round(s / 2592000)]; else u = ['year', Math.round(s / 31536000)];
        n = u[1];
        try { return new Intl.RelativeTimeFormat(LOC[lang], { numeric: 'auto', style: u[0] === 'minute' || u[0] === 'hour' ? 'short' : 'long' }).format(-n, u[0]); } catch (e) { return ''; }
    };
    // escolhe a língua: 'auto' | 'pt' | 'en' | 'es' | 'fr' | 'de'. Carrega o dicionário se falta e desenha de novo a vista atual
    FP.setLang = function (p) {
        try { if (p === 'auto') localStorage.removeItem(KEY); else localStorage.setItem(KEY, p); } catch (e) {}
        var l = pick(p === 'auto' ? 'auto' : p);
        function done() { use(l); if (FP.shellReset) FP.shellReset(); FP.emit('lang', l); if (FP.router) FP.router.refresh(); }
        if (l === 'pt' || (w.FPL && w.FPL[l])) { done(); return; }
        var s = document.createElement('script'); s.src = (w.FP_I18N_SRC && w.FP_I18N_SRC(l)) || ('js/i18n/' + l + '.js'); s.onload = done; s.onerror = done; document.head.appendChild(s);
    };
    use(pick(pref()));
})(window);
