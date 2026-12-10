#!/usr/bin/env python3
"""Servidores falsos para o teste de emulador dos addons de legendas da CONTA (nada de serviços reais nem chaves verdadeiras).
Uso: fake-addon-conta.py PORTA BASE PAPEL [CHAVE]
 principal-vazio : stream + meta, sem legendas (o addon único de antes não dá PT)
 principal-certa : stream + meta + 2 PT (certa1/certa2)
 conta-ok        : addon da conta (o endereço leva CHAVE como 1.º segmento do caminho): 1 PT (rk1.srt), so se o caminho trouxer a chave
 conta-lenta     : como conta-ok, mas responde só ao fim de 8 s
 conta-erro      : responde HTTP 500
Cada pedido recebido e escrito em /tmp/addon-PORTA.req (so o caminho sem a chave)."""
import json, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
port, base, papel = int(sys.argv[1]), sys.argv[2], sys.argv[3]
chave = sys.argv[4] if len(sys.argv) > 4 else ''
NOME = 'Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv'
streams = [{'name': 'Fake 1080p', 'title': NOME + '\n💾 0.2 GB', 'url': '%s/t.mkv' % base, 'behaviorHints': {'filename': NOME, 'videoSize': 200_000_000}}]

def sub(n, f, lang, m='i'):
    return {'id': str(n), 'lang': lang, 'url': '%s/%s' % (base, f), 'm': m, 'SubEncoding': 'UTF-8'}

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, body, code=200):
        raw = json.dumps(body).encode()
        self.send_response(code); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def do_GET(self):
        p = self.path
        if chave:
            if not p.startswith('/' + chave + '/'):
                self.send_response(404); self.end_headers(); return
            p = p[len(chave) + 1:]
        open('/tmp/addon-%d.req' % port, 'a').write(p.split('?')[0] + '\n')
        if papel == 'conta-erro': return self.send({'erro': 'x'}, 500)
        if papel == 'conta-lenta': time.sleep(8)
        if p.startswith('/stream/'): return self.send({'streams': streams})
        if p.startswith('/meta/'): return self.send({'meta': {'id': 'tt9999999', 'type': 'movie', 'name': 'Filme Teste', 'runtime': '70 min'}})
        if p.startswith('/subtitles/'):
            if papel == 'principal-vazio': return self.send({'subtitles': []})
            if papel == 'principal-certa': return self.send({'subtitles': [sub(1, 'certa1.srt', 'por'), sub(2, 'certa2.srt', 'pob')]})
            return self.send({'subtitles': [sub(7, 'rk1.srt', 'por')]})
        self.send_response(404); self.end_headers()

ThreadingHTTPServer(('0.0.0.0', port), H).serve_forever()
