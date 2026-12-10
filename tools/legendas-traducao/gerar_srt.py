#!/usr/bin/env python3
"""Gera uma legenda EN de domínio público (Alice no País das Maravilhas, Lewis Carroll, 1865) com 140 falas de 1 a 2 linhas,
tempos realistas (leitura ~15 letras/s). Determinística: a mesma saída em qualquer máquina. Uso: gerar_srt.py texto.txt saida.srt"""
import re, sys
txt = open(sys.argv[1], encoding="utf-8").read().replace("\n", " ")
frases = re.findall(r"[^.!?;:]+[.!?;:]?", txt)
falas, atual = [], ""
for f in (x.strip() for x in frases):
    if not f: continue
    if len(atual) + len(f) + 1 <= 70: atual = (atual + " " + f).strip()
    else:
        if atual: falas.append(atual)
        atual = f
        while len(atual) > 84:  # frase comprida: parte na vírgula/espaço mais perto do meio
            c = atual.rfind(" ", 0, 70); falas.append(atual[:c]); atual = atual[c + 1:]
if atual: falas.append(atual)
def ts(ms): return "%02d:%02d:%02d,%03d" % (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000)
t, out = 4000, []
for i, f in enumerate(falas[:140], 1):
    if len(f) > 42:
        c = f.rfind(" ", 0, len(f) // 2 + 8)
        f = f[:c] + "\n" + f[c + 1:]
    dur = max(1400, 600 + len(f) * 62)
    out.append("%d\n%s --> %s\n%s\n" % (i, ts(t), ts(t + dur), f))
    t += dur + 400 + (i * 37 % 900)
open(sys.argv[2], "w", encoding="utf-8").write("\n".join(out))
print(len(out), "falas")
