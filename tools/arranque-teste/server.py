"""Fonte de mentira para medir o arranque: /r/<ms>/f.mkv é o serviço que resolve o link (demora <ms> e redireciona, como os addons de debrid);
/f/f.mkv é o ficheiro, com <LAT> ms até ao primeiro byte (ligação + TLS) e um débito máximo por ligação. Escreve cada pedido em stdout."""
import os, re, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
DIR, PORT = sys.argv[1], int(sys.argv[2])
LAT, BPS = int(os.environ.get('LAT', '150')) / 1000, float(os.environ.get('MBPS', '60')) * 125000
T0 = time.time()
def log(*a): print('%.3f' % (time.time() - T0), *a, flush=True)
class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def do_HEAD(self): self.do_GET(True)
    def do_GET(self, head=False):
        p, rng = self.path.split('?')[0], self.headers.get('Range') or '-'
        if p.startswith('/marca/'):
            log('MARCA', p[7:]); self.send_response(200); self.send_header('Content-Length', '0'); self.end_headers(); return
        m = re.match(r'/r/(\d+)/(.+)', p)
        if m:
            log('RESOLVE', rng, (self.headers.get('User-Agent') or '')[:20]); time.sleep(int(m.group(1)) / 1000)
            self.send_response(302); self.send_header('Location', '/f/' + m.group(2)); self.send_header('Content-Length', '0'); self.end_headers(); return
        f = os.path.join(DIR, os.path.basename(p))
        if not p.startswith('/f/') or not os.path.isfile(f):
            self.send_response(404); self.send_header('Content-Length', '0'); self.end_headers(); return
        size = os.path.getsize(f); a, b = 0, size - 1
        m = re.match(r'bytes=(\d*)-(\d*)', rng)
        if m:
            if m.group(1): a = int(m.group(1)); b = int(m.group(2)) if m.group(2) else b
            else: a = size - int(m.group(2))
        log('FICHEIRO', 'de %.1f%%' % (100 * a / size), rng, (self.headers.get('User-Agent') or '')[:20]); time.sleep(LAT)
        self.send_response(206 if m else 200); self.send_header('Content-Type', 'video/x-matroska'); self.send_header('Accept-Ranges', 'bytes')
        self.send_header('Content-Length', str(max(0, b - a + 1)))
        if m: self.send_header('Content-Range', 'bytes %d-%d/%d' % (a, b, size))
        self.end_headers()
        if head: return
        try:
            with open(f, 'rb') as fh:
                fh.seek(a); left = b - a + 1; t = time.time(); sent = 0
                while left > 0:
                    d = fh.read(min(65536, left))
                    if not d: break
                    self.wfile.write(d); left -= len(d); sent += len(d)
                    w = sent / BPS - (time.time() - t)
                    if w > 0: time.sleep(w)
        except (BrokenPipeError, ConnectionResetError): self.close_connection = True
ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
