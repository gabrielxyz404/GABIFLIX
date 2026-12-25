#!/usr/bin/env python3
"""Addon de fontes falso do cenário OUTRO (só emulador do CI): a fonte aberta e a segunda são de outro vídeo; a terceira é o episódio certo. Uso: fontes-outro.py PORTA BASE"""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
base = sys.argv[2]
def f(nome, fich, ficheiro, gb): return {'name': nome, 'title': '%s\n%.1f GB' % (ficheiro, gb), 'url': base + '/' + fich, 'behaviorHints': {'filename': ficheiro, 'videoSize': int(gb * 2**30)}}
FONTES = [f('Fake 2160p', 'outro.mkv', 'Serie.S01E01.2160p.WEB-DL.mkv', 6.5), f('[TB+] Fake 2160p', 'outro2.mkv', 'Serie.S01E01.2160p.NF.WEB-DL.mkv', 7.5), f('[TB+] Fake 2160p', 'certo.mkv', 'Serie.S01E01.2160p.HMAX.WEB-DL.mkv', 9.0)]
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.startswith('/stream/'): body = {'streams': FONTES}
        elif self.path.startswith('/meta/'): body = {'meta': {'id': 'tt0000030', 'type': 'series', 'name': 'Serie', 'runtime': '25 min', 'videos': []}}
        else: self.send_response(404); self.end_headers(); return
        raw = json.dumps(body).encode(); self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
HTTPServer(('0.0.0.0', int(sys.argv[1])), H).serve_forever()
