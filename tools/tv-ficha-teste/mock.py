#!/usr/bin/env python3
"""Servidor de mentira para a prova da ficha da TV: a API da conta (com UM addon de mentira que dá fontes), um Cinemeta (fichas, catálogos por género) e imagens
geradas na hora (fundos, capas, miniaturas de episódios). Regista o que a app grava na conta (GET /_log) para provar que "Mais Tarde" e "Visto" gravam.
Uso: mock.py PORTA [PASTA_DOS_VIDEOS]. Emulador: http://10.0.2.2:PORTA/. Não há chaves de Real-Debrid/TorBox em lado nenhum."""
import sys, os, io, json, re, urllib.parse
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
PORT = int(sys.argv[1])
MEDIA = sys.argv[2] if len(sys.argv) > 2 else ''
HERE = os.path.dirname(os.path.abspath(__file__))
BASE = f'http://10.0.2.2:{PORT}'
LOG = []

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
    'tt1000002': m('tt1000002', 'movie', 'Meia-Noite em Lisboa', releaseInfo='2024', runtime='121 min', genres=['Drama', 'Romance'], imdbRating='7.8'),
    'tt1000003': m('tt1000003', 'movie', 'Filme Sem Trailer', trailerStreams=[]),
    'tt1000004': m('tt1000004', 'movie', 'Filme Sem Elenco', cast=[]),
    'tt1000005': m('tt1000005', 'movie', 'O Senhor dos Anéis: A Sociedade do Anel – Edição Estendida do Realizador', releaseInfo='2001', runtime='228 min', genres=['Aventura', 'Fantasia'], imdbRating='8.9'),
    'tt1000006': m('tt1000006', 'movie', 'Filme Sem Semelhantes', genres=['Erro']),
    'tt1000007': m('tt1000007', 'series', 'Série Teste', releaseInfo='2022–2024', runtime='45 min', genres=['Drama', 'Crime'], imdbRating='8.4', videos=vids('tt1000007')),
}
def catalog(type_, genre):
    if genre == 'Erro': return None
    if type_ == 'series': return [m(f'tt10002{i:02d}', 'series', f'Série Semelhante {i}') for i in range(1, 13)]
    ms = [m(f'tt10001{i:02d}', 'movie', f'Semelhante {i}') for i in range(1, 13)]
    return [m('tt1000001', 'movie', 'Runner')] + ms          # inclui o próprio título: a app tem de o tirar

VIDEO = BASE + '/video/test.mp4'
def streams(sid):
    if sid == 'tt1000001': return [dict(name='[RD+] Addon Teste 4K', title='Runner.2026.2160p.WEB-DL.HDR10.DDP5.1.x265\n💾 18 GB', url=VIDEO),
                                   dict(name='[RD+] Addon Teste 1080p', title='Runner.2026.1080p.WEB-DL.x264 AAC 2.0\n💾 4 GB', url=VIDEO)]
    if sid.startswith('tt1000007'): return [dict(name='[RD+] Addon Teste 1080p', title='Serie.1080p.WEB-DL.DD+ 5.1.x264\n💾 2 GB', url=VIDEO)]
    return [dict(name='[RD+] Addon Teste 1080p', title='Filme.1080p.WEB-DL.x264 AAC 2.0\n💾 4 GB', url=VIDEO)]

ADDON = {'transportUrl': BASE + '/addon/manifest.json', 'manifest': {'id': 'mock.addon', 'name': 'Addon Teste', 'version': '1.0.0', 'resources': ['stream'], 'types': ['movie', 'series'], 'idPrefixes': ['tt']}}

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
        self.send({'result': {'addons': [ADDON]} if api == 'addonCollectionGet' else []})
    def do_GET(self):
        p = urllib.parse.unquote(self.path.split('?')[0])
        if p == '/_log': return self.send(LOG)
        mm = re.match(r'/cinemeta/meta/(\w+)/(tt\d+)\.json', p)
        if mm and mm.group(2) in METAS: return self.send({'meta': METAS[mm.group(2)]})
        mm = re.match(r'/cinemeta/catalog/(\w+)/top/genre=(.+)\.json', p)
        if mm:
            c = catalog(mm.group(1), mm.group(2))
            return self.send({'metas': c}) if c is not None else self.send({}, 500)
        if p == '/addon/manifest.json': return self.send(ADDON['manifest'])
        mm = re.match(r'/addon/stream/(\w+)/(.+)\.json', p)
        if mm: return self.send({'streams': streams(mm.group(2))})
        mm = re.match(r'/img/(bg|poster|ep)-(\d+)\.jpg', p)
        if mm and Image is not None: return self.raw(img(mm.group(1), int(mm.group(2))), 'image/jpeg')
        if p == '/stub/iframe_api.js':
            return self.raw(open(os.path.join(HERE, '..', 'tv-trailer-teste', 'iframe_stub.js'), 'rb').read(), 'application/javascript')
        if p.startswith('/video/') and MEDIA:
            f = os.path.join(MEDIA, os.path.basename(p))
            if os.path.exists(f):
                data = open(f, 'rb').read(); rng = self.headers.get('Range')
                if rng and (r := re.match(r'bytes=(\d+)-(\d*)', rng)):
                    a = int(r.group(1)); b = int(r.group(2)) if r.group(2) else len(data) - 1
                    return self.raw(data[a:b + 1], 'video/mp4', 206, {'content-range': f'bytes {a}-{b}/{len(data)}', 'accept-ranges': 'bytes'})
                return self.raw(data, 'video/mp4', 200, {'accept-ranges': 'bytes'})
        self.send({}, 404)
ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
