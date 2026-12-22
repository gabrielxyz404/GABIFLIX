"""API de mentira do «em uso» para o emulador (rodar.sh): escreve uma linha por pedido playing* (método, serviço, aparelho). Uso: emuso_mock.py <porta> <registo>"""
import json, sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

LOG = sys.argv[2]


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers()

    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers.get("Content-Length") or 0)) or b"{}")
        name = self.path.rsplit("/", 1)[-1]
        if name.startswith("playing"):
            with open(LOG, "a") as f:
                f.write(" ".join(x for x in (name, body.get("provider"), body.get("device")) if x) + "\n")
        res = {"playId": "teste-1", "ttl": 180} if name == "playingStart" else {"ok": True, "playing": [], "profiles": [], "addons": []}
        b = json.dumps({"result": res}).encode()
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b))); self.end_headers()
        self.wfile.write(b)


ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), H).serve_forever()
