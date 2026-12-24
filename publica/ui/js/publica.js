// Edição pública: «Sobre e licenças» (#/sobre, com o cartão nas Definições) e os textos novos nas outras línguas.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;

    // ---------- textos ----------
    var K = ['Sobre e licenças', 'O código que a app usa e as suas condições.', 'Componentes', 'Géneros', 'Tudo', 'Novidades', 'Ainda não tens addons', 'A app não traz filmes, séries nem fontes. Junta os teus addons para começares.',
        'Inicia sessão e junta os teus addons. A app não traz filmes, séries nem fontes.', 'Juntar um addon', 'Sem catálogos', 'Os teus addons não têm catálogos para mostrar aqui. Podes usar a pesquisa ou juntar um addon com catálogos.',
        'Ver os addons', 'Os teus addons não responderam com nenhum título.', 'Não foi possível ler os teus addons.', 'O FramePlay é um leitor: não aloja nem fornece filmes, séries ou fontes. O que vês vem dos addons que juntares.',
        'O FramePlay é software livre, distribuído sob a licença GPL versão 2. Toca num componente para ler a licença.', 'Verifica os teus addons.',
        'As contas ainda não estão abertas', 'Esta é uma versão de teste. A entrada vai ser só por convite.', 'Edição pública de teste', 'Termos de Serviço do YouTube',
        'Eu', 'Neste aparelho', 'Sincronizar com uma conta', 'Um addon é um serviço à parte, feito por terceiros, que dá à app catálogos, fichas, fontes ou legendas. A app não traz nenhum.', 'Copia o endereço do addon (termina em manifest.json).', 'Cola-o aqui em baixo e toca em «Juntar».', 'Os teus addons, a lista e o progresso ficam neste aparelho. Não precisas de conta.', 'Endereço do addon', 'Juntar', 'Os teus addons não dão trailers.', 'Destaque', 'Detalhes'];
    var TR = {
        en: ['About and licences', 'The code the app uses and its terms.', 'Components', 'Genres', 'All', 'New releases', 'You have no addons yet', 'The app comes with no films, series or sources. Add your addons to get started.',
            'Sign in and add your addons. The app comes with no films, series or sources.', 'Add an addon', 'No catalogues', 'Your addons have no catalogues to show here. You can use search or add an addon with catalogues.',
            'View addons', 'Your addons did not return any titles.', 'Your addons could not be read.', 'FramePlay is a player: it does not host or provide films, series or sources. What you watch comes from the addons you add.',
            'FramePlay is free software, distributed under the GPL version 2 licence. Tap a component to read its licence.', 'Check your addons.', 'Accounts are not open yet', 'This is a test version. Sign-up will be by invitation only.', 'Public test edition', 'YouTube Terms of Service', 'Me', 'On this device', 'Sync with an account', 'An addon is a separate service, made by third parties, that gives the app catalogues, details, sources or subtitles. The app includes none.', 'Copy the addon address (it ends in manifest.json).', 'Paste it below and tap “Add”.', 'Your addons, list and progress stay on this device. You do not need an account.', 'Addon address', 'Add', 'Your addons provide no trailers.', 'Featured', 'Details'],
        es: ['Acerca de y licencias', 'El código que usa la app y sus condiciones.', 'Componentes', 'Géneros', 'Todo', 'Novedades', 'Todavía no tienes addons', 'La app no trae películas, series ni fuentes. Añade tus addons para empezar.',
            'Inicia sesión y añade tus addons. La app no trae películas, series ni fuentes.', 'Añadir un addon', 'Sin catálogos', 'Tus addons no tienen catálogos para mostrar aquí. Puedes usar la búsqueda o añadir un addon con catálogos.',
            'Ver los addons', 'Tus addons no devolvieron ningún título.', 'No se pudieron leer tus addons.', 'FramePlay es un reproductor: no aloja ni ofrece películas, series ni fuentes. Lo que ves viene de los addons que añadas.',
            'FramePlay es software libre, distribuido bajo la licencia GPL versión 2. Toca un componente para leer su licencia.', 'Revisa tus addons.', 'Las cuentas todavía no están abiertas', 'Esta es una versión de prueba. La entrada será solo por invitación.', 'Edición pública de prueba', 'Términos del servicio de YouTube', 'Yo', 'En este dispositivo', 'Sincronizar con una cuenta', 'Un addon es un servicio aparte, hecho por terceros, que da a la app catálogos, fichas, fuentes o subtítulos. La app no trae ninguno.', 'Copia la dirección del addon (termina en manifest.json).', 'Pégala abajo y toca «Añadir».', 'Tus addons, la lista y el progreso se quedan en este dispositivo. No necesitas cuenta.', 'Dirección del addon', 'Añadir', 'Tus addons no dan tráilers.', 'Destacado', 'Detalles'],
        fr: ['À propos et licences', 'Le code utilisé par l’application et ses conditions.', 'Composants', 'Genres', 'Tout', 'Nouveautés', 'Vous n’avez pas encore d’addons', 'L’application ne contient ni films, ni séries, ni sources. Ajoutez vos addons pour commencer.',
            'Connectez-vous et ajoutez vos addons. L’application ne contient ni films, ni séries, ni sources.', 'Ajouter un addon', 'Aucun catalogue', 'Vos addons n’ont aucun catalogue à afficher ici. Utilisez la recherche ou ajoutez un addon avec des catalogues.',
            'Voir les addons', 'Vos addons n’ont renvoyé aucun titre.', 'Impossible de lire vos addons.', 'FramePlay est un lecteur : il n’héberge ni ne fournit de films, de séries ou de sources. Ce que vous regardez vient des addons que vous ajoutez.',
            'FramePlay est un logiciel libre, distribué sous la licence GPL version 2. Touchez un composant pour lire sa licence.', 'Vérifiez vos addons.', 'Les comptes ne sont pas encore ouverts', 'Ceci est une version de test. L’accès se fera uniquement sur invitation.', 'Édition publique de test', 'Conditions d’utilisation de YouTube', 'Moi', 'Sur cet appareil', 'Synchroniser avec un compte', 'Un addon est un service à part, créé par des tiers, qui fournit à l’application des catalogues, des fiches, des sources ou des sous-titres. L’application n’en contient aucun.', 'Copiez l’adresse de l’addon (elle finit par manifest.json).', 'Collez-la ci-dessous et touchez « Ajouter ».', 'Vos addons, votre liste et votre progression restent sur cet appareil. Aucun compte nécessaire.', 'Adresse de l’addon', 'Ajouter', 'Vos addons ne fournissent aucune bande-annonce.', 'À la une', 'Détails'],
        de: ['Info und Lizenzen', 'Der Code, den die App verwendet, und seine Bedingungen.', 'Komponenten', 'Genres', 'Alle', 'Neuheiten', 'Du hast noch keine Addons', 'Die App enthält keine Filme, Serien oder Quellen. Füge deine Addons hinzu, um loszulegen.',
            'Melde dich an und füge deine Addons hinzu. Die App enthält keine Filme, Serien oder Quellen.', 'Addon hinzufügen', 'Keine Kataloge', 'Deine Addons haben hier keine Kataloge. Nutze die Suche oder füge ein Addon mit Katalogen hinzu.',
            'Addons ansehen', 'Deine Addons haben keine Titel geliefert.', 'Deine Addons konnten nicht gelesen werden.', 'FramePlay ist ein Player: Er hostet oder liefert keine Filme, Serien oder Quellen. Was du siehst, kommt von den Addons, die du hinzufügst.',
            'FramePlay ist freie Software unter der Lizenz GPL Version 2. Tippe auf eine Komponente, um ihre Lizenz zu lesen.', 'Prüfe deine Addons.', 'Konten sind noch nicht freigeschaltet', 'Dies ist eine Testversion. Der Zugang wird nur auf Einladung möglich sein.', 'Öffentliche Testausgabe', 'YouTube-Nutzungsbedingungen', 'Ich', 'Auf diesem Gerät', 'Mit einem Konto synchronisieren', 'Ein Addon ist ein eigener Dienst von Dritten, der der App Kataloge, Infos, Quellen oder Untertitel liefert. Die App enthält keines.', 'Kopiere die Adresse des Addons (sie endet auf manifest.json).', 'Füge sie unten ein und tippe auf „Hinzufügen“.', 'Deine Addons, Liste und Fortschritt bleiben auf diesem Gerät. Du brauchst kein Konto.', 'Adresse des Addons', 'Hinzufügen', 'Deine Addons liefern keine Trailer.', 'Im Fokus', 'Details']
    };
    // textos dos ecrãs da barra, do menu, dos addons e do «Mais tarde»: [en, es, fr, de]
    var ECRAS = {
        'Menu': ['Menu', 'Menú', 'Menu', 'Menü'],
        'e': ['and', 'y', 'et', 'und'],
        'fontes de vídeo': ['video sources', 'fuentes de vídeo', 'des sources vidéo', 'Videoquellen'],
        'legendas': ['subtitles', 'subtítulos', 'des sous-titres', 'Untertitel'],
        'catálogos': ['catalogues', 'catálogos', 'des catalogues', 'Kataloge'],
        'fichas': ['details', 'fichas', 'des fiches', 'Infos'],
        'filmes': ['films', 'películas', 'les films', 'Filme'],
        'séries': ['series', 'series', 'les séries', 'Serien'],
        'anime': ['anime', 'anime', 'les animes', 'Anime'],
        'Sem funções que a app use.': ['No features the app can use.', 'Sin funciones que la app use.', 'Aucune fonction utilisable par l’application.', 'Keine Funktionen, die die App nutzt.'],
        'Traz {que} para {tipos}.': ['Brings {que} for {tipos}.', 'Trae {que} para {tipos}.', 'Apporte {que} pour {tipos}.', 'Liefert {que} für {tipos}.'],
        'Traz {que}.': ['Brings {que}.', 'Trae {que}.', 'Apporte {que}.', 'Liefert {que}.'],
        'Catálogos': ['Catalogues', 'Catálogos', 'Catalogues', 'Kataloge'],
        'Fichas': ['Details', 'Fichas', 'Fiches', 'Infos'],
        'Ler': ['Read', 'Leer', 'Lire', 'Lesen'],
        'O endereço pode levar chaves pessoais. Não o partilhes.': ['The address may carry personal keys. Do not share it.', 'La dirección puede llevar claves personales. No la compartas.', 'L’adresse peut contenir des clés personnelles. Ne la partagez pas.', 'Die Adresse kann persönliche Schlüssel enthalten. Gib sie nicht weiter.'],
        'Cola o endereço do addon. Antes de o juntares vês o que ele faz.': ['Paste the addon address. You see what it does before adding it.', 'Pega la dirección del addon. Verás lo que hace antes de añadirlo.', 'Collez l’adresse de l’addon. Vous verrez ce qu’il fait avant de l’ajouter.', 'Füge die Addon-Adresse ein. Du siehst, was es macht, bevor du es hinzufügst.'],
        'Este addon tem de ser configurado primeiro.': ['This addon has to be configured first.', 'Primero hay que configurar este addon.', 'Cet addon doit d’abord être configuré.', 'Dieses Addon muss zuerst eingerichtet werden.'],
        'Addon juntado': ['Addon added', 'Addon añadido', 'Addon ajouté', 'Addon hinzugefügt'],
        'Remover {nome}?': ['Remove {nome}?', '¿Quitar {nome}?', 'Supprimer {nome} ?', '{nome} entfernen?'],
        'Sai da conta e deixa de aparecer em todos os teus aparelhos.': ['It leaves your account and disappears from all your devices.', 'Se quita de la cuenta y deja de aparecer en todos tus dispositivos.', 'Il quitte le compte et disparaît de tous vos appareils.', 'Es wird aus dem Konto entfernt und verschwindet von allen Geräten.'],
        'Configurar {nome}': ['Configure {nome}', 'Configurar {nome}', 'Configurer {nome}', '{nome} einrichten'],
        'Abre a página do addon e escolhe as opções.': ['Open the addon page and choose the options.', 'Abre la página del addon y elige las opciones.', 'Ouvrez la page de l’addon et choisissez les options.', 'Öffne die Addon-Seite und wähle die Optionen.'],
        'No fim, copia o endereço novo que a página te der.': ['Then copy the new address the page gives you.', 'Al final, copia la dirección nueva que te dé la página.', 'Ensuite, copiez la nouvelle adresse donnée par la page.', 'Kopiere danach die neue Adresse von der Seite.'],
        'Endereço novo': ['New address', 'Dirección nueva', 'Nouvelle adresse', 'Neue Adresse'],
        'Cola-o aqui e guarda. O antigo é substituído no mesmo lugar.': ['Paste it here and save. It replaces the old one in the same place.', 'Pégala aquí y guarda. Sustituye a la antigua en el mismo sitio.', 'Collez-la ici et enregistrez. Elle remplace l’ancienne au même endroit.', 'Hier einfügen und speichern. Sie ersetzt die alte an derselben Stelle.'],
        'Guardar': ['Save', 'Guardar', 'Enregistrer', 'Speichern'],
        'Esse addon já está instalado.': ['That addon is already installed.', 'Ese addon ya está instalado.', 'Cet addon est déjà installé.', 'Dieses Addon ist schon installiert.'],
        'Subir': ['Move up', 'Subir', 'Monter', 'Nach oben'],
        'Descer': ['Move down', 'Bajar', 'Descendre', 'Nach unten'],
        'Configurar': ['Configure', 'Configurar', 'Configurer', 'Einrichten'],
        'A responder · {s} s': ['Responding · {s} s', 'Responde · {s} s', 'Répond · {s} s', 'Antwortet · {s} s'],
        'Lento · {s} s': ['Slow · {s} s', 'Lento · {s} s', 'Lent · {s} s', 'Langsam · {s} s'],
        'Ainda não testaste os addons.': ['You have not tested the addons yet.', 'Todavía no has probado los addons.', 'Vous n’avez pas encore testé les addons.', 'Du hast die Addons noch nicht getestet.'],
        '{n} lento': ['{n} slow', '{n} lento', '{n} lent', '{n} langsam'],
        '{n} lentos': ['{n} slow', '{n} lentos', '{n} lents', '{n} langsam'],
        'Voltar a juntar': ['Add again', 'Volver a añadir', 'Ajouter de nouveau', 'Erneut hinzufügen'],
        'Ainda não tens addons. A app não traz nenhum: junta o primeiro com o endereço dele.': ['You have no addons yet. The app comes with none: add the first one with its address.', 'Todavía no tienes addons. La app no trae ninguno: añade el primero con su dirección.', 'Vous n’avez pas encore d’addons. L’application n’en contient aucun : ajoutez le premier avec son adresse.', 'Du hast noch keine Addons. Die App bringt keine mit: füge das erste mit seiner Adresse hinzu.'],
        'Nenhum dos teus addons faz isto.': ['None of your addons does this.', 'Ninguno de tus addons hace esto.', 'Aucun de vos addons ne fait cela.', 'Keines deiner Addons kann das.'],
        'Ver todos': ['See all', 'Ver todos', 'Voir tout', 'Alle ansehen'],
        'Juntados há pouco': ['Recently added', 'Añadidos hace poco', 'Ajoutés récemment', 'Kürzlich hinzugefügt'],
        'Título': ['Title', 'Título', 'Titre', 'Titel'],
        'Filtrar': ['Filter', 'Filtrar', 'Filtrer', 'Filtern'],
        'Ordenar': ['Sort', 'Ordenar', 'Trier', 'Sortieren'],
        'Selecionar tudo': ['Select all', 'Seleccionar todo', 'Tout sélectionner', 'Alles auswählen'],
        'Marcado como visto': ['Marked as watched', 'Marcado como visto', 'Marqué comme vu', 'Als gesehen markiert'],
        '{n} marcados como vistos': ['{n} marked as watched', '{n} marcados como vistos', '{n} marqués comme vus', '{n} als gesehen markiert'],
        'Removido de Mais tarde': ['Removed from Watch later', 'Quitado de Ver más tarde', 'Retiré de À voir plus tard', 'Aus „Später ansehen“ entfernt'],
        '{n} removidos de Mais tarde': ['{n} removed from Watch later', '{n} quitados de Ver más tarde', '{n} retirés de À voir plus tard', '{n} aus „Später ansehen“ entfernt'],
        'Marcar como visto': ['Mark as watched', 'Marcar como visto', 'Marquer comme vu', 'Als gesehen markieren'],
        'Seleção': ['Selection', 'Selección', 'Sélection', 'Auswahl'],
        'Visto': ['Watched', 'Visto', 'Vu', 'Gesehen'],
        'Sair da seleção': ['Leave selection', 'Salir de la selección', 'Quitter la sélection', 'Auswahl beenden'],
        'Série': ['Series', 'Serie', 'Série', 'Serie'],
        'T{t} · {a} de {b} vistos': ['S{t} · {a} of {b} watched', 'T{t} · {a} de {b} vistos', 'S{t} · {a} sur {b} vus', 'S{t} · {a} von {b} gesehen'],
        'Mais ações: {nome}': ['More actions: {nome}', 'Más acciones: {nome}', 'Plus d’actions : {nome}', 'Weitere Aktionen: {nome}'],
        'Concluir': ['Done', 'Listo', 'Terminé', 'Fertig'],
        'Sem ligação': ['No connection', 'Sin conexión', 'Pas de connexion', 'Keine Verbindung'],
        'Não foi possível ler a tua lista.': ['Your list could not be read.', 'No se pudo leer tu lista.', 'Impossible de lire votre liste.', 'Deine Liste konnte nicht gelesen werden.'],
        '{n} selecionados': ['{n} selected', '{n} seleccionados', '{n} sélectionnés', '{n} ausgewählt'],
        'Limpar seleção': ['Clear selection', 'Borrar selección', 'Effacer la sélection', 'Auswahl aufheben'],
        'Guarda para ver mais tarde': ['Save to watch later', 'Guarda para ver más tarde', 'Enregistrez pour plus tard', 'Für später speichern'],
        'Na ficha de um filme ou de uma série, toca em «Mais tarde». Fica aqui até o veres.': ['On a film or series page, tap “Watch later”. It stays here until you watch it.', 'En la ficha de una película o serie, toca «Ver más tarde». Se queda aquí hasta que la veas.', 'Sur la fiche d’un film ou d’une série, touchez « Plus tard ». Il reste ici jusqu’à ce que vous le regardiez.', 'Tippe auf der Seite eines Films oder einer Serie auf „Später“. Es bleibt hier, bis du es ansiehst.'],
        'Procurar um título': ['Find a title', 'Buscar un título', 'Chercher un titre', 'Titel suchen'],
        'Nada com este filtro': ['Nothing with this filter', 'Nada con este filtro', 'Rien avec ce filtre', 'Nichts mit diesem Filter'],
        'Não tens filmes guardados.': ['You have no saved films.', 'No tienes películas guardadas.', 'Vous n’avez aucun film enregistré.', 'Du hast keine Filme gespeichert.'],
        'Não tens séries guardadas.': ['You have no saved series.', 'No tienes series guardadas.', 'Vous n’avez aucune série enregistrée.', 'Du hast keine Serien gespeichert.'],
        'Sem resultados': ['No results', 'Sin resultados', 'Aucun résultat', 'Keine Ergebnisse']
    };
    var t0 = FP.t;
    var APT = {
        'Este addon já está neste aparelho.': { en: 'This addon is already on this device.', es: 'Este addon ya está en este dispositivo.', fr: 'Cet addon est déjà sur cet appareil.', de: 'Dieses Addon ist bereits auf diesem Gerät.' },
        'Protegido: não se pode remover': { en: 'Protected: it cannot be removed', es: 'Protegido: no se puede quitar', fr: 'Protégé : impossible à supprimer', de: 'Geschützt: kann nicht entfernt werden' },
        'Sai deste aparelho.': { en: 'It is removed from this device.', es: 'Se quita de este dispositivo.', fr: 'Il est retiré de cet appareil.', de: 'Es wird von diesem Gerät entfernt.' },
        'Voltou a este aparelho': { en: 'Back on this device', es: 'Vuelve a estar en este dispositivo', fr: 'De retour sur cet appareil', de: 'Wieder auf diesem Gerät' },
        'Entrar com código': { en: 'Sign in with a code', es: 'Entrar con código', fr: 'Se connecter avec un code', de: 'Mit Code anmelden' },
        'Escreve ou cola o código que te deram.': { en: 'Type or paste the code you were given.', es: 'Escribe o pega el código que te dieron.', fr: 'Saisissez ou collez le code reçu.', de: 'Gib den erhaltenen Code ein oder füge ihn ein.' },
        'Código': { en: 'Code', es: 'Código', fr: 'Code', de: 'Code' },
        'O código tem 12 letras e números.': { en: 'The code has 12 letters and numbers.', es: 'El código tiene 12 letras y números.', fr: 'Le code comporte 12 lettres et chiffres.', de: 'Der Code hat 12 Buchstaben und Zahlen.' }
    };
    FP.t = function (k, v) {
        var x = APT[k]; if (x && x[FP.lang()]) return t0(x[FP.lang()], v);
        var e = ECRAS[k], j = ['en', 'es', 'fr', 'de'].indexOf(FP.lang());
        if (e && j >= 0 && t0(k) === k) return t0(e[j], v);
        var l = TR[FP.lang()], i = l ? K.indexOf(k) : -1; return t0(i >= 0 ? l[i] : k, v);
    };

    // géneros dos catálogos dos addons (vêm em inglês): pt, en, es, fr, de; os desconhecidos ficam como vêm
    var GEN = {
        'Action': ['Ação', 'Action', 'Acción', 'Action', 'Action'],
        'Adventure': ['Aventura', 'Adventure', 'Aventura', 'Aventure', 'Abenteuer'],
        'Animation': ['Animação', 'Animation', 'Animación', 'Animation', 'Animation'],
        'Anime': ['Anime', 'Anime', 'Anime', 'Anime', 'Anime'],
        'Biography': ['Biografia', 'Biography', 'Biografía', 'Biographie', 'Biografie'],
        'Comedy': ['Comédia', 'Comedy', 'Comedia', 'Comédie', 'Komödie'],
        'Crime': ['Crime', 'Crime', 'Crimen', 'Crime', 'Krimi'],
        'Documentary': ['Documentário', 'Documentary', 'Documental', 'Documentaire', 'Dokumentarfilm'],
        'Drama': ['Drama', 'Drama', 'Drama', 'Drame', 'Drama'],
        'Family': ['Família', 'Family', 'Familia', 'Famille', 'Familie'],
        'Fantasy': ['Fantasia', 'Fantasy', 'Fantasía', 'Fantastique', 'Fantasy'],
        'History': ['História', 'History', 'Historia', 'Histoire', 'Geschichte'],
        'Horror': ['Terror', 'Horror', 'Terror', 'Horreur', 'Horror'],
        'Kids': ['Infantil', 'Kids', 'Infantil', 'Enfants', 'Kinder'],
        'Music': ['Música', 'Music', 'Música', 'Musique', 'Musik'],
        'Musical': ['Musical', 'Musical', 'Musical', 'Comédie musicale', 'Musical'],
        'Mystery': ['Mistério', 'Mystery', 'Misterio', 'Mystère', 'Mystery'],
        'Reality-TV': ['Reality show', 'Reality TV', 'Telerrealidad', 'Téléréalité', 'Reality-TV'],
        'Reality': ['Reality show', 'Reality', 'Telerrealidad', 'Téléréalité', 'Reality'],
        'Romance': ['Romance', 'Romance', 'Romance', 'Romance', 'Romanze'],
        'Sci-Fi': ['Ficção científica', 'Sci-Fi', 'Ciencia ficción', 'Science-fiction', 'Science-Fiction'],
        'Science Fiction': ['Ficção científica', 'Science Fiction', 'Ciencia ficción', 'Science-fiction', 'Science-Fiction'],
        'Short': ['Curtas', 'Short', 'Cortos', 'Courts métrages', 'Kurzfilm'],
        'Sport': ['Desporto', 'Sport', 'Deporte', 'Sport', 'Sport'],
        'Thriller': ['Thriller', 'Thriller', 'Suspense', 'Thriller', 'Thriller'],
        'War': ['Guerra', 'War', 'Guerra', 'Guerre', 'Krieg'],
        'Western': ['Western', 'Western', 'Western', 'Western', 'Western']
    };
    FP.genre = function (g) { var r = GEN[g]; return r ? r[['pt', 'en', 'es', 'fr', 'de'].indexOf(FP.lang())] || g : g; };

    // ---------- licenças: [componente, licença, onde é usado, ficheiros de texto em licencas/] ----------
    var LIC = [
        ['FramePlay (deriva do Stremio Web)', 'GPL 2.0', 'Android, Web', ['GPL-2.0']],
        ['libVLC', 'LGPL 2.1+', 'Android', ['LGPL-2.1']],
        ['Media3 ExoPlayer, AndroidX RecyclerView, AndroidX WebKit', 'Apache 2.0', 'Android', ['Apache-2.0']],
        ['Glide', 'BSD, MIT, Apache 2.0', 'Android', ['Apache-2.0', 'Glide']],
        ['Bergamot', 'MPL 2.0', 'Android', ['MPL-2.0']],
        ['Marian', 'MIT', 'Android', ['MIT-Marian']],
        ['SentencePiece', 'Apache 2.0', 'Android', ['Apache-2.0']],
        ['Modelo de tradução do Firefox Translations', 'MPL 2.0', 'Android', ['MPL-2.0']],
        ['Silero VAD', 'MIT', 'Android', ['MIT-Silero']],
                ['Inter', 'SIL OFL 1.1', 'Web', ['OFL-Inter']],
        ['Outfit', 'SIL OFL 1.1', 'Web', ['OFL-Outfit']],
        ['Poppins', 'SIL OFL 1.1', 'Web', ['OFL-Poppins']],
        ['Plus Jakarta Sans', 'SIL OFL 1.1', 'Web', ['OFL-PlusJakartaSans']],
        ['Twemoji', 'CC BY 4.0', 'Web', ['CC-BY-4.0']]
    ];
    function sobre() {
        var page = el('main', 'fp-sobre'); page.setAttribute('data-fp', 'sobre');
        page.appendChild(el('p', null, FP.t('O FramePlay é um leitor: não aloja nem fornece filmes, séries ou fontes. O que vês vem dos addons que juntares.')));
        page.appendChild(el('p', null, FP.t('O FramePlay é software livre, distribuído sob a licença GPL versão 2. Toca num componente para ler a licença.')));
        page.appendChild(el('p', 'fp-sobre-teste', FP.t('Edição pública de teste')));
        // atribuição pedida pelo TMDB, só com o nosso servidor das fichas ligado (o texto é o deles, em inglês; o logótipo oficial falta juntar)
        if (FP.TMDB_URL) page.appendChild(el('p', null, 'This product uses the TMDB API but is not endorsed or certified by TMDB.'));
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
        return { el: page, route: 'settings' };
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
    // sem servidor de contas, «entrar» diz que ainda não estão abertas (sem mexer no v-login.js)
    function fechadas() {
        var page = el('main', 'fp-pub-empty'); page.setAttribute('data-fp', 'pub-contas');
        page.appendChild(el('h2', 'fp-pub-empty-t', FP.t('As contas ainda não estão abertas')));
        page.appendChild(el('p', 'fp-pub-empty-s', FP.t('Esta é uma versão de teste. A entrada vai ser só por convite.')));
        var b = el('button', 'fp-pub-btn', FP.t('Sobre e licenças')); b.type = 'button'; b.addEventListener('click', function () { FP.router.go('#/sobre'); }); page.appendChild(b);
        return { el: page };
    }
    var add = FP.router.add;
    FP.router.add = function (name, fn) {
        if (name === 'login' && !FP.API_BASE) return add(name, fechadas);
        add(name, name !== 'settings' ? fn : function (a) { var v = fn(a); return v && v.el ? card(v) : v; });
    };
    add('sobre', sobre);

    // ---------- fichas: o nosso servidor do TMDB (se ligado), os addons da pessoa que dão fichas e, sem nada disso, o que o catálogo já trouxe ----------
    function donos(type, id) {
        return ((FP.store && FP.store.addons) || []).filter(function (a) { return /^https?:/.test(FP.addons.base(a)) && FP.addons.serves(a, 'meta', type, id); });
    }
    FP.metaBase = function () {
        var l = ((FP.store && FP.store.addons) || []).filter(function (a) { var r = (a.manifest && a.manifest.resources) || []; return r.some(function (x) { return x === 'meta' || (x && x.name === 'meta'); }); });
        return l.length ? FP.addons.base(l[0]) : '';
    };
    var cache = {};
    FP.addons.meta = function (type, id) {
        // quem abre logo na ficha chega antes da lista de addons: espera por ela
        if (FP.store && FP.store.addons === null && FP.store.addonsNow) {
            var segue = function () { if (FP.store.addons === null) FP.store.addons = []; return FP.addons.meta(type, id); };
            return FP.store.addonsNow().then(segue, function () { return Promise.reject(new Error('sem ficha')); });
        }
        var k = type + '/' + id, path = '/meta/' + encodeURIComponent(type) + '/' + encodeURIComponent(id);
        if (cache[k]) return Promise.resolve(cache[k]);
        var urls = donos(type, id).map(function (a) { return FP.addons.base(a) + path + '.json'; });
        if (FP.TMDB_URL) urls.unshift(FP.TMDB_URL + path + '.json?lang=' + FP.lang());
        function tenta(i) {
            if (i >= urls.length) {
                var h = FP.hint && FP.hint[id];
                return h ? Promise.resolve(Object.assign({ videos: [] }, h)) : Promise.reject(new Error('sem ficha'));
            }
            return FP.fetchJSON(urls[i], { timeout: 7000, credentials: 'omit' }).then(function (d) { if (!d || !d.meta) throw new Error('sem ficha'); cache[k] = d.meta; return d.meta; }).catch(function () { return tenta(i + 1); });
        }
        return tenta(0);
    };

    // ---------- catálogos dos addons da pessoa (um só pedido por catálogo, partilhado pelo Início, Surpresa e Trailers) ----------
    function catalogos(addons) {
        var out = [];
        (addons || []).forEach(function (a) {
            var base = FP.addons.base(a);
            if (!/^https?:/.test(base)) return;
            ((a.manifest && a.manifest.catalogs) || []).forEach(function (c) {
                if (!c || !c.type || !c.id || (c.extraRequired && c.extraRequired.length)) return;
                var extra = c.extra || [];
                if (extra.some(function (x) { return x.isRequired; })) return;
                var g = extra.filter(function (x) { return x.name === 'genre'; })[0];
                out.push({ url: base + '/catalog/' + encodeURIComponent(c.type) + '/' + encodeURIComponent(c.id), type: c.type, name: c.name || c.id, addon: FP.addons.nameOf(a), genres: (g && g.options) || [] });
            });
        });
        return out;
    }
    var pedidos = {};
    function pede(c, genre) {
        var url = c.url + (genre ? '/genre=' + encodeURIComponent(genre) : '') + '.json';
        var p = pedidos[url];
        if (p && Date.now() - p.t < 10 * 60 * 1000) return p.v;
        var v = FP.fetchJSON(url, { timeout: 10000, credentials: 'omit' }).then(function (d) {
            return ((d && d.metas) || []).filter(function (m) { return m && m.id && m.name; }).slice(0, 30).map(function (m) { return Object.assign({}, m, { type: m.type || c.type }); });
        }, function () { delete pedidos[url]; return []; });
        pedidos[url] = { t: Date.now(), v: v };
        return v;
    }
    function meus() { return catalogos(FP.store.addons).slice(0, 12); }
    function todos() { return FP.store.addonsNow().then(function () { return Promise.all(meus().map(function (c) { return pede(c, ''); })); }).then(function (l) { return [].concat.apply([], l); }); }
    function trailerDe(m) {
        var l = m.trailerStreams || [], t = l.filter(function (x) { return x && x.lang === FP.lang(); })[0] || l[0];
        var id = (t && (t.ytId || t.yt)) || ((m.trailers || [])[0] || {}).source;
        return /^[A-Za-z0-9_-]{6,20}$/.test(String(id || '')) ? String(id) : '';
    }
    function trailers() {
        return todos().then(function (metas) {
            var visto = {}, l = metas.filter(function (m) { if (visto[m.id]) return false; visto[m.id] = 1; return true; }).slice(0, 24);
            return Promise.all(l.map(function (m) {
                var ja = trailerDe(m);
                return (ja ? Promise.resolve(m) : FP.addons.meta(m.type, m.id).catch(function () { return null; })).then(function (f) {
                    var yt = ja || (f && trailerDe(f));
                    return yt ? { yt: yt, name: m.name, image: (f && f.background) || m.background || m.poster || '' } : null;
                });
            })).then(function (r) { return r.filter(Boolean); });
        });
    }
    FP.pub = {
        catalogs: meus, fetch: pede, all: todos, trailers: trailers,
        // o que a «Surpresa» pede: títulos de um tipo e, se o catálogo o permitir, de um género
        byGenre: function (type, genre) {
            var l = meus().filter(function (c) { return c.type === type && (!genre || c.genres.indexOf(genre) >= 0); });
            if (!l.length) l = meus().filter(function (c) { return c.type === type; }), genre = '';
            return Promise.all(l.slice(0, 3).map(function (c) { return pede(c, genre); })).then(function (r) { var all = [].concat.apply([], r); return all.length ? all : null; });
        },
        // «Trailers» só aparece (menu e botão do Mac) quando há mesmo trailers
        probe: function () {
            return trailers().then(function (l) { FP.trailers = l.length ? FP.pubTrailers : undefined; return l.length > 0; }, function () { return false; });
        }
    };
})(window);
