#!/usr/bin/env python3
"""Servidor falso (só CI) para a prova da escolha 50/100/300 do teste de legendas: catálogos grandes (9 serviços x filme/série x 60 títulos), fichas com género e ano,
addon de fontes e addon de legendas que CONFERE o moviehash (videoHash do pedido contra o hash do film.mkv servido em 8000) e marca m="h" (a forma real do addon público: "i" = só o id, "h" = casa com o hash) nos títulos pares.
Sem chaves nem endereços reais. Uso: mock_server.py DIR_MEDIA [PORTA]"""
import json, os, re, struct, sys, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import unquote

MEDIA = sys.argv[1]
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8010
VIDEO = os.environ.get("VIDEO_BASE", "http://10.0.2.2:8000")
ME = os.environ.get("MOCK_BASE", "http://10.0.2.2:%d" % PORT)
LOG = os.environ.get("MOCK_LOG", "/tmp/mock.log")
SERVICES = ["netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cine"]
GENRES = ["Drama", "Comédia", "Ação", "Terror", "Animação", "Documentário", "Ficção científica", "Romance", "Crime", "Aventura"]


def moviehash(path):
    size = os.path.getsize(path)
    h = size
    with open(path, "rb") as f:
        for off in (0, max(0, size - 65536)):
            f.seek(off); b = f.read(65536); b += b"\0" * ((-len(b)) % 8)
            for (v,) in struct.iter_unpack("<Q", b): h = (h + v) & 0xFFFFFFFFFFFFFFFF
    return "%016x" % h, size


EXPECT, SIZE = moviehash(os.path.join(MEDIA, "film.mkv"))
CATALOG = {}   # (svc, tipo) -> [(id, nome, ano, género)]
n = 0
for si, svc in enumerate(SERVICES):
    for typ in ("movie", "series"):
        L = []
        for k in range(60):
            n += 1
            L.append(("tt8%06d" % n, "%s %s %d" % ("Filme" if typ == "movie" else "Série", svc, k), 1970 + (n * 7) % 56, GENRES[(n * 3 + si) % len(GENRES)]))
        CATALOG[(svc, typ)] = L
INFO = {i: (nm, y, g, i_) for L in CATALOG.values() for i_, (i, nm, y, g) in enumerate(L)}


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
        p = unquote(self.path.split("?")[0])
        m = re.match(r"/data/([a-z]+)-(movie|series)\.json", p)
        if m:
            L = CATALOG.get((m.group(1), m.group(2)), [])
            return self.send({"metas": [{"id": i, "type": m.group(2), "name": nm, "releaseInfo": str(y)} for (i, nm, y, g) in L]})
        m = re.match(r"/meta/(movie|series)/([^/]+)\.json", p)
        if m:
            typ, i = m.groups()
            nm, y, g, _ = INFO.get(i, (i, 2000, "Drama", 0))
            meta = {"id": i, "type": typ, "name": nm, "runtime": "88 min" if typ == "movie" else "40 min", "genres": [g], "releaseInfo": str(y)}
            if typ == "series": meta["videos"] = [{"season": s, "episode": e, "id": "%s:%d:%d" % (i, s, e)} for s in (1, 2) for e in range(1, 5)]
            return self.send({"meta": meta})
        if re.match(r"/addon/stream/(movie|series)/([^/]+)\.json", p):
            time.sleep(float(os.environ.get("STREAM_DELAY", "0")))   # deixa o teste correr tempo suficiente para a prova carregar nos botões a meio
            return self.send({"streams": [
                {"name": "Mock\n[RD download] 1080p", "title": "Filme.1080p.x265.mkv\n1.1 GB", "url": VIDEO + "/film.mkv?q=1080leve"},
                {"name": "Mock\n[RD+] 4K", "title": "Filme.2160p.UHD.mkv\n20.5 GB", "url": VIDEO + "/film.mkv?q=2160"},
                {"name": "Mock\n[RD+] 1080p", "title": "Filme.1080p.BluRay.mkv\n4.2 GB", "url": VIDEO + "/film.mkv?q=1080"}]})
        m = re.match(r"/subtitles/(movie|series)/([^/]+?)(/[^/]*)?\.json", p)
        if m:
            typ, i, extra = m.groups()
            base = i.split(":")[0]
            kv = dict(x.split("=", 1) for x in (extra or "/").lstrip("/").split("&") if "=" in x)
            got = kv.get("videoHash", "")
            casa = got == EXPECT and kv.get("videoSize") == str(SIZE)
            note("SUBS id=%s hash=%s esperado=%s casa=%d filename=%s" % (base, got or "-", EXPECT, 1 if casa else 0, "sim" if kv.get("filename") else "nao"))
            if base not in INFO: return self.send({"subtitles": []})
            par = INFO[base][3] % 2 == 0
            items = [{"id": "1", "lang": "por", "url": ME + "/subs/certa.srt", "m": "i"}]
            if casa and par: items.append({"id": "2", "lang": "pob", "url": ME + "/subs/certa.srt", "m": "h"})
            items.append({"id": "3", "lang": "eng", "url": ME + "/subs/certa.srt", "m": "h" if casa else "i"})
            return self.send({"subtitles": items})
        m = re.match(r"/subs/([\w.\-]+\.srt)", p)
        if m and os.path.isfile(os.path.join(MEDIA, m.group(1))):
            return self.send(open(os.path.join(MEDIA, m.group(1)), "rb").read(), "text/plain; charset=utf-8")
        self.send(b"", "text/plain", 404)


if __name__ == "__main__":
    print("hash esperado", EXPECT, SIZE, flush=True)
    ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
