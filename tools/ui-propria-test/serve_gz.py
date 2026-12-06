"""Servidor estático com gzip (como o GitHub Pages): para medir a rede real sem inflar os ficheiros JSON/JS/CSS. Uso: python3 serve_gz.py <porta> [pasta]"""
import gzip, os, sys
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
PORT = int(sys.argv[1]); ROOT = sys.argv[2] if len(sys.argv) > 2 else "."
class H(SimpleHTTPRequestHandler):
    def __init__(self, *a, **k): super().__init__(*a, directory=ROOT, **k)
    def log_message(self, *a): pass
    def do_GET(self):
        path = self.translate_path(self.path.split("?")[0])
        if os.path.isfile(path) and path.endswith((".json", ".js", ".css", ".html", ".svg")) and "gzip" in (self.headers.get("Accept-Encoding") or ""):
            body = gzip.compress(open(path, "rb").read(), 6); ct = self.guess_type(path)
            self.send_response(200); self.send_header("Content-Type", ct); self.send_header("Content-Encoding", "gzip"); self.send_header("Content-Length", str(len(body))); self.send_header("Cache-Control", "max-age=3600"); self.end_headers(); self.wfile.write(body); return
        super().do_GET()
ThreadingHTTPServer(("0.0.0.0", PORT), H).serve_forever()
