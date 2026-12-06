#!/usr/bin/env python3
"""Métricas antes/depois de abrir a ficha na TV (emulador de pouca RAM, como o Fire TV Stick 4K Max): tempo até à ficha aparecer (Displayed) e até os dados estarem prontos,
quadros lentos ao navegar com o controle e memória. Uso: medir.py APK ROTULO SAIDA  (RAPIDO=1 encurta)."""
import sys, os, json, time, re, statistics
from comum import *
apk, ROT, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
RAPIDO = os.environ.get('RAPIDO') == '1'
os.makedirs(OUT, exist_ok=True)
RES = dict(rotulo=ROT, frio={}, quente={}, quadros={}, memoria={}, semelhantes={}, erros=[])
def guarda(): json.dump(RES, open(f'{OUT}/metricas-{ROT}.json', 'w'), ensure_ascii=False, indent=1)
def med(l): return round(statistics.median(l)) if l else None
def say(*a): print(*a, flush=True)
M = dict(id='tt1000001', type='movie', name='Runner')
LIB = {'tt1000001': {'type': 'movie', 'name': 'Runner', 'poster': MOCK + 'img/poster-1.jpg', 'removed': True, 'temp': False, 'state': {'timeOffset': 3660000, 'duration': 5880000, 'lastWatched': '2026-12-01T20:00:00.000Z', 'video_id': None, 'timesWatched': 0, 'flaggedWatched': 0}}}
prepara(apk)

def tempos():
    L = logcat()
    mk = [ts(l) for l in L.splitlines() if 'GFMARK' in l]
    m = re.search(r'Displayed io\.github\.gabrielxyz404\.gabiflix/\.tv\.TvDetailActivity: \+(?:(\d+)s)?(\d+)ms', L)
    pr = [ts(l) for l in L.splitlines() if 'detalhe: meta pronta' in l]
    exib = int(m.group(1) or 0) * 1000 + int(m.group(2)) if m else None
    meta = round((pr[0] - mk[0]) * 1000) if mk and pr else None
    return exib, meta

def frio(n):
    open('/tmp/go.sh', 'w', encoding='utf-8').write(go_script(M, LIB, 'netflix'))
    sh('push', '/tmp/go.sh', '/data/local/tmp/go.sh')
    ex, me = [], []
    for i in range(n):
        sh('shell', 'am', 'force-stop', PKG); time.sleep(2.5); sh('logcat', '-c')
        sh('shell', 'log', '-t', 'GFMARK', 'abrir'); sh('shell', 'sh', '/data/local/tmp/go.sh'); time.sleep(9)
        e, m = tempos(); say(f'  frio {i}: Displayed {e} ms, dados prontos {m} ms')
        if e: ex.append(e)
        if m: me.append(m)
    RES['frio'] = dict(exibida_ms=ex, exibida_mediana=med(ex), dados_ms=me, dados_mediana=med(me))

def quente(n):
    """o processo já está a correr (ficha aberta uma vez); abre-se outra ficha por cima, n vezes"""
    ex, me = [], []
    for i in range(n):
        sh('logcat', '-c')
        sh('shell', 'log', '-t', 'GFMARK', 'abrir')
        sh('shell', 'sh', '/data/local/tmp/go.sh')       # sem force-stop: o processo já está quente
        time.sleep(5)
        e, m = tempos(); say(f'  quente {i}: Displayed {e} ms, dados prontos {m} ms')
        if e: ex.append(e)
        if m: me.append(m)
        key('BACK'); time.sleep(1.0); key('BACK'); time.sleep(1.5)
    RES['quente'] = dict(exibida_ms=ex, exibida_mediana=med(ex), dados_ms=me, dados_mediana=med(me))

def gfx():
    t = shs('shell', 'dumpsys', 'gfxinfo', PKG)
    g = lambda p: (re.search(p, t) or [None, ''])[1]
    return dict(quadros=int(g(r'Total frames rendered: (\d+)') or 0), lentos=int(g(r'Janky frames: (\d+)') or 0), p50=g(r'50th percentile: (\d+)ms'), p90=g(r'90th percentile: (\d+)ms'), p99=g(r'99th percentile: (\d+)ms'))

def teclas(nome, k1, k2, n, pausa=0.3):
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
    sh('shell', f"for i in $(seq 1 {n}); do input keyevent {k1}; sleep {pausa}; input keyevent {k2}; sleep {pausa}; done", timeout=300)
    time.sleep(1.5)
    g = gfx(); g['pct_lentos'] = round(100.0 * g['lentos'] / g['quadros'], 1) if g['quadros'] else None
    RES['quadros'][nome] = g; say(f'  quadros {nome}: {g}')

def fontes(n):
    """a janela das fontes: tempo até abrir (janela) e até a primeira lista (cartões/linhas) desde o toque no OK, e quadros lentos ao navegar com o controle (mesma medição nas duas versões)"""
    ja, li = [], []
    for i in range(n):
        if not lancar(OUT, M, lib=LIB, service='netflix', depois=2): RES['erros'].append('fontes: a ficha não abriu'); continue
        sh('logcat', '-c'); sh('shell', 'log', '-t', 'GFMARK', 'abrir'); key('DPAD_CENTER'); time.sleep(4)
        L = logcat().splitlines()
        mk = [ts(l) for l in L if 'GFMARK' in l]
        a = [ts(l) for l in L if 'fontes: janela aberta' in l]; b = [ts(l) for l in L if 'fontes: lista n=' in l]
        if mk and a: ja.append(round((a[0] - mk[0]) * 1000))
        if mk and b: li.append(round((b[0] - mk[0]) * 1000))
        say(f'  fontes {i}: janela {ja[-1:]} ms, lista {li[-1:]} ms')
    RES['fontes'] = dict(janela_ms=ja, janela_mediana=med(ja), lista_ms=li, lista_mediana=med(li))
    time.sleep(4)      # o Comet de mentira responde ao fim de 5 s: com todas as fontes
    teclas('fontes-vertical', 'DPAD_DOWN', 'DPAD_UP', 6 if RAPIDO else 10)
    teclas('fontes-horizontal', 'DPAD_RIGHT', 'DPAD_LEFT', 6 if RAPIDO else 10)

def semelhantes(n):
    """Semelhantes: do toque (marca) até os dados chegarem e até a fila estar montada, e depois da ficha completa; 1.a vez (dados da app apagados: sem cache) e repetida (só se fecha a app)"""
    def uma(limpar):
        if limpar: sh('shell', 'pm', 'clear', PKG)
        sh('shell', 'am', 'force-stop', PKG); time.sleep(2.5); sh('logcat', '-c')
        sh('shell', 'log', '-t', 'GFMARK', 'abrir'); sh('shell', 'sh', '/data/local/tmp/go.sh'); time.sleep(8)
        L = logcat().splitlines()
        def t(fr):
            x = [ts(l) for l in L if fr in l]; return x[0] if x else None
        mk, me, da, fi = t('GFMARK'), t('detalhe: meta pronta'), t('semelhantes: dados'), t('semelhantes n=')
        d = lambda a, b: round((a - b) * 1000) if a and b else None
        return dict(dados=d(da or fi, mk), fila=d(fi, mk), fila_apos_meta=d(fi, me), dados_apos_meta=d(da or fi, me), meta=d(me, mk))
    for nome, limpar in (('primeira', True), ('repetida', False)):
        r = []
        for i in range(n):
            x = uma(limpar and True); r.append(x); say(f'  semelhantes {nome} {i}: {x}')
        pick = lambda k: med([x[k] for x in r if x.get(k) is not None])
        RES['semelhantes'][nome] = dict(amostras=r, dados_mediana=pick('dados'), fila_mediana=pick('fila'), fila_apos_meta_mediana=pick('fila_apos_meta'), dados_apos_meta_mediana=pick('dados_apos_meta'), meta_mediana=pick('meta'))

def memoria():
    t = shs('shell', 'dumpsys', 'meminfo', PKG)
    r = {}
    for k in ('TOTAL PSS', 'Graphics', 'Java Heap', 'Native Heap'):
        m = re.search(k + r':?\s+(\d+)', t)
        if m: r[k] = int(m.group(1))
    RES['memoria'] = r; say('  memória (KB):', r)

for nome, fn in (('frio', lambda: frio(2 if RAPIDO else 4)),):
    say('==', nome)
    try: fn()
    except Exception as e: RES['erros'].append(f'{nome}: {e!r}')
    guarda()
say('== quente')
try:
    if not lancar(OUT, M, lib=LIB, service='netflix', depois=4): RES['erros'].append('a ficha não abriu para as medições')
    else:
        quente(4 if RAPIDO else 8)
        ok = lancar(OUT, M, lib=LIB, service='netflix', depois=4)
        say('== quadros ao navegar')
        # ficha antiga: coluna de botões (baixo/cima); ficha nova: faixa de botões (direita/esquerda) e, depois, a subida/descida das páginas
        antes = False      # as duas versões têm agora a mesma ficha (faixa inferior): as mesmas teclas
        teclas('botoes', 'DPAD_DOWN' if antes else 'DPAD_RIGHT', 'DPAD_UP' if antes else 'DPAD_LEFT', 6 if RAPIDO else 12)
        if not antes:
            time.sleep(1); teclas('paginas', 'DPAD_DOWN', 'DPAD_UP', 4 if RAPIDO else 8, pausa=1.0)
        memoria()
        say('== semelhantes')
        semelhantes(3 if RAPIDO else 5)
        say('== fontes')
        fontes(3 if RAPIDO else 6)
except Exception as e:
    import traceback; traceback.print_exc(); RES['erros'].append(repr(e))
RES['fatais'] = fatais()[:3]
guarda()
