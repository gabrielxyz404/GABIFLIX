#!/usr/bin/env python3
"""Servidor de prova de QUEDAS de ligação (só no CI): serve vídeos por HTTP com Range, a uma velocidade fixa, e provoca uma falha uma única vez
quando o envio passa de um ponto do arquivo (X bytes), como acontece com um link de debrid / servidor de torrent:
  /ok.mp4       sem falha (controlo)
  /pendura.mp4  a ligação que passa de X PENDURA para sempre (o servidor deixa de enviar sem fechar); ligações novas funcionam
  /corta.mp4    a ligação que passa de X é FECHADA a meio (corpo truncado: o Content-Length prometido não chega)
  /queda.mp4    "apagão": a partir de X TODAS as ligações (as abertas e as novas) ficam penduradas por OUT_S segundos (o servidor volta depois)
Uso: queda.py PASTA PORTA   (RATE_KBPS=400 FAIL_AT=4000000 OUT_S=40 LOG=/tmp/queda.log)
O registro (LOG) tem uma linha por evento com o epoch, para casar com o registro do app."""
import os, re, sys, threading, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler

ROOT, PORT = sys.argv[1], int(sys.argv[2])
RATE = float(os.environ.get('RATE_KBPS', '400')) * 1024
FAIL_AT = int(os.environ.get('FAIL_AT', '4000000'))
OUT_S = float(os.environ.get('OUT_S', '40'))
LOG = os.environ.get('LOG', '/tmp/queda.log')
lock = threading.Lock()
fired = {}          # nome -> epoch em que a falha começou
outage_end = {}     # nome -> epoch em que o apagão acaba


def note(s):
    with lock:
        with open(LOG, 'a') as f:
            f.write('%.3f %s\n' % (time.time(), s))


class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a):
        pass

    def do_HEAD(self):
        self.serve(False)

    def do_GET(self):
        self.serve(True)

    def hang(self, name, until=None):
        """não responde: espera (para sempre, ou até 'until') e, se o cliente já foi embora, sai"""
        while until is None or time.time() < until:
            time.sleep(0.5)
            try:
                self.connection.setblocking(False)
                try:
                    if self.connection.recv(1, __import__('socket').MSG_PEEK) == b'':
                        return
                except BlockingIOError:
                    pass
                finally:
                    self.connection.setblocking(True)
            except Exception:
                return
        self.close_connection = True

    def serve(self, body):
        name = os.path.basename(self.path.split('?')[0])
        p = os.path.join(ROOT, name)
        if not os.path.isfile(p):
            self.send_response(404); self.send_header('Content-Length', '0'); self.end_headers(); return
        # durante um apagão nada responde
        if name in outage_end and time.time() < outage_end[name]:
            note('%s pedido durante o apagão (range=%s) -> pendurado' % (name, self.headers.get('Range')))
            self.hang(name, outage_end[name]); return
        size = os.path.getsize(p)
        a, b, code = 0, size - 1, 200
        rh = self.headers.get('Range')
        if rh:
            m = re.match(r'bytes=(\d*)-(\d*)', rh)
            if m:
                if m.group(1): a = int(m.group(1))
                if m.group(2): b = int(m.group(2))
                if not m.group(1) and m.group(2): a = max(0, size - int(m.group(2))); b = size - 1
                b = min(b, size - 1); code = 206
        n = b - a + 1
        self.send_response(code)
        self.send_header('Content-Type', 'video/mp4')
        self.send_header('Accept-Ranges', 'bytes')
        self.send_header('Content-Length', str(n))
        if code == 206: self.send_header('Content-Range', 'bytes %d-%d/%d' % (a, b, size))
        self.end_headers()
        if not body: return
        note('%s pedido range=%d-%d' % (name, a, b))
        pos, sent, t0 = a, 0, time.time()
        try:
            with open(p, 'rb') as f:
                f.seek(a)
                while sent < n:
                    if name != 'ok.mp4' and name not in fired and a < FAIL_AT <= pos:   # só a leitura sequencial que ATRAVESSA X (não as sondas ao fim do arquivo)
                        with lock:
                            first = name not in fired
                            if first: fired[name] = time.time()
                        if first:
                            if name == 'pendura.mp4':
                                note('%s FALHA: esta ligação pendura em %d (para sempre)' % (name, pos)); self.hang(name); return
                            if name == 'corta.mp4':
                                note('%s FALHA: ligação fechada a meio em %d' % (name, pos)); self.connection.shutdown(2); self.close_connection = True; return
                            if name == 'queda.mp4':
                                outage_end[name] = time.time() + OUT_S
                                note('%s FALHA: apagão de %d s a partir de %d' % (name, OUT_S, pos)); self.hang(name, outage_end[name]); self.connection.close(); self.close_connection = True; return
                    chunk = f.read(min(16384, n - sent))
                    if not chunk: break
                    self.wfile.write(chunk); sent += len(chunk); pos += len(chunk)
                    # velocidade fixa
                    ahead = sent / RATE - (time.time() - t0)
                    if ahead > 0: time.sleep(ahead)
        except Exception as e:
            note('%s ligação terminou (%s) em %d' % (name, type(e).__name__, pos))


class S(ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 64

S(('127.0.0.1', PORT), H).serve_forever()
