#!/usr/bin/env python3
"""Lê linhas «MEDIDA fim ...» de um ou mais registos e escreve a tabela (mediana e pior de N repetições) por caso.
Uso: analisa.py ROTULO=ficheiro [ROTULO=ficheiro ...]   (ex.: mac-antes=play-antes.log mac-depois=play-depois.log)"""
import re, statistics, sys, collections

def lê(path):
    out = []
    for ln in open(path, errors="replace"):
        m = re.search(r"MEDIDA fim (.*)", ln)
        if m:
            d = dict(kv.split("=", 1) for kv in m.group(1).split() if "=" in kv)
            out.append({k: int(v) for k, v in d.items() if re.fullmatch(r"-?\d+", v)})
    return out

def med(xs):
    xs = [x for x in xs if x >= 0]
    return ("%d" % statistics.median(xs), "%d" % max(xs)) if xs else ("n/d", "n/d")

def tabela(rot, linhas, gap):
    g = collections.defaultdict(list)
    for r in linhas: g[(r["toques"], r["delta"])].append(r)
    res = []
    for (n, d), rs in sorted(g.items(), key=lambda kv: (kv[0][1] < 0, kv[0][0])):
        ult = (n - 1) * gap
        vis = [r["visual_ms"] - ult if r["visual_ms"] >= 0 else -1 for r in rs]
        pos = [r["posicao_ms"] - ult if r["posicao_ms"] >= 0 else -1 for r in rs]
        qua = [r["quadro_desde_ultimo_ms"] for r in rs]
        q1 = [r["quadro_ms"] for r in rs]
        sal = [r["saltos"] for r in rs]
        res.append((rot, n, d, len(rs), med(vis), med(pos), med(qua), med(q1), "%g" % statistics.mean(sal)))
    return res

if __name__ == "__main__":
    gap = 100
    print("| Aparelho/versão | Toques | Salto | Repetições | Barra e tempo (med / pior, ms) | Posição nova (med / pior) | Quadro novo desde o último toque (med / pior) | Quadro novo desde o 1.º toque (med / pior) | Seeks por caso |")
    print("|---|---|---|---|---|---|---|---|---|")
    for a in sys.argv[1:]:
        rot, p = a.split("=", 1)
        try: ls = lê(p)
        except OSError: print("| %s | sem registo |||||||" % rot); continue
        for (r, n, d, k, v, po, q, q1, s) in tabela(rot, ls, gap):
            print("| %s | %d | %+d s | %d | %s / %s | %s / %s | %s / %s | %s / %s | %s |" % (r, n, d // 1000, k, v[0], v[1], po[0], po[1], q[0], q[1], q1[0], q1[1], s))
