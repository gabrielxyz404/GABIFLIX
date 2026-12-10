#!/usr/bin/env python3
"""Sonda a addons Stremio de legendas PT (mesmo protocolo do OpenSubtitles v3). Só leitura, poucos pedidos, UA próprio, sem chaves nem contas.
1) lê as páginas públicas do catálogo stremio-addons.net e extrai os URLs de manifest/instalação que aparecem lá (guarda-os SEM segmentos que pareçam chaves);
2) para cada manifest público: lê o manifest (recursos, tipos, se exige configuração) e, se declara 'subtitles' e não exige configuração, pede as legendas de N filmes (latência, nº, línguas).
Não guarda texto de legendas nem URLs pessoais (qualquer segmento de caminho com >= 20 caracteres é substituído). Uso: sonda_addons.py CATALOGO.json SAIDA_DIR [N]"""
import json, os, re, sys, time, urllib.parse, urllib.request, urllib.error

UA = "FramePlayBench/1.0 (subtitle-source research; automated, low volume)"
SLUGS = ["tugasubs", "legendasdivx-pt", "streamio-auto-subs", "subsense", "stremio-community-subtitles", "aio-subtitle-pro", "subpool-by-diavelin", "wyzie-subs", "pipocas-tv-legendas", "opensubtitles-pro", "subsource-subtitles", "subdl"]
FIXOS = {"tugasubs": "https://tugasubs.pt-pt.workers.dev", "opensubtitles_pro_configurado": "https://opensubtitlesv3-pro.dexter21767.com/eyJsYW5ncyI6WyJwb3J0dWd1ZXNlIiwicG9ydHVndWVzZS1iciJdLCJzb3VyY2UiOiJhbGwiLCJhaVRyYW5zbGF0ZWQiOmZhbHNlLCJhdXRvQWRqdXN0bWVudCI6dHJ1ZX0=", "opensubtitles_pro_dexter": "https://opensubtitlesv3-pro.dexter21767.com", "opensubtitles_v3_ref": "https://opensubtitles-v3.strem.io", "subsense_publico": "https://subsense.nepiraw.com"}
PAUSA = 1.2


def get(url, headers=None, timeout=30, maxbytes=2_000_000):
    h = {"User-Agent": UA}
    h.update(headers or {})
    t0 = time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=timeout) as r:
            b = r.read(maxbytes)
            return {"st": r.status, "ms": int((time.time() - t0) * 1000), "n": len(b), "body": b, "ct": r.headers.get("Content-Type", "")}
    except urllib.error.HTTPError as e:
        return {"st": e.code, "ms": int((time.time() - t0) * 1000), "n": 0, "body": e.read(20000) if hasattr(e, "read") else b"", "ct": ""}
    except Exception as e:
        return {"st": 0, "ms": int((time.time() - t0) * 1000), "n": 0, "body": b"", "err": str(e)[:140], "ct": ""}
    finally:
        time.sleep(PAUSA)


def redigir(u):
    """tira query/fragmento e segmentos longos (poderiam ser chaves ou configuração pessoal)"""
    try:
        p = urllib.parse.urlsplit(u)
    except Exception:
        return "?"
    segs = [("<redigido>" if len(s) >= 20 or re.search(r"[A-Za-z0-9+/=_-]{16,}", s) else s) for s in p.path.split("/")]
    return "%s://%s%s" % (p.scheme, p.netloc, "/".join(segs))


def js(r):
    try:
        return json.loads(r["body"].decode("utf-8", "replace"))
    except Exception:
        return None


def catalogo(out):
    res = {}
    achados = {}
    for slug in SLUGS:
        r = get("https://stremio-addons.net/addons/" + slug)
        t = r["body"].decode("utf-8", "replace")
        urls = set(re.findall(r"https?://[^\s\"'<>\\]+manifest\.json", t)) | set(re.findall(r"stremio://[^\s\"'<>\\]+", t))
        urls = {u.replace("stremio://", "https://") for u in urls}
        urls = {u for u in urls if "stremio-addons.net" not in u}
        res[slug] = {"st": r["st"], "ms": r["ms"], "n": r["n"], "manifests": sorted(redigir(u) for u in urls)}
        for u in urls:
            achados.setdefault(slug, []).append(u)
    return res, achados


def estudar(nome, base, filmes):
    base = re.sub(r"/manifest\.json.*$", "", base).rstrip("/")
    d = {"base": redigir(base)}
    r = get(base + "/manifest.json", {"Accept": "application/json"})
    m = js(r)
    d["manifest"] = {"st": r["st"], "ms": r["ms"], "err": r.get("err")}
    if not isinstance(m, dict):
        return d
    d["manifest"].update({"name": m.get("name"), "version": m.get("version"), "types": m.get("types"), "resources": [x if isinstance(x, str) else x.get("name") for x in (m.get("resources") or [])], "idPrefixes": m.get("idPrefixes"),
                          "configurationRequired": (m.get("behaviorHints") or {}).get("configurationRequired"), "configurable": (m.get("behaviorHints") or {}).get("configurable"),
                          "config_chaves": [c.get("key") for c in (m.get("config") or [])], "config_tipos": [c.get("type") for c in (m.get("config") or [])]})
    if "subtitles" not in d["manifest"]["resources"]:
        return d
    if d["manifest"]["configurationRequired"]:
        d["consulta"] = "não testado: o manifest exige configuração (conta/chave/língua) antes de responder"
        # tenta na mesma sem configuração: alguns respondem com valores por omissão
    lat, tot, pt, langs, fontes = [], 0, 0, {}, {}
    ex_ok = []
    from comum import enc_name
    for f in filmes:
        ex = "videoHash=%s&videoSize=%d&filename=%s" % (f["hash"], f["size"], enc_name(f["ficheiro"]))
        r = get("%s/subtitles/movie/%s/%s.json" % (base, f["imdb"], ex), {"Accept": "application/json"}, timeout=45)
        j = js(r)
        subs = (j or {}).get("subtitles") if isinstance(j, dict) else None
        e = {"id": f["id"], "st": r["st"], "ms": r["ms"], "n": len(subs or []), "err": r.get("err")}
        lat.append(r["ms"])
        for x in subs or []:
            lg = str(x.get("lang"))
            langs[lg] = langs.get(lg, 0) + 1
            if "por" in lg.lower() or lg.lower().startswith("pt") or lg.lower() == "pob":
                pt += 1
                fonte = str(x.get("source") or x.get("id", "")[:20])
                fontes[fonte] = fontes.get(fonte, 0) + 1
        tot += len(subs or [])
        d.setdefault("filmes", []).append(e)
        if subs:
            ex_ok.append(subs)
    d["total"], d["pt"], d["langs"], d["pt_por_fonte"] = tot, pt, langs, fontes
    d["latencia_ms"] = {"min": min(lat), "max": max(lat), "media": int(sum(lat) / len(lat))} if lat else None
    # uma descarga de PT para medir latência/formato
    for subs in ex_ok:
        for x in subs:
            lg = str(x.get("lang")).lower()
            if (lg.startswith("pt") or lg in ("por", "pob")) and x.get("url"):
                z = get(x["url"], timeout=45)
                d["download_pt"] = {"st": z["st"], "ms": z["ms"], "n": z["n"], "webvtt": z["body"][:6] == b"WEBVTT", "dominio": urllib.parse.urlsplit(x["url"]).netloc}
                return d
    return d


def main():
    cat, out = sys.argv[1], sys.argv[2]
    n = int(sys.argv[3]) if len(sys.argv) > 3 else 4
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    os.makedirs(out, exist_ok=True)
    filmes = json.load(open(cat))["filmes"][:n]
    R = {"ua": UA, "quando": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    R["catalogo"], achados = catalogo(out)
    alvos = dict(FIXOS)
    for slug, us in achados.items():
        for i, u in enumerate([u for u in us if "<redigido>" not in redigir(u)][:2]):   # URLs com segmentos longos podem ser pessoais: nunca se usam
            alvos["cat_%s_%d" % (slug, i)] = u
    R["addons"] = {}
    for nome, base in alvos.items():
        print("== addon", nome, flush=True)
        try:
            R["addons"][nome] = estudar(nome, base, filmes)
        except Exception as e:
            R["addons"][nome] = {"erro": str(e)[:200]}
    json.dump(R, open(os.path.join(out, "sonda_addons.json"), "w"), indent=1, ensure_ascii=False)
    print(json.dumps(R, indent=1, ensure_ascii=False)[:8000])


if __name__ == "__main__":
    main()
