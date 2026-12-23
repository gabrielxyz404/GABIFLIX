"""«Ler capa»: o botão na pesquisa do telemóvel e o que a página faz com o que a câmara lê (ficha, «Qual destes é?», «Não reconheci»). Ponte, conta e addons de mentira.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 camara.py"""
import json, os, sys
sys.path.insert(0, os.path.dirname(__file__))
import mocks, common
from playwright.sync_api import sync_playwright

OUT = os.environ.get("OUT", "/tmp/out"); ENGINE = os.environ.get("ENGINE", "chromium"); BASE = common.BASE
os.makedirs(OUT, exist_ok=True)
fails = []
def check(n, ok, x=""):
    print(("ok   " if ok else "FALHA") + " " + n + ("" if ok else "  " + str(x)[:300]))
    if not ok: fails.append(n)

CAM = "window.__capa=[];var N=window.GabiFlixNative;N.temCapa=function(){return true};N.lerCapa=function(t){window.__capa.push(JSON.parse(t))};"

def ctx_for(b, prof="phone", w=412, cam=True):
    kw = dict(common.PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    if prof == "phone": kw["viewport"] = {"width": w, "height": 892}
    ctx = b.new_context(**kw)
    ctx.add_init_script("localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'',subLang:'pt',appLang:'auto'}]));")
    if prof == "phone":
        ctx.add_init_script(common.NATIVE_JS)
        if cam: ctx.add_init_script(CAM)
    mocks.install(ctx, mocks.State())
    return ctx

def read(pg, r, wait=2500):
    pg.evaluate("r=>window.gfCover(r)", r); pg.wait_for_timeout(wait)

def run():
    with sync_playwright() as p:
        exe = os.environ.get("CHROME_EXE")
        b = getattr(p, ENGINE).launch(**({"executable_path": exe, "args": ["--no-sandbox"]} if exe else {}))
        errs = []
        btn = "[data-fp=cover-open]"
        for prof, w, cam, tag in (("phone", 412, False, "sem-camara"), ("mac", 0, False, "mac")):
            ctx = ctx_for(b, prof, w or 412, cam); pg = ctx.new_page()
            pg.goto(BASE + "/ui/index.html#/search"); pg.wait_for_selector(".fp-s-idle", timeout=20000)
            check(tag + ": sem botão da câmara", pg.locator(btn).count() == 0); ctx.close()
        for w in (412, 360):
            tag = "tel%d" % w
            ctx = ctx_for(b, "phone", w); pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
            pg.goto(BASE + "/ui/index.html#/search"); pg.wait_for_selector(btn, timeout=20000); pg.wait_for_timeout(600)
            pg.screenshot(path=OUT + "/pesquisa-%s.png" % tag)
            box, b_ = pg.locator(".fp-search-bar").bounding_box(), pg.locator(btn).bounding_box()
            check(tag + ": botão dentro da caixa de pesquisa", b_["x"] >= box["x"] and b_["x"] + b_["width"] <= box["x"] + box["width"] + 1, (box, b_))
            pg.click(btn); c = pg.evaluate("window.__capa")
            check(tag + ": o botão abre a câmara, com os textos", len(c) == 1 and c[0]["title"] == "Ler capa" and c[0]["write"] == "Escrever o nome", c)

            read(pg, {"title": "INTERSTELLAR"})
            check(tag + ": um só título que bate bem abre a ficha", pg.evaluate("location.hash") == "#/detail/movie/tt0816692", pg.evaluate("location.hash"))
            pg.go_back(); pg.wait_for_timeout(700)
            check(tag + ": Voltar da ficha leva à pesquisa", pg.evaluate("location.hash").startswith("#/search"), pg.evaluate("location.hash"))
            read(pg, {"title": "INTERSTELAR"})
            check(tag + ": uma letra mal lida ainda abre", pg.evaluate("location.hash") == "#/detail/movie/tt0816692", pg.evaluate("location.hash"))
            pg.go_back(); pg.wait_for_timeout(500)

            read(pg, {"title": "INTER"})
            n = pg.locator("[data-fp=cover-choice]").count()
            check(tag + ": na dúvida mostra até 3 para escolher", pg.evaluate("location.hash") == "#/capa" and 1 <= n <= 3 and "Qual destes é?" in pg.inner_text(".fp-cv"), (n, pg.evaluate("location.hash")))
            pg.screenshot(path=OUT + "/qual-%s.png" % tag)
            pg.click("[data-fp=cover-none]"); check(tag + ": «Nenhum, tirar outra» reabre a câmara", len(pg.evaluate("window.__capa")) == 2)
            pg.locator("[data-fp=cover-choice]").first.click(); pg.wait_for_timeout(700)
            check(tag + ": escolher abre a ficha", pg.evaluate("location.hash").startswith("#/detail/"), pg.evaluate("location.hash"))

            read(pg, {"title": "ZZZ NOITE"})
            check(tag + ": sem nada parecido «Não reconheci a capa», com o que leu", "Não reconheci a capa" in pg.inner_text(".fp-cv") and pg.input_value("[data-fp=cover-name]") == "ZZZ NOITE", pg.inner_text(".fp-cv"))
            pg.screenshot(path=OUT + "/nao-reconheci-%s.png" % tag)
            read(pg, {"failed": True}, 800)
            check(tag + ": a câmara desistiu: mesmo ecrã, caixa vazia", pg.input_value("[data-fp=cover-name]") == "")
            pg.fill("[data-fp=cover-name]", "Interns"); pg.click("[data-fp=cover-search]"); pg.wait_for_timeout(800)
            check(tag + ": «Procurar pelo nome» pesquisa", pg.evaluate("location.hash") == "#/search?search=Interns", pg.evaluate("location.hash"))
            read(pg, {"write": True}, 800)
            check(tag + ": «Escrever o nome» foca a pesquisa", pg.evaluate("location.hash").startswith("#/search") and pg.evaluate("document.activeElement.getAttribute('data-fp')") == "search-input", pg.evaluate("location.hash"))
            ctx.close()
        check("sem erros de JavaScript", not errs, errs)
        b.close()
    print("FALHAS: " + (", ".join(fails) or "nenhuma")); sys.exit(1 if fails else 0)

run()
