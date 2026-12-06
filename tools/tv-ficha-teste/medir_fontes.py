#!/usr/bin/env python3
"""Experiência de fluidez da janela das fontes: para cada variante (bits em files/pv.txt) mede os quadros lentos ao navegar com o controle.
Uso: medir_fontes.py APK SAIDA VARIANTES(ex.: 0,1,4,63)"""
import sys, os, json, time, re
from comum import *
apk, OUT = sys.argv[1], sys.argv[2]
VARS = [int(x) for x in sys.argv[3].split(',')]
os.makedirs(OUT, exist_ok=True)
M = dict(id='tt1000001', type='movie', name='Runner')
LIB = {'tt1000001': {'type': 'movie', 'name': 'Runner', 'poster': MOCK + 'img/poster-1.jpg', 'removed': True, 'temp': False, 'state': {'timeOffset': 3660000, 'duration': 5880000, 'lastWatched': '2026-12-01T20:00:00.000Z'}}}
RES = {}
def gfx():
    t = shs('shell', 'dumpsys', 'gfxinfo', PKG)
    g = lambda p: (re.search(p, t) or [None, ''])[1]
    q = int(g(r'Total frames rendered: (\d+)') or 0); l = int(g(r'Janky frames: (\d+)') or 0)
    return dict(quadros=q, lentos=l, pct=round(100.0 * l / q, 1) if q else None, p50=g(r'50th percentile: (\d+)ms'), p90=g(r'90th percentile: (\d+)ms'), p99=g(r'99th percentile: (\d+)ms'))
def teclas(k1, k2, n, pausa=0.3):
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset')
    sh('shell', f"for i in $(seq 1 {n}); do input keyevent {k1}; sleep {pausa}; input keyevent {k2}; sleep {pausa}; done", timeout=300)
    time.sleep(1.5); return gfx()
prepara(apk)
uid = shs('shell', 'stat', '-c', '%u', f'/data/data/{PKG}').strip()
for v in VARS:
    sh('shell', f"mkdir -p /data/data/{PKG}/files; echo {v} > /data/data/{PKG}/files/pv.txt; chmod 644 /data/data/{PKG}/files/pv.txt; chown {uid}:{uid} /data/data/{PKG}/files/pv.txt")
    if not lancar(OUT, M, lib=LIB, service='netflix', depois=2): RES[v] = 'ficha não abriu'; continue
    key('DPAD_CENTER'); time.sleep(14)         # todas as fontes (o Comet de mentira chega ~11 s depois)
    shot(OUT, f'fontes-var{v}')
    open(f'{OUT}/top-var{v}.txt','w').write(shs('shell','top','-b','-n','1','-m','14','-H')+'\n'+shs('shell','dumpsys','cpuinfo')[:3000])
    # sondas: quadros com a janela parada (5 s) e com UMA tecla; e quem os desenha (janelas do processo)
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset'); time.sleep(5); ocioso = gfx()
    sh('shell', 'dumpsys', 'gfxinfo', PKG, 'reset'); key('DPAD_DOWN'); time.sleep(2); uma = gfx()
    open(f'{OUT}/gfx-var{v}.txt', 'w').write(shs('shell', 'dumpsys', 'gfxinfo', PKG, 'framestats')[:60000])
    key('DPAD_UP'); time.sleep(1)
    import subprocess
    if False:
        try:
            pr = subprocess.Popen(['adb', 'shell', 'atrace', '-t', '4', '-b', '32768', '-a', PKG, 'view', 'gfx', 'input', 'wm', 'am', 'sched', 'freq'], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
            time.sleep(1.5); key('DPAD_DOWN'); time.sleep(0.2)
            out = pr.communicate(timeout=60)[0]
            open(f'{OUT}/atrace-var{v}.txt', 'wb').write(out)
        except Exception as e: print('atrace:', e)
        key('DPAD_UP'); time.sleep(1)
    r = dict(ocioso=ocioso, uma_tecla=uma)
    r['vertical'] = teclas('DPAD_DOWN', 'DPAD_UP', 10)
    key('DPAD_UP'); time.sleep(0.5)
    r['horizontal'] = teclas('DPAD_RIGHT', 'DPAD_LEFT', 10)
    r['rolagem'] = teclas('DPAD_DOWN', 'DPAD_UP', 6, pausa=0.8) if False else None
    RES[v] = r; print(v, json.dumps(r), flush=True)
    if v == VARS[-1]: pass
    json.dump(RES, open(f'{OUT}/variantes.json', 'w'), indent=1)
L = ['| variante | vertical % lentos (p50/p90 ms, quadros) | horizontal % lentos (p50/p90, quadros) |', '|---|---|---|']
for v, r in RES.items():
    if isinstance(r, dict): L.append(f"| {v} (ocioso {r['ocioso']['quadros']} quadros em 5 s; 1 tecla {r['uma_tecla']['quadros']} quadros) | {r['vertical']['pct']} ({r['vertical']['p50']}/{r['vertical']['p90']}, {r['vertical']['quadros']}) | {r['horizontal']['pct']} ({r['horizontal']['p50']}/{r['horizontal']['p90']}, {r['horizontal']['quadros']}) |")
open(f'{OUT}/variantes.md', 'w').write('\n'.join(L) + '\n'); print('\n'.join(L))
