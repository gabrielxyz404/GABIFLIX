#!/usr/bin/env python3
"""Percurso da TV no emulador com o controle (adb): fotos, rastro do foco (uiautomator), tempo do banner (logcat GFPERF), quadros lentos (gfxinfo).
Uso: percurso.py APK ROTULO SAIDA [animacoes=1]"""
import subprocess, sys, re, time, os, xml.etree.ElementTree as ET, json
PKG = 'io.github.gabrielxyz404.gabiflix'
apk, rot, out = sys.argv[1], sys.argv[2], sys.argv[3]
anim = sys.argv[4] if len(sys.argv) > 4 else '1'
os.makedirs(out, exist_ok=True)
def sh(*a, check=False, timeout=120):
    return subprocess.run(['adb'] + list(a), capture_output=True, timeout=timeout).stdout
def key(*k): sh('shell', 'input', 'keyevent', *k)
def shot(name): open(f'{out}/{name}.png', 'wb').write(sh('exec-out', 'screencap', '-p'))
def dump():
    for _ in range(3):
        o = sh('exec-out', 'uiautomator', 'dump', '/dev/tty').decode('utf8', 'ignore')
        i = o.find('<?xml'); j = o.rfind('</hierarchy>')
        if i >= 0 and j > 0:
            try: return ET.fromstring(o[i:j + 12])
            except Exception: pass
        time.sleep(0.3)
    return None
def bounds(n):
    m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
    return tuple(map(int, m.groups())) if m else None
def focused(root):
    W = bounds(root[0])[2] if len(root) else 1920
    for n in root.iter('node'):
        if n.get('focused') == 'true' and n.get('package') == PKG:
            b = bounds(n); texts = []
            for d in n.iter('node'):
                if d.get('text'): texts.append(d.get('text'))
            return b, texts, W
    return None, [], W
def logcat_clear(): sh('logcat', '-c')
def mark(t): sh('shell', 'log', '-t', 'GFPERF', 'mark|' + t)
def gfperf():
    return sh('logcat', '-d', '-v', 'epoch', '-s', 'GFPERF').decode('utf8', 'ignore').splitlines()
def gfx():
    t = sh('shell', 'dumpsys', 'gfxinfo', PKG).decode('utf8', 'ignore')
    g = lambda p: (re.search(p, t) or [None, ''])[1]
    return dict(frames=g(r'Total frames rendered: (\d+)'), lentos=g(r'Janky frames: (\d+)'), p50=g(r'50th percentile: (\d+)ms'), p90=g(r'90th percentile: (\d+)ms'), p99=g(r'99th percentile: (\d+)ms'))
def mem():
    t = sh('shell', 'dumpsys', 'meminfo', PKG).decode('utf8', 'ignore')
    r = {}
    for k in ('TOTAL PSS', 'Graphics', 'Java Heap', 'Native Heap'):
        m = re.search(k + r':?\s+(\d+)', t)
        if m: r[k] = int(m.group(1))
    return r

# ---- preparação ----
sh('root'); time.sleep(3)
sh('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'):
    sh('shell', 'settings', 'put', 'global', s, anim)
if sh('install', '-r', '-d', apk).decode().find('Success') < 0:
    sh('uninstall', PKG); print(sh('install', '-r', apk))
sh('shell', 'pm', 'clear', PKG)
res = dict(rotulo=rot, passos=[], bannerMs=[], gfx={}, mem={})
sh('logcat', '-G', '16M'); logcat_clear()

def abrir_home(extra=()):
    sh('shell', 'am', 'force-stop', PKG); time.sleep(2)
    sh('shell', 'am', 'start', '-n', PKG + '/.tv.TvHomeActivity', *extra)
    time.sleep(14)

# ---- 1) Início: o destaque de cada serviço (com o Continuar a ver, como na foto do usuário) ----
abrir_home(['--ez', 'gfTestHomeContinue', 'true'])
time.sleep(6)
sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
for i in range(9):
    if i: key('DPAD_RIGHT')
    time.sleep(2.2)
    shot(f'inicio-{rot}-{i}')
    r = dump()
    if r is not None: open(f'{out}/inicio-{rot}-{i}.xml', 'w').write(ET.tostring(r, encoding='unicode'))
res['gfx']['inicio-servicos'] = gfx()
res['mem']['inicio'] = mem()
# botões do topo: um a um
key('DPAD_UP'); time.sleep(1); shot(f'botoes-{rot}-0')
for i in range(1, 4):
    key('DPAD_RIGHT'); time.sleep(1); shot(f'botoes-{rot}-{i}')

# ---- 2) Catálogo (HBO): cada fileira, para a direita até o fim e de volta ----
def percorre(serv_idx, nome, max_rows=7, passos=16, ritmo=0.7):
    abrir_home()
    for _ in range(serv_idx): key('DPAD_RIGHT'); time.sleep(0.4)
    key('DPAD_CENTER'); time.sleep(10)
    shot(f'{nome}-{rot}-abre')
    key('DPAD_DOWN'); time.sleep(1.5)   # herói
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
    for row in range(1, max_rows + 1):
        key('DPAD_DOWN'); time.sleep(1.8)
        r = dump(); b0, t0, W = focused(r) if r is not None else (None, [], 1920)
        res['passos'].append(dict(tela=nome, fila=row, passo=0, tecla='DOWN', foco=b0, titulo=' | '.join(t0), W=W))
        if row == 2: shot(f'{nome}-{rot}-fila{row}-inicio')
        mark(f'{nome}-f{row}-lento-ini')
        # direita, devagar
        for p in range(1, passos + 1):
            key('DPAD_RIGHT'); time.sleep(ritmo)
            r = dump(); b, t, W = focused(r) if r is not None else (None, [], 1920)
            res['passos'].append(dict(tela=nome, fila=row, passo=p, tecla='RIGHT', foco=b, titulo=' | '.join(t), W=W))
            if row == 2 and p == passos // 2: shot(f'{nome}-{rot}-fila{row}-meio')
            if row == 2 and p == passos: shot(f'{nome}-{rot}-fila{row}-fim')
        mark(f'{nome}-f{row}-lento-fim'); mark(f'{nome}-f{row}-rajada-ini')
        # rajada (como segurar o botão): 12 de uma vez, depois 12 para trás
        key(*(['DPAD_RIGHT'] * 12)); time.sleep(2.5)
        mark(f'{nome}-f{row}-rajada-fim')
        r = dump(); b, t, W = focused(r) if r is not None else (None, [], 1920)
        res['passos'].append(dict(tela=nome, fila=row, passo=passos + 1, tecla='RAJADA+12', foco=b, titulo=' | '.join(t), W=W))
        key(*(['DPAD_LEFT'] * 12)); time.sleep(2.5)
        r = dump(); b, t, W = focused(r) if r is not None else (None, [], 1920)
        res['passos'].append(dict(tela=nome, fila=row, passo=passos + 2, tecla='RAJADA-12', foco=b, titulo=' | '.join(t), W=W))
        for _ in range(passos + 12): key('DPAD_LEFT'); time.sleep(0.15)
        time.sleep(1)
    res['gfx'][nome] = gfx()
    res['mem'][nome] = mem()
percorre(3, 'hbo')
percorre(0, 'netflix', max_rows=4)

allp = sh('logcat', '-d', '-v', 'epoch', '-s', 'GFPERF').decode('utf8', 'ignore').splitlines()
seg = {}; cur = None
for l in allp:
    m = re.search(r'GFPERF\s*:\s*(.*)$', l)
    if not m: continue
    msg = m.group(1)
    if msg.startswith('mark|'):
        t = msg[5:]
        cur = t if t.endswith('-ini') else None
        if cur: seg[cur[:-4]] = []
        continue
    if cur and msg.startswith('banner-open'): seg[cur[:-4]].append(msg.split('|', 1)[1])
res['aberturas'] = {k: dict(abertas=len(v), distintas=len(set(v)), titulos=v) for k, v in seg.items()}
# ---- 3) Tempo até o banner mostrar imagem (HBO, fila "Filmes em alta"): foco parado 2 s em cada título, 8 títulos ----
abrir_home(); logcat_clear()
for _ in range(3): key('DPAD_RIGHT'); time.sleep(0.4)
key('DPAD_CENTER'); time.sleep(10)
key('DPAD_DOWN'); time.sleep(1.5); key('DPAD_DOWN'); time.sleep(1.5); key('DPAD_DOWN'); time.sleep(1.5)
logcat_clear()
for _ in range(10): key('DPAD_RIGHT'); time.sleep(2.2)
ev = [l for l in gfperf() if 'banner-' in l]
open(f'{out}/gfperf-{rot}.txt', 'w').write('\n'.join(ev))
abertura = None
for l in ev:
    m = re.match(r'\s*([\d.]+)\s+\S+\s+\S+\s+\S+\s+\S+\s+GFPERF\s*:\s*(.*)', l) or re.match(r'\s*([\d.]+)\s+.*GFPERF.*?:\s*(.*)$', l)
    if not m: continue
    t = float(m.group(1)); msg = m.group(2)
    if msg.startswith('banner-open'): abertura = t
    elif msg.startswith('banner-art') and abertura is not None:
        res['bannerMs'].append(dict(arte=msg, ms=round((t - abertura) * 1000)))
        if '|backdrop|' in msg: abertura = None
shot(f'banner-{rot}-aberto')

fatais = [l for l in sh('logcat', '-d', '-v', 'epoch').decode('utf8', 'ignore').splitlines() if re.search(r'FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr', l)]
res['fatais'] = fatais[:20]
open(f'{out}/crash-{rot}.txt','wb').write(sh('logcat','-d','-b','crash'))
json.dump(res, open(f'{out}/resultado-{rot}.json', 'w'), ensure_ascii=False, indent=1)
print(json.dumps(dict(gfx=res['gfx'], mem=res['mem'], bannerMs=res['bannerMs'], fatais=len(fatais)), ensure_ascii=False, indent=1))
