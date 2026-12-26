#!/usr/bin/env python3
"""Navegação depressa nas páginas dos serviços da TV: carrega nas teclas ao ritmo de quem tem pressa (TvTeclasTeste, só nos APK de emulador) e confere por onde o foco passou e onde ficou.
Uso: provar.py APK ROTULO   (no emulador, com adb root). Escreve uma linha OK/FALHA por prova."""
import subprocess, sys, re, time
PKG = 'io.github.gabrielxyz404.gabiflix'; apk, rot = sys.argv[1:3]
def adb(*a, t=120):
    try: return subprocess.run(['adb', *a], capture_output=True, timeout=t).stdout.decode('utf8', 'ignore')
    except Exception: return ''
D, U, L, R, OK = 'DPAD_DOWN', 'DPAD_UP', 'DPAD_LEFT', 'DPAD_RIGHT', 'DPAD_CENTER'
ENTRA = f'{D}*2@900'   # do «Ver» para a 1.ª fila (a 1.ª seta acorda o foco)
# nome, serviço:aba, teclas, onde tem de ficar, ordem (o que tem de crescer ou descer sem voltar atrás)
P = [
    ('direita-segura', 'netflix:0', f'{D}*1@900 {R}*9@50h', 'f0c9', 'c+'), ('direita-toques', 'netflix:0', f'{D}*1@900 {R}*8@80', 'f0c8', 'c+'), ('direita-fila-comprida', 'netflix:0', f'{D}*3@900 {R}*18@45h', 'f2c18', 'c+'),
    ('direita-esquerda', 'netflix:0', f'{D}*3@900 {R}*12@50h {L}*5@50h', 'f2c7', ''), ('baixo-seguro', 'netflix:0', f'{D}*1@900 {D}*6@60h', 'f6', 'f+'), ('baixo-toques', 'netflix:0', f'{D}*1@900 {D}*6@110', 'f6', 'f+'),
    ('baixo-e-cima', 'netflix:0', f'{D}*1@900 {D}*6@60h {U}*4@60h', 'f2', ''), ('baixo-cima-tremido', 'netflix:0', f'{D}*2@900 {D}*1@40 {U}*1@40 {D}*1@40 {U}*1@40 {D}*1@40', 'f2', ''),
    ('direita-e-logo-baixo', 'netflix:0', f'{D}*3@900 {R}*14@40h {D}*1@40', 'f3', ''), ('escada', 'netflix:0', f'{D}*1@900 {R}*1@60 {D}*1@60 {R}*1@60 {D}*1@60 {R}*1@60 {D}*1@60 {R}*1@60 {D}*1@60', 'f4', 'f+'),
    ('fim-da-fila-segura', 'netflix:0', f'{D}*1@900 {R}*20@50h', 'f0c9', 'c+'),
    ('grade-baixo-segura', 'netflix:1', f'{D}*2@900 {D}*15@50h', 'linha15', 'g+'), ('grade-direita', 'netflix:1', f'{D}*2@900 {D}*3@60 {R}*4@50h', 'g+', ''), ('grade-baixo-cima', 'netflix:1', f'{D}*2@900 {D}*12@50h {U}*7@50h', 'linha5', ''),
    ('marca-grade', 'disney:7', f'{D}*2@900 {D}*2@900 {D}*10@50h', 'grade', 'g+'), ('seta-e-ok', 'netflix:0', f'{D}*3@900 {R}*6@40h {OK}*1@60', 'ficha-certa', ''), ('ok-duplo', 'netflix:0', f'{D}*3@900 {OK}*2@90', 'uma-ficha', ''),
]
adb('root'); time.sleep(3); adb('wait-for-device'); adb('uninstall', PKG); adb('install', '-r', '-g', apk, t=300); adb('shell', 'am', 'start', '-n', f'{PKG}/.tv.TvHomeActivity'); time.sleep(12); adb('shell', 'am', 'force-stop', PKG)
dono = adb('shell', 'stat', '-c', '%u', f'/data/data/{PKG}').strip(); col = {}; mau = 0; linhas = []
for nome, onde, teclas, quer, ordem in P:
    open('/tmp/gf-teclas', 'w').write(f'{nome} {teclas}\n'); F = f'/data/data/{PKG}/files'
    for tent in range(3):
        adb('shell', 'am', 'force-stop', PKG); adb('shell', f'mkdir -p {F}'); adb('push', '/tmp/gf-teclas', f'{F}/gf-teclas'); adb('shell', f'chown {dono}:{dono} {F} {F}/gf-teclas; chmod 666 {F}/gf-teclas; restorecon -R {F}')
        adb('shell', 'input', 'keyevent', 'DPAD_RIGHT'); adb('logcat', '-c'); adb('shell', 'am', 'start', '-n', f'{PKG}/.tv.TvHomeActivity', '--es', 'gfTestScreen', f'catalog:{onde}')
        t0 = time.time(); log = ''
        while time.time() - t0 < 75 and f'fim|{nome}|' not in log: time.sleep(2); log = adb('logcat', '-d', '-s', 'GFTECLAS:I', 'AndroidRuntime:E')
        if f'fim|{nome}|' in log: break
    ev = [l.split('GFTECLAS', 1)[1].split(':', 1)[1].strip() for l in log.splitlines() if 'GFTECLAS' in l and f'|{nome}|' in l]
    fim = next((x.split('|') for x in ev if x.startswith('fim|')), ['', '', 'sem resposta ' + ' '.join(ev[-2:]), '']); focos = [x.split('|')[2:4] for x in ev if x.startswith('foco|')]; fichas = [x.split('|')[2] for x in ev if x.startswith('ficha|')]
    ps = [f[0] for f in focos]; probs = []; f = fim[2]
    m = re.match(r'f(\d+)c(\d+)', f); g = re.match(r'g(\d+)', f)
    if 'FATAL' in log: probs.append('a app fechou')
    if quer == 'ficha-certa': (len(fichas) == 1 and focos and fichas[0] == focos[-1][1] and 'c6' in ps[-1]) or probs.append(f'abriu {fichas}, foco {focos[-2:]}')
    elif quer == 'uma-ficha': len(fichas) == 1 or probs.append(f'abriu {len(fichas)} fichas')
    elif quer.startswith('f'): (m and (f'f{m[1]}c{m[2]}' == quer if 'c' in quer else f'f{m[1]}' == quer)) or probs.append(f'ficou em {f}, devia ser {quer}')
    else:
        gs = [int(x[1:].split('!')[0]) for x in ps if re.match(r'g\d', x)]
        n = max([b - a for a, b in zip(gs, gs[1:])] or [0]); cols = next((b - a for a, b in zip(gs, gs[1:]) if b - a > 1), 7)
        if not g: probs.append(f'ficou em {f}, fora da grade')
        elif quer.startswith('linha') and int(g[1]) != int(quer[5:]) * cols: probs.append(f'ficou em {g[1]} (linha {int(g[1]) // cols}), devia ser a linha {quer[5:]}')
    if '!cortado' in f: probs.append('o cartão com o foco ficou cortado: ' + f)
    rasto = ps[1:] if ps and not re.match(r'[fg]\d', ps[0]) else ps
    entrou = next((i for i, x in enumerate(ps) if re.match(r'[fg]\d', x)), 0)
    if any(x.startswith('fora') or x == 'nada' for x in ps[entrou:]) and quer != 'uma-ficha' and quer != 'ficha-certa': probs.append('o foco fugiu para fora das filas pelo caminho')
    if ordem:
        v = [int(re.match({'c': r'f\d+c(\d+)', 'f': r'f(\d+)c', 'g': r'g(\d+)'}[ordem[0]], x)[1]) for x in ps[entrou:] if re.match({'c': r'f\d+c(\d+)', 'f': r'f(\d+)c', 'g': r'g(\d+)'}[ordem[0]], x)]
        if any(b < a for a, b in zip(v, v[1:])): probs.append(f'voltou atrás: {v}')
    mau += bool(probs); linhas.append(('FALHA ' if probs else 'OK ') + nome + ' ' + '; '.join(probs) + (f' [{f}]' if not probs else f' | passou por {ps[-9:]}')); print(linhas[-1], flush=True)
print(f'{rot}: {len(P) - mau} de {len(P)}')
open(f'rapido-{rot}.txt', 'w').write('\n'.join(linhas + [f'{rot}: {len(P) - mau} de {len(P)}']) + '\n')
