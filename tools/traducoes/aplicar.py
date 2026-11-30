#!/usr/bin/env python3
"""Corrige no bundle do site (9f99.../scripts/main.js) as frases que ficaram em inglês ou com o nome antigo ("Home") no dicionário português.

O dicionário vive dentro do main.js compilado, como um JSON.parse('...'). Este script troca só os pares "CHAVE":"valor antigo" -> "valor novo"
dentro desse bloco, e só se o valor antigo for exatamente o esperado (se o bundle mudar, a troca é saltada e fica registada).

Também tira do bundle o que ainda apontava para os serviços do Stremio (links das Configurações, do menu, das fichas, trailers, e-mails e endereços
dentro dos textos): ver CODIGO (trocas no código) e LIMPEZA_TEXTOS (valores dos dicionários). A conta e a biblioteca (api.strem.io), os metadados,
as legendas e o motor ficam como estavam. Cada troca exige que o trecho antigo exista uma vez (ou que já tenha sido feita), e no fim confere que
não sobrou nenhum endereço proibido (FALTA_SAIR): se o bundle mudar, o script falha em vez de ficar a meio.
Uso: python3 tools/traducoes/aplicar.py [caminho do main.js]   (a partir da raiz do repositório)
"""
import re, sys, glob

# chave: (valor antigo exato, valor novo). Texto neutro (sem "você"), para servir tanto a quem usa pt-PT como pt-BR; sem aspas nem barras invertidas.
T = {
    'Board': ('Home', 'Início'),
    'STREMIO_TV_NAV_HOME': ('Home', 'Início'),
    'WEBSITE_PAGE_HOME': ('Home', 'Início'),
    'BOARD_CONTINUE_WATCHING': ('Continuar assistindo', 'Continuar a ver'),
    'BOARD_CONTINUE_WATCHING_NOT_LOADED': ('Continuar assistindo não carregado!', 'Continuar a ver não carregou!'),
    'BOARD_CONTINUE_WATCHING_EMPTY': ('Continuar assistindo está vazio!', 'Continuar a ver está vazio!'),
    'BOARD_CONTINUE_WATCHING_LIVE': ('Continuar assistindo TV ao vivo', 'Continuar a ver TV ao vivo'),
    'STREMIO_TV_RESUME_WATCHING': ('Continuar assistindo', 'Continuar a ver'),
    'CONTINUE_WATCHING': ('Continuar assistindo', 'Continuar a ver'),
    'SEARCH_DOWNLOADS': ('Search downloads', 'Pesquisar downloads'),
    'SETTINGS_ACCOUNT_SETTINGS': ('Account settings', 'Configurações da conta'),
    'CONTENT_SETTINGS': ('Content settings', 'Configurações de conteúdo'),
    'CONTENT_SETTINGS_DESCRIPTION': ('Rearrange catalogs effortlessly with drag and drop. Hide or show  any of them on each page they are available.', 'Reorganize os catálogos arrastando e soltando. Oculte ou mostre qualquer um deles em cada página onde estiver disponível.'),
    'CONTENT_SETTINGS_NO_STREAMS_HINT': ('Your Content settings may be hiding available stream sources. Review which sources are enabled or try again later.', 'As configurações de conteúdo podem estar a esconder fontes disponíveis. Confirme quais fontes estão ativas ou tente mais tarde.'),
    'ORGANIZE_CONTENT': ('Organize content', 'Organizar conteúdo'),
    'SETTINGS_SERVER_ADD_URL_PLACEHOLDER': ('Enter URL', 'Introduza o endereço'),
    'SETTINGS_PROFILE_LOCK_TIMEOUT': ('Ask for PIN again after', 'Pedir o PIN de novo depois de'),
    'SETTINGS_SECTION_STREAM_PRESETS': ('Stream Filter Presets', 'Filtros de fontes'),
    'SETTINGS_STREAM_PRESETS_DESCRIPTION': ('You can add multiple filter presets for your streams and activate one for this device. You can activate different presets for each device.', 'Pode criar vários filtros para as fontes e ativar um neste aparelho. Cada aparelho pode ter um filtro diferente.'),
    'SETTINGS_STREAM_PRESETS_CREATE': ('Create New Preset', 'Criar filtro'),
    'SETTINGS_STREAM_PRESETS_NAME': ('Preset Name', 'Nome do filtro'),
    'SETTINGS_STREAM_PRESETS_NAME_PLACEHOLDER': ('Input Preset Name', 'Nome do filtro'),
    'SETTINGS_STREAM_PRESETS_TAGS': ('Add Tags', 'Adicionar etiquetas'),
    'SETTINGS_STREAM_PRESETS_TAGS_PLACEHOLDER': ('Input Tag', 'Etiqueta'),
    'SETTINGS_STREAM_PRESETS_INCLUDE_PLACEHOLDER': ('Input tag to include', 'Etiqueta a incluir'),
    'SETTINGS_STREAM_PRESETS_EXCLUDE_PLACEHOLDER': ('Input tag to exclude', 'Etiqueta a excluir'),
    'SETTINGS_STREAM_PRESETS': ('Your Presets', 'Os seus filtros'),
    'SETTINGS_STREAM_PRESETS_EMPTY': ('No Presets', 'Sem filtros'),
    'SETTINGS_STREAM_PRESETS_DELETE': ('Delete Preset', 'Apagar filtro'),
    'ADDON_WATCH_ACTIVITY_WARNING': ('This addon receives your watch activity: what you play, pause and stop, and what you add to, remove from or mark as watched in your library. Only install it if you trust it.', 'Este addon recebe a atividade de visualização: o que se toca, pausa e para, e o que se adiciona, remove ou marca como visto. Só o instale se confiar nele.'),
    'ADDON_WATCH_ACTIVITY_TRUST': ('I trust this addon with my watch activity', 'Confio neste addon para a minha atividade de visualização'),
    'ADDON_APPLY_FOR_ALL_PROFILES': ('Apply this change to all profiles', 'Aplicar esta alteração a todos os perfis'),
    'ADDON_INSTALL_ALL_PROFILES': ('Install on all profiles', 'Instalar em todos os perfis'),
    'ADDON_UNINSTALL_ALL_PROFILES': ('Uninstall on all profiles', 'Desinstalar de todos os perfis'),
    'LOGIN_SCAN_QR_CODE': ('Scan the QR code or go to', 'Leia o código QR ou abra'),
    'USER_PROFILES_SWITCH_PROFILE': ('Switch Profile', 'Trocar de perfil'),
    'USER_PROFILES_MANAGE_PROFILES': ('Manage Profiles', 'Gerir perfis'),
    'USER_PROFILES_MANAGE_PROFILE_TITLE': ('Manage profile', 'Gerir perfil'),
    'USER_PROFILES_ADD_PROFILE': ('Add profile', 'Adicionar perfil'),
    'USER_PROFILES_ADD_PROFILE_TITLE': ('Add New Profile', 'Novo perfil'),
    'USER_PROFILES_ENTER_PIN': ('Enter 4-digit PIN', 'Introduza o PIN de 4 dígitos'),
    'USER_PROFILES_PIN_MATCH_ERROR': ('PINs do not match', 'Os PINs não coincidem'),
    'USER_PROFILES_DELETE_PROFILE_TITLE': ('Deleting profile {{ name }}', 'A apagar o perfil {{ name }}'),
    'USER_PROFILES_DELETE_PROFILE_TITLE_SHORT': ('Deleting profile', 'A apagar o perfil'),
    'USER_PROFILES_DELETE_CONFIRMATION': ('Are you sure you want to delete this profile?', 'Tem a certeza de que quer apagar este perfil?'),
    'USER_PROFILES_PROFILE_NAME': ('Profile name', 'Nome do perfil'),
    'USER_PROFILES_SELECT_AVATAR': ('Select profile avatar', 'Escolher o avatar do perfil'),
    'USER_PROFILES_GRAVATAR_NOT_FOUND': ('No Gravatar found for this email address', 'Não há Gravatar para este e-mail'),
    'USER_PROFILES_CLONE_ADDONS_DESCRIPTION': ('Choose whether to copy the addons from the Master account for easier setup and then make customizations', 'Escolha se quer copiar os addons da conta principal para facilitar a configuração e depois personalizar'),
    'USER_PROFILES_ALLOW_MANAGE_ADDONS': ('Allow profile to manage addons', 'Permitir que o perfil gira os addons'),
    'USER_PROFILES_SET_PIN_DESCRIPTION': ('Lock the profile with 4-digit code', 'Proteger o perfil com um código de 4 dígitos'),
    'USER_PROFILES_CHANGE_PIN': ('Change the PIN', 'Mudar o PIN'),
    'USER_PROFILES_CHANGE_PIN_DESCRIPTION': ('Choose new 4-digit code', 'Escolha o novo código de 4 dígitos'),
    'USER_PROFILES_REMOVE_PIN': ('Remove PIN', 'Remover o PIN'),
    'USER_PROFILES_DELETE_PROFILE_BUTTON': ('Delete profile', 'Apagar perfil'),
    'USER_PROFILES_SAVE_PROFILE_BUTTON': ('Save profile', 'Guardar perfil'),
    'USER_PROFILES_CREATE_PROFILE_BUTTON': ('Create profile', 'Criar perfil'),
    'USER_PROFILES_NOT_YOU': ('Not you?', 'Não é o seu perfil?'),
    'USER_PROFILES_CUSTOMIZE_ADDONS_CATALOGS': ('Customize addons &amp; catalogs', 'Personalizar addons e catálogos'),
    'USER_PROFILES_ADDONS': ('Profile addons', 'Addons do perfil'),
    'MANAGE_YOUR_PROFILES': ('Manage your profiles', 'Gerir os perfis'),
    'DOWNLOADER_NOT_AVAILABLE': ('Downloads are not available', 'Os downloads não estão disponíveis'),
    'DOWNLOADER_NOT_AVAILABLE_ON_WEB': ('Downloads are not available on Web', 'Os downloads não estão disponíveis na versão web'),
    'NO_DOWNLOADS_IN_PROGRESS': ('No downloads', 'Sem downloads'),
    'STREAMING_SERVER_NOT_READY': ('Streaming server is not ready', 'O servidor de streaming ainda não está pronto'),
    'STREAMING_SERVER_NEEDED': ('Streaming server is needed', 'É preciso um servidor de streaming'),
    'LIVE_TV_NO_CHANNELS': ('No channels were found', 'Nenhum canal encontrado'),
    'DISCOVER_CATALOG_LOAD_ERROR': ('The catalog could not be loaded.', 'Não foi possível carregar o catálogo.'),
    'DISCOVER_NO_CATALOGS': ('No catalogs are available for Discover.', 'Não há catálogos disponíveis para o Descobrir.'),
    'DISCOVER_NO_FILTER_RESULTS': ('No items match the selected filters.', 'Nenhum título corresponde aos filtros escolhidos.'),
    'DISCOVER_LOAD_MORE_ERROR': ('Could not load more results.', 'Não foi possível carregar mais resultados.'),
    'DISCOVER_RELOAD_CATALOG': ('Reload catalog', 'Recarregar o catálogo'),
    'DISCOVER_RELOAD_FROM_FIRST_PAGE': ('Reloading starts again from the first page.', 'Recarregar volta a começar na primeira página.'),
    'PLAYER_NO_CAST_DEVICES_FOUND': ('No cast devices found', 'Nenhum aparelho para transmitir foi encontrado'),
    'PLAYER_COPY_SUBTITLE_URL_SUCCESS': ('Subtitle URL was copied to your clipboard', 'Endereço da legenda copiado'),
    'PLAYER_COPY_SUBTITLE_URL_ERROR': ('Failed to copy subtitle URL', 'Não foi possível copiar o endereço da legenda'),
    'PLAYER_COPY_SUBTITLE_ID_SUCCESS': ('Subtitle ID was copied to your clipboard', 'Código da legenda copiado'),
    'PLAYER_COPY_SUBTITLE_ID_ERROR': ('Failed to copy subtitle ID', 'Não foi possível copiar o código da legenda'),
    'PLAYER_COPY_INFO_HASH_SUCCESS': ('Info hash was copied to your clipboard', 'Hash copiado'),
    'PLAYER_COPY_INFO_HASH_ERROR': ('Failed to copy info hash', 'Não foi possível copiar o hash'),
    'SUBTITLES_LIVE_SYNC_SUBTITLE': ('Choose the line you just heard to sync the subtitles delay:', 'Escolha a frase que acabou de ouvir para acertar o atraso da legenda:'),
}

# só para o dicionário pt-PT (o que o app usa agora): palavras de Portugal e tratamento por "tu", como o resto desse dicionário
T_PT = {
    'SETTINGS_ACCOUNT_SETTINGS': ('Configurações da conta', 'Definições da conta'),
    'WEBSITE_PAGE_HOME': ('Página inicial', 'Início'),
    'SETTINGS_STREAM_PRESETS_DESCRIPTION': ('Pode criar vários filtros para as fontes e ativar um neste aparelho. Cada aparelho pode ter um filtro diferente.', 'Podes criar vários filtros para as fontes e ativar um neste aparelho. Cada aparelho pode ter um filtro diferente.'),
    'SETTINGS_STREAM_PRESETS': ('Os seus filtros', 'Os teus filtros'),
    'STREMIO_TV_ACCESS_CONTENT_SETTINGS': ('Use FramePlay on your Phone or PC to customize content settings.', 'Usa o FramePlay no telemóvel ou no computador para personalizar o conteúdo.'),
}

# os dois dicionários portugueses do bundle (pt-BR é o que o app usa; pt-PT fica pronto caso a língua mude): reconhecidos pelo "Discover"
MARCAS = ['"Discover":"Descobrir"', '"Discover":"Explorar"']

# ---------------------------------------------------------------------------------------------------------------------------------
# Trocas no código do bundle (nome, trecho antigo exato, trecho novo). Idempotente: se o antigo já não existe, a troca conta como feita.
CODIGO = [
    # menu do perfil: sem "Painel do utilizador" (stremio.com/acc-settings)
    ('menu: painel do utilizador',
     ',null!==S.auth?s.createElement("div",{className:B["nav-menu-section"]},s.createElement(N,{className:B["nav-menu-option-container"],title:a("USER_PANEL"),href:"https://www.stremio.com/acc-settings",target:"_blank"},s.createElement("div",{className:B["nav-menu-option-label"]},a("USER_PANEL")))):null)',
     ')'),
    # Configurações: sem Apoio, Código-fonte, Termos, Privacidade (todos para o Stremio)
    ('config: apoio, código-fonte, termos, privacidade',
     'T.default.createElement(A.Link,{label:N("SETTINGS_SUPPORT"),href:"https://stremio.zendesk.com/hc/en-us"}),T.default.createElement(A.Link,{label:N("SETTINGS_SOURCE_CODE"),href:"https://github.com/stremio/stremio-web/tree/".concat("9f991f0e5de35babe83e7d632d2521e8a22855cb")}),T.default.createElement(A.Link,{label:N("TERMS_OF_SERVICE"),href:"https://www.stremio.com/tos"}),T.default.createElement(A.Link,{label:N("PRIVACY_POLICY"),href:"https://www.stremio.com/privacy"}),',
     ''),
    ('config: apagar conta',
     '(null===(o=null==r?void 0:r.auth)||void 0===o?void 0:o.user)&&T.default.createElement(A.Link,{label:N("SETTINGS_ACC_DELETE"),href:"https://stremio.zendesk.com/hc/en-us/articles/360021428911-How-to-delete-my-account"}),',
     ''),
    ('config: mudar palavra-passe',
     '(null===(n=null===(_=null==r?void 0:r.auth)||void 0===_?void 0:_.user)||void 0===n?void 0:n.email)&&T.default.createElement(A.Link,{label:N("SETTINGS_CHANGE_PASSWORD"),href:"https://www.strem.io/reset-password/".concat(r.auth.user.email)}),',
     ''),
    ('config: Trakt (botão)',
     'T.default.createElement(A.Option,{className:R.default["trakt-container"],icon:"trakt",label:N("SETTINGS_TRAKT")},T.default.createElement(I.Button,{className:"button",title:N(f?"LOG_OUT":"SETTINGS_TRAKT_AUTHENTICATE"),disabled:null===r.auth,tabIndex:-1,onClick:v},N(f?"LOG_OUT":"SETTINGS_TRAKT_AUTHENTICATE"))),',
     ''),
    ('config: Trakt (abrir autenticação)',
     '(c.openExternal("https://www.strem.io/trakt/auth/".concat(r.auth.user._id)),h(!0))',
     'h(!1)'),
    # registo: os termos deixam de ser ligações para o Stremio
    ('registo: termos sem ligação', 'href:"https://www.stremio.com/tos",checked:', 'checked:'),
    ('registo: privacidade sem ligação', 'href:"https://www.stremio.com/privacy",checked:', 'checked:'),
    # aviso do servidor local: sem o botão que leva ao instalador do Stremio
    ('aviso do servidor: instalar serviço',
     'T.default.createElement("a",{href:"https://www.stremio.com/download-service",target:"_blank",rel:"noreferrer"},T.default.createElement(I.Button,{className:u.default.action,title:E("SERVICE_INSTALL"),tabIndex:-1},T.default.createElement("div",{className:u.default.label},E("SERVICE_INSTALL")))),',
     ''),
    # ligações externas (IMDb e outras das fichas): abrem direto, sem passar pela página de aviso do Stremio
    ('ficha: ligação IMDb direta',
     'e.set(E,{label:a,href:"https://www.stremio.com/warning#".concat(encodeURIComponent(i))})',
     'e.set(E,{label:a,href:i})'),
    ('ficha: ligações externas diretas',
     'e.get(E).push({label:a,href:"https://www.stremio.com/warning#".concat(encodeURIComponent(i))})',
     'e.get(E).push({label:a,href:i})'),
    ('abrir ligação externa direto (só http/https)',
     'var t=new URL(e).hostname,E=T.WHITELISTED_HOSTS.some(function(e){return t===e||t.endsWith("."+e)})?e:"https://www.stremio.com/warning#".concat(encodeURIComponent(e));window.open(E,"_blank")',
     'var t=new URL(e).protocol,E=/^https?:$/.test(t)?e:"about:blank";window.open(E,"_blank")'),
    ('servidores permitidos sem os do Stremio', 'WHITELISTED_HOSTS:["stremio.com","strem.io","stremio.zendesk.com","google.com",', 'WHITELISTED_HOSTS:["google.com",'),
    # trailers: nada passa pelo yt.strem.io; o player do YouTube usa o endereço de incorporação sem cookies (youtube-nocookie.com)
    ('trailer: o iframe do Stremio nunca é escolhido',
     '"Tizen"===e.platform||"webOS"===e.platform?A(l(s)):A(l(S))', 'A(l(S))'),
    ('trailer: iframe do Stremio inerte', 'd.src="https://yt.strem.io"', 'd.src="about:blank"'),
    ('trailer: incorporação youtube-nocookie',
     'S=new YT.Player(r,{width:"100%",height:"100%",playerVars:',
     'S=new YT.Player(r,{host:"https://www.youtube-nocookie.com",width:"100%",height:"100%",playerVars:'),
    # Addons: o nome e a descrição vêm do manifesto de cada addon (ex.: "OpenSubtitles v3 Addon for Stremio"); mostrados com o nome da app
    ('addons: detalhe com o nome da app',
     'E=e.id,o=e.name,S=e.version,s=e.logo,I=e.description,l=e.types,A=e.transportUrl',
     'E=e.id,o=(function(x){return"string"==typeof x?x.replace(/stremio/gi,"FramePlay"):x})(e.name),S=e.version,s=e.logo,I=(function(x){return"string"==typeof x?x.replace(/stremio/gi,"FramePlay"):x})(e.description),l=e.types,A=e.transportUrl'),
    ('addons: lista com o nome da app',
     'E=e.id,i=e.name,r=e.version,I=e.logo,l=e.description,A=e.types,O=e.behaviorHints',
     'E=e.id,i=(function(x){return"string"==typeof x?x.replace(/stremio/gi,"FramePlay"):x})(e.name),r=e.version,I=e.logo,l=(function(x){return"string"==typeof x?x.replace(/stremio/gi,"FramePlay"):x})(e.description),A=e.types,O=e.behaviorHints'),
    # imagem do símbolo
    ('símbolo: novo nome do ficheiro', 'images/stremio_symbol.png', 'images/symbol.png'),
]

# valores dos dicionários (en, pt-BR, pt-PT): chave -> (trechos antigos -> novos), aplicados dentro do valor dessa chave
def _tab(*pares): return list(pares)
LIMPEZA_TEXTOS = {
    'en': {
        'MOBILE_DELETE_FB_ACCOUNT_MESSAGE': [(' please use our user portal at www.stremio.com/login', ' please contact support.')],
        'WEBSITE_P2P_CONTACT': [("You are welcome to <a href=\\'mailto:office@stremio.com\\'>contact us</a>.", 'You are welcome to contact us.')],
        'WEBSITE_WHAT_IS_STREMIO': [('What is stremio?', 'What is FramePlay?')],
        'WEBSITE_CONTRIBUTE_MONETIZE_E': [('addons@stremio.com', 'our support')],
        'STREMIO_TV_WIFI_DETAILS_2': [('stremio-circle', '-')],
        'STREMIO_TV_WIFI_DETAILS_4': [('stremiocircle', '-')],
        'STREMIO_TV_ACCESS_CONTENT_SETTINGS': [(', then scan the QR code or open web.stremio.com', '')],
        'FAQ_08_P2': [('drop us a line at ${1}office@stremio.com${2}, but please make sure', 'please make sure')],
        'FAQ_13_P3': [(' and contact us with your addon idea on ${3}office@stremio.com${4}.', '.')],
        'FAQ_18_P3': [(' and contact us with your addon idea on ${3}office@stremio.com${4}.', '.')],
        'FAQ_14_P2': [('the stremio-addons module', 'the addons module')],
        'FAQ_15_P2': [("If you\\'re curious to see an Alpha, you can see it here: ${1}alpha4.strem.io${2}. Keep in mind streaming is disabled on this alpha. ", '')],
        'FAQ_16_P3': [(' by sending your TV brand and model information at ${1}office@stremio.com${2}.', ' by sending us your TV brand and model.')],
    },
    'br': {
        'MOBILE_DELETE_FB_ACCOUNT_MESSAGE': [(' use nosso portal de usuário em www.stremio.com/login', ' entre em contato com o suporte.')],
        'WEBSITE_P2P_CONTACT': [("Sinta-se a vontade para <a href=\\'mailto:office@stremio.com\\'>entrar em contato conosco</a>.", 'Sinta-se à vontade para entrar em contato conosco.')],
        'WEBSITE_CONTRIBUTE_MONETIZE_E': [('Addons@stremio.com', 'o nosso suporte')],
        'STREMIO_TV_WIFI_DETAILS_2': [('stremio-circle', '-')],
        'STREMIO_TV_WIFI_DETAILS_4': [('stremiocircle', '-')],
        'STREMIO_TV_ACCESS_CONTENT_SETTINGS': [('Use FramePlay on your Phone or PC to customize content settings, then scan the QR code or open web.stremio.com', 'Use o FramePlay no celular ou no computador para personalizar o conteúdo.')],
        'FAQ_08_P2': [('escreva para ${1}office@stremio.com${2}, mas por favor, tenha certeza', 'por favor, tenha certeza')],
        'FAQ_13_P3': [(' e nos contate com sua ideia de Addon no ${3}office@stremio.com${4}.', '.')],
        'FAQ_18_P3': [(' e nos contate com sua ideia de Addon em ${3}office@stremio.com${4}.', '.')],
        'FAQ_15_P2': [('Se você está curioso para ver uma versão Alpha, você pode acessar aqui: ${1}alpha4.strem.io${2}. Tenha em mente que o streaming está desabilitado. ', '')],
        'FAQ_16_P3': [(' para ${1}office@stremio.com${2}.', ' para nós.')],
    },
    'pt': {
        'MOBILE_DELETE_FB_ACCOUNT_MESSAGE': [(' utiliza o nosso portal do utilizador em www.stremio.com/login', ' contacta o suporte.')],
        'WEBSITE_P2P_CONTACT': [("Convidamos-te a <a href=\\'mailto:office@stremio.com\\'>nos contactares</a>.", 'Convidamos-te a contactar-nos.')],
        'WEBSITE_CONTRIBUTE_MONETIZE_E': [('addons@stremio.com', 'o nosso suporte')],
        'STREMIO_TV_WIFI_DETAILS_2': [('stremio-circle', '-')],
        'STREMIO_TV_WIFI_DETAILS_4': [('stremiocircle', '-')],
        'STREMIO_TV_ACCESS_CONTENT_SETTINGS': [(' e depois lê o código QR ou abre web.stremio.com', '')],
        'FAQ_08_P2': [('escreve para ${1}office@stremio.com${2}, mas certifica-te', 'certifica-te')],
        'FAQ_13_P3': [(' e partilha-a com ${3}office@stremio.com${4}.', '.')],
        'FAQ_18_P3': [(' e contacta-nos com a tua ideia de addon através de ${3}office@stremio.com${4}.', '.')],
        'FAQ_15_P2': [('Se tens curiosidade em ver uma versão Alpha, podes aceder aqui: ${1}alpha4.strem.io${2}. Tem em conta que o streaming está inativo. ', '')],
        'FAQ_16_P3': [(' enviando as informações do modelo e fabricante da tua TV para ${1}office@stremio.com${2}.', ' enviando-nos as informações do modelo e fabricante da tua TV.')],
    },
}
# nomes de pastas do Stremio nas perguntas frequentes (FAQ_20_*), em todas as línguas
TROCAS_PASTAS = [('stremio-cache', 'frameplay-cache'), ('Application Support/Stremio/', 'Application Support/FramePlay/'), ('~/.stremio/', '~/.frameplay/')]

# o que não pode sobrar no bundle depois das trocas
FALTA_SAIR = ['stremio.com', 'stremio.zendesk', 'yt.strem.io', 'github.com/stremio', 'stremio_symbol', 'alpha4.strem.io', 'office@', 'addons@stremio', 'web.stremio', 'stremiocircle', 'stremio-circle', 'stremio-cache']

def limpar_codigo(s):
    feitas = 0
    for nome, a, b in CODIGO:
        n = s.count(a)
        if n == 1:
            s = s.replace(a, b); feitas += 1
        elif n > 1:
            sys.exit('ERRO: o trecho "%s" aparece %d vezes (esperava 1)' % (nome, n))
    return s, feitas

def limpar_dicionarios(s):
    feitas = 0
    marcas = {'en': '"Discover":"Discover"', 'br': '"Discover":"Descobrir"', 'pt': '"Discover":"Explorar"'}
    for lang, marca in marcas.items():
        i = s.index(marca)
        st = s.rfind("JSON.parse('", 0, i)
        en = s.index("')", i)
        block = s[st:en]
        for chave, trocas in LIMPEZA_TEXTOS[lang].items():
            m = re.search(r'"%s":"(.*?)","(?=[A-Za-z0-9_]+":")' % re.escape(chave), block)
            if not m: sys.exit('ERRO: chave %s não encontrada no dicionário %s' % (chave, lang))
            val = m.group(1); novo = val
            for a, b in trocas:
                if a in novo: novo = novo.replace(a, b)
            if novo != val:
                block = block[:m.start(1)] + novo + block[m.end(1):]; feitas += 1
        for chave in ('FAQ_20_P1', 'FAQ_20_P2', 'FAQ_20_P3'):
            m = re.search(r'"%s":"(.*?)","(?=[A-Za-z0-9_]+":")' % chave, block)
            if not m: sys.exit('ERRO: chave %s não encontrada no dicionário %s' % (chave, lang))
            val = m.group(1); novo = val
            for a, b in TROCAS_PASTAS: novo = novo.replace(a, b)
            if novo != val:
                block = block[:m.start(1)] + novo + block[m.end(1):]; feitas += 1
        s = s[:st] + block + s[en:]
    return s, feitas

def main():
    path = sys.argv[1] if len(sys.argv) > 1 else glob.glob('*/scripts/main.js')[0]
    s = open(path, encoding='utf8').read()
    done = skipped = 0
    for marca in MARCAS:
        i = s.index(marca)
        st = s.rfind("JSON.parse('", 0, i)
        en = s.index("')", i)
        block = s[st:en]
        tabela = dict(T)
        if 'Explorar' in marca: tabela.update(T_PT)
        for k, (old, new) in tabela.items():
            a = '"%s":"%s"' % (k, old)
            b = '"%s":"%s"' % (k, new)
            if a in block:
                assert block.count(a) == 1, k
                block = block.replace(a, b); done += 1
            elif b not in block:
                skipped += 1  # o dicionário desta língua já tem outro texto (ex.: já traduzido): não mexe
        s = s[:st] + block + s[en:]
    s, cod = limpar_codigo(s)
    s, txt = limpar_dicionarios(s)
    sobrou = [x for x in FALTA_SAIR if x in s]
    if sobrou: sys.exit('ERRO: ainda sobra no bundle: ' + ', '.join(sobrou))
    open(path, 'w', encoding='utf8').write(s)
    print('trocadas:', done, 'saltadas (já estavam bem ou diferentes):', skipped, '| código:', cod, '| textos:', txt)

main()
