#!/usr/bin/env python3
"""Abrir a ficha "a quente" (app já aberta), ABAB no mesmo emulador: rondas alternadas antes/depois (a ordem troca a cada ronda), cada uma com a app reinstalada,
arrancada uma vez e N aberturas seguidas. Reporta mediana e p90 do tempo até à ficha aparecer (Displayed) e até os dados estarem prontos.
Uso: abab.py APK_ANTES APK_DEPOIS SAIDA   (RONDAS e N por variáveis de ambiente; RAPIDO=1 encurta)"""
import sys, os, json, time, re, statistics
from comum import *
antes, depois, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
RAPIDO = os.environ.get('RAPIDO') == '1'
RONDAS = int(os.environ.get('RONDAS', 2 if RAPIDO else 4)); N = int(os.environ.get('N', 4 if RAPIDO else 6))
os.makedirs(OUT, exist_ok=True)
M = dict(id='tt1000001', type='movie', name='Runner')
LIB = {'tt1000001': {'type': 'movie', 'name': 'Runner', 'poster': MOCK + 'img/poster-1.jpg', 'removed': True, 'temp': False, 'state': {'timeOffset': 3660000, 'duration': 5880000, 'lastWatched': '2026-12-01T20:00:00.000Z', 'video_id': None, 'timesWatched': 0, 'flaggedWatched': 0}}}
R = {'antes': dict(exibida=[], dados=[], fila=[]), 'depois': dict(exibida=[], dados=[], fila=[]), 'ordem': [], 'erros': []}
def pct(l, p):
    if not l: return None
    l = sorted(l); k = (len(l) - 1) * p / 100.0; i = int(k); j = min(i + 1, len(l) - 1)
    return round(l[i] + (l[j] - l[i]) * (k - i))
def tempos():
    L = logcat()
    mk = [ts(l) for l in L.splitlines() if 'GFMARK' in l]
    m = re.search(r'Displayed io\.github\.gabrielxyz404\.gabiflix/\.tv\.TvDetailActivity: \+(?:(\d+)s)?(\d+)ms', L)
    pr = [ts(l) for l in L.splitlines() if 'detalhe: meta pronta' in l and mk and ts(l) >= mk[0]]
    fi = [ts(l) for l in L.splitlines() if 'semelhantes n=' in l and mk and ts(l) >= mk[0]]     # a fila Semelhantes montada (a mesma linha nas duas versões)
    return (int(m.group(1) or 0) * 1000 + int(m.group(2)) if m else None), (round((pr[0] - mk[0]) * 1000) if mk and pr else None), (round((fi[0] - mk[0]) * 1000) if mk and fi else None)
sh('root'); time.sleep(3)
for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh('shell', 'settings', 'put', 'global', s, '1')
open('/tmp/go.sh', 'w', encoding='utf-8').write(go_script(M, LIB, 'netflix')); sh('push', '/tmp/go.sh', '/data/local/tmp/go.sh')
for r in range(RONDAS):
    ordem = ['antes', 'depois'] if r % 2 == 0 else ['depois', 'antes']       # ABAB
    for rot in ordem:
        apk = antes if rot == 'antes' else depois
        R['ordem'].append(f'{r}:{rot}')
        if b'Success' not in sh('install', '-r', '-d', apk): R['erros'].append(f'instalar {rot}'); continue
        sh('shell', 'pm', 'clear', PKG); sh('shell', 'am', 'force-stop', PKG); time.sleep(2)
        sh('shell', 'sh', '/data/local/tmp/go.sh'); time.sleep(10)          # arranque frio: aquece o processo (não conta)
        for i in range(N):
            sh('logcat', '-c'); sh('shell', 'log', '-t', 'GFMARK', 'abrir')
            sh('shell', 'sh', '/data/local/tmp/go.sh'); time.sleep(5)
            e, d, fl = tempos(); print(f'ronda {r} {rot} #{i}: Displayed {e} ms, dados {d} ms, fila Semelhantes {fl} ms', flush=True)
            if fl: R[rot]['fila'].append(fl)
            if e: R[rot]['exibida'].append(e)
            if d: R[rot]['dados'].append(d)
            key('BACK'); time.sleep(1.0); key('BACK'); time.sleep(1.5)
    json.dump(R, open(f'{OUT}/abab.json', 'w'), ensure_ascii=False, indent=1)
L = ['| medida (a quente, ABAB) | antes | depois | variação da mediana |', '|---|---|---|---|']
for nome, k in (('ficha exibida', 'exibida'), ('dados prontos', 'dados'), ('fila Semelhantes montada (do toque)', 'fila')):
    a, d = R['antes'][k], R['depois'][k]
    ma, md = (round(statistics.median(a)) if a else None), (round(statistics.median(d)) if d else None)
    var = f'{md - ma:+} ms ({100 * (md - ma) / ma:+.1f} %)' if ma and md else ''
    L.append(f'| {nome}: mediana / p90 / n | {ma} / {pct(a, 90)} / {len(a)} ms | {md} / {pct(d, 90)} / {len(d)} ms | {var} |')
open(f'{OUT}/abab.md', 'w').write('\n'.join(L) + '\n'); print('\n'.join(L))
json.dump(R, open(f'{OUT}/abab.json', 'w'), ensure_ascii=False, indent=1)
