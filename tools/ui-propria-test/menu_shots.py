"""Capturas do menu ☰ e das Definições novos (telemóvel, Mac, navegador). Uso: OUT=/pasta python3 menu_shots.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import *
import estados
OUT = os.environ.get("OUT", "/home/claude/mac-prints/ui-propria-menu"); os.makedirs(OUT, exist_ok=True)
def go(pg, hash_): estados.new_open(pg, hash_); pg.wait_for_selector(".fp-top", timeout=20000); pg.wait_for_timeout(1800)
with sync_playwright() as p:
    b = p.chromium.launch()
    for prof in ("phone", "mac", "browser"):
        ctx, st = new_ctx(b, prof, native=(prof != "browser")); ctx.add_init_script(estados.AUTH); pg = ctx.new_page()
        go(pg, "#/"); pg.wait_for_selector("[data-service]", timeout=20000); pg.wait_for_timeout(1500)
        pg.screenshot(path=f"{OUT}/menu-{prof}-1-fechado.png")
        pg.click(".fp-top-menu"); pg.wait_for_timeout(700); pg.screenshot(path=f"{OUT}/menu-{prof}-2-aberto.png")
        pg.hover("[data-fp=menu-settings]"); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/menu-{prof}-3-hover.png")
        pg.mouse.move(5, 5); pg.focus("[data-fp=menu-addons]"); pg.keyboard.press("Shift+Tab"); pg.keyboard.press("Tab"); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/menu-{prof}-4-foco.png")
        if prof != "browser":
            go(pg, "#/settings")
            for sid in ("conta", "interface", "leitor", "atalhos"):
                pg.evaluate("id=>{var t=document.getElementById('fp-set-'+id);window.scrollTo(0,t.getBoundingClientRect().top+scrollY-100)}", sid); pg.wait_for_timeout(500)
                pg.screenshot(path=f"{OUT}/definicoes-{prof}-{sid}.png")
        ctx.close()
    b.close()
