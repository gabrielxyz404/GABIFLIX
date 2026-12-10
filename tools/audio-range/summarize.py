#!/usr/bin/env python3
"""Lê linhas RESULT do ArTest e escreve uma tabela Markdown (bytes e pedidos por janela, exactidão). Uso: summarize.py ficheiro.txt..."""
import re, sys
rows = []
for fn in sys.argv[1:]:
    for l in open(fn, errors='replace'):
        if not l.startswith('RESULT'): continue
        d = dict(re.findall(r'(\w+)=("[^"]*"|\S+)', l))
        rows.append(d)
print('| ficheiro | t0 | codec | kbps | status | corr | desvio (amostras) | bytes | pedidos | payload áudio | tempo (s) |')
print('|---|---|---|---|---|---|---|---|---|---|---|')
for d in rows:
    if 'bytes' not in d:
        print('| %s | %s | - | - | %s | - | - | - | - | - | - |' % (d.get('label'), d.get('t0', ''), d.get('status')))
        continue
    print('| %s | %s | %s | %s | %s | %s | %s | %.2f MB | %s | %.2f MB | %.1f |' % (d['label'], d['t0'], d['codec'], d['kbps'], d['status'], d['corrFrac'], d['frac'],
          int(d['bytes']) / 1048576, d['reqs'], int(d['payload']) / 1048576, int(d['wallMs']) / 1000))
