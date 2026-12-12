#!/usr/bin/env python3
"""Resume o arranque frio/quente de cada corrida pela ordem em que correram (base, novo, novo2, base2, base3, novo3): a posição na ordem muda os números (o emulador aquece),
por isso a diferença que conta é entre base e novo na MESMA posição. Uso: ordem.py PASTA"""
import json, os, sys, statistics
D = sys.argv[1]
ordem = ['base', 'novo', 'novo2', 'base2', 'base3', 'novo3']
L = ['| posição | corrida | frio (am start -W) mediana | frio até utilizável (Fully drawn) mediana | quente até utilizável mediana | frio utilizável (todos) |', '|---|---|---|---|---|---|']
res = {}
for i, r in enumerate(ordem, 1):
    f = f'{D}/resultado-{r}.json'
    if not os.path.exists(f): continue
    d = json.load(open(f)).get('inicio', {})
    res[r] = d
    L.append(f"| {i} | {r} | {d.get('frio_mediana')} | {d.get('frio_pronto_mediana')} | {d.get('quente_pronto_mediana')} | {d.get('frio_pronto_ms')} |")
L.append('')
def pool(prefixo, chave='frio_pronto_ms'):
    v = []
    for r, d in res.items():
        if r.startswith(prefixo): v += d.get(chave) or []
    return v
for chave, nome in (('frio_pronto_ms', 'frio até utilizável'), ('frio_ms', 'frio (am start -W)'), ('quente_pronto_ms', 'quente até utilizável')):
    b, n = pool('base', chave), pool('novo', chave)
    if b and n: L.append(f"**{nome}**: base (todas as posições, {len(b)} arranques) mediana {statistics.median(b):.0f} ms; novo ({len(n)}) mediana {statistics.median(n):.0f} ms; diferença {statistics.median(n) - statistics.median(b):+.0f} ms")
print('\n'.join(L))
