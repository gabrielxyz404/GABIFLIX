"""Compara, estado a estado, a app atual e a UI nova (mesmos dados simulados) em celular 412x915, Mac 1440x900 e navegador 1280x800.
Para cada estado grava old/new/lado-a-lado e a % de píxeis diferentes.  Uso: SHOTS=/tmp/out [PROFS=phone,mac,browser] [ONLY=nome,nome] python3 estados.py"""
import os, sys, json, re, traceback
from playwright.sync_api import sync_playwright
from common import *
from imgdiff import compare
import mocks

S = os.environ.get("SHOTS", "/tmp/claude-0/st"); os.makedirs(S, exist_ok=True)
PROFS = os.environ.get("PROFS", "phone,mac,browser").split(","); ONLY = [x for x in os.environ.get("ONLY", "").split(",") if x]
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
MOVIE, SERIES = "tt0816692", "tt0944947"
CORSH = {**mocks.CORS, "content-type": "application/json"}

def hang(ctx, pattern):
    """pedidos que nunca respondem (mantém o estado de carregamento)"""
    pending = []; ctx.route(pattern, lambda r: pending.append(r))
def empty_streams(ctx):
    def h(r):
        if r.request.method == "OPTIONS": return r.fulfill(status=204, headers=mocks.CORS)
        if r.request.url.endswith("/manifest.json"): return r.fallback()
        r.fulfill(status=200, headers=CORSH, body=json.dumps({"streams": []}))
    ctx.route("https://mock-streams.test/**", h); ctx.route("https://mock-streams2.test/**", h)
def fail_meta(ctx):
    def h(r):
        if "/meta/" in r.request.url: return r.fulfill(status=500, headers=mocks.CORS, body="erro")
        r.fallback()
    ctx.route(mocks.CINEMETA + "/**", h)

# ---------- ações comuns: (old, new) ----------
def old_open(pg, st, hash_="#/"):
    old_login(pg, st); pg.goto(BASE + "/index.html?ui=off"); pg.wait_for_selector("[data-service]", timeout=30000); pg.wait_for_timeout(1000)
    if hash_ != "#/": pg.evaluate(f"location.hash='{hash_}'")
def new_open(pg, hash_="#/"):
    pg.goto(BASE + "/ui/index.html" + hash_); 
def old_detail(pg, st, tid=MOVIE, typ="movie", sel=".gf-d-play"):
    old_open(pg, st, f"#/detail/{typ}/{tid}")
    if sel: pg.wait_for_selector(sel, timeout=30000)
    pg.wait_for_timeout(2200)
def new_detail(pg, tid=MOVIE, typ="movie", sel=".fp-d-play"):
    new_open(pg, f"#/detail/{typ}/{tid}")
    if sel: pg.wait_for_selector(sel, timeout=15000)
    pg.wait_for_timeout(2200)

def open_sheet(pg, new, prof, wait_row=True, ms=2500):
    web = prof == "browser"; p = "fp" if new else "gf"
    pg.click(f".{p}-d-choose" if web else f".{p}-d-play")
    if wait_row: pg.wait_for_selector(f".{p}-sheet-item" if web else (".fp-fs-card" if new else ".gf-src-row"), timeout=20000)
    pg.wait_for_timeout(ms)
def rowsel(new, prof): p = "fp" if new else "gf"; return f".{p}-sheet-item" if prof == "browser" else (".fp-fs-card" if new else ".gf-src-row")

STATES = {}
def state(name, ctxprep=None, profs=None, guest=False, ref=False):
    """ref=True: estado do desenho novo aprovado (menu e Definições); compara com a captura de referência em refs/<motor>/ em vez de com a app atual"""
    def deco(fn): STATES[name] = dict(fn=fn, prep=ctxprep, profs=profs, guest=guest, ref=ref); return fn
    return deco

# login
@state("login", guest=True)
def _(pg, st, new, prof):
    if new: new_open(pg, "#/login"); pg.wait_for_selector(".fp-intro-input"); pg.wait_for_timeout(1500)
    else: pg.goto(BASE + "/index.html?ui=off"); pg.wait_for_timeout(2500); pg.evaluate("location.hash='#/intro'"); pg.wait_for_selector("input[type=email]"); pg.wait_for_timeout(1500)
@state("login-erro", guest=True)
def _(pg, st, new, prof):
    st.fail_login = True
    if new:
        new_open(pg, "#/login"); pg.wait_for_selector(".fp-intro-input"); pg.fill(".fp-intro-input >> nth=0", "a@b.c"); pg.fill(".fp-intro-input >> nth=1", "errada"); pg.click(".fp-intro-btn")
    else:
        pg.goto(BASE + "/index.html?ui=off"); pg.wait_for_timeout(2500); pg.evaluate("location.hash='#/intro'"); pg.wait_for_selector("input[type=email]"); pg.fill("input[type=email]", "a@b.c"); pg.fill("input[type=password]", "errada"); pg.click(".form-button-vyqqj")
    pg.wait_for_timeout(1000)
@state("login-hover", guest=True, profs=["mac", "browser"])
def _(pg, st, new, prof):
    if new: new_open(pg, "#/login"); pg.wait_for_selector(".fp-intro-input"); pg.wait_for_timeout(1500); pg.hover(".fp-intro-input >> nth=1"); pg.wait_for_timeout(300)
    else: pg.goto(BASE + "/index.html?ui=off"); pg.wait_for_timeout(2500); pg.evaluate("location.hash='#/intro'"); pg.wait_for_selector("input[type=email]"); pg.wait_for_timeout(1500); pg.hover("input[type=password]"); pg.wait_for_timeout(300)

# detalhe
@state("detalhe-filme")
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st)
@state("detalhe-serie")
def _(pg, st, new, prof):
    if new: new_detail(pg, SERIES, "series", ".fp-d-ep")
    else: old_detail(pg, st, SERIES, "series", ".gf-d-ep")
@state("detalhe-esqueleto", ctxprep=lambda ctx: hang(ctx, mocks.CINEMETA + "/meta/**"))
def _(pg, st, new, prof):
    if new: new_open(pg, f"#/detail/movie/{MOVIE}"); pg.wait_for_timeout(2500)
    else: old_open(pg, st, f"#/detail/movie/{MOVIE}"); pg.wait_for_timeout(2500)
@state("detalhe-erro", ctxprep=fail_meta)
def _(pg, st, new, prof):
    if new: new_open(pg, f"#/detail/movie/{MOVIE}"); pg.wait_for_timeout(3500)
    else: old_open(pg, st, f"#/detail/movie/{MOVIE}"); pg.wait_for_timeout(3500)
@state("fontes")
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st); open_sheet(pg, new, prof)
@state("fontes-a-procurar", ctxprep=lambda ctx: (hang(ctx, "https://mock-streams.test/**"), hang(ctx, "https://mock-streams2.test/**")))
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st)
    if prof != "browser": open_sheet(pg, new, prof, False, 1500)
    else: pg.wait_for_timeout(1500)
@state("fontes-sem-resultados", ctxprep=empty_streams)
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st)
    if prof != "browser": open_sheet(pg, new, prof, False, 3500)
    else: pg.wait_for_timeout(3500)
# hover e foco
@state("hover-reproduzir", profs=["mac", "browser"])
def _(pg, st, new, prof):
    if new: new_detail(pg); pg.hover(".fp-d-play")
    else: old_detail(pg, st); pg.hover(".gf-d-play")
    pg.wait_for_timeout(400)
@state("foco-reproduzir")
def _(pg, st, new, prof):
    if new: new_detail(pg); pg.focus(".fp-d-play"); pg.keyboard.press("Shift+Tab"); pg.keyboard.press("Tab")
    else: old_detail(pg, st); pg.focus(".gf-d-play"); pg.keyboard.press("Shift+Tab"); pg.keyboard.press("Tab")
    pg.wait_for_timeout(400)
@state("hover-episodio", profs=["mac", "browser"])
def _(pg, st, new, prof):
    if new: new_detail(pg, SERIES, "series", ".fp-d-ep"); pg.evaluate("window.scrollTo(0,223)"); pg.wait_for_timeout(200); pg.hover(".fp-d-ep >> nth=1")
    else: old_detail(pg, st, SERIES, "series", ".gf-d-ep"); pg.evaluate("var c=document.querySelector('[class*=metadetails-content]'); if(c) c.scrollTop=223"); pg.wait_for_timeout(200); pg.hover(".gf-d-ep >> nth=1")
    pg.wait_for_timeout(400)
@state("hover-fonte", profs=["mac", "browser"])
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st); open_sheet(pg, new, prof, True, 1500); pg.hover(rowsel(new, prof) + " >> nth=1")
    pg.wait_for_timeout(400)
@state("hover-aba-fonte", profs=["mac"])
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st); open_sheet(pg, new, prof, True, 1500); pg.hover((".fp-fs-best" if new else ".gf-src-tab") + " >> nth=0")
    pg.wait_for_timeout(400)
@state("foco-fonte")
def _(pg, st, new, prof):
    new_detail(pg) if new else old_detail(pg, st); open_sheet(pg, new, prof, True, 1500)
    pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.wait_for_timeout(300)
# início
@state("inicio")
def _(pg, st, new, prof):
    if new: new_open(pg); pg.wait_for_selector(".fp-nv-sec, [data-service]", timeout=15000); pg.wait_for_timeout(2500)
    else: old_open(pg, st); pg.wait_for_timeout(2500)
@state("menu-aberto", ref=True)
def _(pg, st, new, prof):
    if new: new_open(pg); pg.wait_for_selector(".fp-nv-sec, [data-service]", timeout=15000); pg.wait_for_timeout(1500); pg.click(".fp-top-menu")
    else: old_open(pg, st); pg.wait_for_timeout(1500); pg.click("[class*=menu-button-container]")
    pg.wait_for_timeout(800)
@state("hover-servico", profs=["mac", "browser"])
def _(pg, st, new, prof):
    if new: new_open(pg); pg.wait_for_selector("[data-service]"); pg.wait_for_timeout(2000); pg.hover("[data-service] >> nth=1")
    else: old_open(pg, st); pg.wait_for_timeout(2000); pg.hover("[data-service] >> nth=1")
    pg.wait_for_timeout(400)
# catálogo de um serviço
@state("catalogo-servico")
def _(pg, st, new, prof):
    if new: new_open(pg); pg.wait_for_selector("[data-service=netflix]", timeout=15000); pg.wait_for_timeout(1000); pg.click("[data-service=netflix]"); pg.wait_for_timeout(7000)
    else: old_open(pg, st); pg.click("[data-service=netflix]"); pg.wait_for_timeout(7000)
# Continuar a ver: pressão longa
def longpress(pg, sel):
    box = pg.locator(sel).first; box.scroll_into_view_if_needed(); b = box.bounding_box()
    pg.mouse.move(b["x"] + b["width"] / 2, b["y"] + b["height"] / 2); pg.mouse.down(); pg.wait_for_timeout(900)
@state("continuar-menu-pressao-longa")
def _(pg, st, new, prof):
    if new: new_open(pg); pg.wait_for_selector("[data-fp=continue]", timeout=15000); pg.wait_for_timeout(2500); longpress(pg, "[data-fp=continue]")
    else: old_open(pg, st); pg.wait_for_timeout(2500); longpress(pg, ".gf-nv-wide")
    pg.wait_for_timeout(700)
@state("hover-continuar", profs=["mac", "browser"])
def _(pg, st, new, prof):
    if new: new_open(pg); pg.wait_for_selector("[data-fp=continue]", timeout=15000); pg.wait_for_timeout(2500); pg.hover("[data-fp=continue]")
    else: old_open(pg, st); pg.wait_for_timeout(2500); pg.hover(".gf-nv-wide")
    pg.wait_for_timeout(500)

# catálogo: abas, rolagem, degradê (Globoplay), erro, hover
def svc_open(pg, st, new, svc="netflix", wait=7000):
    if new: new_open(pg); pg.wait_for_selector("[data-service=%s]" % svc, timeout=15000); pg.wait_for_timeout(1000)
    else: old_open(pg, st); pg.wait_for_timeout(500)
    pg.click("[data-service=%s]" % svc); pg.wait_for_timeout(wait)
def tabsel(new): return ".fp-ctab" if new else ".gf-tab"
@state("catalogo-aba-filmes")
def _(pg, st, new, prof):
    svc_open(pg, st, new, wait=3000); pg.click(f"{tabsel(new)} >> nth=1"); pg.mouse.move(5, 5); pg.wait_for_timeout(4500)
@state("catalogo-aba-bombando")
def _(pg, st, new, prof):
    svc_open(pg, st, new, wait=3000); pg.click(f"{tabsel(new)} >> nth=3"); pg.mouse.move(5, 5); pg.wait_for_timeout(4500)
@state("catalogo-rolado")
def _(pg, st, new, prof):
    svc_open(pg, st, new); pg.evaluate("window.scrollTo(0, 1500)" if new else "document.querySelector('div[class^=board-content-]:not([class*=container])').scrollTop=1500"); pg.wait_for_timeout(3000)
    try: pg.wait_for_function("Array.from(document.images).filter(function(i){var r=i.getBoundingClientRect();return r.bottom>0&&r.top<innerHeight}).every(function(i){return i.complete&&i.naturalWidth>0})", timeout=15000)
    except Exception: pass
    pg.wait_for_timeout(1500)   # a app atual carrega os posters rolados com atraso (oscilava no WebKit)
@state("catalogo-globoplay")
def _(pg, st, new, prof):
    svc_open(pg, st, new, "globoplay")
@state("catalogo-erro", ctxprep=lambda ctx: ctx.route("**/data/netflix-*.json*", lambda r: r.abort()))
def _(pg, st, new, prof):
    svc_open(pg, st, new, wait=4000)
@state("hover-aba-servico", profs=["mac", "browser"])
def _(pg, st, new, prof):
    svc_open(pg, st, new, wait=4000); pg.hover(f"{tabsel(new)} >> nth=2"); pg.wait_for_timeout(500)
@state("hover-poster-servico", profs=["mac", "browser"])
def _(pg, st, new, prof):
    svc_open(pg, st, new); pg.hover(".fp-row-track .fp-poster >> nth=3" if new else ".gf-row-track .gf-poster >> nth=3"); pg.wait_for_timeout(1500)

# ---------- Pesquisar e Mais Tarde ----------
HIST_JS = "localStorage.setItem('search_history', JSON.stringify({uid:'u1',items:{'matrix':'2026-12-01T10:00:00.000Z','batman':'2026-12-01T11:00:00.000Z','uma pesquisa muito longa com palavras demais para caber numa linha só':'2026-12-01T12:00:00.000Z'}}))"
def sv_open(pg, st, new, q=None, wait=4500, sel=None):
    """abre a Pesquisar (com ou sem consulta) na app atual ou na nova"""
    h = "#/search" if q is None else "#/search?search=" + q
    if new: new_open(pg, h); pg.wait_for_selector(".fp-search-input", timeout=15000)
    else: old_open(pg, st, h); pg.wait_for_selector("input[class*=search-input]", timeout=15000)
    pg.wait_for_timeout(wait)
def sv_ctx(js=None, hang=False):
    def prep(ctx):
        if js: ctx.add_init_script(js)
        if hang: hang_re(ctx)
    return prep
def hang_re(ctx):
    pending = []; ctx.route(re.compile(r".*/catalog/.*search=.*"), lambda r: pending.append(r))
def fail_search_ctx(ctx):
    def h(r):
        if r.request.method == "OPTIONS": return r.fallback()
        r.fulfill(status=500, headers=mocks.CORS, body="erro")
    ctx.route(re.compile(r".*/catalog/.*search=.*"), h)
@state("pesquisa-vazia")
def _(pg, st, new, prof): sv_open(pg, st, new, None, 2000)
@state("pesquisa-historico", ctxprep=sv_ctx(HIST_JS))
def _(pg, st, new, prof): sv_open(pg, st, new, None, 2000)
@state("pesquisa-escrever")
def _(pg, st, new, prof):
    sv_open(pg, st, new, None, 1500); pg.click(".fp-search-input" if new else "input[class*=search-input]"); pg.keyboard.type("inter", delay=30); pg.wait_for_timeout(500)
@state("pesquisa-resultados")
def _(pg, st, new, prof): sv_open(pg, st, new, "inter", 4500)
@state("pesquisa-sem-resultados")
def _(pg, st, new, prof): sv_open(pg, st, new, "zzzz", 4000)
@state("pesquisa-erro", ctxprep=fail_search_ctx)
def _(pg, st, new, prof): sv_open(pg, st, new, "zzzz", 4000)
@state("pesquisa-a-carregar", ctxprep=lambda ctx: hang_re(ctx))
def _(pg, st, new, prof): sv_open(pg, st, new, "zzzz", 2500)
@state("pesquisa-filtro-filmes")
def _(pg, st, new, prof):
    sv_open(pg, st, new, "inter", 4000); pg.click((".fp-s-chip" if new else ".gf-s-chip") + " >> nth=0"); pg.mouse.move(5, 5); pg.wait_for_timeout(800)
@state("hover-pesquisa-resultado", profs=["mac", "browser"])
def _(pg, st, new, prof):
    sv_open(pg, st, new, "inter", 4500); pg.hover((".fp-s-item" if new else ".gf-s-item") + " >> nth=3"); pg.wait_for_timeout(600)
@state("hover-pesquisa-filtro", profs=["mac", "browser"])
def _(pg, st, new, prof):
    sv_open(pg, st, new, "inter", 4000); pg.hover((".fp-s-chip" if new else ".gf-s-chip") + " >> nth=1"); pg.wait_for_timeout(600)
@state("foco-pesquisa-resultado")
def _(pg, st, new, prof):
    sv_open(pg, st, new, "inter", 4500)
    pg.focus(".fp-search-input" if new else "input[class*=search-input]"); pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)
@state("hover-pesquisa-recente", profs=["mac", "browser"], ctxprep=sv_ctx(HIST_JS))
def _(pg, st, new, prof):
    sv_open(pg, st, new, None, 2000); pg.hover((".fp-s-recent-item" if new else ".gf-s-recent-item") + " >> nth=1"); pg.wait_for_timeout(500)

def many_lib():
    import mocks as m
    types = ["movie", "series"]
    out = [m.lib_item(f"tt90{i:02d}", f"Título número {i} da lista", types[i % 2], i % 28 + 1, off=(0 if i % 3 else 1200000 + i * 10000)) for i in range(1, 31)]
    out[4]["state"]["timesWatched"] = 2
    allv = out + m.library()
    for k, it in enumerate(allv): it["state"]["lastWatched"] = f"2026-11-{(k * 7) % 28 + 1:02d}T10:{k:02d}:00.000Z"; it["_mtime"] = it["state"]["lastWatched"]   # sem empates: a ordem dos empates depende do stremio-core
    return allv
def lb_open(pg, st, new, hash_="#/library", wait=2500, lib=None):
    if lib is not None: st.lib = lib
    if new: new_open(pg, hash_); pg.wait_for_selector(".fp-lib-bar", timeout=15000)
    else: old_open(pg, st, hash_); pg.wait_for_selector("[class*=library-content] [class*=chip-]", timeout=15000)
    pg.wait_for_timeout(wait)
def lbsel(new, what):
    n = {"item": ".fp-lib-item", "menu": ".fp-lib-menu-btn", "chip": ".fp-lib-chip", "select": ".fp-lib-select-btn", "opt": ".fp-lib-opt", "grid": ".fp-lib-grid", "link": ".fp-lib-link"}
    o = {"item": "[class*=library-content] [class*=meta-item-container]", "menu": "[class*=library-content] [class*=menu-label-container]", "chip": "[class*=library-content] [class*=chip-]",
         "select": "[class*=library-content] [class*=multiselect-menu] >> [class*=button-]", "opt": "[class*=library-content] [class*=multiselect-menu] [class*=option-]",
         "grid": "[class*=library-content] [class*=meta-items-container]", "link": "[class*=library-content] [class*=meta-item-link]"}
    return (n if new else o)[what]
@state("maistarde")
def _(pg, st, new, prof): lb_open(pg, st, new)
@state("maistarde-vazio")
def _(pg, st, new, prof): lb_open(pg, st, new, lib=[])
@state("maistarde-lista-grande")
def _(pg, st, new, prof): lb_open(pg, st, new, lib=many_lib(), wait=3000)
@state("maistarde-rolado")
def _(pg, st, new, prof):
    lb_open(pg, st, new, lib=many_lib(), wait=2500)
    pg.evaluate("(function(s){var g=document.querySelector(s);g.scrollTop=700})(%r)" % lbsel(new, "grid")); pg.wait_for_timeout(1500)
@state("maistarde-ordem-alfabetica")
def _(pg, st, new, prof):
    lb_open(pg, st, new, lib=many_lib()); pg.click(lbsel(new, "chip") + " >> nth=1"); pg.mouse.move(5, 5); pg.wait_for_timeout(1500)
@state("maistarde-ordem-vistos")
def _(pg, st, new, prof):
    lb_open(pg, st, new, lib=many_lib()); pg.click(lbsel(new, "chip") + " >> nth=4"); pg.mouse.move(5, 5); pg.wait_for_timeout(1500)
@state("maistarde-tipo-aberto")
def _(pg, st, new, prof):
    lb_open(pg, st, new, lib=many_lib()); pg.click(lbsel(new, "select")); pg.mouse.move(5, 5) if False else None; pg.wait_for_timeout(900)
@state("maistarde-tipo-series")
def _(pg, st, new, prof):
    lb_open(pg, st, new, lib=many_lib()); pg.click(lbsel(new, "select")); pg.wait_for_timeout(500); pg.click(lbsel(new, "opt") + " >> nth=2"); pg.mouse.move(5, 5); pg.wait_for_timeout(1500)
@state("maistarde-menu-item")
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.hover(lbsel(new, "item") + " >> nth=0"); pg.wait_for_timeout(300); pg.click(lbsel(new, "menu") + " >> nth=0"); pg.wait_for_timeout(900)
@state("maistarde-menu-visto")
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.hover(lbsel(new, "item") + " >> nth=1"); pg.wait_for_timeout(300); pg.click(lbsel(new, "menu") + " >> nth=1"); pg.wait_for_timeout(900)
@state("hover-maistarde-item", profs=["mac", "browser"])
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.hover(lbsel(new, "item") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-maistarde-ordem", profs=["mac", "browser"])
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.hover(lbsel(new, "chip") + " >> nth=2"); pg.wait_for_timeout(700)
@state("hover-maistarde-tipo", profs=["mac", "browser"])
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.hover(lbsel(new, "select")); pg.wait_for_timeout(700)
@state("hover-maistarde-opcao", profs=["mac", "browser"])
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.click(lbsel(new, "select")); pg.wait_for_timeout(400); pg.hover(lbsel(new, "opt") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-maistarde-menu-opcao", profs=["mac", "browser"])
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.hover(lbsel(new, "item") + " >> nth=0"); pg.wait_for_timeout(300); pg.click(lbsel(new, "menu") + " >> nth=0"); pg.wait_for_timeout(500)
    pg.hover(("[class*=option-container]" if not new else ".fp-lib-ctx-opt") + " >> nth=2"); pg.wait_for_timeout(700)
@state("foco-maistarde")
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.focus(lbsel(new, "select")); pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)
@state("foco-maistarde-item")
def _(pg, st, new, prof):
    lb_open(pg, st, new); pg.focus(lbsel(new, "chip") + " >> nth=5"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)
@state("maistarde-pressao-longa")
def _(pg, st, new, prof):
    lb_open(pg, st, new); longpress(pg, lbsel(new, "item") + " >> nth=0"); pg.wait_for_timeout(700)

# ---------- Addons ----------
import urllib.parse as _up
FA1 = "https://fake-addon-1.test/manifest.json"
def ad_addons(st, extra=0):
    """lista de addons simulados (endereços inventados, sem chaves): 3 base + configurável + longa + vários tipos"""
    st.addons = json.loads(json.dumps(mocks.ADDONS))
    if extra:
        st.addons.append(mocks.fake_addon(7, "Configurável", configurable=True, logo="https://images.metahub.space/poster/small/tt0816692/img", desc="Um addon com configuração e com logótipo."))
        st.addons.append(mocks.fake_addon(3, "Vários tipos", types=("tv", "channel", "other", "anime", "movie"), desc="Uma descrição bastante comprida para ver como o texto quebra em várias linhas dentro do cartão do addon e se há corte ou não, repetida. " * 3))
        c4 = mocks.fake_addon(4, "Com catálogo", types=("movie",)); c4["manifest"]["addonCatalogs"] = [{"type": "all", "id": "community", "name": "Comunidade"}]; st.addons.append(c4)
        st.addons.append(mocks.fake_addon(10, "Stremio Oficial Teste", desc="Descrição com Stremio no texto.", official=True))
mocks.fake_addon(1, "Addon Novo", configurable=True)
mocks.fake_addon(11, "Pede confiança", resources=["stream", "library"])
mocks.fake_addon(12, "Só configura", configurable=True, required=True)
mocks.fake_addon(13, "Com logótipo", logo="https://images.metahub.space/poster/small/tt0944947/img", desc="Logótipo remoto.")
def adsel(new, what):
    n = {"page": ".fp-ad", "card": ".fp-ad-card", "add": ".fp-ad-add", "search": ".fp-ad-search-input", "filter": ".fp-ad-filter", "select": ".fp-ad .fp-lib-select-btn", "opt": ".fp-ad .fp-lib-opt:visible",
         "uninst": ".fp-ad-uninst", "inst": ".fp-ad-inst", "share": ".fp-ad-share-btn", "cfg": ".fp-ad-cfg", "url": ".fp-ad-url", "mbtn": ".fp-md-btn", "cancel": ".fp-md-btn.cancel", "confirm": ".fp-md-btn.green", "close": ".fp-md-x", "copy": ".fp-ad-copy", "modal": ".fp-md-box", "check": ".fp-ad-check", "uninstm": ".fp-md-btn.uninstall"}
    o = {"page": "[class*=addons-content]", "card": "[class*=addons-list-container] [class*=addon-container]", "add": "[class*=add-button-container]", "search": "[class*=addons-content] input[type=text]", "filter": "[class*=filter-button]",
         "select": "[class*=addons-content] [class*=multiselect-menu] >> [class*=button-]", "opt": "[class*=modals-container] [class*=option-], [class*=addons-content] [class*=option-]",
         "uninst": "[class*=uninstall-button-container]", "inst": "[class*=install-button-container]", "share": "[class*=addons-list-container] [class*=share-button-container]", "cfg": "[class*=configure-button-container]",
         "url": "input[class*=addon-url]", "mbtn": "[class*=modals-container] [class*=action-button]", "cancel": "[class*=modals-container] [class*=cancel-button]", "confirm": "[class*=modals-container] [class*=action-button]:not([class*=cancel-button]):not([class*=uninstall-button])",
         "close": "[class*=modals-container] [class*=close-button-container]", "copy": "[class*=copy-button]", "modal": "[class*=modal-dialog-container]", "check": "[class*=checkbox-container]", "uninstm": "[class*=modals-container] [class*=uninstall-button]"}
    return (n if new else o)[what]
def ad_open(pg, st, new, hash_="#/addons", extra=0, addons=None, wait=2200):
    ad_addons(st, extra)
    if addons is not None: st.addons = addons
    if new: new_open(pg, hash_); pg.wait_for_selector(".fp-ad-bar", timeout=15000)
    else: old_open(pg, st, hash_); pg.wait_for_selector("[class*=addons-content] [class*=selectable-inputs]", timeout=15000)
    pg.wait_for_timeout(wait)
def ad_details(url): return "#/addons?addon=" + _up.quote(url, safe="")
@state("addons")
def _(pg, st, new, prof): ad_open(pg, st, new)
@state("addons-vazio")
def _(pg, st, new, prof): ad_open(pg, st, new, addons=[])
@state("addons-muitos")
def _(pg, st, new, prof): ad_open(pg, st, new, extra=1)
@state("addons-rolado")
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1); pg.evaluate("document.querySelector('%s').scrollTop = 400" % ("[class*=addons-list-container]" if not new else ".fp-ad-list")); pg.wait_for_timeout(800)
@state("addons-adicionar")
def _(pg, st, new, prof): ad_open(pg, st, new); pg.click(adsel(new, "add")); pg.wait_for_timeout(900)
@state("addons-adicionar-escrito")
def _(pg, st, new, prof): ad_open(pg, st, new); pg.click(adsel(new, "add")); pg.wait_for_timeout(500); pg.fill(adsel(new, "url"), "https://fake-addon-1.test/manifest.json"); pg.wait_for_timeout(500)
@state("addons-url-invalido")
def _(pg, st, new, prof): ad_open(pg, st, new); pg.click(adsel(new, "add")); pg.wait_for_timeout(500); pg.fill(adsel(new, "url"), "isto nao e url"); pg.press(adsel(new, "url"), "Enter"); pg.mouse.move(5, 5); pg.wait_for_timeout(900)
@state("addons-ficha-instalar")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details(FA1)); pg.wait_for_timeout(1200)
@state("addons-ficha-instalado")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://mock-streams.test/manifest.json")); pg.wait_for_timeout(1200)
@state("addons-ficha-oficial")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://v3-cinemeta.strem.io/manifest.json")); pg.wait_for_timeout(1200)
@state("addons-ficha-confianca")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://fake-addon-11.test/manifest.json")); pg.wait_for_timeout(1200)
@state("addons-ficha-confianca-aceite")
def _(pg, st, new, prof):
    ad_open(pg, st, new, hash_=ad_details("https://fake-addon-11.test/manifest.json")); pg.wait_for_timeout(900); pg.click(adsel(new, "check")); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("addons-ficha-so-configura")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://fake-addon-12.test/manifest.json")); pg.wait_for_timeout(1200)
@state("addons-ficha-logo")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://fake-addon-13.test/manifest.json")); pg.wait_for_timeout(1500)
@state("addons-ficha-erro")
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://fake-addon-9.test/manifest.json")); pg.wait_for_timeout(1500)
@state("addons-ficha-erro-rede")
def _(pg, st, new, prof):
    pg.context.route("https://fake-addon-off.test/**", lambda r: r.abort()); ad_open(pg, st, new, hash_=ad_details("https://fake-addon-off.test/manifest.json")); pg.wait_for_timeout(1500)
@state("addons-ficha-a-carregar", ctxprep=lambda ctx: hang(ctx, "https://fake-addon-lento.test/**"))
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details("https://fake-addon-lento.test/manifest.json")); pg.wait_for_timeout(1500)
@state("addons-partilhar")
def _(pg, st, new, prof): ad_open(pg, st, new); pg.locator(adsel(new, "share")).nth(1).click(); pg.wait_for_timeout(1000)
@state("addons-partilhar-copiado")
def _(pg, st, new, prof):
    pg.context.grant_permissions(["clipboard-read", "clipboard-write"]) if False else None
    ad_open(pg, st, new); pg.locator(adsel(new, "share")).nth(1).click(); pg.wait_for_timeout(800); pg.click(adsel(new, "copy")); pg.mouse.move(5, 5); pg.wait_for_timeout(900)
@state("addons-tipo-aberto")
def _(pg, st, new, prof):
    if prof == "phone": return ad_phone_filters(pg, st, new, open_type=True)
    ad_open(pg, st, new, extra=1); pg.locator(adsel(new, "select")).nth(1).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("addons-tipo-canal")
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1, hash_="#/addons/channel")
@state("addons-tipo-sem-resultado")
def _(pg, st, new, prof):
    ad_open(pg, st, new, hash_="#/addons/anime")
@state("addons-catalogo-aberto", profs=["mac", "browser"])
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1); pg.locator(adsel(new, "select")).nth(0).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("addons-catalogo")
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1, hash_="#/addons/all/" + _up.quote("https://fake-addon-4.test/manifest.json", safe="") + "/community", wait=3000)
@state("addons-catalogo-erro")
def _(pg, st, new, prof):
    ctx = pg.context; ctx.route("https://fake-addon-4.test/addon_catalog/**", lambda r: r.fulfill(status=500, headers=mocks.CORS, body="erro"))
    ad_open(pg, st, new, extra=1, hash_="#/addons/all/" + _up.quote("https://fake-addon-4.test/manifest.json", safe="") + "/community", wait=3000)
@state("addons-pesquisa")
def _(pg, st, new, prof): ad_open(pg, st, new, extra=1); pg.fill(adsel(new, "search"), "tor"); pg.wait_for_timeout(900)
@state("addons-pesquisa-sem-resultados")
def _(pg, st, new, prof): ad_open(pg, st, new); pg.fill(adsel(new, "search"), "zzzzz"); pg.wait_for_timeout(900)
def ad_phone_filters(pg, st, new, open_type=False):
    ad_open(pg, st, new, extra=1); pg.click(adsel(new, "filter")); pg.wait_for_timeout(800)
    if open_type: pg.locator("[class*=modals-container] [class*=multiselect-menu] >> [class*=button-]" if not new else ".fp-md .fp-lib-select-btn").nth(1).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("addons-filtros", profs=["phone"])
def _(pg, st, new, prof): ad_phone_filters(pg, st, new)
@state("hover-addons-cartao", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new); pg.hover(adsel(new, "card") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-addons-desinstalar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new); pg.hover(adsel(new, "uninst") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-addons-partilhar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new); pg.hover(adsel(new, "share") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-addons-configurar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new, extra=1); pg.hover(adsel(new, "cfg") + " >> nth=0"); pg.wait_for_timeout(700)
@state("hover-addons-adicionar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new); pg.hover(adsel(new, "add")); pg.wait_for_timeout(700)
@state("hover-addons-instalar", profs=["mac", "browser"])
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1, hash_="#/addons/all/" + _up.quote("https://fake-addon-4.test/manifest.json", safe="") + "/community", wait=3000); pg.hover(adsel(new, "inst") + " >> nth=0"); pg.wait_for_timeout(700)
@state("hover-addons-tipo-opcao", profs=["mac", "browser"])
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1); pg.locator(adsel(new, "select")).nth(1).click(); pg.wait_for_timeout(500); pg.locator(adsel(new, "opt")).nth(2).hover(); pg.wait_for_timeout(700)
@state("hover-addons-modal-botao", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details(FA1)); pg.wait_for_timeout(1000); pg.hover(adsel(new, "confirm") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-addons-modal-cancelar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details(FA1)); pg.wait_for_timeout(1000); pg.hover(adsel(new, "cancel")); pg.wait_for_timeout(700)
@state("hover-addons-modal-fechar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new, hash_=ad_details(FA1)); pg.wait_for_timeout(1000); pg.hover(adsel(new, "close")); pg.wait_for_timeout(700)
@state("hover-addons-modal-copiar", profs=["mac", "browser"])
def _(pg, st, new, prof): ad_open(pg, st, new); pg.locator(adsel(new, "share")).nth(1).click(); pg.wait_for_timeout(800); pg.hover(adsel(new, "copy")); pg.wait_for_timeout(700)
@state("foco-addons")
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1); pg.focus(adsel(new, "add")); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)
@state("foco-addons-cartao")
def _(pg, st, new, prof):
    ad_open(pg, st, new, extra=1); pg.focus(adsel(new, "search")); pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)
@state("foco-addons-pesquisa")
def _(pg, st, new, prof):
    ad_open(pg, st, new); pg.focus(adsel(new, "search")); pg.wait_for_timeout(500)
@state("foco-addons-modal")
def _(pg, st, new, prof):
    ad_open(pg, st, new, hash_=ad_details(FA1)); pg.wait_for_timeout(1000); pg.keyboard.press("Tab"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)

# ---------- Descobrir ----------
CM = "https://v3-cinemeta.strem.io/manifest.json"
def dcsel(new, what):
    n = {"page": ".fp-dc", "item": ".fp-dc-item", "select": ".fp-dc .fp-lib-select-btn", "opt": ".fp-dc .fp-lib-opt:visible", "grid": ".fp-dc-grid", "filter": ".fp-dc-filters, [data-fp=dc-filters]", "prev": ".fp-dc-prev", "show": "[data-fp=dc-show]",
         "sheet": ".fp-bs-container", "row": ".fp-bs-row", "done": ".fp-bs-done", "install": "[data-fp=dc-install]", "grp": ".fp-mp-gbtn", "chip": ".fp-mp-link"}
    o = {"page": "[class*=discover-content]", "item": "[class*=discover-content] [class*=meta-item-container]", "select": "[class*=discover-content] [class*=selectable-inputs] [class*=multiselect-menu] >> [class*=button-]", "opt": "[class*=discover-content] [class*=multiselect-menu] [class*=option-]",
         "grid": "[class*=meta-items-container]", "filter": "[class*=mobile-filter-button]", "prev": "[class*=meta-preview-container]", "show": "[class*=action-button]:last-of-type",
         "sheet": "[class*=bottom-sheet] [class*=container], [class*=bottom] > [class*=container]", "row": "[class*=filter-row]", "done": "button[class*=done]", "install": "[class*=install-button-container]", "grp": "[class*=group-container] [class*=icon-container]", "chip": "[class*=link-container]"}
    return (n if new else o)[what]
def dc_hash(url=CM, type_="movie", cid="top", **ex):
    return "#/discover/" + _up.quote(url, safe="") + "/" + type_ + "/" + cid + ("?" + "&".join(k + "=" + _up.quote(v, safe="") for k, v in ex.items()) if ex else "")
def dc_open(pg, st, new, hash_="#/discover", wait=2500, addons=None, ready=True):
    if addons is not None: st.addons = addons
    if new: new_open(pg, hash_); pg.wait_for_selector(".fp-dc-bar", timeout=15000)
    else: old_open(pg, st, hash_); pg.wait_for_selector("[class*=discover-content] [class*=selectable-inputs]", timeout=15000)
    pg.wait_for_timeout(wait)
@state("descobrir")
def _(pg, st, new, prof): dc_open(pg, st, new)
@state("descobrir-genero")
def _(pg, st, new, prof): dc_open(pg, st, new, dc_hash(genre="Action"))
@state("descobrir-series")
def _(pg, st, new, prof): dc_open(pg, st, new, dc_hash(type_="series"))
@state("descobrir-ano")
def _(pg, st, new, prof): dc_open(pg, st, new, dc_hash(cid="year", genre="2023"))
@state("descobrir-a-carregar", ctxprep=lambda ctx: hang(ctx, "https://v3-cinemeta.strem.io/catalog/**"))
def _(pg, st, new, prof): dc_open(pg, st, new, wait=1200)
@state("descobrir-erro")
def _(pg, st, new, prof): st.catalog_fail = True; dc_open(pg, st, new)
@state("descobrir-vazio")
def _(pg, st, new, prof): st.catalog_total = 0; dc_open(pg, st, new)
@state("descobrir-sem-catalogos")
def _(pg, st, new, prof): dc_open(pg, st, new, addons=[], wait=3000)
@state("descobrir-nao-instalado")
def _(pg, st, new, prof): dc_open(pg, st, new, dc_hash(url="https://fake-addon-9.test/manifest.json"), wait=3000)
@state("descobrir-tipo-aberto", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "select")).nth(0).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("descobrir-catalogo-aberto", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "select")).nth(1).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("descobrir-genero-aberto", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "select")).nth(2).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(700)
@state("descobrir-selecionado", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "item")).nth(3).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(900)
@state("descobrir-mais", profs=["mac", "browser"])
def _(pg, st, new, prof):
    dc_open(pg, st, new); pg.mouse.move(600, 500); pg.mouse.wheel(0, 20000); pg.wait_for_timeout(1500); pg.mouse.wheel(0, 6000); pg.wait_for_timeout(1500)
@state("descobrir-folha", profs=["phone"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "item")).nth(2).click(); pg.mouse.move(5, 5); pg.wait_for_timeout(1000)
@state("descobrir-filtros", profs=["phone"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.click(dcsel(new, "filter")); pg.wait_for_timeout(1000)
@state("descobrir-filtros-genero", profs=["phone"])
def _(pg, st, new, prof): dc_open(pg, st, new, dc_hash(genre="Action")); pg.click(dcsel(new, "filter")); pg.wait_for_timeout(1000)
@state("hover-descobrir-item", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.hover(dcsel(new, "item") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-descobrir-tipo", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.hover(dcsel(new, "select") + " >> nth=0"); pg.wait_for_timeout(700)
@state("hover-descobrir-opcao", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "select")).nth(0).click(); pg.wait_for_timeout(400); pg.hover(dcsel(new, "opt") + " >> nth=1"); pg.wait_for_timeout(700)
@state("hover-descobrir-mostrar", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.locator(dcsel(new, "item")).nth(1).click(); pg.wait_for_timeout(500); pg.hover(dcsel(new, "show")); pg.wait_for_timeout(700)
@state("hover-descobrir-acao", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.hover(dcsel(new, "grp") + " >> nth=0"); pg.wait_for_timeout(700)
@state("foco-descobrir")
def _(pg, st, new, prof): dc_open(pg, st, new); pg.focus(dcsel(new, "select") + " >> nth=0"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)
@state("foco-descobrir-item", profs=["mac", "browser"])
def _(pg, st, new, prof): dc_open(pg, st, new); pg.focus(dcsel(new, "item") + " a >> nth=0" if new else "[class*=discover-content] [class*=meta-item-link] >> nth=0"); pg.keyboard.press("Tab"); pg.wait_for_timeout(500)

# ---------- Rotas: não encontrada ----------
@state("nao-encontrada")
def _(pg, st, new, prof):
    if new: new_open(pg, "#/nada"); pg.wait_for_selector(".fp-nf", timeout=15000)
    else: old_open(pg, st, "#/nada"); pg.wait_for_selector("[class*=not-found-container]", timeout=15000)
    pg.wait_for_timeout(1500)
@state("nao-encontrada-menu", profs=["mac", "browser"])
def _(pg, st, new, prof):
    if new: new_open(pg, "#/a/b"); pg.wait_for_selector(".fp-nf", timeout=15000)
    else: old_open(pg, st, "#/a/b"); pg.wait_for_selector("[class*=not-found-container]", timeout=15000)
    pg.wait_for_timeout(1000); pg.hover(".fp-top-back" if new else "[class*=back-button-container]"); pg.wait_for_timeout(700)

RECTS = """(function(){var o=[],w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),n;
while((n=w.nextNode())){var t=n.textContent.trim();if(!t)continue;var r=document.createRange();r.selectNodeContents(n);var b=r.getBoundingClientRect();if(!b.width)continue;o.push({t:t.slice(0,28),x:b.x,y:b.y,w:b.width,h:b.height})}
document.querySelectorAll('svg,img').forEach(function(e){var b=e.getBoundingClientRect();if(b.width)o.push({t:'<'+e.tagName+'>'+(e.parentElement&&e.parentElement.className&&e.parentElement.className.baseVal===undefined?String(e.parentElement.className).slice(0,18):''),x:b.x,y:b.y,w:b.width,h:b.height})});
var sc=[];document.querySelectorAll('*').forEach(function(e){if(e.scrollTop)sc.push([e.className.toString().slice(0,20),e.scrollTop])});
return {sy:window.scrollY,sc:sc,r:o}})()"""
def dump_rects(pg, rects, new):
    try: rects[new] = pg.evaluate(RECTS)
    except Exception as e: rects[new] = None
def diff_rects(rects, name, prof):
    a, b = rects.get(False), rects.get(True)
    if not a or not b: return
    print(f"  RECTS {name} {prof} scrollY atual/nova: {a['sy']}/{b['sy']} scrollers: {a['sc']} | {b['sc']}")
    ra, rb = a["r"], b["r"]; k = 0
    by = {}
    for e in rb: by.setdefault(e["t"], []).append(e)
    for e in ra:
        c = by.get(e["t"]) or []
        if not c: continue
        f = c.pop(0); dy = f["y"] - e["y"]; dx = f["x"] - e["x"]
        if (abs(dy) > float(os.environ.get("RT", ".3")) or abs(dx) > float(os.environ.get("RT", ".3"))) and k < 12: k += 1; print(f"  RECT {e['t']!r:34s} atual y={e['y']:.2f} x={e['x']:.2f} | nova y={f['y']:.2f} x={f['x']:.2f} | dy={dy:+.2f} dx={dx:+.2f}")

def settings_state(sec):
    def f(pg, st, new, prof):
        new_open(pg, "#/settings"); pg.wait_for_selector(".fp-sa-tab", timeout=20000); pg.wait_for_timeout(1200); pg.click(f"[data-fp=tab-{sec}]"); pg.wait_for_timeout(600)
    return f
for _sec in ("conta", "interface", "leitor", "atalhos"):
    state("definicoes-" + _sec, ref=True, profs=["phone", "mac"])(settings_state(_sec))

def run_one(b, name, prof):
    sd = STATES[name]; paths = {}; texts = {}; rects = {}
    for new in ((True,) if sd["ref"] else (False, True)):
        ctx, st = new_ctx(b, prof, native=(prof != "browser"))
        if sd["prep"]: sd["prep"](ctx)
        ctx.add_init_script("(function(){var si=window.setInterval;window.setInterval=function(f,t){return t===8000?0:si.apply(window,arguments)}})()")   # o destaque não roda sozinho: capturas comparáveis
        if new and not sd["guest"]: ctx.add_init_script(AUTH)
        pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        try:
            sd["fn"](pg, st, new, prof)
        except Exception as e:
            print("  erro", "nova" if new else "atual", repr(e)[:160])
        try: pg.add_style_tag(content='.gf-d-sk,.fp-d-sk{animation:none!important}')
        except Exception: pass
        try: pg.wait_for_function("(function(){var v=innerHeight,w=innerWidth;return [...document.images].every(function(i){var b=i.getBoundingClientRect();if(b.bottom<0||b.top>v||b.right<0||b.left>w||!b.width)return true;return i.complete&&i.naturalWidth>0})})()", timeout=8000)
        except Exception: print("  imagens por carregar", "nova" if new else "atual")
        pg.wait_for_timeout(300)
        dump_rects(pg, rects, new)
        try: texts[new] = pg.evaluate("document.body.innerText")
        except Exception: texts[new] = ''
        p = f"{S}/{name}-{prof}-{'new' if new else 'old'}.png"; pg.screenshot(path=p); paths[new] = p
        if new and errs: print("  consola:", errs[:2])
        ctx.close()
    if sd["ref"]:
        eng = os.environ.get("ENGINE", "chromium"); rp = os.path.join(os.path.dirname(os.path.abspath(__file__)), "refs", eng, f"{name}-{prof}.png")
        if not os.path.exists(rp):
            os.makedirs(f"{S}/refs-novas/{eng}", exist_ok=True); import shutil; shutil.copy(paths[True], f"{S}/refs-novas/{eng}/{name}-{prof}.png"); print("  REFERÊNCIA NOVA (sem comparação)", name, prof); return 0.0, False
        pct, sz = compare(rp, paths[True], f"{S}/lado-a-lado-{name}-{prof}.png"); return round(float(pct), 2), sz
    def lines(t): return [re.sub(r"\s+", " ", x).strip() for x in t.split("\n") if x.strip()]
    a, b2 = lines(texts[False]), lines(texts[True])
    only_old = [x for x in a if x not in b2]; only_new = [x for x in b2 if x not in a]
    if only_old or only_new: print("  TEXTO só na atual:", only_old[:6], "| só na nova:", only_new[:6])
    diff_rects(rects, name, prof)
    pct, sz = compare(paths[False], paths[True], f"{S}/lado-a-lado-{name}-{prof}.png")
    return round(float(pct), 2), sz

if __name__ == "__main__":
    res = {}
    with sync_playwright() as p:
        b = getattr(p, os.environ.get("ENGINE", "chromium")).launch()
        for name in STATES:
            if ONLY and name not in ONLY: continue
            for prof in PROFS:
                if STATES[name]["profs"] and prof not in STATES[name]["profs"]: continue
                try: pct, sz = run_one(b, name, prof)
                except Exception as e: print(name, prof, "FALHA", repr(e)[:200]); continue
                res[f"{name}|{prof}"] = pct; print(f"{name:34s} {prof:8s} {pct:6.2f}%" + ("  (tamanhos diferentes)" if sz else ""), flush=True)
        b.close()
    json.dump(res, open(f"{S}/estados.json", "w"), indent=1)
