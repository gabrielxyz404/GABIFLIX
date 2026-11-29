#!/usr/bin/env python3
"""Servidor de teste do download com nova tentativa (mac/tests/httpget): cada caminho conta os pedidos.
/ok sempre; /uma-falha-503* e /uma-falha-corta falham no 1.º pedido (503 / ligação fechada) e respondem no 2.º; /sempre-503; /404; /grande (4 KB)."""
import sys, collections
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
count = collections.Counter()
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def _send(self, code, body=b""):
        self.send_response(code); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        p = self.path; count[p] += 1; n = count[p]
        if p == "/ok": return self._send(200, b"legenda-ok")
        if p.startswith("/uma-falha-503"): return self._send(503) if n == 1 else self._send(200, b"legenda-ok")
        if p == "/uma-falha-corta":
            if n == 1: self.connection.close(); return
            return self._send(200, b"legenda-ok")
        if p == "/sempre-503": return self._send(503)
        if p == "/grande": return self._send(200, b"x" * 4096)
        return self._send(404)
ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1])), H).serve_forever()
