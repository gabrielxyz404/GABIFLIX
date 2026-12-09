#!/usr/bin/env python3
"""Diagnóstico: legendas do addon público (o mesmo pedido da app, sem hash) para dois ids; guarda metadados e os TEMPOS das falas
(sem texto, sem endereços). Sem chaves."""
import json, os, re, sys, time, hashlib, urllib.request, urllib.error

BASE = "https://opensubtitles-v3.strem.io"
OUT = sys.argv[1]
UA = {"User-Agent": "FramePlaySonda/1.0"}
IDS = ["tt0089927", "tt14462810"]
LANGS = {"por": 60, "pob": 60, "eng": 25, "spa": 8}
TS = re.compile(r"(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})")


def get(url, tries=3, timeout=40):
    last = ""
    for i in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=timeout) as r:
                return r.status, r.read(8 << 20)
        except urllib.error.HTTPError as e:
            last = "HTTP %d" % e.code
            if e.code in (400, 404):
                return e.code, b""
        except Exception as e:
            last = type(e).__name__
        time.sleep(1.5 * (i + 1))
    return 0, last.encode()


def ms(g, o):
    return ((int(g[o]) * 60 + int(g[o + 1])) * 60 + int(g[o + 2])) * 1000 + int((g[o + 3] + "00")[:3])


res = {"quando_utc": time.strftime("%Y-%m-%d %H:%M", time.gmtime()), "titulos": {}}
for imdb in IDS:
    st, body = get("%s/subtitles/movie/%s.json" % (BASE, imdb))
    try:
        its = json.loads(body.decode("utf-8", "replace")).get("subtitles") or []
    except Exception:
        its = []
    tit = {"status": st, "itens": len(its), "por_lingua": {}, "legendas": []}
    for it in its:
        tit["por_lingua"][it.get("lang", "?")] = tit["por_lingua"].get(it.get("lang", "?"), 0) + 1
    taken = {}
    for pos, it in enumerate(its):
        lang = it.get("lang", "?")
        if lang not in LANGS or taken.get(lang, 0) >= LANGS[lang]:
            continue
        taken[lang] = taken.get(lang, 0) + 1
        rec = {"pos": pos, "id": str(it.get("id")), "lang": lang, "m": it.get("m"), "g": it.get("g"), "enc": it.get("SubEncoding"),
               "fpsMilli": it.get("fpsMilli"), "release": it.get("movieReleaseName"), "ficheiro": it.get("subtitleFileName"),
               "grupo": it.get("releaseGroup"), "formato": it.get("releaseFormat"), "outro": it.get("releaseOther")}
        u = it.get("url")
        if isinstance(u, str) and u.startswith("https://"):
            s2, raw = get(u, tries=2)
            rec["http"] = s2
            if s2 == 200 and raw:
                txt = raw.decode("utf-8", "replace") if not raw.startswith(b"\xff\xfe") else raw.decode("utf-16", "replace")
                cues = [(ms(m.groups(), 0), ms(m.groups(), 4)) for m in TS.finditer(txt)]
                rec["bytes"] = len(raw)
                rec["sha1_12"] = hashlib.sha1(raw).hexdigest()[:12]
                rec["n"] = len(cues)
                if cues:
                    rec["primeira_ms"] = cues[0][0]
                    rec["ultima_ms"] = cues[-1][0]
                    rec["ini_ms"] = [c[0] for c in cues]
                    rec["dur_ms"] = [c[1] - c[0] for c in cues]
                    # comprimento do texto de cada fala (sem o texto): ajuda a alinhar versões entre si
                    blocks = re.split(r"\r?\n\s*\r?\n", txt)
                    lens = []
                    for b in blocks:
                        if TS.search(b):
                            t = TS.split(b, 1)[-1] if False else b[TS.search(b).end():]
                            lens.append(len(re.sub(r"<[^>]+>|\{[^}]+\}|\s+", "", t)))
                    rec["len_txt"] = lens if len(lens) == len(cues) else None
            time.sleep(0.25)
        tit["legendas"].append(rec)
    res["titulos"][imdb] = tit
json.dump(res, open(os.path.join(OUT, "legendas.json"), "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
with open(os.path.join(OUT, "legendas-resumo.tsv"), "w", encoding="utf-8") as f:
    f.write("imdb\tpos\tlang\tm\tfpsMilli\tn\tprimeira_s\tultima_s\tsha\trelease\tficheiro\n")
    for imdb, tit in res["titulos"].items():
        f.write("# %s status=%s itens=%s linguas=%s\n" % (imdb, tit["status"], tit["itens"], json.dumps(tit["por_lingua"], sort_keys=True)))
        for r in tit["legendas"]:
            f.write("%s\t%s\t%s\t%s\t%s\t%s\t%.1f\t%.1f\t%s\t%s\t%s\n" % (imdb, r["pos"], r["lang"], r.get("m"), r.get("fpsMilli"), r.get("n"),
                    (r.get("primeira_ms") or 0) / 1000, (r.get("ultima_ms") or 0) / 1000, r.get("sha1_12"), r.get("release"), r.get("ficheiro")))
