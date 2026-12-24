"""Prova do processo auxiliar das legendas sem o leitor: faz de C# (estado, captura com o VLC de linha de comandos). Uso: motor_sim.py <pasta do motor.jar> <pasta de trabalho>; precisa de java, cvlc, ffmpeg e espeak-ng."""
import functools, http.server, json, os, re, shutil, subprocess, sys, threading, time, urllib.parse, wave
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import motor_media
JAR, T = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2]); RAIZ = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
def falar(t, w): subprocess.run(['espeak-ng', '-v', 'en-us', '-w', w + '.t.wav', t], check=True); subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', w + '.t.wav', '-ar', '16000', '-ac', '1', w], check=True)
if not os.path.exists(T + '/ep2.mkv'): motor_media.preparar(T, 'ffmpeg', falar)
LISTA = {}; PEDIDOS = []
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        PEDIDOS.append(self.path)
        m = re.match(r'/addon/subtitles/\w+/(tt[\d:]+|tt\d+)', urllib.parse.unquote(self.path))
        if m:
            b = motor_media.addon('http://127.0.0.1:8123', LISTA.get(m.group(1), [])); self.send_response(200); self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b); return
        f = os.path.join(T, os.path.basename(self.path.split('?')[0]))
        if not os.path.isfile(f): self.send_error(404); return
        n = os.path.getsize(f); r = re.match(r'bytes=(\d+)-(\d*)', self.headers.get('Range', '')); a = int(r.group(1)) if r else 0; z = int(r.group(2)) if r and r.group(2) else n - 1; z = min(z, n - 1)
        self.send_response(206 if r else 200); self.send_header('Accept-Ranges', 'bytes'); self.send_header('Content-Length', str(z - a + 1))
        if r: self.send_header('Content-Range', 'bytes %d-%d/%d' % (a, z, n))
        self.end_headers()
        with open(f, 'rb') as h:
            h.seek(a); left = z - a + 1
            try:
                while left > 0: d = h.read(min(65536, left)); self.wfile.write(d); left -= len(d)
            except OSError: pass
threading.Thread(target=http.server.ThreadingHTTPServer(('127.0.0.1', 8123), H).serve_forever, daemon=True).start()

class Motor:
    def __init__(self, dados, limpa=True, jvm=()):
        if limpa: shutil.rmtree(dados, ignore_errors=True)
        env = {k: v for k, v in os.environ.items() if k != 'JAVA_TOOL_OPTIONS'}
        self.p = subprocess.Popen(['java', '-Xmx256m', '-XX:+UseSerialGC', *jvm, '-cp', JAR + '/motor.jar', 'io.github.gabrielxyz404.gabiflix.Motor', dados, RAIZ + '/android/app/src/main/assets/silero_v5_16k.bin',
                                   'subsBase', 'http://127.0.0.1:8123/addon'], stdin=subprocess.PIPE, stdout=subprocess.PIPE, env=env, text=True, encoding='utf-8')
        self.msgs = []; self.log = []; self.atraso = 0; self.ativa = None; self.t0 = None; self.caps = 0; threading.Thread(target=self.ler, daemon=True).start()
    def manda(self, **k):
        try: self.p.stdin.write(json.dumps(k) + '\n'); self.p.stdin.flush()
        except (OSError, ValueError): pass   # já fechou
    def ler(self):
        for l in self.p.stdout:
            o = json.loads(l)
            if o['m'] == 'log': self.log.append(o['t']); continue
            if o['m'] == 'cap': self.caps += 1; threading.Thread(target=self.capta, args=(o,), daemon=True).start(); continue
            if o['m'] == 'atraso': self.atraso = o['ms']
            if o['m'] == 'usar': self.ativa = o['i']
            print('%6.1f' % (time.time() - self.t0 if self.t0 else 0), str(o)[:260], flush=True); self.msgs.append(o)
    def capta(self, o):
        t = time.time(); so = '#transcode{acodec=s16l,channels=1,samplerate=48000}:std{access=file,mux=wav,dst=%s}' % o['wav']
        subprocess.run([os.environ.get('VLC', 'vlc'), '-I', 'dummy', '--no-video', '--no-spu', '--no-sout-all', o['url'], ':start-time=%s' % (o['de'] / 1000), ':stop-time=%s' % ((o['de'] + o['dur']) / 1000), '--sout', so, 'vlc://quit'], stderr=subprocess.DEVNULL, stdout=subprocess.DEVNULL, timeout=120)
        n = os.path.getsize(o['wav']) if os.path.exists(o['wav']) else 0
        self.manda(c='cap', id=o['id'], ok=n > 44, fim='fim', pcm=max(0, n - 44) / 96000, seg=time.time() - t, faixa='?')
    def abrir(self, id, video='voz.mkv', pos=60000, **k):
        self.t0 = time.time(); self.pos = pos; self.manda(c='abrir', url='http://127.0.0.1:8123/' + video + '?chave=SEGREDO', tipo='series' if ':' in id else 'movie', id=id, **{'lingua': 'pt', 'subs': [], 'subBases': '', **k})
        def anda():
            while self.p.poll() is None:
                self.manda(c='estado', tocar=True, carregar=False, pausa=False, t=int(self.pos + (time.time() - self.t0) * 1000), dur=1200000, audio=-1, perdidos=0, faixas=True, ptVideo=False, enVideo=False, livre=4 << 30); time.sleep(0.5)
        threading.Thread(target=anda, daemon=True).start()
    def espera(self, f, s):
        z = time.time() + s
        while time.time() < z:
            for m in self.msgs:
                if f(m): return m
            time.sleep(0.2)
    def fechar(self): self.p.stdin.close(); return self.p.wait(5)
    def rss(self): return int(re.search(r'VmRSS:\s+(\d+)', open('/proc/%d/status' % self.p.pid).read()).group(1)) // 1024
falhas = 0
def check(n, ok, i=''):
    global falhas; falhas += not ok; print(('OK    ' if ok else 'FALHA ') + n, i, flush=True)

LISTA['tt0000001'] = [('atrasada.srt', 'por')]
m = Motor(T + '/d1'); m.abrir('tt0000001'); l = m.espera(lambda o: o['m'] == 'legendas', 40); check('legendas entregues', l and len(l['lista']) == 1, l and [x['nome'] for x in l['lista']])
print('memória parada', m.rss(), 'MB'); m.manda(c='usar', i=0)
a = m.espera(lambda o: o['m'] == 'atraso' and o['ms'] != 0, 150); check('automático: corrige os 3 s', a and abs(a['ms'] + 3000) <= 300, (a, round(time.time() - m.t0, 1))); m.espera(lambda o: o['m'] == 'acertadas', 5)
time.sleep(3); print('memória depois', m.rss(), 'MB, capturas', m.caps); check('fecha com o leitor', m.fechar() == 0)
check('o endereço do vídeo nunca vai para o registo', not any('SEGREDO' in x or 'http' in x for x in m.log), [x[:200] for x in m.log if 'http' in x][:2])
m = Motor(T + '/d1', False); m.abrir('tt0000001'); m.espera(lambda o: o['m'] == 'legendas', 40); m.manda(c='usar', i=0); a = m.espera(lambda o: o['m'] == 'atraso', 10); time.sleep(8)
check('ao reabrir: atraso guardado, sem voltar a ouvir', a and abs(a['ms'] + 3000) <= 300 and m.caps == 0, (a, m.caps))
m.manda(c='atraso', ms=1500); time.sleep(1); m.manda(c='sincronizar'); a = m.espera(lambda o: o['m'] == 'botao', 150); check('botão: sincroniza por cima do ajuste manual', a and a['tom'] == 1 and abs(m.atraso + 3000) <= 300, (a, m.atraso)); m.fechar()
LISTA['tt0000002'] = [('outro.srt', 'por'), ('certa.srt', 'por'), ('outro2.srt', 'pob')]
m = Motor(T + '/d2'); m.abrir('tt0000002'); l = m.espera(lambda o: o['m'] == 'legendas', 40); print([x['nome'] for x in l['lista']]); m.manda(c='usar', i=0)
u = m.espera(lambda o: o['m'] == 'usar' or (o['m'] == 'estado' and 'já estava certa' in o['t']), 200)
certa = open(T + '/certa.srt').read(); i = m.ativa if m.ativa is not None else 0
check('entre várias, o áudio fica com a certa', u and open(l['lista'][i]['ficheiro']).read() == certa, u); m.fechar()
# episódio seguinte: legendas em memória e abertura achada pelo som nos dois
LISTA['tt0000003:1:1'] = [('ep1.srt', 'por')]; LISTA['tt0000003:1:2'] = [('ep2.srt', 'por')]
m = Motor(T + '/d3'); m.abrir('tt0000003:1:1', 'ep1.mkv'); m.espera(lambda o: o['m'] == 'legendas', 40); m.manda(c='usar', i=0); m.espera(lambda o: o['m'] == 'estado' and o['tom'] == 1, 60)
m.manda(c='seguinte', id='tt0000003:1:2', url='http://127.0.0.1:8123/ep2.mkv?chave=SEGREDO')
a = m.espera(lambda o: o['m'] == 'abertura', 120); check('abertura do episódio em curso achada pelo som', a and abs(a['de'] - 70000) < 2500 and abs(a['ate'] - 115000) < 2500, a)
n = len(m.msgs); antes = len(PEDIDOS); m.abrir('tt0000003:1:2', 'ep2.mkv'); time.sleep(6); novas = m.msgs[n:]
ab = [o for o in novas if o['m'] == 'abertura']; check('abertura do episódio seguinte já pronta', ab and abs(ab[0]['de'] - 110000) < 2500 and abs(ab[0]['ate'] - 155000) < 2500, ab)
check('legendas do seguinte sem voltar à rede', any(o['m'] == 'legendas' and o['lista'] for o in novas) and not any('addon' in p or '.srt' in p for p in PEDIDOS[antes:]), [p[:60] for p in PEDIDOS[antes:]][:5]); m.fechar()
# tradução EN→PT com o tradutor de mentira (o Bergamot prova-se no Windows): só há inglesas; noutro título há portuguesa e pede-se à mão
LISTA['tt0000004'] = [('en.srt', 'eng'), ('en2.srt', 'eng')]; LISTA['tt0000005'] = [('certa.srt', 'por'), ('en.srt', 'eng')]; JVM = ('-Dgf.bench=true', '-Dgf.lento=700')
def filhos(m): return subprocess.run(['pgrep', '-P', str(m.p.pid)], capture_output=True, text=True).stdout.split()
m = Motor(T + '/d4', jvm=JVM); m.abrir('tt0000004', traduzir=True); j = m.espera(lambda o: o['m'] == 'juntar', 60); check('sem portuguesa: a tradução entra sozinha', j and not j['pedida'] and 'Você' in open(j['ficheiro']).read(), (j, round(time.time() - m.t0, 1)))
check('a tradução corre noutro processo', len(filhos(m)) == 1, filhos(m)); m.manda(c='usar', i=len(m.espera(lambda o: o['m'] == 'legendas', 1)['lista']))
def fim(): return any('completa' in x or 'resultado=ok' in x for x in m.log)
z = time.time() + 60
while time.time() < z and not fim(): time.sleep(0.5)
check('chega ao fim com todas as falas, na mesma faixa', fim() and open(j['ficheiro']).read().count('-->') == open(T + '/en.srt').read().count('-->') and sum(o['m'] == 'juntar' for o in m.msgs) == 1 and any(o['m'] == 'texto' for o in m.msgs)); time.sleep(1)
check('no fim o processo do tradutor acaba', not filhos(m), filhos(m)); m.fechar()
m = Motor(T + '/d4', False, jvm=JVM); m.abrir('tt0000004', traduzir=True); j = m.espera(lambda o: o['m'] == 'juntar', 20); check('ao reabrir: já traduzida, sem outro processo', j and not filhos(m), round(time.time() - m.t0, 1)); m.fechar()
m = Motor(T + '/d5', jvm=JVM); m.abrir('tt0000005', traduzir=True); m.espera(lambda o: o['m'] == 'legendas', 40); time.sleep(6)
check('com portuguesa não traduz sozinha; oferece no menu', not any(o['m'] == 'juntar' for o in m.msgs) and any(o['m'] == 'traduzir' and o['n'] == 1 for o in m.msgs)); m.manda(c='traduzir'); j = m.espera(lambda o: o['m'] == 'juntar', 60); check('pedida no menu: traduz', j and j['pedida'], j)
m.fechar()
for l, fala, nome in (('es', 'Usted no sabe', 'Espanhol'), ('de', 'Sie wissen nicht', 'Alemão')):
    m = Motor(T + '/d6' + l, jvm=JVM); m.abrir('tt0000004', traduzir=True, lingua=l); j = m.espera(lambda o: o['m'] == 'juntar', 60)
    check('legendas em ' + l + ', só há inglesas: traduz para ' + l, j and fala in open(j['ficheiro']).read() and j['nome'].startswith(nome + ' (tradu'), j); m.fechar()
m = Motor(T + '/d7', jvm=JVM); m.abrir('tt0000005', traduzir=True); m.espera(lambda o: o['m'] == 'legendas', 40); time.sleep(3); m.manda(c='traduzir'); m.espera(lambda o: o['m'] == 'juntar', 60)
ps = filhos(m); m.fechar(); time.sleep(1); check('fechar o leitor mata o tradutor a meio', ps and not any(os.path.exists('/proc/' + p) and ' Z ' not in open('/proc/' + p + '/stat').read() for p in ps), ps)
if '-v' in sys.argv: print('\n'.join(m.log))
sys.exit(falhas)
