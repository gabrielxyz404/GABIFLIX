"""Pesquisa e ficha com recuo (telemóvel e Mac): ficha que só existe no outro tipo, capa que falha (pequena -> média), lixo escondido, termo igual primeiro, capas falhadas no fim.
Tudo com mocks (sem rede). Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 catalogo_recuo.py"""
import os, json, re
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium")
CORS = {"access-control-allow-origin": "*", "access-control-allow-headers": "*"}
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def m(id_, name, ty, year, poster=True):
    d = {"id": id_, "imdb_id": id_, "type": ty, "name": name, "releaseInfo": year}
    if poster: d["poster"] = f"https://images.metahub.space/poster/small/{id_}/img"
    return d
SERIES = [m("tt9500009", "Pokémon Dead Poster", "series", "2001"), m("tt9500001", "Pokémon Especial", "series", "2020"), m("tt9500002", "Pokémon", "series", "1997"),
          m("tt9500003", "Blind Wave: Pokémon Reaction", "series", "2021"), m("tt9500004", "Pokémon Sem Nada", "series", ""), m("tt9500005", "Pokémon Trailer Oficial", "series", "2022")]
SERIES[4].pop("poster")
FICHA = {"tt9500001": ("movie", "Pokémon Especial")}   # só existe como filme
def run(prof):
    b = getattr(run.p, ENGINE).launch(); ctx, st = new_ctx(b, prof); ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
    hits = []
    def img(route):
        u = route.request.url; hits.append(u)
        if "tt9500009" in u or "/small/" in u and "tt9500001" in u: return route.fulfill(status=404, headers=CORS, body="")
        return route.fallback()
    ctx.route(re.compile(r"https://images\.metahub\.space/poster/.*"), img)
    def cine(route):
        u = route.request.url; path = u.split("cinemeta", 1)[-1] if False else re.sub(r"^https://[^/]+", "", u).split("?")[0]
        mm = re.match(r".*/meta/(\w+)/(tt9500\d+)\.json", path)
        if mm:
            ty, id_ = mm.group(1), mm.group(2)
            if id_ in FICHA and FICHA[id_][0] == ty:
                return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"meta": {**m(id_, FICHA[id_][1], ty, "2020"), "videos": [], "behaviorHints": {"defaultVideoId": id_}}}))
            if id_ == "tt9500010":   # série que o Cinemeta devolve pobre como filme (1 min, sem episódios) e completa como série
                if ty == "movie": return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"meta": {**m(id_, "Pokémon Série", "movie", "1997–2023"), "runtime": "1min", "description": "English plot", "videos": []}}))
                vids = [{"id": f"{id_}:{s_}:{e_}", "season": s_, "episode": e_, "title": f"Ep {s_}x{e_}", "released": "2000-01-01T00:00:00.000Z"} for s_ in (1, 2) for e_ in (1, 2)]
                return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"meta": {**m(id_, "Pokémon Série", "series", "1997–2023"), "description": "English plot", "videos": vids}}))
            return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body="{}")
        if "/catalog/series/" in path and "search=" in path: return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"metas": SERIES}))
        if "/catalog/movie/" in path and "search=" in path: return route.fulfill(status=200, headers={**CORS, "content-type": "application/json"}, body=json.dumps({"metas": []}))
        return route.fallback()
    ctx.route(re.compile(r".*/(meta/\w+/tt9500\d+|catalog/\w+/\w+/search=[^/]*)\.json.*"), cine)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/search?search=pokemon"); pg.wait_for_selector(".fp-s-item", timeout=25000); pg.wait_for_timeout(2500)
    # WebKit só pede capas lazy perto do ecrã: percorre a página até ao fim e volta
    for _ in range(12):
        pg.evaluate("window.scrollBy(0, Math.max(300, innerHeight * 0.8))"); pg.wait_for_timeout(250)
    pg.wait_for_timeout(2500); pg.evaluate("window.scrollTo(0, 0)"); pg.wait_for_timeout(500)
    names = pg.evaluate("[].map.call(document.querySelectorAll('.fp-s-item .fp-s-name'),function(e){return e.textContent})")
    print(prof, names)
    pk = [n for n in names if n.startswith("Pok")]
    check(prof + ": lixo escondido (Reaction, Trailer, sem ano e sem capa)", not any(("Reaction" in n or "Trailer" in n or "Sem Nada" in n) for n in names), names)
    check(prof + ": termo igual («pokemon» -> «Pokémon») em 1.º", names[:1] in (["Pokémon"], ["Pokémon (1997)"]), names[:3])   # com dois «Pokémon» de 1997 (o do índice e o da fixture, códigos diferentes) o ano vai junto ao nome
    check(prof + ": a capa que falha em todo o lado vai para o fim", pk[-1:] == ["Pokémon Dead Poster"], pk)
    check(prof + ": capa pequena em falta tenta a média", any("/medium/tt9500001/" in h for h in hits), [h for h in hits if "9500001" in h])
    check(prof + ": sem ciclo de pedidos de capa", len([h for h in hits if "tt9500009" in h]) <= 3, len(hits))
    pg.goto(f"{BASE}/ui/index.html#/detail/series/tt9500001"); pg.wait_for_timeout(3000)
    check(prof + ": ficha aberta como série abre com o tipo certo (filme)", pg.evaluate("document.body.innerText.indexOf('Pokémon Especial')>=0") and pg.locator("[data-fp=error], .fp-d-failed").count() == 0, pg.evaluate("document.body.innerText.slice(0,120)"))
    for ty0 in ("movie", "series"):   # o índice/biblioteca diz «movie» mas é série: tem de abrir como série, com temporadas
        pg.goto(f"{BASE}/ui/index.html#/detail/{ty0}/tt9500010"); pg.wait_for_timeout(3500)
        txt = pg.evaluate("document.body.innerText")
        check(prof + f": série pedida como {ty0} abre com temporadas", ("2 temporadas" in txt or "Temporada 2" in txt) and "1min" not in txt, txt[:160].replace("\n", " "))
        if prof == "mac": check(prof + f": sinopse como antes ({ty0}: original quando não há PT)", "English plot" in txt)
    check(prof + ": 0 erros na consola", not errs, errs[:2]); ctx.close(); b.close()
with sync_playwright() as p:
    run.p = p
    for prof in ("phone", "mac"): run(prof)
bad = res.count(False); print("FALHAS:", bad); raise SystemExit(1 if bad else 0)
