#!/usr/bin/env python3
"""Servidor de teste com a latência de uma fonte real (debrid): espera DELAY_MS antes de cada resposta e limita o débito (BPS).
Suporta Range (o Exo pede 'bytes=N-' ao saltar). Uso: latencia.py PORTA PASTA [DELAY_MS] [BYTES_POR_SEGUNDO] [CADA_S] [PAUSA_S]
CADA_S e PAUSA_S (opcionais): a cada CADA_S segundos desde o arranque do servidor a ligação «cai» PAUSA_S segundos (nada é enviado), como uma falha da rede real."""
import os, re, sys, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler

PORT = int(sys.argv[1]); ROOT = sys.argv[2]
DELAY = int(sys.argv[3]) / 1000.0 if len(sys.argv) > 3 else 1.0
BPS = int(sys.argv[4]) if len(sys.argv) > 4 else 4_000_000
EVERY = float(sys.argv[5]) if len(sys.argv) > 5 else 0.0
PAUSE = float(sys.argv[6]) if len(sys.argv) > 6 else 0.0
T0 = time.time()

def dip_wait():
    """dentro de uma queda (a cada EVERY s, durante PAUSE s) espera que ela acabe"""
    if EVERY <= 0 or PAUSE <= 0: return
    el = time.time() - T0
    k = int(el // EVERY)
    if k >= 1:
        end = T0 + k * EVERY + PAUSE
        now = time.time()
        if now < end: time.sleep(end - now)

class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def _serve(self, head):
        path = os.path.join(ROOT, os.path.basename(self.path.split("?")[0]))
        if not os.path.isfile(path):
            self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers(); return
        time.sleep(DELAY)
        size = os.path.getsize(path); a, b = 0, size - 1; code = 200
        m = re.match(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        if m and (m.group(1) or m.group(2)):
            code = 206
            if m.group(1): a = int(m.group(1)); b = int(m.group(2)) if m.group(2) else size - 1
            else: a = max(0, size - int(m.group(2)))
            b = min(b, size - 1)
        self.send_response(code)
        self.send_header("Content-Type", "video/x-matroska"); self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(b - a + 1))
        if code == 206: self.send_header("Content-Range", "bytes %d-%d/%d" % (a, b, size))
        self.end_headers()
        if head: return
        try:
            with open(path, "rb") as f:
                f.seek(a); left = b - a + 1; due = time.time()
                while left > 0:
                    dip_wait()
                    chunk = f.read(min(262144, left)); self.wfile.write(chunk); left -= len(chunk)
                    # contra o relógio (o sleep curto do sistema demora mais do que se pede e baixava o débito); sem recuperar o que se perdeu numa queda
                    due = max(due, time.time() - 0.2) + len(chunk) / float(BPS)
                    w = due - time.time()
                    if w > 0: time.sleep(w)
        except (BrokenPipeError, ConnectionResetError): pass
    def do_GET(self): self._serve(False)
    def do_HEAD(self): self._serve(True)

ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
