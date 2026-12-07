"""Ajudas comuns da prova e das medições da ficha da TV (emulador Android TV, controle por adb). Nada aqui toca em chaves de addons: o addon é o servidor de mentira (mock.py)."""
import subprocess, re, time, os, json, urllib.request, xml.etree.ElementTree as ET
PKG = 'io.github.gabrielxyz404.gabiflix'
MOCK = 'http://10.0.2.2:8300/'
SIM = {'gfTrailerBase': MOCK, 'gfTrailerApi': MOCK + 'stub/iframe_api.js', 'gfTrailerNoExternal': '1'}   # a IFrame API de mentira (o runner não toca o YouTube a sério)

def sh(*a, timeout=120):
    try: return subprocess.run(['adb'] + list(a), capture_output=True, timeout=timeout).stdout
    except Exception: return b''
def shs(*a, timeout=120): return sh(*a, timeout=timeout).decode('utf8', 'ignore')
def key(k): sh('shell', 'input', 'keyevent', k)
def shot(out, name):
    for _ in range(3):
        b = sh('exec-out', 'screencap', '-p')
        if len(b) > 5000: open(f'{out}/{name}.png', 'wb').write(b); return True
        time.sleep(0.5)
    return False
def dump():
    for _ in range(3):
        o = sh('exec-out', 'uiautomator', 'dump', '/dev/tty').decode('utf8', 'ignore')
        i = o.find('<?xml'); j = o.rfind('</hierarchy>')
        if i >= 0 and j > 0:
            try: return ET.fromstring(o[i:j + 12])
            except Exception: pass
        time.sleep(0.4)
    return None
def bounds(n):
    m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', '') or '')
    return tuple(map(int, m.groups())) if m else None
def texts(root):
    return [n.get('text') for n in root.iter('node') if n.get('text')] if root is not None else []
def focused(root):
    """o nó com foco da app: texto (dele e dos filhos), caixa e classe"""
    if root is None: return None
    for n in root.iter('node'):
        if n.get('focused') == 'true' and n.get('package') == PKG:
            sub = [n.get('text') or ''] + [d.get('text') or '' for d in n.iter('node') if d is not n]
            return dict(text=' | '.join(t for t in sub if t), bounds=bounds(n), cls=n.get('class'))
    return None
def mock_log():
    try: return json.loads(urllib.request.urlopen('http://127.0.0.1:8300/_log', timeout=5).read())
    except Exception: return []
def resumed():
    t = shs('shell', 'dumpsys', 'activity', 'activities')
    m = re.search(r'(?:topResumedActivity|mResumedActivity)[^\n]*?(\S+/\S+)', t)
    return m.group(1) if m else ''
def logcat(*tags):
    return shs('logcat', '-d', '-v', 'epoch', *tags)
def ts(line):
    m = re.match(r'\s*(\d+\.\d+)', line); return float(m.group(1)) if m else 0.0

def prepara(apk, anim='1'):
    sh('root'); time.sleep(3)
    sh('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
    for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh('shell', 'settings', 'put', 'global', s, anim)
    if b'Success' not in sh('install', '-r', '-d', apk): sh('uninstall', PKG); print(sh('install', '-r', apk))
    sh('shell', 'pm', 'clear', PKG)
    sh('logcat', '-G', '16M')

def go_script(meta, lib=None, service=None, sim=False):
    extra = f"--ez gfPerf true --es gfTestApi {MOCK} --es gfTestMeta '{json.dumps(meta, ensure_ascii=False)}' "
    if lib: extra += f"--es gfTestLib '{json.dumps(lib, ensure_ascii=False)}' "
    if service: extra += f"--es gfTestService {service} "
    if sim: extra += ''.join(f"--es {k} '{v}' " for k, v in SIM.items())
    return f"am start -n {PKG}/.tv.TvHomeActivity {extra}\n"

def lancar(out, meta, lib=None, service=None, sim=False, tentativas=3, espera=45, depois=3.0, marca=False):
    """abre a ficha (via Início de teste); se não chegar (o launcher tirou a app do ecrã, falha de arranque), repete até 3x. True se a meta chegou"""
    open('/tmp/go.sh', 'w', encoding='utf-8').write(go_script(meta, lib, service, sim))
    sh('push', '/tmp/go.sh', '/data/local/tmp/go.sh')
    for t in range(1, tentativas + 1):
        if 'ok' not in shs('shell', 'echo', 'ok', timeout=20):
            print('  o emulador não responde ao adb', flush=True); return False
        sh('shell', 'am', 'force-stop', PKG); time.sleep(2)
        sh('shell', 'input', 'keyevent', 'KEYCODE_DPAD_RIGHT')     # um emulador recém-arrancado está em "modo de toque" (nenhuma vista aceita foco até uma tecla de navegação); o Fire TV não tem ecrã tátil e nunca está
        sh('logcat', '-c')
        if marca: sh('shell', 'log', '-t', 'GFMARK', 'abrir')
        sh('shell', 'sh', '/data/local/tmp/go.sh')
        t0 = time.time()
        while time.time() - t0 < espera:
            if 'detalhe: meta pronta' in shs('logcat', '-d', '-s', 'GFPERF'): time.sleep(depois); return True
            time.sleep(0.5)
        print(f'  tentativa {t}: a ficha não chegou; a repetir', flush=True); shot(out, f'tentativa-falhou-{t}')
        open(f'{out}/diag-{t}.txt', 'w').write(shs('logcat', '-d', '-b', 'crash')[-3000:] + shs('logcat', '-d', '-t', '120'))
    return False

def fatais():
    return [l for l in shs('logcat', '-d').splitlines() if re.search(r'FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr', l)]
