"""Publicação de mentira para o aviso de versão nova (telas.sh). Uso: aviso_mock.py <porta> <pasta> <apk>
/tv.json vem de <pasta>/tv.json (o teste troca-o); /app.apk é o APK de teste, /lento.apk o mesmo devagar, /cortado.apk só metade e /errado.apk outro ficheiro do mesmo tamanho."""
import os, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PASTA, APK = sys.argv[2], sys.argv[3]


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        nome = self.path.strip("/")
        if nome == "tv.json":
            dados = open(os.path.join(PASTA, "tv.json"), "rb").read()
        elif nome in ("app.apk", "lento.apk", "cortado.apk", "errado.apk"):
            dados = open(APK, "rb").read()
        else:
            self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers(); return
        if nome == "errado.apk":
            dados = bytes(len(dados))
        self.send_response(200); self.send_header("Content-Length", str(len(dados))); self.end_headers()
        if nome == "cortado.apk":
            self.wfile.write(dados[:len(dados) // 2]); self.close_connection = True; return
        passo = max(1, len(dados) // 200)
        for i in range(0, len(dados), passo):
            self.wfile.write(dados[i:i + passo])
            if nome == "lento.apk":
                time.sleep(0.15)


ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), H).serve_forever()
