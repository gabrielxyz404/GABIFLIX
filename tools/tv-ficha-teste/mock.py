#!/usr/bin/env python3
"""Servidor de mentira para a prova da ficha da TV: a API da conta (com UM addon de mentira que dá fontes), um Cinemeta (fichas, catálogos por género) e imagens
geradas na hora (fundos, capas, miniaturas de episódios). Regista o que a app grava na conta (GET /_log) para provar que "Mais Tarde" e "Visto" gravam.
Uso: mock.py PORTA [PASTA_DOS_VIDEOS]. Emulador: http://10.0.2.2:PORTA/. Não há chaves de Real-Debrid/TorBox em lado nenhum."""
import sys, os, io, json, re, time, urllib.parse
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
PORT = int(sys.argv[1])
MEDIA = sys.argv[2] if len(sys.argv) > 2 else ''
HERE = os.path.dirname(os.path.abspath(__file__))
BASE = f'http://10.0.2.2:{PORT}'
LOG = []
# latência artificial dos pedidos do Cinemeta de mentira (ms): na rede de verdade um pedido leva ~100-300 ms; o servidor local responde em 1 ms e esconderia a diferença entre pedidos em série e em paralelo
LAT = float(os.environ.get('MOCK_LAT_MS', '0')) / 1000.0
# a Wikipédia de mentira também pode demorar (a prova das fotos precisa de apanhar o círculo com iniciais ANTES de a foto chegar)
WLAT = float(os.environ.get('MOCK_WIKI_LAT_MS', '0')) / 1000.0

try:
    from PIL import Image, ImageDraw, ImageFont, ImageFilter
except Exception:
    Image = None

def font(sz):
    for p in ('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', '/usr/share/fonts/dejavu/DejaVuSans-Bold.ttf'):
        if os.path.exists(p): return ImageFont.truetype(p, sz)
    return ImageFont.load_default()

PALETAS = [((12, 24, 52), (232, 120, 40)), ((30, 12, 44), (230, 60, 110)), ((8, 40, 44), (80, 200, 170)), ((40, 28, 10), (240, 190, 70)),
           ((10, 10, 30), (90, 120, 255)), ((36, 8, 8), (250, 90, 60))]
CACHE = {}
def img(kind, n):
    """imagem sintética parecida com um fotograma (céu em degradê, sol, montanhas, figura) para os dois cantos da ficha se verem como uma capa a sério"""
    key = (kind, n)
    if key in CACHE: return CACHE[key]
    if kind == 'face': return face(n)
    w, h = {'bg': (1920, 1080), 'poster': (500, 750), 'ep': (640, 360)}[kind]
    top, sun = PALETAS[n % len(PALETAS)]
    im = Image.new('RGB', (w, h))
    px = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h
        px.line([(0, y), (w, y)], fill=tuple(int(top[i] * (1 - t) + sun[i] * t * 0.55) for i in range(3)))
    cx, cy, r = int(w * (0.3 + 0.1 * (n % 5))), int(h * 0.42), int(min(w, h) * 0.16)
    glow = Image.new('RGB', (w, h), (0, 0, 0)); gd = ImageDraw.Draw(glow)
    gd.ellipse([cx - r * 2, cy - r * 2, cx + r * 2, cy + r * 2], fill=tuple(int(c * 0.5) for c in sun))
    glow = glow.filter(ImageFilter.GaussianBlur(r))
    from PIL import ImageChops
    im = ImageChops.add(im, glow)
    px = ImageDraw.Draw(im)
    px.ellipse([cx - r, cy - r, cx + r, cy + r], fill=sun)
    base = int(h * 0.72)
    pts = [(0, h)]
    for i in range(0, 13):
        x = int(w * i / 12); pts.append((x, base - int(h * 0.12 * (0.5 + 0.5 * ((i * 7 + n * 3) % 5) / 4))))
    pts.append((w, h))
    px.polygon(pts, fill=tuple(int(c * 0.35) for c in top))
    fx = int(w * 0.62); fh = int(h * 0.34)
    px.rectangle([fx - fh // 10, base - fh, fx + fh // 10, base + 4], fill=(6, 6, 10))
    px.ellipse([fx - fh // 8, base - fh - fh // 5, fx + fh // 8, base - fh + fh // 12], fill=(6, 6, 10))
    if kind != 'bg':
        px.text((w // 12, h - h // 6), f'#{n}', fill=(255, 255, 255), font=font(max(20, h // 12)))
    b = io.BytesIO(); im.save(b, 'JPEG', quality=82); CACHE[key] = b.getvalue(); return CACHE[key]

def face(n):
    """retrato sintético (320x400): fundo em degradê vivo, ombros e cabeça: bem diferente do círculo liso com iniciais, para a prova ver que a foto chegou"""
    w, h = 320, 400
    top, sun = PALETAS[n % len(PALETAS)]
    im = Image.new('RGB', (w, h)); px = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h
        px.line([(0, y), (w, y)], fill=tuple(int(top[i] * (1 - t) + sun[i] * t) for i in range(3)))
    skin = [(224, 172, 140), (198, 134, 96), (240, 200, 170)][n % 3]
    px.ellipse([40, 270, 280, 560], fill=(30 + 40 * (n % 3), 40, 90))
    px.ellipse([100, 70, 220, 230], fill=skin)
    px.ellipse([115, 40, 205, 120], fill=(60, 40, 30))
    b = io.BytesIO(); im.save(b, 'JPEG', quality=85); return b.getvalue()

# A Wikipédia de mentira (API em lote, como em tools/elenco-fotos/CONTRATO.md): titles=A|B|C -> pages com title, description, thumbnail e pageprops.disambiguation.
def wiki_pages(titles):
    def ok(t, n, desc='American actor', thumb=True):
        d = {'pageid': 1000 + n, 'title': t, 'description': desc}
        if thumb: d['thumbnail'] = {'source': f'{BASE}/img/face-{n}.jpg', 'width': 185, 'height': 231}
        return d
    T = {'Alan Ritchson': ok('Alan Ritchson', 1), 'Owen Wilson': ok('Owen Wilson', 2, 'American actor and comedian'),
         'Chris Evans': {'pageid': 2000, 'title': 'Chris Evans', 'pageprops': {'disambiguation': ''}, 'description': 'Topics referred to by the same term'},
         'Chris Evans (actor)': ok('Chris Evans (actor)', 3), 'Tom Foto': ok('Tom Foto', 4, 'American politician'),
         'Ator Sem Foto': ok('Ator Sem Foto', 5, 'British actress', thumb=False)}
    pages = {}
    for i, t in enumerate(titles):
        pages[str(T[t]['pageid']) if t in T else str(-1 - i)] = T[t] if t in T else {'title': t, 'missing': ''}
    return {'batchcomplete': '', 'query': {'pages': pages}}

def vids(sid, seasons=2, eps=6):
    out = []
    for s in range(1, seasons + 1):
        for e in range(1, eps + 1):
            out.append({'id': f'{sid}:{s}:{e}', 'season': s, 'episode': e, 'title': f'Episódio {e} da T{s}', 'name': f'Episódio {e} da T{s}',
                        'overview': 'Resumo curto do episódio de teste, com o texto a ocupar duas linhas para ver como as miniaturas ficam alinhadas na fila.',
                        'released': '2024-01-%02dT00:00:00.000Z' % (e + 1), 'thumbnail': f'{BASE}/img/ep-{(s * 7 + e) % 6}.jpg'})
    return out

def m(id_, type_, name, **kw):
    n = int(id_[-3:])
    d = {'id': id_, 'type': type_, 'name': name, 'poster': f'{BASE}/img/poster-{n % 6}.jpg', 'background': f'{BASE}/img/bg-{n % 6}.jpg',
         'releaseInfo': '2026', 'runtime': '98 min', 'genres': ['Ação', 'Comédia', 'Suspense'], 'imdbRating': '6.6',
         'description': 'Um transportador de elite tem de entregar um órgão vital para salvar uma menina de sete anos, mas uma organização criminosa tenta impedi-lo a cada curva da estrada.',
         'cast': ['Alan Ritchson', 'Owen Wilson', 'Rodrigo Santoro', 'Quarto Nome'], 'trailerStreams': [{'title': name, 'ytId': 'aqz-KE-bpKQ'}]}
    d.update(kw); return d

METAS = {
    'tt1000001': m('tt1000001', 'movie', 'Runner'),
    'tt1000002': m('tt1000002', 'movie', 'Meia-Noite em Lisboa', releaseInfo='2024', runtime='121 min', genres=['Drama', 'Romance'], imdbRating='7.8', cast=['Chris Evans', 'Tom Foto', 'Ator Sem Foto']),
    'tt1000003': m('tt1000003', 'movie', 'Filme Sem Trailer', trailerStreams=[]),
    'tt1000004': m('tt1000004', 'movie', 'Filme Sem Elenco', cast=[]),
    'tt1000005': m('tt1000005', 'movie', 'O Senhor dos Anéis: A Sociedade do Anel – Edição Estendida do Realizador', releaseInfo='2001', runtime='228 min', genres=['Aventura', 'Fantasia'], imdbRating='8.9'),
    'tt1000006': m('tt1000006', 'movie', 'Filme Sem Semelhantes', genres=['Erro']),
    'tt1000008': m('tt1000008', 'movie', 'Filme Lento', genres=['Ação', 'Lento']),     # um dos catálogos de género demora 4 s: a fila tem de aparecer sem o esperar e ser refinada depois
    'tt1000007': m('tt1000007', 'series', 'Série Teste', releaseInfo='2022–2024', runtime='45 min', genres=['Drama', 'Crime'], imdbRating='8.4', videos=vids('tt1000007')),
}
# Conjunto de candidatos do Cinemeta de mentira, com géneros, ano e nota, para provar a ordem de "Semelhantes" (ver Similar.java).
# Cada catálogo por género devolve só os títulos que têm esse género (como o Cinemeta), na ordem "popular" desta lista.
def cand(n, name, year, rating, genres, type_='movie', **kw):
    base = 1000100 if type_ == 'movie' else 1000200
    return m(f'tt{base + n}', type_, name, releaseInfo=str(year), imdbRating=str(rating), genres=genres, **kw)
POOL = {
    'movie': [
        cand(1, 'Riso Solto', 2026, 8.4, ['Comédia']),                                   # popular e bem cotado, mas só 1 género em comum com o Runner
        cand(2, 'Explosão Total', 1998, 8.0, ['Ação']),
        cand(3, 'Fuga em Alta Velocidade', 1995, 6.0, ['Ação', 'Comédia', 'Suspense']),  # os 3 géneros, mas muito antigo
        cand(4, 'Dupla Perfeita', 2025, 7.1, ['Ação', 'Comédia', 'Suspense']),           # os 3 géneros e do mesmo ano: tem de ser o 1o
        cand(5, 'Noite de Gala', 2024, 9.0, ['Drama', 'Romance']),                       # nada em comum: não pode aparecer
        cand(6, 'Perseguição Final', 2024, 6.9, ['Ação', 'Suspense']),
        cand(7, 'Agente Duplo', 2023, 6.5, ['Ação', 'Comédia']),
        cand(8, 'Mistério na Estrada', 2026, 7.3, ['Suspense', 'Mistério']),
        cand(9, 'Sem Capa', 2026, 7.0, ['Ação', 'Comédia', 'Suspense'], poster=''),      # sem capa: fora
    ] + [cand(10 + i, f'Ação Solo {i + 1}', 2000 + i, 6.0 + i / 10, ['Ação']) for i in range(10)]
      + [cand(30, 'Lento Um', 2026, 9.0, ['Ação', 'Lento']), cand(31, 'Lento Dois', 2026, 8.9, ['Ação', 'Lento'])],
    'series': [
        cand(1, 'Crime em Família', 2023, 8.1, ['Drama', 'Crime'], 'series'),
        cand(2, 'Só Drama', 2022, 8.9, ['Drama'], 'series'),
        cand(3, 'Só Crime', 2010, 7.0, ['Crime'], 'series'),
    ] + [cand(4 + i, f'Série Semelhante {i + 1}', 2015 + i, 7.0, ['Drama'], 'series') for i in range(10)],
}
def catalog(type_, genre):
    if genre == 'Erro': return None
    if genre == 'Lento': time.sleep(4)
    own = [m('tt1000001', 'movie', 'Runner')] if type_ == 'movie' else []       # inclui o próprio título: a app tem de o tirar
    return own + [x for x in POOL.get(type_, []) if genre in x['genres']]

# REAL_META=1: títulos que o servidor de mentira não conhece vêm do Cinemeta de verdade (sem chaves de nada; só o runner com internet). A sinopse portuguesa de alguns títulos
# (a que a app lê do site) é posta à mão, para a prova mostrar o mesmo comprimento de texto da TV.
REAL_META = os.environ.get('REAL_META') == '1'
REAL_CACHE = {}
PT_DESC = {
    'tt0363771': 'Durante os bombardeios da Segunda Guerra Mundial de Londres, quatro irmãos ingleses são enviados para uma casa de campo onde eles estarão seguros. Um dia, Lucy encontra um guarda-roupa que a transporta para um mundo mágico chamado Nárnia. Depois de voltar, ela logo volta a Nárnia com seus irmãos.',
    'tt10676052': 'No vibrante cenário de um mundo retrofuturista inspirado nos anos 1960, a Primeira Família da Marvel é forçada a equilibrar seus papéis como heróis com a força de seus laços familiares, enquanto defendem a Terra de um deus espacial voraz chamado Galactus e sua enigmática arauta, a Surfista Prateada.',
}
def real_meta(type_, id_):
    if id_ in REAL_CACHE: return REAL_CACHE[id_]
    try:
        import urllib.request
        d = json.loads(urllib.request.urlopen(f'https://v3-cinemeta.strem.io/meta/{type_}/{id_}.json', timeout=20).read())['meta']
        if id_ in PT_DESC: d['description'] = PT_DESC[id_]
        REAL_CACHE[id_] = d
        return d
    except Exception as e:
        print('real_meta falhou', id_, e, flush=True); return None

VIDEO = BASE + '/video/test.mp4'
def V(tag): return VIDEO + '?s=' + tag        # cada fonte tem o seu "?s=": o registo dos pedidos de vídeo prova QUAL tocou
# Três addons de mentira com os formatos de texto do Torrentio, do TorrentsDB e do Comet (sem chaves de Real-Debrid/TorBox: os links são todos o mesmo vídeo de teste).
# O Comet responde 5 s depois (chegada aos poucos); só o filme Runner (tt1000001) tem fontes variadas, os outros títulos têm uma ou duas.
def streams(sid, addon=1):
    if sid == 'tt1000001':
        if addon == 1: return [dict(name='[RD+] Torrentio 4k DV | HDR', title='Runner.2026.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n👤 120 💾 18.4 GB ⚙️ ThePirateBay\nPortuguese / English', url=V('a1')),
                               dict(name='[RD+] Torrentio 1080p', title='Runner.2026.1080p.WEB-DL.x264 AAC 2.0\n👤 40 💾 4 GB ⚙️ 1337x', url=V('a2')),
                               dict(name='[RD download] Torrentio 720p', title='Runner.2026.720p.WEBRip.x264.AAC\n👤 9 💾 1.2 GB ⚙️ 1337x', url=V('a3'))]
        if addon == 2: return [dict(name='TorrentsDB TB+ 4K', title='Runner.2026.2160p.BluRay.HDR.DDP5.1\n💾 14,2 GB', url=V('b1')),
                               dict(name='TorrentsDB TB+ 1080p', title='Runner.2026.1080p.BluRay.x264.DTS 5.1\n💾 8.7 GB', url=V('b2')),
                               dict(name='TorrentsDB TB⬇️ 4K', title='Runner.2026.2160p.REMUX.DV.HDR.TrueHD.Atmos.7.1\n💾 52.8 GB', url=V('b3')),
                               dict(name='TorrentsDB TB+ 720p', title='Runner.2026.720p.HDTV\n💾 900 MB', url=V('b4'))]
        return [dict(name='[RD⚡] Comet 4k', description='📄 Runner.2026.2160p.WEB-DL.SDR.DDP5.1.PT-BR\n💾 9.9 GB 👤 12', url=V('c1')),
                dict(name='[RD⚡] Comet 1080p', description='📄 Runner.2026.1080p.WEBRip.x265.AAC2.0.Legendas PT\n💾 2.3 GB 👤 30', url=V('c2')),
                dict(name='[RD⚡] Comet 480p', description='📄 Runner.2026.480p.DVDRip\n💾 700 MB', url=V('c3'))]
    if addon != 1: return []
    if sid.startswith('tt1000007'): return [dict(name='[RD+] Addon Teste 1080p', title='Serie.1080p.WEB-DL.DD+ 5.1.x264\n💾 2 GB', url=VIDEO)]
    return [dict(name='[RD+] Addon Teste 1080p', title='Filme.1080p.WEB-DL.x264 AAC 2.0\n💾 4 GB', url=VIDEO)]

def addon_def(n, name):
    return {'transportUrl': f'{BASE}/addon{"" if n == 1 else n}/manifest.json', 'manifest': {'id': f'mock.addon{n}', 'name': name, 'version': '1.0.0', 'resources': ['stream'], 'types': ['movie', 'series'], 'idPrefixes': ['tt']}}
ADDONS = [addon_def(1, 'Torrentio'), addon_def(2, 'TorrentsDB'), addon_def(3, 'Comet')]
ADDON = ADDONS[0]

class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def send(self, obj, code=200):
        b = json.dumps(obj).encode()
        self.send_response(code); self.send_header('content-type', 'application/json'); self.send_header('access-control-allow-origin', '*'); self.send_header('content-length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def raw(self, b, ctype, code=200, extra=None):
        self.send_response(code); self.send_header('content-type', ctype); self.send_header('content-length', str(len(b)))
        for k, v in (extra or {}).items(): self.send_header(k, v)
        self.end_headers(); self.wfile.write(b)
    def do_POST(self):
        n = int(self.headers.get('content-length') or 0); body = self.rfile.read(n).decode('utf8', 'ignore')
        mm = re.search(r'/api/(\w+)', self.path); api = mm.group(1) if mm else '?'
        try: LOG.append({'api': api, 'body': json.loads(body)})
        except Exception: LOG.append({'api': api, 'body': body[:300]})
        self.send({'result': {'addons': ADDONS} if api == 'addonCollectionGet' else []})
    def do_GET(self):
        p = urllib.parse.unquote(self.path.split('?')[0])
        if p == '/_log': return self.send(LOG)
        if p == '/wiki/w/api.php':
            tt = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query).get('titles', [''])[0].split('|')
            LOG.append({'api': 'wiki', 'titles': tt, 'ua': self.headers.get('User-Agent', '')[:40]})
            if WLAT: time.sleep(WLAT)
            return self.send(wiki_pages(tt))
        if p.startswith('/cinemeta/') and LAT: time.sleep(LAT)
        mm = re.match(r'/cinemeta/meta/(\w+)/(tt\d+)\.json', p)
        if mm and mm.group(2) in METAS: return self.send({'meta': METAS[mm.group(2)]})
        if REAL_META and (mm := re.match(r'/cinemeta/meta/(\w+)/(tt\d+)\.json', p)):
            r = real_meta(mm.group(1), mm.group(2))      # só na prova dos desenhos da ficha (REAL_META=1): o Cinemeta de verdade, para as imagens e textos serem os reais
            if r: return self.send({'meta': r})
        mm = re.match(r'/cinemeta/catalog/(\w+)/top/genre=(.+)\.json', p)
        if mm:
            c = catalog(mm.group(1), mm.group(2))
            return self.send({'metas': c}) if c is not None else self.send({}, 500)
        mm = re.match(r'/addon(\d?)/manifest\.json', p)
        if mm: return self.send(ADDONS[int(mm.group(1) or 1) - 1]['manifest'])
        mm = re.match(r'/addon(\d?)/stream/(\w+)/(.+)\.json', p)
        if mm:
            n = int(mm.group(1) or 1)
            if n == 3: time.sleep(11)         # o Comet chega depois dos outros
            return self.send({'streams': streams(mm.group(3), n)})
        mm = re.match(r'/img/(bg|poster|ep|face)-(\d+)\.jpg', p)
        if mm and Image is not None: return self.raw(img(mm.group(1), int(mm.group(2))), 'image/jpeg')
        if p == '/stub/iframe_api.js':
            return self.raw(open(os.path.join(HERE, 'iframe_stub.js'), 'rb').read(), 'application/javascript')
        if p.startswith('/video/') and MEDIA:
            if 's=' in self.path: LOG.append({'api': 'video', 'q': self.path.split('?', 1)[1][:40]})
            f = os.path.join(MEDIA, os.path.basename(p))
            if os.path.exists(f):
                data = open(f, 'rb').read(); rng = self.headers.get('Range')
                if rng and (r := re.match(r'bytes=(\d+)-(\d*)', rng)):
                    a = int(r.group(1)); b = int(r.group(2)) if r.group(2) else len(data) - 1
                    return self.raw(data[a:b + 1], 'video/mp4', 206, {'content-range': f'bytes {a}-{b}/{len(data)}', 'accept-ranges': 'bytes'})
                return self.raw(data, 'video/mp4', 200, {'accept-ranges': 'bytes'})
        self.send({}, 404)
ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
