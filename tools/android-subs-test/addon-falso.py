#!/usr/bin/env python3
"""Addon de legendas falso (só para o emulador do CI): a qualquer pedido .../subtitles/... responde com UMA legenda inglesa, sem marca de hash e sem PT.
Uso: addon-falso.py PORTA URL_DA_LEGENDA [URL_DA_PT [URL_DA_DE]]
Com URL_DA_PT responde também com uma PT (que casa com o hash) e escreve cada pedido na saída (para contar as pesquisas).
Com URL_DA_DE responde ainda com uma legenda alemã (lang "ger"; para o cenário ALEMAO)."""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer

SUBS = [{"id": "1", "lang": "eng", "url": sys.argv[2], "m": "i"}]
if len(sys.argv) > 3:
    SUBS.insert(0, {"id": "2", "lang": "por", "url": sys.argv[3], "m": "h"})
if len(sys.argv) > 4:
    SUBS.append({"id": "3", "lang": "ger", "url": sys.argv[4], "m": "i"})
BODY = json.dumps({"subtitles": SUBS}).encode()


class H(BaseHTTPRequestHandler):
    def do_GET(self):
        ok = "/subtitles/" in self.path
        if len(sys.argv) > 3 and ok:
            print("PESQUISA", self.path.split("/subtitles/")[1].split("/")[1], flush=True)
        b = BODY if ok else b"{}"
        self.send_response(200 if ok else 404)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def log_message(self, *a):
        pass


HTTPServer(("0.0.0.0", int(sys.argv[1])), H).serve_forever()
