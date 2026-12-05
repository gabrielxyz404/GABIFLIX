#!/usr/bin/env python3
"""Mede, no registro do player, QUANDO e com que ERRO a legenda que o app mostra ficou certa (a verdade-de-campo é a legenda certa, alinhada pelo alass).
Cada linha "legenda do app: t=<ms> atraso=<ms> "<texto>"" é o instante (tempo do vídeo, já com o atraso aplicado) em que o texto APARECEU na tela.
Para cada uma acha na legenda certa a fala com o mesmo texto mais perto de t e calcula o erro em ms (positivo = a legenda apareceu tarde):
    erro = t - inicio_da_fala_certa + 100        (+150 da antecipação de propósito do app, overlayTolEarlyMs; -50 do passo de 100 ms do ciclo: a MESMA fórmula do android-erro.py)
Saídas (JSON numa linha, "PRECISAO {...}", e um resumo legível):
  t_certa_s    segundos desde o PRIMEIRO QUADRO (linha "primeiro quadro") até a legenda ficar certa de vez: a primeira linha a partir da qual TODAS as
               janelas de 5 linhas seguidas têm mediana do erro dentro de ±--tol (150 ms); null = nunca ficou
  erro_final_ms  mediana do erro das últimas --ultimas (8) linhas observadas; erro_p90_ms = percentil 90 do erro absoluto dessas
  estragou     1 se a legenda estava certa (janela de 5 linhas dentro de ±tol) e DEPOIS ficou fora (> 500 ms): nunca pode acontecer
  linhas, certas_pct   quantas linhas, e que fração tem |erro| <= tol_linha (--tol-linha, 400 ms: a mesma linha pode sair com até um passo do relógio de atraso)
Uso: precisao.py REGISTRO CERTA.srt --nome X [--tol 150] [--depois EPOCH] [--so-ate EPOCH] [--apos-salto 6] [--json SAIDA.json]
Sai com 0; quem chama decide o que é falha (o script só mede)."""
import argparse, json, re, statistics, sys

ap = argparse.ArgumentParser()
ap.add_argument("log"); ap.add_argument("certa")
ap.add_argument("--nome", default="")
ap.add_argument("--tol", type=int, default=150)
ap.add_argument("--tol-linha", type=int, default=400)
ap.add_argument("--depois", type=float, default=0.0)
ap.add_argument("--so-ate", type=float, default=1e18)
ap.add_argument("--ultimas", type=int, default=8)
ap.add_argument("--apos-salto", type=float, default=6.0)
ap.add_argument("--antecipa", type=int, default=100)
ap.add_argument("--json", default="")
a = ap.parse_args()


def ms(t):
    h, m, s, z = re.match(r"(\d+):(\d+):(\d+)[,.](\d+)", t).groups()
    return ((int(h) * 60 + int(m)) * 60 + int(s)) * 1000 + int(z.ljust(3, "0")[:3])


def norm(t):
    t = re.sub(r"<[^>]*>|\{[^}]*\}", "", t)
    t = t.replace("\\N", " ").replace("\n", " ").replace("/", " ")
    return re.sub(r"[^0-9a-zA-ZÀ-ÿ]+", " ", t).strip().lower()


cues = []
txt = open(a.certa, encoding="utf-8-sig").read().replace("\r\n", "\n")
for blk in re.split(r"\n\s*\n", txt):
    m = re.search(r"(\d+:\d+:\d+[,.]\d+)\s*-->\s*(\d+:\d+:\d+[,.]\d+)\s*\n(.*)", blk, re.S)
    if m:
        cues.append((ms(m.group(1)), ms(m.group(2)), norm(m.group(3))))
cues.sort()

t0 = None          # epoch do primeiro quadro
t_play = None      # epoch do play() (arranque)
t0_fallback = None
seeks = []
shown = []
est_lines = []     # (epoch, tempo ms) das linhas "estado=" (a cada 0,4 s): serve para achar as paradas REAIS do filme
for ln in open(a.log, encoding="utf-8", errors="replace"):
    ln = ln.rstrip("\n")
    m = re.match(r"([\d.]+) arranque: play\(\)", ln)
    if m and t_play is None:
        t_play = float(m.group(1)); continue
    m = re.match(r"([\d.]+) estado=(\d+) tempo=(\d+) ", ln)
    if m:
        est_lines.append((float(m.group(1)), int(m.group(3))))
    m = re.match(r"([\d.]+) primeiro quadro:", ln)
    if m and t0 is None:
        t0 = float(m.group(1)); continue
    m = re.match(r"([\d.]+) estado=5 tempo=([1-9]\d*) ", ln)
    if m and t0_fallback is None:
        t0_fallback = float(m.group(1))   # versão sem a linha "primeiro quadro": a primeira vez que o filme toca
    m = re.match(r"([\d.]+) seek: (\d+)", ln)
    if m:
        seeks.append(float(m.group(1))); continue
    m = re.match(r"([\d.]+) legenda do app: t=(-?\d+) atraso=(-?\d+) (.*)$", ln)
    if m:
        ep, t, d, rest = float(m.group(1)), int(m.group(2)), int(m.group(3)), m.group(4)
        if rest.strip() == "nada" or not rest.startswith('"'):
            continue
        shown.append((ep, t, d, norm(rest.strip('"'))))

if t0 is None:
    t0 = t0_fallback
if t0 is None:
    print("PRECISAO " + json.dumps({"nome": a.nome, "erro": "sem primeiro quadro no registro"}))
    sys.exit(0)

# paradas reais do filme: o tempo do vídeo não avança entre duas linhas "estado=" seguidas (>= 1,2 s) fora dos saltos do usuário
paradas = 0
parado_s = 0.0
run_start = None
for i in range(1, len(est_lines)):
    (e0, v0), (e1, v1) = est_lines[i - 1], est_lines[i]
    if t0 is None or e1 < t0 or e1 > t0 + 240 or any(-1 <= e1 - sk <= a.apos_salto for sk in seeks):
        run_start = None
        continue
    if v1 == v0 and v1 > 0:
        if run_start is None:
            run_start = e0
    else:
        if run_start is not None and e0 - run_start >= 1.2:
            paradas += 1
            parado_s += e0 - run_start
        run_start = None

rows = []   # (segundos desde o primeiro quadro, erro ms)
wrong = 0
for ep, t, d, key in shown:
    if ep < a.depois or ep > a.so_ate:
        continue
    if any(0 <= ep - sk <= a.apos_salto for sk in seeks):
        continue
    k = key[:20]
    if len(k) < 6:
        continue
    near = [s for s, e, tx in cues if tx.startswith(k)]
    if not near:
        wrong += 1
        continue
    s = min(near, key=lambda x: abs(x - t))
    if abs(s - t) > 30000:
        wrong += 1
        rows.append((ep - t0, 30000))
        continue
    rows.append((ep - t0, t - s + a.antecipa))

rows.sort()
n = len(rows)
res = {"nome": a.nome, "linhas": n, "sem_correspondente": wrong, "paradas": paradas, "parado_s": round(parado_s, 1),
       "arranque_s": None if t_play is None else round(t0 - t_play, 1)}
if n == 0:
    print("PRECISAO " + json.dumps(res)); sys.exit(0)


def med(i):
    return statistics.median([e for _, e in rows[i:i + 5]])


W = max(1, min(5, n))
good = [abs(statistics.median([e for _, e in rows[i:i + W]])) <= a.tol for i in range(0, n - W + 1)]
t_certa = None
for i in range(len(good)):
    if all(good[i:]):
        t_certa = rows[i][0]
        break
# mesmo que t_certa seja a primeira linha: a legenda já estava certa desde o início
last = rows[-a.ultimas:]
errs = [e for _, e in last]
res["erro_final_ms"] = int(statistics.median(errs))
res["erro_p90_ms"] = int(sorted(abs(e) for e in errs)[int(0.9 * (len(errs) - 1))])
res["t_certa_s"] = None if t_certa is None else round(t_certa, 1)
res["primeira_linha_s"] = round(rows[0][0], 1)
res["certas_pct"] = round(100.0 * sum(1 for _, e in rows if abs(e) <= a.tol_linha) / n, 1)
# estragou: esteve certa e depois ficou fora por mais de 500 ms
est = 0
seen_good = False
for i in range(0, n - W + 1):
    m_ = abs(statistics.median([e for _, e in rows[i:i + W]]))
    if m_ <= a.tol:
        seen_good = True
    elif seen_good and m_ > 500:
        est = 1
res["estragou"] = est
res["atraso_final_ms"] = shown[-1][2] if shown else None
print("PRECISAO " + json.dumps(res, ensure_ascii=False))
print("%s: %d linhas; certa aos %s s do primeiro quadro; erro final %+d ms (p90 |erro| %d ms); %.0f%% das linhas a ±%d ms; estragou=%d" % (
    a.nome or a.log, n, res["t_certa_s"], res["erro_final_ms"], res["erro_p90_ms"], res["certas_pct"], a.tol_linha, est))
if a.json:
    json.dump(res, open(a.json, "w"), ensure_ascii=False)
