#!/usr/bin/env python3
"""Cruza as fotos tiradas durante a troca (hora e brilho do topo do ecrã, que não tem o círculo de carregamento) com o registo (hora epoch):
durante a espera pela troca (do "pedido o modo" ao "filme a continuar") TODAS as fotos têm de ser pretas (brilho do topo 0), e há uma foto depois com imagem.
uso: cobertura.py troca-epoch.txt fotos-troca.txt"""
import re, sys

log = open(sys.argv[1], errors='replace').read().splitlines()
fotos = [l.split() for l in open(sys.argv[2]).read().splitlines() if l.strip()]


def t(pat):
    for l in log:
        m = re.match(r'\s*(\d+\.\d+)\s', l)
        if m and re.search(pat, l):
            return float(m.group(1))
    return None


pedido, continuar, vout = t(r'cadência: pedido o modo'), t(r'cadência: filme a continuar'), t(r'primeiro quadro \(Vout\)')
play = t(r'play\(\) chamado')
print('hora do pedido do modo: %s | 1.º quadro (Vout): %s | filme a continuar: %s' % (pedido, vout, continuar))
if pedido and vout:
    print('pedido do modo %s o 1.º quadro (%+.0f ms)' % ('ANTES de' if pedido < vout else 'DEPOIS d', (vout - pedido) * 1000))
dentro = fora = 0
mau = []
for f in fotos:
    if len(f) < 3 or f[2] == '?':
        continue
    h, b = float(f[1]), float(f[2])
    h2 = float(f[3]) if len(f) > 3 else h   # a foto foi tirada algures entre h e h2 (cada foto demora 1 a 2 s no emulador)
    if pedido and continuar and pedido + 0.1 <= h and h2 <= continuar - 0.1:
        dentro += 1
        if b > 0.02:
            mau.append((f[0], b))
        print('foto %s: durante a espera, brilho do topo %.2f' % (f[0], b))
    else:
        fora += 1
        print('foto %s: fora da espera, brilho do topo %.2f' % (f[0], b))
print('fotos durante a espera: %d; com imagem visível: %d' % (dentro, len(mau)))
print('troca-sem-quadro-visivel: %s' % ('SIM' if dentro >= 1 and not mau else 'NAO'))
