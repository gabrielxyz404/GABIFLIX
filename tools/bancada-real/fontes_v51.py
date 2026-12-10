#!/usr/bin/env python3
"""Motor v5.1 sobre os mesmos filmes: so com o addon v3 (res-base) x v3 + fontes aprovadas (res-mais).
Uso: fontes_v51.py RES_BASE RES_MAIS FONTES_OUT SAIDA.md   (so desenvolvimento; so numeros, nunca texto de legendas)"""
import glob, json, os, sys, zlib, collections

B, M, FO, OUT = sys.argv[1:5]


def carrega(d):
    r = {}
    for p in glob.glob(os.path.join(d, "*.json")):
        if p.endswith(".tempos.json"):
            continue
        j = json.load(open(p, encoding="utf-8"))
        if "erro" not in j and j.get("motor_v5"):
            r[j["id"]] = j
    return r


b, m = carrega(B), carrega(M)
ids = sorted(i for i in b if i in m and zlib.crc32(i.encode()) % 10 >= 3)
fonte_de = {}
for i in ids:
    try:
        fj = json.load(open(os.path.join(FO, i + ".fontes.json"), encoding="utf-8"))
        fonte_de[i] = {int(k): v for k, v in fj["subs"].items()}
    except Exception:
        fonte_de[i] = {}


def conta(R, pred):
    return sum(1 for i in ids if pred(R[i]["motor_v5"], R[i]))


L = ["# Motor v5.1: so OpenSubtitles v3 x v3 + addons aprovados (dev, %d filmes com resultado nas duas corridas)\n" % len(ids)]
L.append("| metrica | so v3 | v3 + addons | diferenca |\n|---|---|---|---|")
for nome, pr in [
    ("Disponibilidade (ha PT boa no pool)", lambda mm, f: f["pt_boas_pool"] > 0),
    ("Selecao (a escolhida bate com a verdade)", lambda mm, f: f["pt_boas_pool"] > 0 and mm.get("escolhida_classe") in ("bate", "bate_trocos")),
    ("certa no fim (criterio antigo)", lambda mm, f: mm["certa2"] == 1),
    ("certa no fim (perceptual)", lambda mm, f: mm.get("certaN1", -1) == 1),
    ("certa no 1.o fotograma (perceptual)", lambda mm, f: mm.get("certaN0", -1) == 1),
    ("aplicou errado (perceptual)", lambda mm, f: mm["alterada"] and mm.get("certaN1", -1) == 0),
    ("ESTRAGOU", lambda mm, f: mm["classe"] == "ESTRAGOU" or mm["classe_meio"] in ("ESTRAGOU", "ESTRAGOU_NO_MEIO")),
    ("recusas", lambda mm, f: mm["kind"] == "REFUSED"),
]:
    x, y = conta(b, pr), conta(m, pr)
    L.append("| %s | %d | %d | %+d |" % (nome, x, y, y - x))

for rot, chave in [("certa no fim (perceptual)", lambda mm: mm.get("certaN1", -1) == 1), ("certa no fim (antigo)", lambda mm: mm["certa2"] == 1)]:
    ganhos = [i for i in ids if not chave(b[i]["motor_v5"]) and chave(m[i]["motor_v5"])]
    perdas = [i for i in ids if chave(b[i]["motor_v5"]) and not chave(m[i]["motor_v5"])]
    L.append("\n## %s: filmes que passam a certos (%d) e que deixam de o ser (%d)\n" % (rot, len(ganhos), len(perdas)))
    for tag, lst in (("ganha", ganhos), ("perde", perdas)):
        for i in lst:
            mm = m[i]["motor_v5"]
            idx = mm.get("escolhida_idx", -1)
            fonte = fonte_de[i].get(idx, {}).get("fonte", "addon base" if 0 <= idx < 1000 else "?")
            L.append("- %s %s: escolhida pela v3+addons = %s (classe %s)" % (tag, i, fonte, mm.get("escolhida_classe")))

# de que fonte vem a legenda escolhida e quantas vezes e boa
c = collections.Counter()
cb = collections.Counter()
for i in ids:
    mm = m[i]["motor_v5"]
    idx = mm.get("escolhida_idx", -1)
    if idx < 0:
        continue
    fonte = fonte_de[i].get(idx, {}).get("fonte", "addon base" if idx < 1000 else "?")
    c[fonte] += 1
    if mm.get("escolhida_classe") in ("bate", "bate_trocos"):
        cb[fonte] += 1
L.append("\n## Origem da legenda escolhida no fim (v3 + addons)\n\n| origem | escolhida | e certa (bate) |\n|---|---|---|")
for k, v in c.most_common():
    L.append("| %s | %d | %d |" % (k, v, cb[k]))
open(OUT, "w", encoding="utf-8").write("\n".join(L) + "\n")
print("\n".join(L))
