#!/usr/bin/env python3
"""Monta a edição PÚBLICA a partir do mesmo código. A privada não passa por aqui: é a árvore do repositório tal como está.

  montar.py --web DESTINO       o site (index.html, ui/, fonts/, images/, favicons/), sem data/ nem privado/
  montar.py --android DESTINO   DESTINO/web (o mesmo site, que vai na APK) e DESTINO/java (o código sem os nomes de terceiros em textos)

Na web a edição é: os ficheiros de ui/, menos os das funções por serviço, mais os de publica/ui/ (que substituem os do mesmo nome), com os
remendos de REMENDOS e sem comentários. Cada remendo tem de encontrar o que procura: se o código privado mudar, a montagem falha em vez de deixar passar.
O Android usa isto com FRAMEPLAY_EDICAO=publica (android/app/build.gradle).
"""
import hashlib, json, os, re, shutil, sys

RAIZ = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))
FORA = ['js/v-service.js', 'js/logos.js', 'js/similar.js', 'js/offline.js', 'css/trailers.css', 'css/offline.css', 'css/login.css', 'LEIA-ME.md']
# os dois valores próprios da edição: o servidor de contas da pública (noutra conta; vazio = «as contas ainda não estão abertas») e o nosso servidor
# das fichas do TMDB (é ele que guarda a chave; vazio = desligado)
CONTAS = os.environ.get('FRAMEPLAY_CONTAS_URL', '').rstrip('/')
TMDB = os.environ.get('FRAMEPLAY_TMDB_URL', '').rstrip('/')
for _u in (CONTAS, TMDB):
    if _u and not re.match(r'https://[A-Za-z0-9._/-]+$', _u):
        sys.exit('montar: endereço inválido (só https, sem «?» nem aspas)')
MARCAS = json.load(open(os.path.join(RAIZ, 'publica', 'marcas.json'), encoding='utf-8'))


def troca(texto, padrao, novo, onde):
    saida, n = re.subn(padrao, lambda m: novo, texto, count=1, flags=re.S)
    if n != 1:
        sys.exit('montar: o remendo «%s» já não se aplica a %s' % (padrao[:60], onde))
    return saida


# ficheiro -> [(expressão, texto novo)]
REMENDOS = {
    'js/fp.js': [(r'FP\.SERVICES = \[.*?\n    \];', 'FP.SERVICES = [];'),
                 (r"FP\.API_BASE = 'https://[^']*';", "FP.API_BASE = '%s'; FP.TMDB_URL = '%s';" % (CONTAS + '/api/' if CONTAS else '', TMDB)),
                 # as fichas vêm dos addons da pessoa: o «CINEMETA» (que o leitor também recebe) passa a ser o primeiro addon dela que dá fichas
                 (r"FP\.CINEMETA = 'https://[^']*';", "(function (v) { Object.defineProperty(FP, 'CINEMETA', { get: function () { return v !== null ? v : FP.metaBase ? FP.metaBase() : ''; }, set: function (x) { v = x; } }); })(null);"),
                 (r"\.replace\(/\(images\\\.metahub.*?'\$1large\$3'\)", ''),
                 (r"FP\.backdrop = function \(id, size\) \{[^\n]*\};", "FP.backdrop = function () { return ''; };"),
                 (r"\.replace\(/\(images\\\.justwatch.*?'\$1s718\$2'\)", '')],
    'js/v-home.js': [(r'var WEB = \{.*?(?=FP\.continueCard = continueCard)', ''),
                     (r'return FP\.app \? FP\.inicio\(\) : webHome\(\);', 'return FP.inicio();')],
    'js/v-search.js': [(r'tmSearch\(splitYear\(term\)\.name, tctl\)', 'Promise.resolve({ items: [], lists: [], person: null })'),
                       (r"if \(/\^tt\\d\+\$/\.test\(m\.id \|\| ''\)\) add\('https://images\.metahub[^\n]*", '')],
    'js/v-detail.js': [(r"else if \(whereDone\) \{ var cn = el\('span', null, 'CineTime'\);[^\n]*?ph\.svc\.appendChild\(cn\); \}", ''),
                       (r"FP\.service\('cinemateca'\)", 'null'),
                       (r"return /\^tt\\d\+\$/\.test\(i\) \? 'https://images\.metahub[^\n]*", "return '';"),
                       (r'Torrent: só toca com Real-Debrid no addon', 'Torrent: sem ligação direta, não toca')],
    'js/addons.js': [(r" \|\| /\^https\?:\\/\\/opensubtitles-v3[^\n]*?\.test\(b\)\) return;", ') return;'),
                     (r"meta\(type, id\)\.then\(function \(m\) \{\n            var src", "FP.addons.meta(type, id).then(function (m) {\n            var src")],
    # trailer: o leitor do YouTube à vista e inteiro (sem a capa de «A carregar»), com as ligações dele a funcionar e a ligação aos termos
    'js/trailer.js': [(r"stage\.appendChild\(load\);", "var tos = el('a', 'fp-tr-tos', FP.t('Termos de Serviço do YouTube')); tos.href = 'https://www.youtube.com/t/terms'; tos.target = '_blank'; tos.rel = 'noopener noreferrer';"),
                      (r"'allow-scripts allow-same-origin'", "'allow-scripts allow-same-origin allow-popups allow-popups-to-escape-sandbox'"),
                      (r"load: load, opener", "load: null, opener"),
                      (r"box\.appendChild\(head\); box\.appendChild\(stage\);", "box.appendChild(head); box.appendChild(stage); box.appendChild(tos);")],
    # «Surpresa»: a mesma regra e o mesmo ecrã, com os títulos dos catálogos da pessoa
    'js/surpresa.js': [(r'FP\.similar\.catalog\(ty, g\)', 'FP.pub.byGenre(ty, g)')],
    # sem conta usa-se tudo: «entrar» continua acessível e «terminar sessão» só existe com conta
    'js/router.js': [(r"FP\.api\.signedIn\(\) && name === 'login'", "FP.api.signedIn() && !FP.api.local() && name === 'login'")],
    'js/v-settings.js': [(r"si \? FP\.t\('Terminar sessão'\) : FP\.t\('Iniciar sessão'\)", "FP.api.local() ? FP.t('Sincronizar com uma conta') : FP.t('Terminar sessão')"),
                         (r"if \(FP\.api\.signedIn\(\)\) \{ FP\.api\.logout\(\);", "if (!FP.api.local()) { FP.api.logout();")],
    'js/v-fontes.js': [(r'Verifica o Real-Debrid/TorBox nos addons\.', 'Verifica os teus addons.')],
}


def sem_comentarios_js(s):
    """Tira os comentários de JS respeitando textos e expressões regulares (o resultado é conferido com «node --check» na prova)."""
    out, i, n, ult = [], 0, len(s), ''
    while i < n:
        c = s[i]
        if c in '\'"`':
            j = i + 1
            while j < n and s[j] != c:
                j += 2 if s[j] == '\\' else 1
            out.append(s[i:j + 1]); i = j + 1; ult = 'a'
            continue
        if s.startswith('//', i):
            j = s.find('\n', i)
            i = n if j < 0 else j
            continue
        if s.startswith('/*', i):
            j = s.find('*/', i + 2)
            i = n if j < 0 else j + 2
            out.append(' ')
            continue
        if c == '/' and (not ult or ult in '(,=:[!&|?{};+-*%<>~^' or re.search(r'(?:^|[^\w$.])(?:return|typeof|case|in|of)\s*$', ''.join(out[-12:]))):
            j, classe = i + 1, False
            while j < n and s[j] != '\n' and (classe or s[j] != '/'):
                if s[j] == '\\':
                    j += 1
                elif s[j] == '[':
                    classe = True
                elif s[j] == ']':
                    classe = False
                j += 1
            out.append(s[i:j + 1]); i = j + 1; ult = 'a'
            continue
        out.append(c); i += 1
        if not c.isspace():
            ult = c
    return re.sub(r'\n\s*\n+', '\n', ''.join(out))


def ler(p):
    with open(p, encoding='utf-8', newline='') as f:
        return f.read()


def escrever(p, t):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w', encoding='utf-8', newline='') as f:
        f.write(t)


def indice(t):
    t = troca(t, r'<link rel="preconnect" href="https://images\.justwatch\.com">\n', '', 'index.html')
    t = troca(t, r'<link rel="preconnect" href="https://frameplay-contas[^\n]*\n', '', 'index.html')
    t = troca(t, r'<link rel="dns-prefetch" href="https://images\.metahub\.space">\n', '', 'index.html')
    t = troca(t, r'<script>/\* nas apps, com sessão e a abrir no Início.*?</script>\n', '', 'index.html')
    for f in FORA:
        if f.endswith(('.js', '.css')):
            t = troca(t, r'<(?:script defer src|link rel="stylesheet" href)="%s[^\n]*\n' % re.escape(f), '', 'index.html')
    t = troca(t, r'(?=<script defer src="js/toast\.js)', '<script defer src="js/publica.js?v=0"></script>\n<script defer src="js/local.js?v=0"></script>\n', 'index.html')
    t = troca(t, r'(?=<link rel="stylesheet" href="css/mac\.css)', '<link rel="stylesheet" href="css/publica.css?v=0">\n', 'index.html')
    t, n = re.subn(r'(<link rel="stylesheet" href="css/mac\.css[^\n]*\n)', r'\1<link rel="stylesheet" href="css/barra.css?v=0">\n', t, count=1)
    if n != 1:
        sys.exit('montar: falta o css/mac.css no index.html')
    t = re.sub(r'<!--.*?-->', '', t, flags=re.S)
    return re.sub(r'(<script>)(.*?)(</script>)', lambda m: m.group(1) + sem_comentarios_js(m.group(2)) + m.group(3), t, flags=re.S)


def versoes(ui):
    def v(rel):
        with open(os.path.join(ui, rel), 'rb') as f:
            return hashlib.sha1(f.read()).hexdigest()[:8]
    p = os.path.join(ui, 'index.html')
    t = ler(p)
    t = re.sub(r'((?:href|src)="((?:css|js)/[^"?]+))\?v=[^"]*"', lambda m: '%s?v=%s"' % (m.group(1), v(m.group(2))), t)
    t = re.sub(r"((js/i18n/[a-z]+\.js))\?v=[0-9a-f]*'", lambda m: "%s?v=%s'" % (m.group(1), v(m.group(2))), t)
    escrever(p, t)


# Regras de desenho que vinham do Stremio (diálogo, avisos, base da entrada): não vão na pública, que tem as suas (publica.css)
VELHAS = re.compile(r'\.fp-(?:intro|toast|md)(?![a-z])')


def sem_regras(t):
    t = re.sub(r'@keyframes fp-intro-in\s*\{(?:[^{}]*\{[^{}]*\})*[^{}]*\}', '', t)

    def regra(m):
        if not VELHAS.search(m.group(1)):
            return m.group()
        fica = [x for x in m.group(1).split(',') if not VELHAS.search(x)]
        return ','.join(fica) + m.group(2) if fica else ''
    return re.sub(r'([^{}]+)(\{[^{}]*\})', regra, t)


# CSS antigo dos ecrãs reescritos (barra, menu, addons, Mais tarde): não se lê, sai por seletor. Vai tudo o que aponta para uma classe
# «fp-…» que já nenhum código da pública usa, mais os nomes que o código novo ou o que fica continuam a usar mas que agora têm desenho próprio
REESCRITOS = re.compile(r'\.fp-(?:menu|mv|mt|logo|search-input)(?![a-z])')


def nomes_usados(ui):
    nomes = set()
    for base, _, ficheiros in os.walk(ui):
        for n in ficheiros:
            if n.endswith(('.js', '.html')):
                nomes.update(re.findall(r'fp-[A-Za-z0-9_-]*', ler(os.path.join(base, n))))
    return nomes, tuple(x for x in nomes if x.endswith('-') and len(x) > 3)


def sem_ecras(t, nomes, prefixos):
    def morto(sel):
        limpo = re.sub(r':not\([^()]*\)', '', sel)
        return bool(REESCRITOS.search(limpo)) or any(c not in nomes and not c.startswith(prefixos) for c in re.findall(r'\.(fp-[A-Za-z0-9_-]+)', limpo))

    def regra(m):
        partes = re.split(r',(?![^()]*\))', m.group(1))
        fica = [x for x in partes if not morto(x)]
        if len(fica) == len(partes):
            return m.group()
        return ','.join(fica) + m.group(2) if fica else ''
    return re.sub(r'([^{}]+)(\{[^{}]*\})', regra, t)


def web(destino):
    shutil.rmtree(destino, ignore_errors=True)
    for d in ('fonts', 'images', 'favicons', 'ui'):
        shutil.copytree(os.path.join(RAIZ, d), os.path.join(destino, d))
    shutil.copy(os.path.join(RAIZ, 'service-worker.js'), destino)
    for f in ('index.html', 'manifest.json'):   # os da pública são próprios (publica/PROVENIENCIA.md)
        shutil.copy(os.path.join(RAIZ, 'publica', 'raiz', f), destino)
    ui = os.path.join(destino, 'ui')
    for f in FORA:
        os.remove(os.path.join(ui, f))
    shutil.rmtree(os.path.join(ui, 'img'), ignore_errors=True)   # só o logótipo do CineTime, que depende dos catálogos
    for base, _, nomes in os.walk(os.path.join(RAIZ, 'publica', 'ui')):
        for n in nomes:
            origem = os.path.join(base, n)
            alvo = os.path.join(ui, os.path.relpath(origem, os.path.join(RAIZ, 'publica', 'ui')))
            os.makedirs(os.path.dirname(alvo), exist_ok=True)
            shutil.copy(origem, alvo)
    # textos das licenças das letras (os mesmos ficheiros da raiz)
    for n in ('Inter', 'Outfit', 'Poppins'):
        shutil.copy(os.path.join(RAIZ, 'FONT-LICENSE-%s.txt' % n), os.path.join(ui, 'licencas', 'OFL-%s.txt' % n))
    shutil.copy(os.path.join(RAIZ, 'LICENSE.md'), os.path.join(ui, 'licencas', 'GPL-2.0.txt'))
    for f, lista in REMENDOS.items():
        p = os.path.join(ui, f)
        t = ler(p)
        for padrao, novo in lista:
            t = troca(t, padrao, novo, f)
        escrever(p, t)
    usados = nomes_usados(ui)
    proprios = set(os.listdir(os.path.join(RAIZ, 'publica', 'ui', 'css')))
    for base, _, nomes in os.walk(ui):
        for n in nomes:
            p = os.path.join(base, n)
            if n.endswith('.js'):
                escrever(p, sem_comentarios_js(ler(p)))
            elif n.endswith('.css'):
                t = sem_regras(re.sub(r'/\*.*?\*/', '', ler(p), flags=re.S))
                if n not in proprios:
                    t = sem_ecras(t, *usados)
                t = re.sub(r'(?m)^[^\n{}]*\[data-fp-marca[^\n{}]*\{[^\n{}]*\}[^\n]*\n', '', t)
                escrever(p, re.sub(r'\n\s*\n+', '\n', t))
    escrever(os.path.join(ui, 'index.html'), indice(ler(os.path.join(ui, 'index.html'))))
    versoes(ui)


# ---------- Java: os textos entre aspas e os nomes (campos, métodos) com nomes de terceiros, que ficariam no dex. A TV pública ainda não existe:
# estas classes vão na APK sem se usarem ----------
ENDERECOS_JAVA = re.compile(r'tugasubs\.|opensubtitlesv3-pro|opensubtitles-v3\.strem|v3-cinemeta\.strem|images\.metahub\.space|frameplay-relatorios\.|api\.github\.com/repos/gabrielxyz404|/releases/tags/|images\.justwatch\.com|privado/servicos', re.I)
PALAVRAS = [re.compile(p, re.I) for p in MARCAS['palavras']]
PEDACOS = re.compile(r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'|[A-Za-z_$][\w$]*', re.S)


def neutro(t):
    for k, p in enumerate(PALAVRAS):
        t = p.sub(lambda m: ('MARCA%d' if m.group().isupper() else 'Marca%d' if m.group()[0].isupper() else 'marca%d') % k, t)
    return t


def pedaco(m):
    t = m.group()
    if t[0] == '/' or t[0] == "'":
        return t
    if t[0] == '"' and 'frameplay-contas.' in t:
        return '"%s"' % (CONTAS + '/api/' if CONTAS else 'http://0.invalid/')
    if t[0] == '"' and ENDERECOS_JAVA.search(t):
        return '"http://0.invalid/"'
    return neutro(t)


def java(destino):
    origem = os.path.join(RAIZ, 'android', 'app', 'src', 'main', 'java')
    shutil.rmtree(destino, ignore_errors=True)
    shutil.copytree(origem, destino)
    for base, _, nomes in os.walk(destino):
        for n in nomes:
            if n.endswith('.java'):
                p = os.path.join(base, n)
                t = ler(p)
                s = PEDACOS.sub(pedaco, t)
                if s != t:
                    escrever(p, s)


def main():
    if len(sys.argv) != 3 or sys.argv[1] not in ('--web', '--android'):
        sys.exit(__doc__)
    destino = os.path.abspath(sys.argv[2])
    if destino == RAIZ or RAIZ.startswith(destino + os.sep):
        sys.exit('montar: o destino não pode ser o repositório')
    if sys.argv[1] == '--web':
        web(destino)
    else:
        web(os.path.join(destino, 'web'))
        java(os.path.join(destino, 'java'))
    print('montar: edição pública em ' + destino)


if __name__ == '__main__':
    main()
