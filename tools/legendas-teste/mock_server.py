#!/usr/bin/env python3
"""Servidor falso para a prova do teste de legendas (emulador): catálogos (data/<serviço>-<tipo>.json), meta, addon de fontes (/addon/stream) e de legendas
(/subtitles). Os vídeos vêm do server.py (8000). Sem chaves nem endereços reais. Uso: mock_server.py DIR_SRT [PORTA]"""
import json, os, re, sys
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler

SRT = sys.argv[1]
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8010
VIDEO = os.environ.get("VIDEO_BASE", "http://10.0.2.2:8000")
ME = os.environ.get("MOCK_BASE", "http://10.0.2.2:%d" % PORT)
# título -> legenda (ficheiro) : certa / deslocada +3 s / 25 fps / outro filme / certa com hash
MOVIES = {"tt9000001": "certa.srt", "tt9000002": "sub3.srt", "tt9000003": "sub25.srt", "tt9000004": "wrong1.srt", "tt9000005": "certa.srt"}
SERIES = {"tt9000010": "sub3.srt", "tt9000011": "certa.srt"}
NAMES = {k: "Filme de teste %d" % (i + 1) for i, k in enumerate(MOVIES)}
NAMES.update({k: "Série de teste %d" % (i + 1) for i, k in enumerate(SERIES)})
LOG = os.environ.get("MOCK_LOG", "/tmp/mock.log")


def note(s):
    with open(LOG, "a") as f: f.write(s + "\n")


class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass

    def send(self, body, ctype="application/json", code=200):
        if isinstance(body, (dict, list)): body = json.dumps(body)
        if isinstance(body, str): body = body.encode()
        self.send_response(code); self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)

    def do_GET(self):
        p = self.path.split("?")[0]
        note("GET " + p)
        m = re.match(r"/data/([a-z]+)-(movie|series)\.json", p)
        if m:
            typ = m.group(2)
            ids = MOVIES if typ == "movie" else SERIES
            return self.send({"metas": [{"id": i, "type": typ, "name": NAMES[i], "releaseInfo": "2020"} for i in ids]})
        m = re.match(r"/meta/(movie|series)/([^/]+)\.json", p)
        if m:
            typ, i = m.groups()
            meta = {"id": i, "type": typ, "name": NAMES.get(i, i), "runtime": "88 min" if typ == "movie" else "40 min"}
            if typ == "series": meta["videos"] = [{"season": s, "episode": e, "id": "%s:%d:%d" % (i, s, e)} for s in (1, 2) for e in range(1, 5)]
            return self.send({"meta": meta})
        m = re.match(r"/addon/stream/(movie|series)/([^/]+)\.json", p)
        if m:
            return self.send({"streams": [
                {"name": "Mock\n[RD+] 4K", "title": "Filme.2160p.UHD.mkv\n20.5 GB", "url": VIDEO + "/film.mkv?q=2160"},
                {"name": "Mock\n[RD+] 1080p", "title": "Filme.1080p.BluRay.mkv\n4.2 GB", "url": VIDEO + "/film.mkv?q=1080"},
                {"name": "Mock\n[RD] 720p", "title": "Filme.720p.mkv\n1.8 GB", "url": VIDEO + "/film.mkv?q=720"}]})
        m = re.match(r"/subtitles/(movie|series)/([^/]+?)(/[^/]*)?\.json", p)
        if m:
            typ, i, extra = m.groups()
            base = i.split(":")[0]
            f = (MOVIES if typ == "movie" else SERIES).get(base)
            if not f: return self.send({"subtitles": []})
            hashed = "videoHash=" in (extra or "")
            # forma REAL do addon público (sonda de 08/12/2026, tools/legendas-v4/SONDA.md): m="i" (só o id do título) ou m="h" (casa com o moviehash)
            items = [{"id": "1", "SubEncoding": "UTF-8", "lang": "por", "url": ME + "/subs/" + f, "m": "i", "g": "1", "subtitleFileName": f, "season": 0, "episode": 0, "fpsMilli": 23976}]
            if hashed and base in ("tt9000005", "tt9000011"): items[0]["m"] = "h"
            items.append({"id": "2", "SubEncoding": "UTF-8", "lang": "eng", "url": ME + "/subs/certa.srt", "m": "i", "g": "2", "subtitleFileName": "certa.srt", "season": 0, "episode": 0, "fpsMilli": 23976})
            return self.send({"subtitles": items})
        m = re.match(r"/subs/([\w.\-]+\.srt)", p)
        if m and os.path.isfile(os.path.join(SRT, m.group(1))):
            return self.send(open(os.path.join(SRT, m.group(1)), "rb").read(), "text/plain; charset=utf-8")
        self.send(b"", "text/plain", 404)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
