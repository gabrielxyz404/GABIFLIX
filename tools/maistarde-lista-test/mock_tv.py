#!/usr/bin/env python3
"""O servidor de mentira do pacote A (site, conta, Cinemeta, imagens) com a conta do Mais Tarde (conta.py) no lugar da biblioteca de três filmes, e fichas de séries com um episódio
recente para as que a conta marca como "novo episódio". Acrescenta: GET /_lib (a biblioteca como ficou depois das gravações) e GET /_ctl?libreset=vazio|conta.
Uso: mock_tv.py PORTA RAIZ_DO_REPOSITORIO. Nada de addons nem de chaves."""
import sys, os, json, time, hashlib, re
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.abspath(sys.argv[2])
sys.path.insert(0, HERE); os.environ["REPO"] = ROOT
import conta
src = open(os.path.join(ROOT, "tools", "pacote-a-test", "mock.py")).read()
src = src.replace("ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()", "")
ns = {"__name__": "mock_base", "__file__": os.path.join(ROOT, "tools", "pacote-a-test", "mock.py")}
sys.argv = [sys.argv[0], sys.argv[1], sys.argv[2]]
exec(compile(src, "mock.py", "exec"), ns)
LIB, BASE, LOCK = ns["LIB"], ns["BASE"], ns["LOCK"]
lib, seen, newep = conta.account()
def load(kind):
    with LOCK:
        LIB.clear()
        if kind == "conta":
            for it in json.loads(json.dumps(lib)):
                it["poster"] = "%s/img/poster-%d.jpg" % (BASE, int(hashlib.md5(it["_id"].encode()).hexdigest(), 16) % 6)
                LIB[it["_id"]] = it
load("conta")
base_meta = ns["meta_for"]
def meta_for(typ, code):
    m = base_meta(typ, code)
    if typ == "series" and code in newep:
        day = time.strftime("%Y-%m-%dT00:00:00.000Z", time.gmtime(time.time() - 3 * 86400))
        m["videos"] = [{"id": "%s:1:%d" % (code, e), "season": 1, "episode": e, "released": "2025-01-01T00:00:00.000Z"} for e in (1, 2, 3, 4)] + [{"id": code + ":2:1", "season": 2, "episode": 1, "released": day}]
    return m
ns["meta_for"] = meta_for
H0 = ns["H"]
class H(H0):
    def do_GET(self):
        p = self.path.split("?")[0]
        if p == "/_lib":
            with LOCK: snap = json.loads(json.dumps(list(LIB.values())))
            return self.js(snap)
        if p == "/_ctl" and "libreset=" in self.path:
            load("conta" if "libreset=conta" in self.path else "vazio"); return self.js({"ok": True})
        return H0.do_GET(self)
from http.server import ThreadingHTTPServer
ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), H).serve_forever()
