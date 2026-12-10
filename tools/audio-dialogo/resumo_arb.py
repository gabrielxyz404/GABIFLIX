#!/usr/bin/env python3
"""Resume as linhas R do ArbBench: faixa principal 2.0 sozinha x canal C da dobragem 5.1 + verificação cruzada na principal."""
import sys, collections
rows = collections.defaultdict(list)
for fn in sys.argv[1:]:
    for ln in open(fn):
        p = ln.split()
        if p and p[0] == "R":
            rows[int(p[2])].append(list(map(float, p[4:])))   # janela_s -> [hit_p, z_p, hit_d, z_d, ver, zhyp, contra]
print("| janela | n | principal 2.0 sozinha: pico certo | dobragem (C): pico certo | z principal / z dobragem | hipótese verificada | certa entre as verificadas | erradas apanhadas pela verificação |")
print("|---|---|---|---|---|---|---|---|")
for w in sorted(rows):
    r = rows[w]; n = len(r)
    hp = sum(x[0] for x in r) / n; hd = sum(x[2] for x in r) / n
    zp = sum(x[1] for x in r) / n; zd = sum(x[3] for x in r) / n
    ver = [x for x in r if x[4] == 1]; wrong = [x for x in r if x[2] == 0]
    prec = sum(x[2] for x in ver) / len(ver) if ver else 0
    caught = sum(1 for x in wrong if x[4] == 0) / len(wrong) if wrong else 1
    print("| %d s | %d | %.0f%% | %.0f%% | %.2f / %.2f | %.0f%% | %.0f%% | %.0f%% |" % (w, n, 100 * hp, 100 * hd, zp, zd, 100 * len(ver) / n, 100 * prec, 100 * caught))
