#!/usr/bin/env python3
"""Conta (só contagens, sem títulos nem endereços) quantos títulos de uma amostra aleatória dos catálogos do repositório não têm legenda PT
no addon público do OpenSubtitles e, desses, quantos têm EN. 20 filmes + 20 séries (episódio 1x1), semente fixa. Sem chaves.
Uso: disponibilidade_en.py saida.json"""
import json, random, sys, time, urllib.request
BASE = "https://opensubtitles-v3.strem.io/subtitles"
PT = {"por", "pob", "pt", "pt-br", "pt-pt", "ptb", "ptbr"}
EN = {"eng", "en"}
def ids(f, n, seed):
    metas = json.load(open(f, encoding="utf-8"))["metas"]
    xs = sorted({m["id"] for m in metas if str(m.get("id", "")).startswith("tt")})
    random.Random(seed).shuffle(xs)
    return xs[:n]
def consulta(tipo, vid):
    for t in range(3):
        try:
            d = json.load(urllib.request.urlopen(urllib.request.Request(f"{BASE}/{tipo}/{vid}.json", headers={"User-Agent": "FramePlay-medicao/1.0 (contagens, sem dados pessoais)", "Accept": "application/json"}), timeout=45))
            subs = d.get("subtitles", [])
            langs = [str(s.get("lang", "")).lower() for s in subs]
            return {"total": len(subs), "pt": sum(l in PT for l in langs), "en": sum(l in EN for l in langs), "outras": sum(l not in PT | EN for l in langs)}
        except Exception as e:
            err = (type(e).__name__ + ": " + str(e))[:160]
            time.sleep(2 * (t + 1))
    erros.append(err)
    return {"erro": err}
erros = []
res = {"filmes": [], "series": []}
for tipo, f, chave, suf in (("movie", "data/cine-movie.json", "filmes", ""), ("series", "data/cine-series.json", "series", ":1:1")):
    for vid in ids(f, 20, 20261210):
        res[chave].append(consulta(tipo, vid + suf))
def resumo(rs):
    ok = [r for r in rs if "erro" not in r]
    sem_resp = len(rs) - len(ok)
    com0 = [r for r in ok if r["total"] == 0]
    sem_pt = [r for r in ok if r["total"] > 0 and r["pt"] == 0]
    return {"amostra": len(rs), "erros_de_rede": sem_resp, "addon_sem_nenhuma_legenda": len(com0), "com_legendas": len(ok) - len(com0),
            "sem_pt": len(sem_pt), "sem_pt_com_en": sum(r["en"] > 0 for r in sem_pt), "sem_pt_sem_en": sum(r["en"] == 0 for r in sem_pt),
            "mediana_en_nos_sem_pt": sorted(r["en"] for r in sem_pt)[len(sem_pt) // 2] if sem_pt else None,
            "com_pt": sum(r["pt"] > 0 for r in ok)}
out = {"filmes": resumo(res["filmes"]), "series_1x1": resumo(res["series"]), "erros_distintos": sorted(set(erros))[:5], "nota": "sem hash do ficheiro: o addon devolve o conjunto por título; catálogo do repositório, amostra aleatória"}
json.dump(out, open(sys.argv[1], "w"), indent=1); print(json.dumps(out, indent=1))
