#!/usr/bin/env python3
"""Addon de legendas falso (só para o emulador do CI): a qualquer pedido .../subtitles/... responde com UMA legenda inglesa, sem marca de hash e sem PT.
Uso: addon-falso.py PORTA URL_DA_LEGENDA"""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer

BODY = json.dumps({"subtitles": [{"id": "1", "lang": "eng", "url": sys.argv[2], "m": "i"}]}).encode()


class H(BaseHTTPRequestHandler):
    def do_GET(self):
        ok = "/subtitles/" in self.path
        b = BODY if ok else b"{}"
        self.send_response(200 if ok else 404)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def log_message(self, *a):
        pass


HTTPServer(("0.0.0.0", int(sys.argv[1])), H).serve_forever()
