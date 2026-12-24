#!/usr/bin/env python3
"""Fotos da privada e da pública lado a lado (telemóvel 412 e Mac 1280), com conta, addons e imagens de mentira.
Uso: python3 tools/publica/fotos.py SAIDA   (precisa de playwright e Pillow; monta a pública numa pasta temporária e serve as duas em 127.0.0.1)"""
import functools, http.server, json, os, shutil, subprocess, sys, tempfile, threading
from urllib.parse import unquote

RAIZ = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))
sys.path.insert(0, os.path.join(RAIZ, 'tools', 'ui-propria-test'))
import mocks, common
from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
tmp = tempfile.mkdtemp()
os.environ['FRAMEPLAY_CONTAS_URL'] = 'https://frameplay-contas.frameplay-casa.workers.dev'   # nas fotos, a conta de mentira dos mocks responde neste endereço
subprocess.check_call([sys.executable, os.path.join(RAIZ, 'tools', 'publica', 'montar.py'), '--web', os.path.join(tmp, 'pub')])
os.symlink(RAIZ, os.path.join(tmp, 'priv'))


class Mudo(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a):
        pass


srv = http.server.ThreadingHTTPServer(('127.0.0.1', 8137), functools.partial(Mudo, directory=tmp))
threading.Thread(target=srv.serve_forever, daemon=True).start()

PREP = """localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));
localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'',subLang:'pt',appLang:'auto'}]));"""
GEN = ['Action', 'Animation', 'Comedy', 'Documentary', 'Drama', 'Family']


def addon():
    cats = [mocks._cat(t, 'top', 'Catálogo do meu addon', GEN) for t in ('movie', 'series')]
    return mocks.fake_addon(1, 'O meu addon', catalogs=cats, resources=['catalog'])


def catalogo(route):
    partes = unquote(route.request.url.split('/catalog/')[1]).split('/')
    genero = partes[2].split('=')[1].replace('.json', '') if len(partes) > 2 else None
    metas = mocks.catalog_metas(partes[0], 'top', genero, 0, 14)
    for i, m in enumerate(metas):
        m['releaseInfo'] = str(2026 - i % 5)
    route.fulfill(status=200, headers=dict(mocks.CORS, **{'content-type': 'application/json'}), body=json.dumps({'metas': metas}))


erros = []
FONTE = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 28)


def foto(browser, edicao, forma, rota, vazio, nome):
    kw = dict(common.PROFILES[forma], locale='pt-PT', service_workers='block')
    kw['viewport'] = {'width': 412, 'height': 915} if forma == 'phone' else {'width': 1280, 'height': 800}
    ctx = browser.new_context(**kw)
    ctx.add_init_script(PREP)
    ctx.add_init_script(common.NATIVE_JS)
    st = mocks.State()
    st.addons = [] if vazio else [addon()] if edicao == 'pub' else st.addons
    if vazio:
        st.lib = []
    mocks.install(ctx, st, site_host='localhost:8137')
    ctx.route('https://fake-addon-1.test/catalog/**', catalogo)
    pg = ctx.new_page()
    pg.on('pageerror', lambda e: erros.append('%s %s: %s' % (edicao, rota, str(e)[:200])))
    pg.goto('http://localhost:8137/%s/ui/index.html%s' % (edicao, rota))
    pg.wait_for_timeout(3500)
    p = os.path.join(tmp, nome + '.png')
    pg.screenshot(path=p)
    ctx.close()
    return p


VISTAS = [('inicio', '#/', False, 'Início'), ('vazio', '#/', True, 'Sem addons'), ('definicoes', '#/settings', False, 'Definições'), ('sobre', '#/sobre', False, 'Sobre e licenças')]
with sync_playwright() as p:
    b = p.chromium.launch()
    for forma, sufixo in (('phone', 'telefone-412'), ('mac', 'mac-1280')):
        for chave, rota, vazio, titulo in VISTAS:
            imgs = [Image.open(foto(b, e, forma, rota, vazio, '%s-%s-%s' % (e, chave, forma))).convert('RGB') for e in ('priv', 'pub')]
            w, h = imgs[0].size
            tela = Image.new('RGB', (w * 2 + 24, h + 56), (90, 90, 90))
            d = ImageDraw.Draw(tela)
            for i, (img, rotulo) in enumerate(zip(imgs, ('PRIVADA', 'PÚBLICA'))):
                x = i * (w + 24)
                tela.paste(img, (x, 56))
                d.text((x + 16, 12), '%s  |  %s%s' % (rotulo, titulo, '  (não existe)' if chave == 'sobre' and not i else ''), fill=(255, 255, 255), font=FONTE)
            tela.save(os.path.join(OUT, '%s-%s.png' % (chave, sufixo)))
    b.close()
srv.shutdown()
shutil.rmtree(tmp)
print('\n'.join(erros) or 'sem erros de página')
