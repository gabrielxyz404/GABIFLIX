#!/usr/bin/env python3
"""Servidor de mentira para as provas do pacote A (TV nativa): o SITE (os catálogos públicos da pasta data/ do repositório, com cabeçalhos de cache como o GitHub Pages),
a conta (login, addons, biblioteca com leitura e gravação) e um Cinemeta (fichas e pesquisa). Imagens geradas na hora. Nada de addons, nem chaves de Real-Debrid/TorBox.

Uso: mock.py PORTA RAIZ_DO_REPOSITORIO. O emulador vê-o em http://10.0.2.2:PORTA/.
  /site/...   o site (manifest.json, data/*.json)       /novo/... e /antigo/...  o mesmo, com os dois endereços do par que o app testa (o antigo responde 404, como depois de renomear)
  /api/<m>    a conta (POST)                              /cinemeta/...            fichas e pesquisa
  /img/...    imagens                                     /_log  /_ctl             registo dos pedidos e controlo (falhas, atraso, validade da cache)

Controlo (GET /_ctl?...): fail=<parte do caminho>&n=<quantos pedidos falham (-1 = todos)>  lat=<parte do caminho>&ms=<atraso>  clear=1 (tira falhas e atrasos)
  reset=1 (tudo como no início)  maxage=<segundos do Cache-Control>  libadd=<codigo>&name=<nome> (acrescenta um título ao Continuar a ver)
O registo (GET /_log) nunca leva chaves nem corpos de pedidos: só método, caminho, estado e tamanho."""
import sys, os, io, json, re, time, hashlib, threading, urllib.parse
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler

PORT = int(sys.argv[1])
ROOT = os.path.abspath(sys.argv[2])
BASE = f'http://10.0.2.2:{PORT}'
LOCK = threading.Lock()
LOG = []
RULES = []          # {'kind': 'fail'|'lat', 'part': str, 'n': int, 'ms': int}
STATE = {'maxage': 600}
LIB = {}

try:
    from PIL import Image, ImageDraw
except Exception:
    Image = None

def lib_default():
    LIB.clear()
    for i, name in enumerate(['Filme de Teste Um', 'Filme de Teste Dois', 'Filme de Teste Três'], 1):
        add_item(f'tt900000{i}', name, 2026, 10, 20 - i)

def add_item(code, name, y=2026, mo=10, day=20, offset=900000):
    LIB[code] = {'_id': code, 'type': 'movie', 'name': name, 'poster': f'{BASE}/img/poster-{int(code[-1]) % 6}.jpg', 'posterShape': 'poster',
                 'removed': False, 'temp': False, '_ctime': f'{y}-{mo:02d}-{day:02d}T20:00:00.000Z', '_mtime': f'{y}-{mo:02d}-{day:02d}T20:00:00.000Z',
                 'state': {'lastWatched': f'{y}-{mo:02d}-{day:02d}T20:00:00.000Z', 'timeWatched': offset, 'timeOffset': offset, 'overallTimeWatched': offset, 'timesWatched': 0,
                           'flaggedWatched': 0, 'duration': 2700000, 'video_id': None, 'watched': None, 'noNotif': False},
                 'behaviorHints': {'defaultVideoId': code, 'featuredVideoId': None, 'hasScheduledVideos': False}}

lib_default()

PAL = [((12, 24, 52), (232, 120, 40)), ((30, 12, 44), (230, 60, 110)), ((8, 40, 44), (80, 200, 170)), ((40, 28, 10), (240, 190, 70)), ((10, 10, 30), (90, 120, 255)), ((36, 8, 8), (250, 90, 60))]
IMGS = {}
def img(kind, n):
    k = (kind, n)
    if k in IMGS: return IMGS[k]
    if Image is None: return b''
    w, h = {'bg': (960, 540), 'poster': (300, 450), 'logo': (300, 80)}.get(kind, (300, 450))
    top, sun = PAL[n % len(PAL)]
    im = Image.new('RGB', (w, h)); d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h
        d.line([(0, y), (w, y)], fill=tuple(int(top[i] * (1 - t) + sun[i] * t * 0.6) for i in range(3)))
    r = int(min(w, h) * 0.18); cx, cy = int(w * (0.3 + 0.08 * (n % 5))), int(h * 0.42)
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=sun)
    b = io.BytesIO(); im.save(b, 'JPEG', quality=80); IMGS[k] = b.getvalue(); return IMGS[k]

def rewrite(o):
    """as imagens do catálogo (hosts externos) passam a ser as do servidor de mentira: as provas não dependem da internet"""
    if isinstance(o, dict):
        for k, v in list(o.items()):
            if k in ('poster', 'background', 'logo') and isinstance(v, str) and v.startswith('http'):
                n = int(hashlib.md5(v.encode()).hexdigest(), 16) % 6
                o[k] = f'{BASE}/img/{"bg" if k == "background" else "poster"}-{n}.jpg'
            else: rewrite(v)
    elif isinstance(o, list):
        for v in o: rewrite(v)

SITE = {}
def site_file(rel):
    """bytes e ETag de um ficheiro do site (data/*.json reescrito, manifest.json mínimo)"""
    if rel in SITE: return SITE[rel]
    if rel == 'manifest.json': raw = b'{"name":"FramePlay"}'
    else:
        p = os.path.normpath(os.path.join(ROOT, rel))
        if not p.startswith(os.path.join(ROOT, 'data')) or not os.path.isfile(p): return None
        raw = open(p, 'rb').read()
        if rel.startswith('data/') and rel.endswith('.json') and not rel.startswith('data/desc/') and not rel.endswith('search-index.json'):
            try:
                o = json.loads(raw); rewrite(o); raw = json.dumps(o, ensure_ascii=False).encode()
            except Exception: pass
    SITE[rel] = (raw, '"' + hashlib.md5(raw).hexdigest() + '"')
    return SITE[rel]

def meta_for(typ, code):
    name = LIB.get(code, {}).get('name') or f'Título {code}'
    m = {'id': code, 'type': typ, 'name': name, 'poster': f'{BASE}/img/poster-{abs(hash(code)) % 6}.jpg', 'background': f'{BASE}/img/bg-{abs(hash(code)) % 6}.jpg',
         'releaseInfo': '2026', 'runtime': '98 min', 'genres': ['Ação'], 'imdbRating': '7.0', 'description': 'Sinopse de teste.', 'cast': []}
    if typ == 'series':
        m['videos'] = [{'id': f'{code}:1:{e}', 'season': 1, 'episode': e, 'title': f'Episódio {e}', 'released': '2024-01-01T00:00:00.000Z'} for e in range(1, 4)]
    return m

def rule(path, kinds):
    """a regra que se aplica a este caminho (e gasta um dos pedidos que ela manda falhar)"""
    with LOCK:
        for r in RULES:
            if r['kind'] in kinds and r['part'] in path:
                if r['kind'] == 'fail':
                    if r['n'] == 0: continue
                    if r['n'] > 0: r['n'] -= 1
                return dict(r)
    return None

class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass

    def done(self, code, body=b'', ctype='application/json', extra=None, kind='', logbody=None):
        self.send_response(code)
        self.send_header('Content-Type', ctype); self.send_header('Content-Length', str(len(body)))
        for k, v in (extra or {}).items(): self.send_header(k, v)
        self.end_headers()
        if self.command != 'HEAD' and code != 304:
            try: self.wfile.write(body)
            except Exception: pass
        e = {'t': round(time.time(), 3), 'm': self.command, 'p': self.path.split('?')[0], 's': code, 'n': 0 if (self.command == 'HEAD' or code == 304) else len(body)}
        if kind: e['k'] = kind
        if logbody: e.update(logbody)
        with LOCK: LOG.append(e)

    def js(self, obj, code=200, **kw): self.done(code, json.dumps(obj, ensure_ascii=False).encode(), **kw)

    def faults(self):
        """atraso e falha por caminho; True = já respondeu (falha)"""
        p = self.path.split('?')[0]
        lat = rule(p, ('lat',))
        if lat: time.sleep(lat['ms'] / 1000.0)
        if rule(p, ('fail',)):
            self.done(503, b'{"error":"indisponivel"}', kind='falha-de-teste')
            return True
        return False

    def do_HEAD(self): self.do_GET()

    def do_GET(self):
        p = urllib.parse.unquote(self.path.split('?')[0]); q = urllib.parse.parse_qs(urllib.parse.urlparse(self.path).query)
        if p == '/_log':
            with LOCK: data = json.dumps(LOG).encode()
            return self._raw(data)
        if p == '/_ctl':
            with LOCK:
                if q.get('reset'): LOG.clear(); RULES.clear(); STATE['maxage'] = 600; lib_default(); SITE.clear()
                if q.get('clear'): RULES.clear()
                if q.get('maxage'): STATE['maxage'] = int(q['maxage'][0])
                if q.get('fail'): RULES.append({'kind': 'fail', 'part': q['fail'][0], 'n': int(q.get('n', ['-1'])[0]), 'ms': 0})
                if q.get('lat'): RULES.append({'kind': 'lat', 'part': q['lat'][0], 'n': -1, 'ms': int(q.get('ms', ['0'])[0])})
                if q.get('libadd'): add_item(q['libadd'][0], q.get('name', ['Novo título'])[0], 2026, 10, 25, 1200000)
                if q.get('logclear'): LOG.clear()
            return self._raw(b'{"ok":true}')
        if self.faults(): return
        m = re.match(r'^/(site|novo|antigo)/(.*)$', p)
        if m:
            which, rel = m.group(1), m.group(2)
            if which == 'antigo':                      # o repositório mudou de nome: o endereço antigo já não existe
                return self.done(404, b'Not Found', ctype='text/plain', kind='antigo')
            f = site_file(rel)
            if f is None: return self.done(404, b'Not Found', ctype='text/plain')
            raw, etag = f
            hd = {'ETag': etag, 'Cache-Control': f'max-age={STATE["maxage"]}', 'Date': time.strftime('%a, %d %b %Y %H:%M:%S GMT', time.gmtime())}
            if self.headers.get('If-None-Match') == etag: return self.done(304, b'', extra=hd, kind='304')
            return self.done(200, raw, extra=hd, kind='site')
        m = re.match(r'^/cinemeta/meta/(\w+)/(tt\d+)\.json$', p)
        if m: return self.js({'meta': meta_for(m.group(1), m.group(2))})
        m = re.match(r'^/cinemeta/catalog/(\w+)/top/search=(.*)\.json$', p)
        if m:
            typ, qs = m.group(1), m.group(2)
            return self.js({'metas': [dict(meta_for(typ, f'tt80000{i}'), name=f'{qs} {i} ({typ})') for i in range(1, 7)]})
        m = re.match(r'^/img/(bg|poster|logo)-(\d+)\.jpg$', p)
        if m and Image is not None: return self.done(200, img(m.group(1), int(m.group(2))), ctype='image/jpeg', extra={'Cache-Control': 'max-age=3600'}, kind='img')
        self.done(404, b'{}')

    def _raw(self, b, code=200): self.send_response(code); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)

    def do_POST(self):
        n = int(self.headers.get('Content-Length') or 0); body = self.rfile.read(n).decode('utf8', 'ignore')
        mm = re.match(r'^/api/(\w+)$', self.path.split('?')[0])
        if not mm: return self.done(404, b'{}')
        api = mm.group(1)
        try: b = json.loads(body)
        except Exception: b = {}
        # o registo leva só o nome da chamada e se pede a biblioteca inteira (nunca a chave, nunca o corpo)
        info = {'api': api}
        if api == 'datastoreGet': info['all'] = bool(b.get('all')); info['ids'] = len(b.get('ids') or [])
        if api == 'datastorePut': info['changes'] = len(b.get('changes') or [])
        p = self.path.split('?')[0]
        lat = rule(p, ('lat',))
        if lat: time.sleep(lat['ms'] / 1000.0)
        if rule(p, ('fail',)): return self.done(503, b'{"error":"indisponivel"}', kind='falha-de-teste', logbody=info)
        if api == 'login': return self.js({'result': {'authKey': 'chave-de-teste'}}, logbody=info)
        if api == 'addonCollectionGet': return self.js({'result': {'addons': []}}, logbody=info)
        if api == 'datastoreGet':
            with LOCK:
                items = list(LIB.values()) if b.get('all') else [LIB[i] for i in (b.get('ids') or []) if i in LIB]
                snap = json.loads(json.dumps(items))
            return self.js({'result': snap}, logbody=info)
        if api == 'datastorePut':
            with LOCK:
                for it in b.get('changes') or []:
                    if isinstance(it, dict) and it.get('_id'): LIB[it['_id']] = it
            return self.js({'result': {'success': True}}, logbody=info)
        return self.js({'result': {}}, logbody=info)

ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
