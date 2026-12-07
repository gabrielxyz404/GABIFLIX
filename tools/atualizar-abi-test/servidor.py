#!/usr/bin/env python3
"""Servidor de teste: serve uma pasta por HTTP e regista cada pedido (hora, método, caminho, código, tamanho) num ficheiro. uso: servidor.py PASTA PORTA REGISTO"""
import http.server
import os
import re
import socketserver
import sys
import time

root, port, logp = sys.argv[1], int(sys.argv[2]), sys.argv[3]


class H(http.server.SimpleHTTPRequestHandler):
    """com suporte a Range (o libVLC pede partes do vídeo e salta na linha do tempo; sem isto cada salto era "ligação perdida")"""
    def __init__(self, *a, **k):
        self._range = None
        super().__init__(*a, directory=root, **k)

    def end_headers(self):
        self.send_header("Accept-Ranges", "bytes")
        super().end_headers()

    def send_head(self):
        rng = self.headers.get("Range")
        path = self.translate_path(self.path)
        m = re.match(r"bytes=(\d*)-(\d*)$", rng or "")
        if not m or not os.path.isfile(path):
            return super().send_head()
        size = os.path.getsize(path)
        if m.group(1) == "":
            start, end = max(0, size - int(m.group(2) or 0)), size - 1
        else:
            start, end = int(m.group(1)), int(m.group(2)) if m.group(2) else size - 1
        end = min(end, size - 1)
        if start > end:
            self.send_error(416)
            return None
        f = open(path, "rb")
        f.seek(start)
        self._range = end - start + 1
        self.send_response(206)
        self.send_header("Content-Type", self.guess_type(path))
        self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        return f

    def copyfile(self, source, outputfile):
        if self._range is None:
            return super().copyfile(source, outputfile)
        left = self._range
        while left > 0:
            b = source.read(min(65536, left))
            if not b:
                break
            outputfile.write(b)
            left -= len(b)

    def log_request(self, code="-", size="-"):
        with open(logp, "a") as f:
            f.write("%.3f %s %s %s %s\n" % (time.time(), self.command, self.path, code, size))

    def log_message(self, *a):
        pass


class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


S(("0.0.0.0", port), H).serve_forever()
