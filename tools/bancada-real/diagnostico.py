#!/usr/bin/env python3
"""Diagnostico do vies (so o conjunto de desenvolvimento): erro com sinal contra o oraculo, falsos positivos fortes, alternativas no grupo. Uso: diagnostico.py RES_DIR"""
import glob, json, os, re, statistics, sys, zlib

RES = sys.argv[1]
films = []
for p in sorted(glob.glob(os.path.join(RES, "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    if "erro" not in j and j.get("motor") and j.get("motor_v5") and zlib.crc32(j["id"].encode()) % 10 >= 3:
        films.append(j)


def f0(x):
    return "?" if x is None else "%.0f" % x


def sg(a):
    return "/".join(f0(x) for x in (a or [None] * 3)[:3])


def q(xs, p):
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(p * len(xs)))] if xs else None


print("== (b) filmes DEV com a legenda original 'bate' (oraculo) e o v5 sem a mexer: erro com sinal cru (p10/p50/p90, ms; legenda - verdade)")
sel = [f for f in films if f["motor_v5"]["ativa_classe"] == "bate" and not f["motor_v5"]["alterada"] and f["motor_v5"].get("serr0") and f["motor_v5"]["serr0"][1] is not None]
for f in sel:
    m = f["motor_v5"]
    print("  %-34s certa0=%s v5=%s/%s serr0 p10/p50/p90=%s | erro abs mediano=%s | inicios n/med/corr=%s/%s/%s" % (f["id"][:34], m["certa0"], m["v5_estado"], m["kind"], sg(m["serr0"]), f0((m["err0"] or [0, None])[1]), m.get("on_n", "-"), f0(m.get("on_med")), f0(m.get("on_corr"))))
meds = [f["motor_v5"]["serr0"][1] for f in sel]
if meds:
    print("  -> n=%d; p50 do erro com sinal: mediana %.0f ms, p25 %.0f, p75 %.0f, min %.0f, max %.0f; positivos %d, negativos %d" % (len(meds), statistics.median(meds), q(meds, .25), q(meds, .75), min(meds), max(meds), sum(1 for x in meds if x > 0), sum(1 for x in meds if x < 0)))
    ab = [abs(x) for x in meds]
    print("  -> |p50|: mediana %.0f ms; |p50| >= 350: %d de %d" % (statistics.median(ab), sum(1 for x in ab if x >= 350), len(ab)))
print()
print("== (c) filmes DEV em que o v5 aplicou (FIX): erro com sinal DEPOIS (p10/p50/p90) e inicios")
for f in films:
    m = f["motor_v5"]
    if m["alterada"] and m.get("serr1"):
        print("  %-34s certa=%s estado=%s melhor=%s | antes %s | depois %s | inicios n/med/corr=%s/%s/%s" % (f["id"][:34], m["certa2"], m["v5_estado"], (m["v5_melhor"] or "")[:64], sg(m.get("serr0")), sg(m["serr1"]), m.get("on_n", "-"), f0(m.get("on_med")), f0(m.get("on_corr"))))
ap = [f["motor_v5"]["serr1"][1] for f in films if f["motor_v5"]["alterada"] and f["motor_v5"].get("serr1") and f["motor_v5"]["serr1"][1] is not None]
if ap:
    print("  -> n=%d; p50 do erro com sinal depois: mediana %.0f, p25 %.0f, p75 %.0f" % (len(ap), statistics.median(ap), q(ap, .25), q(ap, .75)))
allb = [f["motor"]["serr0"][1] for f in films if f["motor"]["ativa_classe"] in ("bate",) and f["motor"].get("serr0") and f["motor"]["serr0"][1] is not None]
if allb:
    print("  -> (todas as 'bate', cru) n=%d: p50 do erro com sinal: mediana %.0f, p25 %.0f, p75 %.0f" % (len(allb), statistics.median(allb), q(allb, .25), q(allb, .75)))
print()
print("== (d) falsos positivos fortes: a legenda original estava CERTA (certa0=1) e a melhor hipotese do v5 nao e 'sem correcao'")
for f in films:
    m = f["motor_v5"]
    if m["certa0"] == 1 and m["v5_estado"] in ("REJECT", "SEGMENT_MISMATCH", "NEED_MORE", "APPLY"):
        print("  %-34s estado=%s | melhor: %s | 2.a: %s | regioes=%s extra=%s | %s" % (f["id"][:34], m["v5_estado"], m["v5_melhor"], m["v5_segunda"], m["v5_regioes"], m["v5_extra"], m.get("v5_diag", "")))
for f in films:
    if "detour" in f["id"]:
        m = f["motor_v5"]
        print("  [detour] estado=%s ativa=%s certa0=%s | melhor: %s | 2.a: %s | %s | nota: %s" % (m["v5_estado"], m["ativa_classe"], m["certa0"], m["v5_melhor"], m["v5_segunda"], m.get("v5_diag", ""), m["nota"][:300]))
print()
print("== (e) recusas do v4 com legenda boa nao certa: alternativa no grupo da melhor hipotese (oraculo 'bate' = sem cortes)")
res = [f for f in films if f["motor"]["kind"] == "REFUSED" and f["pt_boas"] > 0 and f["motor"]["certa2"] != 1]
n_alt = n_ok = 0
for f in res:
    m = f["motor_v5"]
    pool = {}
    for it in (m.get("v5_pool") or "").split(";"):
        if it:
            a = it.split(":")
            pool[a[0]] = (a[1], a[2])
    bg = re.match(r"g(\d+)", m.get("v5_melhor") or "")
    bg = "g" + bg.group(1) if bg else None
    in_group = {k: v for k, v in pool.items() if v[0] == bg}
    bate = [k for k, v in in_group.items() if v[1] == "bate"]
    mem = (m.get("v5_membros") or "").strip()
    n_alt += 1 if bate else 0
    n_ok += 1 if (m["alterada"] and m["alt"]) else 0
    print("  %-34s v5=%s->%s troca=%s certaN1=%s grupo=%s membros(oraculo)=%s | 'bate' no grupo: %s | membros aceites: %s" % (f["id"][:34], m["v5_estado"], m["kind"], m["alt"], m.get("certaN1"), bg, ",".join("%s=%s" % (k, v[1]) for k, v in sorted(in_group.items())) or "-", ",".join(bate) or "nenhum", mem or "-"))
print("  -> %d recusas com legenda boa; com alternativa 'bate' no grupo: %d; em que o v5 trocou para outro membro: %d" % (len(res), n_alt, n_ok))
print()
print("== (f) fração das falas do FILME INTEIRO em [-900,+500] ms de um início de fala do VAD (legenda original / depois do motor / controlos +20 s e -45 s da depois); só dev, FIX ou classe 'outra_versao'")
for f in films:
    m = f["motor_v5"]
    v0, v1 = m.get("vad_frac0"), m.get("vad_frac1")
    if not v1 or v1[0] is None:
        continue
    if m["kind"] == "FIX" or (m.get("ativa_classe") == "outra_versao"):
        print("  %-34s classe_ativa=%s kind=%s certaN1=%s | antes=%s depois=%s (n=%s) ctrl+20s=%s ctrl-45s=%s" % (f["id"][:34], m.get("ativa_classe"), m["kind"], m.get("certaN1"), "%.2f" % v0[0] if v0 and v0[0] is not None else "-", "%.2f" % v1[0], f0(v1[1]), "%.2f" % v1[2] if v1[2] is not None else "-", "%.2f" % v1[3] if v1[3] is not None else "-"))
print()
print("== (g) trocas para outro membro do grupo (dev): evidência por região do membro e concordância")
for f in films:
    m = f["motor_v5"]
    if m.get("alt") and m["kind"] == "FIX" or (m.get("v5_membros") or "").strip():
        print("  %-34s v5=%s->%s troca=%s certa1=%s certaN1=%s" % (f["id"][:34], m["v5_estado"], m["kind"], m.get("alt"), m.get("certa1"), m.get("certaN1")))
        print("      membros: %s" % (m.get("v5_membros") or "-"))

print()
print("== (h) SO DIAGNOSTICO (oraculo, dev): recusas do v5 com legenda boa e o que daria aplicar a melhor hipotese a cada PT do grupo (fracao das falas em [-900,+500] e p50 do erro com sinal)")
rec = 0; recup = 0
for f in films:
    m = f["motor_v5"]
    if m["kind"] != "REFUSED" or f["pt_boas"] <= 0 or m.get("certaN1") == 1:
        continue
    h = m.get("v5_hip")
    rec += 1
    ok = h and h[0] is not None and h[0] >= 0.8 and h[1] is not None and -600 <= h[1] <= 300
    recup += 1 if ok else 0
    print("  %-34s v5=%-16s melhor=%s | hip: melhor membro frac=%s p50=%s n=%s idx=%s | ativa frac=%s p50=%s %s" % (f["id"][:34], m["v5_estado"], (m.get("v5_melhor") or "")[:60], "%.2f" % h[0] if h and h[0] is not None else "-", f0(h[1]) if h else "-", f0(h[2]) if h else "-", f0(h[3]) if h else "-", "%.2f" % h[4] if h and h[4] is not None else "-", f0(h[5]) if h else "-", "RECUPERAVEL" if ok else ""))
print("  -> %d recusas com legenda boa; recuperaveis (a melhor hipotese global dava 'certa' perceptual para algum PT do grupo): %d" % (rec, recup))
