// Edição pública: «Sobre e licenças» (#/sobre, com o cartão nas Definições) e os textos novos nas outras línguas.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    // ---------- textos ----------
    var K = ['Sobre e licenças', 'O código que a app usa e as suas condições.', 'Componentes', 'Géneros', 'Tudo', 'Novidades', 'Ainda não tens addons', 'A app não traz filmes, séries nem fontes. Junta os teus addons para começares.',
        'Inicia sessão e junta os teus addons. A app não traz filmes, séries nem fontes.', 'Juntar um addon', 'Sem catálogos', 'Os teus addons não têm catálogos para mostrar aqui. Podes usar a pesquisa ou juntar um addon com catálogos.',
        'Ver os addons', 'Os teus addons não responderam com nenhum título.', 'Não foi possível ler os teus addons.', 'O FramePlay é um leitor: não aloja nem fornece filmes, séries ou fontes. O que vês vem dos addons que juntares.',
        'O FramePlay é software livre, distribuído sob a licença GPL versão 2. Toca num componente para ler a licença.', 'Verifica os teus addons.'];
    var TR = {
        en: ['About and licences', 'The code the app uses and its terms.', 'Components', 'Genres', 'All', 'New releases', 'You have no addons yet', 'The app comes with no films, series or sources. Add your addons to get started.',
            'Sign in and add your addons. The app comes with no films, series or sources.', 'Add an addon', 'No catalogues', 'Your addons have no catalogues to show here. You can use search or add an addon with catalogues.',
            'View addons', 'Your addons did not return any titles.', 'Your addons could not be read.', 'FramePlay is a player: it does not host or provide films, series or sources. What you watch comes from the addons you add.',
            'FramePlay is free software, distributed under the GPL version 2 licence. Tap a component to read its licence.', 'Check your addons.'],
        es: ['Acerca de y licencias', 'El código que usa la app y sus condiciones.', 'Componentes', 'Géneros', 'Todo', 'Novedades', 'Todavía no tienes addons', 'La app no trae películas, series ni fuentes. Añade tus addons para empezar.',
            'Inicia sesión y añade tus addons. La app no trae películas, series ni fuentes.', 'Añadir un addon', 'Sin catálogos', 'Tus addons no tienen catálogos para mostrar aquí. Puedes usar la búsqueda o añadir un addon con catálogos.',
            'Ver los addons', 'Tus addons no devolvieron ningún título.', 'No se pudieron leer tus addons.', 'FramePlay es un reproductor: no aloja ni ofrece películas, series ni fuentes. Lo que ves viene de los addons que añadas.',
            'FramePlay es software libre, distribuido bajo la licencia GPL versión 2. Toca un componente para leer su licencia.', 'Revisa tus addons.'],
        fr: ['À propos et licences', 'Le code utilisé par l’application et ses conditions.', 'Composants', 'Genres', 'Tout', 'Nouveautés', 'Vous n’avez pas encore d’addons', 'L’application ne contient ni films, ni séries, ni sources. Ajoutez vos addons pour commencer.',
            'Connectez-vous et ajoutez vos addons. L’application ne contient ni films, ni séries, ni sources.', 'Ajouter un addon', 'Aucun catalogue', 'Vos addons n’ont aucun catalogue à afficher ici. Utilisez la recherche ou ajoutez un addon avec des catalogues.',
            'Voir les addons', 'Vos addons n’ont renvoyé aucun titre.', 'Impossible de lire vos addons.', 'FramePlay est un lecteur : il n’héberge ni ne fournit de films, de séries ou de sources. Ce que vous regardez vient des addons que vous ajoutez.',
            'FramePlay est un logiciel libre, distribué sous la licence GPL version 2. Touchez un composant pour lire sa licence.', 'Vérifiez vos addons.'],
        de: ['Info und Lizenzen', 'Der Code, den die App verwendet, und seine Bedingungen.', 'Komponenten', 'Genres', 'Alle', 'Neuheiten', 'Du hast noch keine Addons', 'Die App enthält keine Filme, Serien oder Quellen. Füge deine Addons hinzu, um loszulegen.',
            'Melde dich an und füge deine Addons hinzu. Die App enthält keine Filme, Serien oder Quellen.', 'Addon hinzufügen', 'Keine Kataloge', 'Deine Addons haben hier keine Kataloge. Nutze die Suche oder füge ein Addon mit Katalogen hinzu.',
            'Addons ansehen', 'Deine Addons haben keine Titel geliefert.', 'Deine Addons konnten nicht gelesen werden.', 'FramePlay ist ein Player: Er hostet oder liefert keine Filme, Serien oder Quellen. Was du siehst, kommt von den Addons, die du hinzufügst.',
            'FramePlay ist freie Software unter der Lizenz GPL Version 2. Tippe auf eine Komponente, um ihre Lizenz zu lesen.', 'Prüfe deine Addons.']
    };
    var t0 = FP.t;
    FP.t = function (k, v) { var l = TR[FP.lang()], i = l ? K.indexOf(k) : -1; return t0(i >= 0 ? l[i] : k, v); };

    // ---------- licenças: [componente, licença, onde é usado, ficheiros de texto em licencas/] ----------
    var LIC = [
        ['FramePlay (deriva do Stremio Web)', 'GPL 2.0', 'Android, Mac, Windows, Web', ['GPL-2.0']],
        ['libVLC', 'LGPL 2.1+', 'Android', ['LGPL-2.1']],
        ['VLCKit', 'LGPL 2.1+', 'Mac', ['LGPL-2.1']],
        ['LibVLCSharp, VideoLAN.LibVLC.Windows', 'LGPL 2.1+', 'Windows', ['LGPL-2.1']],
        ['Media3 ExoPlayer, AndroidX RecyclerView, AndroidX WebKit', 'Apache 2.0', 'Android', ['Apache-2.0']],
        ['Glide', 'BSD, MIT, Apache 2.0', 'Android', ['Apache-2.0', 'Glide']],
        ['Bergamot', 'MPL 2.0', 'Android', ['MPL-2.0']],
        ['Marian', 'MIT', 'Android', ['MIT-Marian']],
        ['SentencePiece', 'Apache 2.0', 'Android', ['Apache-2.0']],
        ['Modelo de tradução do Firefox Translations', 'MPL 2.0', 'Android', ['MPL-2.0']],
        ['Silero VAD', 'MIT', 'Android, Mac', ['MIT-Silero']],
        ['ONNX Runtime', 'MIT', 'Mac', ['MIT-ONNXRuntime']],
        ['Microsoft Edge WebView2', 'Microsoft', 'Windows', []],
        ['Inter', 'SIL OFL 1.1', 'Web', ['OFL-Inter']],
        ['Outfit', 'SIL OFL 1.1', 'Web', ['OFL-Outfit']],
        ['Poppins', 'SIL OFL 1.1', 'Web', ['OFL-Poppins']],
        ['Plus Jakarta Sans', 'SIL OFL 1.1', 'Web', []],
        ['Twemoji', 'CC BY 4.0', 'Web', []]
    ];
    function sobre() {
        var page = el('main', 'fp-sobre'); page.setAttribute('data-fp', 'sobre');
        page.appendChild(el('h1', null, FP.t('Sobre e licenças')));
        page.appendChild(el('p', null, FP.t('O FramePlay é um leitor: não aloja nem fornece filmes, séries ou fontes. O que vês vem dos addons que juntares.')));
        page.appendChild(el('p', null, FP.t('O FramePlay é software livre, distribuído sob a licença GPL versão 2. Toca num componente para ler a licença.')));
        page.appendChild(el('h2', null, FP.t('Componentes')));
        LIC.forEach(function (l) {
            var b = el('button', 'fp-sobre-item'); b.type = 'button'; b.appendChild(el('b', null, l[0])); b.appendChild(el('span', null, l[1] + ' · ' + l[2]));
            var box = el('div'); box.hidden = true;
            b.setAttribute('aria-expanded', 'false');
            b.addEventListener('click', function () {
                if (!l[3].length) return;
                box.hidden = !box.hidden; b.setAttribute('aria-expanded', box.hidden ? 'false' : 'true');
                if (box.firstChild) return;
                l[3].forEach(function (f) {
                    var pre = el('pre', 'fp-sobre-txt', '…'); box.appendChild(pre);
                    FP.fetch('licencas/' + f + '.txt', { timeout: 10000 }).then(function (r) { return r.ok ? r.text() : ''; }).then(function (s) { pre.textContent = s || f; }, function () { pre.textContent = f; });
                });
            });
            page.appendChild(b); page.appendChild(box);
        });
        return { el: page };
    }

    // o cartão nas Definições, sem mexer no v-settings.js
    function card(view) {
        var g = el('div', 'fp-sa-grid'), c = el('button', 'fp-sa-card fp-sa-act'), ic = el('span', 'fp-sa-ic');
        c.type = 'button'; c.setAttribute('data-fp', 'set-sobre');
        ic.appendChild(FP.line('list')); c.appendChild(ic); c.appendChild(el('span', 'fp-sa-t', FP.t('Sobre e licenças'))); c.appendChild(el('span', 'fp-sa-d', FP.t('O código que a app usa e as suas condições.')));
        c.addEventListener('click', function () { FP.router.go('#/sobre'); });
        g.appendChild(c); view.el.appendChild(g);
        return view;
    }
    var add = FP.router.add;
    FP.router.add = function (name, fn) { add(name, name !== 'settings' ? fn : function (a) { var v = fn(a); return v && v.el ? card(v) : v; }); };
    add('sobre', sobre);
})(window);
