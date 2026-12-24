"""«Surpresa» no Início (telemóvel 412x915 e 360x640, Mac 1440x900): o botão, o resultado, «Outra» sem repetir nem sugerir o que já se viu, Mais tarde,
Trailer só quando há, Voltar/Esc, poucos pedidos, falha de rede com «Tentar de novo», perfil sem histórico e sem botão no modo offline. Só dados inventados.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 surpresa.py"""
import json, os, re, sys
from playwright.sync_api import sync_playwright
import common, mocks

ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/out"); BASE = os.environ.get("BASE", "http://localhost:8099")
WATCHED = {"tt0816692", "tt0944947"}; SAVED = "tt0000009"
fails = []

def check(name, ok, info=""):
    if not ok: fails.append(name)
    print(("OK   " if ok else "FALHA"), name, str(info)[:200], flush=True)

def meta_of(type_, id_):
    m = mocks.meta(type_, "tt0816692" if type_ == "movie" else "tt0944947")
    n = int(id_[2:])
    m.update(id=id_, imdb_id=id_, name="Título %d" % n, genres=["Drama"], genre=["Drama"], cast=["Ator 1"], director=["Realizador 1"], released="2020-01-01T00:00:00.000Z", runtime="108 min", releaseInfo="2020", videos=[])
    if n % 2: m["trailerStreams"] = [{"title": "Trailer", "ytId": "abc123XYZ"}]
    return m

def run(b, prof, size=None, lib=None, fail=None, query=""):
    st = mocks.State()
    if lib is not None: st.lib = lib
    else: st.lib = st.lib + [mocks.lib_item(SAVED, "Título 9", "movie", 5, off=0)]
    ctx, st = common.new_ctx(b, prof, st=st)
    def cine(r):
        m = re.match(r".*/meta/(\w+)/(tt\d+)\.json", r.request.url)
        if fail and fail["on"] and "/top" in r.request.url and "/catalog/" in r.request.url: return r.fulfill(status=500, headers=mocks.CORS, body="erro")
        if not m: return r.fallback()
        r.fulfill(status=200, headers=mocks.CORS, content_type="application/json", body=json.dumps({"meta": meta_of(m.group(1), m.group(2))}))
    ctx.route(mocks.CINEMETA + "/**", cine)
    ctx.add_init_script("localStorage.setItem('authKey','x');window.__opened=[];window.open=function(u){window.__opened.push(String(u));return null}")
    from ficha_mac import AUTH
    ctx.add_init_script(AUTH)
    pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    if size: pg.set_viewport_size(size)
    reqs = []; pg.on("request", lambda r: reqs.append(r.url) if "v3-cinemeta" in r.url and ("/meta/" in r.url or "/catalog/" in r.url) else None)
    pg.goto(BASE + "/ui/index.html" + query + "#/")
    pg.wait_for_selector("#view > *" if query else "[data-fp=ini-top]", timeout=20000); pg.wait_for_timeout(2000)
    return ctx, st, pg, errs, reqs

def name_of(pg):
    pg.wait_for_selector("[data-fp=surpresa-nome]", timeout=15000)
    return pg.inner_text("[data-fp=surpresa-nome]")

def inside(pg):
    return pg.evaluate("""[...document.querySelectorAll('.fp-sur-btn')].every(b=>{var r=b.getBoundingClientRect();return r.height>=44&&r.top>=0&&r.left>=0&&r.right<=innerWidth+1&&r.bottom<=innerHeight+1&&b.scrollWidth<=b.clientWidth+1})""")

def main():
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        for prof in ("phone", "mac"):
            ctx, st, pg, errs, reqs = run(b, prof)
            check(prof + " botão no Início", pg.locator("[data-fp=ini-surpresa]").is_visible())
            pg.locator("[data-fp=ini-surpresa]").scroll_into_view_if_needed(); pg.screenshot(path=f"{OUT}/{ENGINE}-{prof}-botao.png")
            reqs.clear(); pg.click("[data-fp=ini-surpresa]")
            n = name_of(pg); pg.wait_for_timeout(700); pg.screenshot(path=f"{OUT}/{ENGINE}-{prof}-resultado.png")
            check(prof + " 1.º toque: no máximo 14 pedidos ao Cinemeta", len(reqs) <= 14, len(reqs))
            check(prof + " botões todos no ecrã", inside(pg))
            names = [n]; extra = []
            for i in range(6):
                reqs.clear(); pg.click("[data-fp=surpresa-outra]"); pg.wait_for_selector("[data-fp=surpresa-skel]", state="detached", timeout=15000)
                names.append(name_of(pg)); extra.append(len(reqs))
                yt = pg.locator("[data-fp=surpresa-trailer]").count()
                num = re.search(r"Título (\d+)$", names[-1])
                if num: check(prof + " Trailer só quando há", yt == int(num.group(1)) % 2, (names[-1], yt))
            check(prof + " «Outra» não repete", len(set(names)) == len(names), names)
            check(prof + " nunca sai o já visto", not ({"Interstellar", "Série de Teste"} & set(names)), names)
            check(prof + " «Outra»: no máximo 1 pedido", max(extra) <= 1, extra)
            before = len(st.puts); pg.click("[data-fp=surpresa-tarde]"); pg.wait_for_timeout(600)
            check(prof + " Mais tarde grava", len(st.puts) > before and pg.get_attribute("[data-fp=surpresa-tarde]", "aria-pressed") in ("true", "false"), len(st.puts))
            if prof == "phone":
                check("phone Voltar fecha", pg.evaluate("gfBack()") is True and pg.locator("[data-fp=surpresa]").count() == 0)
            else:
                pg.keyboard.press("Escape"); check("mac Esc fecha", pg.locator("[data-fp=surpresa]").count() == 0)
            pg.click("[data-fp=ini-surpresa]"); name_of(pg); pg.click("[data-fp=surpresa-ver]"); pg.wait_for_timeout(500)
            check(prof + " Ver abre a ficha", "#/detail/" in pg.url and pg.locator("[data-fp=surpresa]").count() == 0, pg.url)
            check(prof + " sem erros", not errs, errs[:3]); ctx.close()

        ctx, st, pg, errs, reqs = run(b, "phone", size={"width": 360, "height": 640})
        pg.click("[data-fp=ini-surpresa]"); name_of(pg); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/{ENGINE}-phone360-resultado.png")
        check("360x640: botões todos no ecrã sem deslizar", inside(pg)); ctx.close()

        ctx, st, pg, errs, reqs = run(b, "phone", lib=[])
        pg.click("[data-fp=ini-surpresa]"); name_of(pg)
        check("sem histórico: diz que são populares", "Popular agora" in pg.inner_text("[data-fp=surpresa]")); ctx.close()

        fail = {"on": True}
        ctx, st, pg, errs, reqs = run(b, "phone", fail=fail)
        pg.evaluate("""(function(){window.__t=[];var t0=Date.now(),L=function(x){window.__t.push((Date.now()-t0)+' '+x)};
          function d(e){return e&&e.tagName?e.tagName+'.'+String(e.className).slice(0,40)+'['+(e.getAttribute&&e.getAttribute('data-fp'))+']':String(e)}
          ['pointerdown','pointerup','pointercancel','touchstart','touchend','click','mousedown'].forEach(function(n){document.addEventListener(n,function(e){L(n+' '+d(e.target)+' y='+Math.round(scrollY))},true)});
          window.addEventListener('hashchange',function(){L('hash '+location.hash)});
          new MutationObserver(function(m){m.forEach(function(r){[].forEach.call(r.addedNodes,function(n){if(n.nodeType===1&&/fp-sur|fp-ini|fp-sheet|fp-menu/.test(n.className))L('+ '+d(n))});[].forEach.call(r.removedNodes,function(n){if(n.nodeType===1&&/fp-sur|fp-ini|fp-sheet|fp-menu/.test(n.className))L('- '+d(n))})})}).observe(document.body,{childList:true,subtree:true})})()""")
        pg.click("[data-fp=ini-surpresa]")
        try: pg.wait_for_selector("[data-fp=surpresa-retry]", timeout=20000)
        except Exception:
            print("INFO sem «Tentar de novo»:", pg.evaluate("(function(){var s=document.querySelector('[data-fp=surpresa]');return [s?s.innerText.slice(0,200):null, scrollY, Object.keys(localStorage)]})()"), errs[:3], [u.split('/catalog/')[1] for u in reqs if '/catalog/' in u][-8:], pg.evaluate("window.__t.slice(0,60)"), pg.evaluate("(function(){var b=document.querySelector('[data-fp=ini-surpresa]');if(!b)return 'sem botao';var r=b.getBoundingClientRect(),h=document.elementFromPoint(r.left+r.width/2,r.top+r.height/2);return [Math.round(r.top),Math.round(r.height),innerHeight,h&&h.outerHTML.slice(0,120)]})()"), flush=True)
            pg.screenshot(path=f"{OUT}/{ENGINE}-phone-falha.png"); raise
        pg.screenshot(path=f"{OUT}/{ENGINE}-phone-falha.png")
        fail["on"] = False; pg.click("[data-fp=surpresa-retry]")
        check("falha de rede: «Tentar de novo» recupera", bool(name_of(pg))); ctx.close()

        ctx, st, pg, errs, reqs = run(b, "phone", query="?gfoff=1")
        check("modo offline: sem botão", pg.locator("[data-fp=ini-surpresa]").count() == 0); ctx.close()
        b.close()
    print("falhas:", fails); sys.exit(1 if fails else 0)

if __name__ == "__main__": main()
