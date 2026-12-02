#!/usr/bin/env python3
"""Fotos dos 3 modelos da página do serviço (Netflix, HBO Max, Globoplay) e das 3 formas dos botões do topo, no emulador de TV 1080p.
Uso: modelos.py APK SAIDA"""
import subprocess, sys, time, os
PKG = 'io.github.gabrielxyz404.gabiflix'
apk, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
def sh(*a): return subprocess.run(['adb'] + list(a), capture_output=True, timeout=120).stdout
def key(*k): sh('shell', 'input', 'keyevent', *k)
def shot(n): open(f'{out}/{n}.png', 'wb').write(sh('exec-out', 'screencap', '-p'))
sh('root'); time.sleep(3)
sh('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1')
for s in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh('shell', 'settings', 'put', 'global', s, '0')
if b'Success' not in sh('install', '-r', '-d', apk):
    sh('uninstall', PKG); print(sh('install', '-r', apk))
sh('shell', 'pm', 'clear', PKG)
def home(*extra, wait=14):
    sh('shell', 'am', 'force-stop', PKG); time.sleep(2)
    sh('shell', 'am', 'start', '-n', PKG + '/.tv.TvHomeActivity', *extra); time.sleep(wait)
# ---- botões do topo ----
for o in os.environ.get('BOTOES', 'ABC'):
    home('--es', 'gfBotoes', o, '--ez', 'gfTestHomeContinue', 'true', wait=18)
    time.sleep(3); shot(f'botoes-{o}-recolhido')
    if o == 'A':
        key('DPAD_UP'); time.sleep(1.2); shot('botoes-A-foco-maistarde')
        key('DPAD_RIGHT'); time.sleep(1.2); shot('botoes-A-foco-pesquisar')
        key('DPAD_RIGHT'); time.sleep(1.2); shot('botoes-A-foco-atualizar')
        key('DPAD_RIGHT'); time.sleep(1.2); shot('botoes-A-foco-perfil')
    elif o == 'B':
        key('DPAD_UP'); time.sleep(1.2); shot('botoes-B-foco')
        key('DPAD_CENTER'); time.sleep(2); shot('botoes-B-painel')
        key('DPAD_DOWN'); time.sleep(1); shot('botoes-B-painel-2')
        key('BACK'); time.sleep(1.5); shot('botoes-B-fechado')
    else:
        key('DPAD_LEFT'); time.sleep(1.5); shot('botoes-C-expandida')
        key('DPAD_DOWN'); key('DPAD_DOWN'); time.sleep(1.2); shot('botoes-C-expandida-mais-tarde')
        key('DPAD_RIGHT'); time.sleep(1.5); shot('botoes-C-recolhida-de-volta')
# ---- modelos da página do serviço ----
MODELOS = [int(x) for x in os.environ.get('MODELOS', '3,4,5').split(',')]
for m in MODELOS:
    for nome, idx in (('netflix', 0), ('hbo', 3), ('globoplay', 6)):
        home('--ei', 'gfModelo', str(m), '--es', 'gfBotoes', 'A', wait=12)
        for _ in range(idx): key('DPAD_RIGHT'); time.sleep(0.4)
        key('DPAD_CENTER'); time.sleep(16)
        shot(f'modelo{m}-{nome}-hero')
        key('DPAD_DOWN'); time.sleep(1); key('DPAD_DOWN'); time.sleep(1.5)
        key('DPAD_RIGHT'); time.sleep(1); key('DPAD_RIGHT'); time.sleep(2.5)
        shot(f'modelo{m}-{nome}-top10')
        key('DPAD_DOWN'); time.sleep(1.5)
        key('DPAD_RIGHT'); time.sleep(2.5)
        shot(f'modelo{m}-{nome}-outra-fila')
open(f'{out}/crash.txt','wb').write(sh('logcat','-d','-b','crash'))
sh('shell', 'am', 'force-stop', PKG)
print(sh('logcat', '-d', '-v', 'epoch', '*:E').decode('utf8', 'ignore')[-3000:])
