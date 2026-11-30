#!/usr/bin/env python3
"""Tempo de recuperação: do instante em que a posição parou até voltar a andar (>= 1 s para a frente) depois da ação de recuperação.
Uso: ttr.py LOG REGEX_DA_ACAO     (linhas de log começam pelo instante em segundos; posição em "pos N spu" (Android) ou "estado=X tempo=N" (Mac))
Imprime: parou_em=<ms> acao_apos=<s> a_tocar_apos=<s>   (ou "sem_dados")"""
import re, sys
log, rx = sys.argv[1], re.compile(sys.argv[2])
rows = []
for l in open(log, errors='replace'):
    t = l.split(None, 1)
    try: ts = float(t[0])
    except Exception: continue
    m = re.search(r' pos (\d+) spu', l) or re.search(r'estado=\d+ tempo=(-?\d+)', l)
    rows.append((ts, int(m.group(1)) if m else None, bool(rx.search(l))))
ta = next((ts for ts, n, a in rows if a), None)
if ta is None: print('sem_dados (a ação não aconteceu)'); sys.exit(0)
before = [(ts, n) for ts, n, a in rows if ts < ta and n is not None and n > 0]
if not before: print('sem_dados (sem posição antes)'); sys.exit(0)
# a posição logo antes da ação; o "parou" é o início da cauda em que a posição quase não saiu daí (ignora leituras antigas no início do log)
p0 = before[-1][1]
ts0 = before[-1][0]
for ts, n in reversed(before):
    if n >= p0 - 1000 and n <= p0 + 1500: ts0 = ts
    else: break
tp = next((ts for ts, n, a in rows if ts > ta and n is not None and n >= p0 + 1000), None)
print('parou_em=%d ms acao_apos=%.1f s a_tocar_apos=%s' % (p0, ta - ts0, ('%.1f s' % (tp - ts0)) if tp else 'NAO_VOLTOU'))
