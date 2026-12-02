#!/usr/bin/env python3
"""Servidor de mentira para o teste das fontes na TV: a API da conta (addons), o Cinemeta e dois addons de fontes com demora (A 1,5 s, B 4 s), e CONTA cada pedido
(para provar que a pré-pergunta não repete pedidos). Uso: mock_tv.py PORTA. /__count devolve os contadores, /__reset zera."""
import sys, json, time, threading, re
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
PORT = int(sys.argv[1]); HOST = '10.0.2.2'
DELAY = {'addA': 1.5, 'addB': 4.0}
cnt = {}; lock = threading.Lock()
def bump(k):
    with lock: cnt[k] = cnt.get(k, 0) + 1
def manifest(n, nome): return {'id': 'mock.' + n, 'version': '1.0.0', 'name': nome, 'description': 'x', 'resources': ['stream'], 'types': ['movie', 'series'], 'idPrefixes': ['tt'], 'catalogs': []}
ADDONS = [{'transportUrl': f'http://{HOST}:{PORT}/{n}/manifest.json', 'manifest': manifest(n, n.upper()), 'flags': {}} for n in ('addA', 'addB')]
class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def send(self, obj, code=200):
        b = json.dumps(obj).encode()
        self.send_response(code); self.send_header('content-type', 'application/json'); self.send_header('access-control-allow-origin', '*'); self.send_header('content-length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_POST(self):
        n = int(self.headers.get('content-length') or 0); self.rfile.read(n)
        m = re.search(r'/api/(\w+)', self.path); m = m.group(1) if m else '?'
        bump('api-' + m)
        self.send({'result': {'addons': ADDONS} if m == 'addonCollectionGet' else []})
    def do_GET(self):
        p = self.path.split('?')[0]
        if p == '/__count':
            with lock: return self.send(dict(cnt))
        if p == '/__reset':
            with lock: cnt.clear()
            return self.send({'ok': 1})
        m = re.match(r'/cinemeta/meta/(\w+)/(tt\d+)\.json', p)
        if m:
            bump('meta'); return self.send({'meta': {'id': m.group(2), 'type': m.group(1), 'name': 'Filme de Teste', 'releaseInfo': '2020', 'description': 'Descrição de teste.', 'runtime': '100 min', 'genres': ['Teste']}})
        m = re.match(r'/(add[AB])/stream/(\w+)/(tt\d+)\.json', p)
        if m:
            n = m.group(1); bump('stream-' + n + '-' + m.group(3)); time.sleep(DELAY[n])
            return self.send({'streams': [{'name': f'{n.upper()}\n1080p', 'title': f'Filme.1080p.mkv\n💾 8 GB [RD+] {n}', 'url': f'http://{HOST}:{PORT}/film.mkv'},
                                          {'name': f'{n.upper()}\n4K', 'title': f'Filme.2160p.mkv\n💾 30 GB [RD+] {n}', 'url': f'http://{HOST}:{PORT}/film4k.mkv'}]})
        self.send({}, 404)
ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
