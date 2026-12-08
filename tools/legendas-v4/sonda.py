#!/usr/bin/env python3
"""M3 - sonda do addon público de legendas (só no CI; sem chaves, sem addons do utilizador).
Faz os mesmos pedidos que a app (SubtitleSync.search/extras): /subtitles/<tipo>/<id>[/videoHash=..&videoSize=..&filename=..].json
Grava respostas brutas (url dos itens anonimizado) em OUT/fixtures e um resumo em OUT/resumo.txt.
Hashes reais: primeiros e últimos 64 KiB de ficheiros públicos (Blender, archive.org) por pedidos Range. Não grava nenhum URL de ficheiro."""
import json, os, re, struct, sys, time, urllib.parse, urllib.request, urllib.error, collections

BASE = "https://opensubtitles-v3.strem.io"
OUT = sys.argv[1] if len(sys.argv) > 1 else "sonda-out"
UA = {"User-Agent": "FramePlaySonda/1.0"}
CH = 65536
os.makedirs(OUT + "/fixtures", exist_ok=True)
LOG = open(OUT + "/resumo.txt", "w", encoding="utf-8")


def say(*a):
    s = " ".join(str(x) for x in a)
    print(s, flush=True)
    LOG.write(s + "\n")
    LOG.flush()


def get(url, headers=None, tries=3, timeout=40):
    h = dict(UA)
    h.update(headers or {})
    last = None
    for i in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=timeout) as r:
                return r.status, dict(r.headers), r.read()
        except urllib.error.HTTPError as e:
            if e.code in (404, 400):
                return e.code, dict(e.headers), b""
            last = e
        except Exception as e:
            last = e
        time.sleep(1.5 * (i + 1))
    return 0, {}, str(last).encode()


def rng(url, a, b):
    st, hd, body = get(url, {"Range": "bytes=%d-%d" % (a, b)})
    return st, hd, body


def moviehash_remote(url):
    """-> (hash, size) ou None"""
    st, hd, a = rng(url, 0, CH - 1)
    if st not in (200, 206) or len(a) < CH:
        return None
    cr = hd.get("Content-Range") or hd.get("content-range") or ""
    m = re.search(r"/(\d+)$", cr)
    if not m:
        return None
    size = int(m.group(1))
    st, hd, b = rng(url, size - CH, size - 1)
    if st not in (200, 206) or len(b) != CH:
        return None
    h = size
    for blk in (a, b):
        for (v,) in struct.iter_unpack("<Q", blk):
            h = (h + v) & 0xFFFFFFFFFFFFFFFF
    return "%016x" % h, size


def anon_url(u):
    try:
        p = urllib.parse.urlparse(u)
        return "%s://%s%s" % (p.scheme, p.netloc, re.sub(r"\d+", "N", p.path))
    except Exception:
        return "?"


def sanitize(obj):
    for it in (obj.get("subtitles") or []) if isinstance(obj, dict) else []:
        if isinstance(it, dict) and isinstance(it.get("url"), str):
            it["url"] = anon_url(it["url"])
    return obj


def ask(kind, imdb, extras, tag):
    path = "/subtitles/%s/%s" % (kind, urllib.parse.quote(imdb, safe=":"))
    if extras:
        path += "/" + extras
    path += ".json"
    st, hd, body = get(BASE + path)
    rec = {"status": st, "tipo": kind, "id": imdb, "extras_forma": re.sub(r"=[^&]*", "=…", extras) if extras else "", "tag": tag}
    try:
        js = json.loads(body.decode("utf-8", "replace"))
    except Exception:
        js = None
    rec["json"] = sanitize(js) if js is not None else None
    if js is None:
        rec["corpo_inicio"] = body[:200].decode("utf-8", "replace")
    name = "%s_%s_%s.json" % (kind, imdb.replace(":", "-"), tag)
    json.dump(rec, open(OUT + "/fixtures/" + name, "w", encoding="utf-8"), ensure_ascii=False, indent=1, sort_keys=True)
    time.sleep(0.4)
    return rec


def items(rec):
    js = rec.get("json")
    return (js.get("subtitles") or []) if isinstance(js, dict) else []


def hist(its, k):
    c = collections.Counter(repr(i.get(k, "<ausente>")) for i in its)
    return dict(c.most_common(12))


# ---- ficheiros públicos com hash real
FILES = []  # (rótulo, imdb, tipo, url)
BLENDER = [
    ("sintel_720p_mkv", "tt1727587", "https://download.blender.org/durian/movies/Sintel.2010.720p.mkv"),
    ("sintel_1080p_mkv", "tt1727587", "https://download.blender.org/durian/movies/Sintel.2010.1080p.mkv"),
    ("tos_720p_mov", "tt2285752", "https://download.blender.org/demo/movies/ToS/tears_of_steel_720p.mov"),
    ("tos_1080p_mov", "tt2285752", "https://download.blender.org/demo/movies/ToS/tears_of_steel_1080p.mov"),
    ("bbb_720p_mov", "tt1254207", "https://download.blender.org/peach/bigbuckbunny_movies/big_buck_bunny_720p_h264.mov"),
    ("bbb_1080p_mov", "tt1254207", "https://download.blender.org/peach/bigbuckbunny_movies/big_buck_bunny_1080p_h264.mov"),
    ("ed_1080p_mov", "tt0807758", "https://download.blender.org/demo/movies/ED/elephants_dream_1080p24.mov"),
]
for lab, imdb, u in BLENDER:
    FILES.append((lab, imdb, u))
IA = {"tt0063350": "night_of_the_living_dead", "tt0056923": "Charade1963", "tt0052077": "Plan9FromOuterSpace", "tt0038650": "ItsAWonderfulLife",
      "tt0032599": "HisGirlFriday", "tt0060666": "Manos", "tt0058700": "TheLastManOnEarth"}
try:
    films = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "../audio-integra/corpus/films.json")))
except Exception:
    films = []
for f in films:
    if f["imdb"] in ("tt1727587", "tt2285752"):
        continue
    for ident in (f.get("ia") or [])[:2]:
        st, hd, body = get("https://archive.org/metadata/" + urllib.parse.quote(ident))
        if st != 200:
            continue
        try:
            fl = json.loads(body.decode("utf-8", "replace")).get("files", [])
        except Exception:
            continue
        cand = [x for x in fl if re.search(r"\.(mp4|mkv|avi|ogv|mpeg|mpg|mov)$", x.get("name", ""), re.I) and int(x.get("size", 0) or 0) > 30_000_000]
        cand.sort(key=lambda x: (x.get("source") != "original", -int(x.get("size", 0))))
        for x in cand[:3]:
            FILES.append(("ia_%s_%d" % (f["slug"], len([1 for y in FILES if y[1] == f["imdb"]])), f["imdb"],
                          "https://archive.org/download/%s/%s" % (urllib.parse.quote(ident), urllib.parse.quote(x["name"]))))
    if len(FILES) > 70:
        break

real = []  # (rótulo, imdb, hash, size, nome)
for lab, imdb, u in FILES:
    h = moviehash_remote(u)
    if h:
        nm = urllib.parse.unquote(u.rsplit("/", 1)[-1])
        real.append((lab, imdb, h[0], h[1], nm))
        say("hash real", lab, imdb, h[0], h[1])
    else:
        say("sem hash", lab, imdb)
# amostra pública do OSDb (breakdance.avi), documentada em trac.opensubtitles.org
SAMPLE = ("osdb_breakdance", None, "8e245d9679d31e12", 12909756, "breakdance.avi")

# ---- títulos populares (sem hash conhecido): forma da resposta com hash "falso" e sem hash
POP = [("movie", "tt0133093"), ("movie", "tt0109830"), ("movie", "tt0137523"), ("movie", "tt1375666"), ("movie", "tt0468569"),
       ("movie", "tt0110912"), ("movie", "tt0120737"), ("movie", "tt0114369"), ("movie", "tt0816692"), ("movie", "tt0068646"),
       ("movie", "tt7131622"), ("movie", "tt3606752"), ("series", "tt0903747:1:1"), ("series", "tt0944947:1:1"), ("series", "tt0386676:1:1"),
       ("series", "tt0108778:1:1"), ("series", "tt13406094:1:1")]
FAKE = ("0123456789abcdef", 1234567890)

# manifest
st, hd, body = get(BASE + "/manifest.json")
say("manifest", st, body[:400].decode("utf-8", "replace").replace("\n", " "))
json.dump(json.loads(body.decode()) if st == 200 else {"status": st}, open(OUT + "/fixtures/manifest.json", "w"), indent=1)

keys_union = collections.Counter()
allm = collections.Counter()
allg = collections.Counter()
alllang = collections.Counter()
summary = []


def run_title(kind, imdb, label, hashinfo):
    a = ask(kind, imdb, "", label + "_semhash")
    ia = items(a)
    row = {"id": imdb, "label": label, "sem_hash": {"status": a["status"], "n": len(ia), "m": hist(ia, "m"), "g": hist(ia, "g")}}
    if hashinfo:
        h, size, nm = hashinfo
        ex = "videoHash=%s&videoSize=%d&filename=%s" % (h, size, urllib.parse.quote(nm))
        b = ask(kind, imdb, ex, label + "_hash")
        ib = items(b)
        row["com_hash"] = {"status": b["status"], "n": len(ib), "m": hist(ib, "m"), "g": hist(ib, "g")}
        ex2 = "videoHash=%s&videoSize=%d" % (h, size)
        c = ask(kind, imdb, ex2, label + "_hash_sem_nome")
        ic = items(c)
        row["so_hash"] = {"status": c["status"], "n": len(ic), "m": hist(ic, "m")}
        if label.startswith("ia_") and "_0" not in label[-2:]:
            idd = []
        else:
            ex3 = "filename=%s" % urllib.parse.quote(nm)
            d = ask(kind, imdb, ex3, label + "_so_nome")
            idd = items(d)
            row["so_nome"] = {"status": d["status"], "n": len(idd), "m": hist(idd, "m")}
        hits = [{k: v for k, v in i.items() if k != "url"} for i in ib if i.get("m") != "i"]
        if hits:
            row["itens_nao_i"] = hits[:6]
            row["posicoes_nao_i"] = [n for n, i in enumerate(ib) if i.get("m") != "i"]
            row["langs_nao_i"] = [i.get("lang") for i in ib if i.get("m") != "i"]
            row["ids_so_na_simples"] = [i.get("id") for i in ia if i.get("id") not in {j.get("id") for j in ib}][:10]
        ida = {i.get("id"): i for i in ia}
        diff = [(i.get("id"), ida[i.get("id")].get("m") if i.get("id") in ida else "<novo>", i.get("m")) for i in ib if i.get("id") not in ida or ida[i.get("id")].get("m") != i.get("m")]
        row["mudou_com_hash"] = diff[:10]
        row["ordem_igual"] = [i.get("id") for i in ia] == [i.get("id") for i in ib]
        allits = ia + ib + ic + idd
    else:
        allits = ia
    for i in allits:
        keys_union.update(i.keys())
        allm[repr(i.get("m", "<ausente>"))] += 1
        allg[repr(i.get("g", "<ausente>"))] += 1
        alllang[i.get("lang", "<ausente>")] += 1
    summary.append(row)
    say(json.dumps(row, ensure_ascii=False))


for lab, imdb, h, size, nm in real:
    kind = "movie"
    run_title(kind, imdb, lab, (h, size, nm))
# hash da amostra OSDb aplicado a 2 títulos (o addon deve devolver o que o hash identificar, se resolver só pelo hash)
for kind, imdb in POP:
    run_title(kind, imdb, "pop_" + imdb.replace(":", "-"), FAKE + ("Filme.Qualquer.2020.1080p.WEB-DL.mkv",))
# amostra pública
run_title("movie", "tt0133093", "osdb_amostra_sobre_matrix", (SAMPLE[2], SAMPLE[3], SAMPLE[4]))

say("\n=== TOTAIS ===")
say("campos presentes (nº de itens):", dict(keys_union.most_common()))
say("valores de m:", dict(allm.most_common()))
say("valores de g:", dict(allg.most_common(15)))
say("idiomas:", dict(alllang.most_common(25)))
json.dump(summary, open(OUT + "/resumo.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)

# fixtures em base64 no registo (os artefactos não se descarregam a partir daqui)
import subprocess, base64
tgz = subprocess.run(["tar", "czf", "-", "-C", OUT, "fixtures", "resumo.json"], capture_output=True).stdout
b = base64.b64encode(tgz).decode()
print("=====FIXTURES-INICIO %d" % len(b))
for i in range(0, len(b), 400):
    print("FX " + b[i:i + 400])
print("=====FIXTURES-FIM")
