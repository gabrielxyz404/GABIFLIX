#!/usr/bin/env python3
"""Addon de legendas FALSO para as provas (só no CI): imita o OpenSubtitles do Stremio. Responde a /subtitles/<tipo>/<id>[/extras].json.
Se o pedido traz videoHash=<moviehash do arquivo> igual ao do filme em FILM, a legenda HASHSUB sai marcada m="h" (casa com o hash; forma real do addon público, medida a 08/12/2026) e as outras m="i";
senão todas saem m="i" (só o título). Assim a prova confere que o app calcula o hash de verdade (Range no início e no fim) e usa a legenda do hash.
Registro: "epoch pedido hash=... esperado=... casa=0|1" em LOG.
Uso: addon.py PORTA   (FILM=/tmp/media/film.mkv MEDIA=http://127.0.0.1:11470 HASHSUB=certa.srt OTHERS=wrong1.srt,wrong2.srt LOG=/tmp/addon.log)"""
import json, os, struct, sys, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import unquote

PORT = int(sys.argv[1])
FILM = os.environ.get('FILM', '/tmp/media/film.mkv')
MEDIA = os.environ.get('MEDIA', 'http://127.0.0.1:11470')
HASHSUB = os.environ.get('HASHSUB', 'certa.srt')
OTHERS = [x for x in os.environ.get('OTHERS', 'wrong1.srt,wrong2.srt').split(',') if x]
LOG = os.environ.get('LOG', '/tmp/addon.log')


def moviehash(path):
    size = os.path.getsize(path)
    h = size
    with open(path, 'rb') as f:
        for off in (0, max(0, size - 65536)):
            f.seek(off)
            b = f.read(65536)
            b += b'\0' * ((-len(b)) % 8)
            for (v,) in struct.iter_unpack('<Q', b):
                h = (h + v) & 0xFFFFFFFFFFFFFFFF
    return '%016x' % h, size


EXPECT, SIZE = moviehash(FILM)
print('hash esperado', EXPECT, SIZE, flush=True)


class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a):
        pass

    def do_GET(self):
        path = self.path.split('?')[0]
        extras = unquote(path.rsplit('/', 1)[-1][:-5]) if path.endswith('.json') and path.count('/') >= 4 else ''
        kv = dict(p.split('=', 1) for p in extras.split('&') if '=' in p)
        got = kv.get('videoHash', '')
        casa = got == EXPECT
        with open(LOG, 'a') as f:
            f.write('%.3f pedido hash=%s esperado=%s casa=%d extras=%s\n' % (time.time(), got or '-', EXPECT, 1 if casa else 0, 'sim' if extras else 'nao'))
        items = [{'id': 'h1', 'url': '%s/%s' % (MEDIA, HASHSUB), 'lang': 'por', 'm': 'h' if casa else 'i'}]
        for i, o in enumerate(OTHERS):
            items.append({'id': 'o%d' % i, 'url': '%s/%s' % (MEDIA, o), 'lang': 'por', 'm': 'i'})
        body = json.dumps({'subtitles': items}).encode()
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)


ThreadingHTTPServer(('127.0.0.1', PORT), H).serve_forever()
