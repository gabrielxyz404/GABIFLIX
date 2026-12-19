"""Login novo (v-login.js, css/login.css): logótipo FramePlay, linha «Os teus filmes e séries, num só sítio», campos com etiqueta, sem foco automático,
erros junto ao campo, estado «A entrar…», mosaico de capas sem desfoque. Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 login_nova.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium")
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
BF = "(function(){var o=[];[].forEach.call(document.querySelectorAll('.lg, .lg *'),function(e){var s=getComputedStyle(e),v=s.backdropFilter||s.webkitBackdropFilter;if(v&&v!=='none')o.push(e.className)});return o})()"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_selector(".lg [data-fp=login-email]", timeout=25000); pg.wait_for_timeout(1000)
        t = prof
        check(f"{t}: logótipo FramePlay e linha de apresentação", pg.get_attribute(".fp-login-wm", "aria-label") == "FramePlay" and pg.inner_text(".fp-login-wm") == "FramePlay" and pg.locator(".fp-intro-logo").count() == 0 and pg.inner_text(".lg-line") == "Os teus filmes e séries, num só sítio")
        check(f"{t}: campos com etiqueta ligada (for/id)", pg.evaluate("[].every.call(document.querySelectorAll('.lg-l'),function(l){return l.htmlFor&&document.getElementById(l.htmlFor)})") and pg.locator(".lg-l").count() == 3)
        check(f"{t}: sem foco automático", pg.evaluate("document.activeElement&&document.activeElement.tagName") not in ("INPUT",), pg.evaluate("document.activeElement.tagName"))
        check(f"{t}: mosaico de capas, sem desfoque e sem rolagem lateral", pg.locator(".lg-bg .lg-p").count() >= 1 and pg.evaluate(BF) == [] and pg.evaluate("document.documentElement.scrollWidth-innerWidth") <= 0, [pg.locator(".lg-bg .lg-p").count(), pg.evaluate(BF)])
        pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(200)
        errsv = pg.evaluate("[].map.call(document.querySelectorAll('.lg-f .lg-err:not([hidden])'),function(e){return e.textContent})")
        check(f"{t}: campos vazios dão erros junto a cada campo", len(errsv) == 2 and pg.get_attribute("[data-fp=login-email]", "aria-invalid") == "true", errsv)
        pg.fill("[data-fp=login-email]", "a@b.pt"); pg.wait_for_timeout(100)
        check(f"{t}: o erro some ao escrever", pg.locator(".lg-f .lg-err:not([hidden])").count() == 1)
        pg.fill("[data-fp=login-pass]", "errada"); pg.click("[data-fp=login-submit]"); pg.wait_for_selector("[data-fp=login-error]:not([hidden])", timeout=10000)
        check(f"{t}: erro de início de sessão inline em português, botão volta a «Entrar»", pg.inner_text("[data-fp=login-error]") == "E-mail ou palavra-passe errados." and pg.inner_text(".fp-intro-btn-label") == "Entrar", pg.inner_text("[data-fp=login-error]"))
        check(f"{t}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # estado a carregar: o pedido de início de sessão fica pendente
    ctx, st = new_ctx(b, "phone"); pg = ctx.new_page()
    pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_selector("[data-fp=login-email]")
    pg.evaluate("FP.api.login = function () { return new Promise(function () {}); }; 0")
    pg.fill("[data-fp=login-email]", "a@b.pt"); pg.fill("[data-fp=login-pass]", "errada"); pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(300)
    check("phone: a entrar… (botão ocupado, campos só de leitura, sem segundo envio)", pg.inner_text(".fp-intro-btn-label") == "A entrar…" and pg.get_attribute("[data-fp=login-submit]", "aria-busy") == "true" and pg.evaluate("document.querySelector('[data-fp=login-email]').readOnly"))
    ctx.close(); b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
