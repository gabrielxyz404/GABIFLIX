"""API de mentira da conta para o emulador (rodar.sh e telas.sh): escreve uma linha por pedido playing* (método, serviço, aparelho) e por codeLogin (só códigos inventados;
o único que entra é DEMA2345ABCD). Uso: emuso_mock.py <porta> <registo>"""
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
        if name == "addonCollectionGet":   # dois addons inventados, para a página «Addons»
            res = {"addons": [{"transportUrl": "http://127.0.0.1:9/a/manifest.json", "manifest": {"name": "Fontes de teste", "resources": ["stream", "catalog"]}},
                              {"transportUrl": "http://127.0.0.1:9/b/manifest.json", "manifest": {"name": "Legendas de teste", "resources": [{"name": "subtitles"}]}}]}
        if name in ("profileCreate", "profileUpdate"):
            res = {k: v for k, v in body.items() if k not in ("type", "authKey")}
            res["id"] = res.get("id") or "p-novo"
            with open(LOG, "a") as f:
                f.write(name + " " + str(body.get("name")) + "\n")
        out = {"result": res}
        if name == "codeLogin":
            with open(LOG, "a") as f:
                f.write("codeLogin " + str(body.get("code")) + "\n")
            ok = body.get("code") == "DEMA2345ABCD"
            out = {"result": {"authKey": "teste-codigo", "user": {"email": "", "name": "Convidado de teste", "guest": True}}} if ok else {"error": {"message": "Invalid invite code", "code": 13}}
        b = json.dumps(out).encode()
        self.send_response(200); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b))); self.end_headers()
        self.wfile.write(b)


ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), H).serve_forever()
