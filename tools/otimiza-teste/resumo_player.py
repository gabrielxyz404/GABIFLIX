#!/usr/bin/env python3
"""Resume player.csv: mediana por (variante, cenário). Uso: resumo_player.py player.csv"""
import sys, collections, statistics
d = collections.defaultdict(list)
for l in open(sys.argv[1]):
    p = l.strip().split(',')
    if len(p) < 3 or p[2] in ('NA', ''): 
        if len(p) >= 3 and p[2] == 'NA': d[(p[0], p[1] + ' (falhou)')].append(0)
        continue
    d[(p[0], p[1])].append(float(p[2]))
print('| variante | cenário | n | mediana | min | max |'); print('|---|---|---|---|---|---|')
for (v, c), xs in sorted(d.items(), key=lambda kv: (kv[0][1], kv[0][0])):
    print(f'| {v} | {c} | {len(xs)} | {statistics.median(xs):.0f} | {min(xs):.0f} | {max(xs):.0f} |')
