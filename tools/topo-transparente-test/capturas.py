#!/usr/bin/env python3
"""Capturas do topo transparente das páginas de serviço (deviceScaleFactor 2): telemóvel 412 e Mac 1440, no topo e rolado, todos os serviços, separadores Filmes/Séries (grelha e filtro de género) e o CineTime.
Verifica também a geometria (cápsula, cubo, logótipo, ☰) e que não há faixa opaca. Só dados simulados; nenhum endereço de addon nem chave."""
import json, os, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "ui-propria-test"))
import common, mocks
from playwright.sync_api import sync_playwright
BASE = os.environ["BASE"]; OUT = os.environ.get("OUT", "/tmp/capturas"); os.makedirs(OUT, exist_ok=True); ENGINE = os.environ.get("ENGINE", "chromium")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
SVCS = ["netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cinemateca"]
fails = []; rows = []
GEO = """function(){var q=function(s){return document.querySelector(s)},r=function(e){return e&&e.getBoundingClientRect()},cap=q('.fp-top'),lg=q('.fp-top-svc:not([hidden]) img')||q('.fp-top-svc:not([hidden]) .fp-svc-top-name'),
 cube=q('.fp-top-home:not([hidden]) img')||q('.fp-logo-img'),menu=q('.fp-top-menu'),L=r(lg),C=r(cube),M=r(menu),T=r(cap),pb=getComputedStyle(document.body,'::before'),tb=getComputedStyle(cap,'::before');
 return {band:pb.content,capBg:tb.backgroundColor,capH:T.height,logoH:L.height,logoW:L.width,cube:C.width,gapCubo:L.left-C.right,gapMenu:M.left-L.right,logoTop:L.top,logoBottom:L.bottom,capTop:T.top+6.3,capBottom:T.bottom-.7,sx:document.documentElement.scrollWidth-innerWidth}}"""
def new(b, prof):
    kw = dict(common.PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = 2
    ctx = b.new_context(**kw)
    if prof != "browser": ctx.add_init_script(common.NATIVE_JS)
    mocks.install(ctx, mocks.State()); ctx.add_init_script(AUTH); return ctx
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof, tag in [("phone", "tel412"), ("mac", "mac1440")]:
        ctx = new(b, prof); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
        for sv in SVCS:
            pg.goto(f"{BASE}/ui/index.html#/servico/{sv}", wait_until="load"); pg.wait_for_selector(".fp-top-svc:not([hidden]) img", timeout=30000); pg.wait_for_timeout(2200)
            g = pg.evaluate(GEO); g["svc"] = sv; g["perfil"] = tag; rows.append(g)
            if prof == "phone" and g["band"] not in ("none", "normal"): fails.append(f"{tag} {sv}: ainda há faixa (body::before)")
            if prof == "mac" and g["band"] in ("none", "normal"): fails.append(f"{tag} {sv}: falta a faixa fixa do Mac")
            if prof == "phone":
                import re
                m = re.match(r"rgba\((\d+), (\d+), (\d+), ([\d.]+)\)", g["capBg"] or "")
                if not (m and 0.55 <= float(m.group(4)) <= 0.72): fails.append(f"{tag} {sv}: cápsula não é semi-opaca tingida ({g['capBg']})")
            if g["gapCubo"] < 8 or g["gapMenu"] < 8: fails.append(f"{tag} {sv}: logótipo toca no cubo/☰ ({g['gapCubo']:.0f}/{g['gapMenu']:.0f})")
            if g["logoTop"] < g["capTop"] or g["logoBottom"] > g["capBottom"]: fails.append(f"{tag} {sv}: logótipo fora da cápsula")
            if g["sx"] > 0: fails.append(f"{tag} {sv}: rolagem horizontal ({g['sx']})")
            pg.screenshot(path=f"{OUT}/{tag}-{sv}-1-topo.png")
            pg.evaluate("scrollTo(0, 300)"); pg.wait_for_timeout(700); pg.screenshot(path=f"{OUT}/{tag}-{sv}-2-rolado300.png")
            pg.evaluate("scrollTo(0, 900)"); pg.wait_for_timeout(700); pg.screenshot(path=f"{OUT}/{tag}-{sv}-3-rolado900.png")
        for sv in ["netflix", "cinemateca"]:
            for tab in ["Filmes", "Séries"]:
                pg.goto(f"{BASE}/ui/index.html#/servico/{sv}", wait_until="load"); pg.wait_for_selector(".fp-ctab", timeout=30000); pg.wait_for_timeout(1200)
                pg.evaluate("t=>[].filter.call(document.querySelectorAll('.fp-ctab'),x=>x.textContent===t)[0].click()", tab)
                try: pg.wait_for_selector(".fp-poster-grid .fp-poster[data-id]", timeout=20000)
                except Exception: fails.append(f"{tag} {sv} {tab}: grelha não apareceu")
                pg.wait_for_timeout(1200); pg.screenshot(path=f"{OUT}/{tag}-{sv}-aba-{tab}-1-topo.png")
                pg.evaluate("scrollTo(0, 500)"); pg.wait_for_timeout(700); pg.screenshot(path=f"{OUT}/{tag}-{sv}-aba-{tab}-2-rolado.png")
                pg.evaluate("scrollTo(0, 0)"); pg.wait_for_timeout(400)
                if pg.locator(".fp-genre-btn.is-in").count():
                    pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-opt", timeout=8000); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/{tag}-{sv}-aba-{tab}-3-genero.png")
        if errs: fails.append(f"{tag}: erros na consola {errs[:2]}")
        ctx.close()
    b.close()
json.dump(rows, open(f"{OUT}/geometria.json", "w"), indent=1)
for r in rows: print("GEO", r["perfil"], r["svc"], "logo %.0fx%.0f cubo %.0f gapCubo %.0f gapMenu %.0f capH %.0f" % (r["logoW"], r["logoH"], r["cube"], r["gapCubo"], r["gapMenu"], r["capH"]))
for f in fails: print("FALHA", f)
print("TOTAL falhas", len(fails)); sys.exit(1 if fails else 0)
