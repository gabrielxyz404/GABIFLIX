"""Bateria de pares português/inglês (sem rede): pesquisar pelo título em português OU em inglês dá o mesmo filme/série nos 3 primeiros resultados.
O TMDB e o Cinemeta são de mentira: o TMDB casa o termo com qualquer dos nomes (pt-PT, pt-BR, en) e mostra o nome na língua pedida; o Cinemeta só casa o nome inglês;
cada um traz «sósias» com o mesmo nome (como os dois «Beast» de 2022) À FRENTE do alvo no Cinemeta e no TMDB em português (a ordem real).
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 [SHOTS=pasta] python3 pesquisa_pares.py"""
import os, json, re, urllib.parse as up
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", "")
CORS = {"access-control-allow-origin": "*", "access-control-allow-headers": "*", "content-type": "application/json"}
# (código, tipo, [consultas], pt-PT, pt-BR, inglês, ano)
PARES = [
 ("tt13223398", "movie", ["a besta", "beast"], "A Besta", "A Fera", "Beast", "2022"),
 ("tt0068646", "movie", ["o padrinho", "o poderoso chefão", "the godfather"], "O Padrinho", "O Poderoso Chefão", "The Godfather", "1972"),
 ("tt0317248", "movie", ["cidade de deus", "city of god"], "Cidade de Deus", "Cidade de Deus", "City of God", "2002"),
 ("tt0816692", "movie", ["interestelar", "interstellar"], "Interstellar", "Interestelar", "Interstellar", "2014"),
 ("tt2096673", "movie", ["divertida mente", "inside out"], "Divertida-Mente", "Divertida Mente", "Inside Out", "2015"),
 ("tt0232500", "movie", ["velozes e furiosos", "velocidade furiosa", "the fast and the furious"], "Velocidade Furiosa", "Velozes e Furiosos", "The Fast and the Furious", "2001"),
 ("tt0137523", "movie", ["clube de combate", "clube da luta", "fight club"], "Clube de Combate", "Clube da Luta", "Fight Club", "1999"),
 ("tt0245429", "movie", ["a viagem de chihiro", "spirited away"], "A Viagem de Chihiro", "A Viagem de Chihiro", "Spirited Away", "2001"),
 ("tt0468569", "movie", ["o cavaleiro das trevas", "the dark knight"], "O Cavaleiro das Trevas", "Batman: O Cavaleiro das Trevas", "The Dark Knight", "2008"),
 ("tt0361748", "movie", ["sacanas sem lei", "bastardos inglórios", "inglourious basterds"], "Sacanas Sem Lei", "Bastardos Inglórios", "Inglourious Basterds", "2009"),
 ("tt0133093", "movie", ["matrix", "the matrix"], "Matrix", "Matrix", "The Matrix", "1999"),
 ("tt0944947", "series", ["a guerra dos tronos", "game of thrones"], "A Guerra dos Tronos", "Game of Thrones", "Game of Thrones", "2011"),
 ("tt2560140", "series", ["ataque dos titãs", "attack on titan"], "Ataque dos Titãs", "Ataque dos Titãs", "Attack on Titan", "2013"),
 ("tt2861424", "series", ["rick e morty", "rick and morty"], "Rick e Morty", "Rick e Morty", "Rick and Morty", "2013"),
 ("tt0386676", "series", ["o escritório", "the office"], "O Escritório", "The Office", "The Office", "2005"),
 ("tt0903747", "series", ["breaking bad", "a química do mal"], "Breaking Bad", "Breaking Bad: A Química do Mal", "Breaking Bad", "2008"),
]
def nk(s): return " ".join(re.sub(r"[^a-z0-9]+", " ", __import__("unicodedata").normalize("NFD", s).encode("ascii", "ignore").decode().lower()).split())
def poster(i): return f"https://images.metahub.space/poster/small/{i}/img"
def titles():
    """lista única, por «popularidade»: cada entrada = alvo + sósia (mesmos nomes, outro código e ano)"""
    out = []
    for n, (tt, ty, qs, pt, br, en, y) in enumerate(PARES):
        out.append(dict(tt=tt, tmdb=f"tmdb:{1000 + n}", ty=ty, pt=pt, br=br, en=en, y=y, alvo=True))
        out.append(dict(tt=f"tt99{n:05d}", tmdb=f"tmdb:{9000 + n}", ty=ty, pt=pt, br=br, en=en, y=str(int(y) + 1 if n % 2 else int(y) - 3), alvo=False))
    return out
T = titles()
def name(t, lg): return t["en"] if lg.startswith("en") else (t["br"] if lg == "pt-BR" else t["pt"])
def meta(t, lg, id_): return {"id": id_, "type": t["ty"], "name": name(t, lg), "releaseInfo": t["y"], "poster": poster(t["tt"])}
def tmdb_cat(lg, ty, q):
    nq = nk(q); hit = [t for t in T if t["ty"] == ty and any(nq in nk(x) for x in (t["pt"], t["br"], t["en"]))]
    # português: o sósia vem antes do alvo (ordem real); inglês: o alvo primeiro
    hit.sort(key=lambda t: (t["alvo"] if lg.startswith("pt") else not t["alvo"]))
    return [meta(t, lg, t["tmdb"]) for t in hit]
def cine_cat(ty, q):
    nq = nk(q); hit = [t for t in T if t["ty"] == ty and nq in nk(t["en"])]
    hit.sort(key=lambda t: t["alvo"])   # sósias à frente do alvo
    return [dict(meta(t, "en", t["tt"]), imdb_id=t["tt"]) for t in hit]
def install(ctx):
    def tm(route):
        u = up.unquote(route.request.url); path = u.split("tmdb.elfhosted.com", 1)[1]
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=CORS)
        lg = re.match(r'/\{"language":"([^"]+)"\}', path).group(1)
        if path.endswith("/manifest.json"): return route.fulfill(status=200, headers=CORS, body=json.dumps({"catalogs": [{"type": t, "id": "tmdb.search", "extra": [{"name": "search"}]} for t in ("movie", "series")]}))
        m = re.search(r"/catalog/(\w+)/tmdb\.search/search=(.*)\.json", path)
        if m: return route.fulfill(status=200, headers=CORS, body=json.dumps({"metas": tmdb_cat(lg, m.group(1), m.group(2))}))
        m = re.search(r"/meta/(\w+)/(tmdb:\d+)\.json", path)
        t = next((t for t in T if m and t["tmdb"] == m.group(2)), None)
        return route.fulfill(status=200, headers=CORS, body=json.dumps({"meta": {"id": m.group(2), "imdb_id": t["tt"], "name": t["en"]} if t else {}}))
    ctx.route("https://tmdb.elfhosted.com/**", tm)
    def cine(route):
        u = up.unquote(route.request.url); m = re.search(r"/catalog/(\w+)/top/search=([^&]*?)(&skip=\d+)?\.json", u)
        if not m: return route.fallback()
        return route.fulfill(status=200, headers=CORS, body=json.dumps({"metas": [] if m.group(3) else cine_cat(m.group(1), m.group(2))}))
    ctx.route(re.compile(r".*cinemeta.*/catalog/\w+/top/search=.*"), cine)
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def run(prof):
    b = getattr(run.p, ENGINE).launch(); ctx, st = new_ctx(b, prof); install(ctx)
    ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    for tt, ty, qs, pt, br, en, y in PARES:
        for q in qs:
            pg.goto(f"{BASE}/ui/index.html#/search?search={up.quote(q)}")
            try: pg.wait_for_selector(f'.fp-s-item[href$="/{tt}"]', timeout=9000)
            except Exception: pass
            pg.wait_for_timeout(600)
            h = pg.evaluate("[].map.call(document.querySelectorAll('.fp-s-item'),function(e){return e.getAttribute('href').split('/').pop()})")
            check(f"{prof}: «{q}» -> {en} ({tt}) entre os 3 primeiros", tt in h[:3], h[:5])
            if SHOTS and tt == "tt13223398": pg.screenshot(path=os.path.join(SHOTS, f"final-{prof}-{q.replace(' ', '-')}.png"))
    check(prof + ": 0 erros na consola", not errs, errs[:2]); ctx.close(); b.close()
with sync_playwright() as p:
    run.p = p
    for prof in ("phone", "mac"): run(prof)
bad = res.count(False); print("FALHAS:", bad); raise SystemExit(1 if bad else 0)
