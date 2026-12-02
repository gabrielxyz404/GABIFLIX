#!/usr/bin/env python3
"""Servidor de ficheiros que imita o GitHub Pages: gzip nos textos, Cache-Control: max-age=600, ETag e 304.
Uso: servidor.py RAIZ PORTA [ficheiro_a_injetar]"""
import sys, os, gzip, hashlib, mimetypes, threading
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, unquote
RAIZ = os.path.abspath(sys.argv[1]); PORTA = int(sys.argv[2]); INJECT = open(sys.argv[3]).read() if len(sys.argv) > 3 else None   # INJECT: texto posto antes de </head> do index.html (medições no WebView do emulador)
BIND = os.environ.get('BIND', '127.0.0.1')
TEXTO = ('text/', 'application/javascript', 'application/json', 'image/svg', 'application/wasm', 'application/manifest')
mimetypes.add_type('application/wasm', '.wasm'); mimetypes.add_type('application/javascript', '.js')
CACHE = {}
class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def do_GET(self):
        p = unquote(urlparse(self.path).path)
        if p.endswith('/'): p += 'index.html'
        f = os.path.abspath(os.path.join(RAIZ, p.lstrip('/')))
        if not f.startswith(RAIZ) or not os.path.isfile(f):
            self.send_response(404); self.send_header('Content-Length', '0'); self.end_headers(); return
        ct = mimetypes.guess_type(f)[0] or 'application/octet-stream'
        st = os.stat(f); key = (f, st.st_mtime_ns)
        if key not in CACHE:
            data = open(f, 'rb').read()
            if INJECT and f == os.path.join(RAIZ, 'index.html'): data = data.replace(b'</head>', INJECT.encode() + b'</head>', 1)
            gz = gzip.compress(data, 6) if ct.startswith(TEXTO) else None
            CACHE[key] = (data, gz, '"%s"' % hashlib.md5(data).hexdigest())
        data, gz, etag = CACHE[key]
        if self.headers.get('If-None-Match') == etag:
            self.send_response(304); self.send_header('ETag', etag); self.send_header('Cache-Control', 'max-age=600'); self.send_header('Content-Length', '0'); self.end_headers(); return
        body = gz if (gz is not None and 'gzip' in (self.headers.get('Accept-Encoding') or '')) else data
        self.send_response(200); self.send_header('Content-Type', ct); self.send_header('ETag', etag); self.send_header('Cache-Control', 'max-age=600')
        if body is gz: self.send_header('Content-Encoding', 'gzip')
        self.send_header('Content-Length', str(len(body))); self.end_headers()
        try: self.wfile.write(body)
        except Exception: pass
ThreadingHTTPServer((BIND, PORTA), H).serve_forever()
