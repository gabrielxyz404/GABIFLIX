#!/usr/bin/env python3
"""Fontes extra de legendas PT para a bancada (protótipo; nada disto está no produto).
Só fontes públicas sem chave nem conta. Cliente identificado (User-Agent próprio, sem dados pessoais), pausa entre pedidos, poucos pedidos por filme.
Cada fonte devolve itens {fonte, id, lang ('por' = PT-PT, 'pob' = PT-BR), rel, baixar()}; ordem de preferência: PT-PT primeiro.
Nunca regista texto de legendas."""
import io, json, os, re, time, urllib.parse, urllib.request, urllib.error, zipfile

UA = "FramePlayBench/1.0 (subtitle-source research; automated, low volume)"
PAUSA = float(os.environ.get("FONTES_PAUSA", "1.2"))
MAX_POR_FONTE = int(os.environ.get("FONTES_MAX", "4"))   # no máximo N legendas PT por fonte e por filme (PT-PT primeiro)
LOG = []


def _get(url, headers=None, timeout=20, maxbytes=4_000_000):
    h = {"User-Agent": UA}
    h.update(headers or {})
    t0 = time.time()
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=timeout) as r:
            return r.status, r.read(maxbytes), dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code, b"", dict(e.headers or {})
    except Exception as e:
        return 0, str(e).encode()[:200], {}
    finally:
        LOG.append((url.split("?")[0], time.time() - t0))
        time.sleep(PAUSA)


def _zip_first_sub(b):
    try:
        z = zipfile.ZipFile(io.BytesIO(b))
        nomes = [n for n in z.namelist() if n.lower().endswith((".srt", ".sub", ".ass", ".ssa", ".vtt"))]
        if not nomes:
            return None
        nomes.sort(key=lambda n: (not n.lower().endswith(".srt"), n))
        return z.read(nomes[0])
    except Exception:
        return None


# ---------------------------------------------------------------------------------------------- Podnapisi (JSON público)
def podnapisi(f):
    """pesquisa por título+ano (como o subliminal); língua 'pt' (PT-PT) e 'pb' (PT-BR). -> lista de itens"""
    base = "https://www.podnapisi.net/subtitles/search/advanced"
    out, vistos = [], set()
    for lang, tag in (("pt", "por"), ("pb", "pob")):
        q = {"keywords": f["titulo"], "language": lang, "movie_type": "movie", "year": f["ano"]}
        st, body, _ = _get(base + "?" + urllib.parse.urlencode(q), {"Accept": "application/json"})
        if st != 200:
            out.append({"erro": "podnapisi %s: http %d" % (lang, st)})
            continue
        try:
            j = json.loads(body.decode("utf-8", "replace"))
        except Exception:
            out.append({"erro": "podnapisi %s: JSON inválido" % lang})
            continue
        for d in (j.get("data") or []):
            try:
                if str((d.get("movie") or {}).get("year")) != str(f["ano"]):
                    continue
                if d["id"] in vistos:
                    continue
                vistos.add(d["id"])
                rel = " ".join((d.get("releases") or []) + (d.get("custom_releases") or []))[:200]
                out.append({"fonte": "podnapisi", "id": d["id"], "lang": tag, "rel": rel,
                            "url": "https://www.podnapisi.net/subtitles/%s/download?container=zip" % d["id"], "zip": True,
                            "hi": "hearing_impaired" in (d.get("flags") or [])})
            except Exception:
                continue
    return out


# ---------------------------------------------------------------------------------------------- YIFY Subtitles (HTML por IMDb id)
def yify(f):
    st, body, _ = _get("https://yifysubtitles.ch/movie-imdb/" + f["imdb"], {"Accept": "text/html"})
    if st == 404:
        return []
    if st != 200:
        return [{"erro": "yify: http %d" % st}]
    t = body.decode("utf-8", "replace")
    out = []
    for row in re.findall(r"<tr[^>]*>(.*?)</tr>", t, re.S):
        tds = re.findall(r"<td[^>]*>(.*?)</td>", row, re.S)
        if len(tds) < 3:
            continue
        lang = re.sub(r"<[^>]+>", "", tds[1]).strip()
        if lang not in ("Portuguese", "Brazilian Portuguese"):
            continue
        m = re.search(r'href="(/subtitles/[^"]+)"', tds[2])
        if not m:
            continue
        rel = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", tds[2])).replace("subtitle", "", 1).strip()[:200]
        out.append({"fonte": "yify", "id": m.group(1), "lang": "pob" if lang.startswith("Brazilian") else "por", "rel": rel,
                    "pagina": "https://yifysubtitles.ch" + m.group(1), "zip": True, "hi": "hi-subtitle" in tds[3] if len(tds) > 3 else False})
    return out


def resolver_yify(item):
    st, body, _ = _get(item["pagina"], {"Accept": "text/html", "Referer": "https://yifysubtitles.ch"})
    if st != 200:
        return None
    m = re.search(r'class="[^"]*download-subtitle[^"]*"[^>]*href="([^"]+)"', body.decode("utf-8", "replace")) or re.search(r'href="([^"]+)"[^>]*class="[^"]*download-subtitle', body.decode("utf-8", "replace"))
    return ("https://yifysubtitles.ch" + m.group(1)) if m else None


FONTES = {"podnapisi": podnapisi, "yify": yify}


def descarregar(item):
    """-> bytes da legenda (srt) ou None"""
    url = item.get("url")
    if not url and item["fonte"] == "yify":
        url = resolver_yify(item)
    if not url:
        return None
    st, body, hd = _get(url, {"Referer": item.get("pagina", "")} if item.get("pagina") else None, timeout=30)
    if st != 200 or len(body) < 100:
        return None
    if item.get("zip") or body[:2] == b"PK":
        return _zip_first_sub(body)
    return body


# ---------------------------------------------------------------------------------------------- variante PT-PT / PT-BR pelo texto (só contagens)
_BR = [r"\bvocê(s)?\b", r"\ba gente\b", r"\b(estou|está|estão|tá|estamos|estava|estavam)\s+\w+ndo\b", r"\bônibus\b", r"\bgarota\b", r"\bcara\b", r"\bnegócio\b", r"\bpra\b", r"\bfala\b", r"\bbanheiro\b", r"\bcafé da manhã\b", r"\bmoça\b", r"\bmeu bem\b"]
_PT = [r"\b(estou|estás|está|estamos|estão|estava|estavam)\s+a\s+\w+(ar|er|ir|or)\b", r"\bestás\b", r"\btu\b", r"\bpá\b", r"\bmiúd[oa]s?\b", r"\bautocarro\b", r"\bfixe\b", r"\brapariga\b", r"\bcomboio\b", r"\bcasa de banho\b", r"\bpequeno-almoço\b", r"\bpois\b", r"\bpercebes?\b", r"\bgajo\b", r"\bfaz favor\b", r"\bvocê\s+é\s+um\s+senhor\b"]


def decodificar(b):
    for enc in ("utf-8-sig", "cp1252", "latin-1"):
        try:
            return b.decode(enc)
        except Exception:
            continue
    return b.decode("latin-1", "replace")


def variante_texto(b):
    """-> ('pt'|'br'|'?', n_pt, n_br): contagem de marcas léxicas/gramaticais; limiar de decisão: >= 12 marcas e razão >= 1,6"""
    t = decodificar(b).lower()
    t = re.sub(r"<[^>]+>", " ", t)
    npt = sum(len(re.findall(p, t)) for p in _PT)
    nbr = sum(len(re.findall(p, t)) for p in _BR)
    if npt >= 12 and npt >= 1.6 * nbr:
        return "pt", npt, nbr
    if nbr >= 12 and nbr >= 1.6 * npt:
        return "br", npt, nbr
    return "?", npt, nbr


def baixar_extras(f, cache, primeiro_idx=1000, fontes=None):
    """Descarrega as legendas PT das fontes extra para cache/subs/<idx>.bin. -> (linhas do subs.tsv, metadados por idx, resumo por fonte)"""
    fontes = fontes or [x for x in os.environ.get("FONTES", "podnapisi,yify").split(",") if x]
    rows, meta, resumo = [], {}, {}
    idx = primeiro_idx
    for nome in fontes:
        fn = FONTES.get(nome)
        if not fn:
            continue
        t0 = time.time()
        try:
            itens = fn(f)
        except Exception as e:
            itens = [{"erro": "%s: %s" % (nome, str(e)[:100])}]
        erros = [i["erro"] for i in itens if "erro" in i]
        itens = [i for i in itens if "erro" not in i]
        # PT-PT primeiro, depois PT-BR; dentro de cada, sem HI primeiro
        itens.sort(key=lambda i: (i["lang"] != "por", i.get("hi", False)))
        n_ok = 0
        for it in itens[:MAX_POR_FONTE]:
            b = descarregar(it)
            if not b:
                continue
            p = os.path.join(cache, "subs", "%d.bin" % idx)
            open(p, "wb").write(b)
            v, npt, nbr = variante_texto(b)
            url = "fonte://%s/%s" % (nome, it["id"])
            relx = (it.get("rel") or "").replace("\t", " ").replace("\n", " ")
            rows.append("%d\tpt\t%s\t\t0\t%s\tsubs/%d.bin\t%s" % (idx, it["lang"], url, idx, relx))
            meta[str(idx)] = {"fonte": nome, "variante_etiqueta": "pt" if it["lang"] == "por" else "br", "variante_texto": v, "n_pt": npt, "n_br": nbr, "bytes": len(b)}
            idx += 1
            n_ok += 1
        resumo[nome] = {"candidatas": len(itens), "pt_etiqueta_pt": sum(1 for i in itens if i["lang"] == "por"), "pt_etiqueta_br": sum(1 for i in itens if i["lang"] == "pob"), "baixadas": n_ok, "erros": erros, "s": round(time.time() - t0, 1)}
    return rows, meta, resumo
