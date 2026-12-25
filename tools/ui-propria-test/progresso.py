"""Selo de progresso nas capas (versão «Selo com anel»): Mais tarde e Continuar a ver, só séries. Ponte, conta e addons de mentira.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 [BASE_OLD=...] python3 progresso.py"""
import base64, copy, os, sys, zlib
sys.path.insert(0, os.path.dirname(__file__))
import mocks, common
from playwright.sync_api import sync_playwright

OUT = os.environ.get("OUT", "/tmp/out"); ENGINE = os.environ.get("ENGINE", "chromium"); BASE = common.BASE; OLD = os.environ.get("BASE_OLD", "")
os.makedirs(OUT, exist_ok=True)
IDS = ["tt0944947:%d:%d" % (s, e) for s in (1, 2) for e in (1, 2, 3)]
fails = []
def check(n, ok, x=""):
    print(("ok   " if ok else "FALHA") + " " + n + ("" if ok else "  " + str(x)[:300]))
    if not ok: fails.append(n)

def vistos(n):
    b = bytes([sum(1 << i for i in range(n))])
    return "%s:%d:%s" % (IDS[-1], len(IDS), base64.b64encode(zlib.compress(b)).decode())

def serie(i, name, seen, vid=None, off=0):
    it = mocks.lib_item(i, name, "series", 3, vid=vid, off=off, dur=3000000 if off else 0)
    if seen: it["state"]["watched"] = vistos(seen)
    return it

def state():
    st = mocks.State()
    st.lib = [serie("tt0944947", "Série de Teste", 1, "tt0944947:1:2", 600000), serie("tt0000301", "Vista Toda", 6, "tt0944947:2:3"),
              serie("tt0000302", "Por Começar", 0), mocks.lib_item("tt0816692", "Interstellar", "movie", 1), serie("tt0000303", "Sem Lista", 0)]
    return st

_meta = mocks.meta
def meta_sem(t, i):   # uma série cuja ficha não traz episódios
    m = _meta(t, i)
    if i == "tt0000303": m["videos"] = []
    return m
mocks.meta = meta_sem

def ctx_for(b, prof="phone", w=412):
    kw = dict(common.PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    if prof == "phone": kw["viewport"] = {"width": w, "height": 892}
    ctx = b.new_context(**kw)
    ctx.add_init_script("localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'',subLang:'pt',appLang:'auto'}]));")
    if prof == "phone": ctx.add_init_script(common.NATIVE_JS)
    st = state(); mocks.install(ctx, st)
    asked = []
    ctx.on("request", lambda r: asked.append(r.url) if "/meta/series/" in r.url else None)
    return ctx, st, asked

def go(pg, base, h, sel, wait=2000):
    pg.goto(base + "/ui/index.html" + h); pg.wait_for_selector(sel, timeout=20000); pg.wait_for_timeout(wait)

def selo(pg, sel, i):
    return pg.evaluate("([s,i])=>{const e=document.querySelector(s.replace('ID',i)+' .fp-prog');return e?[e.textContent,e.classList.contains('is-done')]:null}", [sel, i])

def run():
    with sync_playwright() as p:
        exe = os.environ.get("CHROME_EXE")
        b = getattr(p, ENGINE).launch(**({"executable_path": exe, "args": ["--no-sandbox"]} if exe else {}))
        errs = []
        row, fila, carrossel = "[data-fp=mt-row][data-id=ID]", "[data-fp=continue][data-id=ID]", "[data-fp=now][data-id=ID]"   # no telemóvel o Continuar a ver do Início é o carrossel
        for prof, w in (("phone", 412), ("phone", 360), ("mac", 0)):
            tag = ("tel%d" % w) if prof == "phone" else "mac"
            cw = carrossel if prof == "phone" else fila
            if OLD and w != 360:
                ctx, st, _ = ctx_for(b, prof, w or 412); pg = ctx.new_page()
                go(pg, OLD, "#/library", row.replace("ID", "tt0944947")); pg.screenshot(path=OUT + "/maistarde-%s-antes.png" % tag)
                go(pg, OLD, "#/", fila.replace("ID", "tt0944947")); pg.locator(".fp-ini-cw").scroll_into_view_if_needed(); pg.wait_for_timeout(700); pg.screenshot(path=OUT + "/inicio-%s-antes.png" % tag); ctx.close()
            ctx, st, asked = ctx_for(b, prof, w or 412); pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
            go(pg, BASE, "#/library", row.replace("ID", "tt0944947"), 2500); pg.screenshot(path=OUT + "/maistarde-%s-depois.png" % tag)
            s = {i: selo(pg, row, i) for i in ("tt0944947", "tt0000301", "tt0000302", "tt0000303", "tt0816692")}
            check(tag + ": a meio «1/3», toda vista «Vista», por começar «0/3»", s["tt0944947"] == ["1/3", False] and s["tt0000301"] == ["Vista", True] and s["tt0000302"] == ["0/3", False], s)
            check(tag + ": filme e série sem lista ficam sem selo", s["tt0816692"] is None and s["tt0000303"] is None, s)
            sub = pg.inner_text(row.replace("ID", "tt0944947") + " .fp-mt-sub")
            check(tag + ": por baixo do nome «Série · T1»", sub == "Série · T1", sub)
            if prof == "phone":
                over = pg.evaluate("""()=>[...document.querySelectorAll('[data-fp=mt-row]')].filter(r=>{const a=r.querySelector('.fp-prog'),m=r.querySelector('.fp-mt-more');if(!a||!m)return false;
                  const x=a.getBoundingClientRect(),c=m.getBoundingClientRect(),cx=c.x+c.width/2;return x.right>cx-15}).length""")
                check(tag + ": o selo não toca no «…»", over == 0, over)
            check(tag + ": um pedido por série, no máximo", len(asked) == len(set(asked)), asked)
            go(pg, BASE, "#/", cw.replace("ID", "tt0944947"))
            if prof == "mac": pg.locator(".fp-ini-cw").scroll_into_view_if_needed()
            pg.wait_for_timeout(900); pg.screenshot(path=OUT + "/inicio-%s-depois.png" % tag)
            check(tag + ": Continuar a ver com selo", selo(pg, cw, "tt0944947") == ["1/3", False], selo(pg, cw, "tt0944947"))
            go(pg, BASE, "#/detail/series/tt0944947", "[data-fp=season-mark]"); pg.click("[data-fp=season-mark]"); pg.wait_for_selector("[data-fp=season-undo]"); pg.wait_for_timeout(600)
            pg.evaluate("location.hash='#/library'"); pg.wait_for_selector(row.replace("ID", "tt0944947")); pg.wait_for_timeout(1500)
            check(tag + ": marcada a temporada, o selo passa logo à T2", selo(pg, row, "tt0944947") == ["0/3", False] and "T2" in pg.inner_text(row.replace("ID", "tt0944947")), selo(pg, row, "tt0944947"))
            ctx.close()
        check("sem erros de JavaScript", not errs, errs)
        b.close()
    print("FALHAS:", fails if fails else "nenhuma"); sys.exit(1 if fails else 0)
run()
