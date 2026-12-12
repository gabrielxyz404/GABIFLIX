#!/usr/bin/env python3
"""Servidores falsos para o teste de emulador dos addons de legendas da CONTA (nada de serviços reais nem chaves verdadeiras).
Uso: fake-addon-conta.py PORTA BASE PAPEL [CHAVE]
 principal-vazio : stream + meta, sem legendas (o addon único de antes não dá PT)
 principal-certa : stream + meta + 2 PT (certa1/certa2)
 conta-ok        : addon da conta (o endereço leva CHAVE como 1.º segmento do caminho): 1 PT (rk1.srt), so se o caminho trouxer a chave
 conta-lenta     : como conta-ok, mas responde só ao fim de 8 s
 conta-erro      : responde HTTP 500
 conta-ia        : simula um addon de traducao por IA (como o Auto-Subs; so a chave e falsa): lista 1 PT cujo endereco (com a CHAVE) da primeiro um redirect; a legenda so existe
                   ao fim de ~22 s do 1.o pedido: ate aos 8 s responde 202 (Retry-After 2), depois aviso de 1 fala, aviso em ingles com 5 falas, o original em ingles (40 falas) e so aos 22 s a .srt em PT
conta-chave     : addon de IA (Auto-Subs) com a CHAVE ERRADA: lista 1 PT e o endereco dessa legenda responde SEMPRE 200 com uma legenda de 3 falas que e a mensagem de erro
                   ("A sua chave de API do Auto-Subs nao foi reconhecida. Verifique em dash...")
 conta-plano     : como conta-chave, mas a mensagem e a do teste gratis terminado ("Seu teste gratis de 7 dias terminou. Planos pagos ... faca upgrade em dash...")
Cada pedido recebido e escrito em /tmp/addon-PORTA.req (so o caminho sem a chave)."""
import json, sys, time, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
port, base, papel = int(sys.argv[1]), sys.argv[2], sys.argv[3]
chave = sys.argv[4] if len(sys.argv) > 4 else ''
NOME = 'Filme.Teste.1985.1080p.BluRay.x264-AAA.mkv'
streams = [{'name': 'Fake 1080p', 'title': NOME + '\n💾 0.2 GB', 'url': '%s/t.mkv' % base, 'behaviorHints': {'filename': NOME, 'videoSize': 200_000_000}}]

IA_T0 = [0.0]
IA_LOCK = threading.Lock()

def ia_srt(n=40):
    def ts(ms): return '%02d:%02d:%02d,%03d' % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)
    out = []
    for i in range(n):
        a = i * 10000
        out.append('%d\n%s --> %s\nVocê não sabe o que ela fez para nós, mas eu também estou aqui [IA %02d]\ne isso é uma linha de baixo que tem de ficar inteira, com você\n' % (i + 1, ts(a), ts(a + 9600), i + 1))
    return '\n'.join(out)

IA_EN_AVISO = '\n'.join('%d\n00:00:%02d,000 --> 00:00:%02d,500\n%s\n' % (i + 1, 1 + i * 5, 4 + i * 5, t) for i, t in enumerate(['The subtitle is being prepared.', 'Come back in a minute.', 'Thank you for your patience.', 'This may take a while.', 'Stay with us.']))

def ia_en(n=40):   # a legenda original em ingles, devolvida enquanto traduz
    def ts(ms): return '%02d:%02d:%02d,%03d' % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)
    return '\n'.join('%d\n%s --> %s\nI don\'t know what you are saying, but that is what you want and they have it [EN %02d]\n' % (i + 1, ts(i * 10000), ts(i * 10000 + 9600), i + 1) for i in range(n))

ERRO_CHAVE = 'A sua chave de API do Auto-Subs não foi reconhecida. Verifique em dash.auto-subs.example'
ERRO_PLANO = 'Seu teste grátis de 7 dias terminou. Planos pagos a partir de $1.99/mês — faça upgrade em dash.auto-subs.example/plano. Os títulos que você já assistiu continuam grátis para reassistir.'

def erro_srt(msg, n):
    return '\n'.join('%d\n00:00:%02d,000 --> 00:00:%02d,500\n%s\n' % (i + 1, 1 + i * 6, 5 + i * 6, msg) for i in range(n))

IA_AVISO = '1\n00:00:01,000 --> 00:00:09,000\nA traduzir a legenda, aguarde um momento...\n'

def sub(n, f, lang, m='i'):
    return {'id': str(n), 'lang': lang, 'url': '%s/%s' % (base, f), 'm': m, 'SubEncoding': 'UTF-8'}

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, body, code=200):
        raw = json.dumps(body).encode()
        self.send_response(code); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def do_GET(self):
        p = self.path
        if chave:
            if not p.startswith('/' + chave + '/'):
                self.send_response(404); self.end_headers(); return
            p = p[len(chave) + 1:]
        open('/tmp/addon-%d.req' % port, 'a').write(p.split('?')[0] + '\n')
        if papel == 'conta-erro': return self.send({'erro': 'x'}, 500)
        if papel == 'conta-lenta': time.sleep(8)
        if p.startswith('/stream/'): return self.send({'streams': streams})
        if p.startswith('/meta/'): return self.send({'meta': {'id': 'tt9999999', 'type': 'movie', 'name': 'Filme Teste', 'runtime': '70 min'}})
        if papel in ('conta-chave', 'conta-plano') and p.startswith('/ia/'):
            raw = (erro_srt(ERRO_CHAVE, 3) if papel == 'conta-chave' else erro_srt(ERRO_PLANO, 1)).encode('utf-8')
            self.send_response(200); self.send_header('Content-Type', 'application/x-subrip; charset=utf-8'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw); return
        if papel == 'conta-ia' and p.startswith('/ia/'):
            with IA_LOCK:
                if not IA_T0[0]: IA_T0[0] = time.time()
                dt = time.time() - IA_T0[0]
            open('/tmp/addon-%d.req' % port, 'a').write('  IA dt=%.0f\n' % dt)
            if p.startswith('/ia/9.srt'):   # 1.o salto: redirect para o ficheiro final (o endereco continua a levar a chave)
                self.send_response(302); self.send_header('Location', '/%s/ia/final.srt' % chave); self.send_header('Content-Length', '0'); self.end_headers(); return
            if dt < 8: self.send_response(202); self.send_header('Retry-After', '2'); self.send_header('Content-Length', '0'); self.end_headers(); return
            # 8-12 s: aviso de 1 fala; 12-16 s: aviso em INGLES com varias falas; 16-22 s: o original em INGLES; depois a traducao em PT
            raw = (IA_AVISO if dt < 12 else IA_EN_AVISO if dt < 16 else ia_en() if dt < 22 else ia_srt()).encode('utf-8')
            self.send_response(200); self.send_header('Content-Type', 'application/x-subrip; charset=utf-8'); self.send_header('Content-Length', str(len(raw))); self.end_headers(); self.wfile.write(raw); return
        if p.startswith('/subtitles/'):
            if papel in ('conta-ia', 'conta-chave', 'conta-plano'): return self.send({'subtitles': [{'id': '9', 'lang': 'por', 'url': 'http://10.0.2.2:%d/%s/ia/9.srt' % (port, chave), 'm': 'i', 'SubEncoding': 'UTF-8'}]})
            if papel == 'principal-vazio': return self.send({'subtitles': []})
            if papel == 'principal-certa': return self.send({'subtitles': [sub(1, 'certa1.srt', 'por'), sub(2, 'certa2.srt', 'pob')]})
            return self.send({'subtitles': [sub(7, 'rk1.srt', 'por')]})
        self.send_response(404); self.end_headers()

ThreadingHTTPServer(('0.0.0.0', port), H).serve_forever()
