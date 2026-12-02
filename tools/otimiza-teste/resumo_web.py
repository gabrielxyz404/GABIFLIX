#!/usr/bin/env python3
"""Tabela antes/depois do site a partir de out/antes-N/perf.json e out/depois-N/perf.json (mediana das corridas). Uso: resumo_web.py PASTA"""
import sys, json, glob, statistics, os
pasta = sys.argv[1]
def carregar(pref):
    out = {}
    for f in sorted(glob.glob(os.path.join(pasta, pref + '-*/perf.json'))):
        for perfil, d in json.load(open(f)).items():
            for k, v in d.items():
                if isinstance(v, (int, float)): out.setdefault((perfil, k), []).append(v)
                elif isinstance(v, dict) and k.startswith('jank'):
                    for kk, vv in v.items():
                        if isinstance(vv, (int, float)): out.setdefault((perfil, k + '.' + kk), []).append(vv)
                elif isinstance(v, dict) and k == 'bytes':
                    for kk, vv in v.items(): out.setdefault((perfil, 'bytes.' + kk), []).append(vv)
    return out
a, d = carregar('antes'), carregar('depois')
print('| perfil | métrica | antes (mediana) | depois (mediana) | variação |'); print('|---|---|---|---|---|')
for k in sorted(set(a) | set(d)):
    ma = statistics.median(a[k]) if k in a else None; md = statistics.median(d[k]) if k in d else None
    var = '' if ma in (None, 0) or md is None else f'{(md - ma) / ma * 100:+.1f}%'
    print(f'| {k[0]} | {k[1]} | {ma} | {md} | {var} |')
