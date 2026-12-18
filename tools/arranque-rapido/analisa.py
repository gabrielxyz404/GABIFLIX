#!/usr/bin/env python3
"""Tabelas da prova «arranque e saltos rápidos». Uso: analisa.py PASTA_RAW PERFIL REDE
Lê PASTA_RAW/PERFIL-REDE-VARIANTE-A<n>.txt (aberturas a frio), -S.txt (sessão: paragens nos primeiros 2 min) e -B.txt (saltos).
 A total  = do «am start» (relógio do aparelho) ao evento Vout (1.º quadro), em ms; A perf = o mesmo desde o onCreate (marcas GFPERF); A andar = até o tempo do filme avançar.
 B quadro = do toque ao 1.º quadro novo (sonda «taps», com a janela de junção dos toques incluída)."""
import re, sys, os, statistics, glob, collections

def med(xs):
    xs = [x for x in xs if x is not None and x >= 0]
    return (statistics.median(xs), max(xs)) if xs else (None, None)
def f(x): return "n/d" if x is None else ("%d" % round(x))
def mp(xs):
    m, w = med(xs); return "%s / %s" % (f(m), f(w))

def perf_lines(path):
    t0 = None; out = []; est = []
    for ln in open(path, errors="replace"):
        if ln.startswith("T0 "):
            try: t0 = float(ln.split()[1])
            except Exception: pass
            continue
        m = re.match(r"^(\d+\.\d+)\s+.*GFPERF\s*:\s*player \+(\d+) ms: (.*)$", ln)
        if m: out.append((float(m.group(1)), int(m.group(2)), m.group(3).strip())); continue
        m = re.match(r"^(\d+\.\d+)\s+.*ESTADO tempo=(\d+) tocando=(\w+)", ln)
        if m: est.append((float(m.group(1)), int(m.group(2)), m.group(3)))
    return t0, out, est

def passo(lines, prefixo):
    for ep, ms, txt in lines:
        if txt.startswith(prefixo): return ep, ms
    return None, None

def analisa_A(path):
    t0, L, _ = perf_lines(path)
    ev, vms = passo(L, "primeiro quadro"); ea, ams = passo(L, "tempo a andar")
    cr, crm = passo(L, "libvlc vai ser criado"); pr, prm = passo(L, "libvlc pronto"); pl, plm = passo(L, "play() chamado"); ui, uim = passo(L, "interface montada")
    r = dict(total=(ev - t0) * 1000 if ev and t0 else None, andar_total=(ea - t0) * 1000 if ea and t0 else None, vout=vms, andar=ams,
             libvlc=(prm - crm) if prm is not None and crm is not None else None, ate_play=plm, ui=uim,
             play_vout=(vms - plm) if vms is not None and plm is not None else None)
    return r

def analisa_S(path):
    t0, L, est = perf_lines(path)
    ea, ams = passo(L, "tempo a andar")
    par = [x for x in L if x[2].startswith("parou para encher")]
    parado = None
    if ea and est:
        e = est[-1]; wall = e[0] - ea
        # tempo parado = relógio desde que o tempo andou pela 1.ª vez, menos o tempo de filme que andou (o 1.º tempo a andar está perto de 0)
        tf = [x for x in L if x[2].startswith("tempo a andar")]
        m = re.search(r"\((\d+) ms\)", tf[0][2]) if tf else None
        parado = max(0.0, wall - (e[1] - (int(m.group(1)) if m else 0)) / 1000.0)
    return dict(paragens=len(par), parado_s=parado)

def analisa_B(path):
    g = collections.defaultdict(lambda: collections.defaultdict(list))
    for ln in open(path, errors="replace"):
        m = re.search(r"MEDIDA fim (.*)", ln)
        if not m: continue
        d = dict(kv.split("=", 1) for kv in m.group(1).split() if "=" in kv)
        try: delta = int(d["delta"])
        except Exception: continue
        n = int(d.get("toques", 1))
        q = int(d.get("quadro_desde_ultimo_ms", -1)); v = int(d.get("visual_ms", -1)); r = int(d.get("retoma_ms", -1))
        g[delta]["quadro"].append(q); g[delta]["visual"].append(v); g[delta]["retoma"].append(r - (n - 1) * 100 if r >= 0 else -1)
    return g

if __name__ == "__main__":
    raw, P, NET = sys.argv[1:4]
    variantes = []
    for p in sorted(glob.glob(os.path.join(raw, "%s-%s-*-A1.txt" % (P, NET)))):
        variantes.append(os.path.basename(p)[len("%s-%s-" % (P, NET)):-len("-A1.txt")])
    print("### %s, rede %s\n" % (P, NET))
    print("| Variante | A: am start → 1.º quadro (med / pior, ms) | A: no leitor (onCreate → 1.º quadro) | A: até o tempo andar | libVLC criar | onCreate → play() | play() → 1.º quadro | Paragens 2 min | Parado 2 min (s) | B +10 s quadro | B −10 s quadro | B +5 min quadro | B −5 min quadro | B +10 s retoma |")
    print("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    for v in variantes:
        A = [analisa_A(p) for p in sorted(glob.glob(os.path.join(raw, "%s-%s-%s-A*.txt" % (P, NET, v))))]
        A += [analisa_A(p) for p in glob.glob(os.path.join(raw, "%s-%s-%s-S.txt" % (P, NET, v)))]
        S = analisa_S(os.path.join(raw, "%s-%s-%s-S.txt" % (P, NET, v))) if os.path.exists(os.path.join(raw, "%s-%s-%s-S.txt" % (P, NET, v))) else dict(paragens=None, parado_s=None)
        B = analisa_B(os.path.join(raw, "%s-%s-%s-B.txt" % (P, NET, v))) if os.path.exists(os.path.join(raw, "%s-%s-%s-B.txt" % (P, NET, v))) else {}
        col = lambda k: mp([a[k] for a in A])
        bq = lambda d: mp(B[d]["quadro"]) if d in B else "n/d"
        print("| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s |" % (v, col("total"), col("vout"), col("andar"), col("libvlc"), col("ate_play"), col("play_vout"),
              S["paragens"] if S["paragens"] is not None else "n/d", ("%.1f" % S["parado_s"]) if S["parado_s"] is not None else "n/d",
              bq(10000), bq(-10000), bq(300000), bq(-300000), mp(B[10000]["retoma"]) if 10000 in B else "n/d"))
