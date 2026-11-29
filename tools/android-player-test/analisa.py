#!/usr/bin/env python3
"""Lê o logcat (-v epoch) de um caso e resume: onde o filme parou, se voltou e em quanto tempo, e se o player fechou.
uso: analisa.py LOGCAT [FALHA_EPOCH]"""
import re, sys
rows = []
for ln in open(sys.argv[1], errors='replace'):
    m = re.match(r'\s*(\d+\.\d+)\s+.*?\bpos (\d+) spu=', ln)
    if m: rows.append((float(m.group(1)), int(m.group(2))))
if not rows:
    print('sem amostras de posição (o player não chegou a tocar)'); sys.exit(0)
t0, tend = rows[0][0], rows[-1][0]
# paragem: posição igual por >= 4 s
stall = None
i = 0
while i < len(rows):
    j = i
    while j + 1 < len(rows) and rows[j + 1][1] == rows[i][1]: j += 1
    if rows[j][0] - rows[i][0] >= 4 and rows[i][1] > 0:
        stall = (rows[i][0], rows[i][1], rows[j][0]); break
    i = j + 1
out = ['amostras=%d primeira_pos=%d ultima_pos=%d duracao_s=%.0f' % (len(rows), rows[0][1], rows[-1][1], tend - t0)]
if not stall:
    out.append('SEM_PARAGEM (a posição andou até ao fim das amostras; avanço %.1f s em %.0f s de relógio)' % ((rows[-1][1] - rows[0][1]) / 1000.0, tend - t0))
else:
    s_t, s_pos, s_end = stall
    rec = next(((t, p) for (t, p) in rows if t > s_t and p > s_pos + 3000), None)
    out.append('PAROU em pos=%d ms (a %.0f s do início)' % (s_pos, s_t - t0))
    if rec: out.append('VOLTOU depois de %.1f s parado; pos final=%d ms (avançou %.1f s depois da queda)' % (rec[0] - s_t, rows[-1][1], (rows[-1][1] - s_pos) / 1000.0))
    else: out.append('NAO_VOLTOU: parado de %.0f s até ao fim das amostras (%.0f s)' % (s_t - t0, tend - s_t))
print(' | '.join(out))
