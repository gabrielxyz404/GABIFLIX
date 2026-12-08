#!/usr/bin/env python3
"""Cópia do site numa pasta de provas, com géneros ("g") inventados mas determinísticos nos catálogos completos.
Serve para provar o seletor sem esperar pelo gerador diário (os ficheiros em data/ só ganham "g" na próxima corrida do catalogos.yml).
Uso: semear.py <raiz do repositório> <destino> [pasta data real]. Com a pasta data real (a saída do gerador a sério) copia-a em vez de semear. Cada serviço fica com géneros diferentes (uns não existem), um género raro com 2 títulos e outro com 1."""
import hashlib, json, os, re, shutil, sys
src, dst = sys.argv[1], sys.argv[2]
real = sys.argv[3] if len(sys.argv) > 3 else None
if os.path.exists(dst): shutil.rmtree(dst)
os.makedirs(dst)
for n in ["ui", "data", "fonts", "images", "index.html", "manifest.json", "privado", "favicons"]:
    p = os.path.join(src, n)
    if os.path.isdir(p): shutil.copytree(p, os.path.join(dst, n), symlinks=True)
    elif os.path.exists(p): shutil.copy(p, os.path.join(dst, n))
if real:
    shutil.rmtree(os.path.join(dst, "data")); shutil.copytree(real, os.path.join(dst, "data")); print("dados reais de", real); sys.exit(0)
SVC = ["netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo"]
CAT = re.compile(r"^(%s)-(movie|series)(-extra)?\.json$|^cine-(movie|series)\.json$" % "|".join(SVC))
def h(s): return int(hashlib.md5(s.encode()).hexdigest(), 16)
for f in sorted(os.listdir(os.path.join(dst, "data"))):
    if not CAT.match(f): continue
    svc = f.split("-")[0]; k = SVC.index(svc) if svc in SVC else 8
    missing = {(k + 3) % 16, (k * 5 + 1) % 16}            # géneros que este serviço não tem (16 e 17 são os raros)
    pool = [i for i in range(16) if i not in missing]
    path = os.path.join(dst, "data", f); d = json.load(open(path)); rare = 0
    for n, m in enumerate(d["metas"]):
        x = h(m["id"] + f); c = x % 5                       # 0: sem género, 1: um, 2-3: dois, 4: três
        gs = set()
        for j in range(0 if c == 0 else 1 if c == 1 else 2 if c < 4 else 3): gs.add(pool[(x >> (4 + 6 * j)) % len(pool)])
        if f == "netflix-movie.json" and n in (7, 90): gs.add(17)
        if f == "netflix-movie.json" and n == 150: gs.add(16)
        if gs: m["g"] = sorted(gs)
    json.dump(d, open(path, "w"), ensure_ascii=False, separators=(",", ":"))
print("semeado em", dst)
