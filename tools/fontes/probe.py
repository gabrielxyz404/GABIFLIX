#!/usr/bin/env python3
"""Sonda de fontes de legendas PT SEM chave (so no CI): taxa de acerto numa amostra de titulos, tempo de resposta, formato, robots/termos. Nao baixa em massa:
no maximo 1 download por fonte e titulo, com pausa entre pedidos (cortesia)."""
import json, re, sys, time, urllib.parse, urllib.request, urllib.error, gzip, io, zipfile

UA = "Gabiflix-sonda/1.0 (teste de compatibilidade; contacto: gabiflix)"
SAMPLE = [  # imdb, tipo, nome, ano (dominio publico, populares, series, recentes)
    ("tt0063350", "movie", "Night of the Living Dead", 1968), ("tt0021814", "movie", "Dracula", 1931), ("tt0013442", "movie", "Nosferatu", 1922),
    ("tt0015324", "movie", "Sherlock Jr.", 1924), ("tt0033467", "movie", "Citizen Kane", 1941), ("tt0050083", "movie", "12 Angry Men", 1957),
    ("tt0068646", "movie", "The Godfather", 1972), ("tt0111161", "movie", "The Shawshank Redemption", 1994), ("tt0133093", "movie", "The Matrix", 1999),
    ("tt0137523", "movie", "Fight Club", 1999), ("tt0245429", "movie", "Spirited Away", 2001), ("tt0372784", "movie", "Batman Begins", 2005),
    ("tt1375666", "movie", "Inception", 2010), ("tt0816692", "movie", "Interstellar", 2014), ("tt1856101", "movie", "Blade Runner 2049", 2017),
    ("tt4154796", "movie", "Avengers: Endgame", 2019), ("tt1160419", "movie", "Dune", 2021), ("tt15398776", "movie", "Oppenheimer", 2023),
    ("tt2561572", "movie", "Gold", 2016), ("tt1285016", "movie", "The Social Network", 2010),
    ("tt0903747:1:1", "series", "Breaking Bad S01E01", 2008), ("tt0944947:1:1", "series", "Game of Thrones S01E01", 2011), ("tt0386676:1:1", "series", "The Office S01E01", 2005),
    ("tt2861424:1:1", "series", "Rick and Morty S01E01", 2013), ("tt5491994:1:1", "series", "Planet Earth II S01E01", 2016), ("tt0108778:1:1", "series", "Friends S01E01", 1994),
    ("tt7366338:1:1", "series", "Chernobyl S01E01", 2019), ("tt4574334:1:1", "series", "Stranger Things S01E01", 2016),
    ("tt0118799", "movie", "Life Is Beautiful", 1997), ("tt0120815", "movie", "Saving Private Ryan", 1998),
]
PT_RE = re.compile(r"^(por|pt|pob|pt-?br|pt-?pt|ptb|ptp|portuguese|portugu)", re.I)


def get(url, timeout=25, binary=False, headers=None):
    t0 = time.time()
    req = urllib.request.Request(url, headers=dict({"User-Agent": UA, "Accept": "*/*"}, **(headers or {})))
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            b = r.read(3_000_000)
            return r.status, b if binary else b.decode("utf-8", "replace"), int((time.time() - t0) * 1000), dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code, (e.read(2000).decode("utf-8", "replace") if e.fp else ""), int((time.time() - t0) * 1000), dict(e.headers or {})
    except Exception as e:
        return 0, repr(e), int((time.time() - t0) * 1000), {}


def stremio(base):
    def f(imdb, typ, name, year):
        st, body, ms, h = get("%s/subtitles/%s/%s.json" % (base, typ, urllib.parse.quote(imdb, safe=":")))
        out = []
        try:
            for s in json.loads(body).get("subtitles", []):
                out.append((s.get("lang", ""), s.get("url", "")))
        except Exception:
            pass
        return st, ms, out, body[:120]
    return f


def podnapisi(imdb, typ, name, year):
    base = imdb.split(":")[0]
    q = urllib.parse.urlencode({"keywords": name.split(" S0")[0], "language": "pt", "movie_type": "movie" if typ == "movie" else "tv-series", "year": year if typ == "movie" else "", "format": "json"})
    st, body, ms, h = get("https://www.podnapisi.net/subtitles/search/advanced?" + q, headers={"Accept": "application/json"})
    out = []
    try:
        for s in json.loads(body).get("data", []):
            out.append((s.get("language", ""), "https://www.podnapisi.net" + s.get("download", "")))
    except Exception:
        pass
    return st, ms, out, body[:120]


def oslegacy(imdb, typ, name, year):
    parts = imdb.split(":")
    path = "imdbid-%s" % parts[0].replace("tt", "")
    if typ == "series": path = "episode-%s/imdbid-%s/season-%s" % (parts[2], parts[0].replace("tt", ""), parts[1])
    st, body, ms, h = get("https://rest.opensubtitles.org/search/%s/sublanguageid-por" % path, headers={"X-User-Agent": "TemporaryUserAgent"})
    out = []
    try:
        for s in json.loads(body):
            out.append((s.get("SubLanguageID", ""), s.get("SubDownloadLink", "")))
    except Exception:
        pass
    return st, ms, out, body[:120]


def wyzie(imdb, typ, name, year):
    parts = imdb.split(":")
    q = "https://sub.wyzie.ru/search?id=%s&language=pt" % parts[0] + ("&season=%s&episode=%s" % (parts[1], parts[2]) if typ == "series" else "")
    st, body, ms, h = get(q)
    out = []
    try:
        for s in json.loads(body):
            out.append((s.get("language", "") or s.get("lang", ""), s.get("url", "")))
    except Exception:
        pass
    return st, ms, out, body[:120]


SOURCES = [
    ("stremio-opensubtitles-v3", stremio("https://opensubtitles-v3.strem.io")),
    ("podnapisi", podnapisi),
    ("opensubtitles-rest-legacy", oslegacy),
    ("wyzie", wyzie),
]
# outros addons Stremio com manifesto publico (so testa se o manifesto responde e declara 'subtitles')
MANIFESTS = ["https://opensubtitles-v3.strem.io/manifest.json", "https://opensubtitlesv3-pro.strem.io/manifest.json", "https://subs5.strem.io/manifest.json", "https://stremio-subs.vercel.app/manifest.json",
             "https://sub.wyzie.ru/manifest.json", "https://subsource.stremio.pt/manifest.json", "https://opensubtitles.stremio.ru/manifest.json", "https://subdl.com/stremio/manifest.json",
             "https://addon-osv3-open.dexter21767.com/manifest.json", "https://subtitles.strem.io/manifest.json", "https://stremio-addon-subtitles.vercel.app/manifest.json"]
DOCS = ["https://www.podnapisi.net/robots.txt", "https://www.podnapisi.net/en/about/terms", "https://opensubtitles.stackoverflow.com/", "https://rest.opensubtitles.org/robots.txt",
        "https://opensubtitles-v3.strem.io/manifest.json", "https://api.opensubtitles.com/api/v1/infos/languages", "https://api.subdl.com/api/v1/subtitles?imdb_id=tt0068646&languages=PT", "https://sub.wyzie.ru/"]


def sniff(url):
    """baixa uma legenda de teste e diz se parece SRT/ZIP/VTT e quantas falas"""
    st, b, ms, h = get(url, binary=True, timeout=40)
    info = {"status": st, "bytes": len(b) if st == 200 else 0, "ms": ms}
    if st != 200: return info
    if b[:2] == b"PK":
        try:
            z = zipfile.ZipFile(io.BytesIO(b)); n = [x for x in z.namelist() if x.lower().endswith((".srt", ".vtt", ".ass", ".sub"))]
            info["zip"] = n[:2]
            b = z.read(n[0]) if n else b""
        except Exception: pass
    elif b[:2] == b"\x1f\x8b":
        try: b = gzip.decompress(b)
        except Exception: pass
    t = b.decode("utf-8", "replace")
    info["fala"] = len(re.findall(r"\d\d:\d\d:\d\d[,.]\d\d\d\s*-->", t))
    info["fmt"] = "vtt" if t.lstrip("\ufeff").startswith("WEBVTT") else "srt" if info["fala"] else "?"
    return info


def main():
    res = {"docs": {}, "manifests": {}, "fontes": {}}
    for u in DOCS:
        st, body, ms, h = get(u)
        res["docs"][u] = {"status": st, "ms": ms, "head": body[:1500] if "terms" in u or "robots" in u or "manifest" in u else body[:200]}
    for u in MANIFESTS:
        st, body, ms, h = get(u)
        r = {"status": st, "ms": ms}
        try:
            m = json.loads(body); r["name"] = m.get("name"); r["resources"] = [x if isinstance(x, str) else x.get("name") for x in m.get("resources", [])]; r["types"] = m.get("types")
        except Exception: r["head"] = body[:80]
        res["manifests"][u] = r
    for nome, fn in SOURCES:
        rows = []
        for imdb, typ, name, year in SAMPLE:
            st, ms, out, head = fn(imdb, typ, name, year)
            pt = [x for x in out if PT_RE.match(x[0] or "")]
            row = {"t": name, "status": st, "ms": ms, "total": len(out), "pt": len(pt), "langs": sorted(set(x[0] for x in out))[:12]}
            if not out: row["head"] = head
            if pt and pt[0][1]: row["dl"] = sniff(pt[0][1])
            rows.append(row)
            time.sleep(1.0)
            print(nome, name, st, ms, len(out), len(pt), flush=True)
        n = len(rows); ok = [r for r in rows if r["pt"] > 0]
        ms_ = sorted(r["ms"] for r in rows)
        res["fontes"][nome] = {"titulos": n, "com_pt": len(ok), "taxa_pt": round(len(ok) / n, 2), "mediana_ms": ms_[n // 2], "p95_ms": ms_[int(n * .95)], "media_pt_por_titulo": round(sum(r["pt"] for r in rows) / n, 1),
                               "downloads_ok": sum(1 for r in rows if r.get("dl", {}).get("fala", 0) > 50), "status": sorted(set(r["status"] for r in rows)), "linhas": rows}
    json.dump(res, open(sys.argv[1], "w"), indent=1, ensure_ascii=False)
    for k, v in res["fontes"].items():
        print("RESUMO", k, {x: v[x] for x in v if x != "linhas"})


main()
