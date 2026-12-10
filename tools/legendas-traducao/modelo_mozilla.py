#!/usr/bin/env python3
"""Descarrega do Remote Settings da Mozilla os ficheiros do modelo en->pt do Firefox Translations (versão mais alta de cada tipo) para uma pasta.
Sem chaves. Uso: modelo_mozilla.py pasta"""
import json, os, sys, urllib.request
RS = "https://firefox.settings.services.mozilla.com/v1"
def get(u): return urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "FramePlay-medicao/1.0"}), timeout=120)
base = json.load(get(RS + "/"))["capabilities"]["attachments"]["base_url"].rstrip("/")
recs = json.load(get(RS + "/buckets/main/collections/translations-models/records"))["data"]
best = {}
for r in recs:
    if r.get("fromLang") == "en" and r.get("toLang") == "pt" and not r.get("variant"):
        t = r["fileType"]
        v = tuple(int(x) for x in str(r["version"]).split(".") if x.isdigit())
        if t not in best or v > best[t][0]: best[t] = (v, r)
os.makedirs(sys.argv[1], exist_ok=True)
for t, (v, r) in sorted(best.items()):
    a = r["attachment"]; dst = os.path.join(sys.argv[1], r["name"])
    open(dst, "wb").write(get(base + "/" + a["location"]).read())
    print(t, r["name"], ".".join(map(str, v)), os.path.getsize(dst), "bytes (anunciado:", a.get("size"), ")")
if not {"model", "lex", "vocab"} <= set(best): sys.exit("faltam ficheiros: " + ",".join(sorted(best)))
