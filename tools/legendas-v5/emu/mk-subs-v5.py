#!/usr/bin/env python3
"""Legendas sintéticas do teste de emulador do v5 (derivadas de film.srt do mk-media.py: nada real). Uso: mk-subs-v5.py PASTA (a mesma onde está film.srt)
  rk1/rk2/rk3.srt  "Rocky": legendas feitas para 25 fps num ficheiro de 23,976 (escala 25/23,976 = 1,04271) com deslocamentos +0,5 / +0,3 / +0,7 s; rk2 sem 1 em cada 9 falas, rk3 com variação de +-80 ms
  ref_en.srt       referência de outro idioma: tempos certos do ficheiro, 15 % das falas em falta e +-100 ms de variação
  corte1/2.srt     certas até aos 40 % e, a partir daí, 9 s adiantadas (outra montagem); as duas iguais
  certa1.srt       a verdade para o áudio (film.srt + 0,64 s da voz sintética); certa2.srt = +0,3 s (uma segunda PT já certa)"""
import os, random, re, sys
out = sys.argv[1]
K = 25 / 23.976
RX = re.compile(r'(\d+):(\d+):(\d+),(\d+) --> (\d+):(\d+):(\d+),(\d+)')

def parse(p):
    cues = []
    blocks = open(p, encoding='utf-8').read().strip().split('\n\n')
    for b in blocks:
        ls = b.split('\n')
        m = RX.match(ls[1])
        g = [int(x) for x in m.groups()]
        a = ((g[0] * 60 + g[1]) * 60 + g[2]) * 1000 + g[3]; e = ((g[4] * 60 + g[5]) * 60 + g[6]) * 1000 + g[7]
        cues.append((a, e, '\n'.join(ls[2:])))
    return cues

def ts(ms):
    ms = max(0, int(round(ms)))
    return '%02d:%02d:%02d,%03d' % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)

def write(name, cues):
    with open(os.path.join(out, name), 'w', encoding='utf-8') as f:
        for i, (a, e, t) in enumerate(cues, 1):
            f.write('%d\n%s --> %s\n%s\n\n' % (i, ts(a), ts(e), t))

# a voz sintética (espeak) começa ~0,64 s depois do início da fala marcada: a "verdade" para o áudio é film.srt + LEAD (o resto do teste usa-a)
LEAD = 640
film = [(a + LEAD, e + LEAD, t) for (a, e, t) in parse(os.path.join(out, 'film.srt'))]
def rock(off_ms, drop=0, jit=0, seed=1):
    r = random.Random(seed); o = []
    for i, (a, e, t) in enumerate(film):
        if drop and i % drop == drop - 1: continue
        j = r.uniform(-jit, jit) if jit else 0
        o.append(((a - off_ms) / K + j, (e - off_ms) / K + j, t))
    return o
write('rk1.srt', rock(500)); write('rk2.srt', rock(300, drop=9)); write('rk3.srt', rock(700, jit=80, seed=3))
r = random.Random(5)
write('ref_en.srt', [(a + r.uniform(-100, 100), e + r.uniform(-100, 100), t) for (a, e, t) in film if r.random() > 0.15])
# Rocky REAL (m="i"): mais duas EN do mesmo título sem hash: uma com os tempos do ficheiro (outra seed), outra de uma release PAL (25 fps: escala 25/23,976 e +0,4 s)
r2 = random.Random(8)
write('ref_en2.srt', [(a + r2.uniform(-120, 120), e + r2.uniform(-120, 120), t) for (a, e, t) in film if r2.random() > 0.10])
r3 = random.Random(9)
write('ref_en3.srt', [((a - 400) / K + r3.uniform(-100, 100), (e - 400) / K + r3.uniform(-100, 100), t) for (a, e, t) in film if r3.random() > 0.12])
cut = [(a + (9000 if a >= 0.4 * 4200 * 1000 else 0), e + (9000 if a >= 0.4 * 4200 * 1000 else 0), t) for (a, e, t) in film]
write('corte1.srt', cut); write('corte2.srt', cut)
write('certa1.srt', film); write('certa2.srt', [(a + 300, e + 300, t) for (a, e, t) in film])
print('ok', len(film), 'falas')
