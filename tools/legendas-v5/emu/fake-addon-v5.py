#!/usr/bin/env python3
"""Servidor falso de addon do teste de emulador do v5 (nada de serviços reais nem chaves). Uso: fake-addon-v5.py PORTA BASE CENARIO
CENARIO = rockyi (o Rocky REAL do build 197: 1 PT de 25 fps + 3 EN, TODAS com m="i", sem nenhuma legenda do hash) | rocky (3 PT de 25 fps, sem referência) | rockyref (1 PT de 25 fps + referência eng) | corte (2 PT iguais com um corte de 9 s aos 40 %) | certa (2 PT já certas)"""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
port, base, cen = int(sys.argv[1]), sys.argv[2], sys.argv[3]
NOME = 'Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv'
streams = [{'name': 'Fake 1080p', 'title': NOME + '\n💾 0.2 GB', 'url': '%s/t.mkv' % base, 'behaviorHints': {'filename': NOME, 'videoSize': 200_000_000}}]

def sub(n, f, lang, m='i'):
    return {'id': str(n), 'lang': lang, 'url': '%s/%s' % (base, f), 'm': m, 'SubEncoding': 'UTF-8'}

if cen == 'rockyi': subs = [sub(1, 'rk1.srt', 'por'), sub(2, 'ref_en.srt', 'eng'), sub(3, 'ref_en2.srt', 'eng'), sub(4, 'ref_en3.srt', 'eng')]
elif cen == 'rocky': subs = [sub(1, 'rk1.srt', 'por'), sub(2, 'rk2.srt', 'pob'), sub(3, 'rk3.srt', 'pob')]
elif cen == 'rockyref': subs = [sub(1, 'rk1.srt', 'por'), sub(2, 'ref_en.srt', 'eng', m='h')]
elif cen == 'corte': subs = [sub(1, 'corte1.srt', 'por'), sub(2, 'corte2.srt', 'pob')]
else: subs = [sub(1, 'certa1.srt', 'por'), sub(2, 'certa2.srt', 'pob')]

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.startswith('/stream/'): body = {'streams': streams}
        elif self.path.startswith('/meta/'): body = {'meta': {'id': 'tt9999999', 'type': 'movie', 'name': 'Filme Teste', 'runtime': '70 min'}}
        elif self.path.startswith('/subtitles/'): body = {'subtitles': subs}
        else:
            self.send_response(404); self.end_headers(); return
        raw = json.dumps(body).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)

HTTPServer(('0.0.0.0', port), H).serve_forever()
