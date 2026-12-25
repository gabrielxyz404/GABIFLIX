"""Voltar numa marca do Disney+ (ou noutro separador de um serviço) leva ao «Início» desse serviço, e só daí ao Início da app: pela seta e pelo Voltar do sistema (gfBack).
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 servico_voltar.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); EXE = os.environ.get("CHROME_EXE", ""); bad = []
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
    if not ok: bad.append(n)
TAB = "[location.hash,(document.querySelector('.fp-ctab.is-active')||{getAttribute(){}}).getAttribute('data-tab')||'',document.documentElement.getAttribute('data-fp-marca')||'',Math.round(scrollY)]"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
        pg = ctx.new_page(); errs = []; collect_errors(pg, errs); pg.goto(f"{BASE}/ui/index.html#/"); pg.wait_for_selector(".fp-ini-hero", timeout=30000)
        def abre(s, t):
            pg.evaluate("s=>location.hash='#/servico/'+s", s); pg.wait_for_selector(".fp-ctab", timeout=20000)
            pg.evaluate("t=>[].find.call(document.querySelectorAll('.fp-ctab'),e=>e.getAttribute('data-tab')===t).click()", t); pg.wait_for_timeout(700); pg.evaluate("scrollTo(0,300)"); pg.wait_for_timeout(200); return pg.evaluate(TAB)
        def seta():
            for s in (".fp-vd-back", ".fp-top-back", ".fp-back"):
                l = pg.locator(s).filter(visible=True)
                if l.count(): l.first.click(); return s
            pg.evaluate("FP.router.back()"); return "router"
        for modo in ("seta", "sistema"):
            volta = seta if modo == "seta" else (lambda: pg.evaluate("(()=>{const r=window.gfBack();if(r==='none')history.back();return r})()"))
            for s, t in (("disney", "Marvel"), ("disney", "Pixar"), ("disney", "Disney"), ("disney", "Star Wars"), ("disney", "National Geographic"), ("netflix", "Filmes")):
                a = abre(s, t); r = volta(); pg.wait_for_timeout(500); d = pg.evaluate(TAB)
                check(f"{prof}, {modo}: {t} volta ao Início do serviço", a[1] == t and d[0] == "#/servico/" + s and d[1] == "Início" and not d[2] and d[3] == 0, [a, r, d])
                volta(); pg.wait_for_timeout(700); h = pg.evaluate("location.hash"); check(f"{prof}, {modo}: do Início do serviço ({t}) volta à página inicial", h in ("#/", ""), h)
        check(prof + ": sem erros", not errs, errs[:2]); ctx.close()
    b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
