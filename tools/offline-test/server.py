"""Servidor de mentira para a prova das transferências no emulador: o site do ramo, a conta, o Cinemeta, um addon e um vídeo com Range (devagar).
Só dados inventados. Uso: python3 server.py <raiz do repositório> <vídeo> <porta>"""
import json, os, sys, time
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler

ROOT, VIDEO, PORT = sys.argv[1], sys.argv[2], int(sys.argv[3])
BASE = "http://10.0.2.2:%d" % PORT
RATE = 110 * 1024   # bytes por segundo: dá tempo de cortar a rede a meio
PROFILE = {"id": "perfil-teste", "name": "Teste", "avatar": "a1", "appLang": "auto", "audioLang": "", "subLang": "pt"}
MANIFEST = {"id": "teste.fontes", "version": "1.0.0", "name": "Fontes", "description": "x", "resources": ["stream", "subtitles"], "types": ["movie", "series"], "catalogs": [], "idPrefixes": ["tt"]}
LIB = {}

class H(SimpleHTTPRequestHandler):
    def __init__(self, *a, **k): super().__init__(*a, directory=ROOT, **k)

    def reply(self, o):
        b = json.dumps(o).encode()
        self.send_response(200); self.send_header("content-type", "application/json"); self.send_header("access-control-allow-origin", "*")
        self.send_header("content-length", str(len(b))); self.end_headers(); self.wfile.write(b)

    def do_OPTIONS(self):
        self.send_response(204); self.send_header("access-control-allow-origin", "*"); self.send_header("access-control-allow-headers", "*"); self.end_headers()

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get("content-length", 0))) or b"{}")
        m = self.path.split("/api/")[-1]
        r = {"success": True}
        if m == "profilesGet": r = {"profiles": [PROFILE], "max": 5}
        elif m == "addonCollectionGet": r = {"addons": [{"transportUrl": BASE + "/addon/manifest.json", "transportName": "http", "flags": {}, "manifest": MANIFEST}]}
        elif m == "datastoreGet": r = [v for k, v in LIB.items() if not body.get("ids") or k in body["ids"]]
        elif m == "datastorePut":
            for c in body.get("changes", []):
                LIB[c["_id"]] = c; print("PUT", c["_id"], c["state"].get("timeOffset"), flush=True)
        elif m == "playingList": r = {"playing": []}
        self.reply({"result": r})

    def do_GET(self):
        p = self.path.split("?")[0]
        if p.startswith("/meta/"):
            i = p.split("/")[-1][:-5]
            return self.reply({"meta": {"id": i, "type": "movie", "name": "Filme de Teste", "releaseInfo": "2025", "runtime": "30 min", "description": "Um filme inventado para a prova.", "poster": BASE + "/images/symbol.png"}})
        if p == "/addon/manifest.json": return self.reply(MANIFEST)
        if p.startswith("/addon/stream/"):
            return self.reply({"streams": [{"name": "Fontes\n[TB+] 1080p", "title": "Filme.de.Teste.1080p.mp4", "url": BASE + "/video.mp4",
                                            "behaviorHints": {"filename": "Filme.de.Teste.1080p.mp4", "videoSize": os.path.getsize(VIDEO)}}]})
        if p.startswith("/addon/subtitles/"): return self.reply({"subtitles": [{"id": "1", "url": BASE + "/pt.srt", "lang": "por"}, {"id": "2", "url": BASE + "/pt.srt?en", "lang": "eng"}]})
        if p == "/pt.srt":
            falas = ["Não percebes o que se passa, eu já te disse.", "Porque é que estás aqui? Tenho muito medo do que vão fazer.", "Obrigado, mas isto não é tudo, ela também tem uma filha."]
            t = lambda s, ms: "%02d:%02d:%02d,%03d" % (s // 3600, s // 60 % 60, s % 60, ms)
            b = "".join("%d\n%s --> %s\n%s\n\n" % (n + 1, t(s, 0), t(s + 3, 500), falas[n % 3]) for n, s in enumerate(range(1, 1790, 4))).encode("utf-8")
            self.send_response(200); self.send_header("content-length", str(len(b))); self.end_headers(); self.wfile.write(b); return
        if p == "/video.mp4": return self.video()
        return super().do_GET()

    def video(self):
        size, start, rng = os.path.getsize(VIDEO), 0, self.headers.get("range")
        if rng: start = int(rng.split("=")[1].split("-")[0])
        print("VIDEO from", start, flush=True)
        self.send_response(206 if rng else 200)
        if rng: self.send_header("content-range", "bytes %d-%d/%d" % (start, size - 1, size))
        self.send_header("content-length", str(size - start)); self.send_header("etag", '"t1"'); self.send_header("content-type", "video/mp4"); self.end_headers()
        try:
            with open(VIDEO, "rb") as f:
                f.seek(start)
                while True:
                    b = f.read(RATE // 8)
                    if not b: break
                    self.wfile.write(b); time.sleep(0.125)
        except (BrokenPipeError, ConnectionResetError):
            pass

ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
