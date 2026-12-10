#!/usr/bin/env python3
"""Sonda às fontes públicas de legendas PT sem chave nem conta (só leitura; poucos pedidos, com pausa).
Identifica-se com um User-Agent próprio, sem dados pessoais. NÃO guarda nem escreve texto de legendas: só códigos, tamanhos e contagens.
Guarda o texto dos robots.txt e das páginas de termos (são páginas legais públicas) em SAIDA/legal/ para leitura.
Uso: sonda_fontes.py CATALOGO.json SAIDA_DIR [N_FILMES]"""
import json, os, re, sys, time, io, zipfile, urllib.parse, urllib.request, urllib.error

UA = "FramePlayBench/1.0 (subtitle-source research; automated, low volume)"
PAUSA = 1.5


def get(url, headers=None, timeout=25, maxbytes=3_000_000):
    h = {"User-Agent": UA}
    h.update(headers or {})
    t0 = time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=timeout) as r:
            body = r.read(maxbytes)
            return {"st": r.status, "ct": r.headers.get("Content-Type", ""), "server": r.headers.get("Server", ""), "cf": bool(r.headers.get("cf-ray")), "ms": int((time.time() - t0) * 1000), "n": len(body), "body": body, "hdr": dict(r.headers)}
    except urllib.error.HTTPError as e:
        b = e.read(60000) if hasattr(e, "read") else b""
        return {"st": e.code, "ct": e.headers.get("Content-Type", ""), "server": e.headers.get("Server", ""), "cf": bool(e.headers.get("cf-ray")), "ms": int((time.time() - t0) * 1000), "n": len(b), "body": b, "hdr": dict(e.headers)}
    except Exception as e:
        return {"st": 0, "err": str(e)[:160], "ms": int((time.time() - t0) * 1000), "n": 0, "body": b"", "hdr": {}}
    finally:
        time.sleep(PAUSA)


def resumo(r):
    return {k: r[k] for k in ("st", "ct", "server", "cf", "ms", "n", "err") if k in r}


def js(r):
    try:
        return json.loads(r["body"].decode("utf-8", "replace"))
    except Exception:
        return None


def zip_info(b):
    try:
        z = zipfile.ZipFile(io.BytesIO(b))
        return {"zip": True, "ficheiros": [os.path.splitext(n)[1].lower() for n in z.namelist()]}
    except Exception:
        return {"zip": False, "inicio_hex": b[:8].hex()}


def podnapisi(f, out):
    res = {}
    base = "https://www.podnapisi.net/subtitles/search/advanced"
    for lang in ("pt", "pb", "pt-BR"):
        q = {"keywords": f["titulo"], "language": lang, "movie_type": "movie", "year": f["ano"]}
        r = get(base + "?" + urllib.parse.urlencode(q), {"Accept": "application/json"})
        j = js(r)
        d = {"http": resumo(r)}
        if isinstance(j, dict):
            d["chaves"] = sorted(j.keys())
            d["page"], d["all_pages"] = j.get("page"), j.get("all_pages")
            data = j.get("data") or []
            d["n"] = len(data)
            d["langs"] = sorted({x.get("language") for x in data})
            d["flags"] = sorted({fl for x in data for fl in (x.get("flags") or [])})
            d["anos_ok"] = sum(1 for x in data if str((x.get("movie") or {}).get("year")) == str(f["ano"]))
            d["campos"] = sorted(data[0].keys()) if data else []
            if lang == "pt" and data:
                sid = data[0]["id"]
                z = get("https://www.podnapisi.net/subtitles/%s/download?container=zip" % sid)
                d["download"] = dict(resumo(z), **zip_info(z["body"]))
        res[lang] = d
    # pesquisa por IMDb id (sem título)?
    r = get(base + "?" + urllib.parse.urlencode({"keywords": f["imdb"], "language": "pt", "movie_type": "movie"}), {"Accept": "application/json"})
    j = js(r)
    res["por_imdb_no_keywords"] = {"http": resumo(r), "n": len((j or {}).get("data") or []) if isinstance(j, dict) else None}
    return res


def yify(f, out):
    res = {}
    r = get("https://yifysubtitles.ch/movie-imdb/" + f["imdb"], {"Accept": "text/html"})
    t = r["body"].decode("utf-8", "replace")
    d = {"http": resumo(r)}
    rows = re.findall(r"<tr[^>]*data-id=[^>]*>.*?</tr>", t, re.S) or re.findall(r"<tr>.*?</tr>", t, re.S)
    d["linhas"] = len(rows)
    d["pt"] = len(re.findall(r"(?i)<span class=\"sub-lang\">\s*Portuguese\s*</span>", t))
    d["pt_br"] = len(re.findall(r"(?i)<span class=\"sub-lang\">\s*Brazilian Portuguese\s*</span>", t))
    d["pt_texto_solto"] = len(re.findall(r"Portuguese", t))
    d["link_subtitle"] = len(re.findall(r"/subtitles/[a-z0-9\-]+", t))
    res["pagina"] = d
    return res


def subf2m(f, out):
    q = urllib.parse.quote(f["titulo"])
    r = get("https://subf2m.co/subtitles/searchbytitle?query=%s&l=" % q)
    t = r["body"].decode("utf-8", "replace")
    return {"pesquisa": dict(resumo(r), titulos=len(re.findall(r"class=['\"]title['\"]", t)), cloudflare_desafio=("Just a moment" in t or "challenge-platform" in t))}


SUBSENSE = "https://subsense.nepiraw.com"
UID = "fpbench1"          # identificador de 8 letras exigido pelo addon (não é conta nem chave)


def extras(f):
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    from comum import enc_name
    return "videoHash=%s&videoSize=%d&filename=%s" % (f["hash"], f["size"], enc_name(f["ficheiro"]))


def addons(f, out):
    """addons Stremio de legendas sem chave do utilizador: OpenSubtitles v3 (referência) e SubSense (instância pública)"""
    res = {}
    ex = extras(f)
    r = get("https://opensubtitles-v3.strem.io/subtitles/movie/%s/%s.json" % (f["imdb"], ex))
    j = js(r) or {}
    subs = j.get("subtitles") or []
    res["opensubtitles_v3"] = dict(resumo(r), n=len(subs), pt=sum(1 for x in subs if (x.get("lang") or "").lower() in ("por", "pob", "pt", "pt-br")), langs_pt=sorted({x.get("lang") for x in subs if "po" in (x.get("lang") or "").lower() or "pt" in (x.get("lang") or "").lower()}))
    cfg = urllib.parse.quote(json.dumps({"languages": ["pt", "pt-BR"], "maxSubtitles": 100}, separators=(",", ":")), safe="")
    r = get("%s/%s-%s/subtitles/movie/%s/%s.json" % (SUBSENSE, UID, cfg, f["imdb"], ex), timeout=40)
    j = js(r) or {}
    subs = j.get("subtitles") or []
    d = dict(resumo(r), n=len(subs))
    d["por_lang"] = {}
    d["por_fonte"] = {}
    for x in subs:
        d["por_lang"][str(x.get("lang"))] = d["por_lang"].get(str(x.get("lang")), 0) + 1
        d["por_fonte"][str(x.get("source"))] = d["por_fonte"].get(str(x.get("source")), 0) + 1
    d["campos"] = sorted(subs[0].keys()) if subs else []
    d["exemplo_label"] = (subs[0].get("label") if subs else None)
    d["urls_dominios"] = sorted({urllib.parse.urlparse(x.get("url", "")).netloc for x in subs})
    if subs:
        x = [y for y in subs if str(y.get("source", "")).lower() != "opensubtitles"][:1] or subs[:1]
        z = get(x[0]["url"], timeout=40)
        d["download"] = dict(resumo(z), comeca_webvtt=z["body"][:6] == b"WEBVTT", fonte=x[0].get("source"))
    res["subsense"] = d
    return res


def outras(f):
    res = {}
    alvos = {
        "subtitlecat": "https://www.subtitlecat.com/index.php?search=" + urllib.parse.quote(f["titulo"]),
        "subtis_api": "https://api.subt.is/v1/subtitle/find/file/name/" + urllib.parse.quote(f["ficheiro"], safe=""),
        "gestdown_pesquisa": "https://api.gestdown.info/shows/search/Friends",
        "gestdown_linguas": "https://api.gestdown.info/languages",
        "subtitulamos_home": "https://www.subtitulamos.tv/",
        "tvsubtitles_home": "https://www.tvsubtitles.net/",
        "addic7ed_home": "https://www.addic7ed.com/",
        "opensubtitles_org_rest_ua_proprio": "https://rest.opensubtitles.org/search/imdbid-%s/sublanguageid-por" % f["imdb"].lstrip("t"),
        "subsense_manifest": SUBSENSE + "/manifest.json",
        "legendasdivx_home": "https://www.legendasdivx.pt/",
        "pipocas_home": "https://pipocas.tv/",
    }
    for k, u in alvos.items():
        r = get(u, {"Accept": "application/json, text/html"})
        d = resumo(r)
        if k == "gestdown_linguas":
            j = js(r)
            if isinstance(j, list):
                d["pt"] = [x for x in j if "ortug" in json.dumps(x)][:4]
        res[k] = d
    return res


def legal(out):
    os.makedirs(os.path.join(out, "legal"), exist_ok=True)
    sites = {
        "podnapisi": ["https://www.podnapisi.net/robots.txt", "https://www.podnapisi.net/terms", "https://www.podnapisi.net/en/terms-of-use", "https://www.podnapisi.net/about"],
        "subsense": ["https://subsense.nepiraw.com/robots.txt", "https://subsense.nepiraw.com/configure"],
        "yify": ["https://yifysubtitles.ch/robots.txt", "https://yifysubtitles.ch/terms"],
        "subf2m": ["https://subf2m.co/robots.txt", "https://subf2m.co/terms"],
        "subtitlecat": ["https://www.subtitlecat.com/robots.txt"],
        "gestdown": ["https://api.gestdown.info/robots.txt", "https://api.gestdown.info/swagger/index.html", "https://gestdown.info/"],
        "subtitulamos": ["https://www.subtitulamos.tv/robots.txt", "https://www.subtitulamos.tv/terms"],
        "opensubtitles_org": ["https://www.opensubtitles.org/robots.txt"],
    }
    res = {}
    for nome, urls in sites.items():
        for u in urls:
            r = get(u, {"Accept": "text/plain, text/html"}, maxbytes=400_000)
            d = resumo(r)
            if r["st"] == 200 and r["n"]:
                t = r["body"].decode("utf-8", "replace")
                if not u.endswith("robots.txt"):
                    t = re.sub(r"(?s)<(script|style)[^>]*>.*?</\1>", " ", t)
                    t = re.sub(r"<[^>]+>", " ", t)
                    t = re.sub(r"\s+", " ", t)
                fn = nome + "-" + re.sub(r"[^a-z0-9]+", "_", u.split("//", 1)[1].lower()) + ".txt"
                open(os.path.join(out, "legal", fn), "w", encoding="utf-8").write(t[:25000])
                d["guardado"] = fn
            res[u] = d
    return res


def main():
    cat, out = sys.argv[1], sys.argv[2]
    n = int(sys.argv[3]) if len(sys.argv) > 3 else 4
    os.makedirs(out, exist_ok=True)
    films = json.load(open(cat))["filmes"][:n]
    R = {"ua": UA, "quando": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "filmes": []}
    for f in films:
        print("== sonda", f["id"], flush=True)
        R["filmes"].append({"id": f["id"], "podnapisi": podnapisi(f, out), "yify": yify(f, out), "subf2m": subf2m(f, out), "addons": addons(f, out)})
    R["outras"] = outras(films[0])
    R["legal"] = legal(out)
    json.dump(R, open(os.path.join(out, "sonda.json"), "w"), indent=1, ensure_ascii=False)
    print(json.dumps(R, indent=1, ensure_ascii=False)[:6000])


if __name__ == "__main__":
    main()
