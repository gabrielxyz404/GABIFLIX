"""Fecho do menu ☰: toque fora, arrastar para baixo (folha do telemóvel), Escape, clique fora e Voltar da app Android (window.gfBack). Uso: [ENGINE=...] python3 menu_test.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import *
import estados
ENGINE = os.environ.get("ENGINE", "chromium"); fails = []; oks = 0
def ok(c, name):
    global oks
    if c: oks += 1; print("OK   ", name)
    else: fails.append(name); print("FALHA", name)
def is_open(pg): return pg.evaluate("[].some.call(document.querySelectorAll('.fp-menu'), function(m){return !m.hidden&&m.getBoundingClientRect().width>0})")   # (a Início das apps tem o seu menu, além do da cápsula)
def start(b, prof):
    ctx, st = new_ctx(b, prof, native=(prof != "browser")); ctx.add_init_script(estados.AUTH); pg = ctx.new_page()
    estados.new_open(pg, "#/"); pg.wait_for_selector("[data-service]", timeout=20000); pg.wait_for_timeout(1500); return ctx, pg
def open_menu(pg):   # a Início das apps tem o seu topo (botão ☰ à esquerda do logótipo); as outras páginas, o da cápsula
    pg.click(".fp-top-menu:visible, .fp-ini-menubtn:visible"); pg.wait_for_timeout(700); assert is_open(pg)
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in ("phone", "mac", "browser"):
        ctx, pg = start(b, prof); print("===", ENGINE, prof)
        open_menu(pg); ok(is_open(pg), f"{prof}: abre com o botão ☰")
        pg.keyboard.press("Escape"); pg.wait_for_timeout(300); ok(not is_open(pg), f"{prof}: Escape fecha")
        ok(pg.evaluate("document.activeElement.classList.contains('fp-top-menu')||document.activeElement.classList.contains('fp-ini-menubtn')"), f"{prof}: o foco volta ao botão ☰")
        open_menu(pg)
        if prof == "phone": pg.touchscreen.tap(200, 150)
        else: pg.mouse.click(500, 600)
        pg.wait_for_timeout(300); ok(not is_open(pg), f"{prof}: " + ("toque" if prof == "phone" else "clique") + " fora fecha")
        ok(pg.evaluate("location.hash") in ("", "#/", "#"), f"{prof}: o toque fora não accionou o que estava por baixo")
        open_menu(pg); ok(pg.evaluate("window.gfBack()") is True, f"{prof}: gfBack (Voltar da app Android) fecha o menu e devolve true"); pg.wait_for_timeout(300); ok(not is_open(pg), f"{prof}: menu fechado depois do gfBack")
        # no Mac o Início trata o Voltar sozinho (true: não há para onde voltar; a app do Mac engole o Esc); no Android e no navegador responde 'none' (Voltar normal)
        exp = True if prof == "mac" else "none"
        ok(pg.evaluate("window.gfBack()") == exp, f"{prof}: sem menu o gfBack devolve {exp!r} ({'o Início do Mac trata o Voltar' if prof == 'mac' else 'Voltar normal da app'})")
        open_menu(pg); pg.keyboard.press("Tab"); ok(pg.evaluate("!!document.activeElement.closest('.fp-menu')"), f"{prof}: Tab entra no menu")
        pg.focus("[data-fp=menu-settings]"); pg.keyboard.press("Enter"); pg.wait_for_timeout(600); ok(pg.evaluate("location.hash") == "#/settings" and not is_open(pg), f"{prof}: Enter em Definições abre as Definições e fecha o menu")
        if prof == "phone":
            pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector("[data-service]", timeout=20000); pg.wait_for_timeout(1500)
            open_menu(pg); bb = pg.locator(".fp-mv-handle").bounding_box(); x, y = bb["x"] + bb["width"] / 2, bb["y"] + 3
            pg.mouse.move(x, y); pg.mouse.down(); pg.mouse.move(x, y + 40, steps=4); pg.mouse.move(x, y + 140, steps=6); pg.mouse.up(); pg.wait_for_timeout(500)
            ok(not is_open(pg), "phone: arrastar a folha para baixo fecha")
            open_menu(pg); bb = pg.locator(".fp-mv-handle").bounding_box(); x, y = bb["x"] + bb["width"] / 2, bb["y"] + 3
            pg.mouse.move(x, y); pg.mouse.down(); pg.mouse.move(x, y + 30, steps=4); pg.mouse.up(); pg.wait_for_timeout(500)
            ok(is_open(pg), "phone: arrastar pouco não fecha (volta ao sítio)")
        ctx.close()
    b.close()
print(f"\n{oks} OK, {len(fails)} FALHAS", fails); sys.exit(1 if fails else 0)
