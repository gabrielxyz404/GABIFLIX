#!/usr/bin/env python3
"""Servidor falso de um addon de traducao por IA (como o Auto-Subs; nada real). Uso: aisim.py PORTA
  /ia/ID.srt      : redirect 302 para /final/ID.srt (o endereco real continua a levar a chave no caminho)
  /final/ID.srt   : desde o 1.o pedido desse ID: ate 3 s HTTP 202 (Retry-After 1); ate 6 s HTTP 200 com uma legenda-aviso de 1 fala; depois a .srt de verdade (40 falas)
  /aviso/ID.srt   : sempre a legenda-aviso (a traducao nunca fica pronta)
  /ingles/ID.srt  : 0-3 s aviso em INGLES com 5 falas; 3-6 s a legenda original em INGLES (40 falas); depois a .srt em PT
  /nada/ID.srt    : HTTP 404
  /conta/ID.srt   : 200 com uma legenda de 3 falas que e a mensagem de ERRO DE CHAVE do addon ("A sua chave de API do Auto-Subs nao foi reconhecida. Verifique em dash...") repetida: nao e traducao em curso
  /contaeco/ID.srt: o mesmo, mas a mensagem repete a chave do pedido (a chave falsa SEGREDOCHAVE0123456789): nunca pode aparecer em lado nenhum
  /conta401/ID.srt: HTTP 401
  /plano/ID.srt   : 200 com 1 fala: "Seu teste gratis de 7 dias terminou. Planos pagos a partir de $1.99/mes - faca upgrade em dash.auto-subs.example..." (conta sem plano)
  /stats/ID.srt   : quantos pedidos /conta*/ID.srt o servidor recebeu (texto simples), para provar que nao ha repeticoes"""
import sys, time, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
port = int(sys.argv[1])
T0 = {}
HITS = {}
LOCK = threading.Lock()
CHAVE = 'SEGREDOCHAVE0123456789'
ERRO = 'A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash.auto-subs.example'
PLANO = 'Seu teste grátis de 7 dias terminou. Planos pagos a partir de $1.99/mês — faça upgrade em dash.auto-subs.example/plano. Os títulos que você já assistiu continuam grátis para reassistir.'
def conta(msg): return '\n'.join('%d\n00:00:%02d,000 --> 00:00:%02d,500\n%s\n' % (i + 1, 1 + i * 6, 5 + i * 6, msg) for i in range(3))

def ts(ms): return '%02d:%02d:%02d,%03d' % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)
def srt(n=40):
    return '\n'.join('%d\n%s --> %s\nVocê não sabe o que ela fez para nós, mas eu também estou aqui [IA %02d]\ne isso é uma linha de baixo que tem de ficar inteira, com você\n' % (i + 1, ts(i * 10000), ts(i * 10000 + 9600), i + 1) for i in range(n))
EN_AVISO = '\n'.join('%d\n00:00:%02d,000 --> 00:00:%02d,500\n%s\n' % (i + 1, 1 + i * 5, 4 + i * 5, t) for i, t in enumerate(['The subtitle is being prepared.', 'Come back in a minute.', 'Thank you for your patience.', 'This may take a while.', 'Stay with us.']))
def en(n=40):
    return '\n'.join('%d\n%s --> %s\nI don\'t know what you are saying, but that is what you want and they have it [EN %02d]\n' % (i + 1, ts(i * 10000), ts(i * 10000 + 9600), i + 1) for i in range(n))
AVISO = '1\n00:00:01,000 --> 00:00:09,000\nA traduzir a legenda, aguarde um momento...\n'

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def end(self, code, body=b'', extra=()):
        self.send_response(code)
        for k, v in extra: self.send_header(k, v)
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def do_GET(self):
        p = self.path.split('?')[0]
        if p.startswith('/ia/'): return self.end(302, b'', [('Location', '/final/' + p[4:])])
        if p.startswith('/nada/'): return self.end(404)
        for pre in ('/conta/', '/contaeco/', '/conta401/', '/plano/'):
            if p.startswith(pre):
                tail = p[len(pre):]
                with LOCK:
                    HITS[tail] = HITS.get(tail, 0) + 1
                if pre == '/conta401/': return self.end(401, b'unauthorized')
                if pre == '/plano/': return self.end(200, ('1\n00:00:01,000 --> 00:00:09,000\n' + PLANO + '\n').encode(), [('Content-Type', 'application/x-subrip; charset=utf-8')])
                msg = ERRO if pre == '/conta/' else ERRO.replace('chave de API', 'chave de API (' + CHAVE + ')')
                return self.end(200, conta(msg).encode(), [('Content-Type', 'application/x-subrip; charset=utf-8')])
        if p.startswith('/stats/'):
            with LOCK:
                n = HITS.get(p[len('/stats/'):], 0)
            return self.end(200, str(n).encode(), [('Content-Type', 'text/plain')])
        if p.startswith('/aviso/'): return self.end(200, AVISO.encode(), [('Content-Type', 'application/x-subrip')])
        if p.startswith('/ingles/'):   # 0-3 s aviso EN com varias falas; 3-6 s o original EN; depois PT
            with LOCK:
                t0 = T0.setdefault(p, time.time())
            dt = time.time() - t0
            body = EN_AVISO if dt < 3 else en() if dt < 6 else srt()
            return self.end(200, body.encode(), [('Content-Type', 'application/x-subrip')])
        if p.startswith('/final/'):
            with LOCK:
                t0 = T0.setdefault(p, time.time())
            dt = time.time() - t0
            if dt < 3: return self.end(202, b'', [('Retry-After', '1')])
            if dt < 6: return self.end(200, AVISO.encode(), [('Content-Type', 'application/x-subrip')])
            return self.end(200, srt().encode(), [('Content-Type', 'application/x-subrip; charset=utf-8')])
        self.end(404)

ThreadingHTTPServer(('127.0.0.1', port), H).serve_forever()
