#!/usr/bin/env python3
"""Prova do Trailer na TV (emulador, controle por adb): ficha com o botão focado, trailer a tocar (eventos do IFrame API no logcat, marcador GFTRAILER),
barra depois de uma tecla, pausa, +/-10 s, Voltar para a ficha; série; título sem trailer; reserva com código inválido; reserva por falta de rede (se o emulador aplicar o proxy).
Uso: prova.py APK SAIDA"""
import subprocess, sys, re, time, os, json, xml.etree.ElementTree as ET
PKG = 'io.github.gabrielxyz404.gabiflix'
apk, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
MOCK = 'http://10.0.2.2:8300/'
res = dict(cenarios={}, verificacoes=[])
def sh(*a, timeout=120):
    try: return subprocess.run(['adb'] + list(a), capture_output=True, timeout=timeout).stdout
    except Exception: return b''
def key(*k): sh('shell', 'input', 'keyevent', *k)
def shot(name):
    for _ in range(3):
        b = sh('exec-out', 'screencap', '-p')
        if len(b) > 5000: open(f'{out}/{name}.png', 'wb').write(b); return
        time.sleep(0.5)
def dump():
    for _ in range(3):
        o = sh('exec-out', 'uiautomator', 'dump', '/dev/tty').decode('utf8', 'ignore')
        i = o.find('<?xml'); j = o.rfind('</hierarchy>')
        if i >= 0 and j > 0:
            try: return ET.fromstring(o[i:j + 12])
            except Exception: pass
        time.sleep(0.4)
    return None
def texts(root):
    return [n.get('text') for n in root.iter('node') if n.get('text')] if root is not None else []
def focused_text(root):
    if root is None: return ''
    for n in root.iter('node'):
        if n.get('focused') == 'true' and n.get('package') == PKG:
            return ' '.join([n.get('text') or ''] + [d.get('text') or '' for d in n.iter('node')]).strip()
    return ''
def is_btn(t): return bool(t) and (t.strip() == 'Trailer' or ('▷' in t and 'Trailer' in t))        # o botão (e não um título que tenha a palavra Trailer)
LOGN = [0]   # linhas vistas desde o último "logcat -c": um adb que devolve menos linhas do que já vimos é um falso vazio e repete-se
def log():
    t = ''
    for _ in range(5):
        t = sh('logcat', '-d', '-s', 'GFTRAILER').decode('utf8', 'ignore')
        n = len(t.splitlines())
        if n >= LOGN[0]: LOGN[0] = n; return t
        time.sleep(0.6)
    return t
def espera(rx, t=30, desde=0):
    t0 = time.time()
    while time.time() - t0 < t:
        L = log().splitlines()[desde:]
        for l in L:
            if re.search(rx, l): return l
        time.sleep(0.4)
    return None
def n_linhas(): return len(log().splitlines())
T0 = time.time()
def check(nome, ok, extra='', info=False):
    res['verificacoes'].append(dict(nome=nome, ok=bool(ok) or info, extra=('[INFO, não obrigatório] ' if info else '') + extra, resultado=bool(ok))); print(('OK   ' if ok else ('INFO ' if info else 'FALHA')), nome, extra, flush=True)
    with open(f'{out}/resumo.md', 'w') as w:
        w.write(f"WebView: {res.get('webview')}\n\n")
        for v in res['verificacoes']: w.write(f"- {'OK' if v.get('resultado', v['ok']) else ('INFO' if v['ok'] else 'FALHA')}: {v['nome']} {v['extra'][:160]}\n")
    return ok
def fatais():
    return [l for l in sh('logcat', '-d').decode('utf8', 'ignore').splitlines() if re.search(r'FATAL EXCEPTION|Fatal signal|ANR in|am_crash|am_anr', l)]

# ---- preparação ----
sh('root'); time.sleep(3)
sh('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh('shell', 'settings', 'put', 'global', s, '0')
if b'Success' not in sh('install', '-r', '-d', apk): sh('uninstall', PKG); print(sh('install', '-r', apk))
sh('shell', 'pm', 'clear', PKG)
sh('logcat', '-G', '16M')
wv = sh('shell', 'dumpsys', 'webviewupdate').decode('utf8', 'ignore')
res['webview'] = (re.search(r'Current WebView package \(name, version\): \(([^)]*)\)', wv) or [None, wv[:200]])[1]
print('webview:', res['webview'])
open(f'{out}/sistema.txt', 'w').write(sh('shell', 'getprop', 'ro.build.version.sdk').decode() + sh('shell', 'getprop', 'ro.product.cpu.abi').decode() + wv)

VAR = {}   # variante do player em uso (só nos testes: base da página, servidor, script da API)
def abrir(meta, api=True, tentativas=3):
    """abre a ficha; se o launcher tirar a app do ecrã ou não chegar o meta, tenta de novo (até 3x). Devolve (ok, linha do marcador do botão)"""
    arg = f"--es gfTestApi {MOCK} " if api else ''
    arg += ''.join(f"--es {k} '{VAR.get(k, '')}' " for k in ('gfTrailerBase', 'gfTrailerHost', 'gfTrailerApi', 'gfTrailerNoExternal'))
    open('/tmp/go.sh', 'w', encoding='utf-8').write(f"am start -n {PKG}/.tv.TvHomeActivity {arg}--es gfTestMeta '{json.dumps(meta, ensure_ascii=False)}'\n")
    sh('push', '/tmp/go.sh', '/data/local/tmp/go.sh')
    for t in range(1, tentativas + 1):
        sh('shell', 'am', 'force-stop', PKG); time.sleep(2); sh('logcat', '-c'); LOGN[0] = 0
        sh('shell', 'sh', '/data/local/tmp/go.sh')
        l = espera(r'botao trailer visivel|sem trailer: botao ausente', 45)
        if l: time.sleep(1.5); return True, l
        print(f'  tentativa {t}: a ficha não chegou; a repetir', flush=True); shot(f'tentativa-falhou-{t}')
        print('  adb:', sh('get-state').decode().strip(), '| devices:', sh('devices').decode().replace('\n', ' ')[:120], '| system_server:', sh('shell', 'pidof', 'system_server').decode().strip(), flush=True)
        open(f'{out}/diag-{t}.txt', 'w').write(sh('logcat', '-d', '-b', 'crash').decode('utf8', 'ignore')[-3000:] + sh('logcat', '-d', '-t', '120').decode('utf8', 'ignore'))
    return False, None

def foco_no_trailer(max_down=6):
    for _ in range(max_down):
        r = dump()
        if is_btn(focused_text(r)): return True
        key('DPAD_RIGHT'); time.sleep(0.7)      # ficha nova: faixa horizontal de botões
    return is_btn(focused_text(dump()))

def trailer_tocar(nome, completo, sim=True):
    """ficha -> foca Trailer -> OK -> toca -> (completo: barra, pausa, +-10 s) -> Voltar -> ficha"""
    VAR.clear()
    if sim: VAR.update(SIM)
    ok, l = abrir(METAS[nome]['meta'])
    check(f'{nome}: ficha abriu com o botão', ok and 'visivel' in (l or ''), l or '')
    time.sleep(1)
    shot(f'{nome}-1-ficha')
    achou = foco_no_trailer()
    check(f'{nome}: o botão Trailer recebe o foco do D-pad', achou)
    time.sleep(0.8); shot(f'{nome}-2-ficha-botao-focado')
    mark = n_linhas()
    key('DPAD_CENTER')
    pl = espera(r'state=PLAYING', 40, mark)
    ac = log().splitlines()[mark:]
    check(f'{nome}: o IFrame API chega a PLAYING', pl is not None, (pl or '')[-60:], info=not sim)
    if pl is None:
        shot(f'{nome}-3-trailer-nao-tocou'); res['cenarios'][nome] = dict(log=ac[-40:]); key('BACK'); time.sleep(2); return False
    # espera a barra do arranque desaparecer (3 s) antes de carregar em teclas: assim as teclas seguintes são as do teste
    esp = espera(r'barra escondida', 10, mark)
    time.sleep(1.5); shot(f'{nome}-3-trailer-a-tocar')       # sem barra
    tempos = [float(m.group(1)) for l in log().splitlines()[mark:] for m in [re.search(r' time=([\d.]+) dur=', l)] if m]
    check(f'{nome}: currentTime avança' + ('' if sim else ' (YouTube real)'), len(tempos) >= 2 and tempos[-1] > tempos[0] + 1, f'amostras={tempos[:6]}')
    if completo:
        m2 = n_linhas()
        key('DPAD_RIGHT'); vis = espera(r'barra visivel', 4, m2)
        if vis is None:     # a tecla pode perder-se (visto na API 35): regista e repete uma vez
            res.setdefault('teclas_repetidas', []).append(nome); print('  tecla DPAD_RIGHT sem efeito; a repetir', flush=True)
            key('DPAD_RIGHT'); vis = espera(r'barra visivel', 4, m2)
        if vis is None:     # outra origem da tecla (D-pad em vez de teclado)
            sh('shell', 'input', 'dpad', 'keyevent', 'DPAD_RIGHT'); vis = espera(r'barra visivel', 4, m2)
            if vis: res['dpad_right_so_pela_origem_dpad'] = nome
        if vis is None:     # no emulador de API 35 o DPAD_RIGHT nem chega à app (CENTER e LEFT chegam): o mesmo comando pela tecla de avanço rápido do controle
            res['dpad_right_perdido'] = nome; print('  DPAD_RIGHT nunca chegou à app; a usar MEDIA_FAST_FORWARD (o mesmo +10 s)', flush=True)
            key('MEDIA_FAST_FORWARD'); vis = espera(r'barra visivel', 4, m2)
        time.sleep(0.4); shot(f'{nome}-4-barra-visivel')
        L = log().splitlines()[m2:]
        check(f'{nome}: tecla mostra a barra e faz +10 s', any('barra visivel' in x for x in L) and any('seek +10' in x for x in L))
        esc = espera(r'barra escondida', 6, m2)
        check(f'{nome}: a barra desaparece sozinha (~3 s)', esc is not None)
        m3 = n_linhas(); key('DPAD_CENTER'); pa = espera(r'state=PAUSED', 10, m3)
        check(f'{nome}: OK pausa', pa is not None); time.sleep(0.6); shot(f'{nome}-5-pausado')
        m4 = n_linhas(); key('DPAD_CENTER'); rs = espera(r'state=PLAYING', 8, m4)
        check(f'{nome}: OK retoma', rs is not None)
        m5 = n_linhas(); key('DPAD_LEFT'); time.sleep(1.2)
        check(f'{nome}: esquerda faz -10 s', any('seek -10' in x for x in log().splitlines()[m5:]))
        time.sleep(4)
    m6 = n_linhas(); key('BACK')
    lib = espera(r'webview libertado', 10, m6)
    check(f'{nome}: Voltar fecha e liberta o WebView', lib is not None)
    time.sleep(1.5); shot(f'{nome}-6-ficha-depois-voltar')
    r = dump()
    check(f'{nome}: depois do Voltar a ficha volta com o foco no Trailer', is_btn(focused_text(r)) and any(re.search('Ver|Temporada|Continuar', t or '') for t in texts(r)), focused_text(r))
    res['cenarios'][nome] = dict(estados=[x for x in ac if 'state=' in x][:12], tempos=tempos, log=[x[-130:] for x in log().splitlines()[mark:] if 'console' not in x][:60])
    if not all(v['ok'] for v in res['verificacoes'] if v['nome'].startswith(nome + ':')):
        res['cenarios'][nome]['janela'] = (re.search(r'mCurrentFocus=.*', sh('shell', 'dumpsys', 'window').decode('utf8', 'ignore')) or [''])[0][:200]
    return True

METAS = {
    'filme': dict(meta=dict(id='tt0816692', type='movie', name='Interstellar')),
    'serie': dict(meta=dict(id='tt0903747', type='series', name='Breaking Bad')),
    'sem-trailer': dict(meta=dict(id='tt9999001', type='movie', name='Filme Sem Trailer')),
    'serie-sem-trailer': dict(meta=dict(id='tt9999004', type='series', name='Série Sem Trailer')),
    'invalido': dict(meta=dict(id='tt9999002', type='movie', name='Trailer Inválido')),
    'source': dict(meta=dict(id='tt9999003', type='movie', name='Trailer Pelo Source')),
}

SIM = {'gfTrailerBase': MOCK, 'gfTrailerApi': MOCK + 'stub/iframe_api.js', 'gfTrailerNoExternal': '1'}
# 1) com a IFrame API SIMULADA (o runner do GitHub não consegue tocar o YouTube a sério: ver "real" mais abaixo): o caminho todo da app
trailer_tocar('filme', True)
trailer_tocar('serie', False)
trailer_tocar('source', False)
# 1b) Cinemeta REAL (sem o servidor de mentira): a ficha de tt0816692 tem o botão com o código do trailer real
VAR.clear(); VAR.update({'gfTrailerNoExternal': '1'})
ok, l = abrir(dict(id='tt0816692', type='movie', name='Interstellar'), api=False)
res['cinemeta_real'] = l
check('Cinemeta real: a ficha de tt0816692 mostra o botão Trailer', ok and 'visivel' in (l or ''), l or '')
shot('real-1-ficha')
def tentar_youtube(rotulo, variante, meta=None, api=True):
    """YouTube de verdade (informativo): carrega no botão e regista o que o IFrame API diz"""
    VAR.clear(); VAR.update(variante); VAR['gfTrailerNoExternal'] = '1'
    ok, l = abrir(meta or METAS['filme']['meta'], api=api)
    if not (ok and 'visivel' in (l or '') and foco_no_trailer()): check(f'{rotulo}: ficha com o botão', False, info=True); return
    shot(f'{rotulo}-0-botao-focado'); mk = n_linhas(); key('DPAD_CENTER')
    ev = espera(r'state=PLAYING|erro do player codigo=\d+|falhou: ', 30, mk)
    msgs = [x[-150:] for x in log().splitlines()[mk:] if 'msg ' in x][:3]
    check(f'{rotulo}: YouTube de verdade toca', ev is not None and 'PLAYING' in ev, (ev or 'sem evento')[-60:] + ' ' + ' '.join(msgs), info=True)
    if ev and 'PLAYING' in ev: time.sleep(6); shot(f'{rotulo}-1-a-tocar')
    else: shot(f'{rotulo}-1-erro')
    key('BACK'); time.sleep(2)
tentar_youtube('real-cinemeta', {}, dict(id='tt0816692', type='movie', name='Interstellar'), api=False)
tentar_youtube('real-mock-bbb', {})
tentar_youtube('real-mock-bbb-nocookie-host', {'gfTrailerHost': 'https://www.youtube-nocookie.com'})
tentar_youtube('real-mock-bbb-nocookie-base', {'gfTrailerBase': 'https://www.youtube-nocookie.com', 'gfTrailerHost': 'https://www.youtube-nocookie.com'})
VAR.clear()
# 3) sem trailer: o botão não existe e o foco nunca lá chega
for nome in ('sem-trailer', 'serie-sem-trailer'):
    ok, l = abrir(METAS[nome]['meta'])
    check(f'{nome}: ficha abriu e o botão está ausente', ok and 'sem trailer' in (l or ''), l or '')
    seen = set()
    for _ in range(6):
        r = dump(); seen.add(focused_text(r)); key('DPAD_DOWN'); time.sleep(0.5)
    check(f'{nome}: o botão Trailer não existe no ecrã nem recebe o foco', not any(is_btn(t) for t in seen) and not any(is_btn(t) for t in texts(dump())), str(sorted(seen))[:200])
    shot(f'{nome}-ficha')

def reserva(rotulo, nome, esperado_app):
    """carrega Trailer num título cujo player vai falhar e vê a reserva: com a app do YouTube (abre-a) ou sem ela (mensagem e fecha)"""
    ok, l = abrir(METAS[nome]['meta'])
    if not (ok and 'visivel' in (l or '') and foco_no_trailer()):
        check(f'{rotulo}: ficha com o botão', False); return
    mk = n_linhas(); t0 = time.time(); key('DPAD_CENTER')
    fb = espera(r'fallback=', 40, mk); dt = round(time.time() - t0, 1)
    ln = [x[-120:] for x in log().splitlines()[mk:] if 'console' not in x]
    res['cenarios'][rotulo] = dict(segundos=dt, log=ln[:10])
    check(f'{rotulo}: a reserva corre ({dt}s)', fb is not None, ' | '.join(ln[-4:])[:300])
    shot(f'{rotulo}-1')
    if esperado_app:
        check(f'{rotulo}: abriu a app do YouTube', fb is not None and 'app do YouTube' in fb, fb or '')
        time.sleep(3); shot(f'{rotulo}-2-app-youtube')
        top = sh('shell', 'dumpsys', 'activity', 'activities').decode('utf8', 'ignore')
        res['cenarios'][rotulo]['topo'] = (re.search(r'topResumedActivity=.*', top) or re.search(r'mResumedActivity.*', top) or [''])[0][:160]
        sh('shell', 'am', 'force-stop', 'com.google.android.youtube')
    else:
        check(f'{rotulo}: sem app do YouTube mostra "Trailer indisponível"', fb is not None and 'nenhum' in fb, fb or '')
        time.sleep(0.3); shot(f'{rotulo}-1b-mensagem'); time.sleep(3.5)
        r = dump()
        check(f'{rotulo}: fecha e volta à ficha (foco no Trailer)', is_btn(focused_text(r)) and any(re.search('Ver|Temporada|Continuar', t or '') for t in texts(r)), focused_text(r))
        shot(f'{rotulo}-2-ficha-depois')

# 4) reserva com código inválido: primeiro SEM app do YouTube (mensagem), depois COM a app (abre-a)
VAR.clear(); VAR['gfTrailerNoExternal'] = '1'
reserva('invalido-sem-app', 'invalido', False)
# 5) reserva por falta de arranque em ~8 s: o script da API não faz nada (data:), por isso nenhum evento chega
VAR['gfTrailerApi'] = 'data:text/javascript,'
reserva('timeout-8s-sem-app', 'filme', False)
VAR.pop('gfTrailerNoExternal', None)
reserva('timeout-8s-com-app', 'filme', True)
VAR.pop('gfTrailerApi', None)
reserva('invalido-com-app', 'invalido', True)
# 6) contraprova (informativa): a página com base no próprio youtube.com é recusada pelo YouTube (erro 152)
VAR['gfTrailerBase'] = 'https://www.youtube.com'; VAR['gfTrailerNoExternal'] = '1'
ok, l = abrir(METAS['filme']['meta'])
if ok and foco_no_trailer():
    mk = n_linhas(); key('DPAD_CENTER'); ev = espera(r'state=PLAYING|erro do player codigo=\d+|falhou: ', 30, mk)
    res['contraprova_base_youtube'] = (ev or 'sem evento')[-80:]; print('contraprova base=youtube.com:', res['contraprova_base_youtube'])
    time.sleep(3); key('BACK'); time.sleep(2)

f = fatais()
check('nenhuma queda/ANR no logcat', not f, '; '.join(f[:3])[:300])
open(f'{out}/logcat-gftrailer.txt', 'w').write(log())
open(f'{out}/fatais.txt', 'w').write('\n'.join(f))
res['falhas'] = [v['nome'] for v in res['verificacoes'] if not v['ok']]
json.dump(res, open(f'{out}/resultado.json', 'w'), ensure_ascii=False, indent=1)
with open(f'{out}/resumo.md', 'w') as w:
    w.write(f"WebView: {res['webview']}\n\n")
    for v in res['verificacoes']: w.write(f"- {'OK' if v.get('resultado', v['ok']) else ('INFO' if v['ok'] else 'FALHA')}: {v['nome']} {v['extra'][:160]}\n")
print('FALHAS:', res['falhas'])
sys.exit(1 if res['falhas'] else 0)
