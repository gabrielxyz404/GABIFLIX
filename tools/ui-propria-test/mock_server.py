"""Servidor de teste local (para o emulador): faz de frameplay-contas, Cinemeta e um addon de fontes. Uso: python3 mock_server.py <porta> <url do vídeo de teste>"""
import json, re, sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import mocks

PORT = int(sys.argv[1]); VIDEO = sys.argv[2]; BASE = f"http://10.0.2.2:{PORT}"
CORS = {"Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "*", "Access-Control-Allow-Methods": "GET,POST,OPTIONS"}
addon = {"transportUrl": BASE + "/addon/manifest.json", "transportName": "http", "flags": {}, "manifest": mocks._manifest("test.local", "Torrentio", ["stream"], ["movie", "series"], ["tt"])}
cine = dict(mocks.ADDONS[0]); cine["transportUrl"] = BASE + "/manifest.json"
ADDONS = [cine, addon]
lib = mocks.library(); puts = []
for _i in lib:
    if _i['_id'] == 'tt0816692': _i['state']['timeOffset'] = 120000; _i['state']['duration'] = 300000   # retoma aos 2 min de um filme de 5 min

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def _send(self, obj, code=200, ctype="application/json", raw=None):
        body = raw if raw is not None else json.dumps(obj).encode()
        self.send_response(code); [self.send_header(k, v) for k, v in CORS.items()]; self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_OPTIONS(self): self._send({}, 204)
    def do_GET(self):
        p = self.path.split("?")[0]
        if p == "/puts": return self._send(puts)
        if p == "/manifest.json": return self._send(cine["manifest"])
        if p == "/addon/manifest.json": return self._send(addon["manifest"])
        m = re.match(r"/meta/(\w+)/([^/]+)\.json", p)
        if m: return self._send({"meta": mocks.meta(m.group(1), m.group(2))})
        m = re.match(r"/catalog/(\w+)/(\w+)/(?:[^/]*&)?search=([^/&]*?)(?:&[^/]*)?\.json", p)
        if m:
            import urllib.parse as up
            return self._send({"metas": mocks.search_metas(m.group(1), up.unquote(m.group(3)))})
        if p.startswith("/addon/stream/"):
            return self._send({"streams": [{"name": "Torrentio\n[RD+] 1080p", "title": "Teste.1080p\n💾 1 GB", "url": VIDEO, "behaviorHints": {"filename": "ok.mp4", "videoSize": 1000000}}]})
        self._send({"metas": []})
    def do_POST(self):
        n = int(self.headers.get("Content-Length") or 0); body = {}
        try: body = json.loads(self.rfile.read(n) or b"{}")
        except Exception: pass
        name = self.path.split("/api/")[-1].split("?")[0]; res = {"success": True}
        if name == "login": res = {"authKey": "fake-auth-key", "user": mocks.USER}
        elif name == "getUser": res = mocks.USER
        elif name == "addonCollectionGet": res = {"addons": ADDONS, "lastModified": "2026-11-01T00:00:00.000Z"}
        elif name == "profilesGet": res = {"profiles": [{"id": "perfil-teste", "name": "Teste", "avatar": "a1", "appLang": "auto", "audioLang": "", "subLang": "pt", "created": "2026-12-01T00:00:00.000Z"}], "max": 5}
        elif name == "datastoreGet": res = lib
        elif name == "datastoreMeta": res = [[i["_id"], 1790000000000] for i in lib]
        elif name == "datastorePut":
            for ch in body.get("changes", []): puts.append(ch)
        self._send({"result": res})

ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
