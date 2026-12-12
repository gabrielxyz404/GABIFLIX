#!/usr/bin/env python3
"""Diagnóstico: do NDJSON do tópico fica só com as mensagens ANALISE (texto) e conta as restantes por tipo/versão (sem conteúdo)."""
import json, sys, time, collections

src, dst, estado = sys.argv[1:4]
kinds = collections.Counter()
n = 0
out = open(dst, "w", encoding="utf-8")
try:
    lines = open(src, encoding="utf-8", errors="replace").read().splitlines()
except Exception as e:
    lines = []
    open(estado, "a").write("leitura falhou: %s\n" % type(e).__name__)
tmin, tmax = None, None
for ln in lines:
    try:
        m = json.loads(ln)
    except Exception:
        continue
    if not isinstance(m, dict) or m.get("event") != "message":
        continue
    t = int(m.get("time") or 0)
    tmin = t if tmin is None else min(tmin, t)
    tmax = t if tmax is None else max(tmax, t)
    title = str(m.get("title") or "")[:120]
    body = str(m.get("message") or "")
    is_an = "ANALISE" in title or "| ANALISE |" in body[:300] or "(build 23" in title
    kinds[(" ".join(title.split()[:4]) if title else "(sem titulo)") + (" [anexo]" if m.get("attachment") else "")] += 1
    if not is_an:
        continue
    n += 1
    out.write("=== MSG %d utc=%s epoch=%d titulo=%s anexo=%s\n%s\n\n" % (n, time.strftime("%Y-%m-%d %Hh%Mm%Ss", time.gmtime(t)), t, title, "sim" if m.get("attachment") else "nao", body[:20000]))
out.close()
with open(estado, "a", encoding="utf-8") as f:
    f.write("mensagens=%d analise=%d\n" % (sum(kinds.values()), n))
    if tmin:
        f.write("mais_antiga_utc=%s mais_recente_utc=%s agora_utc=%s\n" % tuple(time.strftime("%Y-%m-%d %Hh%Mm", time.gmtime(x)) for x in (tmin, tmax, time.time())))
    for k, v in sorted(kinds.items()):
        f.write("  %4d  %s\n" % (v, k))
