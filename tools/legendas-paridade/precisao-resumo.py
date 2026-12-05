#!/usr/bin/env python3
"""Resume a saida da RefineBench por config e caso: aceites, erro mediano/pior |erro|, e as CERTAS ESTRAGADAS (aceita=1 com mudanca fora da banda morta ou erro > 150 ms)."""
import re, sys, collections
cfg = None
rows = collections.defaultdict(list)
for ln in open(sys.argv[1], errors="replace"):
    m = re.match(r"## CONFIG (\S+)", ln)
    if m: cfg = m.group(1); continue
    m = re.match(r"CASO (\S+) (\S+) (\d+) (.*)", ln)
    if not m or cfg is None: continue
    film, caso, pos, rest = m.groups()
    d = dict(re.findall(r"(\w+)=(\S+)", rest))
    rows[(cfg, caso)].append((film, int(pos), d))
print("config caso n aceitas mediana|erro| pior|erro| <150ms  (erro medido em 4 pontos do filme; so conta aceites)")
for (cfg, caso), L in sorted(rows.items()):
    acc = [(f, p, d) for f, p, d in L if d.get("aceita") == "1"]
    ch = "erro_local" if True else "erro_pior"
    errs = sorted(abs(float(d[ch])) for f, p, d in acc if d.get(ch, "NaN") not in ("nan", "NaN") and d.get("inSync") != "1")
    med = errs[len(errs) // 2] if errs else float("nan")
    pior = errs[-1] if errs else float("nan")
    ok = sum(1 for e in errs if e <= 150)
    estr = ""
    if caso == "certa":
        bad = [(f, p, d.get("erro_pior")) for f, p, d in acc if d.get("inSync") != "1" and abs(float(d["erro_local"])) > 150]
        estr = "  CERTAS ESTRAGADAS=%d %s" % (len(bad), bad[:6])
    print("%-14s %-9s n=%d aceitas=%d med=%.0f pior=%.0f ok150=%d/%d%s" % (cfg, caso, len(L), len(acc), med, pior, ok, len(errs), estr))
