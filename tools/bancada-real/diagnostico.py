#!/usr/bin/env python3
"""Diagnostico do vies (so o conjunto de desenvolvimento): erro com sinal contra o oraculo, falsos positivos fortes, alternativas no grupo. Uso: diagnostico.py RES_DIR"""
import glob, json, os, re, statistics, sys, zlib

RES = sys.argv[1]
films = []
for p in sorted(glob.glob(os.path.join(RES, "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    if "erro" not in j and j.get("motor") and j.get("motor_v5") and (os.environ.get("TODOS") == "1" or ((zlib.crc32(j["id"].encode()) % 10 < 3) if os.environ.get("TESTE") == "1" else (zlib.crc32(j["id"].encode()) % 10 >= 3))):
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
print()
print("== (i) 1.o fotograma por referencia com hash (m=h), so dev: referencias nao-PT com m=h baixadas; no grupo da ativa; grupo unanime; 'certa' perceptual se a transformacao ativa->pivo->referencia fosse aplicada antes de tocar (oraculo)")
n_all = n_any = n_grp = n_un = n_sim = n_gain = n_bad = n_refbate = 0
for f in films:
    m = f["motor_v5"]
    h = m.get("v5_h1")
    if not h:
        continue
    n_all += 1
    if h[0] and h[0] > 0:
        n_any += 1
    if h[1] and h[1] > 0 and h[2]:
        pass
    sim = h[6]
    if h[0] and h[0] > 0:
        print("  %-34s refs_hash=%s no_pool_v5=%s grupo_da_ativa(ref)=%s unanime=%s ref_oraculo_bate=%s | sim frac=%s p50=%s certaN_sim=%s | certaN0_atual=%s" % (f["id"][:34], f0(h[0]), f0(h[1]), "sim" if h[6] is not None and h[6] >= 0 else "nao", f0(h[3]), f0(h[7]), "%.2f" % h[4] if h[4] is not None else "-", f0(h[5]), f0(h[6]), m.get("certaN0")))
    if sim is not None and sim >= 0:
        n_grp += 1
        n_un += 1 if h[3] else 0
        n_refbate += 1 if h[7] == 1 else 0
        if h[3]:
            n_sim += 1 if sim == 1 else 0
            n_gain += 1 if sim == 1 and m.get("certaN0") != 1 else 0
            n_bad += 1 if sim == 0 and m.get("certaN0") == 1 else 0
print("  -> %d filmes dev com resultado v5; com >=1 referencia m=h: %d; com a referencia hash no grupo da ativa: %d (unanimes: %d, ref 'bate' no oraculo: %d); certa no 1.o fotograma se aplicado (unanimes): %d; ganhos sobre o atual: %d; estragos (certa->errada): %d" % (n_all, n_any, n_grp, n_un, n_refbate, n_sim, n_gain, n_bad))

print()
print("== (j) SO_DESLOCAMENTO (oraculo, dev): pares filme x legenda PT em que UM unico deslocamento (escala 1 ou de fps conhecida) deixa >=80% das falas em [-900,+500]; inclui os rotulados bate_trocos")
SD = []   # (filme, sub, frac, k, off)
for f in films:
    for s in f.get("subs", []):
        sd = s.get("so_desl")
        if s.get("kind") == "pt" and sd and sd[0] is not None and sd[0] >= 0.8:
            SD.append((f, s, sd))
pares = len(SD)
por_classe = {}
for f, s, sd in SD:
    por_classe[s.get("classe")] = por_classe.get(s.get("classe"), 0) + 1
pt_bons = sum(1 for f in films for s in f.get("subs", []) if s.get("kind") == "pt" and s.get("classe") in ("bate", "bate_trocos"))
fs = {}
for f, s, sd in SD:
    fs.setdefault(f["id"], f)
print("  pares PT com verdade (bate/bate_trocos): %d; destes SO_DESLOCAMENTO: %d (por classe do oraculo: %s); filmes dev com >=1: %d de %d" % (pt_bons, pares, por_classe, len(fs), len(films)))
escalas = {}
for f, s, sd in SD:
    k = int(sd[1]); escalas[k] = escalas.get(k, 0) + 1
print("  escala do melhor deslocamento unico (indice do dominio do oraculo; 0 = escala 1): %s" % dict(sorted(escalas.items())))


def causa(m):
    t = " ".join(str(m.get(k) or "") for k in ("nota", "v5_diag", "v5_melhor")).lower()
    if m.get("kind") != "REFUSED":
        return "aplicou_errado"
    if "segment_mismatch" in t or "segment" in t:
        return "SEGMENT_MISMATCH"
    if "contradi" in t:
        return "contradicao"
    est = m.get("v5_estado") or "?"
    mg = m.get("v5_margem")
    if est in ("NEED_MORE", "REJECT") and mg is not None and mg < 2.5:
        return "pico_ambiguo(%s)" % est
    return est


for etiqueta, chave in (("v4", "motor"), ("v5", "motor_v5")):
    nok = nbad = nref = nestr = 0
    causas = {}
    det = []
    for fid, f in sorted(fs.items()):
        m = f.get(chave)
        if not m:
            continue
        if m.get("certaN1") == 1:
            nok += 1
            if m.get("certaN0") == 0 and m.get("kind") == "REFUSED":
                pass
        else:
            nbad += 1
            c = causa(m) if chave == "motor_v5" else ("recusou" if m.get("kind") == "REFUSED" else "aplicou_errado")
            causas[c] = causas.get(c, 0) + 1
            det.append((fid, c, m))
        if m.get("certaN0") == 1 and m.get("certaN1") == 0:
            nestr += 1
    print("  %s: filmes SO_DESLOCAMENTO certos no fim: %d de %d (%.0f%%); falhas: %d; estragou: %d; causas das falhas: %s" % (etiqueta, nok, len(fs), 100.0 * nok / max(1, len(fs)), nbad, nestr, causas))
    if chave == "motor_v5":
        for fid, c, m in det:
            print("      %-34s %-18s estado=%s margem=%s melhor=%s | %s" % (fid[:34], c, m.get("v5_estado"), f0(m.get("v5_margem")), (m.get("v5_melhor") or "")[:70], (m.get("nota") or "")[:90]))

# ---------------------------------------------------------------------------------------------------------------------------------------------
# (k) VARIANTES DO ARBITRO sobre as mesmas janelas (so dev): o efeito de afrouxar cada regra sozinha, do "mais cobertura antes de recusar" (a) e do refino fino (f1/f2/f3)
print()
print("== (k) VARIANTES do arbitro (dev, mesmas janelas): ganho em filmes SO_DESLOCAMENTO certos e erros NOVOS contra o v5.1 de base")
print("   2.a corrida: seg=orc12+contra1+cobmin10; tol150=tolerancia da verificacao final 350->150 ms; ref800=teto do refino e clamp dos inicios 400->800 ms; total=seg+tol150+ref800")
print("   regras: contra1=1 regiao contradiz ja nao veta; tercos0=sem regra dos tercos; cobmin10=cobertura minima 10%; big3=bigShift 3 regioes/25%; fam25=familia 1,001 a 25%; margem15=margem 1,5;")
print("   orc12=ate 12 janelas; a=mais cobertura antes de recusar (so cobertura bloqueia, Z e margem chegam, 0 contradicoes) com ate 12 janelas; f1=refino fino: pico dos inicios sobre TODAS as janelas (-130 ms);")
print("   f2=o mesmo so nas janelas longas; f3=mediana dos residuos por fala; semmembro=sem troca de membro; todas=contra1+tercos0+cobmin10+big3+fam25+a; todas_sem_X = todas menos X; todas+fN = todas + refino fino")
var_films = [f for f in films if f.get("variantes_v5")]
if not var_films:
    print("  (sem variantes nesta corrida)")
else:
    nomes = list(var_films[0]["variantes_v5"].keys())
    sd_ids = set(fs.keys())


    def ok(m):
        return m is not None and m.get("certaN1") == 1


    def dano(m):
        # erro NOVO possivel: catastrofe, estragou (certaN0=1 -> certaN1=0) ou aplicou errado (alterada e certaN1=0)
        if m is None:
            return []
        t = []
        if m.get("catastrofe"):
            t.append("catastrofe")
        if m.get("certaN0") == 1 and m.get("certaN1") == 0:
            t.append("estragou")
        if m.get("alterada") and m.get("certaN1") == 0:
            t.append("aplicou_errado")
        return t


    base_sd_ok = sum(1 for fid in sd_ids if ok((next(f for f in var_films if f["id"] == fid) if any(f["id"] == fid for f in var_films) else {}).get("motor_v5")))
    nbase_all = sum(1 for f in var_films if ok(f["motor_v5"]))
    print("  filmes com variantes: %d; SO_DESLOCAMENTO entre eles: %d; certos no fim (base): SO_DESL=%d, todos=%d de %d" % (len(var_films), len(sd_ids & {f["id"] for f in var_films}), base_sd_ok, nbase_all, len(var_films)))
    print("  %-22s %6s %6s %6s | %9s %9s | %5s %5s %5s | %6s %6s | %s" % ("variante", "SD_ok", "ganha", "perde", "todos_ok", "d_todos", "catas", "estr", "apl.err", "ja_nao", "ja_>100", "erros NOVOS (filme:tipo) / ganhos SD"))
    base_dano = {f["id"]: dano(f["motor_v5"]) for f in var_films}
    resumo = {}
    avisos = []
    for nome in nomes:
        sdok = ganha = perde = todos = 0
        novos = []
        gan = []
        c_cat = c_estr = c_apl = 0
        for f in var_films:
            vm = f["variantes_v5"].get(nome)
            if not vm or "erro" in vm:
                continue
            bm = f["motor_v5"]
            if ok(vm):
                todos += 1
            if f["id"] in sd_ids:
                if ok(vm):
                    sdok += 1
                if ok(vm) and not ok(bm):
                    ganha += 1
                    gan.append(f["id"][:18])
                if ok(bm) and not ok(vm):
                    perde += 1
            dv, db = dano(vm), base_dano[f["id"]]
            for t in dv:
                if t not in db:
                    novos.append("%s:%s" % (f["id"][:18], t))
                    if t == "catastrofe":
                        c_cat += 1
                    elif t == "estragou":
                        c_estr += 1
                    else:
                        c_apl += 1
        # as ja-certas (certaN0=1): deixam de estar certas / o |p50| do erro piora mais de 100 ms
        ja_nao = ja_pior = 0
        for f in var_films:
            vm = f["variantes_v5"].get(nome)
            bm = f["motor_v5"]
            if not vm or "erro" in vm or bm.get("certaN0") != 1:
                continue
            if vm.get("certaN1") != 1:
                ja_nao += 1
            a0, a1 = (bm.get("serr1") or [None, None])[1], (vm.get("serr1") or [None, None])[1]
            if a0 is not None and a1 is not None and abs(a1) - abs(a0) > 100:
                ja_pior += 1
        perdidos = [f["id"][:22] for f in var_films if f["id"] in sd_ids and ok(f["motor_v5"]) and not ok(f["variantes_v5"].get(nome))]
        pioradas = [f["id"][:22] for f in var_films if f["motor_v5"].get("certaN0") == 1 and (f["motor_v5"].get("serr1") or [None, None])[1] is not None and (f["variantes_v5"].get(nome) or {}).get("serr1") and abs(f["variantes_v5"][nome]["serr1"][1]) - abs(f["motor_v5"]["serr1"][1]) > 100]
        if perdidos or pioradas:
            avisos.append("      %-22s perde (SD certos na base): %s | ja-certas com |p50| +100 ms: %s" % (nome, ",".join(perdidos) or "-", ",".join(pioradas) or "-"))
        resumo[nome] = (sdok, ganha, perde, todos, c_cat, c_estr, c_apl, novos, gan)
        print("  %-22s %6d %+6d %6d | %9d %+9d | %5d %5d %5d | %6d %6d | %s || %s" % (nome, sdok, ganha, perde, todos, todos - nbase_all, c_cat, c_estr, c_apl, ja_nao, ja_pior, ",".join(novos[:6]) or "0 erros novos", ",".join(gan[:8])))
    for a in avisos:
        print(a)
    print("  (SD_ok = filmes SO_DESLOCAMENTO certos no fim com a variante; ganha/perde = contra a base; erros novos = catastrofe / estragou (certa->errada) / aplicou errado que a base nao tinha)")
    print()
    print("  -- por falha SO_DESLOCAMENTO da base: que variantes a deixam certa (e a regra que decidiu na base)")
    for fid in sorted(sd_ids):
        f = next((x for x in var_films if x["id"] == fid), None)
        if f is None or ok(f["motor_v5"]):
            continue
        bm = f["motor_v5"]
        quais = [n for n in nomes if ok(f["variantes_v5"].get(n)) and "erro" not in f["variantes_v5"].get(n, {})]
        print("      %-34s base=%-16s margem=%s | regra: %s | certa com: %s" % (fid[:34], bm.get("v5_estado"), f0(bm.get("v5_margem")), (bm.get("v5_why") or "")[:200], ",".join(quais) or "nenhuma"))
        for n in [x for x in ("safe", "safe+adaptfb+refmore") if x in nomes]:
            vm = f["variantes_v5"].get(n) or {}
            print("          %-8s estado=%s melhor=%s janelas=%s extra=%s | %s" % (n, vm.get("v5_estado"), (vm.get("v5_melhor") or "")[:60], vm.get("janelas"), vm.get("v5_extra"), (vm.get("why") or "")[:140]))
    print()
    print("  -- refino fino: filmes ja-certos (certaN0=1) e o que cada refino lhes faz; e os APPLY errados de base (deslocamento fino)")
    for nome in [x for x in ("f1", "f2", "f3", "tol150", "ref800", "total") if x in nomes]:
        pior = []; mexeu = 0; melhor = []; dp = []
        for f in var_films:
            bm, vm = f["motor_v5"], f["variantes_v5"].get(nome) or {}
            if vm.get("fino_ms") is not None:
                mexeu += 1
            if bm.get("certaN0") == 1 and (bm.get("serr1") or [None, None])[1] is not None and (vm.get("serr1") or [None, None])[1] is not None:
                dp.append(abs(vm["serr1"][1]) - abs(bm["serr1"][1]))
            if bm.get("certaN0") == 1 and not ok(vm):
                pior.append(f["id"][:18])
            if not ok(bm) and ok(vm) and vm.get("fino_ms") is not None:
                melhor.append("%s(%+.0f)" % (f["id"][:18], vm["fino_ms"]))
        print("      %-4s mexeu_em=%d filmes; ja-certos que ficam NAO certos (piora): %s; passam a certos com o refino: %s; ja-certos: |p50| depois-antes mediana=%s ms, piora >100 ms em %d de %d" % (nome, mexeu, ",".join(pior) or "nenhum", ",".join(melhor) or "nenhum", f0(q(dp, 0.5)) if dp else "-", sum(1 for x in dp if x > 100), len(dp)))
    for fid in ("aashiqui_2_tt2203308", "sherlock_holmes_secret_weapon_tt0035317", "house_on_haunted_hill_tt0051744", "at_war_with_army_tt0042209", "secret_agent_tt0028231"):
        f = next((x for x in var_films if x["id"] == fid), None)
        if not f:
            continue
        bm = f["motor_v5"]
        lin = []
        for nome in [x for x in ("seg", "tol150", "ref800", "total") if x in nomes]:
            vm = f["variantes_v5"].get(nome) or {}
            lin.append("%s:%s/%s/p50=%s/fino=%s" % (nome, vm.get("kind"), vm.get("certaN1"), f0((vm.get("serr1") or [None, None])[1]), f0(vm.get("fino_ms"))))
        print("      %-34s base=%s/%s p50=%s | %s" % (fid[:34], bm.get("kind"), bm.get("certaN1"), f0((bm.get("serr1") or [None, None])[1]), "  ".join(lin)))

    print()
    print("  -- os 3 filmes de falta de prova (e os de voto): estado, janelas, extra, certa e o voto entre membros, por variante")
    for fid in ("utopia_tt0042210", "his_girl_friday_tt0032599", "mclintock_tt0057298", "snows_kilimanjaro_tt0045162", "angel_on_my_shoulder_tt0038300", "cyrano_de_bergerac_tt0042367", "over_hill_gang_rides_again_tt0066194", "sherlock_holmes_secret_weapon_tt0035317"):
        f = next((x for x in var_films if x["id"] == fid), None)
        if not f:
            continue
        bm = f["motor_v5"]
        print("      %-34s base: %s/%s janelas=%s certaN1=%s" % (fid[:34], bm.get("kind"), bm.get("v5_estado"), bm.get("janelas"), bm.get("certaN1")))
        for nome in nomes:
            vm = f["variantes_v5"].get(nome) or {}
            print("          %-20s %s/%-16s janelas=%s extra=%s certaN1=%s p50=%s %s | %s | %s" % (nome, vm.get("kind"), vm.get("v5_estado"), vm.get("janelas"), vm.get("v5_extra"), vm.get("certaN1"), f0((vm.get("serr1") or [None, None])[1]), "[voto]" if "[voto]" in (vm.get("membros") or "") else "", (vm.get("v5_melhor") or "")[:62], (vm.get("why") or "")[:110]))
    # voto: nunca aceita um membro sem acordo (prova na bancada): lista os filmes onde o voto mudou a legenda mostrada e se ficou certa
    if "voto" in nomes:
        mud = [(f["id"], f["variantes_v5"]["voto"]) for f in var_films if f["variantes_v5"].get("voto") and "[voto]" in (f["variantes_v5"]["voto"].get("membros") or "")]
        print("  voto entre membros: filmes em que o voto entrou: %d -> certos %d, errados %d: %s" % (len(mud), sum(1 for _, m in mud if m.get("certaN1") == 1), sum(1 for _, m in mud if m.get("certaN1") == 0), ",".join("%s:%s" % (i[:18], m.get("certaN1")) for i, m in mud)))

    # os 2 filmes do ponto 1 (house_on_haunted_hill: k=1,00013 e o snapK; at_war_with_army: a legenda ativa e outra versao): o que cada variante fez, em detalhe
    print()
    print("  -- house_on_haunted_hill e at_war_with_army por variante: escala/desloc. finais, quantis do erro (serr1 = p10/p50/p90 ms), snapK aplicado, membros")
    for fid in ("house_on_haunted_hill_tt0051744", "at_war_with_army_tt0042209", "angel_on_my_shoulder_tt0038300"):
        f = next((x for x in var_films if x["id"] == fid), None)
        if not f:
            continue
        bm = f["motor_v5"]
        print("      %-34s base: %s/%s certaN1=%s serr1=%s escala=%s desloc=%s" % (fid[:34], bm.get("kind"), bm.get("v5_estado"), bm.get("certaN1"), bm.get("serr1"), bm.get("escala"), bm.get("deslocamento_ms")))
        for nome in nomes:
            vm = f["variantes_v5"].get(nome) or {}
            print("          %-18s %s/%-9s certaN1=%s serr1=%s escala=%s desloc=%s snapk=%s alt=%s escolhida=%s/%s | %s" % (nome, vm.get("kind"), vm.get("v5_estado"), vm.get("certaN1"), vm.get("serr1"), vm.get("escala"), vm.get("deslocamento_ms"), vm.get("snapk"), vm.get("alt"), vm.get("escolhida_idx"), vm.get("escolhida_classe"), (vm.get("membros") or "")[-700:]))
            print("              nota: %s" % (vm.get("nota") or "")[:420])

    # CUSTO por variante (orcamento do Fire TV): MB de audio lidos (estimativa por janelas), janelas, e tempo de CPU do motor (consenso + arbitro, SEM descodificar audio; tempo de CI x86, nao do Fire TV)
    def _q(v, p):
        v = sorted(x for x in v if x is not None)
        if not v:
            return None
        return v[min(len(v) - 1, int(round(p * (len(v) - 1))))]
    print()
    print("  CUSTO (dev, todos os filmes com variantes): MB lidos mediana/p90/max | janelas mediana/p90/max | CPU motor (consenso+arbitro) ms mediana/p90/max")
    def _linha(nome, ms):
        mb = [m.get("bytes_est") / 1e6 for m in ms if m.get("bytes_est") is not None]
        jn = [m.get("janelas") for m in ms if m.get("janelas") is not None]
        cp = [m.get("cpu_ms") for m in ms if m.get("cpu_ms") is not None]
        if not mb:
            return
        print("    %-22s MB %6.1f/%6.1f/%6.1f | jan %4s/%4s/%4s | cpu %6s/%6s/%6s" % (nome, _q(mb, .5), _q(mb, .9), max(mb), _q(jn, .5), _q(jn, .9), max(jn) if jn else None, _q(cp, .5), _q(cp, .9), max(cp) if cp else None))
    _linha("base v5.1", [f["motor_v5"] for f in var_films])
    for nome in nomes:
        _linha(nome, [f["variantes_v5"][nome] for f in var_films if f["variantes_v5"].get(nome) and "erro" not in f["variantes_v5"][nome]])

    # ---- 9.a corrida: VETOS (APPLY de sfr que a variante deixa de aplicar), mscore em modo sombra, determinismo sob falhas de janelas
    print()
    print("  -- VETOS: filmes em que sfr aplica (FIX) e a variante deixa de aplicar: apanha ERRADO (sfr certaN1=0) ou perde CERTO (certaN1=1)")
    for nome in nomes:
        if nome == "sfr" or "mscore" in nome:
            continue
        ap_err, ap_ok, outros = [], [], []
        for f in var_films:
            sm = f["variantes_v5"].get("sfr") or {}
            vm = f["variantes_v5"].get(nome) or {}
            if sm.get("kind") == "FIX" and vm.get("kind") != "FIX" and "erro" not in vm:
                (ap_ok if sm.get("certaN1") == 1 else ap_err if sm.get("certaN1") == 0 else outros).append(f["id"][:20])
        print("      %-22s apanha errados=%d %s | perde certos=%d %s | sem oraculo=%d" % (nome, len(ap_err), ",".join(ap_err), len(ap_ok), ",".join(ap_ok), len(outros)))

    print()
    print("  -- mscore em modo SOMBRA (sfr+mscoreshadow): em todos os APPLY, quantos trocaria e se cada troca e para um membro 'bate' (oraculo)")
    nap = ntr = 0
    for f in var_films:
        vm = f["variantes_v5"].get("sfr+mscoreshadow") or {}
        mb = vm.get("membros") or ""
        m = re.search(r"mscore: pick=(\S+)\(([-\d.NaN]+)\) choice=(\S+)\(([-\d.NaN]+)\) troca=(\w+)", mb)
        if not m:
            continue
        nap += 1
        if m.group(5) == "true":
            ntr += 1
            pool = (f.get("motor_v5") or {}).get("v5_pool") or ""
            cls = {}
            for it in pool.split(";"):
                pp = it.split(":")
                if len(pp) == 3:
                    cls[pp[0]] = pp[2]
            sm = f["variantes_v5"].get("sfr") or {}
            print("      %-34s troca %s(%s) -> %s(%s) score %s -> %s | sfr certaN1=%s" % (f["id"][:34], m.group(1), cls.get(m.group(1), "?"), m.group(3), cls.get(m.group(3), "?"), m.group(2), m.group(4), sm.get("certaN1")))
    print("      APPLY avaliados: %d; trocaria: %d; concorda com a escolha atual: %d" % (nap, ntr, nap - ntr))

    print()
    print("  -- DETERMINISMO sob falhas de janela (15 %% das janelas, sementes 0-4): %% de filmes cuja decisao muda ENTRE sementes, e a causa")
    for nome in ["base"] + [n_ for n_ in nomes if n_ != "base"]:
        tot = mudam = tocados = tocados_mudam = 0
        causas = {}
        face = 0
        for f in var_films:
            sim = (f.get("sim_falhas") or {}).get(nome)
            if not sim:
                continue
            ok_ = [x for x in sim if "erro" not in x]
            base = [x for x in ok_ if x["sd"] == -1]
            seeds = [x for x in ok_ if x["sd"] >= 0]
            if len(seeds) < 2 or not base:
                continue
            tot += 1
            sig = lambda x: (x["kind"], x["escolhida"], round(x["off"] / 250.0), round(x["scale"] * 1000))
            sigs = set(sig(x) for x in seeds)
            tocou = any(x["falhas"] > 0 for x in seeds)
            tocados += 1 if tocou else 0
            if len(sigs) > 1:
                mudam += 1
                tocados_mudam += 1 if tocou else 0
                ks = set(s_[0] for s_ in sigs); cs_ = set(s_[1] for s_ in sigs)
                c = "aplica/recusa" if len(ks) > 1 else "membro" if len(cs_) > 1 else "deslocamento/escala"
                causas[c] = causas.get(c, 0) + 1
            if any(sig(x) != sig(base[0]) for x in seeds):
                face += 1
        if tot:
            print("      %-18s filmes=%d muda entre sementes=%d (%.1f%%) | filmes com >=1 falha=%d | muda face ao sem-falhas=%d (%.1f%%) | causas=%s" % (nome, tot, mudam, 100.0 * mudam / tot, tocados, face, 100.0 * face / tot, causas))

    # ---- KPIs finais por variante (todas as faixas, mesmos criterios): certa no fim, erros por categoria, precisao de APPLY, recusas e custo
    print()
    print("  -- KPIs por variante (todos os filmes com variantes): certa no fim; APPLY = FIX; precisao de APPLY = FIX certos / FIX; erros: catastrofe / estragou (certa->errada) / aplicou errado; recusas = REFUSED")
    print("     %-22s %6s %6s %6s %8s | %5s %5s %5s | %7s %7s" % ("variante", "certas", "FIX", "FIXok", "prec.APL", "catas", "estr", "aplE", "recusas", "SD_ok"))
    def _kpi(nome, ms):
        n_ok = sum(1 for m in ms if m.get("certaN1") == 1)
        fix = [m for m in ms if m.get("kind") == "FIX"]
        fixok = sum(1 for m in fix if m.get("certaN1") == 1)
        cat_ = sum(1 for m in ms if m.get("catastrofe"))
        est = sum(1 for m in ms if m.get("certaN0") == 1 and m.get("certaN1") == 0)
        apl = sum(1 for m in ms if m.get("alterada") and m.get("certaN1") == 0)
        rec = sum(1 for m in ms if m.get("kind") == "REFUSED")
        print("     %-22s %6d %6d %6d %7.0f%% | %5d %5d %5d | %7d" % (nome, n_ok, len(fix), fixok, 100.0 * fixok / max(1, len(fix)), cat_, est, apl, rec))
    _kpi("base v5.1", [f["motor_v5"] for f in var_films])
    for nome in nomes:
        _kpi(nome, [f["variantes_v5"][nome] for f in var_films if f["variantes_v5"].get(nome) and "erro" not in f["variantes_v5"][nome]])

    # ---- (l) VALIDACAO CRUZADA k-fold: cada regra sozinha contra a base, em TODOS os filmes, por dobra
    import zlib as _z
    K = 4
    print()
    print("== (l) VALIDACAO CRUZADA k=%d (particao fixa: filmes ordenados por crc32(id) dentro de cada estrato (SO_DESLOCAMENTO, ha_legenda_boa) e dobra = posicao %% k)" % K)
    print("   Regra de passagem: ganha SD certos em >= k-1 dobras (e nunca perde mais do que ganha numa dobra) E 0 erros novos no total (catastrofe/estragou/aplicou errado que a base nao tinha).")
    print("   Aviso: orc12/contra1/tol150/voto/adaptfb/refmore e sfr foram afinados nos filmes de dev (crc%10>=3); mscore e as regras de determinismo nao tem parametros afinados com estes filmes. Dobra 'afinada' = parte dos filmes de dev.")
    estr = {}
    for f in var_films:
        estr.setdefault((f["id"] in sd_ids, f.get("pt_boas", 0) > 0), []).append(f)
    dobra = {}
    for k_, lst in estr.items():
        for i, f in enumerate(sorted(lst, key=lambda x: _z.crc32(x["id"].encode()))):
            dobra[f["id"]] = i % K
    print("   filmes por dobra (total/SD): %s" % "  ".join("D%d=%d/%d" % (d, sum(1 for v in dobra.values() if v == d), sum(1 for i_, v in dobra.items() if v == d and i_ in sd_ids)) for d in range(K)))
    def _v(f, nome):
        m = f["motor_v5"] if nome == "base" else (f["variantes_v5"].get(nome))
        return None if (m is None or "erro" in m) else m
    print("     %-12s %s | %s | %-9s %-9s %-8s %-9s | veredito" % ("variante", " ".join("D%d ganha/perde" % d for d in range(K)), "SD certos tot", "catas/estr/aplE novos", "", "", "pioradas"))
    for nome in nomes:
        if nome == "base":
            continue
        gp = []
        novos = {"catastrofe": [], "estragou": [], "aplicou_errado": []}
        pior = []
        sd_tot = 0
        for d in range(K):
            g = p = 0
            for f in var_films:
                if dobra[f["id"]] != d or f["id"] not in sd_ids:
                    continue
                b, v = _v(f, "base"), _v(f, nome)
                if v is None:
                    continue
                if ok(v) and not ok(b):
                    g += 1
                if ok(b) and not ok(v):
                    p += 1
            gp.append((g, p))
        for f in var_films:
            b, v = _v(f, "base"), _v(f, nome)
            if v is None:
                continue
            if f["id"] in sd_ids and ok(v):
                sd_tot += 1
            for c in dano(v):
                if c not in dano(b):
                    novos[c].append(f["id"][:20])
            if b.get("certaN0") == 1 and v.get("certaN1") != 1:
                pior.append(f["id"][:20])
        dobras_ganho = sum(1 for g, p in gp if g > 0 and g >= p)
        n_novos = sum(len(x) for x in novos.values())
        passa = dobras_ganho >= K - 1 and n_novos == 0
        print("     %-12s %s | %13d | %d/%d/%d novos %s | pioradas=%d | %s (dobras com ganho=%d)" % (nome, " ".join("   +%d/-%d    " % gpi for gpi in gp), sd_tot, len(novos["catastrofe"]), len(novos["estragou"]), len(novos["aplicou_errado"]), ",".join(sum(novos.values(), [])), len(pior), "PASSA" if passa else "nao passa", dobras_ganho))
    base_sd = [sum(1 for f in var_films if dobra[f["id"]] == d and f["id"] in sd_ids and ok(_v(f, "base"))) for d in range(K)]
    n_sd = [sum(1 for f in var_films if dobra[f["id"]] == d and f["id"] in sd_ids) for d in range(K)]
    print("   base v5.1: SD certos por dobra %s de %s (total %d/%d)" % (base_sd, n_sd, sum(base_sd), sum(n_sd)))
    print("   SD certos por dobra (variante: D0 D1 D2 D3 | total) e quantos filmes SD sao 'afinados' (dev) vs 'antigo TEST'")
    for nome in nomes:
        row = [sum(1 for f in var_films if dobra[f["id"]] == d and f["id"] in sd_ids and ok(_v(f, nome))) for d in range(K)]
        dev = sum(1 for f in var_films if f["id"] in sd_ids and ok(_v(f, nome)) and _z.crc32(f["id"].encode()) % 10 >= 3)
        tst = sum(1 for f in var_films if f["id"] in sd_ids and ok(_v(f, nome)) and _z.crc32(f["id"].encode()) % 10 < 3)
        print("     %-12s %s | %d  (dev %d, antigo-TEST %d)" % (nome, row, sum(row), dev, tst))
    print("   ja-certas pioradas por variante (certaN0=1 e deixa de estar certa): ver KPIs 'estr' acima; instabilidade entre sementes: bloco DETERMINISMO (inclui todas as variantes desta corrida)")

    # ---- (m) DIAGNOSTICO dos erros novos: filmes em que alguma variante aplica errado e a base nao (janelas extra, regioes, evidencia por regiao da lider)
    print()
    print("== (m) DIAGNOSTICO dos APPLY errados novos (variante vs base): estado, janelas, regioes e a evidencia Z por regiao (diag: best_e = Z da hipotese final em cada regiao; centros_min = minuto do filme de cada regiao)")
    for f in var_films:
        b = f["motor_v5"]
        novos = [n_ for n_ in nomes if n_ != "base" and _v(f, n_) is not None and "aplicou_errado" in dano(_v(f, n_)) and "aplicou_errado" not in dano(b)]
        if not novos:
            continue
        print("   %s | duracao_min=? | serr0 p10/p50/p90=%s | pt_boas=%s" % (f["id"], sg(b.get("serr0")), f.get("pt_boas")))
        for n_ in ["base"] + [x for x in nomes if x != "base"]:
            m = _v(f, n_)
            if m is None:
                continue
            print("      %-14s %s/%-9s janelas=%s extra=%s regioes=%s certaN1=%s serr1=%s melhor=%s | segunda=%s" % (n_, m.get("kind"), m.get("v5_estado"), m.get("janelas"), m.get("v5_extra"), m.get("v5_regioes"), m.get("certaN1"), sg(m.get("serr1")), (m.get("v5_melhor") or "")[:90], (m.get("v5_segunda") or "")[:90]))
            print("                     why=%s" % (m.get("why") or "")[:300])
            print("                     diag=%s" % (m.get("diag") or "-")[:500])
