#!/usr/bin/env python3
"""Erro de sincronia da legenda no ecrã, em ms, a partir do registo do player (adb logcat -v epoch).
Cada linha "legenda do app: tempo T ms, atraso D ms, est E ms -> "texto"" é o instante em que uma fala APARECE (E = relógio interpolado que o desenho usa).
Para cada aparição compara com o início da fala certa (certa.srt, alinhada ao áudio pelo alass): erro = E - início + 100
(+150 da antecipação do desenho, -50 do passo de 100 ms do ciclo). Positivo = legenda tardia.
Uso: android-erro.py REGISTO CERTA.srt --t0 EPOCH_LANCAMENTO [--ttff EPOCH_1Q] [--final-depois EPOCH] [--so-ate EPOCH] [--tol 150] [--nome X] [--json]
Saída: erro mediano e p90 (|erro|) nas aparições depois de --final-depois, fração dentro de ±tol, e o tempo (s desde o 1.º quadro) a partir do qual
as 6 aparições seguintes ficam todas dentro de ±(tol+100) ("certa desde"). Saltos do utilizador (linhas 'teste: ação do usuário seek') excluem 6 s."""
import argparse, re, sys, statistics, json
ap = argparse.ArgumentParser()
ap.add_argument("log"); ap.add_argument("certa")
ap.add_argument("--ttff", type=float, default=0.0)
ap.add_argument("--final-depois", type=float, default=0.0)
ap.add_argument("--so-ate", type=float, default=1e18)
ap.add_argument("--tol", type=int, default=150)
ap.add_argument("--nome", default="")
ap.add_argument("--json", action="store_true")
a = ap.parse_args()

def ms(t):
    h, m, s, z = re.match(r"(\d+):(\d+):(\d+)[,.](\d+)", t).groups()
    return ((int(h) * 60 + int(m)) * 60 + int(s)) * 1000 + int(z.ljust(3, "0")[:3])
def norm(t):
    t = re.sub(r"<[^>]*>|\{[^}]*\}", "", t).replace("\\N", " ").replace("\n", " ").replace("/", " ")
    return re.sub(r"[^0-9a-zA-ZÀ-ÿ]+", " ", t).strip().lower()
cues = []
for blk in re.split(r"\n\s*\n", open(a.certa, encoding="utf-8-sig").read().replace("\r\n", "\n")):
    m = re.search(r"(\d+:\d+:\d+[,.]\d+)\s*-->\s*(\d+:\d+:\d+[,.]\d+)\s*\n(.*)", blk, re.S)
    if m: cues.append((ms(m.group(1)), ms(m.group(2)), norm(m.group(3))))
cues.sort()
PRE = r"^\s*(\d+\.\d+)\s+\d+\s+\d+\s+[A-Z]\s+\S+\s*:\s*"
seeks, ev = [], []
for ln in open(a.log, encoding="utf-8", errors="replace"):
    ln = ln.rstrip("\n")
    m = re.match(PRE + r"teste: ação do usuário seek", ln)
    if m: seeks.append(float(m.group(1))); continue
    m = re.match(PRE + r'legenda do app: tempo (-?\d+) ms, atraso (-?\d+) ms(?:, est (-?\d+) ms)? -> "(.*)"$', ln)
    if not m: continue
    ep, t = float(m.group(1)), int(m.group(2))
    e = int(m.group(4)) if m.group(4) else t
    if ep > a.so_ate: continue
    if any(0 <= ep - sk <= 6 for sk in seeks): continue
    key = norm(m.group(5))[:20]
    if not key: continue
    best = None
    for s, en, tx in cues:
        if tx.startswith(key) and abs(s - e) < 8000:
            if best is None or abs(s - e) < abs(best - e): best = s
    if best is None: ev.append((ep, None)); continue
    ev.append((ep, e - best + 100))
ok = [(ep, er) for ep, er in ev if er is not None]
fin = [er for ep, er in ok if ep >= a.final_depois]
out = {"nome": a.nome, "aparicoes": len(ev), "casadas": len(ok), "finais": len(fin)}
if fin:
    ab = sorted(abs(x) for x in fin)
    out.update(mediana_ms=round(statistics.median(fin)), p90_abs_ms=round(ab[int(0.9 * (len(ab) - 1))]),
               dentro_tol=round(sum(1 for x in fin if abs(x) <= a.tol) / len(fin), 3))
since = None
for i in range(len(ok) - 6):
    if all(abs(er) <= a.tol + 100 for _, er in ok[i:i + 6]): since = ok[i][0]; break
out["certa_desde_s"] = None if since is None or not a.ttff else round(since - a.ttff, 1)
if a.json: print(json.dumps(out, ensure_ascii=False))
else: print(" ".join("%s=%s" % kv for kv in out.items()))
sys.exit(0 if fin and abs(statistics.median(fin)) <= a.tol else 1)
