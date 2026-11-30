#!/usr/bin/env python3
"""Resumo da bancada do motor automatico: main (origin/main real) x antigo (so a ativa, sem por partes) x novo (ouvir uma vez/testar todas + por partes).
uso: aggregate_auto.py ARTS_DIR OUT_DIR"""
import glob, json, os, sys, collections

arts, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
rows = collections.defaultdict(dict)   # (title,var) -> {engine: rec}
titles = set()
for f in glob.glob(os.path.join(arts, "*", "*", "*.jsonl")):
    eng = os.path.basename(f)[:-6]
    if eng not in ("main", "antigo", "novo", "novo2"):
        continue
    for l in open(f, encoding="utf-8", errors="replace"):
        try:
            r = json.loads(l)
        except Exception:
            continue
        if r.get("rec") != "var":
            continue
        rows[(r["title"], r["var"])][eng] = r
        titles.add(r["title"])
ENG = ("main", "antigo", "novo", "novo2")
def grp(r):
    t, fam = r["type"], r["fam"]
    if t == "M": return "multi"
    if fam == "corte": return "corte"
    if t == "C": return "ja certa"
    if t == "X": return "outro titulo"
    if "25" in fam: return "escala 25/23.976 (S)"
    if "escala" in fam: return "escala 24/23.976 (S)"
    return "deslocamento (S)"
tab = collections.defaultdict(lambda: collections.defaultdict(collections.Counter))
sem = collections.Counter(); refus = collections.Counter(); reasons = {e: collections.Counter() for e in ENG}
ms = {e: [] for e in ENG}
for (t, v), d in rows.items():
    # so conta a variante se todos os motores que existem para ela rodaram (comparacao pareada: main so existe para C/S/X base)
    for e, r in d.items():
        g = grp(r)
        tab[e][g][r.get("cls", r.get("kind"))] += 1
        if r.get("cls") == "recusou":
            refus[e] += 1
            if not (r.get("reason") or "").strip() and not (r.get("diag") or "").strip():
                sem[e] += 1
            reasons[e][((r.get("reason") or r.get("diag") or "(sem motivo)").split("(")[0].split(":")[0].strip())[:60]] += 1
        if "ms" in r and r.get("kind") in ("FIX", "OK", "REFUSED"): ms[e].append(r["ms"])
L = ["# Bancada do motor automatico", "", "titulos: %d  variantes: %d" % (len(titles), len(rows)), ""]
for g in ("deslocamento (S)", "escala 24/23.976 (S)", "escala 25/23.976 (S)", "corte", "multi", "ja certa", "outro titulo"):
    L.append("## " + g)
    L.append("| motor | " + " | ".join(["n", "certo", "recusou", "ERRADO", "FALSO", "FALSO-ok", "MEXIDA", "intacta", "pulado", "ERROR"]) + " |")
    L.append("|---|" + "---|" * 10)
    for e in ENG:
        c = tab[e][g]
        n = sum(c.values())
        if not n: continue
        L.append("| %s | %d | %s |" % (e, n, " | ".join(str(c.get(k, 0)) for k in ("certo", "recusou", "ERRADO", "FALSO", "FALSO-ok", "MEXIDA", "intacta", "pulado", "ERROR"))))
    L.append("")
L.append("## Recusas sem motivo (o relatorio dizia '(sem motivo)')")
for e in ENG: L.append("- %s: %d de %d recusas" % (e, sem[e], refus[e]))
L.append("")
L.append("## Motivos das recusas (novo)")
for k, n in reasons["novo"].most_common(25): L.append("- %d x %s" % (n, k))
L.append("")
for e in ENG:
    if ms[e]:
        v = sorted(ms[e]); L.append("- tempo por variante (%s): mediana %d ms, p95 %d ms" % (e, v[len(v) // 2], v[int(len(v) * .95)]))
# segurança: falsos aceites e mexidas
L.append("")
L.append("## Seguranca (FALSO / MEXIDA / ERRADO por motor)")
for e in ENG:
    fa = sum(tab[e][g]["FALSO"] for g in tab[e]); fo = sum(tab[e][g]["FALSO-ok"] for g in tab[e]); mx = sum(tab[e][g]["MEXIDA"] for g in tab[e]); er = sum(tab[e][g]["ERRADO"] for g in tab[e])
    L.append("- %s: falso aceite (aplicou em outro titulo) = %d, 'ja esta certa' em outro titulo = %d, certa mexida = %d, aceite errado = %d" % (e, fa, fo, mx, er))
# medida (so medida, a zona morta nao muda): deslocamento que o motor MEDE nas legendas que ja estavam certas (variante 'certa', tipo C)
L.append("")
L.append("## Deslocamento medido em legendas ja certas (variante 'certa'; so medida)")
for e in ENG:
    xs = []
    for (t, v), d in rows.items():
        r = d.get(e)
        if r and r.get("type") == "C" and r.get("var") == "certa" and r.get("kind") in ("OK", "FIX", "REFUSED"):
            xs.append(r)
    if not xs: continue
    kinds = collections.Counter(r["kind"] for r in xs)
    off = sorted(abs(r.get("raw", r.get("target", 0)) or 0) for r in xs if r["kind"] != "REFUSED")
    sc = sorted(abs((r.get("scale") or 1.0) - 1.0) for r in xs if r["kind"] != "REFUSED")
    L.append("- %s: n=%d tipos=%s |deslocamento medido| mediana=%s p90=%s max=%s ms; |escala-1| max=%s" % (e, len(xs), dict(kinds), off[len(off)//2] if off else "-", off[int(len(off)*.9)] if off else "-", off[-1] if off else "-", ("%.5f" % sc[-1]) if sc else "-"))
# lista dos casos graves do novo
L.append("")
L.append("## Casos graves do novo (FALSO, MEXIDA, ERRADO)")
for (t, v), d in sorted(rows.items()):
    r = d.get("novo")
    if r and r.get("cls") in ("FALSO", "MEXIDA", "ERRADO"):
        L.append("- %s | %s | %s | %s" % (t, v, r.get("cls"), (r.get("diag") or "")[:200]))
open(os.path.join(out, "resumo-motorauto.md"), "w").write("\n".join(L) + "\n")
json.dump({e: {g: dict(c) for g, c in tab[e].items()} for e in ENG}, open(os.path.join(out, "tabela.json"), "w"), indent=1)
print("\n".join(L))
