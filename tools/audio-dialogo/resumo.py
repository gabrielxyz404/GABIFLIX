#!/usr/bin/env python3
"""Junta as linhas W/V/A/C do DialogoBench numa tabela mono x dialogo (markdown).
Uso: resumo.py [--por grupo|tudo] ficheiro.txt ...   (o grupo e o rotulo sem o prefixo s<N>_: ex. m10_51, m6_st; os reais usam o rotulo inteiro)"""
import re, sys, statistics as st, collections

por = "grupo"
files = []
a = sys.argv[1:]
i = 0
while i < len(a):
    if a[i] == "--por":
        por = a[i + 1]; i += 2
    else:
        files.append(a[i]); i += 1


def grp(label):
    if por == "tudo":
        return "tudo"
    m = re.match(r"^s\d+_(.+)$", label)
    return m.group(1) if m else label


W = collections.defaultdict(list)   # (grupo, variante, janela) -> [(label, start, z, marg, ncc, hit, conf)]
V = collections.defaultdict(list)
A = collections.defaultdict(list)
C = collections.defaultdict(list)
for fn in files:
    for ln in open(fn):
        p = ln.split()
        if not p:
            continue
        if p[0] == "W" and len(p) >= 11:
            _, lab, var, win, s, z, mg, nc, hit, conf, d = p[:11]
            W[(grp(lab), var, int(win))].append((lab, int(s), float(z), float(mg), float(nc), int(hit), int(conf)))
        elif p[0] == "V":
            V[(grp(p[1]), p[2])].append(list(map(float, p[3:7])))
        elif p[0] == "A":
            A[(grp(p[1]), p[2])].append((int(p[3]), float(p[4]), float(p[5])))
        elif p[0] == "C":
            C[(grp(p[1]), p[2])].append(float(p[3]))

groups = sorted({k[0] for k in W})
variants_order = ["mono", "dialogo", "fantasmaLR", "estereo_porta", "estereo_bandas_seletivas", "estereo_ms", "estereo_ms+onsets", "mono+centro", "mono+silabica", "mono+onsets", "dialogo+centro", "dialogo+silabica", "dialogo+onsets", "mono+tudo", "dialogo+tudo"]
out = []
for g in groups:
    for win in (20, 90):
        rows = {v: W.get((g, v, win), []) for v in variants_order}
        base = {(r[0], r[1]): r for r in rows["mono"]}
        if not base:
            continue
        out.append("\n### %s, janelas de %d s (%d janelas com fala)\n" % (g, win, len(base)))
        out.append("| variante | z médio | Δz vs mono | z mediano | margem | pico certo | pico falso | falso confiável | NCC |")
        out.append("|---|---|---|---|---|---|---|---|---|")
        zb = st.mean(r[2] for r in rows["mono"])
        for v in variants_order:
            r = rows[v]
            if not r:
                continue
            n = len(r)
            z = st.mean(x[2] for x in r)
            out.append("| %s | %.2f | %+.0f%% | %.2f | %.3f | %.0f%% | %.0f%% | %.1f%% | %.3f |" % (
                v, z, (z / zb - 1) * 100 if zb else 0, st.median(x[2] for x in r), st.mean(x[3] for x in r),
                100.0 * sum(x[5] for x in r) / n, 100.0 * sum(1 - x[5] for x in r) / n, 100.0 * sum(1 for x in r if x[6] and not x[5]) / n, st.mean(x[4] for x in r)))
    vs = [(v, V[(g, v)]) for v in variants_order if (g, v) in V]
    if vs:
        out.append("\nVAD binário (limiar 0,5) contra as falas da legenda, %s\n" % g)
        out.append("| variante | precisão | cobertura (recall) | falsa fala (fora das falas) | F1 |")
        out.append("|---|---|---|---|---|")
        for v, rr in vs:
            m = [st.mean(c) for c in zip(*rr)]
            out.append("| %s | %.3f | %.3f | %.3f | %.3f |" % (v, m[0], m[1], m[2], m[3]))
    ac = [(v, A[(g, v)]) for v in variants_order if (g, v) in A]
    if ac:
        out.append("\nMotor (solve com 3 janelas de 90 s, legenda +2,4 s), %s\n" % g)
        out.append("| variante | trios | aceita | aceita e certa (≤200 ms) | aceita e ERRADA (>300 ms) | z médio do motor |")
        out.append("|---|---|---|---|---|---|")
        for v, rr in ac:
            n = len(rr)
            acc = [x for x in rr if x[0]]
            out.append("| %s | %d | %.0f%% | %.0f%% | %.0f%% | %.1f |" % (v, n, 100.0 * len(acc) / n, 100.0 * sum(1 for x in acc if x[1] <= 200) / n, 100.0 * sum(1 for x in acc if x[1] > 300) / n, st.mean(x[2] for x in rr)))
cp = collections.defaultdict(list)
for (g, item), vals in C.items():
    cp[item] += vals
if cp:
    out.append("\n### CPU (ms de CPU por segundo de áudio, x86 do CI; o que conta é a razão com o Silero)\n")
    out.append("| item | ms/s | razão com o Silero |")
    out.append("|---|---|---|")
    sil = st.mean(cp["silero"]) if cp.get("silero") else 0
    for item, vals in sorted(cp.items()):
        m = st.mean(vals)
        out.append("| %s | %.2f | %s |" % (item, m, "%.1f%%" % (100 * m / sil) if sil else "-"))
print("\n".join(out))
