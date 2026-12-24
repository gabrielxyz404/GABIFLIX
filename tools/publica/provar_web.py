#!/usr/bin/env python3
"""Prova a edição pública no Chromium, sem conta e com conta, com addons, imagens e YouTube de mentira, e tira as fotos lado a lado.

Uso: python3 tools/publica/provar_web.py SAIDA   (precisa de playwright e Pillow)
Falha se: houver erros de página, se a app pedir algo a um serviço que a pública não usa, ou se alguma das verificações não passar."""
import functools, http.server, json, os, re, shutil, subprocess, sys, tempfile, threading
from urllib.parse import unquote

RAIZ = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))
sys.path.insert(0, os.path.join(RAIZ, 'tools', 'ui-propria-test'))
import mocks, common
from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
PORTA = 8137
CONTAS = 'https://frameplay-contas.frameplay-casa.workers.dev'   # nas provas com conta, a conta de mentira dos mocks responde neste endereço
tmp = tempfile.mkdtemp()
for nome, contas in (('pub', ''), ('pubc', CONTAS)):
    subprocess.check_call([sys.executable, os.path.join(RAIZ, 'tools', 'publica', 'montar.py'), '--web', os.path.join(tmp, nome)], env=dict(os.environ, FRAMEPLAY_CONTAS_URL=contas), stdout=subprocess.DEVNULL)
os.symlink(RAIZ, os.path.join(tmp, 'priv'))


class Mudo(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a):
        pass


srv = http.server.ThreadingHTTPServer(('127.0.0.1', PORTA), functools.partial(Mudo, directory=tmp))
threading.Thread(target=srv.serve_forever, daemon=True).start()

CONTA = """localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));
localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'',subLang:'pt',appLang:'auto'}]));"""
GEN = ['Action', 'Animation', 'Comedy', 'Documentary', 'Drama', 'Family']
ENDERECO = 'https://fake-addon-1.test/manifest.json'
MAUS = re.compile(r'v3-cinemeta|opensubtitles-v3|images\.metahub\.space/(background|logo)|justwatch|wikipedia|elfhosted|frameplay-contas|/privado/|/data/')
falhas = []


def certo(nome, ok, extra=''):
    print(('ok    ' if ok else 'FALHA ') + nome + ('' if ok else '  ' + str(extra)[:300]))
    if not ok:
        falhas.append(nome)


def addon():
    cats = [mocks._cat(t, 'top', 'Catálogo do meu addon', GEN) for t in ('movie', 'series')]
    return mocks.fake_addon(1, 'O meu addon', catalogs=cats, resources=['catalog', 'meta'])


def falso(route):
    u = route.request.url
    h = dict(mocks.CORS, **{'content-type': 'application/json'})
    if u.endswith('/manifest.json'):
        return route.fulfill(status=200, headers=h, body=json.dumps(addon()['manifest']))
    partes = unquote(u.split('.test/')[1]).replace('.json', '').split('/')
    if partes[0] == 'catalog':
        genero = partes[3].split('=')[1] if len(partes) > 3 else None
        metas = mocks.catalog_metas(partes[1], 'top', genero, 0, 14)
        for i, m in enumerate(metas):
            m['releaseInfo'] = str(2026 - i % 5)
            m['background'] = 'https://fotos.test/background/%s.jpg' % m['id']
        return route.fulfill(status=200, headers=h, body=json.dumps({'metas': metas}))
    m = mocks.meta(partes[1], partes[2])
    m['trailers'] = [{'source': 'abcdefghijk'}]
    m['background'] = 'https://fotos.test/background/%s.jpg' % partes[2]
    route.fulfill(status=200, headers=h, body=json.dumps({'meta': m}))


def abre(b, forma, conta=False, addons=(), local=None):
    kw = dict(common.PROFILES[forma], locale='pt-PT', service_workers='block')
    kw['viewport'] = {'width': 412, 'height': 915} if forma == 'phone' else {'width': 1280, 'height': 800}
    ctx = b.new_context(**kw)
    ctx.add_init_script("try{sessionStorage.setItem('fp.ab','1')}catch(e){}")
    if conta:
        ctx.add_init_script(CONTA)
    if local is not None:
        ctx.add_init_script("if(!localStorage.getItem('fp.local.addons'))localStorage.setItem('fp.local.addons',%s);" % json.dumps(json.dumps(local)))
    ctx.add_init_script(common.NATIVE_JS)
    st = mocks.State()
    st.addons = list(addons)
    if conta and not addons:
        st.lib = []
    mocks.install(ctx, st, site_host='localhost:%d' % PORTA)
    ctx.route('https://fake-addon-1.test/**', falso)
    ctx.route('https://fotos.test/**', lambda r: r.fulfill(status=200, content_type='image/jpeg', body=mocks.image_bytes('https://x/' + r.request.url)))
    ctx.route(re.compile(r'https://www\.youtube(-nocookie)?\.com/.*'), lambda r: r.fulfill(status=200, content_type='text/javascript' if 'iframe_api' in r.request.url else 'text/html', body='' if 'iframe_api' in r.request.url else '<body style="margin:0;background:#333">'))
    pg = ctx.new_page()
    pg.erros, pg.pedidos = [], []
    pg.on('pageerror', lambda e: pg.erros.append(str(e)[:200]))
    pg.on('request', lambda r: pg.pedidos.append(r.url))
    return ctx, pg, st


def vai(pg, edicao, rota='#/', espera=3000):
    pg.goto('http://localhost:%d/%s/ui/index.html%s' % (PORTA, edicao, rota))
    pg.wait_for_timeout(espera)


def fecha(ctx, pg, nome, proibidos=True):
    certo(nome + ': sem erros de página', not pg.erros, pg.erros)
    if proibidos:
        maus = [u for u in pg.pedidos if MAUS.search(u)]
        certo(nome + ': sem pedidos a serviços fora da pública', not maus, maus[:4])
    ctx.close()


def foto(pg, nome):
    p = os.path.join(tmp, nome + '.png')
    pg.screenshot(path=p)
    return p


def texto(pg):
    return pg.inner_text('body')


def sem_conta(b, forma):
    """o caminho de quem instala: vazio -> colar o endereço -> juntar -> Início -> ficha -> Mais tarde -> trailers"""
    ctx, pg, st = abre(b, forma)
    vai(pg, 'pub')
    certo(forma + ': sem conta abre no Início vazio', pg.locator('[data-fp=pub-empty]').count() == 1 and '#/login' not in pg.url, texto(pg)[:200])
    f = {'vazio': foto(pg, 'vazio-' + forma)}
    pg.fill('[data-fp=pub-addon-url]', ENDERECO)
    pg.click('[data-fp=pub-empty-go]')
    pg.wait_for_timeout(3000)
    f['juntar'] = foto(pg, 'juntar-' + forma)
    certo(forma + ': o endereço chega à página dos Addons', '#/addons' in pg.url and 'O meu addon' in texto(pg), texto(pg)[:300])
    botao = pg.locator('[data-fp=addons-confirmar]').filter(visible=True).first
    certo(forma + ': o botão não fala de conta', botao.inner_text().strip() == 'Juntar', botao.inner_text())
    botao.click()
    pg.wait_for_timeout(1500)
    guardado = pg.evaluate("JSON.parse(localStorage.getItem('fp.local.addons')||'[]').map(a=>a.transportUrl)")
    certo(forma + ': o addon fica guardado no aparelho', guardado == [ENDERECO], guardado)
    vai(pg, 'pub', '#/', 4500)
    certo(forma + ': destaque com Ver e Mais tarde', pg.locator('[data-fp=hero-play]').count() == 1 and pg.locator('[data-fp=hero-later]').count() == 1, texto(pg)[:200])
    chips = pg.locator('.fp-pub-chip').all_inner_texts()
    certo(forma + ': géneros traduzidos', 'Ação' in chips and 'Comédia' in chips and 'Action' not in chips, chips)
    alturas = pg.evaluate("[...document.querySelectorAll('.fp-pub-chip')].map(c=>Math.round(c.getBoundingClientRect().height))")
    certo(forma + ': chips de género com 44 px', alturas and min(alturas) >= 44, alturas)
    certo(forma + ': Surpresa à vista', pg.locator('[data-fp=ini-surpresa]').count() == 1)
    f['inicio'] = foto(pg, 'inicio-' + forma)
    d1 = pg.locator('.fp-ini-title').first.inner_text()
    pg.click('[data-fp=hero-later]')
    pg.wait_for_timeout(500)
    pg.reload()
    pg.wait_for_timeout(4000)
    certo(forma + ': o destaque é o mesmo no mesmo dia', pg.locator('.fp-ini-title').first.inner_text() == d1)
    n = pg.evaluate("Object.keys(JSON.parse(localStorage.getItem('fp.local.lib.l1')||'{}')).length")
    certo(forma + ': a lista fica no aparelho', n == 1, n)
    pg.evaluate("""localStorage.setItem('fp.pub.destaques', localStorage.getItem('fp.pub.destaques').replace(/\\d{4}-\\d\\d-\\d\\d/g, new Date(Date.now()-864e5).toISOString().slice(0,10)))""")
    pg.reload()
    pg.wait_for_timeout(4000)
    certo(forma + ': no dia seguinte o destaque muda', pg.locator('.fp-ini-title').first.inner_text() != d1, d1)
    pg.locator('[data-fp=ini-surpresa]').click()
    pg.wait_for_timeout(3500)
    certo(forma + ': Surpresa escolhe um título', pg.locator('[data-fp=surpresa-nome]').count() == 1, texto(pg)[-300:])
    pg.click('[data-fp=surpresa-x]')
    vai(pg, 'pub', '#/trailers', 4000)
    certo(forma + ': há trailers', pg.locator('[data-fp=pub-trailer]').count() > 0, texto(pg)[:200])
    pg.locator('[data-fp=pub-trailer]').first.click()
    pg.wait_for_timeout(1500)
    certo(forma + ': trailer com os termos e sem capa', pg.locator('.fp-tr-tos').count() == 1 and pg.locator('.fp-tr-load').count() == 0)
    pg.keyboard.press('Escape')
    vai(pg, 'pub', '#/library', 2500)
    certo(forma + ': Mais tarde mostra o guardado', d1.split()[0] in texto(pg), texto(pg)[:300])
    vai(pg, 'pub', '#/search?search=mare', 2500)
    certo(forma + ': sem addon que pesquise, di-lo e não fica em esqueletos', 'Os teus addons não têm pesquisa' in texto(pg) and pg.locator('[data-fp=search-loading]').count() == 0, texto(pg)[:300])
    f['pesquisa'] = foto(pg, 'pesquisa-' + forma)
    pg.click('[data-fp=search-addons]')
    pg.wait_for_timeout(700)
    certo(forma + ': o botão leva aos Addons', '#/addons' in pg.url, pg.url)
    vai(pg, 'pub', '#/settings', 1500)
    if forma == 'phone':
        folga = pg.evaluate("Math.round(document.querySelector('.fp-sa-tabs').getBoundingClientRect().top - document.querySelector('.fx-topo').getBoundingClientRect().bottom)")
        certo(forma + ': as abas das Definições começam logo abaixo da barra', 0 <= folga <= 24, folga)
    certo(forma + ': Definições sem «Terminar sessão»', 'Terminar sessão' not in texto(pg) and 'Neste aparelho' in texto(pg), texto(pg)[:300])
    f['definicoes'] = foto(pg, 'definicoes-' + forma)
    vai(pg, 'pub', '#/sobre', 2000)
    f['sobre'] = foto(pg, 'sobre-' + forma)
    pg.locator('.fp-sobre-item').first.click()
    pg.wait_for_timeout(700)
    certo(forma + ': a licença abre', len(pg.locator('.fp-sobre-txt').first.inner_text()) > 5000)
    vai(pg, 'pub', '#/login', 1500)
    certo(forma + ': sem servidor, «entrar» diz que as contas não estão abertas', pg.locator('[data-fp=pub-contas]').count() == 1)
    # o que vinha do Stremio não vai na pública
    css = pg.evaluate("fetch('css/base.css').then(function(r){return r.text()}).then(function(a){return fetch('css/addons.css').then(function(r){return r.text()}).then(function(b){return a+b})})")
    certo(forma + ': sem as regras antigas do diálogo, dos avisos e da entrada', not re.search(r'\.fp-(intro|toast|md)(?![a-z])', css))
    raiz = pg.evaluate("fetch('../index.html').then(function(r){return r.text()})") + pg.evaluate("fetch('../manifest.json').then(function(r){return r.text()})")
    certo(forma + ': index e manifest próprios', 'apple-mobile-web-app-status-bar-style' not in raiz and 'launch_handler' not in raiz)
    pg.evaluate("FP.toast('error', 'Aviso de prova', 'Texto do aviso')")
    certo(forma + ': o aviso novo aparece em baixo', pg.locator('.fp-av').bounding_box()['y'] > pg.viewport_size['height'] / 2)
    vai(pg, 'pub', '#/addons', 1500)
    legendas = pg.evaluate("""FP.addons.subtitleBases([{transportUrl:'https://opensubtitles-v3.strem.io/manifest.json',manifest:{name:'OpenSubtitles',types:['movie'],resources:['subtitles'],idPrefixes:['tt']}}],'movie','tt1').length""")
    certo(forma + ': o OpenSubtitles que a pessoa juntar conta para as legendas', legendas == 1, legendas)
    fecha(ctx, pg, forma + ' sem conta')
    return f


def sobe_para_a_conta(b):
    ctx, pg, st = abre(b, 'phone', local=[addon()])
    vai(pg, 'pubc')
    vai(pg, 'pubc', '#/login', 1500)
    certo('conta: a entrada pede só o código', pg.locator('[data-fp=login-code]').count() == 1 and pg.locator('input[type=password], input[type=email]').count() == 0, pg.url)
    pg.fill('[data-fp=login-code]', 'abcd efgh')
    pg.click('.fp-en-form button')
    certo('conta: código curto dá erro', '12' in pg.locator('.fp-en-erro').inner_text() and pg.locator('[data-fp=login-code]').input_value() == 'ABCD-EFGH')
    pg.screenshot(path='/tmp/pub-entrar.png')
    pg.evaluate("FP.toast('success', 'Addon adicionado', 'O meu addon')")
    pg.wait_for_timeout(300)
    pg.screenshot(path='/tmp/pub-aviso.png')
    vai(pg, 'pubc')
    pg.evaluate("""localStorage.setItem('fp.local.lib.l1', JSON.stringify({tt0816692:{_id:'tt0816692',name:'Interstellar',type:'movie',removed:false,temp:false,_mtime:'2026-12-20T00:00:00.000Z',state:{timeOffset:60000,duration:600000}}}))""")
    st.lib = []
    antes = {'transportUrl': 'https://outro.test/manifest.json', 'manifest': {'id': 'o', 'name': 'Outro', 'resources': [], 'types': []}}
    st.addons = [antes]
    pg.evaluate("FP.api.login('autorizado@exemplo.test','palavra-passe-de-teste')")
    pg.wait_for_timeout(2500)
    urls = [a['transportUrl'] for a in st.addons]
    certo('conta: os addons sobem sem apagar os da conta', urls == ['https://outro.test/manifest.json', ENDERECO], urls)
    ids = [i['_id'] for l in [st.lib] + list(st.libs.values()) for i in l]
    certo('conta: a lista e o progresso sobem', 'tt0816692' in ids, ids)
    resto = pg.evaluate("Object.keys(localStorage).filter(k=>k.indexOf('fp.local.')===0)")
    certo('conta: só depois de subir é que sai do aparelho', resto == [], resto)
    fecha(ctx, pg, 'subida para a conta', proibidos=False)


FONTE = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 28)


def lado(a, c, nome, titulo, rotulos):
    imgs = [Image.open(a).convert('RGB'), Image.open(c).convert('RGB')]
    w, h = imgs[0].size
    tela = Image.new('RGB', (w * 2 + 24, h + 56), (90, 90, 90))
    d = ImageDraw.Draw(tela)
    for i, img in enumerate(imgs):
        x = i * (w + 24)
        tela.paste(img, (x, 56))
        d.text((x + 16, 12), '%s  |  %s' % (rotulos[i], titulo), fill=(255, 255, 255), font=FONTE)
    tela.save(os.path.join(OUT, nome + '.png'))


def privada(b, forma, rota, addons_vazios=False, nome=''):
    ctx, pg, st = abre(b, forma, conta=True)
    if not addons_vazios:
        st.addons = mocks.ADDONS
    vai(pg, 'priv', rota, 3500)
    p = foto(pg, 'priv-' + nome + forma)
    ctx.close()
    return p


with sync_playwright() as p:
    b = p.chromium.launch()
    for forma, sufixo in (('phone', 'telefone-412'), ('mac', 'mac-1280')):
        f = sem_conta(b, forma)
        for chave, rota, titulo, rotulo in (('inicio', '#/', 'Início', 'PRIVADA'), ('vazio', '#/', 'Sem addons', 'PRIVADA'), ('juntar', '#/addons?addon=' + ENDERECO, 'Juntar addon', 'PRIVADA (com conta)'),
                                             ('definicoes', '#/settings', 'Definições', 'PRIVADA'), ('sobre', '#/sobre', 'Sobre e licenças', 'PRIVADA (não existe)'), ('pesquisa', '#/search?search=mare', 'Pesquisa sem addon que pesquise', 'PRIVADA')):
            lado(privada(b, forma, rota, chave == 'vazio', chave), f[chave], chave + '-' + sufixo, titulo, (rotulo, 'PÚBLICA'))
    sobe_para_a_conta(b)
    b.close()
srv.shutdown()
shutil.rmtree(tmp)
print('FALHAS: ' + ', '.join(falhas) if falhas else 'TUDO CERTO')
sys.exit(1 if falhas else 0)
