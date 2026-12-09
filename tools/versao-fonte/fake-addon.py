#!/usr/bin/env python3
"""Servidor falso de addon (só para o teste de emulador): /stream/movie/<id>.json com as fontes de FONTES (a.mkv = outra versão, b.mkv = a do catálogo) e
/meta/movie/<id>.json com o runtime. Uso: fake-addon.py PORTA BASE_DOS_VIDEOS FONTES   (FONTES = "a,b" ou "a")"""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
port, base, fontes = int(sys.argv[1]), sys.argv[2], sys.argv[3].split(',')
NOMES = {'a': 'Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv', 'b': 'Filme.Teste.1985.1080p.BluRay.x264-BBB.mkv'}

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.startswith('/stream/'):
            body = {'streams': [{'name': 'Fake 1080p', 'title': NOMES[k] + '\n💾 0.2 GB', 'url': '%s/%s.mkv' % (base, k),
                                 'behaviorHints': {'filename': NOMES[k], 'videoSize': 200_000_000}} for k in fontes]}
        elif self.path.startswith('/meta/'):
            body = {'meta': {'id': 'tt9999999', 'type': 'movie', 'name': 'Filme Teste', 'runtime': '31 min'}}
        else:
            self.send_response(404); self.end_headers(); return
        raw = json.dumps(body).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)

HTTPServer(('0.0.0.0', port), H).serve_forever()
