#!/usr/bin/env python3
"""Prova a ficha (#/detail) no Chromium, sem conta, com um addon, imagens e leitor nativo de mentira. Títulos e endereços inventados.

Uso: python3 tools/publica/provar_ficha.py PASTA_DAS_FOTOS
Junta a ficha, a janela de fontes verdadeira e a chamada ao leitor."""
import functools, http.server, io, json, os, shutil, subprocess, sys, tempfile, threading, time
from urllib.parse import unquote

RAIZ = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..'))
sys.path.insert(0, os.path.join(RAIZ, 'tools', 'ui-propria-test'))
import common
from PIL import Image, ImageDraw
from playwright.sync_api import sync_playwright

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
PORTA = 8141
ADDON = 'https://addon-inventado.test'
tmp = tempfile.mkdtemp()
subprocess.check_call([sys.executable, os.path.join(RAIZ, 'tools', 'publica', 'montar.py'), '--web', os.path.join(tmp, 'pub')], stdout=subprocess.DEVNULL)

class Mudo(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a):
        pass


srv = http.server.ThreadingHTTPServer(('127.0.0.1', PORTA), functools.partial(Mudo, directory=tmp))
threading.Thread(target=srv.serve_forever, daemon=True).start()


def imagem(nome):
    """paisagens desenhadas (céu, sol, serras, mar): sem fotografias de ninguém"""
    tipo = nome.split('/')[-2]
    k = sum(map(ord, nome.split('/')[-1]))
    w, h = {'fundo': (1600, 900), 'cartaz': (600, 900), 'mini': (480, 270)}[tipo]
    paletas = [((18, 34, 66), (232, 132, 84), (14, 24, 44)), ((10, 40, 48), (150, 205, 180), (8, 26, 30)), ((48, 20, 52), (240, 168, 120), (26, 12, 32)), ((22, 30, 40), (180, 196, 214), (12, 18, 26))]
    ceu, sol, terra = paletas[k % len(paletas)]
    im = Image.new('RGB', (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        f = min(1, y / (h * 0.7))
        d.line([(0, y), (w, y)], fill=tuple(int(a + (b - a) * f ** 2) for a, b in zip(ceu, sol)))
    r = h // 8
    cx = int(w * (0.62 + (k % 5) * 0.05))
    d.ellipse([cx - r, h * 0.42 - r, cx + r, h * 0.42 + r], fill=tuple(min(255, c + 40) for c in sol))
    for n, (base, alt) in enumerate([(0.62, 0.16), (0.74, 0.10), (0.86, 0.07)]):
        pts = [(0, h)] + [(w * i / 8, h * (base - alt * (((i * 7 + k + n * 3) % 5) / 5))) for i in range(9)] + [(w, h)]
        d.polygon(pts, fill=tuple(int(c * (1.5 - n * 0.35)) for c in terra))
    d.rectangle([cx - w // 90, h * 0.5, cx + w // 90, h * 0.72], fill=(236, 232, 224))
    b = io.BytesIO()
    im.save(b, 'JPEG', quality=82)
    return b.getvalue()


def img(tipo, n):
    return 'https://imagens.test/%s/%s' % (tipo, n)


def episodios(id_, epocas, por_epoca, especiais=0, futuros=1):
    nomes = ['A luz que falta', 'Maré viva', 'O registo do faroleiro', 'Nevoeiro', 'Cartas sem resposta', 'A noite mais longa', 'Sinais de fumo', 'O regresso']
    out = []
    for s in range(0 if especiais else 1, epocas + 1):
        total = especiais if s == 0 else por_epoca
        for e in range(1, total + 1):
            futuro = s == epocas and e > por_epoca - futuros
            out.append({'id': '%s:%d:%d' % (id_, s, e), 'season': s, 'episode': e, 'name': nomes[(s + e) % len(nomes)] if e != 5 else 'Episode 5',
                        'released': ('2027-03-%02d' % e if futuro else '2025-%02d-%02d' % (1 + s % 12, 1 + e % 27)) + 'T00:00:00.000Z',
                        'thumbnail': img('mini', '%d-%d' % (s, e)), 'overview': 'Resumo inventado.'})
    return out


ELENCO = ['Matilde Ferraz', 'Duarte Lima', 'Inês Caldeira', 'Rui Valadares', 'Beatriz Nogueira', 'Tomé Sarmento', 'Laura Pinto', 'Vasco Meireles', 'Sobra Um']
SINOPSE = ('Quando o último farol habitado da costa deixa de responder, uma técnica de manutenção é enviada para uma ilha onde o inverno nunca pede licença. '
           'O que encontra no livro de registos não bate certo com o que o mar conta: há noites escritas duas vezes, um barco que ninguém reconhece e uma luz que acende sozinha. '
           'Para voltar a casa terá de decidir em quem acredita.')
COMUM = {'description': SINOPSE, 'genres': ['Drama', 'Mystery', 'Thriller', 'Adventure'], 'cast': ELENCO, 'director': ['Helena Vaz'], 'imdbRating': '7.8', 'app_extras': {'certification': 'M/14'}}


def meta(tipo, id_):
    m = dict(COMUM, id=id_, type=tipo, background=img('fundo', id_), poster=img('cartaz', id_))
    if id_ == 'tt9000001':
        m.update(name='A Maré de Inverno', releaseInfo='2025', runtime='128 min', trailers=[{'source': 'abcdefghijk'}])
    elif id_ == 'tt9000002':
        m.update(name='Os Faroleiros', releaseInfo='2024-', videos=episodios(id_, 3, 8, especiais=2, futuros=2), trailers=[{'source': 'abcdefghijk'}])
    elif id_ == 'tt9000003':
        m.update(name='Vinte Invernos', releaseInfo='2006-2026', videos=episodios(id_, 20, 6, futuros=0))
    elif id_ == 'tt9000004':
        return {'id': id_, 'type': tipo, 'name': 'Sem Fotografia'}
    elif id_ == 'tt9000005':
        m.update(name='A Extraordinária e Muito Demorada Travessia do Capitão Bartolomeu Quaresma pelos Sete Mares Interiores, Contada pela Sua Sobrinha-Neta: Parte Segunda', releaseInfo='2026', runtime='201 min')
    return m


CORS = {'access-control-allow-origin': '*'}
MANIFESTO = {'id': 'x.inventado', 'version': '1.0.0', 'name': 'Addon inventado', 'resources': ['meta', 'stream'], 'types': ['movie', 'series'], 'idPrefixes': ['tt'], 'catalogs': []}
FONTES = [{'name': 'Inventado 4K', 'description': 'Titulo.2160p.HDR.Atmos.mkv\nPT áudio · Legendas PT', 'url': 'https://video.test/a.mkv'},
          {'name': 'Inventado 1080p', 'description': 'Titulo.1080p.mkv', 'url': 'https://video.test/b.mkv'}, {'name': 'Torrent', 'description': '720p', 'infoHash': 'abc'}]
atraso = {'meta': 0}


def falso(route):
    u = unquote(route.request.url)
    if u.endswith('/manifest.json'):
        return route.fulfill(status=200, headers=CORS, content_type='application/json', body=json.dumps(MANIFESTO))
    p = u[len(ADDON) + 1:].replace('.json', '').split('/')
    if p[0] == 'meta' and p[2] != 'tt9999999':
        return route.fulfill(status=200, headers=CORS, content_type='application/json', body=json.dumps({'meta': meta(p[1], p[2])}))
    if p[0] == 'stream':
        return route.fulfill(status=200, headers=CORS, content_type='application/json', body=json.dumps({'streams': FONTES}))
    route.fulfill(status=404, headers=CORS, body='{}')


def item(id_, nome, tipo, video, off, dur, temp=False):
    return {'_id': id_, 'name': nome, 'type': tipo, 'poster': img('cartaz', id_), 'removed': temp, 'temp': temp, '_ctime': '2026-12-01T00:00:00.000Z', '_mtime': '2026-12-20T00:00:00.000Z',
            'state': {'video_id': video, 'timeOffset': off, 'duration': dur, 'lastWatched': '2026-12-20T00:00:00.000Z', 'timesWatched': 0, 'flaggedWatched': 0, 'timeWatched': off, 'overallTimeWatched': off, 'watched': None}}


LIB = {'tt9000001': item('tt9000001', 'A Maré de Inverno', 'movie', 'tt9000001', 41 * 60000, 128 * 60000),
       'tt9000002': item('tt9000002', 'Os Faroleiros', 'series', 'tt9000002:1:3', 20 * 60000, 50 * 60000)}
FORMAS = {'360': ('phone', 360, 740), '412': ('phone', 412, 915), 'deitado': ('phone', 915, 412), 'tab-ao-alto': ('phone', 800, 1180), 'tab-deitado': ('phone', 1180, 800),
          '1280': ('mac', 1280, 800), '1440': ('mac', 1440, 900), 'web': ('browser', 1280, 800)}
falhas = []


def certo(nome, ok, extra=''):
    print(('ok    ' if ok else 'FALHA ') + nome + ('' if ok else '  ' + str(extra)[:600]))
    if not ok:
        falhas.append(nome)


def abre(b, forma, lib=LIB, calmo=False):
    perfil, lw, lh = FORMAS[forma]
    kw = dict(common.PROFILES[perfil], locale='pt-PT', service_workers='block', viewport={'width': lw, 'height': lh}, reduced_motion='reduce' if calmo else 'no-preference')
    ctx = b.new_context(**kw)
    ctx.add_init_script("try{sessionStorage.setItem('fp.ab','1')}catch(e){}")
    ctx.add_init_script("if(!localStorage.getItem('fp.local.addons')){localStorage.setItem('fp.local.addons',%s);localStorage.setItem('fp.local.lib.l1',%s)}" % (
        json.dumps(json.dumps([{'transportUrl': ADDON + '/manifest.json', 'manifest': MANIFESTO, 'flags': {}}])), json.dumps(json.dumps(lib))))
    if perfil != 'browser':
        ctx.add_init_script(common.NATIVE_JS)
    ctx.route('**/*', lambda r: r.continue_() if r.request.url.startswith('http://localhost:%d/' % PORTA) else r.abort())
    ctx.route(ADDON + '/**', falso)
    ctx.route('https://imagens.test/**', lambda r: r.fulfill(status=200, content_type='image/jpeg', body=imagem(r.request.url)))
    ctx.route('https://www.youtube**/**', lambda r: r.fulfill(status=200, content_type='text/javascript', body='') if 'iframe_api' in r.request.url else r.fulfill(status=200, content_type='text/html', body='<body style="background:#333">'))
    pg = ctx.new_page()
    pg.erros = []
    pg.on('pageerror', lambda e: pg.erros.append(str(e)[:300]))
    pg.on('console', lambda m: m.type == 'warning' and 'allowfullscreen' not in m.text and pg.erros.append(m.text[:300]))
    return ctx, pg


def vai(pg, rota, espera=2200):
    pg.goto('http://localhost:%d/pub/ui/index.html%s' % (PORTA, rota))
    pg.wait_for_timeout(espera)


MEDIR = """() => {
  const r = document.getElementById('fp-detail'), vis = n => { const b = n.getBoundingClientRect(), s = getComputedStyle(n); return b.width && b.height && s.visibility !== 'hidden' && !n.closest('[hidden]'); };
  return {
    pequenos: [...r.querySelectorAll('button')].filter(vis).filter(n => { const b = n.getBoundingClientRect(); return b.width < 43.5 || b.height < 43.5; }).map(n => (n.getAttribute('data-fp') || n.className) + ' ' + Math.round(n.getBoundingClientRect().width) + 'x' + Math.round(n.getBoundingClientRect().height)),
    largura: document.documentElement.scrollWidth - document.documentElement.clientWidth
  };
}"""


def mede(pg, nome):
    m = pg.evaluate(MEDIR)
    certo(nome + ': alvos de 44 px', not m['pequenos'], m['pequenos'][:6])
    certo(nome + ': sem rolagem para o lado', m['largura'] <= 0, m['largura'])


def texto(pg, sel):
    return pg.locator(sel).first.inner_text()


def visivel(pg, fp):
    return pg.locator('#fp-detail [data-fp=%s]' % fp).first.is_visible()


with sync_playwright() as p:
    b = p.chromium.launch()

    # ---------- todas as formas: medidas e fotos ----------
    for forma in FORMAS:
        ctx, pg = abre(b, forma)
        for nome, rota in (('filme', 'movie/tt9000001'), ('serie', 'series/tt9000002'), ('sem-imagem', 'movie/tt9000004'), ('titulo-comprido', 'movie/tt9000005'), ('vinte', 'series/tt9000003')):
            vai(pg, '#/detail/' + rota)
            mede(pg, forma + ' ' + nome)
            if nome != 'vinte':
                pg.screenshot(path=os.path.join(OUT, '%s-%s.png' % (nome, forma)))
                if nome == 'serie':
                    pg.screenshot(path=os.path.join(OUT, 'serie-inteira-%s.png' % forma), full_page=True)
                if nome == 'filme' and forma in ('1280', 'web', 'tab-deitado'):
                    pg.screenshot(path=os.path.join(OUT, 'filme-inteira-%s.png' % forma), full_page=True)
        certo(forma + ': 20 temporadas', pg.locator('#fp-detail [data-fp=season]').count() == 20 and pg.locator('#fp-detail [data-fp=episode]').count() == 6)
        pg.locator('#fp-detail [data-fp=season]').nth(19).click()
        pg.wait_for_timeout(500)
        certo(forma + ': a última temporada escolhe-se e vê-se', pg.evaluate("(()=>{const b=document.querySelector('[data-fp=season][aria-pressed=true]');const r=b.getBoundingClientRect();return b.textContent==='Temporada 20'&&r.left>=0&&r.right<=innerWidth})()"))
        certo(forma + ': sem erros de página', not pg.erros, pg.erros)
        ctx.close()

    # ---------- comportamento no telemóvel ----------
    ctx, pg = abre(b, '412')
    vai(pg, '#/detail/series/tt9000002')
    certo('série: Continuar no episódio a meio', texto(pg, '[data-fp=play]').startswith('Continuar · T1:E3'), texto(pg, '[data-fp=play]'))
    certo('série: sem «Visto» sem episódio aberto', not visivel(pg, 'seen'))
    certo('série: três separadores', [visivel(pg, 'tab-' + k) for k in ('eps', 'about', 'cast')] == [True, True, True])
    certo('série: nome genérico omitido', 'Episode 5' not in texto(pg, '[data-fp=panel-eps]'))
    certo('qualidade no telemóvel: curta', pg.locator('.fp-d-badge').all_inner_texts() == ['4K', 'HDR', 'PT'], pg.locator('.fp-d-badge').all_inner_texts())
    pg.click('[data-fp=season-mark]')
    pg.wait_for_timeout(900)
    certo('temporada: fica vista', pg.locator('.fp-d-ep.is-seen').count() == 8 and texto(pg, '[data-fp=season-mark]') == 'Desmarcar temporada', pg.locator('.fp-d-ep.is-seen').count())
    pg.screenshot(path=os.path.join(OUT, 'serie-marcada-412.png'))
    pg.click('[data-fp=season-undo-btn]')
    pg.wait_for_timeout(900)
    certo('temporada: anular desfaz', pg.locator('.fp-d-ep.is-seen').count() == 0)
    certo('temporadas: Especiais no fim', pg.locator('[data-fp=season]').all_inner_texts()[-1] == 'Especiais')
    pg.locator('[data-fp=season]').nth(2).click()
    pg.wait_for_timeout(400)
    certo('por estrear assinalado', pg.locator('.fp-d-ep.is-soon').count() == 2)
    pg.click('[data-fp=tab-about]')
    certo('sinopse curta abre', visivel(pg, 'more'))
    antes = pg.locator('.fp-d-desc').bounding_box()['height']
    pg.click('[data-fp=more]')
    certo('sinopse aberta é maior', pg.locator('.fp-d-desc').bounding_box()['height'] > antes)
    pg.screenshot(path=os.path.join(OUT, 'serie-sobre-412.png'))
    pg.focus('[data-fp=tab-about]')
    pg.keyboard.press('ArrowRight')
    certo('separadores com as setas', pg.get_attribute('[data-fp=tab-cast]', 'aria-selected') == 'true' and visivel(pg, 'panel-cast'))
    certo('elenco: 8 atores e a realização', pg.locator('[data-fp=cast]').count() == 9)
    pg.click('[data-fp=choose]')
    pg.wait_for_timeout(1200)
    certo('janela de fontes abre com os cartões', pg.locator('#fp-sheet [data-fp=fontes] [data-fp=source]').count() == 2, pg.locator('#fp-sheet [data-fp=source]').count())
    certo('voltar do Android fecha a janela e não a ficha', pg.evaluate('window.gfBack()') is True and pg.locator('#fp-sheet').count() == 0 and pg.locator('#fp-detail').count() == 1 and '#/detail/series/tt9000002' in pg.url, pg.url)
    pg.click('[data-fp=choose]')
    pg.wait_for_timeout(900)
    pg.keyboard.press('Escape')
    pg.wait_for_timeout(300)
    certo('Escape fecha a janela e não a ficha', pg.locator('#fp-sheet').count() == 0 and pg.locator('#fp-detail').count() == 1)
    pg.click('[data-fp=choose]')
    pg.wait_for_timeout(900)
    pg.click('[data-fp=fs-close]')
    certo('o ✕ fecha a janela', pg.locator('#fp-sheet').count() == 0)
    pg.click('[data-fp=trailer]')
    pg.wait_for_timeout(800)
    certo('trailer: leitor inteiro, sem capa e com os termos', pg.locator('.fp-tr-tos').count() == 1 and pg.locator('.fp-tr-load').count() == 0)
    pg.keyboard.press('Escape')
    pg.click('[data-fp=later]')
    pg.wait_for_timeout(800)
    certo('Mais tarde alterna', pg.get_attribute('[data-fp=later]', 'aria-pressed') == 'false')
    vai(pg, '#/detail/series/tt9000002/tt9000002%3A2%3A2', 2500)
    certo('endereço com vídeo abre a janela', pg.locator('#fp-sheet').count() == 1)
    pg.keyboard.press('Escape')
    pg.wait_for_timeout(300)
    certo('episódio aberto: linha, Visto e sem separador de episódios', texto(pg, '.fp-d-epline').startswith('T2:E2') and visivel(pg, 'seen') and not visivel(pg, 'tab-eps'), texto(pg, '.fp-d-epline'))
    pg.click('[data-fp=seen]')
    pg.wait_for_timeout(900)
    certo('episódio: marca visto', pg.get_attribute('[data-fp=seen]', 'aria-pressed') == 'true')
    pg.screenshot(path=os.path.join(OUT, 'episodio-412.png'))
    vai(pg, '#/detail/movie/tt9000001')
    certo('filme: Continuar com barra', texto(pg, '[data-fp=play]') == 'Continuar' and pg.locator('.fp-d-play-bar').is_visible(), texto(pg, '[data-fp=play]'))
    pg.click('[data-fp=seen]')
    pg.wait_for_timeout(900)
    certo('filme: visto passa a Ver', texto(pg, '[data-fp=play]') == 'Ver')
    pg.click('[data-fp=play]')
    pg.wait_for_timeout(1200)
    pg.screenshot(path=os.path.join(OUT, 'fontes-412.png'))
    ALTURAS = "[...document.querySelectorAll('.fv-cartao')].map(c=>{const u=[...c.children].filter(n=>n.offsetParent).pop();return Math.round(c.getBoundingClientRect().bottom-u.getBoundingClientRect().bottom)})"
    certo('cartões sem detalhes: sem vazio em baixo', all(x <= 14 for x in pg.evaluate(ALTURAS)), pg.evaluate(ALTURAS))
    pg.click('[data-fp=fs-details]')
    pg.wait_for_timeout(300)
    pg.screenshot(path=os.path.join(OUT, 'fontes-detalhes-412.png'))
    pg.click('[data-fp=fs-details]')
    tocadas = "window.__native.filter(x=>x.m==='playSessionX').map(x=>JSON.stringify(x.a))"
    pg.click('[data-fp=best]')
    pg.wait_for_timeout(600)
    l = pg.evaluate(tocadas)
    certo('tocar a melhor: o leitor recebe o 4K e a janela fecha', len(l) == 1 and 'video.test/a.mkv' in l[0] and pg.locator('#fp-sheet').count() == 0, l)
    pg.wait_for_timeout(4200)   # o leitor ignora um segundo toque nos 4 s seguintes
    pg.click('[data-fp=choose]')
    pg.wait_for_timeout(900)
    pg.locator('[data-fp=source]', has_text='Addon inventado').nth(1).click()
    pg.wait_for_timeout(600)
    l = pg.evaluate(tocadas)
    certo('escolher uma: o leitor recebe essa e a janela fecha', len(l) == 2 and 'video.test/b.mkv' in l[1] and pg.locator('#fp-sheet').count() == 0, l)

    # ---------- «em uso» ----------
    pg.wait_for_timeout(4200)
    FONTES[:] = [{'name': '[TB+] Inventado 1080p', 'description': 'Titulo.1080p.mkv', 'url': 'https://video.test/tb.mkv'}]
    pg.evaluate("(()=>{const s={busy:{TB:true},banner:'O TorBox está em uso noutro aparelho.'};FP.emUso.fetch=FP.emUso.fresh=()=>Promise.resolve(s)})()")
    vai(pg, '#/', 500)
    pg.evaluate("FP.router.go('#/detail/movie/tt9000001')")
    pg.wait_for_timeout(1500)
    pg.click('[data-fp=choose]') if pg.locator('[data-fp=choose]').is_visible() else pg.click('[data-fp=play]')
    pg.wait_for_timeout(1500)
    certo('em uso: aviso e cartão marcado', 'em uso' in pg.inner_text('#fp-sheet').lower() and pg.locator('.fv-cartao.is-uso').count() >= 1, pg.inner_text('#fp-sheet')[:300])
    pg.screenshot(path=os.path.join(OUT, 'fontes-em-uso-412.png'))
    antes = len(pg.evaluate(tocadas))
    pg.locator('[data-fp=source]').first.click()
    certo('em uso: pergunta antes de tocar', pg.locator('.fv-pergunta').count() == 1 and len(pg.evaluate(tocadas)) == antes)
    certo('voltar do Android fecha só a pergunta', pg.evaluate('window.gfBack()') is True and pg.locator('.fv-pergunta').count() == 0 and pg.locator('#fp-sheet').count() == 1)
    pg.locator('[data-fp=source]').first.click()
    pg.keyboard.press('Escape')
    certo('Escape fecha só a pergunta', pg.locator('.fv-pergunta').count() == 0 and pg.locator('#fp-sheet').count() == 1)
    pg.locator('[data-fp=source]').first.click()
    pg.click('[data-fp=fs-confirm]')
    pg.wait_for_timeout(600)
    certo('em uso: «Continuar» toca e fecha', len(pg.evaluate(tocadas)) == antes + 1 and pg.locator('#fp-sheet').count() == 0 and pg.locator('.fv-pergunta').count() == 0)
    vai(pg, '#/detail/movie/tt9999999', 2500)
    certo('sem ficha: aviso', 'Não foram encontrados metadados!' in pg.inner_text('#fp-detail'))
    vai(pg, '#/', 800)
    certo('ao sair tira as marcas da ficha', pg.evaluate("!document.documentElement.hasAttribute('data-fp-dp') && !document.getElementById('fp-sheet')"))
    certo('telemóvel: sem erros de página', not pg.erros, pg.erros)
    ctx.close()

    # ---------- barra por cima da imagem, datas, vermelho e o olho ----------
    ctx, pg = abre(b, '412')
    vai(pg, '#/detail/series/tt9000002')
    barra = "(()=>{const s=getComputedStyle(document.querySelector('.fx-topo'));return [s.backgroundImage!=='none', s.borderBottomColor]})()"
    pg.evaluate('scrollTo(0,120)'); pg.wait_for_timeout(300)
    certo('barra sem linha enquanto a imagem está por baixo', pg.evaluate(barra) == [True, 'rgba(0, 0, 0, 0)'], pg.evaluate(barra))
    pg.evaluate('scrollTo(0,900)'); pg.wait_for_timeout(300)
    certo('barra com fundo e linha depois de rolar', pg.evaluate(barra)[0] is False and pg.evaluate(barra)[1] != 'rgba(0, 0, 0, 0)', pg.evaluate(barra))
    certo('datas na língua', '2 fev. 2025' in pg.inner_text('[data-fp=panel-eps]'), pg.inner_text('[data-fp=panel-eps]')[:200])
    certo('um só vermelho da marca', pg.evaluate("getComputedStyle(document.querySelector('.fp-d-ep-next')).backgroundColor") == 'rgb(242, 67, 77)')
    vai(pg, '#/detail/movie/tt9000001')
    desenho = "document.querySelector('[data-fp=seen] path').getAttribute('d')+document.querySelector('[data-fp=seen] path').getAttribute('fill')"
    antes = pg.evaluate(desenho); pg.click('[data-fp=seen]'); pg.wait_for_timeout(900)
    certo('Visto ligado muda de desenho, não só de cor', pg.evaluate(desenho) != antes)
    pg.screenshot(path=os.path.join(OUT, 'filme-visto-412.png'))
    ctx.close()

    # ---------- nada salta quando os dados chegam ----------
    for forma in ('360', '412', '1280'):
        ctx, pg = abre(b, forma, calmo=True)
        vai(pg, '#/', 1500)
        pg.evaluate("FP.addons._m=FP.addons.meta;FP.addons.meta=function(t,i){return new Promise(function(ok){window.__solta=ok}).then(function(){return FP.addons._m(t,i)})};FP.openTitle({id:'tt9000001',type:'movie',name:'A Maré de Inverno'})")
        pg.wait_for_timeout(500)
        pg.screenshot(path=os.path.join(OUT, 'a-carregar-%s.png' % forma))
        onde = "JSON.stringify(['play','later'].map(k=>{const r=document.querySelector('#fp-detail [data-fp='+k+']').getBoundingClientRect();return [Math.round(r.x),Math.round(r.y)]}))"
        a = pg.evaluate(onde)
        pg.evaluate('window.__solta()')
        pg.wait_for_timeout(3000)
        certo(forma + ': o botão principal e as ações não mudam de sítio', a == pg.evaluate(onde), (a, pg.evaluate(onde)))
        ctx.close()

    # ---------- Mac e navegador: largo e teclado ----------
    ctx, pg = abre(b, '1280')
    vai(pg, '#/detail/movie/tt9000001')
    certo('largo: marca data-fp-dw', pg.evaluate("document.documentElement.getAttribute('data-fp-dw')") == '1')
    certo('largo: a primeira vista tem as ações e o convite', pg.evaluate("document.querySelector('[data-fp=cue]').getBoundingClientRect().bottom <= innerHeight"))
    certo('largo: faltam', 'faltam 1h 27min' in texto(pg, '[data-fp=play]'), texto(pg, '[data-fp=play]'))
    certo('Mac com Continuar: Outra fonte', texto(pg, '[data-fp=choose]') == 'Outra fonte')
    ordem = []
    pg.focus('[data-fp=play]')
    for _ in range(6):
        ordem.append(pg.evaluate("document.activeElement.getAttribute('data-fp')"))
        pg.keyboard.press('Tab')
    certo('teclado: ordem das ações', ordem == ['play', 'later', 'trailer', 'seen', 'choose', 'cue'], ordem)
    pg.focus('[data-fp=cue]')
    pg.keyboard.press('Enter')
    pg.wait_for_timeout(900)
    certo('o convite leva à fila do elenco', pg.evaluate("scrollY > 200 && document.activeElement.getAttribute('data-fp') === 'cast'"))
    pg.screenshot(path=os.path.join(OUT, 'filme-elenco-1280.png'))
    vai(pg, '#/detail/series/tt9000002')
    pg.locator('[data-fp=episode]').first.focus()
    pg.keyboard.press('ArrowRight')
    certo('setas andam na fila de episódios', pg.evaluate("document.activeElement.getAttribute('data-vid')") == 'tt9000002:1:2')
    pg.locator('[data-fp=episode]').nth(1).scroll_into_view_if_needed()
    pg.wait_for_timeout(700)
    pg.screenshot(path=os.path.join(OUT, 'serie-episodios-1280.png'))
    pg.set_viewport_size({'width': 800, 'height': 900})
    pg.wait_for_timeout(700)
    certo('ao estreitar passa ao outro desenho', pg.evaluate("document.documentElement.getAttribute('data-fp-dp')") == '1' and pg.locator('[data-fp=tab-eps]').is_visible())
    certo('Mac: sem erros de página', not pg.erros, pg.erros)
    ctx.close()
    ctx, pg = abre(b, 'web')
    vai(pg, '#/detail/series/tt9000002')
    certo('navegador: Escolher fonte com T:E', texto(pg, '[data-fp=choose]') == 'Escolher fonte · T1:E3', texto(pg, '[data-fp=choose]'))
    vai(pg, '#/detail/movie/tt9000001')
    pg.click('[data-fp=play]')
    pg.wait_for_timeout(1000)
    certo('navegador: aviso de que ainda não toca', 'ainda não está disponível' in pg.inner_text('#fp-sheet'))
    certo('navegador: sem erros de página', not pg.erros, pg.erros)
    ctx.close()
    b.close()
srv.shutdown()
shutil.rmtree(tmp)
print('FALHAS: ' + ', '.join(falhas) if falhas else 'TUDO CERTO')
sys.exit(1 if falhas else 0)
