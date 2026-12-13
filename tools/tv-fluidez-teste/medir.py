#!/usr/bin/env python3
"""Medições e provas de fluidez/navegação da TV num emulador Android TV 1080p com pouca RAM (controle por sendevent, como o do Fire TV: tecla segurada repete).
Uso: medir.py APK ROTULO SAIDA   (variável RAPIDO=1 encurta tudo, para o desenvolvimento)
Escreve SAIDA/resultado-ROTULO.json, SAIDA/resumo-ROTULO.md e as capturas SAIDA/fotos-ROTULO/*.png."""
import subprocess, sys, re, time, os, json, statistics, xml.etree.ElementTree as ET
PKG = 'io.github.gabrielxyz404.gabiflix'
apk, ROT, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
RAPIDO = os.environ.get('RAPIDO') == '1'
SO_T4 = os.environ.get('SO_T4') == '1'          # só as fases das animações (T4: trocas de título e descidas da ficha), para comparar variantes
ABERTURA = os.environ.get('ABERTURA') == '1'     # só na versão nova: liga a abertura animada (gfAbertura) nos arranques medidos e grava-a
AB = '--ez gfAbertura true' if ABERTURA else ''
N_ARRANQUES = int(os.environ.get('ARRANQUES', '0'))   # nº de arranques frios/quentes medidos (0 = o normal: 3, ou 2 no rápido)
GF_EXTRAS = os.environ.get('GF_EXTRAS', '')      # extras acrescentados a todos os arranques (por exemplo --es gfAnim B)
FOTOS = f'{OUT}/fotos-{ROT}'
os.makedirs(FOTOS, exist_ok=True)
RES = dict(rotulo=ROT, inicio={}, quadros={}, abrir={}, memoria={}, rede={}, strict={}, imagens={}, overdraw={}, dpad={}, erros=[], fatais=[])
T0 = time.time()

def sh(*a, timeout=180):
    try: return subprocess.run(['adb'] + list(a), capture_output=True, timeout=timeout).stdout
    except Exception: return b''
def shs(*a, timeout=180): return sh(*a, timeout=timeout).decode('utf8', 'ignore')
def say(*a): print(f'[{time.time() - T0:6.0f}s]', *a, flush=True)
def guarda(): json.dump(RES, open(f'{OUT}/resultado-{ROT}.json', 'w'), ensure_ascii=False, indent=1)
SO_ARRANQUE = os.environ.get('SO_ARRANQUE') == '1'   # só as fases do arranque (frio/quente e quadros dos primeiros segundos): para repetir a comparação do arranque em ordens diferentes
SO_INICIO = os.environ.get('SO_INICIO') == '1'   # só a fase dos quadros do Início
SO_CAPTURAS = os.environ.get('SO_CAPTURAS') == '1'   # só as capturas do aspeto
def fase(nome, t4=False):
    def deco(fn):
        if (SO_T4 and not t4) or (SO_ARRANQUE and 'arranque' not in nome) or (SO_CAPTURAS and 'capturas' not in nome) or (SO_INICIO and 'Início (serviços' not in nome): return lambda *a, **k: None
        def run(*a, **k):
            say('==', nome)
            try: return fn(*a, **k)
            except Exception as e:
                import traceback; traceback.print_exc()
                RES['erros'].append(f'{nome}: {e!r}')
            finally: guarda()
        return run
    return deco

# ---------------- controle ----------------
KEYS = dict(LEFT=105, RIGHT=106, UP=103, DOWN=108, OK=28, BACK=158)
DEV = None
CANDIDATOS = []
def acha_dispositivo():
    """dispositivos com setas e Enter; o que realmente entrega as teclas à app confirma-se depois (confirma_teclas)"""
    global DEV
    t = shs('shell', 'getevent', '-lp')
    open(f'{OUT}/getevent-{ROT}.txt', 'w').write(t)
    for blk in re.split(r'\n(?=add device)', t):
        m = re.match(r'add device \d+: (\S+)', blk)
        if m and 'KEY_RIGHT' in blk and 'KEY_ENTER' in blk:
            nome = (re.search(r'name:\s+"([^"]*)"', blk) or [0, ''])[1]
            CANDIDATOS.append((0 if re.search(r'qwerty|keyboard|key', nome, re.I) else 1, m.group(1), nome))
    CANDIDATOS.sort()
    say('candidatos de teclas:', CANDIDATOS)
    DEV = CANDIDATOS[0][1] if CANDIDATOS else None
    say('dispositivo de teclas:', DEV)

def confirma_teclas():
    """com o Início aberto (foco em Netflix), uma seta para a direita tem de mudar o foco; senão tenta o dispositivo seguinte e, no fim, `input keyevent`"""
    global DEV
    abre(HOME, '', espera=12)
    if os.environ.get('TECLAS') == 'keyevent':   # força o mesmo modo nas duas versões (o emulador às vezes aceita sendevent numa e noutra não, e as medições deixam de ser comparáveis)
        DEV = None; say('teclas forçadas: input keyevent (sem repetição)'); RES['teclas'] = 'input keyevent'; return
    for _, d, nome in CANDIDATOS:
        DEV = d
        say('  sendevent:', repr(shs('shell', f'id; ls -l {d}; sendevent {d} 0 0 0 2>&1'))[:300])
        tap('RIGHT', 1, 0.5); time.sleep(1)
        f = focado(dump())
        if f and 'Netflix' not in f['texto']:
            say('teclas confirmadas em', d, nome); tap('LEFT', 1, 0.5); return
    DEV = None
    say('nenhum dispositivo entregou teclas: a usar input keyevent (sem repetição)')
    RES['teclas'] = 'input keyevent'

def ev(code, down): return f'sendevent {DEV} 1 {code} {1 if down else 0}; sendevent {DEV} 0 0 0;'
def tap_cmd(k): return ev(KEYS[k], True) + ev(KEYS[k], False)
ANDROID_KEYS = dict(LEFT='DPAD_LEFT', RIGHT='DPAD_RIGHT', UP='DPAD_UP', DOWN='DPAD_DOWN', OK='DPAD_CENTER', BACK='BACK')
def tap(k, n=1, gap=0.25):
    """n toques com intervalo (tudo num só comando adb: o ritmo é o do aparelho)"""
    if DEV:
        sh('shell', f'for i in $(seq {n}); do {tap_cmd(k)} sleep {gap}; done', timeout=60 + int(n * (gap + 0.3)))
    else:
        for _ in range(n): sh('shell', 'input', 'keyevent', ANDROID_KEYS[k]); time.sleep(gap)
def hold(k, secs):
    """tecla segurada: o sistema repete (≈20 vezes por segundo depois de 0,5 s), como no controle do Fire TV"""
    if DEV: sh('shell', f'{ev(KEYS[k], True)} sleep {secs}; {ev(KEYS[k], False)}', timeout=60 + int(secs))
    else:
        t = time.time()
        while time.time() - t < secs: sh('shell', 'input', 'keyevent', ANDROID_KEYS[k])
def shot(name):
    for _ in range(3):
        b = sh('exec-out', 'screencap', '-p')
        if len(b) > 5000: open(f'{FOTOS}/{name}.png', 'wb').write(b); return
        time.sleep(0.5)
def dump():
    for _ in range(3):
        o = shs('exec-out', 'uiautomator', 'dump', '/dev/tty')
        i = o.find('<?xml'); j = o.rfind('</hierarchy>')
        if i >= 0 and j > 0:
            try: return ET.fromstring(o[i:j + 12])
            except Exception: pass
        time.sleep(0.4)
    return None
def focado(root):
    if root is None: return None
    for n in root.iter('node'):
        if n.get('focused') == 'true' and n.get('package') == PKG:
            tx = ' '.join([n.get('text') or ''] + [d.get('text') or '' for d in n.iter('node')]).strip()
            return dict(texto=tx, bounds=n.get('bounds'), classe=n.get('class'))
    return None
def inicio_novo():
    """a Início nova entra com o foco no «Ver» do destaque (a antiga, num serviço): as mesmas provas servem às duas, só que na nova uma seta para baixo leva primeiro aos serviços"""
    f = focado(dump())
    return bool(f and re.search(r'\bVer\b', f['texto']))
def logcat(*filtros, limpa=False):
    t = shs('logcat', '-d', '-v', 'epoch', *filtros)
    if limpa: sh('logcat', '-c')
    return t
def limpa(): sh('logcat', '-c')

def tela_atual():
    t = shs('shell', 'dumpsys', 'activity', 'activities')
    m = re.search(r'(?:mResumedActivity|ResumedActivity)[^\n]*\s(\S+/\S+)', t)
    return m.group(1) if m else ''

def abre(activity, extras='', espera=12, tentativas=3, ficha=None):
    """arranca a app (parada de raiz); se o emulador a tirar do ecrã, tenta de novo (até 3x)"""
    open('/tmp/go.sh', 'w', encoding='utf-8').write(f'am start -n {PKG}/{activity} --ez gfPerf true --ez gfStrict true {GF_EXTRAS} {extras}\n')
    sh('push', '/tmp/go.sh', '/data/local/tmp/go.sh')
    for t in range(1, tentativas + 1):
        sh('shell', 'am', 'force-stop', PKG); time.sleep(1.5)
        if b'gf-crash' in sh('shell', 'ls', f'/data/data/{PKG}/files/'):
            RES['erros'].append('a app tinha um erro guardado (gf-crash.txt) antes de abrir: ' + shs('shell', 'head', '-6', f'/data/data/{PKG}/files/gf-crash.txt')[:400])
            sh('shell', 'rm', '-f', f'/data/data/{PKG}/files/gf-crash.txt')
        limpa()
        sh('shell', 'sh', '/data/local/tmp/go.sh')
        time.sleep(espera)
        if PKG in tela_atual(): return True
        say(f'  tentativa {t}: a app não está no ecrã; a repetir')
        sh('shell', 'input', 'keyevent', 'HOME'); time.sleep(2)
    return False

# ---------------- análise ----------------
def parse_gfx(t):
    g = lambda p: (re.search(p, t) or [None, None])[1]
    f = lambda v: float(v) if v is not None else None
    tot = g(r'Total frames rendered: (\d+)'); jk = re.search(r'Janky frames: (\d+) \(([\d.]+)%\)', t)
    return dict(quadros=int(tot) if tot else None, lentos=int(jk.group(1)) if jk else None, lentos_pct=f(jk.group(2)) if jk else None,
                p50=f(g(r'50th percentile: (\d+)ms')), p90=f(g(r'90th percentile: (\d+)ms')), p95=f(g(r'95th percentile: (\d+)ms')), p99=f(g(r'99th percentile: (\d+)ms')),
                vsync_perdidos=f(g(r'Number Missed Vsync: (\d+)')), entrada_lenta=f(g(r'Number High input latency: (\d+)')), thread_ui_lenta=f(g(r'Number Slow UI thread: (\d+)')),
                bitmaps_lentos=f(g(r'Number Slow bitmap uploads: (\d+)')), desenho_lento=f(g(r'Number Slow issue draw commands: (\d+)')), prazo_perdido=f(g(r'Number Frame deadline missed: (\d+)')))
def gfx(): return parse_gfx(shs('shell', 'dumpsys', 'gfxinfo', PKG))
def gfx_reset(): sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
def meminfo():
    t = shs('shell', 'dumpsys', 'meminfo', PKG)
    r = {}
    for k, p in (('pss_kb', r'TOTAL PSS:\s+(\d+)'), ('java_kb', r'Java Heap:\s+(\d+)'), ('nativo_kb', r'Native Heap:\s+(\d+)'), ('graficos_kb', r'Graphics:\s+(\d+)'),
                 ('views', r'Views:\s+(\d+)'), ('viewroots', r'ViewRootImpl:\s+(\d+)'), ('activities', r'Activities:\s+(\d+)'), ('contextos', r'AppContexts:\s+(\d+)'), ('assets', r'Assets:\s+(\d+)')):
        m = re.search(p, t)
        if m: r[k] = int(m.group(1))
    return r
def mediana(l): return round(statistics.median(l), 1) if l else None
def ts(l):
    m = re.match(r'\s*(\d+\.\d+)', l); return float(m.group(1)) if m else None
def nav_events(texto):
    out = []
    for l in texto.splitlines():
        m = re.search(r'GFNAV\s*:\s*nav\|(\w+)\|(\d+)\|(\d+)\|(.*)$', l)
        if m: out.append(dict(t=ts(l), row=m.group(1), pos=int(m.group(2)), n=int(m.group(3)), nome=m.group(4)))
    return out

def abertura_log(t):
    """linhas GFABERTURA (montada, inicio, salta, fim) de um arranque: eventos e duração do inicio ao fim em ms"""
    ev = []
    for l in t.splitlines():
        m = re.search(r'GFABERTURA\s*:\s*(\w+)', l)
        if m: ev.append((ts(l), m.group(1)))
    d = dict(eventos=[e for _, e in ev])
    i = [t_ for t_, e in ev if e == 'inicio']; f = [t_ for t_, e in ev if e == 'fim']
    if i and f and i[0] and f[-1]: d['duracao_ms'] = round((f[-1] - i[0]) * 1000)
    return d

# ---------------- preparação ----------------
sh('root'); time.sleep(3)
sh('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
def animacoes(v):
    for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh('shell', 'settings', 'put', 'global', s, str(v))
animacoes(1)
if b'Success' not in sh('install', '-r', '-d', apk):
    sh('uninstall', PKG); print(sh('install', '-r', apk))
sh('shell', 'pm', 'clear', PKG)
sh('logcat', '-G', '32M')
RES['sistema'] = dict(sdk=shs('shell', 'getprop', 'ro.build.version.sdk').strip(), abi=shs('shell', 'getprop', 'ro.product.cpu.abi').strip(),
                      ram_kb=(re.search(r'MemTotal:\s+(\d+)', shs('shell', 'cat', '/proc/meminfo')) or [0, 0])[1],
                      heap=shs('shell', 'getprop', 'dalvik.vm.heapgrowthlimit').strip(), tamanho=shs('shell', 'wm', 'size').strip(), densidade=shs('shell', 'wm', 'density').strip(),
                      cpus=shs('shell', 'nproc').strip())
say('sistema:', RES['sistema'])
guarda()
HOME = '.tv.TvHomeActivity'
acha_dispositivo()

# ---------------- 1) arranque ----------------
confirma_teclas()

@fase('arranque frio e quente')
def arranque():
    N = N_ARRANQUES or (2 if RAPIDO else 3)
    ab_frio, ab_quente = [], []   # linhas GFABERTURA de cada arranque (a abertura só pode aparecer no frio)
    frio, quente, frio_pronto, quente_pronto = [], [], [], []
    def pronto():
        for _ in range(40):
            m = re.findall(r'Fully drawn [^\n]*TvHomeActivity: \+(?:(\d+)s)?(\d+)ms', logcat())
            if m: s, ms = m[-1]; return int(s or 0) * 1000 + int(ms)
            time.sleep(0.5)
        return None
    for i in range(N):
        sh('shell', 'am', 'force-stop', PKG); time.sleep(1)
        sh('shell', 'sync; echo 3 > /proc/sys/vm/drop_caches')
        limpa()
        o = shs('shell', f'am start -W -n {PKG}/{HOME} --ez gfPerf true --ez gfStrict true {AB}')
        m = re.search(r'TotalTime: (\d+)', o)
        if m: frio.append(int(m.group(1)))
        p = pronto()
        if p: frio_pronto.append(p)
        time.sleep(2)   # a abertura (~0,9 s) já acabou
        ab_frio.append(abertura_log(logcat('-s', 'GFABERTURA:I')))
        say(f'  frio {i}: {m.group(1) if m else "?"} ms, Início pronto {p} ms')
        time.sleep(4)
        # quente: o processo continua vivo, a Activity é recriada
        tap('BACK'); time.sleep(2.5)
        limpa()
        o = shs('shell', f'am start -W -n {PKG}/{HOME} --ez gfPerf true {AB}')
        m = re.search(r'TotalTime: (\d+)', o)
        if m: quente.append(int(m.group(1)))
        p = pronto()
        if p: quente_pronto.append(p)
        time.sleep(2)
        ab_quente.append(abertura_log(logcat('-s', 'GFABERTURA:I')))
        say(f'  quente {i}: {m.group(1) if m else "?"} ms, Início pronto {p} ms')
        time.sleep(3)
    RES['inicio'] = dict(frio_ms=frio, frio_mediana=mediana(frio), frio_pronto_ms=frio_pronto, frio_pronto_mediana=mediana(frio_pronto),
                         quente_ms=quente, quente_mediana=mediana(quente), quente_pronto_ms=quente_pronto, quente_pronto_mediana=mediana(quente_pronto))
    if ABERTURA: RES['abertura'] = dict(frio=ab_frio, quente=ab_quente, so_no_frio=all('montada' in a['eventos'] for a in ab_frio) and not any(a['eventos'] for a in ab_quente))
arranque()

@fase('quadros do arranque frio (primeiros 3,5 s) e gravação da abertura')
def arranque_quadros():
    """os quadros desenhados e os lentos nos primeiros segundos de um arranque frio (a abertura anima aqui); com ABERTURA grava também o ecrã (abertura-tv.mp4)"""
    res = []
    for i in range(2 if RAPIDO else 3):
        sh('shell', 'am', 'force-stop', PKG); time.sleep(1.5)
        sh('shell', 'rm', '-f', '/sdcard/abertura.mp4')
        gravando = ABERTURA and i == 0
        if gravando: subprocess.Popen(['adb', 'shell', 'screenrecord', '--time-limit', '4', '--size', '960x540', '--bit-rate', '4000000', '/sdcard/abertura.mp4'], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        time.sleep(1 if gravando else 0)
        limpa()
        sh('shell', f'am start -n {PKG}/{HOME} --ez gfPerf true {AB}')
        time.sleep(3.5)
        res.append(gfx())
        if gravando:
            time.sleep(1.5)
            sh('pull', '/sdcard/abertura.mp4', f'{OUT}/abertura-tv.mp4')
            shot('abertura-fim')
    RES['quadros']['arranque'] = dict(quadros=mediana([r['quadros'] for r in res if r['quadros'] is not None]), lentos=mediana([r['lentos'] for r in res if r['lentos'] is not None]),
                                       lentos_pct=mediana([r['lentos_pct'] for r in res if r['lentos_pct'] is not None]), p90=mediana([r['p90'] for r in res if r['p90'] is not None]),
                                       p95=mediana([r['p95'] for r in res if r['p95'] is not None]), p99=mediana([r['p99'] for r in res if r['p99'] is not None]), todas=res)
    say(RES['quadros']['arranque'])
arranque_quadros()

# ---------------- 2) quadros ao percorrer com a tecla segurada ----------------
@fase('quadros: Início (serviços e Continuar a ver)')
def quadros_home():
    if not abre(HOME, '--ez gfTestHomeContinue true', espera=18): raise RuntimeError('Início não abriu')
    time.sleep(4)
    if inicio_novo():   # só na Início nova: a tecla segurada no destaque (passa pelos títulos, imagem e painel a trocar), depois desce aos serviços
        gfx_reset()
        hold('RIGHT', 3.0); hold('LEFT', 3.0)
        RES['quadros']['inicio_destaque'] = gfx(); say(RES['quadros']['inicio_destaque'])
        tap('DOWN', 1, 1.0)
    # serviços (fila com os cartões grandes na nova), Continuar a ver e movimentos verticais medidos cada um por si (a mesma sequência de teclas nas duas versões)
    gfx_reset()
    for _ in range(1 if RAPIDO else 3):
        hold('RIGHT', 3.5); hold('LEFT', 3.5)
    RES['quadros']['inicio_servicos'] = gfx(); say('servicos', RES['quadros']['inicio_servicos'])
    tap('DOWN'); time.sleep(1)
    gfx_reset()
    for _ in range(1 if RAPIDO else 6):   # mais passagens (a fila tem poucos cartões: cada passagem dá poucos quadros) e toques alternados, para o p99 não ser um só quadro
        hold('RIGHT', 2.5); hold('LEFT', 2.5)
    if not RAPIDO:
        for _ in range(6): tap('RIGHT', 2, 0.25); tap('LEFT', 2, 0.25)
    RES['quadros']['inicio_continuar'] = gfx(); say('continuar', RES['quadros']['inicio_continuar'])
    gfx_reset()
    for _ in range(12 if RAPIDO else 30):   # do Continuar a ver aos serviços e de volta, com toques seguidos
        tap('UP', 1, 0.3); tap('DOWN', 1, 0.3)
    RES['quadros']['inicio_vertical'] = gfx(); say('vertical', RES['quadros']['inicio_vertical'])
quadros_home()

def catalogo(extras='--ez gfTestContinue true', espera=22):
    return abre(HOME, extras, espera=espera)

@fase('quadros: página do serviço (filas com a tecla segurada)')
def quadros_catalogo():
    if not catalogo(): raise RuntimeError('catálogo não abriu')
    time.sleep(4)
    tap('DOWN'); time.sleep(2)   # primeira fila
    gfx_reset()
    for r in range(3 if RAPIDO else 5):
        hold('RIGHT', 3.5); hold('LEFT', 3.0)
        tap('DOWN'); time.sleep(1.2)
    RES['quadros']['servico'] = gfx(); say(RES['quadros']['servico'])
quadros_catalogo()

# ---------------- 3) tempos de abrir ----------------
@fase('tempos: abrir a página de serviço e a ficha')
def tempos():
    serv, spot = [], []
    for i in range(2 if RAPIDO else 3):
        if not abre(HOME, '--ez gfTestHomeContinue true', espera=16): continue
        if inicio_novo(): tap('DOWN', 1, 1.0)   # na Início nova o foco entra no «Ver»; o OK tem de ser no primeiro serviço
        limpa()
        sh('shell', 'log', '-t', 'GFMARK', 'abrir'); tap('OK', 1, 0.1)
        time.sleep(9)
        t = logcat()
        mk = [ts(l) for l in t.splitlines() if 'GFMARK' in l and 'abrir' in l]
        m = re.search(r'Displayed [^\n]*TvCatalogActivity: \+(?:(\d+)s)?(\d+)ms', t)
        if m: serv.append(int(m.group(1) or 0) * 1000 + int(m.group(2)))
        arts = [ts(l) for l in t.splitlines() if 'spot-art' in l]
        pos = [a for a in arts if mk and a >= mk[0]]
        if mk and pos: spot.append(round((min(pos) - mk[0]) * 1000))
        say(f'  serviço {i}: exibido {serv[-1] if m else "?"} ms, 1ª imagem do destaque {spot[-1] if spot and mk and pos else "?"}')
    RES['abrir']['servico_exibido_ms'] = serv; RES['abrir']['servico_exibido_mediana'] = mediana(serv)
    RES['abrir']['servico_imagem_ms'] = spot; RES['abrir']['servico_imagem_mediana'] = mediana(spot)
    # ficha: de uma fila da página do serviço
    if not catalogo(): raise RuntimeError('catálogo não abriu')
    time.sleep(5); tap('DOWN'); time.sleep(1.5); tap('DOWN'); time.sleep(1.5)
    exib, meta = [], []
    for i in range(3 if RAPIDO else 5):
        limpa()
        sh('shell', 'log', '-t', 'GFMARK', 'ficha'); tap('OK', 1, 0.1)
        time.sleep(5)
        t = logcat()
        mk = [ts(l) for l in t.splitlines() if 'GFMARK' in l and 'ficha' in l]
        m = re.search(r'Displayed [^\n]*TvDetailActivity: \+(?:(\d+)s)?(\d+)ms', t)
        if m: exib.append(int(m.group(1) or 0) * 1000 + int(m.group(2)))
        pr = [ts(l) for l in t.splitlines() if 'detalhe: meta pronta' in l]
        if mk and pr: meta.append(round((pr[0] - mk[0]) * 1000))
        tap('BACK'); time.sleep(2); tap('RIGHT'); time.sleep(0.8)
        say(f'  ficha {i}: exibida {exib[-1] if m else "?"} ms, meta pronta {meta[-1] if mk and pr else "?"} ms')
    RES['abrir']['ficha_exibida_ms'] = exib; RES['abrir']['ficha_exibida_mediana'] = mediana(exib)
    RES['abrir']['ficha_meta_ms'] = meta; RES['abrir']['ficha_meta_mediana'] = mediana(meta)
tempos()

# ---------------- 4) 50 fichas: memória, fugas, rede repetida, StrictMode, imagens ----------------
@fase('50 fichas: memória e fugas')
def cinquenta():
    if not catalogo(): raise RuntimeError('catálogo não abriu')
    time.sleep(5); tap('DOWN'); time.sleep(1.5); tap('DOWN'); time.sleep(1.5); tap('DOWN'); time.sleep(1.5)
    time.sleep(3)
    RES['memoria']['antes'] = meminfo(); say('antes:', RES['memoria']['antes'])
    limpa()
    N = 12 if RAPIDO else 50
    for i in range(N):
        tap('OK'); time.sleep(1.7)
        tap('BACK'); time.sleep(0.9)
        tap('RIGHT'); time.sleep(0.4)
        if i % 10 == 9: say(f'  {i + 1} fichas')
    time.sleep(4)
    sh('shell', 'am', 'dumpheap', PKG, '/data/local/tmp/h.hprof'); time.sleep(6); sh('shell', 'rm', '-f', '/data/local/tmp/h.hprof')
    RES['memoria']['depois'] = meminfo(); say('depois:', RES['memoria']['depois'])
    RES['memoria']['fichas'] = N
    t = logcat()
    # rede: quantas vezes cada endereço dos catálogos/Cinemeta foi pedido de verdade
    from collections import Counter
    c = Counter(m.group(1) for m in re.finditer(r'GFNET\s*:\s*(?:get|post)\|(\S+)', t))
    rep = {k: v for k, v in c.items() if v > 1}
    RES['rede'] = dict(pedidos=sum(c.values()), distintos=len(c), repetidos=sum(v - 1 for v in c.values() if v > 1), mais_repetidos=sorted(rep.items(), key=lambda x: -x[1])[:12])
    # StrictMode (trabalho na thread da tela) e fugas de Activities
    tipos = Counter(); onde = Counter()
    linhas = t.splitlines()
    for k, l in enumerate(linhas):
        if 'StrictMode' in l and 'policy violation' in l:
            for l2 in linhas[k + 1:k + 40]:
                m2 = re.search(r'at (io\.github\.gabrielxyz404\.gabiflix\.[\w.$]+)\(', l2)
                if m2: onde[m2.group(1).replace('io.github.gabrielxyz404.gabiflix.', '')] += 1; break
    for l in t.splitlines():
        if 'StrictMode' in l and 'policy violation' in l:
            m = re.search(r'violation; ~duration=(\d+) ms: (\S+)', l) or re.search(r'violation: (\S+)', l)
            tipos[(m.group(2) if m and m.lastindex and m.lastindex >= 2 else (m.group(1) if m else 'outra'))] += 1
    sm = [l for l in t.splitlines() if 'StrictMode' in l]
    RES['strict'] = dict(violacoes=sum(1 for l in sm if 'policy violation' in l), tipos=dict(tipos.most_common(10)), onde=dict(onde.most_common(12)), fugas_activity=[l.split('StrictMode:')[-1].strip() for l in sm if 'instances=' in l][:6],
                         amostra=[l.split('StrictMode:')[-1].strip()[:160] for l in sm if 'policy violation' in l][:6])
    # imagens: tamanho descodificado contra o tamanho no ecrã
    im = []
    for m in re.finditer(r'GFIMG\s*:\s*img\|(\w+)\|(\d+)x(\d+)\|(\w+)\|(\d+)x(\d+)', t):
        im.append((m.group(1), int(m.group(2)), int(m.group(3)), m.group(4), int(m.group(5)), int(m.group(6))))
    por = {}
    for kind, bw, bh, cfg, vw, vh in im:
        d = por.setdefault(kind, dict(n=0, bitmap_px=0, vista_px=0, configs=set(), max_razao=0.0))
        d['n'] += 1; d['bitmap_px'] += bw * bh; d['vista_px'] += max(1, vw * vh); d['configs'].add(cfg)
        if vw * vh > 0: d['max_razao'] = max(d['max_razao'], bw * bh / (vw * vh))
    RES['imagens'] = {k: dict(n=d['n'], razao_media=round(d['bitmap_px'] / d['vista_px'], 2), razao_max=round(d['max_razao'], 2), configs=sorted(d['configs'])) for k, d in por.items()}
    open(f'{OUT}/log-50fichas-{ROT}.txt', 'w').write('\n'.join(l for l in t.splitlines() if re.search(r'GFNET|StrictMode|GFIMG', l))[:400000])
cinquenta()

# ---------------- 5) overdraw ----------------
@fase('overdraw')
def overdraw():
    try:
        import numpy as np
        from PIL import Image
        import io
    except Exception as e:
        RES['overdraw'] = dict(erro=f'sem numpy/PIL: {e}'); return
    def classe(png):
        a = np.asarray(Image.open(io.BytesIO(png)).convert('RGB')).astype(int)
        r, g, b = a[..., 0], a[..., 1], a[..., 2]
        tot = r.size
        azul = ((b > r + 35) & (b > g + 25)).sum()      # 1x
        verde = ((g > r + 35) & (g > b + 15)).sum()     # 2x
        rosa = ((r > g + 40) & (b > g + 20) & (r > b - 10)).sum()   # 3x
        verm = ((r > g + 70) & (r > b + 60)).sum()      # 4x ou mais
        return dict(azul_1x=round(100 * azul / tot, 2), verde_2x=round(100 * verde / tot, 2), rosa_3x=round(100 * rosa / tot, 2), vermelho_4x=round(100 * verm / tot, 2))
    sh('shell', 'setprop', 'debug.hwui.overdraw', 'show')
    try:
        animacoes(0)
        if abre(HOME, '--ez gfTestHomeContinue true', espera=18):
            time.sleep(4); RES['overdraw']['inicio'] = classe(sh('exec-out', 'screencap', '-p')); shot('overdraw-inicio')
        if catalogo(espera=22):
            time.sleep(4); tap('DOWN'); time.sleep(1.5); tap('DOWN'); time.sleep(2.5)
            RES['overdraw']['servico'] = classe(sh('exec-out', 'screencap', '-p')); shot('overdraw-servico')
        meta = json.dumps(dict(id='tt0903747', type='series', name='Breaking Bad'))
        if abre(HOME, f"--es gfTestMeta '{meta}'", espera=18):
            time.sleep(7); RES['overdraw']['ficha'] = classe(sh('exec-out', 'screencap', '-p')); shot('overdraw-ficha')
    finally:
        sh('shell', 'setprop', 'debug.hwui.overdraw', 'false'); animacoes(1)
    say(RES['overdraw'])
overdraw()

# ---------------- 5b) animações: trocas de título no serviço e descidas à segunda página da ficha (T4) ----------------
@fase('animações: trocar de título na página do serviço', t4=True)
def trocas_titulo():
    if not catalogo(): raise RuntimeError('catálogo não abriu')
    time.sleep(4)
    tap('DOWN'); time.sleep(2.5)       # primeira fila: o destaque passa a seguir o foco
    N = 6 if RAPIDO else 20
    gfx_reset()
    for i in range(N):
        tap('RIGHT' if (i // 8) % 2 == 0 else 'LEFT', 1, 0.9)      # o foco pára em cada título tempo suficiente para o fundo (280 ms) acabar de entrar
    time.sleep(1)
    RES['quadros']['troca_titulo'] = gfx(); RES['quadros']['troca_titulo']['trocas'] = N; say(RES['quadros']['troca_titulo'])
trocas_titulo()

@fase('animações: descer e subir na ficha', t4=True)
def descidas_ficha():
    meta = json.dumps(dict(id='tt0903747', type='series', name='Breaking Bad'))
    if not abre(HOME, f"--es gfTestMeta '{meta}'", espera=18): raise RuntimeError('ficha não abriu')
    time.sleep(6)
    N = 6 if RAPIDO else 20
    gfx_reset()
    for i in range(N):
        n0 = logcat('-s', 'GFFICHA').count('desceu: segunda pagina')
        tap('DOWN', 1, 0.1); time.sleep(1.2)
        if logcat('-s', 'GFFICHA').count('desceu: segunda pagina') == n0: tap('DOWN', 1, 0.1); time.sleep(1.2)   # o foco ainda estava a meio da primeira página
        tap('UP', 1, 0.1); time.sleep(1.2)
        tap('UP', 3, 0.3)
    time.sleep(1)
    RES['quadros']['ficha_descer'] = gfx(); RES['quadros']['ficha_descer']['descidas'] = N; say(RES['quadros']['ficha_descer'])
    t = logcat('-s', 'GFFICHA')
    RES['quadros']['ficha_descer']['registos_desceu'] = t.count('desceu: segunda pagina'); RES['quadros']['ficha_descer']['registos_subiu'] = t.count('subiu: primeira pagina')
descidas_ficha()

# ---------------- 6) provas do controle (D-pad) ----------------
def analisa_fila(ev_row):
    """ev_row: eventos GFNAV de uma fila, por ordem. Salto = passo que não é para o vizinho (±1) nem a volta do fim ao início"""
    pos = [e['pos'] for e in ev_row]
    n = ev_row[0]['n'] if ev_row else 0
    saltos = 0
    for a, b in zip(pos, pos[1:]):
        if not (b == a + 1 or b == a - 1 or (b == 0 and a == n - 1) or b == a): saltos += 1
    return dict(visitados=len(set(pos)), eventos=len(pos), saltos=saltos, max_pos=max(pos) if pos else None, n=n)

@fase('D-pad: todas as filas da página do serviço')
def dpad_filas(extras, nome, max_filas, servico=None):
    """servico=None: a página da Netflix aberta direto (com o Continuar a ver de mentira); servico=n: o n-ésimo serviço do Início"""
    if servico is None:
        if not catalogo(extras): raise RuntimeError('catálogo não abriu')
    else:
        if not abre(HOME, '--ez gfTestHomeContinue true', espera=18): raise RuntimeError('Início não abriu')
        if inicio_novo(): tap('DOWN', 1, 1.0)
        tap('RIGHT', servico, 0.5); time.sleep(1.5); tap('OK'); time.sleep(14)
        if 'TvCatalogActivity' not in tela_atual(): raise RuntimeError('a página do serviço não abriu')
    animacoes(0)
    time.sleep(4)
    tap('DOWN'); time.sleep(1.5)
    filas = []
    visto = set()
    for r in range(max_filas):
        limpa()
        tap('RIGHT', 1, 0.5)
        ev0 = nav_events(logcat())
        if not ev0:
            # a fila não respondeu à primeira tecla: pode ser o fim da página ou foco perdido
            f = focado(dump())
            filas.append(dict(fila=r, estado='sem eventos', foco=f))
            tap('DOWN', 1, 0.8); continue
        row = ev0[-1]['row']; n = ev0[-1]['n']
        if row in visto:
            filas.append(dict(fila=r, estado='a tecla para baixo não mudou de fila (controle preso)', foco=focado(dump()))); break
        visto.add(row)
        limpa()
        passos = min(n + 3, 30)
        tap('RIGHT', passos, 0.22)
        lento = nav_events(logcat())
        # tecla segurada
        limpa(); hold('RIGHT', 3.0); seg = nav_events(logcat())
        limpa(); hold('LEFT', 2.5); volta = nav_events(logcat())
        f = focado(dump())
        todos = ev0 + lento
        mesma = [e for e in todos if e['row'] == row]
        a = analisa_fila(mesma)
        sg = [e for e in seg if e['row'] == row]
        fora = len([e for e in seg + volta + lento if e['row'] != row])
        filas.append(dict(fila=r, n=n, toques=passos + 1, alcancou_o_fim=(a['max_pos'] == n - 1) if n + 3 <= 30 else None, saltos=a['saltos'], visitados=a['visitados'], eventos_toques=len(lento) + len(ev0),
                          eventos_segurada=len(seg), segurada_pos_final=seg[-1]['pos'] if seg else None, eventos_volta=len(volta), foco_noutra_fila=fora, foco_perdido=f is None,
                          titulo_fim=(f or {}).get('texto', '')[:40]))
        say(f'  fila {r}: n={n} ' + json.dumps({k: v for k, v in filas[-1].items() if k in ('alcancou_o_fim', 'saltos', 'foco_noutra_fila', 'foco_perdido')}))
        # desce para a fila seguinte
        limpa()
        tap('DOWN', 1, 0.8)
        f2 = focado(dump())
        if f2 is None: filas[-1]['perdeu_ao_descer'] = True
        time.sleep(0.6)
    RES['dpad'][nome] = filas
    shot(f'dpad-{nome}-fim')
    animacoes(1)

@fase('D-pad: abas e grades (Filmes)')
def dpad_grade():
    if not catalogo('--ez gfTestContinue true'): raise RuntimeError('catálogo não abriu')
    animacoes(0); time.sleep(5)
    tap('UP', 2, 0.4)       # botões -> abas
    time.sleep(0.8)
    tap('RIGHT'); time.sleep(0.5); tap('OK'); time.sleep(6)        # aba Filmes
    shot('grade-aberta')
    limpa()
    tap('DOWN', 1, 0.8)     # abas -> grade
    f = focado(dump())
    ev0 = nav_events(logcat())
    res = dict(foco_ao_entrar=f, eventos_entrada=len(ev0))
    limpa(); tap('RIGHT', 9, 0.2); ev = nav_events(logcat())
    res['direita_9'] = dict(eventos=len(ev), pos=[e['pos'] for e in ev][:12])
    limpa(); hold('DOWN', 4.0); ev = nav_events(logcat())
    res['descer_segurado'] = dict(eventos=len(ev), pos_final=ev[-1]['pos'] if ev else None, n=ev[-1]['n'] if ev else None, fora=len({e['row'] for e in ev}) - 1)
    limpa(); hold('DOWN', 25.0 if not RAPIDO else 8.0); ev = nav_events(logcat())
    res['descer_ate_ao_fim'] = dict(eventos=len(ev), pos_final=ev[-1]['pos'] if ev else None, n=ev[-1]['n'] if ev else None)
    shot('grade-fim')
    f = focado(dump()); res['foco_fim'] = f
    # última linha incompleta: sobe uma linha, vai à última coluna e desce (tem de ir ao último título, não ficar parado)
    limpa(); tap('UP', 1, 0.6); tap('RIGHT', 7, 0.2); ev1 = nav_events(logcat())
    limpa(); tap('DOWN', 1, 1.0); ev2 = nav_events(logcat())
    res['descer_para_linha_curta'] = dict(antes=ev1[-1]['pos'] if ev1 else None, depois=ev2[-1]['pos'] if ev2 else None, n=ev1[-1]['n'] if ev1 else None)
    limpa(); hold('UP', 4.0); ev = nav_events(logcat())
    res['subir_segurado'] = dict(eventos=len(ev), pos_final=ev[-1]['pos'] if ev else None)
    f = focado(dump()); res['foco_depois_de_subir'] = f
    RES['dpad']['grade'] = res
    animacoes(1)

@fase('D-pad: pesquisa')
def dpad_pesquisa():
    if not abre(HOME, "--es gfTestQuery 'the'", espera=20): raise RuntimeError('pesquisa não abriu')
    animacoes(0); time.sleep(8)
    shot('pesquisa-resultados')
    limpa()
    tap('DOWN', 1, 1.0)
    ev0 = nav_events(logcat())
    res = dict(foco_ao_descer=focado(dump()), eventos_entrada=len(ev0))
    limpa(); hold('DOWN', 6.0); ev = nav_events(logcat())
    res['descer_segurado'] = dict(eventos=len(ev), pos_final=ev[-1]['pos'] if ev else None, n=ev[-1]['n'] if ev else None)
    limpa(); tap('RIGHT', 4, 0.2); tap('DOWN', 1, 0.6); ev = nav_events(logcat())
    res['depois_direita_e_baixo'] = dict(pos=[e['pos'] for e in ev], n=ev[-1]['n'] if ev else None)
    limpa(); hold('UP', 8.0); ev = nav_events(logcat())
    res['subir_segurado'] = dict(eventos=len(ev), pos_final=ev[-1]['pos'] if ev else None)
    res['foco_no_fim'] = focado(dump())
    RES['dpad']['pesquisa'] = res
    # sem rede: o app não pode mostrar "Nada encontrado" para um erro (só se o emulador aplicar o modo avião)
    animacoes(1)

@fase('D-pad: ficha, botões e painel de episódios')
def dpad_ficha():
    meta = json.dumps(dict(id='tt0903747', type='series', name='Breaking Bad'))
    if not abre(HOME, f"--es gfTestMeta '{meta}'", espera=16): raise RuntimeError('ficha não abriu')
    animacoes(0); time.sleep(5)
    shot('ficha-serie')
    res = dict(botoes=[])
    for i in range(6):
        res['botoes'].append((focado(dump()) or {}).get('texto', '')[:30]); tap('DOWN', 1, 0.5)
    for i in range(6): tap('UP', 1, 0.3)
    # abre "Episódios"
    achado = False
    for i in range(8):
        f = focado(dump())
        if f and 'Epis' in f['texto']: achado = True; break
        tap('DOWN', 1, 0.5)
    res['botao_episodios'] = achado
    tap('OK'); time.sleep(2.5)
    shot('ficha-episodios')
    tap('LEFT', 1, 0.8)          # do primeiro episódio para a coluna das temporadas
    escapou = []
    for i in range(9):          # para baixo pelas temporadas e mais além
        f = focado(dump()); escapou.append((f or {}).get('texto', '')[:30]); tap('DOWN', 1, 0.5)
    res['descer_nas_temporadas'] = escapou
    tap('UP', 9, 0.3); time.sleep(0.6)
    tap('RIGHT'); time.sleep(0.8)
    limpa(); hold('DOWN', 5.0); ev = []
    res['foco_episodios_fim'] = focado(dump())
    shot('ficha-episodios-fim')
    for i in range(3): tap('UP', 1, 0.3)
    for i in range(2): tap('LEFT', 1, 0.5)
    res['foco_depois_de_esquerda'] = focado(dump())
    # o painel esconde os botões da página: o foco nunca pode estar num deles (texto do botão por baixo)
    perdidos = [t for t in escapou + [(res['foco_episodios_fim'] or {}).get('texto', ''), (res['foco_depois_de_esquerda'] or {}).get('texto', '')] if any(k in t for k in ('Mais Tarde', 'Na lista', 'Remover', 'Trailer', 'Continuar  ', '▶   Ver'))]
    res['foco_em_botao_escondido'] = perdidos
    tap('BACK'); time.sleep(1.2)
    res['depois_de_voltar'] = focado(dump())
    RES['dpad']['ficha'] = res
    animacoes(1)

@fase('D-pad: Início (serviços e Continuar a ver)')
def dpad_inicio():
    if not abre(HOME, '--ez gfTestHomeContinue true', espera=20): raise RuntimeError('Início não abriu')
    animacoes(0); time.sleep(5)
    res = {}
    novo = inicio_novo()
    res['inicio_nova'] = novo
    if novo: tap('DOWN', 1, 1.0)   # do «Ver» para os serviços
    limpa(); tap('RIGHT', 12, 0.2); ev = nav_events(logcat())
    res['servicos_direita'] = dict(eventos=len(ev), pos=[e['pos'] for e in ev], n=ev[-1]['n'] if ev else None)
    limpa(); hold('LEFT', 3.0)
    res['servicos_foco_depois_de_esquerda'] = focado(dump())
    limpa(); tap('DOWN', 1, 1.0); ev = nav_events(logcat())
    res['continuar_entrada'] = dict(eventos=len(ev), n=ev[-1]['n'] if ev else None, foco=(focado(dump()) or {}).get('texto', '')[:40])
    limpa(); tap('RIGHT', 6, 0.25); ev = nav_events(logcat())
    res['continuar_direita'] = dict(pos=[e['pos'] for e in ev], n=ev[-1]['n'] if ev else None)
    limpa(); hold('RIGHT', 2.5); hold('LEFT', 2.5); ev = nav_events(logcat())
    res['continuar_segurado'] = dict(eventos=len(ev), pos_final=ev[-1]['pos'] if ev else None)
    tap('UP', 1, 1.0)
    res['voltou_aos_servicos'] = (focado(dump()) or {}).get('texto', '')[:30]
    if novo: tap('UP', 1, 0.8); res['voltou_ao_destaque'] = (focado(dump()) or {}).get('texto', '')[:30]   # dos serviços ao «Ver»
    tap('UP', 1, 0.8); tap('RIGHT', 4, 0.3)
    res['botoes_do_topo'] = (focado(dump()) or {}).get('texto', '')[:30]
    RES['dpad']['inicio'] = res
    animacoes(1)

dpad_inicio()
dpad_filas('--ez gfTestContinue true', 'netflix_inicio', 3 if RAPIDO else 16)
if not RAPIDO: dpad_filas('', 'disney_inicio', 8, servico=1)
dpad_grade()
dpad_pesquisa()
dpad_ficha()

# ---------------- 7) capturas para comparar o aspeto (estados parados) ----------------
@fase('capturas do aspeto')
def capturas():
    animacoes(0)
    def estavel(nome, espera=2):
        time.sleep(espera); shot(nome)
    if abre(HOME, '--ez gfTestHomeContinue true', espera=22):
        time.sleep(6)
        inicio_novo_antes = inicio_novo()
        if inicio_novo_antes: estavel('00-inicio-destaque', 1); tap('DOWN', 1, 1.0)
        estavel('01-inicio-servico0')
        tap('RIGHT', 3, 0.5); estavel('02-inicio-servico3', 5)
        tap('DOWN', 1, 0.8); estavel('03-inicio-continuar', 2)
        if inicio_novo_antes: tap('UP', 2, 0.8); estavel('03b-inicio-destaque-ver', 2)   # de volta ao «Ver» (serviços e Continuar a ver ficam por baixo)
    if catalogo('--ez gfTestContinue true', espera=24):
        time.sleep(6); estavel('04-servico-topo', 8)
        tap('DOWN', 1, 0.8); time.sleep(2.5); estavel('05-servico-fila1', 8)
        tap('RIGHT', 2, 0.6); estavel('06-servico-fila1-item3', 8)
        tap('DOWN', 1, 0.8); time.sleep(2.0); tap('RIGHT', 1, 0.6); estavel('07-servico-fila2-item2', 4)
        tap('DOWN', 1, 0.8); time.sleep(2.0); tap('RIGHT', 2, 0.6); estavel('08-servico-fila3-item3', 4)
    meta = json.dumps(dict(id='tt0903747', type='series', name='Breaking Bad'))
    if abre(HOME, f"--es gfTestMeta '{meta}'", espera=20):
        time.sleep(8); estavel('09-ficha-serie')
    meta = json.dumps(dict(id='tt1375666', type='movie', name='Inception'))
    if abre(HOME, f"--es gfTestMeta '{meta}'", espera=20):
        time.sleep(8); estavel('10-ficha-filme')
    animacoes(1)
capturas()

# ---------------- fim ----------------
t = logcat()
RES['fatais'] = [l.strip()[:200] for l in t.splitlines() if re.search(r'FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr', l)][:20]
open(f'{OUT}/crash-{ROT}.txt', 'wb').write(sh('logcat', '-d', '-b', 'crash'))
guarda()
say('fim; erros:', RES['erros'], '; fatais:', len(RES['fatais']))
