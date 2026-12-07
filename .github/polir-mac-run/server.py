#!/usr/bin/env python3
"""Servidor HTTPS de prova: faz de gabrielxyz404.github.io (via /etc/hosts) e serve a cópia do site do ramo em /GABIFLIX/.
O HEAD de /GABIFLIX/manifest.json pode ser atrasado (ficheiro /tmp/fp-delay, em ms) para provar que o arranque não espera pela rede.
/FramePlay/ não existe (404), como hoje. Cada pedido fica em /tmp/site.log."""
import http.server, os, socketserver, ssl, sys, time, mimetypes
ROOT = sys.argv[1]
mimetypes.add_type("application/json", ".json"); mimetypes.add_type("font/woff2", ".woff2"); mimetypes.add_type("application/manifest+json", ".webmanifest")
def delay_ms():
    try: return int(open("/tmp/fp-delay").read().strip() or 0)
    except Exception: return 0
class H(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a, **k): super().__init__(*a, directory=ROOT, **k)
    def log_message(self, *a): pass
    def translate_path(self, path):
        p = path.split("?")[0].split("#")[0]
        if not p.startswith("/GABIFLIX/"): return "/nonexistent/x"
        return super().translate_path("/" + p[len("/GABIFLIX/"):])
    def _log(self):
        with open("/tmp/site.log", "a") as f: f.write("%.3f %s %s\n" % (time.time(), self.command, self.path.split("?")[0]))
    def do_HEAD(self):
        self._log()
        if self.path.split("?")[0] == "/GABIFLIX/manifest.json": time.sleep(delay_ms() / 1000.0)
        super().do_HEAD()
    def do_GET(self):
        self._log(); super().do_GET()
import socket
class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    address_family = socket.AF_INET6
    def server_bind(self):
        self.socket.setsockopt(socket.IPPROTO_IPV6, socket.IPV6_V6ONLY, 0)
        super().server_bind()
s = S(("::", 443), H)
c = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); c.load_cert_chain("/tmp/fp-cert/cert.pem", "/tmp/fp-cert/key.pem")
s.socket = c.wrap_socket(s.socket, server_side=True)
s.serve_forever()
