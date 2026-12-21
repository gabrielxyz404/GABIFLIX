#!/usr/bin/env python3
"""Addon de fontes falso para o cenário LENTA (só emulador do CI; nada de serviços reais nem chaves).
/stream/movie/<id>.json devolve a fonte lenta (4K pesado, servida por latencia.py na porta LENTA) e, se MODO = leve, também OUTRA 4K (mais leve, marcada em cache [RD+],
ficheiro diferente) e uma 1080p (as duas no servidor normal): a app tem de trocar para a outra 4K, não para a 1080p. MODO = so1080: só a 1080p (a app desce).
Uso: fontes-lenta.py PORTA URL_LENTA URL_LEVE MODO [GB_DA_OUTRA_4K]   (MODO = leve | so1080 | sem)"""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
porta, lenta, leve, modo = int(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4]
GB_LEVE = float(sys.argv[5]) if len(sys.argv) > 5 else 22.0
GB = 1073741824
FONTES = [{'name': 'Fake 2160p', 'title': 'Filme.Lento.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv\n58.3 GB', 'url': lenta,
           'behaviorHints': {'filename': 'Filme.Lento.2008.2160p.UHD.BluRay.REMUX.DTS-X.7.1.mkv', 'videoSize': int(58.3 * GB)}}]
if modo == 'leve':
    FONTES.append({'name': '[RD+] Fake 4K', 'title': 'Filme.Lento.2008.2160p.WEB-DL.HEVC.mkv\n%.1f GB' % GB_LEVE, 'url': leve,
                   'behaviorHints': {'filename': 'Filme.Lento.2008.2160p.WEB-DL.HEVC.mkv', 'videoSize': int(GB_LEVE * GB)}})
if modo in ('leve', 'so1080'):
    FONTES.append({'name': 'Fake 1080p', 'title': 'Filme.Lento.2008.1080p.WEB-DL.x265.mkv\n3.5 GB', 'url': leve,
                   'behaviorHints': {'filename': 'Filme.Lento.2008.1080p.WEB-DL.x265.mkv', 'videoSize': int(3.5 * GB)}})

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
