#!/usr/bin/env python3
"""Tabela das variantes das animações (T4): lê resultado-*.json da pasta e mostra, para as trocas de título e as descidas da ficha, os quadros lentos e o p95.
Uso: variantes.py PASTA"""
import json, os, sys
D = sys.argv[1]
L = ['## Animações (T4): quadros lentos e p95 por variante\n', '| Resultado | Troca de título: quadros | lentos % | p95 ms | Descidas da ficha: quadros | lentos % | p95 ms | p99 ms | descidas registadas |', '|---|---|---|---|---|---|---|---|---|']
for f in sorted(os.listdir(D)):
    if not (f.startswith('resultado-') and f.endswith('.json')): continue
    r = json.load(open(f'{D}/{f}')); q = r.get('quadros', {}); t, d = q.get('troca_titulo') or {}, q.get('ficha_descer') or {}
    if not t and not d: continue
    L.append(f"| {f[10:-5]} | {t.get('quadros')} | {t.get('lentos_pct')} | {t.get('p95')} | {d.get('quadros')} | {d.get('lentos_pct')} | {d.get('p95')} | {d.get('p99')} | {d.get('registos_desceu')} |")
print('\n'.join(L))
