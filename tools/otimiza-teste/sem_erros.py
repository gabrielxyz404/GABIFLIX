#!/usr/bin/env python3
"""Falha se algum perf.json tiver erros de consola/página. Uso: sem_erros.py perf.json..."""
import sys, json
mal = 0
for f in sys.argv[1:]:
    for perfil, d in json.load(open(f)).items():
        for e in d.get('erros', []): print(f'{f} {perfil}: {e}'); mal += 1
print('erros de consola:', mal); sys.exit(1 if mal else 0)
