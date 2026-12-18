#!/usr/bin/env python3
"""Servidor HTTP com Range para a prova «arranque e saltos rápidos»: imita uma fonte de debrid (Accept-Ranges, 206) com latência simulada por pedido.
Uso: servidor.py PASTA PORTO   |   env: LATENCY_MS (por pedido, antes de responder; padrão 80), RATE_MBPS (0 = sem limite; por ligação, como um link de debrid), LOG (ficheiro).
Cada pedido fica no LOG como: <epoch> <inicio_do_Range> <fim> <tamanho_total> -> permite contar pedidos novos por salto e ver se o demuxer volta ao início."""
import http.server, os, re, socketserver, sys, time, threading

LAT = float(os.environ.get("LATENCY_MS", "80")) / 1000.0
RATE = float(os.environ.get("RATE_MBPS", "0")) * 1e6 / 8.0
LOG = os.environ.get("LOG", "/tmp/arranque-servidor.log")
lock = threading.Lock()

def reg(line):
    with lock, open(LOG, "a") as f: f.write(line + "\n")

class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self): self.serve(True)
    def do_HEAD(self): self.serve(False)
    def serve(self, body):
        path = self.translate_path(self.path)
        if not os.path.isfile(path): self.send_error(404); return
        size = os.path.getsize(path); a, b, code = 0, size - 1, 200
        m = re.match(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        if m:
            if m.group(1) == "": a = max(0, size - int(m.group(2)))
            else:
                a = int(m.group(1))
                if m.group(2): b = min(size - 1, int(m.group(2)))
            code = 206
        if a >= size: self.send_error(416); return
        reg("%.3f %s %d %d %d %d" % (time.time(), "HEAD" if not body else "GET", a, b, size, id(self) % 100000))
        if LAT > 0: time.sleep(LAT)
        self.send_response(code)
        self.send_header("Content-Type", self.guess_type(path))
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(b - a + 1))
        if code == 206: self.send_header("Content-Range", "bytes %d-%d/%d" % (a, b, size))
        self.end_headers()
        if body:
            with open(path, "rb") as f:
                f.seek(a); left = b - a + 1; t0 = time.time(); sent = 0; marca = 0; cid = "%d" % (id(self) % 100000)
                try:
                    while left > 0:
                        n = min(65536, left); d = f.read(n)
                        if not d: break
                        self.wfile.write(d); left -= len(d); sent += len(d)
                        if sent - marca >= 131072: marca = sent; reg("%.3f PROG %s %d %d" % (time.time(), cid, a, sent))
                        if RATE > 0:
                            ahead = sent / RATE - (time.time() - t0)
                            if ahead > 0: time.sleep(ahead)
                except Exception: pass
                reg("%.3f FIM %s %d %d" % (time.time(), cid, a, sent))

class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    request_queue_size = 64

if __name__ == "__main__":
    os.chdir(sys.argv[1]); open(LOG, "w").close()
    S(("0.0.0.0", int(sys.argv[2])), H).serve_forever()
