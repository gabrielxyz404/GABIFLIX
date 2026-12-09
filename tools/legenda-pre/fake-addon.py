#!/usr/bin/env python3
"""Servidor falso de addon (só para o teste de emulador do pré-arranque; nada de serviços reais nem chaves): streams, meta (runtime) e legendas (com fpsMilli).
Uso: fake-addon.py PORTA BASE_DOS_FICHEIROS CENARIO   CENARIO = fps | fps24 | cap | versao | meio | certa"""
import json, re, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
port, base, cen = int(sys.argv[1]), sys.argv[2], sys.argv[3]
NOME = 'Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv'

def src(k, nome=NOME):
    return {'name': 'Fake 1080p', 'title': nome + '\n💾 0.2 GB', 'url': '%s/%s.mkv' % (base, k), 'behaviorHints': {'filename': nome, 'videoSize': 200_000_000}}

def sub(n, f, lang='pob', fps=0, m='i', rel=None):
    d = {'id': str(n), 'lang': lang, 'url': '%s/%s' % (base, f), 'm': m, 'SubEncoding': 'UTF-8'}
    if fps: d['fpsMilli'] = fps
    if rel: d['movieReleaseName'] = rel
    return d

if cen == 'fps':      # uma legenda de 25 fps (a única certa, só que com os tempos de PAL) e duas erradas, num ficheiro de 70 min (23,976 fps: BluRay)
    streams, runtime, subs = [src('t')], '70 min', [sub(1, 'film25.srt', fps=25000), sub(2, 'd1.srt', fps=23976), sub(3, 'd2.srt', fps=23976)]
elif cen == 'fps24':  # a mesma, mas num ficheiro de 24,000 fps (x 24/25): a razão 25/24 vizinha de 25/23,976 (0,1 %)
    streams, runtime, subs = [src('t')], '70 min', [sub(1, 'film2425.srt', fps=25000), sub(2, 'd1.srt', fps=23976), sub(3, 'd2.srt', fps=23976)]
elif cen == 'cap':    # 10 PT: o player só pode descarregar 5
    streams, runtime = [src('t')], '70 min'
    subs = [sub(i, 'd%d.srt' % i, lang='por' if i % 2 else 'pob', fps=23976) for i in range(1, 11)]
elif cen == 'versao':  # duas fontes: a = outra versão, b = a do catálogo; duas legendas certas para b
    streams, runtime, subs = [src('a'), src('b', NOME.replace('AAA', 'BBB'))], '31 min', [sub(1, 'v.srt', fps=23976), sub(2, 'v2.srt', fps=23976)]
elif cen == 'meio':   # a legenda tem um trecho +4 s atrasado entre os 1950 e 2300 s
    streams, runtime, subs = [src('t')], '70 min', [sub(1, 'jump.srt', fps=23976)]
else:                 # certa: a legenda certa, sem salto (controlo da verificação a meio)
    streams, runtime, subs = [src('t')], '70 min', [sub(1, 'film.srt', fps=23976)]

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        if self.path.startswith('/stream/'): body = {'streams': streams}
        elif self.path.startswith('/meta/'): body = {'meta': {'id': 'tt9999999', 'type': 'movie', 'name': 'Filme Teste', 'runtime': runtime}}
        elif self.path.startswith('/subtitles/'): body = {'subtitles': subs}
        else:
            self.send_response(404); self.end_headers(); return
        raw = json.dumps(body).encode()
        self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)

HTTPServer(('0.0.0.0', port), H).serve_forever()
