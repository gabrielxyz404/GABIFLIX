"""Capturas das variantes A e B do menu e das Definições (telemóvel e Mac). Uso: OUT=/pasta python3 menu_v2_shots.py"""
import os
from playwright.sync_api import sync_playwright
from common import *
import estados
OUT = os.environ.get("OUT", "/home/claude/mac-prints/ui-propria-menu-v2"); os.makedirs(OUT, exist_ok=True)
def go(pg, hash_, v): estados.new_open(pg, hash_ + ("" if "?" in hash_ else "")); pg.wait_for_selector(".fp-top", timeout=20000); pg.wait_for_timeout(1800)
with sync_playwright() as p:
    b = p.chromium.launch()
    for v in ("a", "b"):
        for prof in ("phone", "mac"):
            ctx, st = new_ctx(b, prof, native=True); ctx.add_init_script(estados.AUTH); ctx.add_init_script(f"localStorage.setItem('fp.menuv','{v}')"); pg = ctx.new_page()
            go(pg, "#/", v); pg.wait_for_selector("[data-service]", timeout=20000); pg.wait_for_timeout(1200)
            pg.click(".fp-top-menu"); pg.wait_for_timeout(900); pg.screenshot(path=f"{OUT}/{v}-menu-{prof}.png")
            sel = ".fp-mv-tile >> nth=0" if v == "a" else ".fp-mv-b-item >> nth=0"
            pg.hover(sel); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/{v}-menu-{prof}-hover.png")
            pg.keyboard.press("Escape"); pg.click(".fp-top-menu") if False else None
            go(pg, "#/settings", v)
            if v == "a":
                for sid in ("interface", "leitor"):
                    pg.click(f"[data-fp=tab-{sid}]"); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/{v}-definicoes-{prof}-{sid}.png", full_page=(prof == "phone"))
            else:
                for sid in ("interface", "leitor"):
                    pg.evaluate("t=>{var h=[...document.querySelectorAll('.fp-sb-h2')].filter(e=>e.textContent==t)[0];window.scrollTo(0,h.getBoundingClientRect().top+scrollY-100)}", sid.capitalize()); pg.wait_for_timeout(500)
                    pg.screenshot(path=f"{OUT}/{v}-definicoes-{prof}-{sid}.png")
            ctx.close()
    b.close()
