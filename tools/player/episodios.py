#!/usr/bin/env python3
"""Servidor de prova do PRÓXIMO EPISÓDIO e da FONTE DE RESERVA (só no CI). Faz de dois addons de fontes ("Teste" em /a1 e "Outro" em /a2), de addon de fichas
(/a1/meta/series/ID.json) e de servidor dos vídeos (todos os arquivos tocam o mesmo ok.mp4, a velocidade fixa).
  /a1/stream/series/ttep01:1:N.json   fonte 1080p "NTb" (a que o teste toca) + uma 720p;     /a2/stream/...  uma 1080p de outro grupo
  ep3 só tem 720p no "Teste": não há fonte igual -> o player abre a janela de fontes.
  /morre.mp4     passados X bytes a ligação fecha e TODAS as seguintes dão 403 (fonte morta de vez)
  /expira.mp4?t=N  passados X bytes o link com o token atual morre (403) e o addon passa a dar o token seguinte (link renovado)
  /lento.mp4?s=N  responde logo mas só manda o vídeo ao fim de N segundos (o filme que não chega a abrir)
Uso: episodios.py PASTA PORTA   (RATE_KBPS=250 FAIL_AT=6000000 BASE=http://10.0.2.2:8000 LOG=/tmp/ep.log)"""
import json, os, re, sys, threading, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

ROOT, PORT = sys.argv[1], int(sys.argv[2])
RATE = float(os.environ.get('RATE_KBPS', '250')) * 1024
FAIL_AT = int(os.environ.get('FAIL_AT', '6000000'))
BASE = os.environ.get('BASE', 'http://10.0.2.2:%d' % PORT)
LOG = os.environ.get('LOG', '/tmp/ep.log')
lock = threading.Lock()
st = {'morreu': False, 'token': 1}


def note(s):
    with lock:
        with open(LOG, 'a') as f:
            f.write('%.3f %s\n' % (time.time(), s))


def stream(n, addon, expira=False, morre=False):
    f = 'Show.S01E0%d.1080p.WEB-DL.DDP5.1.x265-NTb.mkv' % n
    if addon == 'a1':
        first = BASE + '/ep%d.mp4' % n
        if expira and n == 1: first = BASE + '/expira.mp4?t=%d' % st['token']
        if morre and n == 1: first = BASE + '/morre.mp4'
        out = [{'name': '[RD+] Teste 1080p', 'title': f + '\n👤 12 💾 1.0 GB', 'url': first},
               {'name': '[RD+] Teste 720p', 'title': 'Show.S01E0%d.720p.WEB-DL.x264-AAA.mkv\n💾 500 MB' % n, 'url': BASE + '/ep%d-720.mp4' % n}]
        if n == 3: out = out[1:]
        return out
    return [{'name': '[RD+] Outro 1080p', 'title': 'Show.S01E0%d.1080p.WEB.x264-BBB.mkv\n💾 1.1 GB' % n, 'url': BASE + '/ep%d-b.mp4' % n}]


class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a):
        pass

    def do_HEAD(self):
        self.serve(False)

    def do_GET(self):
        self.serve(True)

    def js(self, obj):
        b = json.dumps(obj).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Access-Control-Allow-Origin', '*')
        self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)

    def serve(self, body):
        u = urlparse(self.path)
        m = re.match(r'^/(a1|a2)/meta/series/(.+)\.json$', u.path)
        if m:
            note('meta %s' % m.group(2))
            return self.js({'meta': {'id': 'ttep01', 'type': 'series', 'videos': [{'id': 'ttep01:1:%d' % n, 'season': 1, 'episode': n, 'name': 'Código das ruas' if n == 2 else 'Episódio %d' % n, 'thumbnail': BASE + '/thumb.jpg'} for n in (1, 2, 3)]}})
        m = re.match(r'^/(a1|a2)/stream/series/ttep01:1:(\d)\.json$', u.path)
        if m:
            n = int(m.group(2))
            note('streams %s ep%d' % (m.group(1), n))
            return self.js({'streams': stream(n, m.group(1), expira=True, morre=not st.get('exp'))})
        name = os.path.basename(u.path)
        if name == 'expira.mp4': st['exp'] = True   # o link novo é o do expira, não o que morre de vez
        if name in ('film.srt', 'thumb.jpg') and os.path.exists(os.path.join(ROOT, name)):
            d = open(os.path.join(ROOT, name), 'rb').read()
            self.send_response(200); self.send_header('Content-Type', 'image/jpeg' if name == 'thumb.jpg' else 'application/x-subrip; charset=utf-8'); self.send_header('Content-Length', str(len(d))); self.end_headers()
            if body: self.wfile.write(d)
            return
        if not re.match(r'^(ep\d(-b|-720)?|morre|expira|lento)\.mp4$', name):
            self.send_response(404); self.send_header('Content-Length', '0'); self.end_headers(); return
        if name == 'morre.mp4' and st['morreu']:
            note('morre.mp4 pedido depois de morrer -> 403'); self.send_response(403); self.send_header('Content-Length', '0'); self.end_headers(); return
        if name == 'expira.mp4':
            t = int(parse_qs(u.query).get('t', ['0'])[0])
            if t != st['token']:
                note('expira.mp4?t=%d (token atual %d) -> 403' % (t, st['token'])); self.send_response(403); self.send_header('Content-Length', '0'); self.end_headers(); return
        p = os.path.join(ROOT, 'ok.mp4')
        size = os.path.getsize(p)
        a, b, code = 0, size - 1, 200
        rh = self.headers.get('Range')
        if rh:
            r = re.match(r'bytes=(\d*)-(\d*)', rh)
            if r:
                if r.group(1): a = int(r.group(1))
                if r.group(2): b = int(r.group(2))
                if not r.group(1) and r.group(2): a = max(0, size - int(r.group(2))); b = size - 1
                b = min(b, size - 1); code = 206
        n = b - a + 1
        self.send_response(code)
        self.send_header('Content-Type', 'video/mp4'); self.send_header('Accept-Ranges', 'bytes'); self.send_header('Content-Length', str(n))
        if code == 206: self.send_header('Content-Range', 'bytes %d-%d/%d' % (a, b, size))
        self.end_headers()
        if not body: return
        note('%s pedido %s range=%d-%d' % (name, u.query, a, b))
        if name == 'lento.mp4': time.sleep(max(0, st.setdefault('t0', time.time()) + float(parse_qs(u.query).get('s', ['60'])[0]) - time.time()))   # conta do 1.º pedido: o VLC faz vários ao abrir
        pos, sent, t0 = a, 0, time.time()
        try:
            with open(p, 'rb') as f:
                f.seek(a)
                while sent < n:
                    if name in ('morre.mp4', 'expira.mp4') and a < FAIL_AT <= pos and not (name == 'morre.mp4' and st['morreu']) and not (name == 'expira.mp4' and st['token'] > 1):
                        with lock:
                            if name == 'morre.mp4': st['morreu'] = True
                            else: st['token'] += 1
                        note('%s FALHA em %d: o link morreu (%s)' % (name, pos, 'de vez' if name == 'morre.mp4' else 'o addon já dá o token %d' % st['token']))
                        self.connection.shutdown(2); self.close_connection = True; return
                    chunk = f.read(min(16384, n - sent))
                    if not chunk: break
                    self.wfile.write(chunk); sent += len(chunk); pos += len(chunk)
                    ahead = sent / RATE - (time.time() - t0)
                    if ahead > 0: time.sleep(ahead)
        except Exception as e:
            note('%s ligação terminou (%s) em %d' % (name, type(e).__name__, pos))


class S(ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 64

S(('0.0.0.0', PORT), H).serve_forever()
