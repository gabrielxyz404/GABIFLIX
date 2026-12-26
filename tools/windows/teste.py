"""Prova da app de Windows no CI: instala em silêncio, abre, navega (conta e metadados de imitação, os mesmos de tools/ui-propria-test), abre o leitor
com vídeos de prova, mede memória/CPU/arranque, atualiza e desinstala. Uso: python teste.py <pasta com os instaladores> <pasta de saída>"""
import ctypes, ctypes.wintypes, functools, hashlib, http.server, io, json, os, re, shutil, socketserver, subprocess, sys, threading, time, traceback, urllib.request
import psutil
from PIL import ImageGrab
from playwright.sync_api import sync_playwright

RAIZ = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
sys.path.insert(0, os.path.join(RAIZ, 'tools', 'ui-propria-test'))
import mocks
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import motor_media
LEGENDAS = {}

INST, OUT = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2])
os.makedirs(OUT, exist_ok=True)
TMP = os.path.join(os.environ.get('RUNNER_TEMP', os.environ.get('TEMP', '/tmp')), 'fp-teste')
shutil.rmtree(TMP, ignore_errors=True)
MEDIA = os.path.join(TMP, 'media'); os.makedirs(MEDIA)
APPDIR = os.path.join(os.environ['LOCALAPPDATA'], 'Programs', 'FramePlay'); EXE = os.path.join(APPDIR, 'FramePlay.exe')
PORT = 8099; BASE = 'http://127.0.0.1:%d' % PORT; UI = BASE + '/ui/index.html'
res = []; medidas = []

def check(nome, ok, info=''):
    res.append(bool(ok)); linha = ('OK    ' if ok else 'FALHA ') + nome + ('  [' + str(info)[:400] + ']' if info != '' else '')
    print(linha, flush=True); open(os.path.join(OUT, 'resultados.txt'), 'a', encoding='utf-8').write(linha + '\n')

def medida(nome, valor):
    medidas.append((nome, valor)); print('MEDIDA', nome, valor, flush=True)
    open(os.path.join(OUT, 'medidas.txt'), 'a', encoding='utf-8').write('%s: %s\n' % (nome, valor))

# ---------- servidor local: a UI do ramo, os vídeos (com Range) e uma release de imitação ----------
REPORTES, LENTO = [], {}
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_POST(self):
        REPORTES.append(self.rfile.read(int(self.headers.get('Content-Length', 0))).decode('utf-8', 'replace'))
        self.send_response(200); self.send_header('Content-Length', '0'); self.end_headers()
    def translate_path(self, path):
        p = path.split('?')[0]
        if p.startswith('/media/'): return os.path.join(MEDIA, re.sub(r'^lento\d+-', '', os.path.basename(p)))
        return super().translate_path(path)
    def send_head(self):
        m = re.match(r'/addon/subtitles/\w+/(tt[\d]+)', self.path)
        if m:   # o addon de legendas de imitação (motor_media)
            b = motor_media.addon(BASE + '/media', LEGENDAS.get(m.group(1), [])); self.send_response(200); self.send_header('Content-Type', 'application/json'); self.send_header('Content-Length', str(len(b))); self.end_headers()
            return io.BytesIO(b)
        f = self.translate_path(self.path)
        rng = self.headers.get('Range')
        if not rng or not os.path.isfile(f): return super().send_head()
        size = os.path.getsize(f); m = re.match(r'bytes=(\d*)-(\d*)', rng)
        a = int(m.group(1)) if m.group(1) else max(0, size - int(m.group(2)))
        b = min(size - 1, int(m.group(2))) if m.group(1) and m.group(2) else size - 1
        if a >= size: self.send_error(416); return None
        self.send_response(206); self.send_header('Content-Type', self.guess_type(f)); self.send_header('Accept-Ranges', 'bytes')
        self.send_header('Content-Range', 'bytes %d-%d/%d' % (a, b, size)); self.send_header('Content-Length', str(b - a + 1)); self.end_headers()
        fh = open(f, 'rb'); fh.seek(a); self.left = b - a + 1; return fh
    def copyfile(self, src, dst):
        left = getattr(self, 'left', None)
        m = re.search(r'/media/lento(\d+)-', self.path)
        if m: time.sleep(max(0, LENTO.setdefault(self.path, time.time()) + int(m.group(1)) - time.time()))   # responde logo mas só manda o vídeo ao fim de N s: o filme que não chega a abrir
        try:
            if left is None: return super().copyfile(src, dst)
            while left > 0:
                d = src.read(min(65536, left))
                if not d: break
                dst.write(d); left -= len(d)
        except (ConnectionError, OSError): pass
        finally: self.left = None

class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    request_queue_size = 128   # com 5 (o normal) o Windows recusava scripts em rajada: «FP.t is not a function»
    def handle_error(self, *a): pass

threading.Thread(target=S(('127.0.0.1', PORT), functools.partial(H, directory=RAIZ)).serve_forever, daemon=True).start()

# ---------- a app ----------
class App:
    def __init__(self, nome, url=UI, cdp=9333, extra=()):
        self.dir = os.path.join(TMP, nome); os.makedirs(self.dir, exist_ok=True)
        self.cmdfile = os.path.join(self.dir, 'cmd.txt'); self.cdp = cdp
        args = [EXE, '--test-data', self.dir, '--test-cmd', self.cmdfile, '--test-no-open']
        if url: args += ['--test-url', url]
        if cdp: args += ['--test-cdp', str(cdp)]
        self.t0 = time.time(); self.p = subprocess.Popen(args + list(extra))
    def log(self):
        try: return open(os.path.join(self.dir, 'app.log'), encoding='utf-8-sig', errors='replace').read()
        except OSError: return ''
    def wait_log(self, rx, timeout=30, after=0, page=None):
        end = time.time() + timeout
        while time.time() < end:
            m = re.search(rx, self.log()[after:])
            if m: return m
            if page: page.wait_for_timeout(300)
            else: time.sleep(0.3)
        return None
    def cmd(self, *linhas, page=None):
        open(self.cmdfile + '.t', 'w').write('\n'.join(linhas) + '\n'); os.replace(self.cmdfile + '.t', self.cmdfile)
        for _ in range(30):
            if not os.path.exists(self.cmdfile): break
            if page: page.wait_for_timeout(200)
            else: time.sleep(0.2)
    def connect(self, pw):
        end = time.time() + 60
        while True:
            try:
                self.b = pw.chromium.connect_over_cdp('http://127.0.0.1:%d' % self.cdp); ctx = self.b.contexts[0]
                if ctx.pages:
                    # espera pela navegação inicial da própria app: num PC lento (ARM64) ela ainda ia a meio e interrompia o goto da prova
                    page = ctx.pages[0]; page.wait_for_url(lambda u: u.startswith(BASE + '/ui/'), timeout=60000)
                    return ctx, page
            except Exception:
                if time.time() > end: raise
            time.sleep(0.5)
    def procs(self):
        try: p = psutil.Process(self.p.pid); return [p] + p.children(recursive=True)
        except psutil.NoSuchProcess: return []
    def memoria(self):
        """memória privada residente (a coluna do Gestor de Tarefas) da app + processos do WebView2, em MB"""
        tot, por = 0, {}
        for p in self.procs():
            try: m = p.memory_full_info().uss / 2**20; tot += m; por[p.name()] = round(por.get(p.name(), 0) + m)
            except psutil.Error: pass
        return round(tot), por
    def cpu(self, seg, page):
        ps = self.procs()
        def t():
            s = 0
            for p in ps:
                try: c = p.cpu_times(); s += c.user + c.system
                except psutil.Error: pass
            return s
        a, t0 = t(), time.time(); page.wait_for_timeout(seg * 1000); return round((t() - a) / (time.time() - t0) / psutil.cpu_count() * 100, 1)
    def vivo(self): return self.p.poll() is None
    def fechar(self):
        for p in self.procs():
            try: p.kill()
            except psutil.Error: pass
        time.sleep(1.5)

def ecra(nome):
    try: ImageGrab.grab().save(os.path.join(OUT, nome + '.png'))
    except Exception as e: print('sem captura do ecrã:', e)

def foto(page, nome):
    try: page.screenshot(path=os.path.join(OUT, nome + '.png'))
    except Exception as e: print('sem captura da página:', str(e)[:150])

def instalador(nome): return os.path.join(INST, nome)

def instalar(exe):
    t = time.time()
    r = subprocess.run([exe, '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/LOG=' + os.path.join(OUT, 'instalador.log')], timeout=600)
    return r.returncode, round(time.time() - t)

def versao():
    return subprocess.run(['powershell', '-NoProfile', '-Command', "(Get-Item '%s').VersionInfo.FileVersion" % EXE], capture_output=True, text=True).stdout.strip()

def atalho(): return os.path.exists(os.path.join(os.environ['APPDATA'], r'Microsoft\Windows\Start Menu\Programs\FramePlay.lnk'))

# =====================================================================
def prova_instalar():
    code, seg = instalar(instalador('FramePlay-Setup.exe'))
    check('instalação silenciosa sem pedir administrador', code == 0 and os.path.isfile(EXE), (code, seg))
    check('atalho no menu Iniciar', atalho())
    medida('instalado em disco (MB)', round(sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(APPDIR) for f in fs) / 2**20))
    medida('versão instalada', versao())
    arm = os.path.isdir(os.path.join(APPDIR, 'libvlc', 'win-arm64'))
    check('o instalador escolheu a arquitetura certa', arm == (os.environ.get('ARQ') == 'arm64'), sorted(os.listdir(os.path.join(APPDIR, 'libvlc'))))

def prova_arranque_real():
    """contra o site publicado (o que o utilizador abre), sem conta: tempo até a interface aparecer, a frio e de novo"""
    for i, rotulo in enumerate(('primeira abertura', 'segunda abertura')):
        try: antes = len(open(os.path.join(TMP, 'real', 'app.log'), encoding='utf-8-sig', errors='replace').read())
        except OSError: antes = 0
        a = App('real', url=None, cdp=None)
        m = a.wait_log(r'interface à vista ao fim de (\d+) ms', 60, antes)
        check('abre o site publicado (%s)' % rotulo, m and a.vivo())
        if m: medida('arranque até a interface, site publicado, %s (ms)' % rotulo, int(m.group(1)))
        time.sleep(2); ecra('01-ecra-site-publicado' if i == 0 else '01b-ecra-segunda'); a.fechar()

def prova_interface(pw):
    st = mocks.State()
    a = App('ui'); ctx, page = a.connect(pw); erros = []
    j = Janela(); ar = ctypes.wintypes.RECT(); j.u.SystemParametersInfoW(0x30, 0, ctypes.byref(ar), 0); r = j.rect()
    aw, ah = ar.right - ar.left, ar.bottom - ar.top
    check('primeiro arranque: cerca de 80 % do ecrã, centrada', 0.75 <= r[2] / aw <= 0.9 and 0.75 <= r[3] / ah <= 0.9 and abs((r[0] - ar.left) * 2 + r[2] - aw) <= 4, (r, (aw, ah)))
    mocks.install(ctx, st, perfil=None)
    page.on('pageerror', lambda e: erros.append((str(e) + ' | ' + str(e.stack).replace(chr(10), ' '))[:350]))
    page.goto(UI + '#/login'); page.wait_for_selector('[data-fp=login-email]', timeout=30000); page.wait_for_timeout(800)
    a.cmd('resize 1280 800', page=page); page.wait_for_timeout(800)
    ambiente = page.evaluate("({app:FP.app,win:FP.win,ponte:typeof FramePlayNative,v:FramePlayNative.version(),w:innerWidth,h:innerHeight,dpr:devicePixelRatio,fs:document.documentElement.hasAttribute('data-fp-fs')})")
    check('a UI reconhece a app de Windows e tem a ponte', ambiente['app'] == 'mac' and ambiente['win'] and ambiente['ponte'] == 'object' and ambiente['v'] == 5 and ambiente['fs'], ambiente)
    foto(page, '02-entrar')
    page.fill('[data-fp=login-email]', 'autorizado@exemplo.test'); page.fill('[data-fp=login-pass]', 'palavra-passe-1'); page.click('[data-fp=login-submit]')
    page.wait_for_timeout(3000)
    check('entrar com a conta FramePlay (servidor de imitação)', st.logins == 1 and '#/login' not in page.evaluate('location.hash'), page.evaluate('location.hash'))
    foto(page, '03-perfis')
    page.goto(UI + '#/perfis'); page.wait_for_timeout(1500)
    page.get_by_text('Teste', exact=True).first.click(); page.wait_for_timeout(6000)
    check('escolher o perfil leva ao Início', page.evaluate("location.hash.replace('#','')") in ('', '/'), page.evaluate('location.hash'))
    foto(page, '04-inicio'); ecra('04-ecra-inicio')
    page.wait_for_timeout(8000)
    mem, por = a.memoria(); medida('memória no Início, parada (MB privados)', mem); medida('  por processo', por)
    medida('CPU no Início, parada (% da máquina)', a.cpu(10, page))
    medida('heap de JS no Início (MB)', page.evaluate('performance.memory ? Math.round(performance.memory.usedJSHeapSize/1048576) : -1'))

    for nome, rota, espera in (('05-servico', '#/servico/netflix', 5000), ('06-ficha', '#/detail/movie/tt0816692', 5000), ('07-serie', '#/detail/series/tt0944947', 5000),
                               ('08-pesquisa', '#/search', 2500), ('09-mais-tarde', '#/library', 3000), ('10-surpresa', '#/surpresa', 4000),
                               ('12-definicoes', '#/settings', 2500), ('13-addons', '#/addons', 2500)):
        page.evaluate('location.hash=%s' % json.dumps(rota)); page.wait_for_timeout(espera); foto(page, nome)
        check('página %s desenha' % rota, page.evaluate("!!document.querySelector('#view > *')") and a.vivo())
        check('%s: nada clicável por baixo dos botões do Windows' % rota, not page.evaluate(SOBREPOSTOS), page.evaluate(SOBREPOSTOS))
        if nome in ('05-servico', '06-ficha'): ecra(nome + '-ecra')
        if nome == '12-definicoes':
            page.evaluate("location.hash='#/settings?sec=ajuda'"); page.wait_for_timeout(1200); foto(page, '12b-ajuda'); antes = len(a.log()); page.click('[data-fp=set-diag]'); m = a.wait_log('informações do PC copiadas=True', 8, antes, page); page.wait_for_timeout(500)
            t = transferencia(); medida('Copiar informações do PC', ' | '.join(t.split('\n')))
            check('Definições: copiar informações do PC (sem endereços nem contas)', m and 'Placa gráfica:' in t and 'HDR:' in t and 'Memória:' in t and 'http' not in t and '@' not in t
                  and 'Copiado' in page.locator('[data-fp=set-diag]').inner_text(), t[:300])
        if nome == '06-ficha' and page.locator('[data-fp=choose]').count():
            page.click('[data-fp=choose]'); page.wait_for_timeout(2000); foto(page, '06b-fontes'); ecra('06b-ecra-fontes')
            check('folha das fontes: nada clicável por baixo dos botões do Windows', not page.evaluate(SOBREPOSTOS), page.evaluate(SOBREPOSTOS))
            page.keyboard.press('Escape'); page.wait_for_timeout(800)
    ecra('12-ecra-definicoes')
    page.evaluate("location.hash='#/search'"); page.wait_for_timeout(1500)
    page.fill('input.fp-search-input', 'inter'); page.keyboard.press('Enter'); page.wait_for_timeout(3000); foto(page, '14-resultados')
    prova_trailers(page)
    # o botão Trailer da ficha passa pela ponte (playTrailer): leitor do YouTube por cima da página, sem abrir o navegador
    page.evaluate("location.hash='#/detail/movie/tt0816692'"); page.wait_for_timeout(2500)
    antes = len(a.log()); page.evaluate("FramePlayNative.playTrailer('aqz-KE-bpKQ','Big Buck Bunny')"); page.wait_for_timeout(12000)
    tr = page.evaluate("(function(){var f=document.querySelector('.fp-tr iframe'),m=document.querySelector('.fp-tr-msg');return {iframe:f?f.src.slice(0,42):null,erro:m?m.textContent:null}})()")
    foto(page, '11b-trailer')
    check('Trailers: o leitor do YouTube abre dentro do WebView2, sem navegador', tr['iframe'] and 'ligação externa' not in a.log()[antes:], tr)
    medida('trailer no runner (o YouTube pode recusar máquinas de CI; ver 11b-trailer.png)', tr['erro'] or 'sem mensagem de erro')
    page.keyboard.press('Escape'); page.wait_for_timeout(800)
    check('Esc fecha o trailer', page.evaluate("!document.querySelector('.fp-tr')"))

    # fontes e «Real-Debrid em uso»
    st.playing = [{'deviceId': 'outro', 'provider': 'rd', 'device': 'tv', 'profileId': 'p2', 'profileName': 'Outro', 'title': 'Outro filme'}]
    page.evaluate("location.hash='#/'"); page.wait_for_timeout(1500)
    s = page.evaluate("FP.emUso.fetch().then(function(s){return s.banner})")
    check('«Real-Debrid em uso» noutro aparelho chega a este', 'Real-Debrid' in s, s); st.playing = []

    # teclado
    page.evaluate("location.hash='#/'"); page.wait_for_timeout(1500)
    page.keyboard.press('Control+2'); page.wait_for_timeout(800); h2 = page.evaluate('location.hash')
    page.keyboard.press('Control+f'); page.wait_for_timeout(1200); hf = page.evaluate("[location.hash, document.activeElement.className]")
    page.keyboard.press('Control+,'); page.wait_for_timeout(800); hs = page.evaluate('location.hash')
    page.keyboard.press('Escape'); page.wait_for_timeout(800); he = page.evaluate('location.hash')
    check('teclado: Ctrl+2, Ctrl+F (cursor no campo), Ctrl+, e Esc para voltar', h2.startswith('#/library') and hf[0].startswith('#/search') and 'search' in hf[1] and hs.startswith('#/settings') and he != hs, (h2, hf, hs, he))
    page.evaluate("location.hash='#/'"); page.wait_for_timeout(2000)
    kbd = page.evaluate("[].map.call(document.querySelectorAll('kbd'),function(k){return k.textContent})")
    check('as dicas mostram Ctrl em vez de ⌘', kbd and all('⌘' not in k for k in kbd), kbd)
    antes = len(a.log()); page.keyboard.press('F11'); m1 = a.wait_log(r'ecrã inteiro True', 8, antes, page); page.wait_for_timeout(1000); ecra('15-ecra-inteiro')
    a.cmd('state', page=page); e1 = a.wait_log(r'janela (\d+)x(\d+) dpi \d+ cheio=True', 8, antes, page)
    page.keyboard.press('Escape'); m2 = a.wait_log(r'ecrã inteiro False', 8, antes, page)
    check('ecrã inteiro: F11 entra e Esc sai', m1 and e1 and m2, e1 and e1.group(0))

    # janela: tamanho mínimo, e a memória com a janela minimizada
    antes = len(a.log()); a.cmd('resize 300 200', 'state', page=page); m = a.wait_log(r'janela (\d+)x(\d+) dpi (\d+)', 8, antes, page)
    check('a janela não fica abaixo do mínimo', m and int(m.group(1)) >= 800 and int(m.group(2)) >= 500, m and m.group(0))
    a.cmd('resize 1280 800', page=page); page.wait_for_timeout(1000)
    prova_faixa(a, page); a.cmd('resize 1280 800', page=page); page.wait_for_timeout(1000)

    # ligações externas e a ponte só para a própria app
    antes = len(a.log()); page.evaluate("window.open('https://example.org/x','_blank')"); m = a.wait_log('ligação externa', 8, antes, page)
    check('uma ligação externa vai para o navegador e a app fica onde está', m and len(ctx.pages) == 1)
    page.evaluate("location.href='https://example.com/'"); page.wait_for_timeout(2500)
    check('a janela não sai da app para outro site', page.url.startswith(BASE), page.url[:60])
    page.evaluate("var f=document.createElement('iframe');f.id='x';f.src='index.html?quadro';document.body.appendChild(f)"); page.wait_for_timeout(2500)
    t = page.evaluate("typeof document.getElementById('x').contentWindow.FramePlayNative")
    antes = len(a.log()); page.evaluate("document.getElementById('x').contentWindow.eval(\"window.chrome.webview&&window.chrome.webview.postMessage({h:'gfmac',b:{cmd:'fullscreen'}})\")"); page.wait_for_timeout(1500)
    check('um iframe não recebe a ponte nem consegue mandar comandos', t == 'undefined' and 'ecrã inteiro True' not in a.log()[antes:], t)
    page.evaluate("document.getElementById('x').remove()")
    st_reduz = page.evaluate("(function(){return {v:matchMedia('(prefers-reduced-motion: reduce)').matches,s:!!(navigator.connection&&navigator.connection.saveData)}})()")
    medida('neste runner: reduzir animações / poupar dados', st_reduz)

    # uma só instância
    b = subprocess.Popen([EXE, '--test-data', os.path.join(TMP, 'ui')]);
    try: b.wait(15); saiu = True
    except subprocess.TimeoutExpired: saiu = False; b.kill()
    check('uma só instância: a segunda sai e a primeira fica', saiu and a.vivo())

    # minimizada
    page.evaluate('window.__marca=7')
    antes = len(a.log()); a.cmd('minimize', page=page); m = a.wait_log(r'minimizada: página suspensa=(\w+)', 10, antes); time.sleep(20)
    mem, por = a.memoria(); medida('memória minimizada, 20 s depois (MB privados)', mem); medida('  por processo (minimizada)', por)
    check('minimizada: a página é suspensa', m and m.group(1) == 'True', m and m.group(0))
    a.cmd('restore'); time.sleep(3)
    try: page.evaluate('1'); ligado = True
    except Exception as e:
        ligado = False; medida('ligação da prova à página caiu ao restaurar', str(e)[:120])
        antigos = [p.name() for p in a.procs()]; medida('  processos da app nesse momento', {n: antigos.count(n) for n in antigos})
        ctx, page = a.connect(pw)
    check('volta a responder depois de restaurar, com a mesma página (sem recarregar)', a.vivo() and page.evaluate('window.__marca===7 && 1+1') == 2, (ligado, page.url[:60]))
    cache = os.path.join(a.dir, 'WebView2')
    medida('pasta do WebView2 depois de navegar tudo (MB)', round(sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(cache) for f in fs if os.path.exists(os.path.join(d, f))) / 2**20))
    medida('  dos quais cache de rede (MB; teto 200)', round(sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(cache) if os.sep + 'Cache' in d and 'Code Cache' not in d for f in fs) / 2**20))
    check('sem erros de JavaScript nas páginas', not erros, erros[:3])
    check('a app continua aberta depois de tudo', a.vivo())
    shutil.copy(os.path.join(a.dir, 'app.log'), os.path.join(OUT, 'app-interface.log'))
    a.fechar()

# ---------- rato a sério: a faixa do topo (botões do Windows, arrastar, redimensionar) ----------
class Janela:
    def __init__(self):
        try: ctypes.windll.shcore.SetProcessDpiAwareness(2)
        except Exception: pass
        self.u = ctypes.windll.user32; self.h = self.u.FindWindowW(None, 'FramePlay')
    def rect(self):
        r = ctypes.wintypes.RECT(); self.u.GetWindowRect(self.h, ctypes.byref(r)); return (r.left, r.top, r.right - r.left, r.bottom - r.top)
    def cliente(self):
        r = ctypes.wintypes.RECT(); p = ctypes.wintypes.POINT(); self.u.GetClientRect(self.h, ctypes.byref(r)); self.u.ClientToScreen(self.h, ctypes.byref(p)); return (p.x, p.y, r.right, r.bottom)
    def mover(self, x, y):
        self.u.SetCursorPos(x, y); self.u.mouse_event(1, 1, 0, 0, 0); self.u.mouse_event(1, -1, 0, 0, 0); time.sleep(0.15)
    def clicar(self, x, y, vezes=1):
        self.u.SetForegroundWindow(self.h); self.mover(x, y)
        for _ in range(vezes): self.u.mouse_event(2, 0, 0, 0, 0); self.u.mouse_event(4, 0, 0, 0, 0); time.sleep(0.08)
        time.sleep(1.2)
    def arrastar(self, x, y, dx, dy):
        self.u.SetForegroundWindow(self.h); self.mover(x, y); self.u.mouse_event(2, 0, 0, 0, 0)
        for i in range(1, 11): self.mover(x + dx * i // 10, y + dy * i // 10)
        self.u.mouse_event(4, 0, 0, 0, 0); time.sleep(1.2)
    def botao(self, i):   # 0 minimizar, 1 maximizar, 2 fechar
        x, y, w, _ = self.cliente(); return (x + w - 46 * (3 - i) + 23, y + 16)

def prova_faixa(a, page):
    j = Janela()   # cabe no ecrã do runner (o ARM64 tem 1024x768): um botão fora do ecrã não se pode clicar
    a.cmd('resize %d %d' % (min(1280, j.u.GetSystemMetrics(0) - 100), min(700, j.u.GetSystemMetrics(1) - 160)), page=page); page.wait_for_timeout(1000)
    x, y, w, h = j.cliente(); r0 = j.rect()
    check('sem barra de título: a página começa no topo da janela', y == r0[1], (r0, (x, y, w, h)))
    ecra('22-faixa')
    j.arrastar(x + 200, y + 20, 80, 60); r1 = j.rect()
    check('arrastar o cabeçalho da página move a janela', abs(r1[0] - r0[0] - 80) <= 6 and abs(r1[1] - r0[1] - 60) <= 6 and r1[2:] == r0[2:], (r0, r1))
    j.arrastar(r1[0] + r1[2] // 2, r1[1] + 2, 0, -40); r2 = j.rect()
    check('a borda de cima redimensiona', abs(r2[3] - r1[3] - 40) <= 6 and abs(r1[1] - r2[1] - 40) <= 6, (r1, r2))
    j.mover(*j.botao(1)); page.wait_for_timeout(2500); ecra('23-encaixes-do-windows-11'); j.mover(r2[0] + 400, r2[1] + 400); page.wait_for_timeout(800)
    j.clicar(*j.botao(1)); z = bool(j.u.IsZoomed(j.h)); ecra('24-maximizada'); topo = j.cliente()[1]
    check('botão maximizar (e a página não fica cortada em cima)', z and topo >= 0, (z, topo))
    j.clicar(*j.botao(1)); r3 = j.rect()
    check('botão restaurar volta ao mesmo tamanho', not j.u.IsZoomed(j.h) and r3 == r2, (r2, r3))
    x, y, w, h = j.cliente(); j.clicar(x + 200, y + 20, 2); z = bool(j.u.IsZoomed(j.h)); x, y, w, h = j.cliente(); j.clicar(x + 200, y + 20, 2)
    check('duplo clique no cabeçalho maximiza e restaura', z and not j.u.IsZoomed(j.h) and j.rect() == r2, (z, j.rect()))
    j.clicar(*j.botao(0)); mini = bool(j.u.IsIconic(j.h)); a.cmd('restore'); page.wait_for_timeout(2500)
    check('botão minimizar, e volta com o mesmo tamanho', mini and j.rect() == r2, (mini, r2, j.rect()))

SOBREPOSTOS = """(()=>{var m=[];for(var x=innerWidth-136;x<innerWidth;x+=6)for(var y=3;y<32;y+=6){var e=document.elementFromPoint(x,y),c=e&&e.closest('button,a,input,select,[role=button]');
if(c){var d=String(c.getAttribute('data-fp')||c.className||c.tagName);if(m.indexOf(d)<0)m.push(d)}}return m})()"""

def prova_trailers(page):
    """a página Trailers com trailers: fichas e leitor do YouTube de imitação (os de tools/ui-propria-test/trailers.py)"""
    import trailers
    def cine(r):
        m = re.match(r'.*/meta/(\w+)/(tt\d+)\.json', r.request.url)
        if not m: return r.fallback()
        t, i = m.groups(); d = mocks.meta(t, 'tt0816692' if t == 'movie' else 'tt0944947')
        d.update(id=i, imdb_id=i, videos=[], genres=['Drama'], trailerStreams=[{'title': 'Trailer', 'ytId': 'yt_' + i}])
        r.fulfill(status=200, headers=mocks.CORS, content_type='application/json', body=json.dumps({'meta': d}))
    pat = [(mocks.CINEMETA + '/**', cine),
           ('https://www.youtube.com/iframe_api', lambda r: r.fulfill(status=200, content_type='application/javascript', body=trailers.STUB)),
           ('https://www.youtube-nocookie.com/**', lambda r: r.fulfill(status=200, content_type='text/html', body="<meta charset=utf-8><body style='margin:0;background:#123;color:#fff;font:600 20px sans-serif'>LEITOR DE IMITAÇÃO"))]
    for u, f in pat: page.route(u, f)
    page.evaluate("location.hash='#/trailers'"); page.reload(); page.wait_for_timeout(9000)
    n = page.locator('.fp-trl').count(); foto(page, '11-trailers'); ecra('11-ecra-trailers')
    check('Trailers: a página mostra trailers (dados e YouTube de imitação)', n == 1 and page.locator('iframe.fp-trl-frame').count() == 1, (n, page.locator('iframe').count()))
    check('Trailers: nada clicável por baixo dos botões do Windows', not page.evaluate(SOBREPOSTOS), page.evaluate(SOBREPOSTOS))
    for u, f in pat: page.unroute(u, f)

def prova_escalas(pw):
    for esc in (1.25, 1.5):
        a = App('escala%d' % int(esc * 100), extra=['--test-scale', str(esc)]); ctx, page = a.connect(pw)
        mocks.install(ctx, mocks.State())
        ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
        page.goto(UI + '#/'); page.wait_for_timeout(6000)
        d = page.evaluate('[devicePixelRatio, innerWidth, document.documentElement.scrollWidth]')
        check('conteúdo a %d %% sem barra horizontal' % int(esc * 100), abs(d[0] - esc) < 0.05 and d[2] <= d[1] + 1, d)
        foto(page, '16-escala-%d' % int(esc * 100))
        if esc == 1.5:
            j = Janela(); j.clicar(*j.botao(2)); time.sleep(2)
            check('botão fechar fecha a app', not a.vivo())
        a.fechar()

def prova_sem_internet():
    a = App('sem-net', url='http://127.0.0.1:1/ui/index.html', cdp=None)
    m = a.wait_log('a página não abriu', 30); time.sleep(1.5)
    check('sem internet: ecrã próprio com «Tentar de novo»', m and a.vivo()); ecra('17-ecra-sem-internet'); a.fechar()

def estado(a, page):
    antes = len(a.log()); a.cmd('p-state', page=page)
    m = a.wait_log(r'estado (t=.*)', 10, antes, page)
    if not m: return {}
    return {k: v for k, v in re.findall(r'(\w+)=([^=]*?)(?= \w+=|$)', m.group(1).strip())}

def num(d, k):
    try: return int(float(d.get(k, '0').split()[0]))
    except (ValueError, IndexError): return 0

def tocar(page, url, mid, nome, desc, sub_bases=True):
    page.wait_for_timeout(4200)   # a ponte e o player.js ignoram pedidos repetidos
    return page.evaluate("""([u,id,n,d])=>FP.player.play({id:id,type:'movie',name:n}, id, {url:u,name:'Torrentio\\n[RD+] '+d,description:n+' '+d,behaviorHints:{filename:'prova.mkv',videoSize:1000000}})""", [url, mid, nome, desc])

def transferencia():
    r = subprocess.run(['powershell', '-NoProfile', '-Command', '[Console]::OutputEncoding=[Text.Encoding]::UTF8; Get-Clipboard -Raw'], capture_output=True, text=True, encoding='utf-8')
    return r.stdout.replace('\r', '').strip()

def camada(ctx, page):
    for p in ctx.pages:
        try:
            if p.evaluate("!!document.getElementById('seekrow')"): return p
        except Exception: pass
    page.wait_for_timeout(500)

def prova_comandos(a, ctx, page):
    ui = camada(ctx, page)
    check('a camada dos comandos está no leitor', ui is not None, [p.url[:30] for p in ctx.pages])
    if not ui: return
    def mostra(nome, *cmds):
        a.cmd('p-ui show', *cmds, page=page); page.wait_for_timeout(1300); ecra(nome)
    mostra('30-comandos')
    foto(ui, '30b-camada')
    medida('camada: tamanho e k', ui.evaluate("[innerWidth, innerHeight, devicePixelRatio, document.body.style.getPropertyValue('--k'), document.body.style.getPropertyValue('--b')]"))
    mostra('31-menu-legendas', 'p-ui subs'); ui.keyboard.press('Escape')
    mostra('32-menu-audio', 'p-ui audio'); ui.keyboard.press('Escape')
    mostra('33-painel-sync', 'p-ui sync'); ui.keyboard.press('Escape')
    a.cmd('p-pause', page=page); mostra('34-em-pausa'); a.cmd('p-pause', page=page)
    ui.mouse.move(5, 300); page.wait_for_timeout(5500); x = estado(a, page); ecra('35-sem-comandos')
    check('os comandos somem sozinhos', x.get('comandos') == 'escondidos', x.get('comandos'))
    page.wait_for_timeout(8000); mem, por = a.memoria(); medida('memória a tocar 720p sem comandos, 8 s depois (MB privados)', mem); medida('  por processo', por)
    check('com os comandos escondidos a camada não tem temporizadores nem animações', ui.evaluate("document.getAnimations().filter(a=>a.playState==='running').length") == 0)
    ui.mouse.move(400, 300); page.wait_for_timeout(600)
    check('mexer o rato mostra-os', estado(a, page).get('comandos') == 'visiveis')
    ui.keyboard.press('ArrowUp'); ui.keyboard.press(']'); page.wait_for_timeout(800); ecra('36-volume-velocidade'); x = estado(a, page)
    check('teclado: volume e velocidade', x.get('volume') == '105' and x.get('rate') == '1.25', (x.get('volume'), x.get('rate')))
    ui.keyboard.press('ArrowDown'); ui.keyboard.press('\\')
    ui.keyboard.press('Space'); page.wait_for_timeout(1000); x = estado(a, page); ui.keyboard.press('Space'); page.wait_for_timeout(500)
    check('teclado: espaço pausa', x.get('tocar') == 'False', x.get('tocar'))
    t0 = num(estado(a, page), 't'); ui.click('#ff'); ui.click('#ff'); ui.click('#ff'); page.wait_for_timeout(2500); t1 = num(estado(a, page), 't')
    check('três toques em +10 s somam um só salto (o seek rápido cai na chave anterior)', t1 - t0 >= 9000, (t0, t1))
    r = ui.evaluate("(function(){var r=document.getElementById('seek').getBoundingClientRect();return [r.left,r.width,r.top+r.height/2]})()")
    ui.mouse.click(r[0] + r[1] * 0.5, r[2]); page.wait_for_timeout(3500); x = estado(a, page)
    check('clicar a meio da barra vai para o meio', abs(num(x, 't') - num(x, 'len') / 2) < num(x, 'len') * 0.06, (x.get('t'), x.get('len')))
    a.cmd('p-seek 3000', 'p-resize 800 500', page=page); page.wait_for_timeout(1500); mostra('37-janela-pequena'); a.cmd('p-resize 1280 800', page=page); page.wait_for_timeout(1000)
    mem, por = a.memoria(); medida('memória a tocar com os comandos (MB privados)', mem); medida('  por processo', por)
    medida('CPU a tocar 720p com os comandos à vista (%)', (a.cmd('p-ui show', page=page), a.cpu(4, page))[1])
    ui.mouse.move(5, 300); page.wait_for_timeout(5000); medida('CPU a tocar 720p sem comandos (%)', a.cpu(4, page))
    ui.mouse.move(400, 300)

def prova_como_mac(a, ctx, page):
    """o mesmo ecrã das capturas do Mac (mac-app-teste.yml): vídeo liso, as mesmas falas, o mesmo título e a mesma janela de 1024x680"""
    import imageio_ffmpeg
    subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), '-hide_banner', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'color=c=black:size=640x480:rate=25:duration=400', '-f', 'lavfi', '-i', 'sine=duration=400',
                    '-c:v', 'libx264', '-preset', 'ultrafast', '-g', '25', '-pix_fmt', 'yuv420p', '-c:a', 'ac3', os.path.join(MEDIA, 'preto.mkv')], check=True)
    falas = ['Não sei o que você quer, mas eu estou aqui.', 'Isso é tudo, então vai embora também.', 'Obrigado, tá bem, já até muito bem.', 'Ele disse: nós temos uma casa. Sim, tudo aqui foi bem.',
             'Eu não vou com você, porque ela tem uma festa.', 'O que é isso? Você viu o meu carro?', 'Não é bem assim, mas também não é tão mau.', 'Então vamos embora, que já é tarde.']
    ts = lambda ms: '%02d:%02d:%02d,%03d' % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)
    open(os.path.join(MEDIA, 'falas.srt'), 'w', encoding='utf-8').write('\n'.join('%d\n%s --> %s\nFala número %d (linha de cima)\n%s\n' % (i + 1, ts(2000 + i * 3500), ts(5000 + i * 3500), i + 1, falas[i % 8]) for i in range(90)))
    page.wait_for_timeout(4200)
    page.evaluate("([u])=>FP.player.play({id:'tt9999999',type:'series',name:'Filme de teste'}, 'tt9999999:1:3', {url:u,name:'Prova 720p',description:'prova',behaviorHints:{filename:'prova.mkv',videoSize:1000000}})", [BASE + '/media/preto.mkv'])
    page.wait_for_timeout(5000)
    ui = camada(ctx, page)
    if not ui: check('captura como a do Mac', False, 'sem camada'); return
    a.cmd('p-resize 1040 688', 'p-slave ' + BASE + '/media/falas.srt', page=page); page.wait_for_timeout(1500)
    for nome, ms, extra in (('mac-11-controles', 73000, []), ('mac-04-painel-sync', 45000, ['p-ui sync']), ('mac-12-janela-pequena', 116000, ['p-resize 834 466']), ('mac-13-tela-cheia', 133000, ['p-fs'])):
        a.cmd('p-seek %d' % ms, page=page); page.wait_for_timeout(2500); a.cmd('p-ui show', *extra, page=page); page.wait_for_timeout(1500); ecra(nome)
        if nome == 'mac-04-painel-sync': ui.keyboard.press('Escape')
        if nome == 'mac-12-janela-pequena': a.cmd('p-resize 1040 688', page=page)
    a.cmd('p-close', page=page); page.wait_for_timeout(2000)

def prova_regras(a, ctx, page):
    """o que o leitor faz para além de tocar: saltar a abertura, próximo episódio, nomes das faixas, link morto e «Reportar um problema»"""
    import imageio_ffmpeg, base64
    meta = os.path.join(TMP, 'capitulos.txt')
    open(meta, 'w', encoding='utf-8').write(';FFMETADATA1\n' + ''.join('[CHAPTER]\nTIMEBASE=1/1000\nSTART=%d\nEND=%d\ntitle=%s\n' % c for c in ((0, 5000, 'Start'), (5000, 40000, 'Intro'), (40000, 270000, 'Part 1'), (270000, 300000, 'Credits'))))
    serie = os.path.join(MEDIA, 'Serie.S01E01.720p.mkv')
    subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), '-hide_banner', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'testsrc2=size=1280x720:rate=12:duration=300', '-f', 'lavfi', '-i', 'sine=duration=300', '-f', 'lavfi', '-i', 'sine=f=600:duration=300',
                    '-i', meta, '-map', '0', '-map', '1', '-map', '2', '-map_metadata', '3', '-map_chapters', '3', '-metadata:s:a:0', 'language=por', '-metadata:s:a:1', 'language=eng', '-c:v', 'libx264', '-preset', 'ultrafast', '-g', '12', '-pix_fmt', 'yuv420p', '-c:a', 'ac3', serie], check=True)
    shutil.copy(serie, os.path.join(MEDIA, 'Serie.S01E02.720p.mkv'))
    def grava(nome, o): json.dump(o, open(os.path.join(MEDIA, nome), 'w'))
    def fonte(f): return {'name': 'Prova 720p', 'title': f, 'url': BASE + '/media/' + f, 'behaviorHints': {'filename': f, 'videoSize': os.path.getsize(serie)}}
    grava('tt5000000.json', {'meta': {'videos': [{'id': 'tt5000000:1:1', 'season': 1, 'episode': 1}, {'id': 'tt5000000:1:2', 'season': 1, 'episode': 2, 'name': 'O segundo'}]}})
    grava('tt5000000%3A1%3A2.json', {'streams': [fonte('Serie.S01E02.720p.mkv')]})
    grava('tt5000001.json', {'streams': [fonte('Serie.S01E01.720p.mkv')]})
    def pedir(url, tipo, mid, titulo, ficheiro, start=0):
        extra = {'bases': [{'n': 'Prova', 'b': BASE + '/media/addon'}], 'metaBase': BASE + '/media/meta0', 'title': titulo, 'srcAddon': 'Prova', 'srcName': 'Prova 720p', 'srcFile': ficheiro, 'srcSize': os.path.getsize(serie)}
        o = {'url': url, 'type': tipo, 'id': mid, 'start': start, 'subs': '[]', 'extra': json.dumps(extra)}
        a.cmd('play ' + base64.b64encode(json.dumps(o).encode()).decode(), page=page); page.wait_for_timeout(6000)
        return camada(ctx, page)
    antes = len(a.log())
    ui = pedir(BASE + '/media/Serie.S01E01.720p.mkv', 'series', 'tt5000000:1:1', 'Série de prova · T1 E1', 'Serie.S01E01.720p.mkv')
    if not ui: check('regras: o leitor abre pelo pedido da ponte', False, a.log()[antes:][-300:]); return
    a.cmd('p-seek 8000', 'p-ui show', page=page); page.wait_for_timeout(6000)
    botao = ui.evaluate("(function(){var b=document.getElementById('skip');return b.hidden?'':b.textContent})()"); ecra('40-saltar-abertura')
    check('capítulo «Intro»: aparece «Saltar abertura»', 'Saltar abertura' in botao, botao)
    a.cmd('p-skip', page=page); page.wait_for_timeout(3000); x = estado(a, page)
    check('saltar leva ao fim da abertura', num(x, 't') >= 39000, x.get('t'))
    a.cmd('p-ui audio', page=page); page.wait_for_timeout(800); nomes = ui.evaluate("Array.from(document.querySelectorAll('.menu button')).map(b=>b.textContent)"); ecra('41-menu-audio-nomes'); ui.keyboard.press('Escape')
    check('página do áudio: as línguas pelo nome, sem «Track»', any(n.startswith('Português') for n in nomes) and any(n.startswith('Inglês') for n in nomes) and not any('Track' in n for n in nomes), nomes)
    a.cmd('p-seek 160000', page=page); m = a.wait_log(r'próximo episódio: T1E2 fontes=(\d+) igual=(\w+)', 20, antes, page)
    check('a meio do episódio acha o seguinte e a fonte igual', m and m.group(2) == 'sim', m and m.group(0))
    meio = len(a.log()); a.cmd('p-seek 272000', 'p-ui show', page=page); page.wait_for_timeout(3000)
    cartao = ui.evaluate("(function(){var c=document.getElementById('card-next');return c.hidden?'':c.textContent})()"); ecra('42-proximo-episodio')
    check('nos créditos (capítulo): cápsula «A seguir»', 'A seguir' in cartao and 'T1 E2' in cartao and 'O segundo' in cartao, cartao)
    m = a.wait_log('leitor: comandos à vista', 25, meio, page); page.wait_for_timeout(5000); x = estado(a, page)
    check('a contagem acaba e abre o episódio seguinte', m and 0 < num(x, 't') < 30000 and num(x, 'len') > 290000, (x.get('t'), x.get('len')))
    a.cmd('p-report', page=page); page.wait_for_timeout(4000); r = ''.join(REPORTES)
    check('«Reportar um problema» envia sem endereços', 'PEDIDO PELO UTILIZADOR' in r and '127.0.0.1' not in r and 'http' not in r and '/media/' not in r, r[:250])
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    antes = len(a.log()); pedir(BASE + '/media/nao-existe.mkv', 'movie', 'tt5000001', 'Link morto', 'Filme.morto.720p.mkv')
    m = a.wait_log('fonte de reserva: troca', 60, antes, page); page.wait_for_timeout(9000); x = estado(a, page); ecra('43-fonte-trocada')
    check('link morto: passa à fonte de reserva e toca', m and num(x, 't') > 1000, (bool(m), x.get('t'), a.log()[antes:][-200:]))
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    # o filme que não chega a abrir: aviso aos 15 s, troca sozinho aos 25 s pela outra da mesma resolução
    antes = len(a.log()); ui = pedir(BASE + '/media/lento90-Serie.S01E02.720p.mkv', 'movie', 'tt5000001', 'Lento', 'Filme.lento.720p.mkv')
    m = a.wait_log('não abriu ao fim de 15 s trocou=nao', 30, antes, page); page.wait_for_timeout(700); ecra('43b-nao-abre')
    t = ui.evaluate("(function(){var c=document.getElementById('card-slow');return c.hidden?'':c.textContent})()") if ui else ''
    check('filme que não abre: aviso aos 15 s com «Trocar para outra fonte 720p»', m and 'Trocar para outra fonte 720p' in t, (bool(m), t, a.log()[antes:][-200:]))
    m = a.wait_log('trocou=sim \\(sozinha, mesma resolucao 720p', 25, antes, page); page.wait_for_timeout(9000); x = estado(a, page); ecra('43c-nao-abre-trocou')
    check('filme que não abre: troca sozinho aos 25 s e toca', m and num(x, 't') > 1000, (bool(m), x.get('t'), a.log()[antes:][-200:]))
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    antes = len(a.log()); ui = pedir(BASE + '/media/lento17-Serie.S01E02.720p.mkv', 'movie', 'tt5000001', 'Lento', 'Filme.lento.720p.mkv')
    m = a.wait_log('FONTE_LENTA abriu ao fim de', 40, antes, page); page.wait_for_timeout(12000); x = estado(a, page)
    check('abre logo a seguir ao aviso: o aviso sai e não troca', m and 'trocou=sim' not in a.log()[antes:] and num(x, 't') > 1000 and ui.evaluate("document.getElementById('card-slow').hidden"), (bool(m), x.get('t'), a.log()[antes:][-200:]))
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    # o serviço dá um vídeo de aviso de 8 s em vez do filme
    subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), '-hide_banner', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'testsrc2=size=1280x720:rate=12:duration=8', '-f', 'lavfi', '-i', 'sine=duration=8', '-c:v', 'libx264', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p', '-c:a', 'ac3', os.path.join(MEDIA, 'Aviso.720p.mkv')], check=True)
    grava('tt5000002.json', {'meta': {'runtime': '115 min'}, 'streams': [fonte('Serie.S01E01.720p.mkv')]})
    antes = len(a.log()); pedir(BASE + '/media/Aviso.720p.mkv', 'movie', 'tt5000002', 'Aviso', 'Aviso.720p.mkv')
    m = a.wait_log('fonte de reserva: troca', 40, antes, page); page.wait_for_timeout(9000); x = estado(a, page); ecra('44-aviso-trocado')
    check('vídeo de aviso: passa à fonte seguinte e toca', m and 'fonte de aviso' in a.log()[antes:] and num(x, 'len') > 290000, (bool(m), x.get('len'), a.log()[antes:][-300:]))
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)

def prova_leitor(pw):
    subprocess.run([sys.executable, os.path.join(RAIZ, 'tools', 'windows', 'amostras.py'), MEDIA], check=True, timeout=900)
    V = None; codigos = []
    for u in ('https://download.blender.org/durian/movies/Sintel.2010.720p.mkv', 'https://download.blender.org/peach/bigbuckbunny_movies/BigBuckBunny_320x180.mp4'):
        r = subprocess.run(['curl.exe', '-s', '-L', '-o', 'NUL', '-w', '%{http_code}', '-r', '0-100', '-m', '30', u], capture_output=True, text=True)
        codigos.append(r.stdout)
        if r.stdout in ('200', '206'): V = u; break
    medida('vídeo público do mac.yml', '%s %s' % ('disponível' if V else 'INDISPONÍVEL neste runner; usado um vídeo gerado, servido por HTTP local', codigos))
    if not V:
        import imageio_ffmpeg
        subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), '-hide_banner', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', 'testsrc2=size=1280x720:rate=12:duration=1500', '-f', 'lavfi', '-i', 'sine=duration=1500',
                        '-c:v', 'libx264', '-preset', 'ultrafast', '-pix_fmt', 'yuv420p', '-c:a', 'ac3', os.path.join(MEDIA, 'longo.mkv')], check=True)
        V = BASE + '/media/longo.mkv'
    st = mocks.State(); a = App('leitor', extra=('--test-report', BASE + '/report')); ctx, page = a.connect(pw)
    mocks.install(ctx, st)
    ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
    # recarregar (só mudar o # não corre os guiões de entrada e de perfil), para o progresso ir para a conta de imitação
    page.goto(UI + '#/'); page.reload(); page.wait_for_timeout(6000)
    a.cmd('resize 1280 800', page=page)

    # 1) filme público por HTTP: tocar, pausar, avançar, gravar na conta, fechar, continuar do ponto
    mid = 'tt1727587'
    check('a ponte aceita a fonte (FP.player.play)', tocar(page, V, mid, 'Sintel', '720p') is True)
    m = a.wait_log('leitor: legendas', 20, 0, page); page.wait_for_timeout(8000)
    e1 = estado(a, page); ecra('18-leitor-sintel'); a.cmd('p-shot ' + os.path.join(OUT, '18b-quadro-sintel.png'), page=page)
    check('toca o vídeo público por HTTP', a.vivo() and num(e1, 't') > 2000 and num(e1, 'descodificados') > 20, e1)
    prova_comandos(a, ctx, page)
    a.cmd('p-pause', page=page); page.wait_for_timeout(1500); p1 = estado(a, page); page.wait_for_timeout(2000); p2 = estado(a, page)
    check('pausa', p1.get('tocar') == 'False' and abs(num(p2, 't') - num(p1, 't')) < 300, (p1.get('t'), p2.get('t')))
    a.cmd('p-pause', page=page); a.cmd('p-seek 300000', page=page); page.wait_for_timeout(7000); s1 = estado(a, page)
    check('avançar para os 5 minutos', num(s1, 't') >= 295000, s1.get('t'))
    antes = len(a.log()); a.cmd('p-fs', page=page); page.wait_for_timeout(2500); ecra('19-leitor-ecra-inteiro'); a.cmd('p-fs', page=page)
    plays = [n for n, _ in getattr(st, 'play_calls', [])]
    check('«em uso»: a conta fica a saber que este PC está a ver (Real-Debrid)', 'playingStart' in plays, plays)
    antes = len(a.log()); a.cmd('p-close', page=page); m = a.wait_log(r'progresso entregue: (\d+) s de (\d+)', 20, antes, page); page.wait_for_timeout(3000)
    put = [p for p in st.puts if p.get('_id') == mid]
    off = put[-1]['state'].get('timeOffset', 0) if put else 0
    check('fechar grava o ponto na conta pelas regras da web (datastorePut)', m and 295000 <= off < 420000, (m and m.group(0), off))
    plays = [n for n, _ in getattr(st, 'play_calls', [])]
    check('«em uso»: ao fechar o leitor liberta', 'playingStop' in plays, plays)
    foto(page, '20-continuar-a-ver')
    tocar(page, V, mid, 'Sintel', '720p'); page.wait_for_timeout(9000); r1 = estado(a, page)
    check('continua do ponto guardado', off > 0 and abs(num(r1, 't') - off) < 45000 and num(r1, 't') >= off - 5000, (r1.get('t'), off))
    a.cmd('p-close', page=page); page.wait_for_timeout(2000)

    # 2) 4K HEVC 10 bits HDR10 + AC3, E-AC3, DTS, TrueHD + SRT e ASS
    antes = len(a.log()); tocar(page, BASE + '/media/hdr4k.mkv', 'tt0000001', 'Prova 4K', '2160p HDR'); page.wait_for_timeout(7000)
    e = estado(a, page)
    check('4K HEVC 10 bits: abre e descodifica', 'hevc' in e.get('video', '').lower() and num(e, 'descodificados') > 0 and num(e, 'mostrados') > 0, e)
    medida('4K HEVC10 no runner (sem gráfica: por software): quadros mostrados/perdidos', (e.get('mostrados'), e.get('perdidos')))
    ecra('21-leitor-4k-hdr'); a.cmd('p-shot ' + os.path.join(OUT, '21b-quadro-4k.png'), page=page)
    page.wait_for_timeout(1000)
    mem, por = a.memoria(); medida('memória a tocar 4K (MB privados)', mem); medida('  por processo (a tocar 4K)', por)
    medida('CPU a tocar 4K por software (% da máquina, 4 núcleos)', a.cpu(4, page))
    codecs = []
    for i, nome in enumerate(('AC3', 'E-AC3', 'DTS', 'TrueHD')):
        a.cmd('p-audio %d' % i, page=page); a.cmd('p-seek 1000', page=page); page.wait_for_timeout(2500); x = estado(a, page); codecs.append((nome, x.get('faixaAudio'), x.get('som'), x.get('buffersSom')))
    check('escolher entre as 4 faixas de áudio (AC3, E-AC3, DTS, TrueHD)', len({c[1] for c in codecs}) == 4, codecs)
    medida('áudio por faixa (nome, id, blocos descodificados, buffers tocados)', codecs)
    medida('  codecs de áudio vistos no ficheiro', e.get('audio'))
    subs = []
    for i in (0, 1):
        a.cmd('p-sub %d' % i, 'p-seek 3000', page=page); page.wait_for_timeout(3000); x = estado(a, page); subs.append(x.get('legenda'))
        a.cmd('p-shot ' + os.path.join(OUT, '22-legenda-%s.png' % ('srt' if i == 0 else 'ass')), page=page); page.wait_for_timeout(500); ecra('22b-ecra-legenda-%d' % i)
    check('escolher legendas embutidas (SRT e ASS)', len(set(subs)) == 2 and '-1' not in subs, subs)
    a.cmd('p-slave ' + BASE + '/media/leg.srt', 'p-seek 2000', page=page); page.wait_for_timeout(3500); x = estado(a, page)
    check('carregar uma legenda externa por HTTP (desenhada pela app)', num(x, 'falas') > 0 and x.get('legenda') == '-1', (x.get('falas'), x.get('legenda')))
    a.cmd('p-ui show', page=page); page.wait_for_timeout(1200); ecra('23-leitor-legenda-externa')
    a.cmd('p-close', page=page); page.wait_for_timeout(6000)
    mem, por = a.memoria(); medida('memória depois de sair do filme (MB privados)', mem); medida('  por processo (depois de sair)', por)
    page.wait_for_timeout(20000); mem, por = a.memoria(); medida('memória 26 s depois de sair do filme (MB privados)', mem); medida('  por processo (26 s depois)', por)
    if os.path.exists(os.path.join(MEDIA, 'av1.mkv')):
        tocar(page, BASE + '/media/av1.mkv', 'tt0000002', 'Prova AV1', '1080p'); page.wait_for_timeout(6000); e = estado(a, page)
        check('AV1 10 bits: descodifica', num(e, 'descodificados') > 0 and num(e, 'mostrados') > 0, e)
        a.cmd('p-close', page=page); page.wait_for_timeout(2000)
    else: medida('AV1', 'não provado (o ffmpeg do CI não tem codificador AV1)')
    check('a app continua aberta depois do leitor', a.vivo())
    a.cmd('diag', page=page); page.wait_for_timeout(1500); t = transferencia()
    check('informações do PC: dizem o último vídeo e a descodificação, sem título', 'Último vídeo: av01 1920x1080; descodificação por hardware: não' in t and 'Sintel' not in t, t[-200:])
    prova_como_mac(a, ctx, page)
    prova_regras(a, ctx, page)
    log = a.log()
    check('os registos não têm endereços de vídeo', 'blender.org' not in log and '/media/' not in log and 'http://' not in log and 'https://' not in log)
    shutil.copy(os.path.join(a.dir, 'app.log'), os.path.join(OUT, 'app-leitor.log'))
    a.fechar()

def motor_estado(a, page):
    antes = len(a.log()); a.cmd('p-motor', page=page); m = a.wait_log(r'estado atraso=(-?\d+) emUso=(\S+) doMotor=(\d+) motor=(\w+) abertura=(\S+)', 8, antes, page)
    return dict(zip(('atraso', 'uso', 'n', 'motor', 'abertura'), m.groups())) if m else {}
def javas(): return [p for p in psutil.process_iter(['name', 'exe']) if p.info['name'] == 'java.exe' and 'FramePlay' in (p.info['exe'] or '')]

def prova_motor(pw):
    """o motor de legendas dentro da app instalada: voz sintética do Windows, addon de imitação"""
    import imageio_ffmpeg
    def falar(t, w):
        subprocess.run(['powershell', '-NoProfile', '-Command', "Add-Type -AssemblyName System.Speech; $s=New-Object System.Speech.Synthesis.SpeechSynthesizer; $f=New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(16000,"
                        "[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono); $s.SetOutputToWaveFile('%s',$f); $s.Speak('%s'); $s.Dispose()" % (w, t)], check=True)
    motor_media.preparar(MEDIA, imageio_ffmpeg.get_ffmpeg_exe(), falar)
    LEGENDAS.update({'tt0000011': [('atrasada.srt', 'por')], 'tt0000012': [('outro.srt', 'por'), ('certa.srt', 'por'), ('outro2.srt', 'pob')]})
    st = mocks.State(); a = App('motor', extra=['--test-subs', BASE + '/addon']); ctx, page = a.connect(pw); mocks.install(ctx, st)
    ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
    page.goto(UI + '#/'); page.wait_for_timeout(5000)
    V = BASE + '/media/voz.mkv?chave=SEGREDO'
    t0 = time.time(); tocar(page, V, 'tt0000011', 'Prova voz', '360p')
    check('motor: entrega as legendas do addon', a.wait_log(r'legendas do motor: 1', 60, 0, page))
    m = a.wait_log(r'aplicado: atraso (-?\d+) ms', 150, 0, page); page.wait_for_timeout(1500); e = motor_estado(a, page)
    check('motor: acerta sozinho uma legenda 3 s atrasada', m and abs(int(e.get('atraso', 0)) + 3000) <= 350, (e, round(time.time() - t0)))
    medida('acerto automático, do toque ao acerto (s)', round(time.time() - t0)); medida('motor: as escutas', re.findall(r'motor: ouviu (.*)', a.log())[:6])
    a.cmd('p-ui show', 'p-ui sync', page=page); page.wait_for_timeout(1500); ecra('50-painel-fala')
    page.wait_for_timeout(15000); j = javas(); medida('motor: memória do processo Java depois de acertar (MB privados)', [round(p.memory_full_info().uss / 2**20) for p in j])
    mem, por = a.memoria(); medida('memória a tocar com o motor (MB privados)', (mem, por)); medida('CPU a tocar com o motor parado (%)', a.cpu(8, page))
    check('motor: um só processo auxiliar', len(j) == 1, len(j))
    ui = camada(ctx, page); a.cmd('p-delay 1500', page=page); page.wait_for_timeout(600); antes = len(a.log())
    if ui: ui.get_by_text('Sincronizar pela fala', exact=True).click()
    m = a.wait_log(r'sincronizar pela fala: (Legenda sincronizada.*)', 150, antes, page); e = motor_estado(a, page); ecra('51-painel-fala-certo')
    check('«Sincronizar pela fala»: volta a acertar por cima do ajuste à mão', m and abs(int(e.get('atraso', 0)) + 3000) <= 350, (m and m.group(1), e))
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    check('motor: morre ao fechar o leitor', not javas())
    antes = len(a.log()); tocar(page, V, 'tt0000011', 'Prova voz', '360p'); a.wait_log(r'legendas do motor: 1', 60, antes, page); page.wait_for_timeout(9000); e = motor_estado(a, page)
    check('motor: ao reabrir, o acerto guardado sem voltar a ouvir', abs(int(e.get('atraso', 0)) + 3000) <= 350 and 'motor: ouviu' not in a.log()[antes:], e)
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    antes = len(a.log()); tocar(page, V, 'tt0000012', 'Prova três', '360p'); m = a.wait_log(r'legenda trocada pelo áudio|já estava certa|aplicado: atraso', 150, antes, page); page.wait_for_timeout(1500); e = motor_estado(a, page)
    i = int(e.get('uso', 'x:9').split(':')[1]); f = os.path.join(a.dir, 'motor', 'cache', 'legendas')
    textos = {n: open(os.path.join(f, n), encoding='utf-8').read() for n in os.listdir(f)}; certa = open(os.path.join(MEDIA, 'certa.srt'), encoding='utf-8').read()
    a.cmd('p-ui show', 'p-ui subs', page=page); page.wait_for_timeout(1200); ecra('52-menu-legendas-motor')
    check('motor: entre três legendas fica com a certa', m and textos.get('2.srt') == certa and e.get('uso', '').startswith('x:') and abs(int(e['atraso'])) <= 350 and ('trocada' in a.log()[antes:] or i == 1), (e, sorted(textos)))
    # o ficheiro aberto é de outra série: o motor vê-o e a app passa sozinha para o certo
    a.cmd('p-close', page=page); page.wait_for_timeout(2500); import base64
    LEGENDAS['tt0000016'] = [('certa.srt', 'por'), ('certa2.srt', 'por'), ('certa3.srt', 'pob')]
    def fonte(f, mb): return {'name': '[TB+] Prova 360p', 'title': f, 'url': BASE + '/media/' + f + '?chave=SEGREDO', 'behaviorHints': {'filename': f, 'videoSize': mb * 1000000}}
    json.dump({'streams': [fonte('outravideo.mkv', 50), fonte('voz.mkv', 60), fonte('certovideo.mkv', 70)]}, open(os.path.join(MEDIA, 'tt0000016.json'), 'w'))
    extra = {'bases': [{'n': 'Prova', 'b': BASE + '/media/addon'}], 'metaBase': BASE + '/media/meta0', 'title': 'Prova errada', 'srcAddon': 'Prova', 'srcName': '[TB+] Prova 360p', 'srcFile': 'outravideo.mkv', 'srcSize': 50000000}
    antes = len(a.log()); a.cmd('play ' + base64.b64encode(json.dumps({'url': BASE + '/media/outravideo.mkv?chave=SEGREDO', 'type': 'movie', 'id': 'tt0000016', 'start': 0, 'subs': '[]', 'extra': json.dumps(extra)}).encode()).decode(), page=page)
    m = a.wait_log(r'vídeo errado: fonte trocada', 90, antes, page); page.wait_for_timeout(1500); ecra('53-video-errado-trocado')
    check('vídeo errado: escolhe o ficheiro certo', m and re.search(r'sonda 2 .*É O CERTO', a.log()[antes:]) and not re.search(r'sonda 1 .*É O CERTO', a.log()[antes:]), re.findall(r'v[ií]deo errado.*|VIDEO_OUTRO.*', a.log()[antes:]))
    meio = a.log().rfind('fonte trocada'); m = a.wait_log(r'legendas do motor: 3', 60, meio, page); page.wait_for_timeout(6000); e = motor_estado(a, page)
    check('vídeo errado: depois da troca as portuguesas servem', m and 'VIDEO_OUTRO' not in a.log()[meio:] and e.get('uso', '').startswith('x:'), (e, a.log()[meio:][-400:]))
    j = javas(); a.p.kill(); time.sleep(3)
    check('motor: morre se a app cair', j and not javas(), (len(j), len(javas())))
    log = a.log(); check('motor: nenhum endereço no registo', 'SEGREDO' not in log and 'http://' not in log and '/media/' not in log)
    shutil.copy(os.path.join(a.dir, 'app.log'), os.path.join(OUT, 'app-motor.log')); a.fechar()

def prova_textos(pw):
    """o leitor e os avisos na língua da app (a tabela é a mesma do telemóvel e do Mac)"""
    PT = r'Legendas|Fechar|Versão|Língua|Acertar|Reportar|Sincronizar|Ecrã|Atraso|Repor\b|Tamanho|Desativado'
    LEGENDAS.update({'tt0000015': [('certa.srt', 'por')]})
    for l, menu, painel in (('en', 'Match to the sound', 'Subtitle delay: 0.0 s'), ('de', 'Nach dem Ton ausrichten', 'Untertitel-Versatz: 0,0 s')):
        st = mocks.State(); a = App('textos-' + l, extra=['--test-subs', BASE + '/addon', '--test-lang', l]); ctx, page = a.connect(pw); mocks.install(ctx, st)
        ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
        page.goto(UI + '#/'); page.wait_for_timeout(5000)
        tocar(page, BASE + '/media/voz.mkv', 'tt0000015', 'Big Buck Bunny', '360p'); a.wait_log(r'legendas do motor: 1', 60, 0, page); ui = camada(ctx, page)
        a.cmd('p-ui show', 'p-ui subs', page=page); page.wait_for_timeout(1200); ecra('57-%s-menu' % l); t = ui.locator('.menu').inner_text() if ui else ''
        check('textos em %s: menu das legendas' % l, menu in t and not re.search(PT, t), t[:400])
        a.cmd('p-ui show', 'p-ui sync', page=page); page.wait_for_timeout(1200); ecra('58-%s-painel' % l); t = ui.locator('#sync').inner_text() + ui.locator('#opts').inner_text() if ui else ''
        check('textos em %s: painel e comandos' % l, painel in t and not re.search(PT, t), t[:400])
        a.cmd('p-close', page=page); page.wait_for_timeout(2000)
        falta = sorted(set(re.findall(r'TEXTO SEM TRADUÇÃO: (.*)', a.log()))); check('textos em %s: nada por traduzir' % l, not [x for x in falta if not re.match(r'FramePlay|Track', x)], falta); a.fechar()

def prova_traducao(pw):
    """a tradução EN→PT com o Bergamot e o modelo verdadeiros; a pasta de dados tem acentos de propósito (o nome do utilizador do Windows também pode ter)"""
    LEGENDAS.update({'tt0000013': [('en.srt', 'eng'), ('en2.srt', 'eng')], 'tt0000014': [('certa.srt', 'por'), ('en.srt', 'eng')]})
    st = mocks.State(); a = App('João tradução', extra=['--test-subs', BASE + '/addon']); ctx, page = a.connect(pw); mocks.install(ctx, st)
    ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
    page.goto(UI + '#/'); page.reload(); page.wait_for_timeout(4000); page.goto(UI + '#/settings?sec=legendas'); page.wait_for_timeout(5000); c = page.locator('[data-fp=set-traducaoAparelho]').first
    try: c.scroll_into_view_if_needed(timeout=5000); page.wait_for_timeout(500); page.screenshot(path=os.path.join(OUT, '55-definicao-traducao.png')); visivel = c.is_visible() and 'neste PC' in page.locator('.fp-df-det').inner_text()
    except Exception as e: visivel = False; print('definição:', e)
    check('tradução: a definição aparece no Windows', visivel)
    V = BASE + '/media/voz.mkv?chave=SEGREDO'; pasta = os.path.join(a.dir, 'motor', 'cache', 'legendas'); srt = os.path.join(pasta, '901.srt')
    t0 = time.time(); tocar(page, V, 'tt0000013', 'Prova inglesa', '360p')
    m = a.wait_log(r'primeiras (\d+) falas prontas em ([\d.]+) s|fim: (?!nao_precisa)(.*)', 300, 0, page); check('tradução: as primeiras falas chegam ao leitor', m and m.group(1), m and m.group(0)); medida('tradução: do toque às primeiras falas, com o modelo por descarregar (s)', round(time.time() - t0))
    page.wait_for_timeout(1500); j = javas(); medida('tradução: memória dos processos Java a traduzir (MB privados)', [round(p.memory_full_info().uss / 2**20) for p in j]); ecra('53-traducao-a-tocar')
    m = a.wait_log(r'resultado=ok .*?ram_pico_mb=\d+', 400, 0, page); medida('tradução: relatório do motor', m and re.sub(r'.*?modelo=', 'modelo=', m.group(0))); page.wait_for_timeout(2500); e = motor_estado(a, page)
    t = open(srt, encoding='utf-8').read() if os.path.exists(srt) else ''; en = open(os.path.join(MEDIA, 'en.srt'), encoding='utf-8').read()
    check('tradução: completa, com os tempos da inglesa, e ligada sozinha', m and re.findall(r'.* --> .*', t)[:50] == re.findall(r'.* --> .*', en)[:50] and t.count('-->') == en.count('-->') and e.get('uso') == 'x:' + str(int(e.get('n', 0)) - 1), e)
    medida('tradução: exemplos', [(x, y) for x, y in list(dict.fromkeys(zip([b.split('\n', 2)[2] for b in en.strip().split('\n\n')], [b.split('\n', 2)[2] for b in t.strip().split('\n\n')])))[:6]] if t else None)
    check('tradução: no fim o processo dela acaba e a memória volta', len(javas()) == 1, len(javas()))
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    antes = len(a.log()); tocar(page, V, 'tt0000013', 'Prova inglesa', '360p'); m = a.wait_log(r'já estava traduzida|este texto já estava', 60, antes, page); check('tradução: ao reabrir não volta a traduzir', m)
    a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    for l, nome, marca in (('es', 'Espanhol', ' que '), ('fr', 'Francês', ' est '), ('de', 'Alemão', ' ist '), ('it', 'Italiano', ' che ')):   # as outras línguas dos perfis, cada uma com o seu modelo
        page.evaluate("l => { FP.settings.set('subLang', l); var p = FP.profiles.current(); if (p) p.subLang = l; }", l); antes = len(a.log()); t0 = time.time(); tocar(page, V, 'tt0000013', 'Prova inglesa', '360p')
        m = a.wait_log(r'primeiras (\d+) falas prontas|fim: (?!nao_precisa)(.*)', 300, antes, page); seg = round(time.time() - t0); a.wait_log(r'resultado=ok .*?ram_pico_mb=\d+', 300, antes, page); page.wait_for_timeout(2000)
        t = open(srt, encoding='utf-8').read() if os.path.exists(srt) else ''; e = motor_estado(a, page)
        check('tradução para ' + nome.lower() + ': completa e ligada sozinha', m and m.group(1) and t.count('-->') == en.count('-->') and marca in t and e.get('uso') == 'x:' + str(int(e.get('n', 0)) - 1), e)
        medida('tradução para ' + nome.lower() + ' (s até às primeiras falas, exemplos)', (seg, [b.split('\n', 2)[2].replace('\n', ' ') for b in t.strip().split('\n\n')[:3]] if t else None))
        if l == 'es': a.cmd('p-ui show', 'p-ui subs', page=page); page.wait_for_timeout(1200); ecra('56-menu-espanhol')
        a.cmd('p-close', page=page); page.wait_for_timeout(2500)
    page.evaluate("l => { FP.settings.set('subLang', l); var p = FP.profiles.current(); if (p) p.subLang = l; }", 'pt')
    antes = len(a.log()); tocar(page, V, 'tt0000014', 'Prova com portuguesa', '360p'); a.wait_log(r'fim: nao_precisa', 60, antes, page); page.wait_for_timeout(2000)
    a.cmd('p-ui show', 'p-ui subs', page=page); page.wait_for_timeout(1200); ecra('54-menu-traduzir'); ui = camada(ctx, page); antes = len(a.log())
    try: ui.get_by_text('Traduzir do inglês', exact=True).click(timeout=5000); clicou = True
    except Exception as e: clicou = False; print('menu:', e)
    m = a.wait_log(r'pedida pela pessoa', 15, antes, page); m2 = a.wait_log(r'este texto já estava traduzido|falas prontas', 120, antes, page); check('tradução: «Traduzir do inglês» no menu das legendas', clicou and m and m2)
    j = javas(); a.cmd('p-close', page=page); t0 = time.time()
    while javas() and time.time() - t0 < 10: page.wait_for_timeout(250)
    medida('tradução: s até o processo acabar ao fechar', round(time.time() - t0, 1)); check('tradução: fechar o leitor acaba com tudo', j and not javas(), len(javas()))
    log = a.log(); check('tradução: nenhum endereço no registo', 'SEGREDO' not in log and '://' not in log, re.findall(r'.*://.*', log)[:2])
    shutil.copy(os.path.join(a.dir, 'app.log'), os.path.join(OUT, 'app-traducao.log')); a.fechar()

def prova_atualizar():
    novo = instalador('FramePlay-Setup-seguinte.exe')
    if not os.path.isfile(novo): return
    shutil.copy(novo, os.path.join(MEDIA, 'FramePlay-Setup.exe'))
    soma = hashlib.sha256(open(novo, 'rb').read()).hexdigest()
    def rel(sha, build):
        json.dump({'name': 'FramePlay para Windows', 'body': 'Versão 9 <!-- build 1.0.%d -->' % build,
                   'assets': [{'name': 'FramePlay-Setup.exe', 'browser_download_url': BASE + '/media/FramePlay-Setup.exe', 'digest': 'sha256:' + sha}]}, open(os.path.join(MEDIA, 'release.json'), 'w'))
    v0 = versao(); b = int(v0.split('.')[2])
    rel('0' * 64, b + 1)
    a = App('atualizar', cdp=None, extra=['--test-release', BASE + '/media/release.json', '--test-update-yes'])
    m = a.wait_log('SHA-256 não confere', 120)
    check('atualização com o ficheiro alterado é recusada', m and versao() == v0 and a.vivo()); a.fechar()
    rel(soma, b + 1)
    a = App('atualizar2', cdp=None, extra=['--test-release', BASE + '/media/release.json', '--test-update-yes'])
    m = a.wait_log('a instalar o build', 120)
    fim = time.time() + 240
    while time.time() < fim and versao() == v0: time.sleep(3)
    # a versão muda quando o exe é escrito; os outros ficheiros e a reabertura vêm depois
    t0 = time.time(); abertos = []
    while time.time() - t0 < 150 and not abertos: time.sleep(2); abertos = [p for p in psutil.process_iter(['name']) if p.info['name'] == 'FramePlay.exe']
    medida('atualização: do exe novo à app reaberta (s)', round(time.time() - t0)); time.sleep(4)
    check('atualização dentro da app: descarrega, confere, instala e volta a abrir', m and versao() != v0 and abertos, (v0, versao(), len(abertos)))
    for p in abertos:
        try:
            for c in p.children(recursive=True): c.kill()
            p.kill()
        except psutil.Error: pass
    time.sleep(3)

def prova_desinstalar():
    u = os.path.join(APPDIR, 'unins000.exe')
    subprocess.run([u, '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART'], timeout=300)
    for _ in range(40):
        if not os.path.exists(EXE): break
        time.sleep(1)
    check('desinstalar tira a app e o atalho', not os.path.exists(EXE) and not atalho())

with sync_playwright() as pw:
    for f in (prova_instalar, prova_arranque_real, lambda: prova_interface(pw), lambda: prova_escalas(pw), prova_sem_internet, lambda: prova_leitor(pw), lambda: prova_motor(pw), lambda: prova_textos(pw), lambda: prova_traducao(pw), prova_atualizar, prova_desinstalar):
        try: f()
        except Exception as e:
            check('a prova não rebentou', False, ''.join(traceback.format_exception_only(type(e), e)) + traceback.format_exc()[-600:])
            ecra('erro-%d' % len(res))
            vivos = [p.info['pid'] for p in psutil.process_iter(['name', 'pid']) if p.info['name'] == 'FramePlay.exe']
            ev = subprocess.run(['powershell', '-NoProfile', '-Command', "Get-WinEvent -FilterHashtable @{LogName='Application';Level=1,2;StartTime=(Get-Date).AddMinutes(-3)} -ErrorAction SilentlyContinue | Where-Object { $_.Message -match 'FramePlay|msedgewebview2' } | Select-Object -First 6 -ExpandProperty Message"], capture_output=True, text=True).stdout
            check('estado no momento: FramePlay.exe vivo', bool(vivos), ' '.join(ev.split())[:380])
            print(ev)
            open(os.path.join(OUT, 'erro-eventos.txt'), 'a', encoding='utf-8').write(ev)
            for d in os.listdir(TMP):
                if os.path.exists(os.path.join(TMP, d, 'app.log')): shutil.copy(os.path.join(TMP, d, 'app.log'), os.path.join(OUT, 'erro-%s.log' % d))
            for p in psutil.process_iter(['name']):
                if p.info['name'] == 'FramePlay.exe':
                    try: p.kill()
                    except psutil.Error: pass
print('%d provas, %d falharam' % (len(res), res.count(False)))
sys.exit(1 if res.count(False) else 0)
