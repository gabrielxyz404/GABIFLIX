"""Telemóvel: entre a imagem do destaque e o texto não fica um buraco, haja ou não um filme a meio. Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 inicio_imagem.py"""
import os, sys
from playwright.sync_api import sync_playwright
import mocks
from common import PROFILES, NATIVE_JS, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); EXE = os.environ.get("CHROME_EXE", ""); bad = []
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    for w, h in ((412, 893), (360, 640), (384, 824)):
        gaps = []
        for n in (0, 1):
            st = mocks.State(); st.lib = [mocks.lib_item("tt0816692", "Interstellar", "movie", 5)] * n
            c = b.new_context(**{**PROFILES["phone"], "viewport": {"width": w, "height": h}, "locale": "pt-PT", "service_workers": "block"}); c.add_init_script(NATIVE_JS); mocks.install(c, st)
            c.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
            pg = c.new_page(); pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-ini-hero:not(.is-loading) .fp-ini-bg", timeout=30000)
            if n: pg.wait_for_selector(".fp-ini-nowrow", timeout=20000)
            pg.wait_for_timeout(900)
            gaps.append(pg.evaluate("(()=>{const q=s=>document.querySelector('.fp-ini-slide:not(.is-next) '+s).getBoundingClientRect();return [Math.round(q('.fp-ini-title').top-q('.fp-ini-bg').bottom),Math.round(q('.fp-ini-bg').width),Math.round(q('.fp-ini-bg').bottom-q('.fp-ini-panel').bottom),Math.round(q('.fp-ini-bg').top-document.querySelector('.fp-ini-svcs').getBoundingClientRect().bottom)]})()")); c.close()
        ok = all(g[0] <= 24 and g[1] == w and g[2] <= 0 and g[3] <= 24 for g in gaps); print("OK   " if ok else "FALHA", f"{w}x{h}: a imagem começa junto aos serviços e desce por trás do título até aos botões, sem e com um filme a meio", gaps, flush=True)
        if not ok: bad.append(w)
    b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
