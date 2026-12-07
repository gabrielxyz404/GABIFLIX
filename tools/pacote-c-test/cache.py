"""Achado 14: ?v=1 fixo em ui/index.html. Servidor local com a política do GitHub Pages (max-age=600), uma "publicação" que muda dois ficheiros e a abertura seguinte.

Cenário: logo a seguir a uma publicação o HTML e um dos scripts já expiraram na cache (revalidam) mas o outro script ainda está fresco: com o endereço igual (?v=1)
o navegador mistura o script novo com o antigo; com ?v=<hash do ficheiro> o ficheiro alterado tem endereço novo e é pedido de novo, os outros ficam em cache.
Uso: ENGINE=chromium NEW_DIR=<ramo> OLD_DIR=<main> OUT=/tmp/out python3 cache.py
"""
import http.server, json, os, shutil, subprocess, sys, tempfile, threading
from playwright.sync_api import sync_playwright

ENGINE = os.environ.get('ENGINE', 'chromium')
NEW_DIR = os.path.abspath(os.environ.get('NEW_DIR', '.'))
OLD_DIR = os.path.abspath(os.environ.get('OLD_DIR', ''))
OUT = os.environ.get('OUT', '/tmp/out-pacote-c-cache')
os.makedirs(OUT, exist_ok=True)
FRESH = 'js/v-home.js'      # ainda em cache (max-age=600)
STALE = 'js/v-search.js'    # já expirado (no-cache) e o índice também


def montar(origem, destino, versionar):
    os.makedirs(destino)
    shutil.copytree(os.path.join(origem, 'ui'), os.path.join(destino, 'ui'))
    for d in ('data', 'fonts', 'images', 'favicons'):
        if os.path.isdir(os.path.join(origem, d)): os.symlink(os.path.join(origem, d), os.path.join(destino, d))
    for f in ('index.html', 'manifest.json'):
        if os.path.exists(os.path.join(origem, f)): shutil.copy(os.path.join(origem, f), destino)
    if versionar:
        os.makedirs(os.path.join(destino, 'tools')); shutil.copy(os.path.join(NEW_DIR, 'tools', 'ui-versao.py'), os.path.join(destino, 'tools'))


def versionar(destino):
    subprocess.check_call([sys.executable, os.path.join(destino, 'tools', 'ui-versao.py')], stdout=subprocess.DEVNULL)


def marca(destino, n):
    for rel in (FRESH, STALE):
        p = os.path.join(destino, 'ui', rel)
        s = open(p, encoding='utf-8').read()
        s = s.split('\n/*MARCA*/')[0] + "\n/*MARCA*/window.__mk=window.__mk||{};window.__mk['%s']='%s';" % (rel.split('/')[1], n)
        open(p, 'w', encoding='utf-8').write(s)


class H(http.server.SimpleHTTPRequestHandler):
    hits = {}
    def end_headers(self):
        p = self.path.split('?')[0]
        if p.endswith('index.html') or p.endswith('/') or p.endswith(STALE): self.send_header('Cache-Control', 'no-cache')
        else: self.send_header('Cache-Control', 'public, max-age=600')
        super().end_headers()
    def do_GET(self):
        H.hits[self.path.split('?')[0]] = H.hits.get(self.path.split('?')[0], 0) + 1
        super().do_GET()
    def log_message(self, *a): pass


def correr(b, rotulo, origem, usar_versoes):
    tmp = tempfile.mkdtemp(prefix='pc-site-')
    site = os.path.join(tmp, 'site'); montar(origem, site, usar_versoes)
    if usar_versoes: versionar(site)
    marca(site, '1')
    if usar_versoes: versionar(site)
    hd = lambda *a, **k: H(*a, directory=site, **k)
    srv = http.server.ThreadingHTTPServer(('127.0.0.1', 0), hd); port = srv.server_address[1]
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    ctx = b.new_context(viewport={'width': 1280, 'height': 800}, service_workers='block'); H.hits = {}
    pg = ctx.new_page(); url = 'http://127.0.0.1:%d/ui/index.html#/' % port
    pg.goto(url); pg.wait_for_timeout(1500)
    v1 = pg.evaluate('window.__mk')
    # publicação: os dois ficheiros mudam (e, no depois, o passo de publicação põe as versões novas no índice)
    marca(site, '2')
    if usar_versoes: versionar(site)
    H.hits = {}
    pg.goto('about:blank'); pg.goto(url); pg.wait_for_timeout(1500)
    v2 = pg.evaluate('window.__mk')
    reloaded = sorted(k.split('/')[-1] for k in H.hits if k.endswith('.js') or k.endswith('.css'))
    ctx.close(); srv.shutdown(); shutil.rmtree(tmp, ignore_errors=True)
    return {'antes_da_publicacao': v1, 'depois_da_publicacao': v2, 'ficheiros_js_css_pedidos_ao_servidor': reloaded}


if __name__ == '__main__':
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        r = {'antes': correr(b, 'antes', OLD_DIR, False), 'depois': correr(b, 'depois', NEW_DIR, True)}
        b.close()
    d = r['depois']['depois_da_publicacao']; a = r['antes']['depois_da_publicacao']
    ok = d == {'v-home.js': '2', 'v-search.js': '2'}
    r['verificacao'] = {'nome': '14: depois de publicar dois ficheiros, a abertura seguinte traz os dois novos (antes: mistura)', 'ok': ok, 'antes_misturou': a != {'v-home.js': '2', 'v-search.js': '2'} and a != {'v-home.js': '1', 'v-search.js': '1'}}
    json.dump(r, open(os.path.join(OUT, 'cache.json'), 'w'), ensure_ascii=False, indent=1)
    print(json.dumps(r, ensure_ascii=False, indent=1))
    sys.exit(0 if ok else 1)
