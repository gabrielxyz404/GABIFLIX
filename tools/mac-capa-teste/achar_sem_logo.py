#!/usr/bin/env python3
"""Acha um filme REAL do Cinemeta sem logótipo (a ficha não tem o campo logo e o endereço derivado do IMDb dá 404). Imprime o código IMDb, ou nada se não achar.
Uso: python3 achar_sem_logo.py [máximo de candidatos]"""
import json, sys, urllib.request, urllib.error
CINE = "https://v3-cinemeta.strem.io"
MAX = int(sys.argv[1]) if len(sys.argv) > 1 else 60
def get(u):
    r = urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0"})
    return urllib.request.urlopen(r, timeout=20)
seen = 0
for skip in range(0, 2000, 50):
    try: metas = json.load(get(f"{CINE}/catalog/movie/top/skip={skip}.json")).get("metas", [])
    except Exception: continue
    for m in reversed(metas):   # do fim da página: títulos menos conhecidos
        if seen >= MAX: sys.exit(0)
        seen += 1
        id_ = m.get("imdb_id") or m.get("id") or ""
        if not id_.startswith("tt") or not m.get("poster"): continue
        try: full = json.load(get(f"{CINE}/meta/movie/{id_}.json")).get("meta", {})
        except Exception: continue
        if full.get("logo") or not full.get("background") or not full.get("cast"): continue
        try: get(f"https://images.metahub.space/logo/medium/{id_}/img").close(); continue
        except urllib.error.HTTPError as e:
            if e.code == 404: print(id_); sys.exit(0)
        except Exception: continue
