#!/usr/bin/env python3
"""compara.py java.txt swift.txt: as linhas "NOME i valor" têm de coincidir (inteiros: até 2 de diferença; floats: 2e-4)."""
import sys, collections
def rd(fn):
    d = collections.OrderedDict()
    for ln in open(fn):
        p = ln.split()
        if len(p) == 3:
            d[(p[0], p[1])] = p[2]
    return d
a, b = rd(sys.argv[1]), rd(sys.argv[2])
bad = 0; worst = collections.defaultdict(float); n = collections.Counter()
for k, v in a.items():
    if k not in b:
        print("falta no Swift:", k); bad += 1; continue
    n[k[0]] += 1
    x, y = float(v), float(b[k])
    d = abs(x - y)
    isint = "." not in v
    lim = 2 if isint else 2e-4
    worst[k[0]] = max(worst[k[0]], d)
    if d > lim:
        bad += 1
        if bad < 20: print("difere", k, v, b[k])
for k in b:
    if k not in a: print("falta no Java:", k); bad += 1
for k in n: print("%-8s %5d valores, maior diferença %.6f" % (k, n[k], worst[k]))
print("RESULTADO", "OK" if bad == 0 else "FALHOU (%d)" % bad)
sys.exit(1 if bad else 0)
