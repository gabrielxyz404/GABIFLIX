#!/usr/bin/env python3
"""Escolha da legenda AO PLAY (sem audio): por passo (2 hash, 3 alinhada a referencia real, 4 maior grupo do consenso, 5 ordem atual) quantas vezes se aplica, acerta e erra no 1.o fotograma,
e a cascata cumulativa contra a ordem atual, por dobra (k=4, crc32 do id) e no total. So agregados. Uso: escolha.py RES_DIR [--sem-titulos]"""
import glob, json, os, sys, zlib

RES = sys.argv[1]
K = 4
ATE = int(os.environ.get("ESCOLHA_ATE", "4"))   # TEST2: so ate ao passo 3 (o passo 4 nao esta autorizado a ver o TEST2)
fs = []
for p in sorted(glob.glob(os.path.join(RES, "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    e = j.get("escolha_play")
    if "erro" in j or not e or "erro" in e:
        continue
    fs.append((j["id"], e))
fs.sort(key=lambda x: zlib.crc32(x[0].encode()))
dobra = {fid: i % K for i, (fid, _) in enumerate(fs)}
print("== ESCOLHA AO PLAY (sem audio; certa = criterio perceptual no 1.o fotograma, como o produto a mostra): %d filmes com pool; destes com legenda PT boa no pool: %d; sem verdade na ordem atual: %d" % (
    len(fs), sum(1 for _, e in fs if e["ha_boa"]), sum(1 for _, e in fs if e["r5"] == -1)))
print("   passo 1 (PT embutida): nao medivel na bancada (sem contentor); mede-se nos filmes reais")
print("   por passo, onde se aplica: aplica / certa / errada / sem verdade | a ordem atual (passo 5) nesses mesmos filmes: certa / errada")
for st, nm in [x for x in ((2, "hash"), (3, "alinhada a referencia real"), (4, "maior grupo do consenso")) if x[0] <= ATE]:
    ap = [e for _, e in fs if e["p%d" % st] >= 0]
    r = sum(1 for e in ap if e["r%d" % st] == 1); w = sum(1 for e in ap if e["r%d" % st] == 0); u = sum(1 for e in ap if e["r%d" % st] == -1)
    # mesma pergunta para a ordem atual nesses filmes
    r5 = sum(1 for e in ap if e["r5"] == 1); w5 = sum(1 for e in ap if e["r5"] == 0)
    dif = sum(1 for e in ap if e["p%d" % st] != 0)
    print("     passo %d %-28s aplica=%3d  certa=%3d  errada=%3d  sem_verdade=%3d | escolhe outra que a atual=%3d | ordem atual: certa=%3d errada=%3d" % (st, nm, len(ap), r, w, u, dif, r5, w5))
print()
print("   CASCATA cumulativa (primeiro passo que se aplica ganha) contra a ordem atual; ganho = atual nao certa e nova certa; perda = atual certa e nova errada; erro novo possivel = atual sem verdade e nova errada")
for nome, passos in [x for x in (("2", (2,)), ("2+3", (2, 3)), ("2+3+4", (2, 3, 4))) if max(x[1]) <= ATE]:
    tot = {"g": 0, "p": 0, "ep": 0, "certas": 0, "mudou": 0}
    lin = []
    for d in range(K):
        g = p = ep = ch = 0
        for fid, e in fs:
            if dobra[fid] != d:
                continue
            idx = 0; r = e["r5"]
            for st in passos:
                if e["p%d" % st] >= 0:
                    idx = e["p%d" % st]; r = e["r%d" % st]; break
            if idx != 0:
                ch += 1
            if e["r5"] != 1 and r == 1: g += 1
            if e["r5"] == 1 and r == 0: p += 1
            if e["r5"] == -1 and r == 0: ep += 1
        lin.append((g, p, ep, ch))
        tot["g"] += g; tot["p"] += p; tot["ep"] += ep; tot["mudou"] += ch
    ganha = sum(1 for g, p, ep, ch in lin if g > 0)
    passa = ganha >= K - 1 and tot["p"] == 0 and tot["ep"] == 0
    print("     passos %-6s por dobra (ganhos/perdas/erro-novo-possivel/escolhe-outra): %s | total ganhos=%d perdas=%d erro-novo-possivel=%d, escolhe outra em %d | dobras com ganho=%d -> %s" % (
        nome, "  ".join("D%d %d/%d/%d/%d" % ((d,) + lin[d]) for d in range(K)), tot["g"], tot["p"], tot["ep"], tot["mudou"], ganha, "PASSA" if passa else "nao passa"))
cert = sum(1 for _, e in fs if e["r5"] == 1)
print("   ordem atual: certa ao play em %d de %d filmes (%.1f%%); com legenda boa no pool: %d de %d" % (cert, len(fs), 100.0 * cert / max(1, len(fs)), sum(1 for _, e in fs if e["r5"] == 1 and e["ha_boa"]), sum(1 for _, e in fs if e["ha_boa"])))
perd = sum(1 for _, e in fs if e["ha_boa"] and e["r5"] != 1)
print("   filmes com boa no pool onde a atual NAO e certa ao play: %d (teto de ganho da escolha; o resto depende do alinhamento)" % perd)
