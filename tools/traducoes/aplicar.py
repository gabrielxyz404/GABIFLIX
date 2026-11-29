#!/usr/bin/env python3
"""Corrige no bundle do site (9f99.../scripts/main.js) as frases que ficaram em inglês ou com o nome antigo ("Home") no dicionário português.

O dicionário vive dentro do main.js compilado, como um JSON.parse('...'). Este script troca só os pares "CHAVE":"valor antigo" -> "valor novo"
dentro desse bloco, e só se o valor antigo for exatamente o esperado (se o bundle mudar, a troca é saltada e fica registada).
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
    'STREMIO_TV_ACCESS_CONTENT_SETTINGS': ('Use FramePlay on your Phone or PC to customize content settings, then scan the QR code or open web.stremio.com', 'Usa o FramePlay no telemóvel ou no computador para personalizar o conteúdo e depois lê o código QR ou abre web.stremio.com'),
}

# os dois dicionários portugueses do bundle (pt-BR é o que o app usa; pt-PT fica pronto caso a língua mude): reconhecidos pelo "Discover"
MARCAS = ['"Discover":"Descobrir"', '"Discover":"Explorar"']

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
    open(path, 'w', encoding='utf8').write(s)
    print('trocadas:', done, 'saltadas (já estavam bem ou diferentes):', skipped)

main()
