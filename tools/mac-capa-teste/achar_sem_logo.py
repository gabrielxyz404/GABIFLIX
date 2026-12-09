#!/usr/bin/env python3
"""Acha um filme REAL do Cinemeta sem logótipo (a ficha não tem o campo logo e o endereço derivado do IMDb dá 404). Imprime o código IMDb, ou nada se não achar (os detalhes vão para o stderr).
Uso: python3 achar_sem_logo.py [máximo de candidatos]"""
import json, sys, urllib.request, urllib.error
from concurrent.futures import ThreadPoolExecutor
CINE = "https://v3-cinemeta.strem.io"
MAX = int(sys.argv[1]) if len(sys.argv) > 1 else 120
def get(u, method="GET"):
    return urllib.request.urlopen(urllib.request.Request(u, method=method, headers={"User-Agent": "Mozilla/5.0"}), timeout=20)
def log(*a): print(*a, file=sys.stderr, flush=True)
def sem_logo(id_):
    try: full = json.load(get(f"{CINE}/meta/movie/{id_}.json")).get("meta", {})
    except Exception as e: log("meta", id_, repr(e)[:80]); return None
    if full.get("logo") or not full.get("background") or not (full.get("cast") or full.get("links")): return None
    try: get(f"https://images.metahub.space/logo/medium/{id_}/img", "HEAD").close(); return None
    except urllib.error.HTTPError as e: return id_ if e.code == 404 else None
    except Exception as e: log("logo", id_, repr(e)[:80]); return None
cand = []
for skip in (0, 600, 1200, 1800, 2400, 3000):
    try: metas = json.load(get(f"{CINE}/catalog/movie/top/skip={skip}.json")).get("metas", [])
    except Exception as e: log("catálogo", skip, repr(e)[:80]); continue
    cand += [m.get("imdb_id") or m.get("id") for m in metas if not m.get("logo") and str(m.get("imdb_id") or m.get("id") or "").startswith("tt") and m.get("poster")]
    log("catálogo", skip, len(metas), "candidatos até agora", len(cand))
    if len(cand) >= MAX: break
cand = cand[:MAX]
with ThreadPoolExecutor(8) as ex:
    for r in ex.map(sem_logo, cand):
        if r: print(r); sys.exit(0)
log("nenhum de", len(cand), "candidatos")
