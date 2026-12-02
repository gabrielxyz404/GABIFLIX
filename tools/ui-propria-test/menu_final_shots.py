"""Capturas finais do menu ☰ e das Definições (telemóvel, Mac, navegador). Uso: OUT=/pasta python3 menu_final_shots.py
Também serve de referência do desenho aprovado: com REF=1 grava em refs/ (comparadas pelo parity_ref.py)."""
import os
from playwright.sync_api import sync_playwright
from common import *
import estados
OUT = os.environ.get("OUT", "/home/claude/mac-prints/ui-propria-menu-final"); os.makedirs(OUT, exist_ok=True)
def go(pg, hash_): estados.new_open(pg, hash_); pg.wait_for_selector(".fp-top", timeout=20000); pg.wait_for_timeout(1800)
def shots(OUT, profs=("phone", "mac", "browser"), engine="chromium"):
    with sync_playwright() as p:
        b = getattr(p, engine).launch()
        for prof in profs:
            ctx, st = new_ctx(b, prof, native=(prof != "browser")); ctx.add_init_script(estados.AUTH); pg = ctx.new_page()
            go(pg, "#/"); pg.wait_for_selector("[data-service]", timeout=20000); pg.wait_for_timeout(1200)
            pg.screenshot(path=f"{OUT}/menu-{prof}-1-fechado.png")
            pg.click(".fp-top-menu"); pg.wait_for_timeout(900); pg.screenshot(path=f"{OUT}/menu-{prof}-2-aberto.png")
            pg.hover(".fp-mv-tile >> nth=0"); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/menu-{prof}-3-hover.png")
            pg.mouse.move(2, 2); pg.keyboard.press("Tab"); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/menu-{prof}-4-foco.png")
            pg.keyboard.press("Escape"); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/menu-{prof}-5-fechado-escape.png")
            if prof != "browser":
                go(pg, "#/settings")
                for sid in ("conta", "interface", "leitor", "atalhos"):
                    pg.click(f"[data-fp=tab-{sid}]"); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/definicoes-{prof}-{sid}.png", full_page=(prof == "phone"))
                pg.click("[data-fp=tab-conta]"); pg.hover("[data-fp=set-export]"); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/definicoes-{prof}-hover-cartao.png")
                pg.click("[data-fp=tab-interface]"); pg.hover("[data-fp=set-interfaceScale] button >> nth=2"); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/definicoes-{prof}-hover-zoom.png")
                pg.click("[data-fp=tab-leitor]"); pg.focus("[data-fp=set-subtitlesLanguage]"); pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(300); pg.screenshot(path=f"{OUT}/definicoes-{prof}-foco-seletor.png")
                pg.click("[data-fp=set-subtitlesTextColor-custom]"); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/definicoes-{prof}-cor-personalizada.png")
            ctx.close()
        b.close()
if __name__ == "__main__": shots(OUT)
