#!/usr/bin/env python3
"""So contagens agregadas do oraculo (nenhum motor correu): filmes com legenda PT boa e filmes SO_DESLOCAMENTO. Uso: agregados.py RES_DIR"""
import glob, json, os, sys
films = []
for p in sorted(glob.glob(os.path.join(sys.argv[1], "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    films.append(j)
ok = [f for f in films if "erro" not in f]
com_boa = [f for f in ok if f.get("pt_boas", 0) > 0]
sd = set()
pares = 0
for f in ok:
    for s in f.get("subs", []):
        v = s.get("so_desl")
        if s.get("kind") == "pt" and v and v[0] is not None and v[0] >= 0.8:
            sd.add(f["id"]); pares += 1
cls = {}
for f in ok:
    for s in f.get("subs", []):
        if s.get("kind") == "pt":
            cls[s.get("classe")] = cls.get(s.get("classe"), 0) + 1
print("TEST2 (so oraculo, nenhum motor): filmes processados=%d, com erro=%d" % (len(ok), len(films) - len(ok)))
print("  com >=1 legenda PT boa (bate/bate_trocos): %d" % len(com_boa))
print("  SO_DESLOCAMENTO (>=1 par PT com um unico deslocamento a >=80%%): %d filmes, %d pares" % (len(sd), pares))
print("  legendas PT por classe do oraculo: %s" % dict(sorted(cls.items(), key=lambda x: str(x[0]))))
