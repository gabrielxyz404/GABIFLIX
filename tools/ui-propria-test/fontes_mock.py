"""Três addons de fontes de MENTIRA para as provas da janela de fontes (http://localhost:<porta>/<addon>/stream/...): respondem um de cada vez, quando o teste abre a "porta".
Os casos vêm de tools/fontes-fixtures/fixtures.json (os mesmos que a TV e o JS leem). Sem chaves nem endereços reais: o link de cada fonte é https://cdn.test/<id>.mkv."""
import json, os, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

FX = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "fontes-fixtures", "fixtures.json"), encoding="utf-8"))
SC = FX["scenario"]
ORDER = ["Torrentio", "TorrentsDB", "Comet"]
PORT = int(os.environ.get("FONTES_PORT", "8110"))
CORS = {"Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "*", "Access-Control-Allow-Methods": "GET,OPTIONS"}

def url_of(id_): return "https://cdn.test/%s.mkv" % id_

BULK = int(os.environ.get("FONTES_BULK", "0"))   # >0: n fontes por addon (medições de fluidez com listas grandes)
def bulk_of(addon, n):
    qs = ["2160p", "1080p", "1080p", "720p", "2160p", "1080p", "480p"]; ty = ["WEB-DL", "BluRay", "WEBRip", "REMUX", "HDTV"]; au = ["DDP5.1", "Atmos.7.1", "AAC2.0", "DTS", "TrueHD.Atmos.7.1"]
    svc = "TB" if addon == "TorrentsDB" else "RD"; out = []
    for i in range(n):
        q = qs[i % len(qs)]; t = ty[(i * 3) % len(ty)]; hdr = ["", ".HDR", ".DV.HDR10", ".HDR10+"][i % 4]; sz = 1.2 + (i * 7 % 40) * 0.9
        flag = "+" if i % 5 else " download"
        out.append({"name": "[%s%s] %s %s" % (svc, flag, addon, q), "title": "Filme.2026.%s.%s%s.%s.x265\n💾 %.1f GB" % (q, t, hdr, au[i % 5], sz), "url": url_of("%s-%d" % (addon.lower(), i))})
    return out

def streams_of(addon):
    if BULK: return bulk_of(addon, BULK)
    out = []
    for i, s in enumerate(SC["addons"][addon]):
        d = {"name": s["name"], "url": url_of(s["id"]), "behaviorHints": {"filename": s["id"] + ".mkv"}}
        d["description" if addon == "Comet" else "title"] = s["title"]   # os addons usam um ou outro campo
        out.append(d)
    if addon == "Torrentio":   # um torrent sem Real-Debrid: não toca e não deve aparecer
        t = SC["torrent"]; out.append({"name": t["name"], "title": t["title"], "infoHash": "0123456789abcdef0123456789abcdef01234567"})
    return out

class Mock:
    def __init__(self, port=PORT):
        self.gates = {a: threading.Event() for a in ORDER}; self.hits = {a: 0 for a in ORDER}; self.delay_ms = {}   # atraso (ms) por addon depois de a porta abrir
        outer = self
        class H(BaseHTTPRequestHandler):
            def log_message(self, *a): pass
            def _send(self, code, obj):
                b = json.dumps(obj).encode()
                try: self._send_raw(code, b)
                except (BrokenPipeError, ConnectionResetError): pass
            def _send_raw(self, code, b):
                self.send_response(code)
                for k, v in CORS.items(): self.send_header(k, v)
                self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
            def do_OPTIONS(self): self._send(204, {})
            def do_GET(self):
                p = self.path.split("?")[0].strip("/").split("/")
                if p[0] in outer.gates and len(p) > 1 and p[1] == "stream":
                    outer.hits[p[0]] += 1
                    outer.gates[p[0]].wait(timeout=40)
                    d = outer.delay_ms.get(p[0], 0)
                    if d: time.sleep(d / 1000.0)
                    return self._send(200, {"streams": streams_of(p[0])})
                self._send(404, {})
        self.srv = ThreadingHTTPServer(("127.0.0.1", port), H); self.srv.daemon_threads = True
        threading.Thread(target=self.srv.serve_forever, daemon=True).start()
    def reset(self, open_=()):
        for a in ORDER:
            self.gates[a].clear()
        for a in open_: self.gates[a].set()
        self.hits = {a: 0 for a in ORDER}
    def open(self, *names):
        for a in names: self.gates[a].set()
    def close(self): self.srv.shutdown()

def install_addons(st, port=PORT):
    """troca os addons de fontes da conta de mentira pelos três do cenário"""
    import mocks
    cine = st.addons[0]
    st.addons = [cine] + [{"transportUrl": "http://localhost:%d/%s/manifest.json" % (port, a), "transportName": "http", "flags": {},
                           "manifest": mocks._manifest("test.fontes." + a.lower(), a, ["stream"], ["movie", "series"], ["tt"])} for a in ORDER]
