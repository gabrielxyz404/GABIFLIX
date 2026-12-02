#!/usr/bin/env python3
"""Servidor de mentira para a prova do Trailer na TV: a API da conta (sem addons) e um Cinemeta com os mesmos campos do real
(trailerStreams[].ytId, trailers[].source). Uso: mock.py PORTA. Emulador: http://10.0.2.2:PORTA/"""
import sys, json, re
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
PORT = int(sys.argv[1])
def vids(sid): return [{'id': f'{sid}:1:{e}', 'season': 1, 'episode': e, 'title': f'Episódio {e}', 'released': '2008-01-20T00:00:00.000Z'} for e in (1, 2, 3)]
METAS = {
    # filme com trailerStreams (como o Cinemeta real; o vídeo é um que o YouTube deixa incorporar: o trailer real do Interstellar pode dar o erro 150)
    'tt0816692': {'type': 'movie', 'name': 'Interstellar', 'releaseInfo': '2014', 'runtime': '169 min', 'genres': ['Ficção'], 'imdbRating': '8.7',
                  'description': 'Uma equipa de exploradores viaja através de um buraco de minhoca no espaço.', 'trailerStreams': [{'title': 'Interstellar', 'ytId': 'aqz-KE-bpKQ'}]},
    # série com trailerStreams: Breaking Bad
    'tt0903747': {'type': 'series', 'name': 'Breaking Bad', 'releaseInfo': '2008', 'genres': ['Drama'], 'imdbRating': '9.5',
                  'description': 'Um professor de química com cancro passa a fabricar droga.', 'trailerStreams': [{'title': 'Breaking Bad', 'ytId': 'eRsGyueVLvQ'}], 'videos': vids('tt0903747')},
    # sem trailer nenhum: o botão não aparece
    'tt9999001': {'type': 'movie', 'name': 'Filme Sem Trailer', 'releaseInfo': '2020', 'runtime': '100 min', 'genres': ['Teste'], 'description': 'Título sem trailer.'},
    # código inválido: o player dá erro e a reserva não encontra a app do YouTube
    'tt9999002': {'type': 'movie', 'name': 'Trailer Inválido', 'releaseInfo': '2020', 'runtime': '100 min', 'genres': ['Teste'], 'description': 'Código de YouTube que não existe.', 'trailerStreams': [{'ytId': 'zzzzzzzzzzz'}]},
    # só o campo antigo trailers[].source
    'tt9999003': {'type': 'movie', 'name': 'Trailer Pelo Source', 'releaseInfo': '2014', 'runtime': '100 min', 'genres': ['Teste'], 'description': 'Só tem trailers[0].source.', 'trailers': [{'source': 'aqz-KE-bpKQ', 'type': 'Trailer'}]},
    # série sem trailer
    'tt9999004': {'type': 'series', 'name': 'Série Sem Trailer', 'releaseInfo': '2020', 'genres': ['Teste'], 'description': 'Série sem trailer.', 'videos': vids('tt9999004')},
}
class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'
    def log_message(self, *a): pass
    def send(self, obj, code=200):
        b = json.dumps(obj).encode()
        self.send_response(code); self.send_header('content-type', 'application/json'); self.send_header('access-control-allow-origin', '*'); self.send_header('content-length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_POST(self):
        n = int(self.headers.get('content-length') or 0); self.rfile.read(n)
        m = re.search(r'/api/(\w+)', self.path); m = m.group(1) if m else '?'
        self.send({'result': {'addons': []} if m == 'addonCollectionGet' else []})
    def do_GET(self):
        p = self.path.split('?')[0]
        m = re.match(r'/cinemeta/meta/(\w+)/(tt\d+)\.json', p)
        if m and m.group(2) in METAS:
            meta = dict(METAS[m.group(2)]); meta['id'] = m.group(2)
            return self.send({'meta': meta})
        if p == '/stub/iframe_api.js':   # a IFrame API de mentira (só para provar a app sem depender do YouTube a partir do runner)
            b = open(__file__.rsplit('/', 1)[0] + '/iframe_stub.js', 'rb').read()
            self.send_response(200); self.send_header('content-type', 'application/javascript'); self.send_header('content-length', str(len(b))); self.end_headers(); self.wfile.write(b); return
        self.send({}, 404)
ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
