#!/usr/bin/env python3
"""v4 (caminho do produto) x v5 (consenso + arbitro) lado a lado, sobre os mesmos filmes. Uso: compara.py RES_DIR SAIDA.md  (TESTE=1 inclui o conjunto de teste; sem isso so se escreve o de desenvolvimento)"""
import glob, json, os, sys, zlib, collections

RES, OUT = sys.argv[1], sys.argv[2]
SHOW_TEST = os.environ.get("TESTE") == "1"
films = []
for p in sorted(glob.glob(os.path.join(RES, "*.json"))):
    if p.endswith(".tempos.json"):
        continue
    j = json.load(open(p, encoding="utf-8"))
    if "erro" not in j and j.get("motor") and j.get("motor_v5"):
        films.append(j)


def conjunto(fid):
    return "teste" if zlib.crc32(fid.encode()) % 10 < 3 else "desenvolvimento"


def pct(a, b):
    return "%d/%d (%.1f%%)" % (a, b, 100.0 * a / b) if b else "0/0"


def stats(S, key):
    M = [(f, f[key]) for f in S]
    alt = [(f, m) for f, m in M if m["alterada"]]
    alt_known = [(f, m) for f, m in alt if m["certa2"] >= 0]
    apl_ok = [1 for f, m in alt_known if m["certa2"] == 1]
    cat = [f for f, m in alt if m["catastrofe"]]
    est = [f for f, m in M if m["classe"] == "ESTRAGOU" or m["classe_meio"] in ("ESTRAGOU", "ESTRAGOU_NO_MEIO")]
    teto = [(f, m) for f, m in M if f["pt_boas_pool"] > 0]
    final = [1 for f, m in M if m["certa2"] == 1]
    final_t = [1 for f, m in teto if m["certa2"] == 1]
    rec = [(f, m) for f, m in M if m["kind"] == "REFUSED"]
    rec_boa = [(f, m) for f, m in rec if f["pt_boas"] > 0 and m["certa2"] != 1]
    wrong_apply = [f for f, m in alt if m["certa2"] == 0]
    ok_fora = [f for f, m in M if m["kind"] == "OK" and m["certa2"] == 0]
    jan = [m["janelas"] for f, m in M]
    mb = [m["bytes_est"] / 1e6 for f, m in M]
    cpu = [m["total_ms"] / 1000 for f, m in M]
    alt_n = [(f, m) for f, m in alt if m.get("certaN1", -1) >= 0]
    apl_n_ok = [1 for f, m in alt_n if m["certaN1"] == 1]
    est_n = [f for f, m in M if m.get("certaN0", -1) == 1 and m.get("certaN1", -1) == 0]
    fin_n = [1 for f, m in M if m.get("certaN1", -1) == 1]
    fin_nt = [1 for f, m in teto if m.get("certaN1", -1) == 1]
    wrong_n = [f["id"] for f, m in alt if m.get("certaN1", -1) == 0]
    ok_fora_n = [f["id"] for f, m in M if m["kind"] == "OK" and m.get("certaN1", -1) == 0]
    prim_n = [1 for f, m in M if m.get("certaN0", -1) == 1]
    prim_o = [1 for f, m in M if m.get("certa0", -1) == 1]
    return dict(prim_n=len(prim_n), prim_o=len(prim_o), n_known=len(alt_n), n_ok=len(apl_n_ok), n_est=len(est_n), n_fin=len(fin_n), n_fint=len(fin_nt), n_wrong=wrong_n, n_okfora=ok_fora_n, n=len(S), apply=len(alt), apply_known=len(alt_known), apply_ok=len(apl_ok), cat=len(cat), est=len(est), teto=len(teto), final=len(final), final_t=len(final_t),
                rec=len(rec), rec_boa=len(rec_boa), wrong=[f["id"] for f in wrong_apply], okfora=[f["id"] for f in ok_fora], ids_cat=[f["id"] for f in cat],
                jan=sorted(jan), mb=sorted(mb), cpu=sorted(cpu))


def kpis(S, key):
    """os 5 KPIs separados (criterio perceptual): Disponibilidade (ha legenda boa no pool), Selecao (a mostrada no fim e boa), Alinhamento (a boa mostrada fica certa), Seguranca (nenhum filme piorado ou aplicado/aceite errado), Arranque (certa no 1.o fotograma)"""
    M = [(f, f[key]) for f in S]
    teto = [(f, m) for f, m in M if f["pt_boas_pool"] > 0]
    sel = [(f, m) for f, m in teto if m.get("escolhida_classe") in ("bate", "bate_trocos")]
    ali = [(f, m) for f, m in sel if m.get("certaN1", -1) == 1]
    unsafe = [f["id"] for f, m in M if (m.get("certaN0", -1) == 1 and m.get("certaN1", -1) == 0)
              or (m["alterada"] and m.get("certaN1", -1) == 0) or (m["kind"] == "OK" and m.get("certaN1", -1) == 0)]
    arr = [1 for f, m in M if m.get("certaN0", -1) == 1]
    arr_t = [1 for f, m in teto if m.get("certaN0", -1) == 1]
    return dict(n=len(S), disp=len(teto), sel=len(sel), ali=len(ali), unsafe=unsafe, arr=len(arr), arr_t=len(arr_t))


def q(xs, p):
    return xs[min(len(xs) - 1, int(p * len(xs)))] if xs else 0


L = []
w = L.append
w("# Bancada real: v4 (produto) x v5 (consenso + arbitro)\n")
for nome in ("desenvolvimento", "teste"):
    if nome == "teste" and not SHOW_TEST:
        continue
    S = [f for f in films if conjunto(f["id"]) == nome]
    a, b = stats(S, "motor"), stats(S, "motor_v5")
    w("## %s (%d filmes)\n" % (nome, len(S)))
    w("| metrica | v4 | v5 |\n|---|---|---|")
    w("| APLICAR (alterou a legenda) | %d | %d |" % (a["apply"], b["apply"]))
    w("| precisao de APLICAR (alterados que ficaram certos, com verdade) | %s | %s |" % (pct(a["apply_ok"], a["apply_known"]), pct(b["apply_ok"], b["apply_known"])))
    w("| catastroficos (alterado, erro mediano > 1 s) | %d | %d |" % (a["cat"], b["cat"]))
    w("| **certa no 1.o fotograma (antes de qualquer audio), criterio antigo / perceptual** | %d/%d / %d/%d | %d/%d / %d/%d |" % (a["prim_o"], a["n"], a["prim_n"], a["n"], b["prim_o"], b["n"], b["prim_n"], b["n"]))
    w("| ESTRAGOU (certa -> errada) | %d | %d |" % (a["est"], b["est"]))
    w("| certa no fim, sobre todos | %s | %s |" % (pct(a["final"], a["n"]), pct(b["final"], b["n"])))
    w("| certa no fim, so filmes com legenda boa no pool (teto %d) | %s | %s |" % (a["teto"], pct(a["final_t"], a["teto"]), pct(b["final_t"], b["teto"])))
    w("| recusas | %d | %d |" % (a["rec"], b["rec"]))
    w("| recusas com legenda boa disponivel e nao certa | %d | %d |" % (a["rec_boa"], b["rec_boa"]))
    w("| aplicou errado | %d | %d |" % (len(a["wrong"]), len(b["wrong"])))
    w("| OK mas fora (aceitou sem mexer e esta errada) | %d | %d |" % (len(a["okfora"]), len(b["okfora"])))
    w("| **criterio perceptual (p50 do erro com sinal em [-600,+300] e >=80% das falas em [-900,+500])** | | |")
    w("| precisao de APLICAR (perceptual) | %s | %s |" % (pct(a["n_ok"], a["n_known"]), pct(b["n_ok"], b["n_known"])))
    w("| ESTRAGOU (perceptual) | %d | %d |" % (a["n_est"], b["n_est"]))
    w("| certa no fim, sobre todos (perceptual) | %s | %s |" % (pct(a["n_fin"], a["n"]), pct(b["n_fin"], b["n"])))
    w("| certa no fim, so filmes com legenda boa no pool (perceptual) | %s | %s |" % (pct(a["n_fint"], a["teto"]), pct(b["n_fint"], b["teto"])))
    w("| aplicou errado (perceptual) | %d | %d |" % (len(a["n_wrong"]), len(b["n_wrong"])))
    w("| OK mas fora (perceptual) | %d | %d |" % (len(a["n_okfora"]), len(b["n_okfora"])))
    ka, kb = kpis(S, "motor"), kpis(S, "motor_v5")
    w("| **5 KPIs (perceptual)** | | |")
    w("| 1 Disponibilidade: filmes com legenda boa no pool / todos | %s | %s |" % (pct(ka["disp"], ka["n"]), pct(kb["disp"], kb["n"])))
    w("| 2 Selecao: a legenda mostrada no fim e boa / com legenda boa no pool | %s | %s |" % (pct(ka["sel"], ka["disp"]), pct(kb["sel"], kb["disp"])))
    w("| 3 Alinhamento: certa no fim / com a boa mostrada | %s | %s |" % (pct(ka["ali"], ka["sel"]), pct(kb["ali"], kb["sel"])))
    w("| 4 Seguranca: filmes sem dano (nao piorou, nao aplicou/aceitou errado) / todos | %s | %s |" % (pct(ka["n"] - len(ka["unsafe"]), ka["n"]), pct(kb["n"] - len(kb["unsafe"]), kb["n"])))
    w("| 5 Arranque: certa no 1.o fotograma / todos (e / com legenda boa) | %s (%d/%d) | %s (%d/%d) |" % (pct(ka["arr"], ka["n"]), ka["arr_t"], ka["disp"], pct(kb["arr"], kb["n"]), kb["arr_t"], kb["disp"]))
    w("| janelas ouvidas mediana/p90/max | %d / %d / %d | %d / %d / %d |" % (q(a["jan"], .5), q(a["jan"], .9), a["jan"][-1] if a["jan"] else 0, q(b["jan"], .5), q(b["jan"], .9), b["jan"][-1] if b["jan"] else 0))
    w("| MB lidos mediana/p90/max | %.0f / %.0f / %.0f | %.0f / %.0f / %.0f |" % (q(a["mb"], .5), q(a["mb"], .9), a["mb"][-1] if a["mb"] else 0, q(b["mb"], .5), q(b["mb"], .9), b["mb"][-1] if b["mb"] else 0))
    w("| tempo do motor mediana/p90/max (s) | %.1f / %.1f / %.1f | %.1f / %.1f / %.1f |" % (q(a["cpu"], .5), q(a["cpu"], .9), a["cpu"][-1] if a["cpu"] else 0, q(b["cpu"], .5), q(b["cpu"], .9), b["cpu"][-1] if b["cpu"] else 0))
    w("")
    prec_ok = b["n_known"] == 0 or b["n_ok"] / b["n_known"] >= 0.95
    w("metas (v5): catastroficos 0 -> %s; estragou 0 (antigo e perceptual) -> %s; precisao APLICAR perceptual >= 95%% -> %s; certa no fim perceptual > v4 -> %s\n" % (
        "OK" if b["cat"] == 0 else "FALHA", "OK" if b["est"] == 0 and b["n_est"] == 0 else "FALHA", "OK" if prec_ok else "FALHA", "OK" if b["n_fin"] > a["n_fin"] else "FALHA"))
    st = collections.Counter(f["motor_v5"].get("v5_estado", "?") for f in S)
    w("estados finais do v5: " + ", ".join("%s %d" % kv for kv in st.most_common()))
    w("filmes com dano (v4): " + (", ".join(ka["unsafe"]) or "nenhum") + " | (v5.1): " + (", ".join(kb["unsafe"]) or "nenhum"))
    w("v4 aplicou errado: " + (", ".join(a["wrong"]) or "nenhum"))
    w("v5 aplicou errado: " + (", ".join(b["wrong"]) or "nenhum"))
    w("v4 aplicou errado (perceptual): " + (", ".join(a["n_wrong"]) or "nenhum"))
    w("v5 aplicou errado (perceptual): " + (", ".join(b["n_wrong"]) or "nenhum"))
    w("v4 OK mas fora (perceptual): " + (", ".join(a["n_okfora"]) or "nenhum"))
    w("v5 OK mas fora (perceptual): " + (", ".join(b["n_okfora"]) or "nenhum"))
    w("v5 trocas de legenda (certa perceptual): " + (", ".join("%s=%s" % (f["id"][:24], f["motor_v5"].get("certaN1")) for f in S if f["motor_v5"]["alt"]) or "nenhuma"))
    def emed(m):
        e = m.get("err1") or []
        return e[1] if len(e) > 1 and e[1] is not None else None
    # estragou ALARGADO: a legenda que o produto mostraria primeiro (a ativa) estava certa bruta (classe 'bate' do oraculo ou perceptual) e o resultado final nao esta; vale para v4 e para v5
    for nm, key in (("v4", "motor"), ("v5", "motor_v5")):
        lst = [f["id"] for f in S if f[key].get("certaN0", -1) == 1 and f[key].get("certaN1", -1) == 0]
        w("%s estragou ALARGADO (ativa certa bruta, errada no fim): %s" % (nm, ", ".join(lst) or "nenhum"))
    # regressao face ao v4: o erro mediano do v5 e mais de 1 s pior que o do v4 (as duas nao certas ou so a do v5)
    reg = []
    for f in S:
        e4, e5 = emed(f["motor"]), emed(f["motor_v5"])
        if e4 is not None and e5 is not None and e5 - e4 > 1000 and f["motor_v5"].get("certaN1", -1) != 1:
            reg.append("%s(v4 %.0f -> v5 %.0f ms)" % (f["id"][:28], e4, e5))
    w("v5 PIOR que o v4 (erro mediano > 1 s acima, e nao certa): " + (", ".join(reg) or "nenhum"))
    # pior que o v4 por QUALQUER via (incluindo troca de membro): erro mediano > 300 ms acima do do v4 e a legenda final do v5 nao esta certa (perceptual)
    reg3 = []
    for f in S:
        e4, e5 = emed(f["motor"]), emed(f["motor_v5"])
        if e4 is not None and e5 is not None and e5 - e4 > 300 and f["motor_v5"].get("certaN1", -1) != 1:
            reg3.append("%s(v4 %.0f -> v5 %.0f ms%s)" % (f["id"][:28], e4, e5, ", troca" if f["motor_v5"].get("alt") else ""))
    w("v5 PIOR que o v4 (> 300 ms, qualquer via, incl. troca): " + (", ".join(reg3) or "nenhum"))
    # estragou por qualquer via: a ativa no 1.o fotograma estava certa (perceptual, certaN0=1) e o final nao esta (inclui troca)
    for nm, key in (("v4", "motor"), ("v5", "motor_v5")):
        lst = [f["id"] + ("(troca)" if f[key].get("alt") else "") for f in S if f[key].get("certaN0", -1) == 1 and f[key].get("certaN1", -1) == 0]
        w("%s ESTRAGOU por qualquer via (certaN0=1 -> certaN1=0, incl. troca): %s" % (nm, ", ".join(lst) or "nenhum"))
    w("v4 OK mas fora: " + (", ".join(a["okfora"]) or "nenhum"))
    w("v5 OK mas fora: " + (", ".join(b["okfora"]) or "nenhum"))
    w("")
    # recusas do v4 com legenda boa: o que o v5 faz
    res = [f for f in S if f["motor"]["kind"] == "REFUSED" and f["pt_boas"] > 0 and f["motor"]["certa2"] != 1]
    solved = [f for f in res if f["motor_v5"]["certa2"] == 1]
    swapped = [f for f in solved if f["motor_v5"]["alterada"] and f["motor_v5"]["escolhida_idx"] != f["motor_v5"]["ativa_idx"]]
    wrongs = [f for f in res if f["motor_v5"]["alterada"] and f["motor_v5"]["certa2"] == 0]
    w("recusas do v4 com legenda boa: %d; o v5 resolve %d (por troca de legenda %d); aplica errado %d; continua a recusar %d" % (
        len(res), len(solved), len(swapped), len(wrongs), sum(1 for f in res if f["motor_v5"]["kind"] == "REFUSED")))
    w("")
    w("### por filme com diferenca ou erro (%s)\n" % nome)
    w("| filme | pool boas | v4 | v5 estado | v5 resultado | melhor | 2.a | regioes | extra | janelas | erro med v4/v5 (ms) | sinal cru p10/p50/p90 | sinal v5 p10/p50/p90 | inicios n/med/corr/ev | certaN0/N1 v4 | certaN0/N1 v5 |\n|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    for f in S:
        m4, m5 = f["motor"], f["motor_v5"]
        if m4["certa2"] == m5["certa2"] and m4["kind"] == m5["kind"] and m5["certa2"] != 0 and not m5["alterada"] and not m4["alterada"]:
            continue
        e4 = (m4["err2"] or [None, None])[1]; e5 = (m5["err2"] or [None, None])[1]
        def sg(a):
            return "/".join("%.0f" % x if x is not None else "?" for x in a[:3]) if a else "?"
        on = "%s/%s/%s/%s" % (m5.get("on_n", "-"), "%.0f" % m5["on_med"] if m5.get("on_med") is not None else "-", "%.0f" % m5["on_corr"] if m5.get("on_corr") is not None else "-", m5.get("on_ev", "-"))
        w(("| %s | %d | %s/%s/%s | %s | %s/%s%s | %s | %s | %d | %d | %d | %s / %s | " + sg(m5.get("serr0")) + " | " + sg(m5.get("serr1")) + " | " + on + " | %s/%s | %s/%s |") % (
            f["id"][:28], f["pt_boas_pool"], m4["kind"], m4["ativa_classe"], m4["certa2"], m5.get("v5_estado", "?"), m5["kind"], m5["certa2"], "+troca" if m5["alt"] else "",
            (m5.get("v5_melhor") or "")[:60], (m5.get("v5_segunda") or "")[:50], m5.get("v5_regioes", 0), m5.get("v5_extra", 0), m5["janelas"],
            "%.0f" % e4 if e4 is not None else "?", "%.0f" % e5 if e5 is not None else "?", m4.get("certaN0"), m4.get("certaN1"), m5.get("certaN0"), m5.get("certaN1")))
        if m5["alt"]:
            w("  - troca: " + (m5.get("nota") or "")[:400])
    w("")
txt = "\n".join(L) + "\n"
open(OUT, "w", encoding="utf-8").write(txt)
print(txt)
