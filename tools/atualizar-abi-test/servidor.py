#!/usr/bin/env python3
"""Servidor de teste: serve uma pasta por HTTP e regista cada pedido (hora, método, caminho, código, tamanho) num ficheiro. uso: servidor.py PASTA PORTA REGISTO"""
import http.server
import os
import socketserver
import sys
import time

root, port, logp = sys.argv[1], int(sys.argv[2]), sys.argv[3]


class H(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a, **k):
        super().__init__(*a, directory=root, **k)

    def log_request(self, code="-", size="-"):
        with open(logp, "a") as f:
            f.write("%.3f %s %s %s %s\n" % (time.time(), self.command, self.path, code, size))

    def log_message(self, *a):
        pass


class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


S(("0.0.0.0", port), H).serve_forever()
