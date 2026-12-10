#!/usr/bin/env python3
"""Fontes extra de legendas PT para a bancada (protótipo; nada disto está no produto).
Só fontes públicas sem chave nem conta. Cliente identificado (User-Agent próprio, sem dados pessoais), pausa entre pedidos, poucos pedidos por filme.
Cada fonte devolve itens {fonte, id, lang ('por' = PT-PT, 'pob' = PT-BR), rel, baixar()}; ordem de preferência: PT-PT primeiro.
Nunca regista texto de legendas."""
import io, json, os, re, time, urllib.parse, urllib.request, urllib.error, zipfile

UA = "FramePlayBench/1.0 (subtitle-source research; automated, low volume)"
PAUSA = float(os.environ.get("FONTES_PAUSA", "1.2"))
MIN_SUB_BYTES = 1200   # uma legenda de filme tem muitos KB; abaixo disto é um aviso/placeholder
MAX_POR_FONTE = int(os.environ.get("FONTES_MAX", "6"))   # no máximo N legendas PT por fonte e por filme (PT-PT primeiro)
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



# ---------------------------------------------------------------------------------------------- SubSense (addon Stremio público, mesmo protocolo do OpenSubtitles v3)
SUBSENSE = os.environ.get("SUBSENSE_BASE", "https://subsense.nepiraw.com")
SUBSENSE_UID = "fpbench1"       # identificador de 8 caracteres exigido pelo addon; não é conta nem chave
_ORIGENS_JA_NO_BASE = ("opensubtitles",)   # a origem OpenSubtitles é a mesma base do addon atual: só se conta, não se descarrega


def _enc_name(n):
    return urllib.parse.quote(n, safe="_-.!~*'()")


def subsense(f):
    cfg = urllib.parse.quote(json.dumps({"languages": ["pt", "pt-BR"], "maxSubtitles": 100}, separators=(",", ":")), safe="")
    ex = "videoHash=%s&videoSize=%d&filename=%s" % (f["hash"], f["size"], _enc_name(f["ficheiro"]))
    st, body, _ = _get("%s/%s-%s/subtitles/movie/%s/%s.json" % (SUBSENSE, SUBSENSE_UID, cfg, f["imdb"], ex), {"Accept": "application/json"}, timeout=40)
    if st != 200:
        return [{"erro": "subsense: http %d" % st}]
    try:
        subs = json.loads(body.decode("utf-8", "replace")).get("subtitles") or []
    except Exception:
        return [{"erro": "subsense: JSON inválido"}]
    out, vistos = [], set()
    for x in subs:
        lg = str(x.get("lang") or "").lower()
        lab = str(x.get("label") or "").lower()
        if not (lg in ("por", "pob", "pt", "pt-br", "ptbr", "pb") or "portug" in lab or "brazil" in lab):
            continue
        origem = re.sub(r"[^a-z0-9]+", "", str(x.get("source") or "desconhecida").lower()) or "desconhecida"
        url = x.get("url")
        if not url or url in vistos:
            continue
        vistos.add(url)
        br = lg in ("pob", "pt-br", "ptbr", "pb") or "brazil" in lab or "pt-br" in lab
        out.append({"fonte": "subsense_" + origem, "id": re.sub(r"[^A-Za-z0-9]+", "_", url)[-60:], "lang": "pob" if br else "por", "lang_raw": lg,
                    "rel": str(x.get("releaseName") or x.get("fileName") or "")[:200], "url": url, "zip": False, "hi": "hi" in lab.split("·")[-1] if lab else False,
                    "so_contar": origem in _ORIGENS_JA_NO_BASE})
    return out


def vtt_para_srt(b):
    t = decodificar(b)
    if not t.lstrip("\ufeff").startswith("WEBVTT"):
        return b
    t = t.replace("\r\n", "\n")
    blocos = re.split(r"\n\n+", t)
    out, n = [], 0
    for bl in blocos:
        ls = bl.split("\n")
        for i, ln in enumerate(ls):
            if "-->" in ln:
                n += 1
                a, b2 = ln.split("-->", 1)
                fix = lambda s: (s.strip().split(" ")[0] if s.strip() else s) if True else s
                def tt(s):
                    s = s.strip().split(" ")[0].replace(".", ",")
                    return s if s.count(":") == 2 else "00:" + s
                out.append("%d\n%s --> %s\n%s\n" % (n, tt(a), tt(b2), "\n".join(ls[i + 1:])))
                break
    return "\n".join(out).encode("utf-8")


# ---------------------------------------------------------------------------------------------- OpenSubtitles PRO (addon Stremio público; configuração sem segredos: portuguese + portuguese-br, source all, sem IA, autoAdjustment)
PRO_BASE = os.environ.get("PRO_BASE", "https://opensubtitlesv3-pro.dexter21767.com/eyJsYW5ncyI6WyJwb3J0dWd1ZXNlIiwicG9ydHVndWVzZS1iciJdLCJzb3VyY2UiOiJhbGwiLCJhaVRyYW5zbGF0ZWQiOmZhbHNlLCJhdXRvQWRqdXN0bWVudCI6dHJ1ZX0=")


def addon_stremio(base, fonte, f, timeout=40):
    """qualquer addon Stremio de legendas pelo protocolo /subtitles/{type}/{id}/{extra}.json (extra = videoHash, videoSize, filename), como a app"""
    ex = "videoHash=%s&videoSize=%d&filename=%s" % (f["hash"], f["size"], _enc_name(f["ficheiro"]))
    t0 = time.time()
    st, body, _ = _get("%s/subtitles/movie/%s/%s.json" % (base, f["imdb"], ex), {"Accept": "application/json"}, timeout=timeout)
    LISTA_MS[fonte] = int((time.time() - t0 - PAUSA) * 1000)
    if st != 200:
        return [{"erro": "%s: http %d" % (fonte, st)}]
    try:
        subs = json.loads(body.decode("utf-8", "replace")).get("subtitles") or []
    except Exception:
        return [{"erro": "%s: JSON inválido" % fonte}]
    out, vistos = [], set()
    for x in subs:
        lg = str(x.get("lang") or "").lower()
        if lg not in ("por", "pob", "pt", "pt-br", "ptbr", "pb", "pt-pt"):
            continue
        url = x.get("url")
        if not url or url in vistos:
            continue
        vistos.add(url)
        br = lg in ("pob", "pt-br", "ptbr", "pb")
        out.append({"fonte": fonte, "id": re.sub(r"[^A-Za-z0-9]+", "_", url)[-60:], "lang": "pob" if br else "por", "lang_raw": lg, "rel": str(x.get("releaseName") or x.get("fileName") or x.get("id") or "")[:200],
                    "url": url, "zip": False, "hi": False, "m": str(x.get("m", "")), "sid": str(x.get("id", ""))})
        if fonte == "tugasubs" and "translat" in str(x.get("id", "")).lower():
            out[-1]["fonte"] = "tugasubs_traducao"     # tradução automática a pedido (não é uma legenda de pessoa): conta à parte
    return out


def os_pro(f):
    return addon_stremio(PRO_BASE, "os_pro", f)


# ---------------------------------------------------------------------------------------------- TugaSubs (addon Stremio público, PT-PT; sem configuração)
TUGA_BASE = os.environ.get("TUGA_BASE", "https://tugasubs.pt-pt.workers.dev")


def tugasubs(f):
    itens = addon_stremio(TUGA_BASE, "tugasubs", f)
    for i in itens:
        if "erro" not in i and i["lang"] == "por":
            i["lang_raw"] = i.get("lang_raw", "por")   # é um addon só PT-PT: a etiqueta 'por' fica
    return itens


LISTA_MS = {}

# ---------------------------------------------------------------------------------------------- LegendasDivx.pt (addon Stremio; a página do catálogo diz que exige conta/chave de membro: mede-se SEM chave para o provar)
LDX_BASE = os.environ.get("LDX_BASE", "https://e1d6cc1ff4a7-legendasdivx-stremio.baby-beamup.club")


def legendasdivx(f):
    return addon_stremio(LDX_BASE, "legendasdivx", f)


FONTES = {"podnapisi": podnapisi, "yify": yify, "subsense": subsense, "os_pro": os_pro, "tugasubs": tugasubs, "legendasdivx": legendasdivx}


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
        b = _zip_first_sub(body)
    else:
        b = vtt_para_srt(body)
    if b is not None and len(b) < MIN_SUB_BYTES:
        item["curto"] = len(b)       # p.ex. o aviso "a traduzir..." do TugaSubs: não é uma legenda
        return None
    return b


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


def baixar_extras(f, cache, primeiro_idx=1000, fontes=None, ja_urls=()):
    """Descarrega as legendas PT das fontes extra para cache/subs/<idx>.bin. -> (linhas do subs.tsv, metadados por idx, resumo por fonte)"""
    fontes = fontes or [x for x in os.environ.get("FONTES", "podnapisi,yify").split(",") if x]
    rows, meta, resumo = [], {}, {}
    idx = primeiro_idx
    pend = []

    def guardar(it, fn_, b):
        nonlocal idx
        p = os.path.join(cache, "subs", "%d.bin" % idx)
        open(p, "wb").write(b)
        v, npt, nbr = variante_texto(b)
        url = "fonte://%s/%s" % (fn_, it["id"])
        relx = (it.get("rel") or "").replace("\t", " ").replace("\n", " ")
        rows.append("%d\tpt\t%s\t\t0\t%s\tsubs/%d.bin\t%s" % (idx, it["lang"], url, idx, relx))
        meta[str(idx)] = {"fonte": fn_, "variante_etiqueta": "pt" if it["lang"] == "por" else "br", "variante_texto": v, "n_pt": npt, "n_br": nbr, "bytes": len(b)}
        idx += 1
        resumo[fn_]["baixadas"] += 1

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
        n_ok, por_f, n_por_f = 0, {}, {}
        for it in itens:
            fn_ = it.get("fonte", nome)
            r_ = resumo.setdefault(fn_, {"candidatas": 0, "pt_etiqueta_pt": 0, "pt_etiqueta_br": 0, "baixadas": 0, "erros": [], "s": 0, "langs_raw": {}})
            r_["candidatas"] += 1
            r_["pt_etiqueta_pt" if it["lang"] == "por" else "pt_etiqueta_br"] += 1
            r_["langs_raw"][it.get("lang_raw", it["lang"])] = r_["langs_raw"].get(it.get("lang_raw", it["lang"]), 0) + 1
            if it.get("url") in ja_urls:
                r_["dup_url_addon_base"] = r_.get("dup_url_addon_base", 0) + 1
                continue
            if it.get("so_contar") or por_f.get(fn_, 0) >= MAX_POR_FONTE:
                continue
            b = descarregar(it)
            if not b:
                if it.get("curto") is not None:
                    r_["curtas"] = r_.get("curtas", 0) + 1
                    pend.append((it, fn_))
                continue
            por_f[fn_] = por_f.get(fn_, 0) + 1
            guardar(it, fn_, b)
        for fn_, r_ in resumo.items():
            if "erros" in r_:
                r_["erros"] = r_["erros"] or erros
        if not itens and erros:
            resumo.setdefault(nome, {"candidatas": 0, "pt_etiqueta_pt": 0, "pt_etiqueta_br": 0, "baixadas": 0, "erros": erros, "s": 0, "langs_raw": {}})
        resumo.setdefault(nome + "__tempo", {})["s"] = round(time.time() - t0, 1)
        if nome in LISTA_MS:
            resumo[nome + "__tempo"]["lista_ms"] = LISTA_MS[nome]
    # as que vieram como aviso (ex.: "a traduzir"): uma nova tentativa passado um tempo, para ver se a tradução ficou pronta
    if pend:
        time.sleep(float(os.environ.get("FONTES_RETRY_S", "30")))
        for it, fn_ in pend[:4]:
            it.pop("curto", None)
            b = descarregar(it)
            if b:
                guardar(it, fn_, b)
                resumo[fn_]["prontas_na_2a"] = resumo[fn_].get("prontas_na_2a", 0) + 1
    return rows, meta, resumo
