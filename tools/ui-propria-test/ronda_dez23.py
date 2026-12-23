"""Ronda 23/dez: Transferências no menu (não na barra), «Fundo preto puro», «Marcar temporada como vista» e pesquisa por ator. Ponte, conta e addons de mentira.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 [BASE_OLD=http://localhost:8098] python3 ronda_dez23.py"""
import json, os, sys
sys.path.insert(0, os.path.dirname(__file__))
import mocks, common
from playwright.sync_api import sync_playwright

OUT = os.environ.get("OUT", "/tmp/out"); ENGINE = os.environ.get("ENGINE", "chromium"); BASE = common.BASE; OLD = os.environ.get("BASE_OLD", "")
os.makedirs(OUT, exist_ok=True)
SERIES, S = "tt0944947", "tt0944947:"
fails = []
def check(n, ok, x=""):
    print(("ok   " if ok else "FALHA") + " " + n + ("" if ok else "  " + str(x)[:300]))
    if not ok: fails.append(n)

DL = """window.__dl=[];var F={playSession:function(){},playSessionX:function(){},dl:function(j){window.__dl.push(JSON.parse(j))},version:function(){return 6},transferencias:function(){return true}};window.FramePlayNative=window.GabiFlixNative=F;"""
PREP = """localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));
localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'',subLang:'pt',appLang:'auto'}]));"""
ITEM = {"id": "x1", "profile": "p1", "type": "movie", "metaId": "tt0816692", "videoId": "tt0816692", "name": "Interstellar", "season": -1, "episode": -1, "state": "a_baixar", "reason": "", "done": 1 << 30, "total": 3 << 30, "size": 3 << 30, "created": 1, "quality": "normal",
        "poster": "https://images.metahub.space/poster/medium/tt0816692/img"}

def ctx_for(b, prof="phone", dl=False, st=None):
    # fotos do TMDB de mentira (o apanha-tudo dos mocks responde 204)
    kw = dict(common.PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    if prof == "phone": kw["viewport"] = {"width": 412, "height": 892}
    ctx = b.new_context(**kw); ctx.add_init_script(PREP)
    if dl: ctx.add_init_script(DL)
    elif prof == "phone": ctx.add_init_script(common.NATIVE_JS)
    st = st or mocks.State(); mocks.install(ctx, st)
    ctx.route("https://image.tmdb.org/**", lambda r: r.fulfill(status=200, content_type="image/png", body=mocks.image_bytes(r.request.url)))
    return ctx, st

def page_for(ctx, errs):
    pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200])); return pg

def go(pg, base, h, sel, wait=1200):
    pg.goto(base + "/ui/index.html" + h); pg.wait_for_selector(sel, timeout=20000); pg.wait_for_timeout(wait)

def shot(pg, name): pg.screenshot(path=OUT + "/" + name + ".png")
def push(pg): pg.evaluate("s=>window.gfDownloads&&window.gfDownloads(s)", {"free": 100 << 30, "items": [ITEM]}); pg.wait_for_timeout(300)

def abre_menu(pg): pg.locator(".fp-ini-menubtn:visible, .fp-top-menu:visible").first.click(); pg.wait_for_timeout(700)

def transferencias(b, errs):
    for base, tag in ([(OLD, "antes")] if OLD else []) + [(BASE, "depois")]:
        ctx, st = ctx_for(b, dl=True); pg = page_for(ctx, errs)
        go(pg, base, "#/", ".fp-bnav .fp-tab", 2500); push(pg); shot(pg, "1-transferencias-tel-inicio-" + tag)
        tabs = pg.locator(".fp-bnav .fp-tab").count()
        abre_menu(pg); shot(pg, "1-transferencias-tel-menu-" + tag)
        if tag == "depois":
            check("barra de baixo com 3 separadores", tabs == 3, tabs)
            check("menu: entrada Transferências e quantas estão a decorrer", pg.locator("[data-fp=menu-downloads]").count() == 1 and "1 a transferir" in " ".join(pg.inner_text(".fp-mv-a:visible").split()), pg.inner_text(".fp-mv-a:visible"))
            pg.click("[data-fp=menu-downloads]"); pg.wait_for_selector("[data-fp=dl-page]"); push(pg)
            check("Transferências: nome no topo, sem título repetido", pg.inner_text(".fp-top").strip().endswith("Transferências") and pg.locator(".fp-dl-h").count() == 0, pg.inner_text(".fp-top"))
            check("Transferências: seta de voltar e barra de baixo", pg.is_visible(".fp-top-back") and pg.is_visible(".fp-bnav") and pg.locator(".fp-tab.selected").count() == 0)
            shot(pg, "1-transferencias-tel-pagina-depois")
            pg.click(".fp-top-back"); pg.wait_for_timeout(600); check("voltar sai das Transferências", not pg.evaluate("location.hash").startswith("#/transferencias"), pg.evaluate("location.hash"))
        go(pg, base, "#/settings", ".fp-sa-tabs"); shot(pg, "1-transferencias-tel-definicoes-" + tag)
        if tag == "depois":
            pg.click("[data-fp=set-downloads]"); pg.wait_for_timeout(500); check("Definições leva às Transferências", pg.evaluate("location.hash") == "#/transferencias")
            go(pg, base, "?gfoff=1#/", "[data-fp=dl-page]"); push(pg)
            check("sem rede: cai nas Transferências, com seta e sem separadores mortos", pg.is_visible(".fp-top-back") and not pg.is_visible(".fp-bnav"))
            shot(pg, "1-transferencias-tel-sem-rede-depois")
            pg.click(".fp-top-back"); pg.wait_for_timeout(600); check("sem rede: a seta vai a «Quem está a ver?»", pg.evaluate("location.hash") == "#/perfis", pg.evaluate("location.hash"))
            pg.click(".fp-pf-card"); pg.wait_for_selector("[data-fp=dl-page]", timeout=8000); check("sem rede: e volta às transferências", True)
        ctx.close()
    for prof in ("phone", "mac"):   # sem transferências (app sem a ponte, Mac): nada em lado nenhum
        ctx, st = ctx_for(b, prof); pg = page_for(ctx, errs)
        go(pg, BASE, "#/settings", ".fp-sa-tabs"); n = pg.locator("[data-fp=set-downloads]").count()
        go(pg, BASE, "#/", "body", 2500); abre_menu(pg)
        check(prof + " sem transferências: nem menu nem definições", n == 0 and pg.locator("[data-fp=menu-downloads]").count() == 0)
        ctx.close()

BG = "()=>{const c=e=>getComputedStyle(e).backgroundColor;return[c(document.documentElement),c(document.body)]}"
def pixel(pg, x, y):
    import io
    from PIL import Image
    return Image.open(io.BytesIO(pg.screenshot(scale="css"))).convert("RGB").getpixel((x, y))

def amoled(b, errs):
    pages = [("inicio", "#/", ".fp-ini-hero", 2500), ("ficha", "#/detail/series/" + SERIES, "[data-fp=play]", 2000), ("servico", "#/servico/netflix", ".fp-svcpage", 3000),
             ("maistarde", "#/library", ".fp-mt-head", 1500), ("pesquisa", "#/search", ".fp-s", 1000), ("definicoes", "#/settings?sec=interface", "[data-fp=set-lingua]", 800)]
    for prof in ("phone", "mac"):
        tag = "tel" if prof == "phone" else "mac"
        ctx, st = ctx_for(b, prof); pg = page_for(ctx, errs)
        go(pg, BASE, "#/settings?sec=interface", "[data-fp=set-amoled]")
        check(tag + ": desligado de origem", not pg.evaluate("document.documentElement.hasAttribute('data-fp-amoled')") and pg.get_attribute("[data-fp=amoled-0]", "aria-checked") == "true")
        for n, h, sel, w in pages: go(pg, BASE, h, sel, w); shot(pg, "3-amoled-%s-%s-antes" % (tag, n))
        go(pg, BASE, "#/settings?sec=interface", "[data-fp=set-amoled]"); pg.click("[data-fp=amoled-1]")
        check(tag + ": liga sem recarregar", pg.evaluate(BG)[1] == "rgb(0, 0, 0)" or pg.evaluate(BG)[0] == "rgb(0, 0, 0)", pg.evaluate(BG))
        pg.add_init_script("new MutationObserver(function(m,o){if(document.body){window.__early=document.documentElement.hasAttribute('data-fp-amoled');o.disconnect()}}).observe(document,{childList:true,subtree:true})")
        for n, h, sel, w in pages:
            go(pg, BASE, h, sel, w); pg.reload(); pg.wait_for_selector(sel, timeout=20000); pg.wait_for_timeout(w); shot(pg, "3-amoled-%s-%s-depois" % (tag, n))
            vw = pg.viewport_size["width"]; px = pixel(pg, 2, pg.viewport_size["height"] - 130 if prof == "phone" else pg.viewport_size["height"] - 4)
            check("%s %s: fundo preto puro" % (tag, n), max(px) <= (6 if n == "ficha" else 0), (px, pg.evaluate(BG)))   # na ficha a imagem transparece um nada no degradê
        check(tag + ": aplicado antes do primeiro desenho", pg.evaluate("window.__early") is True)
        go(pg, BASE, "#/settings?sec=interface", "[data-fp=set-amoled]"); pg.click("[data-fp=amoled-0]")
        check(tag + ": desliga e a cor de sempre volta", pg.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--fp-bg').trim()") == "#0B0B0F")
        ctx.close()

_meta, _search = mocks.meta, mocks.search_metas
def meta_futuro(t, i):
    m = _meta(t, i)
    if i == SERIES: m["videos"] = m["videos"] + [{"id": S + "2:4", "season": 2, "episode": 4, "number": 4, "title": "Ainda não estreou", "released": "2099-01-01T00:00:00.000Z"}]
    return m

def item(st): return [x for x in st.lib if x["_id"] == SERIES][0]["state"]

def temporada(b, errs):
    mocks.meta = meta_futuro
    for prof in ("phone", "mac"):
        tag = "tel" if prof == "phone" else "mac"
        if OLD:
            ctx, st = ctx_for(b, prof); pg = page_for(ctx, errs); go(pg, OLD, "#/detail/series/" + SERIES, "[data-fp=episode]", 2000)
            pg.evaluate("document.querySelector('.fp-d-seasons').scrollIntoView({block:'start'});scrollBy(0,-90)"); pg.wait_for_timeout(500); shot(pg, "4-temporada-%s-antes" % tag); ctx.close()
        ctx, st = ctx_for(b, prof); pg = page_for(ctx, errs); go(pg, BASE, "#/detail/series/" + SERIES, "[data-fp=season-mark]", 2000)
        if pg.locator("[data-fp=season].is-active").inner_text().strip() != "Temporada 1": pg.locator("[data-fp=season]").first.click(); pg.wait_for_timeout(500)
        def view(n):
            pg.evaluate("document.querySelector('.fp-d-seasons').scrollIntoView({block:'start'});scrollBy(0,-90)"); pg.wait_for_timeout(700); shot(pg, "4-temporada-%s-%s" % (tag, n))
        view("depois-1-botao")
        check(tag + ": botão «Marcar temporada como vista»", "Marcar temporada como vista" in pg.inner_text("[data-fp=season-mark]"))
        st.puts.clear(); pg.click("[data-fp=season-mark]"); pg.wait_for_selector("[data-fp=season-undo]"); pg.wait_for_timeout(800); view("depois-2-marcada")
        s = item(st)
        check(tag + ": uma só gravação", len(st.puts) == 1, len(st.puts))
        check(tag + ": Continuar a ver passa a T2 E1", s["video_id"] == S + "2:1" and s["timeOffset"] == 1, s)
        check(tag + ": os 3 episódios ficam «Visto» e o botão passa a desmarcar", pg.locator(".fp-d-ep-seen").count() == 3 and "Desmarcar temporada" in pg.inner_text("[data-fp=season-mark]"), pg.locator(".fp-d-ep-seen").count())
        pg.click("[data-fp=season-undo-btn]"); pg.wait_for_timeout(1200); s = item(st)
        check(tag + ": «Anular» repõe o ponto onde estava", s["video_id"] == S + "1:2" and s["timeOffset"] == 600000 and pg.locator(".fp-d-ep-seen").count() == 0, (s, pg.locator(".fp-d-ep-seen").count()))
        # temporada com um episódio por estrear: esse não se marca
        pg.locator("[data-fp=season]").nth(1).click(); pg.wait_for_timeout(500); pg.click("[data-fp=season-mark]"); pg.wait_for_selector("[data-fp=season-undo]"); pg.wait_for_timeout(1000)
        check(tag + ": o episódio por estrear não fica visto", pg.locator(".fp-d-ep-seen").count() == 3 and pg.locator("[data-fp=episode]").count() == 4, pg.locator(".fp-d-ep-seen").count())
        check(tag + ": a meio de outra temporada, o ponto não se mexe", item(st)["video_id"] == S + "1:2" and item(st)["timeOffset"] == 600000, item(st))
        pg.click("[data-fp=season-mark]"); pg.wait_for_timeout(1500)
        check(tag + ": desmarcar limpa os vistos", pg.locator(".fp-d-ep-seen").count() == 0 and "Marcar temporada" in pg.inner_text("[data-fp=season-mark]"))
        ctx.close()
    mocks.meta = _meta

FX = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures-pessoa.json"), encoding="utf-8"))   # respostas reais do addon TMDB (dez/2026), encurtadas
def tmdb_for(st, movie, series):
    for l in ("pt-PT", "pt-BR", "en-US"): st.tmdb[l + ":movie"] = movie; st.tmdb[l + ":series"] = series

def busca(pg, base, q, sel=".fp-s-item"):
    go(pg, base, "#/search?search=" + q, sel, 3000)

def ator(b, errs):
    for prof in ("phone", "mac"):
        tag = "tel" if prof == "phone" else "mac"
        if OLD:
            ctx, st = ctx_for(b, prof); tmdb_for(st, FX["movie"], FX["series"]); pg = page_for(ctx, errs); busca(pg, OLD, "pedro%20pascal"); shot(pg, "2-ator-%s-antes" % tag); ctx.close()
        ctx, st = ctx_for(b, prof); tmdb_for(st, FX["movie"] + FX["pascal_titulos"], FX["series"]); pg = page_for(ctx, errs)
        nomes = lambda s: pg.eval_on_selector_all(s + " .fp-s-name", "l=>l.map(e=>e.textContent)")
        y = lambda s: pg.evaluate("s=>{const e=document.querySelector(s);return e&&!e.hidden?e.getBoundingClientRect().top:null}", s)
        mocks.search_metas = lambda t, q: []   # o Cinemeta de mentira devolve sempre os mesmos títulos, o que não acontece na app real
        busca(pg, BASE, "pedro%20pascal"); shot(pg, "2-ator-%s-depois" % tag)
        sec = nomes(".fp-s-grid-who")
        check(tag + ": secção «Com Pedro Pascal» com filmes e séries", "Com Pedro Pascal" in pg.inner_text("[data-fp=search-person]") and "Gladiador II" in sec and "The Last of Us" in sec and "Biblioteca Pascal" not in sec, sec)
        check(tag + ": foto do ator", pg.locator(".fp-s-person-av img").count() == 1)
        check(tag + ": termo que é pessoa: a secção vem primeiro", y("[data-fp=search-person]") < (y(".fp-s-grid:not(.fp-s-grid-who)") or 1e9))
        check(tag + ": sem repetidos entre as duas grelhas", not set(sec) & set(nomes(".fp-s-grid:not(.fp-s-grid-who)")), sec)
        pg.click("[data-fp=search-filter-series]"); pg.wait_for_timeout(500); s2 = nomes(".fp-s-grid-who")
        check(tag + ": o filtro Séries também filtra a secção", "The Last of Us" in s2 and "Gladiador II" not in s2, s2); pg.click("[data-fp=search-filter-series]")
        tmdb_for(st, FX["pascal_titulos"] + FX["movie"], FX["series"]); busca(pg, BASE, "pascal"); shot(pg, "2-ator-%s-apelido" % tag)
        g = nomes(".fp-s-grid:not(.fp-s-grid-who)")
        check(tag + ": só o apelido: o que vem pelo ator não se mistura com os títulos", all("Pascal" in x for x in g) and "The Last of Us" in nomes(".fp-s-grid-who"), g)
        check(tag + ": só o apelido: títulos com o nome primeiro, secção depois", "Pascal" in nomes(".fp-s-grid:not(.fp-s-grid-who)")[:2] and y(".fp-s-grid:not(.fp-s-grid-who)") < y("[data-fp=search-person]") and "Com Pedro Pascal" in pg.inner_text("[data-fp=search-person]"), nomes(".fp-s-grid:not(.fp-s-grid-who)"))
        tmdb_for(st, FX["besta"], []); busca(pg, BASE, "a%20besta")
        check(tag + ": termo que não é pessoa: sem secção", y("[data-fp=search-person]") is None and pg.locator(".fp-s-grid-who .fp-s-item").count() == 0)
        mocks.search_metas = _search
        st.tmdb_fail = True; busca(pg, BASE, "interstellar")
        check(tag + ": addon em erro: pesquisa como antes", pg.locator(".fp-s-item").count() > 0 and y("[data-fp=search-person]") is None); st.tmdb_fail = False
        go(pg, BASE, "#/detail/movie/tt0816692", "[data-fp=play]", 2000)
        if prof == "phone": pg.click("[data-fp=tab-cast]"); pg.wait_for_timeout(600)
        else: pg.evaluate("document.querySelector('[data-fp=cast]').scrollIntoView({block:'center'})"); pg.wait_for_timeout(700)
        shot(pg, "2-ator-%s-elenco" % tag); pg.locator("[data-fp=cast]").first.click(); pg.wait_for_timeout(1500)
        check(tag + ": tocar num ator do Elenco abre a pesquisa pelo nome", pg.evaluate("location.hash") == "#/search?search=Matthew+McConaughey", pg.evaluate("location.hash"))
        ctx.close()

PARTES = {"transferencias": transferencias, "ator": ator, "amoled": amoled, "temporada": temporada}

def run():
    with sync_playwright() as p:
        exe = os.environ.get("CHROME_EXE")
        b = getattr(p, ENGINE).launch(**({"executable_path": exe, "args": ["--no-sandbox"]} if exe else {}))
        errs = []
        for n, f in PARTES.items():
            if os.environ.get("SO") and n not in os.environ["SO"].split(","): continue
            f(b, errs)
        check("sem erros de JavaScript", not errs, errs)
        b.close()
    print("FALHAS:", fails if fails else "nenhuma"); sys.exit(1 if fails else 0)
run()
