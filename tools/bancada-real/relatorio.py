#!/usr/bin/env python3
"""Agrega os resultados por filme da bancada real num relatório markdown (sem texto de legendas). Uso: relatorio.py RES_DIR SAIDA.md [catalogo.json]"""
import base64, collections, glob, gzip, json, os, random, re, statistics, sys, zlib

RES, OUT = sys.argv[1], sys.argv[2]
films = []
errs = []
for p in sorted(glob.glob(os.path.join(RES, "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    (errs if "erro" in j else films).append(j)
M = [f for f in films if f.get("motor")]


def pct(a, b):
    return "%d/%d (%.1f%%)" % (a, b, 100.0 * a / b) if b else "0/0"


def norm(s):
    s = re.sub(r"[0-9]+([.,][0-9]+)?", "N", s or "")
    return re.sub(r"\s+", " ", s).strip()[:90]


def conjunto(fid):
    """separação FIXA (pelo id, nunca pelos resultados): ~30 % dos filmes são TESTE (nunca usados para afinar), o resto DESENVOLVIMENTO"""
    return "teste" if zlib.crc32(fid.encode()) % 10 < 3 else "desenvolvimento"


# o conjunto de TESTE está fechado: só entra com TESTE=1 (nunca nos relatórios de afinação)
if os.environ.get("TESTE") != "1":
    films = [f for f in films if conjunto(f["id"]) == "desenvolvimento"]
    errs = [f for f in errs if conjunto(f.get("id", "")) == "desenvolvimento"]
    M = [f for f in films if f.get("motor")]


def boot(vals, n=2000, seed=7):
    """intervalo de confiança a 95 % por bootstrap sobre filmes: vals = lista de 0/1 (ou números); devolve (média, lo, hi)"""
    vals = list(vals)
    if not vals:
        return None
    rng = random.Random(seed)
    ms = sorted(sum(rng.choice(vals) for _ in vals) / len(vals) for _ in range(n))
    return sum(vals) / len(vals), ms[int(0.025 * n)], ms[int(0.975 * n)]


def ci(vals):
    r = boot(vals)
    return "n/d (0 filmes)" if r is None else "%.1f%% [IC95 %.1f–%.1f] (n=%d)" % (100 * r[0], 100 * r[1], 100 * r[2], len(list(vals)))


def quant(xs, q):
    xs = sorted(xs)
    return xs[min(len(xs) - 1, int(q * len(xs)))] if xs else 0


L = []
w = L.append
w("# Bancada real de legendas (FramePlay)\n")
w("Áudio real (archive.org, domínio público) + legendas PT/eng reais do addon público; verdade = oráculo denso (Silero + correlação por janelas de 75 s a cada 150 s, procura ±10 min, escalas de fps, troços).")
w("Motor = caminho do produto na JVM (SubtitleSync.parse/alignAll/prepareByDuration/rank -> analyzeNear -> NearFlow.finish -> verificação a meio). Certa = erro < 350 ms em >= 90 % das falas. Nada de texto de legendas.\n")
w("## Cobertura\n")
w("- filmes com resultado: %d (falharam: %d)" % (len(films), len(errs)))
for e in errs:
    w("  - %s: %s" % (e.get("id"), (e.get("erro") or "")[:120]))
fps = collections.Counter(f.get("fps_milli", 0) for f in films)
w("- fps do ficheiro: " + ", ".join("%s: %d" % (k, v) for k, v in sorted(fps.items())))
w("- com legenda do hash (m=h) entre as PT: %d filmes" % sum(1 for f in films if any(s.get("m", "").lower() in ("h", "hash", "moviehash") and s["kind"] == "pt" for s in f["subs"])))
w("- legendas PT descarregadas: %d; eng/ref: %d" % (sum(1 for f in films for s in f["subs"] if s["kind"] == "pt" and s["baixada"]), sum(1 for f in films for s in f["subs"] if s["kind"] != "pt" and s["baixada"])))
cls = collections.Counter(s.get("classe", "?") for f in films for s in f["subs"] if s["kind"] == "pt")
w("- classe do oráculo por legenda PT: " + ", ".join("%s %d" % kv for kv in cls.most_common()))
w("")
w("## Métricas finais (por filme)\n")
n = len(M)
r0 = [f["motor"]["certa0"] for f in M]; r1 = [f["motor"]["certa1"] for f in M]; r2 = [f["motor"]["certa2"] for f in M]
det = [f for f in M if f["motor"]["certa2"] >= 0]
teto = [f for f in M if f["pt_boas"] > 0]
teto_pool = [f for f in M if f["pt_boas_pool"] > 0]
w("| métrica | valor |\n|---|---|")
w("| filmes com motor | %d |" % n)
w("| teto: há legenda PT boa (bate/troços) entre as descarregadas | %s |" % pct(len(teto), n))
w("| teto: há legenda boa entre as 5 do pool | %s |" % pct(len(teto_pool), n))
w("| certa no 1.º fotograma (antes de áudio), sobre todos | %s |" % pct(sum(1 for x in r0 if x == 1), n))
w("| certa após o motor, sobre todos | %s |" % pct(sum(1 for x in r1 if x == 1), n))
w("| certa após a verificação a meio (final), sobre todos | %s |" % pct(sum(1 for x in r2 if x == 1), n))
w("| idem, só filmes com legenda boa no pool (teto) 1.º fotograma / motor / final | %s / %s / %s |" % (pct(sum(1 for f in teto_pool if f["motor"]["certa0"] == 1), len(teto_pool)), pct(sum(1 for f in teto_pool if f["motor"]["certa1"] == 1), len(teto_pool)), pct(sum(1 for f in teto_pool if f["motor"]["certa2"] == 1), len(teto_pool))))
w("| indeterminados (ativa sem verdade: parcial/sem prova) | %d |" % sum(1 for x in r2 if x < 0))
est = [f for f in M if f["motor"]["classe"] == "ESTRAGOU" or f["motor"]["classe_meio"] in ("ESTRAGOU", "ESTRAGOU_NO_MEIO")]
w("| ESTRAGOU (certa -> errada) | %d |" % len(est))
alt = [f for f in M if f["motor"]["alterada"]]
cat = [f for f in alt if f["motor"]["catastrofe"]]
w("| títulos alterados pelo motor | %d |" % len(alt))
w("| erro catastrófico (alterado e erro mediano > 1,0 s), meta < 0,5 %% | %s |" % pct(len(cat), len(alt)))
rec = [f for f in M if f["motor"]["kind"] == "REFUSED"]
rec_boa = [f for f in rec if f["pt_boas"] > 0 and f["motor"]["certa2"] != 1]
w("| recusas | %d |" % len(rec))
w("| recusas com legenda boa disponível (oportunidades perdidas) | %d |" % len(rec_boa))
b = [f["motor"]["bytes_est"] for f in M]
if b:
    w("| bytes de áudio lidos (estimativa = tamanho x janelas/duração): média / mediana / máx | %.1f / %.1f / %.1f MB |" % (statistics.mean(b) / 1e6, statistics.median(b) / 1e6, max(b) / 1e6))
    w("| janelas ouvidas: média / máx | %.1f / %d |" % (statistics.mean(f["motor"]["janelas"] for f in M), max(f["motor"]["janelas"] for f in M)))
    w("| tempo do motor (VAD + resolução) mediana / máx | %.1f s / %.1f s |" % (statistics.median(f["motor"]["total_ms"] for f in M) / 1000, max(f["motor"]["total_ms"] for f in M) / 1000))
w("")
w("## Métricas com intervalo de confiança (bootstrap por filme), por conjunto\n")
w("Conjuntos fixos pelo id do filme: TESTE ~30 % (nunca usado para afinar o motor) e DESENVOLVIMENTO. Aplicar = o motor alterou a legenda (corrigiu, trocou, ou corrigiu a meio).\n")
for nome in ("teste", "desenvolvimento", "todos"):
    S = [f for f in M if nome == "todos" or conjunto(f["id"]) == nome]
    w("### %s (%d filmes)\n" % (nome, len(S)))
    app = [f for f in S if f["motor"]["alterada"] and f["motor"]["certa2"] >= 0]
    w("- sincronização no arranque (certa no 1.º fotograma): " + ci([1 if f["motor"]["certa0"] == 1 else 0 for f in S]))
    w("- certa final (após motor e meio): " + ci([1 if f["motor"]["certa2"] == 1 else 0 for f in S]))
    w("- precisão de APLICAR (alterados que ficaram certos): " + ci([1 if f["motor"]["certa2"] == 1 else 0 for f in app]))
    w("- taxa de falso positivo (filmes em que o motor alterou e o resultado ficou errado, sobre todos): " + ci([1 if (f["motor"]["alterada"] and f["motor"]["certa2"] == 0) else 0 for f in S]))
    w("- erro catastrófico (alterado, erro mediano > 1,0 s) sobre alterados: " + ci([1 if f["motor"]["catastrofe"] else 0 for f in S if f["motor"]["alterada"]]))
    w("- cobertura (o motor decidiu, não recusou nem falhou): " + ci([1 if f["motor"]["kind"] in ("FIX", "OK") else 0 for f in S]))
    w("- cobertura útil (entre os filmes com legenda boa no pool, ficou certa): " + ci([1 if f["motor"]["certa2"] == 1 else 0 for f in S if f["pt_boas_pool"] > 0]))
    ms_ = [f["motor"]["total_ms"] for f in S]
    jn = [f["motor"]["janelas"] for f in S]
    by = [f["motor"]["bytes_est"] / 1e6 for f in S]
    w("- tempo de CPU do motor até à decisão (VAD+resolução, sem rede) mediana/p90/p95: %.1f / %.1f / %.1f s; janelas ouvidas %.0f / %.0f / %.0f; bytes lidos %.0f / %.0f / %.0f MB" % (
        quant(ms_, .5) / 1000, quant(ms_, .9) / 1000, quant(ms_, .95) / 1000, quant(jn, .5), quant(jn, .9), quant(jn, .95), quant(by, .5), quant(by, .9), quant(by, .95)))
    w("")
w("## Rótulos dos pares (filme, legenda)\n")
rot = collections.Counter(s.get("rotulo", "?") for f in films for s in f["subs"] if s["baixada"])
w("- " + ", ".join("%s %d" % kv for kv in rot.most_common()))
rot_pt = collections.Counter(s.get("rotulo", "?") for f in films for s in f["subs"] if s["baixada"] and s["kind"] == "pt")
w("- só PT: " + ", ".join("%s %d" % kv for kv in rot_pt.most_common()))
w("")
w("## Perfil dos filmes\n")
poucos = [f for f in M if f.get("falas_por_min", 0) < 5]
longo = [f for f in M if f.get("cauda_s", 0) > 240]
w("- pouco diálogo (< 5 falas/min na melhor legenda ou sem legenda boa): %d; genérico longo (> 4 min depois da última fala): %d" % (len(poucos), len(longo)))
w("- legendas PT-PT (por): %d, PT-BR (pob): %d; filmes com ambas: %d" % (sum(f.get("n_por", 0) for f in films), sum(f.get("n_pob", 0) for f in films), sum(1 for f in films if f.get("n_por", 0) and f.get("n_pob", 0))))
w("- \"muita música\": o VAD diz fala onde a legenda não tem (ver janelas com pico por legenda boa): filmes com cobertura do oráculo < 0,85 nas boas: %d" % sum(1 for f in films if any(s.get("classe") in ("bate", "bate_trocos") and s.get("cobertura", 1) < 0.85 for s in f["subs"])))
w("")
w("## Testes de regressão fixos (sobre os dados reais)\n")
r1 = [f for f in M if f["motor"]["certa0"] == 1]
r1f = [f for f in r1 if f["motor"]["alterada"]]
w("- R1 legenda certa -> NO_CHANGE: %d de %d passam; falham: %s" % (len(r1) - len(r1f), len(r1), ", ".join(f["id"] for f in r1f) or "nenhum"))
r2 = [f for f in M if f["motor"]["ativa_classe"] in ("outra_versao",) and f["pt_boas_pool"] == 0]
r2f = [f for f in r2 if f["motor"]["kind"] != "REFUSED"]
w("- R2 outra montagem (sem legenda boa no pool) -> recusar: %d de %d passam; falham: %s" % (len(r2) - len(r2f), len(r2), ", ".join(f["id"] for f in r2f) or "nenhum"))
r3 = [f for f in M if f.get("falas_por_min", 0) < 5 or f["motor"]["ativa_classe"] == "sem_prova"]
r3f = [f for f in r3 if not (f["motor"]["kind"] == "REFUSED" or f["motor"]["janelas"] <= 8) or f["motor"]["alterada"] and f["motor"]["certa2"] == 0]
w("- R3 pouco diálogo -> pedir mais ou recusar sem gastar muitos bytes (<= 8 janelas, nada alterado errado): %d de %d passam; falham: %s" % (len(r3) - len(r3f), len(r3), ", ".join(f["id"] for f in r3f) or "nenhum"))
w("")
w("### Classe final por filme\n")
c1 = collections.Counter(f["motor"]["classe"] for f in M); c2 = collections.Counter(f["motor"]["classe_meio"] for f in M)
w("- após o motor: " + ", ".join("%s %d" % kv for kv in c1.most_common()))
w("- após o meio: " + ", ".join("%s %d" % kv for kv in c2.most_common()))
mid = collections.Counter(("aplicada" if f["motor"]["meio_aplicada"] else (f["motor"]["meio"].split(":")[0])) for f in M)
w("- verificação a meio: " + ", ".join("%s %d" % kv for kv in mid.most_common()))
w("")
w("## Validação do oráculo (legendas da mesma versão têm de dar o mesmo modelo)\n")
tot = ag = 0
for f in films:
    m = re.match(r"pares=(\d+) concordam=(\d+)", f.get("coerencia", ""))
    if m:
        tot += int(m.group(1)); ag += int(m.group(2))
w("- pares (alinhados só por tempos de fala, sem áudio) com verdade nas duas pelo oráculo: %d; os modelos do oráculo concordam (>= 80 %% das falas a < 500 ms): %d (%.1f%%)" % (tot, ag, 100.0 * ag / tot if tot else 0))
w("- filmes com >= 1 par validado: %d" % sum(1 for f in films if re.match(r"pares=[1-9]", f.get("coerencia", ""))))
for f in films:
    if re.match(r"pares=[1-9]", f.get("coerencia", "")):
        w("  - %s: %s" % (f["id"], f["coerencia"]))
leads = [s["lead_med_ms"] for f in films for s in f["subs"] if s.get("lead_med_ms") is not None and s["kind"] == "pt"]
if leads:
    w("- viés de início de fala (VAD - legenda levada pelo modelo), mediana por legenda boa: mediana %.0f ms, p10 %.0f, p90 %.0f (n=%d)" % (statistics.median(leads), sorted(leads)[len(leads) // 10], sorted(leads)[len(leads) * 9 // 10], len(leads)))
res = [s["residuo_med_ms"] for f in films for s in f["subs"] if s.get("classe") in ("bate", "bate_trocos")]
if res:
    w("- resíduo do ajuste do oráculo (mediana das janelas): mediana %.0f ms, máx %.0f ms" % (statistics.median(res), max(res)))
w("")
w("## Casos falhados (não certos no fim), por causa\n")
fail = [f for f in M if f["motor"]["certa2"] != 1]
groups = collections.defaultdict(list)
for f in fail:
    m = f["motor"]
    if f["pt_boas"] == 0:
        key = "A. sem legenda boa nas PT (teto do sistema)"
    elif f["pt_boas_pool"] == 0:
        key = "B. há legenda boa nas PT mas NENHUMA entre as 5 do SubtitlePre"
    else:
        a = m["ativa_classe"]
        base = "C. boa no pool; ativa=%s; motor=%s%s" % (a, m["kind"], "+troca" if m["alt"] else "")
        why = norm(m["razao"] or m["etapa1_razao"])
        key = base + (" | " + why if m["kind"] in ("REFUSED", "ERROR") and why else "")
        if m["certa2"] < 0:
            key = "D. ativa sem verdade (parcial/sem prova)"
    groups[key].append(f)
for k in sorted(groups):
    g = groups[k]
    w("### %s: %d filmes\n" % (k, len(g)))
    for f in g:
        m = f["motor"]
        e = m["err1"] or [None] * 4
        w("- %s | fim_fotograma %.0f%% | motor=%s %s | 1ªjanela_aceite=%s z=%.1f | erro mediana/máx após motor: %s/%s ms | janelas=%d | classe=%s/%s | boas PT %d (pool %d) | ativa #%d(%s) escolhida #%d(%s)" % (
            f["id"], 100 * ((m["err0"] or [0])[0] or 0), m["kind"], ("escala %.4f desl %.0f" % (m["escala"], m["deslocamento_ms"])) if m["kind"] == "FIX" else "", m["etapa1_aceite"], m["etapa1_z"],
            "%.0f" % e[1] if e[1] is not None else "?", "%.0f" % e[2] if e[2] is not None else "?", m["janelas"], m["classe"], m["classe_meio"], f["pt_boas"], f["pt_boas_pool"], m["ativa_idx"], m["ativa_classe"], m["escolhida_idx"], m["escolhida_classe"]))
        if m["nota"]:
            w("  - nota do motor: %s" % m["nota"][:300])
    w("")
w("## Estragou e catástrofes\n")
for f in est + [x for x in cat if x not in est]:
    m = f["motor"]
    w("- %s: %s/%s, motor=%s escala %.4f desl %.0f ms, erro mediano final %s ms | %s" % (f["id"], m["classe"], m["classe_meio"], m["kind"], m["escala"], m["deslocamento_ms"], (m["err2"] or m["err1"] or [None, None])[1], m["nota"][:250]))
w("")
w("## Tabela por filme\n")
w("| filme | dur (min) | fps | PT | boas | pool boas | ativa | 1.º fot. | motor | final | classe | janelas | MB |\n|---|---|---|---|---|---|---|---|---|---|---|---|---|")
for f in M:
    m = f["motor"]
    w("| %s | %d | %s | %d | %d | %d | %s | %s | %s | %s | %s | %d | %.0f |" % (f["id"][:30], f["dur_ms"] // 60000, f["fps_milli"], f["pt_n"], f["pt_boas"], f["pt_boas_pool"], m["ativa_classe"], m["certa0"], m["certa1"], m["certa2"], m["classe_meio"], m["janelas"], m["bytes_est"] / 1e6))
txt = "\n".join(L) + "\n"
open(OUT, "w", encoding="utf-8").write(txt)
print("\n".join(L[:60]))
b64 = base64.b64encode(gzip.compress(txt.encode("utf-8"))).decode()
print("=====RELATORIO-INICIO %d" % len(b64))
for i in range(0, len(b64), 400):
    print("RP " + b64[i:i + 400])
print("=====RELATORIO-FIM")
