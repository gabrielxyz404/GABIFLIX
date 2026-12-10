#!/usr/bin/env python3
"""Catálogo da bancada real: filmes de domínio público com ficheiro de vídeo em archive.org, IMDb id conhecido e >= 1 legenda PT no addon público.
Corre só no CI (a rede do dev não chega a archive.org). Sem chaves. Uso: catalogo.py SAIDA.json [--max N] [--paralelo K]
Passos por candidato: título/ano (archive.org) -> IMDb id (Cinemeta, público) -> ficheiro de vídeo mais pequeno com a duração do filme -> moviehash por 2 pedidos Range ->
pergunta ao addon (como a app: com videoHash/videoSize/filename, e sem) -> fica se tiver >= 1 PT. ffprobe lê o fps e a duração do ficheiro."""
import json, os, re, subprocess, sys, threading, time, urllib.parse, unicodedata
from concurrent.futures import ThreadPoolExecutor, as_completed

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from comum import *

VIDEO_EXT = re.compile(r"\.(mp4|mkv|avi|m4v|mov|mpg|mpeg|ogv|webm|wmv)$", re.I)
COLECOES = ["feature_films", "SciFi_Horror", "film_noir", "comedy_films", "classic_cinema", "FeatureFilms", "moviesandfilms"]


def norm(s):
    s = unicodedata.normalize("NFKD", s or "").encode("ascii", "ignore").decode().lower()
    s = re.sub(r"\(.*?\)|\[.*?\]", " ", s)
    s = re.sub(r"[^a-z0-9 ]+", " ", s)
    s = re.sub(r"\b(the|a|an|and|of)\b", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def clean_title(t):
    t = re.sub(r"\(.*?\)|\[.*?\]", " ", t or "")
    t = re.split(r"\s[-–|:]\s|\sfull movie|\s1[89]\d\d\b|\s20\d\d\b", t, flags=re.I)[0]
    return t.strip()


def sv(x):
    """os campos do archive.org podem vir como lista"""
    if isinstance(x, list):
        x = x[0] if x else ""
    return "" if x is None else str(x)


def year_of(doc):
    for k in ("year", "date"):
        v = sv(doc.get(k))
        m = re.search(r"(1[89]\d\d|20\d\d)", v)
        if m:
            return int(m.group(1))
    m = re.search(r"\((1[89]\d\d|20\d\d)\)", sv(doc.get("title")))
    return int(m.group(1)) if m else 0


def descobrir(limite):
    """candidatos (identifier, título, ano, downloads) pelas colecções de longas do archive.org, mais descarregados primeiro"""
    out, seen = [], set()
    for col in COLECOES:
        for page in (1, 2, 3):
            q = "collection:(%s) AND mediatype:(movies)" % col
            url = ("https://archive.org/advancedsearch.php?q=%s&fl[]=identifier&fl[]=title&fl[]=year&fl[]=date&fl[]=downloads&sort[]=downloads+desc&rows=150&page=%d&output=json"
                   % (urllib.parse.quote(q), page))
            js = get_json(url)
            docs = ((js or {}).get("response") or {}).get("docs") or []
            log("descobrir", col, "pág", page, "->", len(docs))
            if not docs:
                break
            for d in docs:
                i = sv(d.get("identifier"))
                if i and i not in seen:
                    seen.add(i)
                    out.append({"ia": i, "titulo": sv(d.get("title")), "ano": year_of(d), "downloads": int(float(sv(d.get("downloads")) or 0))})
    out.sort(key=lambda x: -x["downloads"])
    return out[:limite]


def imdb_de(titulo, ano):
    t = clean_title(titulo)
    if len(t) < 2:
        return None
    js = get_json("%s/catalog/movie/top/search=%s.json" % (CINEMETA, urllib.parse.quote(t)), tries=2)
    nt = norm(t)
    for m in (js or {}).get("metas") or []:
        nm = norm(m.get("name", ""))
        ym = re.search(r"(1[89]\d\d|20\d\d)", str(m.get("year") or m.get("releaseInfo") or ""))
        y = int(ym.group(1)) if ym else 0
        if ano and y and abs(y - ano) > 1:
            continue
        if nm == nt or (len(nt) >= 6 and (nm in nt or nt in nm) and min(len(nm), len(nt)) / max(len(nm), len(nt)) >= 0.7):
            if str(m.get("id", "")).startswith("tt"):
                return m["id"], m.get("name", ""), y
    return None


def dur_s(v):
    if v is None:
        return 0
    s = str(v)
    try:
        if ":" in s:
            p = [float(x) for x in s.split(":")]
            r = 0
            for x in p:
                r = r * 60 + x
            return r
        return float(s)
    except Exception:
        return 0


def escolher_ficheiro(ia):
    md = get_json("https://archive.org/metadata/" + urllib.parse.quote(ia), tries=2)
    if not md:
        return None
    fl = [f for f in md.get("files", []) if VIDEO_EXT.search(f.get("name", "")) and f.get("source") != "metadata"]
    cand = []
    for f in fl:
        try:
            size = int(f.get("size") or 0)
        except Exception:
            size = 0
        ln = dur_s(f.get("length"))
        if size < 40_000_000 or size > 1_800_000_000 or ln < 3300 or ln > 4 * 3600:
            continue
        cand.append((f, size, ln))
    if not cand:
        return None
    mx = max(c[2] for c in cand)
    cand = [c for c in cand if c[2] >= 0.97 * mx]
    cand.sort(key=lambda c: c[1])
    f, size, ln = cand[0]
    return {"nome": f["name"], "size": size, "length": ln, "formato": f.get("format", ""), "url": "https://archive.org/download/%s/%s" % (urllib.parse.quote(ia), urllib.parse.quote(f["name"]))}


def sonda_fps(url):
    """fps e duração do contentor pelo ffprobe (leitura de alguns pedidos Range); (fpsMilli, duração_s) ou (0, 0)"""
    try:
        r = subprocess.run(["ffprobe", "-v", "error", "-rw_timeout", "60000000", "-select_streams", "v:0", "-show_entries", "stream=r_frame_rate,avg_frame_rate:format=duration", "-of", "json", url],
                           capture_output=True, text=True, timeout=120)
        js = json.loads(r.stdout or "{}")
        fr = (js.get("streams") or [{}])[0].get("r_frame_rate", "0/1")
        a, b = fr.split("/")
        fps = float(a) / float(b) if float(b) else 0
        dur = float((js.get("format") or {}).get("duration") or 0)
        return int(round(fps * 1000)), dur
    except Exception as e:
        return 0, 0


def trabalhar(c):
    r = imdb_de(c["titulo"], c["ano"])
    if not r:
        return None, "sem imdb"
    imdb, nome, ano = r
    f = escolher_ficheiro(c["ia"])
    if not f:
        return None, "sem ficheiro de longa-metragem"
    h = moviehash_remote(f["url"])
    hsh, size = (h if h else ("", f["size"]))
    fname = f["nome"]
    ex = extras_for(hsh, size, fname)
    js, _ = addon_query(imdb, ex) if ex else (None, b"")
    plain, _ = addon_query(imdb, "")
    subs = ((js or {}).get("subtitles") or []) or []
    psub = (plain or {}).get("subtitles") or []
    todas = subs + [s for s in psub if s.get("url") not in {x.get("url") for x in subs}]
    npt = sum(1 for s in todas if is_pt(s.get("lang")))
    neng = sum(1 for s in todas if (s.get("lang") or "").lower() in ("eng", "en"))
    nh = sum(1 for s in subs if str(s.get("m", "")).lower() in ("h", "hash", "moviehash"))
    nhpt = sum(1 for s in subs if str(s.get("m", "")).lower() in ("h", "hash", "moviehash") and is_pt(s.get("lang")))
    if npt < 1:
        return None, "sem legendas PT (eng=%d)" % neng
    fps, dur = sonda_fps(f["url"])
    slug = re.sub(r"[^a-z0-9]+", "_", norm(nome)).strip("_")[:40] + "_" + imdb
    return {"id": slug, "imdb": imdb, "titulo": nome, "ano": ano, "ia": c["ia"], "ficheiro": fname, "formato": f["formato"], "url": f["url"], "size": f["size"], "hash": hsh,
            "duracao_s_ia": f["length"], "duracao_s": dur, "fpsMilli": fps, "downloads": c["downloads"],
            "addon": {"pt": npt, "eng": neng, "hash_itens": nh, "hash_pt": nhpt, "total": len(todas)}}, "ok"


def main():
    out = sys.argv[1]
    mx, par = 90, 6
    a = sys.argv[2:]
    while a:
        if a[0] == "--max":
            mx = int(a[1]); a = a[2:]
        elif a[0] == "--paralelo":
            par = int(a[1]); a = a[2:]
        else:
            a = a[1:]
    cands = descobrir(max(400, mx * 8))
    log("candidatos:", len(cands))
    films, motivos, usados_imdb = [], {}, set()
    t0 = time.time()
    with ThreadPoolExecutor(par) as ex:
        futs = {}
        it = iter(cands)
        pend = set()
        def lanca():
            try:
                c = next(it)
            except StopIteration:
                return False
            f = ex.submit(trabalhar, c)
            futs[f] = c
            pend.add(f)
            return True
        for _ in range(par * 2):
            lanca()
        while pend and len(films) < mx:
            for f in as_completed(list(pend)):
                pend.discard(f)
                c = futs[f]
                try:
                    res, why = f.result()
                except Exception as e:
                    res, why = None, "erro %s" % type(e).__name__
                if res and res["imdb"] not in usados_imdb:
                    usados_imdb.add(res["imdb"])
                    films.append(res)
                    log("FILME %d: %s (%s) imdb=%s ia=%s %s MB fps=%s PT=%d eng=%d hash=%d/%d" % (len(films), res["titulo"], res["ano"], res["imdb"], res["ia"], res["size"] // 1048576, res["fpsMilli"],
                                                                                       res["addon"]["pt"], res["addon"]["eng"], res["addon"]["hash_pt"], res["addon"]["hash_itens"]))
                else:
                    motivos[why] = motivos.get(why, 0) + 1
                if len(films) < mx:
                    lanca()
                break
    films.sort(key=lambda x: x["id"])
    # as ferramentas só usam um nome por filme: o id é único
    cat = {"gerado_em": time.strftime("%Y-%m-%d", time.gmtime()), "origem": "archive.org (domínio público) + Cinemeta + addon público de legendas do Stremio; sem chaves", "filmes": films}
    json.dump(cat, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    log("catálogo: %d filmes em %d s; recusados: %s" % (len(films), time.time() - t0, json.dumps(motivos, ensure_ascii=False)))
    log("fps:", {k: sum(1 for f in films if f["fpsMilli"] == k) for k in sorted({f["fpsMilli"] for f in films})})
    log("itens com hash do addon (PT):", sum(1 for f in films if f["addon"]["hash_pt"] > 0), "filmes")


if __name__ == "__main__":
    main()
