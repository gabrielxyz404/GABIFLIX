"""Entrada visível do "Teste de legendas" (Definições > Leitor) e os 7 toques na linha da versão. Uso: [ENGINE=...] [SHOTS=dir] python3 subtest_botao.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import *
import estados
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", "/tmp/out/subtest"); os.makedirs(SHOTS, exist_ok=True)
fails = []; oks = 0
SPY = "window.__sub=[];window.GabiFlixNative={openSubtitleTest:function(k){window.__sub.push(k)},version:function(){return 5}};"
def ok(c, name):
    global oks
    if c: oks += 1; print("OK   ", name)
    else: fails.append(name); print("FALHA", name)
def start(b, prof, bridge, hash_):
    ctx, st = new_ctx(b, prof, native=False)
    ctx.add_init_script(estados.AUTH)
    if bridge: ctx.add_init_script(SPY)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    estados.new_open(pg, hash_); pg.wait_for_selector(".fp-sa-tab", timeout=20000); pg.wait_for_timeout(800)
    return ctx, pg, errs
def calls(pg): return pg.evaluate("window.__sub ? window.__sub.length : -1")
CARD = "[data-fp=set-subtest]"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof, w in (("phone", 412), ("mac", 1440)):
        ctx, pg, errs = start(b, prof, True, "#/settings?sec=leitor"); print("===", ENGINE, prof, w)
        ok(pg.evaluate("innerWidth") == w, f"{w}px: largura da janela")
        ok(pg.locator(CARD).count() == 1, f"{w}px: com a ponte, o cartão aparece no separador Leitor")
        if pg.locator(CARD).count():
            ok(pg.locator(CARD + " .fp-sa-t").inner_text() == "Teste de legendas", f"{w}px: título")
            ok(pg.locator(CARD + " .fp-sa-d").inner_text() == "Mede a sincronização automática das legendas em vários títulos.", f"{w}px: descrição")
            ok(pg.locator(CARD + " .fp-sa-ic svg").count() == 1 and "fp-sa-card" in pg.locator(CARD).get_attribute("class"), f"{w}px: estilo fp-sa-card com ícone")
            pg.locator(CARD).scroll_into_view_if_needed(); pg.wait_for_timeout(300)
            ok(pg.locator(CARD).is_visible(), f"{w}px: cartão visível")
            if prof == "phone": pg.screenshot(path=f"{SHOTS}/leitor-412-cartao.png")
            pg.screenshot(path=f"{SHOTS}/leitor-{w}-cartao-{ENGINE}.png")
            pg.click(CARD); pg.wait_for_timeout(200)
            ok(calls(pg) == 1, f"{w}px: clicar chama openSubtitleTest uma vez")
            ok(pg.evaluate("window.__sub[0]") == "fake-auth-key", f"{w}px: passa a chave de sessão")
        pg.click("[data-fp=tab-conta]"); pg.wait_for_timeout(300)
        ok(pg.locator(CARD).count() == 0, f"{w}px: o cartão não aparece fora do separador Leitor")
        ctx.close()
    # sem ponte: nem o cartão
    for prof, w in (("phone", 412), ("mac", 1440)):
        ctx, pg, errs = start(b, prof, False, "#/settings?sec=leitor")
        ok(pg.locator("[data-fp=tab-leitor]").count() == 0 and pg.locator(".fp-sa-tab.is-on").inner_text() == "Conta" and pg.locator(CARD).count() == 0, f"{w}px: sem ponte, não há separador Leitor nem cartão")
        ctx.close()
    # ponte sem openSubtitleTest (ex.: versão antiga do app): sem cartão
    ctx, st = new_ctx(b, "phone", native=True); ctx.add_init_script(estados.AUTH); pg = ctx.new_page(); estados.new_open(pg, "#/settings?sec=leitor"); pg.wait_for_selector(".fp-sa-tab", timeout=20000); pg.wait_for_timeout(800)
    ok(pg.locator(CARD).count() == 0, "412px: ponte sem openSubtitleTest, sem cartão"); ctx.close()
    # 7 toques rápidos (toque real, 412px)
    ctx, pg, errs = start(b, "phone", True, "#/settings"); print("=== 7 toques")
    V = "[data-fp=set-version]"; pg.locator(V).scroll_into_view_if_needed(); pg.wait_for_timeout(300)
    ok("manipulation" in pg.evaluate(f"getComputedStyle(document.querySelector('{V}')).touchAction"), "touch-action: manipulation na linha da versão")
    bb = pg.locator(V).bounding_box(); x, y = bb["x"] + bb["width"] / 2, bb["y"] + bb["height"] / 2
    for i in range(6): pg.touchscreen.tap(x, y); pg.wait_for_timeout(60)
    ok(calls(pg) == 0, "6 toques: ainda não abre")
    pg.touchscreen.tap(x, y); pg.wait_for_timeout(200)
    ok(calls(pg) == 1, "7 toques rápidos (toque, 412px): abre uma vez")
    for i in range(7): pg.touchscreen.tap(x, y); pg.wait_for_timeout(50)
    ok(calls(pg) == 2, "mais 7 toques: abre outra vez (contador reiniciado)")
    pg.wait_for_timeout(3200)
    for i in range(4): pg.touchscreen.tap(x, y); pg.wait_for_timeout(50)
    pg.wait_for_timeout(3200)
    for i in range(3): pg.touchscreen.tap(x, y); pg.wait_for_timeout(50)
    ok(calls(pg) == 2, "toques separados por mais de 3 s não somam")
    ok(not errs, f"sem erros na consola {errs[:2]}")
    ctx.close()
    # 7 toques sem ponte: nada acontece nem há erros
    ctx, pg, errs = start(b, "phone", False, "#/settings"); pg.locator(V).scroll_into_view_if_needed(); bb = pg.locator(V).bounding_box(); x, y = bb["x"] + bb["width"] / 2, bb["y"] + bb["height"] / 2
    for i in range(7): pg.touchscreen.tap(x, y); pg.wait_for_timeout(50)
    ok(not errs, "sem ponte: 7 toques não dão erro"); ctx.close()
    b.close()
print(f"\n{oks} OK, {len(fails)} FALHAS", fails); sys.exit(1 if fails else 0)
