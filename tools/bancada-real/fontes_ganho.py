#!/usr/bin/env python3
"""Ganho de disponibilidade por fonte (só o conjunto de DESENVOLVIMENTO). Uso: fontes_ganho.py RES_DIR FONTES_DIR SAIDA.md
RES_DIR = <id>.json da bancada (classe do oráculo por legenda); FONTES_DIR = <id>.fontes.json (idx -> fonte, variante pela etiqueta e pelo texto).
Disponibilidade = filmes com >= 1 legenda PT cuja classe do oráculo é bate/bate_trocos ("certa para a versão do ficheiro").
PT-PT certa = a legenda certa é PT-PT; PT-PT ou PT-BR certa = qualquer uma. Nunca usa o conjunto de teste."""
import glob, json, os, sys, zlib, itertools, collections

RES, FD, OUT = sys.argv[1:4]
GOOD = ("bate", "bate_trocos")


def dev(fid):
    return zlib.crc32(fid.encode()) % 10 >= 3


films = {}
for p in sorted(glob.glob(os.path.join(RES, "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    if "erro" in j or not dev(j["id"]):
        continue
    fp = os.path.join(FD, j["id"] + ".fontes.json")
    side = json.load(open(fp)) if os.path.exists(fp) else {}
    subs = []
    for s in j["subs"]:
        if s["kind"] != "pt":
            continue
        meta = side.get("subs", {}).get(str(s["idx"]), {})
        fonte = meta.get("fonte", "addon")
        etiq = meta.get("variante_etiqueta") or ("pt" if s["lang"] in ("por", "pt-pt") else "br")
        txt = meta.get("variante_texto", "?")
        # variante final: o texto manda quando é decisivo; senão a etiqueta
        var = txt if txt in ("pt", "br") else etiq
        subs.append({"fonte": fonte, "bom": s.get("classe") in GOOD, "var": var, "etiq": etiq, "txt": txt, "classe": s.get("classe")})
    films[j["id"]] = subs

N = len(films)
fontes = sorted({s["fonte"] for v in films.values() for s in v if s["fonte"] != "addon"})


def disp(usar, var=None, etiq_only=False):
    """filmes com >=1 legenda boa entre as fontes em `usar`; var = 'pt' limita a PT-PT"""
    n = 0
    for subs in films.values():
        for s in subs:
            if s["fonte"] in usar and s["bom"]:
                v = s["etiq"] if etiq_only else s["var"]
                if var is None or v == var:
                    n += 1
                    break
    return n


def pct(a):
    return "%d/%d (%.1f%%)" % (a, N, 100.0 * a / N) if N else "0/0"


L = []
w = L.append
w("# Ganho de disponibilidade por fonte (desenvolvimento, %d filmes com resultado)\n" % N)
w("Certa = oráculo bate/bate_trocos. Variante: texto (contagem de marcas PT-PT/PT-BR) quando decisivo, senão a etiqueta da fonte.\n")
base = {"addon"}
w("| fonte(s) | PT-PT certa | PT-PT ou PT-BR certa | ganho PT-PT | ganho PT-PT ou BR |")
w("|---|---|---|---|---|")
b_pt, b_all = disp(base, "pt"), disp(base)
w("| só addon OpenSubtitles (antes) | %s | %s | - | - |" % (pct(b_pt), pct(b_all)))
for f in fontes:
    u = base | {f}
    w("| addon + %s | %s | %s | %+d | %+d |" % (f, pct(disp(u, "pt")), pct(disp(u)), disp(u, "pt") - b_pt, disp(u) - b_all))
ss = {f for f in fontes if f.startswith("subsense_")}
if len(ss) > 1:
    u = base | ss
    w("| addon + SubSense (todas as origens) | %s | %s | %+d | %+d |" % (pct(disp(u, "pt")), pct(disp(u)), disp(u, "pt") - b_pt, disp(u) - b_all))
dir_ = {f for f in fontes if not f.startswith("subsense_")}
if ss and dir_:
    u = base | dir_
    w("| addon + fontes diretas (Podnapisi, YIFY) | %s | %s | %+d | %+d |" % (pct(disp(u, "pt")), pct(disp(u)), disp(u, "pt") - b_pt, disp(u) - b_all))
if len(fontes) > 1:
    u = base | set(fontes)
    w("| addon + todas | %s | %s | %+d | %+d |" % (pct(disp(u, "pt")), pct(disp(u)), disp(u, "pt") - b_pt, disp(u) - b_all))
w("")
w("## Cada fonte sozinha (sem o addon)\n")
w("| fonte | PT-PT certa | PT-PT ou PT-BR certa |\n|---|---|---|")
for f in ["addon"] + fontes:
    w("| %s | %s | %s |" % (f, pct(disp({f}, "pt")), pct(disp({f}))))
w("")
w("## Pela etiqueta da fonte apenas (sem a heurística de texto)\n")
w("| fonte(s) | PT-PT certa | PT-PT ou PT-BR certa |\n|---|---|---|")
w("| addon | %s | %s |" % (pct(disp(base, "pt", True)), pct(disp(base, None, True))))
u = base | set(fontes)
w("| addon + todas | %s | %s |" % (pct(disp(u, "pt", True)), pct(disp(u, None, True))))
w("")
w("## Contagens de legendas PT (dev)\n")
c = collections.Counter((s["fonte"], s["classe"]) for v in films.values() for s in v)
for f in ["addon"] + fontes:
    tot = sum(n for (ff, _), n in c.items() if ff == f)
    bons = sum(n for (ff, k), n in c.items() if ff == f and k in GOOD)
    pt = sum(1 for v in films.values() for s in v if s["fonte"] == f and s["var"] == "pt")
    br = sum(1 for v in films.values() for s in v if s["fonte"] == f and s["var"] == "br")
    w("- %s: %d legendas PT analisadas, %d certas; variante (texto/etiqueta) PT-PT %d, PT-BR %d" % (f, tot, bons, pt, br))
w("")
# filmes ganhos (ids): quais passam de sem PT certa a com
w("## Filmes que passam a ter PT certa (id)\n")
for f in fontes:
    ganhos = [fid for fid, v in films.items() if not any(s["bom"] for s in v if s["fonte"] == "addon") and any(s["bom"] for s in v if s["fonte"] == f)]
    w("- %s: %d (%s)" % (f, len(ganhos), ", ".join(ganhos[:30])))
open(OUT, "w", encoding="utf-8").write("\n".join(L) + "\n")
print("\n".join(L))
