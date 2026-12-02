#!/usr/bin/env python3
"""Página do serviço (Spotlight Lateral) no emulador de TV: entrada, Top 10, fileiras, voltar às recomendações, abas Filmes/Séries.
Fotos, textos da tela (uiautomator), tempo do foco até a informação e a imagem (logcat GFPERF), quadros (gfxinfo), memória, crashes.
Uso: percurso.py APK SAIDA"""
import subprocess, sys, re, time, os, xml.etree.ElementTree as ET, json
PKG = 'io.github.gabrielxyz404.gabiflix'
apk, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
def sh(*a, timeout=120): return subprocess.run(['adb'] + list(a), capture_output=True, timeout=timeout).stdout
def key(*k): sh('shell', 'input', 'keyevent', *k)
def shot(n): open(f'{out}/{n}.png', 'wb').write(sh('exec-out', 'screencap', '-p'))
def dump():
    for _ in range(3):
        o = sh('exec-out', 'uiautomator', 'dump', '/dev/tty').decode('utf8', 'ignore')
        i = o.find('<?xml'); j = o.rfind('</hierarchy>')
        if i >= 0 and j > 0:
            try: return ET.fromstring(o[i:j + 12])
            except Exception: pass
        time.sleep(0.3)
    return None
def estado():
    r = dump()
    if r is None: return {}
    foco = None; textos = []
    for n in r.iter('node'):
        if n.get('package') != PKG: continue
        if n.get('text'): textos.append(n.get('text'))
        if n.get('focused') == 'true' and foco is None: foco = n.get('text') or n.get('class')
    return dict(foco=foco, textos=textos[:14])
def gfx():
    t = sh('shell', 'dumpsys', 'gfxinfo', PKG).decode('utf8', 'ignore')
    g = lambda p: (re.search(p, t) or [None, ''])[1]
    return dict(frames=g(r'Total frames rendered: (\d+)'), lentos=g(r'Janky frames: (\d+)'), p50=g(r'50th percentile: (\d+)ms'), p90=g(r'90th percentile: (\d+)ms'), p99=g(r'99th percentile: (\d+)ms'))
def mem():
    t = sh('shell', 'dumpsys', 'meminfo', PKG).decode('utf8', 'ignore'); r = {}
    for k in ('TOTAL PSS', 'Java Heap', 'Native Heap'):
        m = re.search(k + r':?\s+(\d+)', t)
        if m: r[k] = int(m.group(1))
    return r
def mark(t): sh('shell', 'log -t GFPERF mark:' + t)

sh('root'); time.sleep(3)
sh('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh('shell', 'settings', 'put', 'global', s, '1')
if b'Success' not in sh('install', '-r', '-d', apk):
    sh('uninstall', PKG); print(sh('install', '-r', apk))
sh('shell', 'pm', 'clear', PKG)
sh('logcat', '-G', '16M'); sh('logcat', '-c')
res = dict(passos=[], gfx={}, mem={})

def home():
    sh('shell', 'am', 'force-stop', PKG); time.sleep(2)
    sh('shell', 'am', 'start', '-n', PKG + '/.tv.TvHomeActivity'); time.sleep(14)
def passo(svc, nome, *teclas, espera=1.8, foto=True):
    mark(f'{svc}-{nome}')
    if teclas: key(*teclas)
    time.sleep(espera)
    if foto: shot(f'{svc}-{nome}')
    e = estado(); e.update(svc=svc, passo=nome); res['passos'].append(e)

for svc, idx in (('netflix', 0), ('hbo', 3), ('globoplay', 6)):
    home()
    for _ in range(idx): key('DPAD_RIGHT'); time.sleep(0.4)
    key('DPAD_CENTER'); time.sleep(14)
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
    passo(svc, '01-entrada')                         # recomendações, foco no "Ver"
    passo(svc, '02-fila1-item1', 'DPAD_DOWN')        # primeira fileira (Top 10 onde existir), primeiro título
    passo(svc, '03-fila1-item2', 'DPAD_RIGHT', foto=False)
    passo(svc, '04-fila1-item3', 'DPAD_RIGHT', foto=False)
    passo(svc, '05-fila1-item4', 'DPAD_RIGHT', foto=False)
    passo(svc, '06-fila1-item5', 'DPAD_RIGHT')
    passo(svc, '07-fila2', 'DPAD_DOWN')              # uma fileira abaixo: a ativa sobe para junto da área fixa
    passo(svc, '08-fila3', 'DPAD_DOWN')
    passo(svc, '09-fila2-de-volta', 'DPAD_UP', foto=False)
    passo(svc, '10-fila1-de-volta', 'DPAD_UP', foto=False)
    passo(svc, '11-recomendacoes', 'DPAD_UP')        # volta aos botões e à recomendação
    # rajada: segurar o botão para a direita numa fileira e parar (só a última troca deve aparecer)
    key('DPAD_DOWN'); time.sleep(1.5)
    mark(f'{svc}-rajada-ini'); key(*(['DPAD_RIGHT'] * 10)); time.sleep(1.6); mark(f'{svc}-rajada-fim')
    shot(f'{svc}-12-rajada'); e = estado(); e.update(svc=svc, passo='12-rajada'); res['passos'].append(e)
    res['gfx'][svc] = gfx(); res['mem'][svc] = mem()
    if svc != 'globoplay':
        # abas Filmes / Séries: a mesma área fixa, a grade rola por baixo
        key('DPAD_UP'); time.sleep(1); key('DPAD_UP'); time.sleep(1)
        key('DPAD_RIGHT'); time.sleep(0.8); key('DPAD_CENTER'); time.sleep(7)
        passo(svc, '13-filmes-aba')
        passo(svc, '14-filmes-item1', 'DPAD_DOWN')
        passo(svc, '15-filmes-item4', 'DPAD_RIGHT', 'DPAD_RIGHT', 'DPAD_RIGHT')
        passo(svc, '16-filmes-linha3', 'DPAD_DOWN', 'DPAD_DOWN', espera=2.2)
        passo(svc, '17-filmes-sobe', 'DPAD_UP', 'DPAD_UP', 'DPAD_UP', 'DPAD_UP', foto=False)

# tempos: do foco à informação e à imagem
linhas = sh('logcat', '-d', '-v', 'epoch', '-s', 'GFPERF').decode('utf8', 'ignore').splitlines()
ev = []
for l in linhas:
    m = re.match(r'\s*([\d.]+)\s+\d+\s+\d+\s+\w\s+GFPERF\s*:\s*(.*)$', l)
    if m: ev.append((float(m.group(1)), m.group(2)))
info, arte = [], []
for i, (t, msg) in enumerate(ev):
    if not msg.startswith('spot-focus|'): continue
    nome = msg.split('|', 1)[1]
    ti = ta = None; ds = None
    for t2, m2 in ev[i + 1:i + 40]:
        if m2.startswith('spot-focus|'): break
        if m2 == 'spot-info|' + nome and ti is None: ti = t2
        if m2.startswith('spot-art|' + nome + '|') and ta is None: ta = t2; ds = m2.split('|')[2]
    if ti is not None: info.append(round((ti - t) * 1000))
    if ta is not None: arte.append(dict(ms=round((ta - t) * 1000), de=ds))
res['focoAteInfoMs'] = info
res['focoAteImagemMs'] = arte
res['focos'] = sum(1 for _, m in ev if m.startswith('spot-focus|'))
res['infosDesenhadas'] = sum(1 for _, m in ev if m.startswith('spot-info|'))
fatais = [l for l in sh('logcat', '-d', '-v', 'epoch').decode('utf8', 'ignore').splitlines() if re.search(r'FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr', l)]
res['fatais'] = fatais[:20]
open(f'{out}/crash.txt', 'wb').write(sh('logcat', '-d', '-b', 'crash'))
open(f'{out}/gfperf.txt', 'w').write('\n'.join(linhas))
json.dump(res, open(f'{out}/resultado.json', 'w'), ensure_ascii=False, indent=1)
print(json.dumps(dict(info=info, arte=arte, gfx=res['gfx'], mem=res['mem'], fatais=len(fatais), focos=res['focos'], infos=res['infosDesenhadas']), ensure_ascii=False, indent=1))
