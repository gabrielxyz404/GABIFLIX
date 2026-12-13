#!/usr/bin/env python3
"""Resume o arranque frio/quente de cada corrida pela ordem em que correram (ordem.txt): a posição na ordem muda os números (o emulador aquece), por isso a diferença que conta é
entre rótulos que se repetem em posições diferentes. base = a main; novo = a versão nova com a abertura; novosem = a MESMA apk nova com a abertura desligada. Uso: ordem.py PASTA"""
import json, os, re, statistics, sys
D = sys.argv[1]
ordem = [l.strip() for l in open(f'{D}/ordem.txt')] if os.path.exists(f'{D}/ordem.txt') else []
L = ['| posição | corrida | frio (am start -W) mediana | frio até utilizável mediana | quente até utilizável mediana | frio utilizável (todos) |', '|---|---|---|---|---|---|']
res = {}
for i, r in enumerate(ordem, 1):
    f = f'{D}/resultado-{r}.json'
    if not os.path.exists(f): continue
    d = json.load(open(f)).get('inicio', {}); res[r] = d
    L.append(f"| {i} | {r} | {d.get('frio_mediana')} | {d.get('frio_pronto_mediana')} | {d.get('quente_pronto_mediana')} | {d.get('frio_pronto_ms')} |")
L.append('')
def pool(grupo, chave):
    v = []
    for r, d in res.items():
        if re.sub(r'\d+$', '', r) == grupo: v += d.get(chave) or []
    return v
for chave, nome in (('frio_pronto_ms', 'frio até utilizável'), ('frio_ms', 'frio (am start -W)'), ('quente_pronto_ms', 'quente até utilizável')):
    linhas = []
    for g in ('base', 'novosem', 'novo'):
        v = pool(g, chave)
        if v: linhas.append((g, len(v), statistics.median(v), sorted(v)[int(len(v) * .9) - 1 if len(v) > 1 else 0]))
    L.append(f'**{nome}**: ' + '; '.join(f'{g} ({n} arranques) mediana {m:.0f} ms, p90 {p:.0f} ms' for g, n, m, p in linhas))
    m = {g: x for g, _, x, _ in linhas}
    if 'novo' in m and 'novosem' in m: L.append(f'  - custo da camada de abertura (novo - novosem): {m["novo"] - m["novosem"]:+.0f} ms')
    if 'novo' in m and 'base' in m: L.append(f'  - novo - base: {m["novo"] - m["base"]:+.0f} ms')
    if 'novosem' in m and 'base' in m: L.append(f'  - novosem - base: {m["novosem"] - m["base"]:+.0f} ms')
print('\n'.join(L))
