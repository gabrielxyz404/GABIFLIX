#!/usr/bin/env python3
"""Legenda de OUTRO filme (para a prova): mesmas falas (texto e duracoes) da legenda certa, mas com os intervalos entre elas embaralhados (semente fixa).
Tem a mesma densidade de fala e o mesmo comprimento, e nenhuma relacao de tempo com o filme. Uso: mkwrong.py CERTA.srt SAIDA.srt SEMENTE"""
import random, re, sys

src, out, seed = sys.argv[1], sys.argv[2], int(sys.argv[3])


def ms(t):
    h, m, s, z = re.match(r"(\d+):(\d+):(\d+)[,.](\d+)", t).groups()
    return ((int(h) * 60 + int(m)) * 60 + int(s)) * 1000 + int(z.ljust(3, "0")[:3])


def fmt(v):
    v = max(0, int(round(v)))
    return "%02d:%02d:%02d,%03d" % (v // 3600000, v // 60000 % 60, v // 1000 % 60, v % 1000)


blocks = []
for blk in re.split(r"\n\s*\n", open(src, encoding="utf-8-sig").read().replace("\r\n", "\n")):
    m = re.search(r"(\d+:\d+:\d+[,.]\d+)\s*-->\s*(\d+:\d+:\d+[,.]\d+)\s*\n(.*)", blk, re.S)
    if m:
        blocks.append((ms(m.group(1)), ms(m.group(2)), m.group(3).strip()))
blocks.sort()
gaps = [blocks[i + 1][0] - blocks[i][1] for i in range(len(blocks) - 1)]
t0 = blocks[0][0]
rnd = random.Random(seed)
rnd.shuffle(gaps)
rnd.shuffle(blocks)
t = t0
with open(out, "w", encoding="utf-8") as f:
    for i, (s, e, tx) in enumerate(blocks):
        d = e - s
        f.write("%d\n%s --> %s\n%s\n\n" % (i + 1, fmt(t), fmt(t + d), tx))
        t += d + (gaps[i] if i < len(gaps) else 2000)
