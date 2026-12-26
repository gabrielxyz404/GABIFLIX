"""Servidores simulados para os testes da UI própria: frameplay-contas, Cinemeta, addon de fontes e imagens. Os mesmos dados servem a app atual e a nova."""
import json, hashlib, io, re
from PIL import Image

USER = {"_id": "u1", "email": "tester@example.com", "fbId": None, "avatar": None, "gdpr_consent": {"tos": True, "privacy": True, "marketing": False, "from": "web"},
        "premium_expire": None, "trakt": None, "lastModified": "2026-11-01T00:00:00.000Z", "dateRegistered": "2026-10-01T00:00:00.000Z", "anonymousUser": False}
CORS = {"access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "GET,POST,OPTIONS"}
STREAM_BASE = "https://mock-streams.test"
CINEMETA = "https://v3-cinemeta.strem.io"

FAKE_ADDONS = {}   # host -> manifest; endereços inventados (sem chaves reais) para os testes de instalação
def fake_addon(n, name, types=("movie", "series"), configurable=False, logo=None, desc=None, catalogs=None, resources=None, required=False, official=False):
    host = f"https://fake-addon-{n}.test"
    mf = _manifest(f"fake.addon.{n}", name, ["stream"], list(types), ["tt"]); mf["description"] = desc or ("Descrição do addon " + name)
    if resources: mf["resources"] = resources
    if configurable: mf["behaviorHints"] = {"configurable": True, **({"configurationRequired": True} if required else {})}
    if logo: mf["logo"] = logo
    if catalogs: mf["catalogs"] = catalogs
    FAKE_ADDONS[host] = mf
    return {"transportUrl": host + "/manifest.json", "transportName": "http", "flags": ({"official": True} if official else {}), "manifest": mf}

def _manifest(id_, name, resources, types, prefixes=None):
    m = {"id": id_, "version": "1.0.0", "name": name, "description": name, "resources": resources, "types": types, "catalogs": [], "behaviorHints": {}}
    if prefixes: m["idPrefixes"] = prefixes
    return m

SEARCH_CATALOGS = [{"type": "movie", "id": "top", "name": "Popular", "extra": [{"name": "search", "isRequired": False}, {"name": "skip", "isRequired": False}]},
                   {"type": "series", "id": "top", "name": "Popular", "extra": [{"name": "search", "isRequired": False}, {"name": "skip", "isRequired": False}]}]

ADDONS = [
    {"transportUrl": CINEMETA + "/manifest.json", "transportName": "http", "flags": {"official": True, "protected": True},
     "manifest": _manifest("com.linvo.cinemeta", "Cinemeta", ["catalog", {"name": "meta", "types": ["movie", "series"], "idPrefixes": ["tt"]}], ["movie", "series"], ["tt"])},
    {"transportUrl": STREAM_BASE + "/manifest.json", "transportName": "http", "flags": {},
     "manifest": _manifest("test.streams", "Torrentio", ["stream"], ["movie", "series"], ["tt"])},
    {"transportUrl": "https://mock-streams2.test/manifest.json", "transportName": "http", "flags": {},
     "manifest": _manifest("test.streams2", "TorrentsDB", ["stream"], ["movie", "series"], ["tt"])},
]

GENRES = ["Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy", "History", "Horror"]
def _cat(type_, id_, name, genre_opts=None, required=False, search=False):
    ex = []
    if genre_opts: ex.append({"name": "genre", "options": genre_opts, "isRequired": required})
    if search: ex.append({"name": "search", "isRequired": False})
    ex.append({"name": "skip", "isRequired": False})
    return {"type": type_, "id": id_, "name": name, "extra": ex}
DISCOVER_CATALOGS = [_cat("movie", "top", "Popular", GENRES, search=True), _cat("series", "top", "Popular", GENRES, search=True),
                     _cat("movie", "year", "Por ano", ["2024", "2023", "2022", "2021"], required=True), _cat("series", "year", "Por ano", ["2024", "2023", "2022", "2021"], required=True),
                     _cat("movie", "imdbRating", "Melhor classificados", GENRES), _cat("series", "imdbRating", "Melhor classificados", GENRES)]
ADDONS[0]["manifest"]["catalogs"] = DISCOVER_CATALOGS

def _m(id_, name, type_, year):
    return {"id": id_, "imdb_id": id_, "type": type_, "name": name, "poster": f"https://images.metahub.space/poster/medium/{id_}/img", "posterShape": "poster", "releaseInfo": year, "year": year}
def search_metas(type_, q):
    """resultados simulados da pesquisa do Cinemeta (a mesma resposta para a app atual e para a nova)"""
    q = q.lower()
    if "zzz" in q: return []
    if type_ == "movie":
        return [_m("tt0816692", "Interstellar", "movie", "2014"), _m("tt0000101", "Internal Affairs", "movie", "1990"), _m("tt0000102", "Intern", "movie", "2015"), _m("tt0000103", "Interview", "movie", "1994"), _m("tt0000104", "Intersection", "movie", "1994")]
    return [_m("tt0944947", "Série de Teste", "series", "2024"), _m("tt0000201", "Internet Detectives", "series", "2019"), _m("tt0000202", "Interns", "series", "2016")]

def catalog_metas(type_, cat, genre, skip, total=250):
    """páginas simuladas dos catálogos do Cinemeta (50 por página, ate 'total'); titulos, ids e ligacoes determinísticos"""
    import urllib.parse as up
    out = []; base = up.quote(CINEMETA + "/manifest.json", safe="")
    for i in range(skip, min(skip + 100, total)):
        n = i + (1 if type_ == "movie" else 5001) + (len(genre or "") * 100 if genre else 0)
        id_ = "tt%07d" % n; g = genre or ["Drama", "Action", "Comedy"][i % 3]; rating = "%.1f" % (9.0 - (i % 30) / 10)
        links = [{"name": rating, "category": "imdb", "url": "https://imdb.com/title/" + id_},
                 {"name": "Filme" if type_ == "movie" else "Série", "category": "share", "url": "https://www.strem.io/s/" + type_ + "/" + id_},
                 {"name": g, "category": "Genres", "url": f"stremio:///discover/{base}/{type_}/top?genre={g}"},
                 {"name": "Realizador %d" % (i % 4 + 1), "category": "Directors", "url": "stremio:///search?search=Realizador%20" + str(i % 4 + 1)},
                 {"name": "Ator %d" % (i % 5 + 1), "category": "Cast", "url": "stremio:///search?search=Ator%20" + str(i % 5 + 1)}]
        out.append({"id": id_, "imdb_id": id_, "type": type_, "name": ("Filme" if type_ == "movie" else "Série") + " " + (genre or cat) + " " + str(i + 1), "poster": "https://images.metahub.space/poster/medium/%s/img" % id_,
                    "posterShape": "poster", "releaseInfo": str(2024 - (i % 8)), "imdbRating": rating, "genres": [g], "genre": [g], "description": "Sinopse simulada " + str(i + 1) + " do catálogo.", "links": links,
                    "runtime": "%d min" % (90 + i % 40), "director": ["Realizador %d" % (i % 4 + 1)], "cast": ["Ator %d" % (i % 5 + 1)]})
    return out

def _eps():
    out = []
    for s in (1, 2):
        for e in (1, 2, 3):
            out.append({"id": f"tt0944947:{s}:{e}", "season": s, "episode": e, "number": e, "title": f"Episódio {s}x{e} título",
                        "released": f"2024-0{s}-0{e}T00:00:00.000Z", "thumbnail": f"https://images.metahub.space/thumb/{s}{e}.jpg", "overview": "Resumo do episódio."})
    return out

def meta(type_, id_):
    if id_ == "tt0816692":
        m = {"id": id_, "imdb_id": id_, "type": "movie", "name": "Interstellar", "poster": "https://images.metahub.space/poster/medium/tt0816692/img", "background": "https://images.metahub.space/background/medium/tt0816692/img",
             "description": "A team of explorers travel through a wormhole in space.", "releaseInfo": "2014", "runtime": "169 min", "genres": ["Adventure", "Drama", "Sci-Fi"],
             "cast": ["Matthew McConaughey", "Anne Hathaway", "Jessica Chastain"], "director": ["Christopher Nolan"], "imdbRating": "8.7", "year": "2014"}
    else:
        m = {"id": "tt0944947", "imdb_id": "tt0944947", "type": "series", "name": "Série de Teste", "poster": "https://images.metahub.space/poster/medium/tt0944947/img", "background": "https://images.metahub.space/background/medium/tt0944947/img",
             "description": "Uma série de teste com duas temporadas.", "releaseInfo": "2024–", "genres": ["Drama", "Fantasy"], "cast": ["Ator Um", "Atriz Dois"], "director": ["Realizador Um"], "imdbRating": "9.1", "videos": _eps()}
    m.setdefault("videos", []); m["released"] = "2014-11-05T00:00:00.000Z" if id_ == "tt0816692" else "2024-01-01T00:00:00.000Z"; m["genre"] = m["genres"]
    m["behaviorHints"] = {"defaultVideoId": id_ if m["type"] == "movie" else None, "hasScheduledVideos": m["type"] == "series"}; m["trailers"] = []; m["trailerStreams"] = []; m["country"] = "USA"
    m["links"] = [{"name": m["imdbRating"], "category": "imdb", "url": "https://imdb.com/title/" + id_}] + [{"name": g, "category": "Genres", "url": "https://example.com/x"} for g in m["genres"]] + \
                 [{"name": c, "category": "Cast", "url": "https://example.com/x"} for c in m["cast"]] + [{"name": d, "category": "Directors", "url": "https://example.com/x"} for d in m["director"]]
    return m

def streams(base, id_):
    if base == STREAM_BASE:
        return [
            {"name": "Torrentio\n[RD+] 1080p", "title": "Interstellar.2014.1080p.BluRay.x264 DUAL 🇧🇷\n💾 12 GB", "url": "https://cdn.test/a-1080.mkv", "behaviorHints": {"filename": "a-1080.mkv", "videoSize": 12000000000}},
            {"name": "Torrentio\n[RD+] 4K HDR", "title": "Interstellar.2014.2160p.UHD.HDR.REMUX 🇬🇧\n💾 50 GB", "url": "https://cdn.test/b-4k.mkv", "behaviorHints": {"filename": "b-4k.mkv", "videoSize": 50000000000}},
            {"name": "Torrentio\n720p", "title": "Interstellar.2014.720p\n👤 80", "infoHash": "abcdef0123456789abcdef0123456789abcdef01"},
            {"name": "Torrentio\n[RD download] 1080p", "title": "Interstellar.2014.1080p.WEB\n💾 3 GB", "url": "https://cdn.test/c-1080.mkv"},
        ]
    return [{"name": "TorrentsDB\n[TB+] 1080p", "title": "Interstellar 1080p PT-BR\n💾 8 GB", "url": "https://cdn.test/d-1080.mkv"}]

def lib_item(id_, name, type_, day, off=3600000, dur=10140000, vid=None):
    t = f"2026-11-{30 - day:02d}T10:00:00.000Z"
    return {"_id": id_, "name": name, "type": type_, "poster": f"https://images.metahub.space/poster/small/{id_}/img", "posterShape": "poster", "removed": False, "temp": False, "_ctime": t, "_mtime": t,
            "state": {"lastWatched": t, "timeWatched": off, "timeOffset": off, "overallTimeWatched": off, "timesWatched": 0, "flaggedWatched": 0, "duration": dur, "video_id": vid or id_, "watched": None, "noNotif": False},
            "behaviorHints": {"defaultVideoId": id_ if type_ == "movie" else None, "featuredVideoId": None, "hasScheduledVideos": False}}

def library():
    return [lib_item("tt0816692", "Interstellar", "movie", 1), lib_item("tt0944947", "Série de Teste", "series", 3, vid="tt0944947:1:2", off=600000, dur=3000000)]

_img_cache = {}
def image_bytes(url):
    k = hashlib.md5(url.encode()).digest()
    if url in _img_cache: return _img_cache[url]
    w, h = (400, 600) if "poster" in url else (800, 450)
    c1 = (k[0] // 2 + 30, k[1] // 2 + 30, k[2] // 2 + 30); c2 = (k[3] // 3, k[4] // 3, k[5] // 3)
    im = Image.new("RGB", (w, h)); px = im.load()
    for y in range(h):
        for x in range(0, w):
            t = (x / w + y / h) / 2
            px[x, y] = tuple(int(c1[i] * (1 - t) + c2[i] * t) for i in range(3))
    b = io.BytesIO(); im.save(b, "JPEG", quality=70); _img_cache[url] = b.getvalue(); return _img_cache[url]

WIKI_PEOPLE = {"Matthew McConaughey", "Anne Hathaway", "Jessica Chastain", "Christopher Nolan", "Ator Dois"}
WIKI_DISAMB = {"Christopher Nolan"}
WIKI_FILM = {"Realizador Um"}

class State:
    def __init__(self): self.addons = json.loads(json.dumps(ADDONS)); self.addon_sets = []; self.catalog_fail = False; self.catalog_total = 250; self.puts = []; self.logins = 0; self.stream_hits = []; self.lib = library(); self.fail_login = False; self.search_fail = False; self.wiki_hits = []; self.wiki_fail = False; self.cat_hits = []; self.tmdb = {}; self.tmdb_hits = []; self.tmdb_fail = False

def sugestoes(nome=None):
    return [{"id": "tt08%05d" % i, "type": "movie" if i % 3 else "series", "name": (nome or ("Sugestão %d" % i, "Suggestion %d" % i))[0], "en": (nome or ("Sugestão %d" % i, "Suggestion %d" % i))[1], "poster": "https://images.metahub.space/poster/small/tt08%05d/img" % i,
             "cz": "https://images.metahub.space/poster/large/tt08%05d/img" % i, "background": "https://images.metahub.space/background/large/tt08%05d/img" % i, "wx": 70, "wy": 25, "ty": 10, "g": [[0, 13], [2, 12], [5], [9, 15]][i % 4], "n": 7.5, "d": [], "c": [], "releaseInfo": "2024"} for i in range(60)]
def install(ctx, st, site_host="localhost:8099", abertura=False, perfil="p1"):
    # a abertura animada (arranque a frio) cobre a página e apanhava os cliques: nas provas que não são dela, a janela já "abriu" (sessionStorage do próprio site)
    if not abertura: ctx.add_init_script("try{sessionStorage.setItem('fp.ab','1')}catch(e){}")
    # perfis: as provas que não são dos perfis já têm um perfil escolhido nesta janela (a prova dos perfis passa perfil=None e vê «Quem está a ver?»)
    if perfil: ctx.add_init_script("try{if(!sessionStorage.getItem('fp.perfil'))sessionStorage.setItem('fp.perfil','%s')}catch(e){}" % perfil)
    if not hasattr(st, "profiles"):
        st.profiles = [{"id": "p1", "name": "Teste", "avatar": "a1", "appLang": "auto", "audioLang": "", "subLang": "pt", "created": "2026-12-01T00:00:00.000Z"}]; st.libs = {}; st.profile_calls = []
    def lib_of(pid): return st.lib if pid == "p1" else st.libs.setdefault(pid, [])
    def api(route):
        req = route.request
        if req.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        name = req.url.split("/api/")[1].split("?")[0]
        body = {}
        try: body = json.loads(req.post_data or "{}")
        except Exception: pass
        res = {"success": True}
        if name == "login":
            st.logins += 1
            if st.fail_login or body.get("password") == "errada": return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"error": {"message": "Wrong passphrase", "code": 2}}))
            res = {"authKey": "fake-auth-key", "user": USER}
        elif name == "register":
            st.registers = getattr(st, "registers", 0) + 1
            if body.get("email") != "autorizado@exemplo.test": return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"error": {"message": "Registration is closed", "code": 3}}))
            res = {"authKey": "fake-auth-key", "user": USER}
        elif name == "getUser": res = USER
        # «em uso»: o que os outros aparelhos estão a ver (st.playing) e o que este regista (st.play_calls)
        elif name.startswith("playing"):
            st.play_calls = getattr(st, "play_calls", []); st.play_calls.append((name, body))
            if getattr(st, "play_down", False): return route.fulfill(status=500, headers=CORS, body="erro")
            res = {"playing": [u for u in getattr(st, "playing", []) if u.get("deviceId") != body.get("deviceId")]} if name == "playingList" else {"playId": "play-%d" % len(st.play_calls), "ttl": 180} if name == "playingStart" else {"ok": True}
        elif name == "addonCollectionGet": res = {"addons": st.addons, "lastModified": "2026-11-01T00:00:00.000Z"}
        elif name == "addonCollectionSet": st.addon_sets.append(body.get("addons")); st.addons = body.get("addons") or []
        elif name == "profilesGet": res = {"profiles": st.profiles, "max": 5}
        elif name == "profileCreate":
            st.profile_calls.append(name)
            if len(st.profiles) >= 5: return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"error": {"message": "Profile limit reached", "code": 10}}))
            pr = {"id": "p%d" % (len(st.profiles) + 1 + len(st.profile_calls)), "name": body["name"], "avatar": body["avatar"], "appLang": body.get("appLang", "auto"), "audioLang": body.get("audioLang", ""), "subLang": body.get("subLang", "pt"), "created": "2026-12-02T00:00:00.000Z"}
            st.profiles.append(pr); res = pr
        elif name == "profileUpdate":
            st.profile_calls.append(name); st.profile_bodies = getattr(st, "profile_bodies", []) + [body]
            if getattr(st, "profile_down", False): return route.fulfill(status=500, headers=CORS, body="erro")
            pr = [x for x in st.profiles if x["id"] == body.get("id")][0]
            pr.update({k: body[k] for k in ("name", "avatar", "appLang", "audioLang", "subLang") if k in body}); res = pr
        elif name == "profileDelete":
            st.profile_calls.append(name); st.profiles = [x for x in st.profiles if x["id"] != body.get("id")]; st.libs.pop(body.get("id"), None)
        elif name == "datastoreGet":
            if not body.get("profileId"): st.legacy_hits = getattr(st, "legacy_hits", 0) + 1
            ids = body.get("ids") or []
            res = [i for i in lib_of(body.get("profileId") or "p1") if not ids or i["_id"] in ids]
        elif name == "datastoreMeta": res = [[i["_id"], 1790000000000] for i in lib_of(body.get("profileId") or "p1")]
        elif name == "datastorePut":
            pid = body.get("profileId") or "p1"
            if not body.get("profileId"): st.legacy_hits = getattr(st, "legacy_hits", 0) + 1
            for ch in body.get("changes", []):
                st.puts.append(ch); cur = [i for i in lib_of(pid) if i["_id"] != ch["_id"]] + [ch]
                if pid == "p1": st.lib = cur
                else: st.libs[pid] = cur
        route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"result": res}))
    ctx.route("https://frameplay-contas.frameplay-casa.workers.dev/api/**", api)
    ctx.route("https://api.strem.io/api/**", api)   # só para a main (ponto de comparação das provas «igual à main»); a app nova não lhe toca

    def cine(route):
        u = route.request.url; path = u.replace(CINEMETA, "").split("?")[0]
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        h = {**CORS, "content-type": "application/json"}
        if path == "/manifest.json": return route.fulfill(status=200, headers=h, body=json.dumps(ADDONS[0]["manifest"]))
        m = re.match(r"/meta/(\w+)/([^/]+)\.json", path)
        if m: return route.fulfill(status=200, headers=h, body=json.dumps({"meta": meta(m.group(1), m.group(2))}))
        m = re.match(r"/catalog/(\w+)/(\w+)/(?:[^/]*&)?search=([^/&]*?)(?:&[^/]*)?\.json", path)
        if m:
            if st.search_fail: return route.fulfill(status=500, headers=CORS, body="erro")
            import urllib.parse as up
            return route.fulfill(status=200, headers=h, body=json.dumps({"metas": search_metas(m.group(1), up.unquote(m.group(3)))}))
        m = re.match(r"/catalog/(\w+)/(\w+)(?:/([^/]*))?\.json", path)
        if m:
            import urllib.parse as up
            ex = dict(x.split("=", 1) for x in up.unquote(m.group(3) or "").split("&") if "=" in x)
            if st.catalog_fail: return route.fulfill(status=500, headers=CORS, body="erro")
            st.cat_hits.append(path)
            return route.fulfill(status=200, headers=h, body=json.dumps({"metas": catalog_metas(m.group(1), m.group(2), ex.get("genre"), int(ex.get("skip", 0)), st.catalog_total)}))
        route.fulfill(status=200, headers=h, body=json.dumps({"metas": []}))
    ctx.route(CINEMETA + "/**", cine)

    def tmdb(route):
        """addon público TMDB (tmdb.elfhosted.com) de mentira: o que está em st.tmdb["<língua>:<tipo>"] responde à pesquisa; sem nada, lista vazia (as provas nunca tocam na rede real)"""
        import urllib.parse as up
        u = route.request.url; h = {**CORS, "content-type": "application/json"}
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        st.tmdb_hits.append(u)
        if st.tmdb_fail: return route.fulfill(status=500, headers=CORS, body="erro")
        path = up.unquote(u.split("tmdb.elfhosted.com", 1)[1]); lg = (re.match(r'/\{"language":"([^"]+)"\}', path) or [None, "en-US"])[1]
        if path.endswith("/manifest.json"):
            return route.fulfill(status=200, headers=h, body=json.dumps({"id": "tmdb.mock", "name": "TMDB", "resources": ["catalog", "meta"], "types": ["movie", "series"],
                "catalogs": [{"type": t, "id": "tmdb.top", "name": "Popular", "extra": [{"name": "skip"}]} for t in ("movie", "series")] + [{"type": t, "id": "tmdb.search", "name": "Pesquisa", "extra": [{"name": "search", "isRequired": True}]} for t in ("movie", "series")]}))
        m = re.search(r"/catalog/(\w+)/tmdb\.search/search=(.*)\.json", path)
        if m: return route.fulfill(status=200, headers=h, body=json.dumps({"metas": st.tmdb.get(lg + ":" + m.group(1), [])}))
        m = re.search(r"/meta/(\w+)/(tmdb:\d+)\.json", path)
        if m: return route.fulfill(status=200, headers=h, body=json.dumps({"meta": st.tmdb.get("meta:" + m.group(2), {})}))
        route.fulfill(status=200, headers=h, body=json.dumps({"meta": {}, "metas": []}))
    ctx.route("https://tmdb.elfhosted.com/**", tmdb)
    # as sugestões da Início: uma lista de mentira, igual todos os dias (a verdadeira, data/sugestoes.json, muda com os catálogos)
    ctx.route(re.compile(r".*/data/sugestoes\.json.*"), lambda r: r.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"t": sugestoes()})))

    def strm(route):
        u = route.request.url; h = {**CORS, "content-type": "application/json"}
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        base = "https://" + u.split("/")[2]
        if u.endswith("/manifest.json"):
            return route.fulfill(status=200, headers=h, body=json.dumps(ADDONS[1]["manifest"] if "streams.test" in base and "streams2" not in base else ADDONS[2]["manifest"]))
        m = re.match(r".*/stream/(\w+)/([^/]+)\.json", u)
        st.stream_hits.append(u)
        route.fulfill(status=200, headers=h, body=json.dumps({"streams": streams(base, m.group(2) if m else "")}))
    def fk(route):
        u = route.request.url; h = {**CORS, "content-type": "application/json"}
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        host = "https://" + u.split("/")[2]
        if host in FAKE_ADDONS and u.split("?")[0].endswith("/manifest.json"): return route.fulfill(status=200, headers=h, body=json.dumps(FAKE_ADDONS[host]))
        if "/addon_catalog/" in u.split("?")[0]:
            if "fake-addon-ruimcat" in host: return route.fulfill(status=500, headers=CORS, body="erro")
            return route.fulfill(status=200, headers=h, body=json.dumps({"addons": [{"transportUrl": k + "/manifest.json", "transportName": "http", "manifest": v} for k, v in sorted(FAKE_ADDONS.items()) if "-cat" not in k][:6]}))
        if "fake-addon-ruim" in host: return route.fulfill(status=200, headers=h, body="isto nao e json")
        route.fulfill(status=404, headers=CORS, body="nao existe")
    ctx.route(re.compile(r"^https://fake-addon-[^/]*\.test/.*"), fk)
    ctx.route("https://mock-streams.test/**", strm)
    ctx.route("https://mock-streams2.test/**", strm)

    def img(route):
        route.fulfill(status=200, headers={"content-type": "image/jpeg", "access-control-allow-origin": "*"}, body=image_bytes(route.request.url))
    for host in ("images.metahub.space", "images.justwatch.com", "live.metahub.space"):
        ctx.route(f"https://{host}/**", img)
    # Wikipédia (fotos do elenco): respostas simuladas e deterministas; os nomes do Interstellar têm foto, "Christopher Nolan" começa numa página de desambiguação (testa a 2.ª tentativa) e "Ator Um" não existe
    def wiki(route):
        import urllib.parse as up
        u = route.request.url
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        st.wiki_hits.append(u)
        if st.wiki_fail: return route.fulfill(status=500, headers=CORS, body="erro")
        q = up.parse_qs(up.urlparse(u).query); titles = (q.get("titles") or [""])[0].split("|")
        pages = {}
        for i, t in enumerate(titles):
            nm = re.sub(r" \((actor|actress|director|filmmaker)\)$", "", t)
            slug = re.sub(r"\W+", "_", nm)
            pid = str(1000 + i)
            person = {"pageid": 1000 + i, "title": t, "description": "American actor (born 1970)", "thumbnail": {"source": "https://thumb.wikimedia.org/mock/%s.jpg" % slug, "width": 185, "height": 230}}
            if nm in WIKI_DISAMB:
                pages[pid] = person if t != nm else {"pageid": 1000 + i, "title": t, "description": "Topics referred to by the same term", "pageprops": {"disambiguation": ""}}
            elif nm in WIKI_PEOPLE and t == nm: pages[pid] = person
            elif nm in WIKI_FILM and t == nm: pages[pid] = {"pageid": 1000 + i, "title": t, "description": "2014 film directed by Someone"}
            else: pages["-%d" % (i + 1)] = {"title": t, "missing": ""}
        route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"batchcomplete": "", "query": {"pages": pages}}))
    ctx.route(re.compile(r"^https://en\.wikipedia\.org/w/api\.php.*"), wiki)
    def wimg(route):
        route.fulfill(status=200, headers={"content-type": "image/jpeg", "access-control-allow-origin": "*"}, body=image_bytes("https://x/poster/" + route.request.url))
    ctx.route(re.compile(r"^https://thumb\.wikimedia\.org/.*"), wimg)
    # o resto da internet: nada (o teste não depende dela)
    def other(route):
        u = route.request.url
        if u.startswith(("http://localhost", "http://127.0.0.1", "data:", "blob:")): return route.continue_()
        route.fulfill(status=204, headers=CORS, body="")
    ctx.route(re.compile(r"^https://(?!api\.strem\.io|tmdb\.elfhosted\.com|frameplay-contas\.frameplay-casa\.workers\.dev|en\.wikipedia\.org|thumb\.wikimedia\.org|v3-cinemeta\.strem\.io|mock-streams2?\.test|fake-addon-[^/]*\.test|images\.(metahub\.space|justwatch\.com)|live\.metahub\.space).*"), other)
