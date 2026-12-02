#!/usr/bin/env python3
"""Servidor de vídeo para os testes do player: suporta Range, HEAD e limite de velocidade por ligação.
Uso: stream_server.py PASTA PORTA [KB_POR_SEGUNDO (0 = sem limite)]"""
import sys, os, time, mimetypes
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
RAIZ = os.path.abspath(sys.argv[1]); PORTA = int(sys.argv[2]); KBPS = int(sys.argv[3]) if len(sys.argv) > 3 else 0
class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def _file(self):
        f = os.path.abspath(os.path.join(RAIZ, self.path.split('?')[0].lstrip('/')))
        return f if f.startswith(RAIZ) and os.path.isfile(f) else None
    def _serve(self, body):
        f = self._file()
        if not f: self.send_response(404); self.send_header('Content-Length', '0'); self.end_headers(); return
        size = os.path.getsize(f); ct = mimetypes.guess_type(f)[0] or 'video/x-matroska'; a, z = 0, size - 1; code = 200
        r = self.headers.get('Range')
        if r and r.startswith('bytes='):
            p = r[6:].split('-'); a = int(p[0]) if p[0] else size - int(p[1]); z = int(p[1]) if len(p) > 1 and p[1] and p[0] else size - 1; z = min(z, size - 1); code = 206
        self.send_response(code); self.send_header('Content-Type', ct); self.send_header('Accept-Ranges', 'bytes'); self.send_header('Content-Length', str(z - a + 1))
        if code == 206: self.send_header('Content-Range', f'bytes {a}-{z}/{size}')
        self.end_headers()
        if not body: return
        try:
            with open(f, 'rb') as fh:
                fh.seek(a); left = z - a + 1; chunk = 16384; t0 = time.time(); sent = 0
                while left > 0:
                    d = fh.read(min(chunk, left)); self.wfile.write(d); left -= len(d); sent += len(d)
                    if KBPS:
                        ahead = sent / (KBPS * 1024.0) - (time.time() - t0)
                        if ahead > 0: time.sleep(ahead)
        except Exception: pass
    def do_GET(self): self._serve(True)
    def do_HEAD(self): self._serve(False)
ThreadingHTTPServer(('0.0.0.0', PORTA), H).serve_forever()
