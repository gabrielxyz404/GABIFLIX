#!/usr/bin/env python3
"""Addon de fontes falso para o cenário LENTA (só emulador do CI; nada de serviços reais nem chaves).
/stream/movie/<id>.json devolve a fonte lenta (4K pesado, servida por latencia.py na porta LENTA) e, se MODO = leve, também uma 1080p leve (servidor normal).
Uso: fontes-lenta.py PORTA URL_LENTA URL_LEVE MODO [GB_DO_LEVE]   (MODO = leve | sem)"""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
porta, lenta, leve, modo = int(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4]
GB_LEVE = float(sys.argv[5]) if len(sys.argv) > 5 else 3.5
GB = 1073741824
FONTES = [{'name': 'Fake 2160p', 'title': 'Filme.Lento.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv\n58.3 GB', 'url': lenta,
           'behaviorHints': {'filename': 'Filme.Lento.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv', 'videoSize': int(58.3 * GB)}}]
if modo == 'leve':
    FONTES.append({'name': 'Fake 1080p', 'title': 'Filme.Lento.2008.1080p.WEB-DL.x265.mkv\n3.5 GB', 'url': leve,
                   'behaviorHints': {'filename': 'Filme.Lento.2008.1080p.WEB-DL.x265.mkv', 'videoSize': int(GB_LEVE * GB)}})

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.startswith('/stream/'): body = {'streams': FONTES}
        elif self.path.startswith('/meta/'): body = {'meta': {'id': 'tt0000020', 'type': 'movie', 'name': 'Filme Lento', 'runtime': '4 min'}}
        else:
            self.send_response(404); self.end_headers(); return
        raw = json.dumps(body).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)

HTTPServer(('0.0.0.0', porta), H).serve_forever()
