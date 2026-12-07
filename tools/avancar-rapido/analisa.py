#!/usr/bin/env python3
"""Lê linhas «MEDIDA fim ...» de um ou mais registos e escreve a tabela (mediana e pior de N repetições) por caso.
Uso: analisa.py ROTULO=registo[,servidor.txt] [...]   (ex.: mac-antes=play-antes.log,servidor-antes.txt)
 - Barra e tempo: do último toque até a barra e o relógio mostrarem o destino final.
 - Quadro novo: do último toque até ao 1.º quadro novo mostrado (fim da pausa na contagem de quadros mostrados que começa no seek).
 - Retoma: do último toque até ao fim do buffer (estado "carregando" -> "tocando").
 - Seeks / Pedidos HTTP: seeks que chegaram ao player e pedidos Range novos ao servidor, por caso."""
import re, statistics, sys, collections

def lê(path):
    out = []
    for ln in open(path, errors="replace"):
        m = re.search(r"MEDIDA fim (.*)", ln)
        if m:
            d = dict(kv.split("=", 1) for kv in m.group(1).split() if "=" in kv)
            out.append({k: int(v) for k, v in d.items() if re.fullmatch(r"-?\d+", v)})
    return out

def pedidos(path):
    g = collections.defaultdict(list)
    try:
        for ln in open(path, errors="replace"):
            m = re.search(r"caso=(avancar|recuar)-(\d)-r\d+ pedidos=(\d+)", ln)
            if m: g[(int(m.group(2)), 1 if m.group(1) == "avancar" else -1)].append(int(m.group(3)))
    except OSError: pass
    return g

def med(xs):
    xs = [x for x in xs if x >= 0]
    return ("%d" % statistics.median(xs), "%d" % max(xs)) if xs else ("n/d", "n/d")

if __name__ == "__main__":
    gap = 100
    print("| Aparelho/versão | Toques | Salto | Reps | Barra e tempo (med / pior, ms) | Quadro novo (med / pior, ms) | Retoma (med / pior, ms) | Seeks por caso | Pedidos HTTP por caso |")
    print("|---|---|---|---|---|---|---|---|---|")
    for a in sys.argv[1:]:
        rot, p = a.split("=", 1)
        log, _, srv = p.partition(",")
        try: ls = lê(log)
        except OSError: print("| %s | sem registo |||||||" % rot); continue
        ped = pedidos(srv) if srv else {}
        g = collections.defaultdict(list)
        for r in ls: g[(r["toques"], 1 if r["delta"] > 0 else -1)].append(r)
        for (n, sg), rs in sorted(g.items(), key=lambda kv: (kv[0][1] < 0, kv[0][0])):
            ult = (n - 1) * gap
            vis = [r["visual_ms"] - ult if r["visual_ms"] >= 0 else -1 for r in rs]
            qua = [r["quadro_desde_ultimo_ms"] for r in rs]
            ret = [r["retoma_ms"] - ult if r.get("retoma_ms", -1) >= 0 else -1 for r in rs]
            sal = statistics.mean(r["saltos"] for r in rs)
            pe = ped.get((n, sg), [])
            v, q, t = med(vis), med(qua), med(ret)
            print("| %s | %d | %s10 s | %d | %s / %s | %s / %s | %s / %s | %g | %s |" % (rot, n, "+" if sg > 0 else "-", len(rs), v[0], v[1], q[0], q[1], t[0], t[1], sal, ("%.1f" % statistics.mean(pe)) if pe else "n/d"))
