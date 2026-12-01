"""Diagnóstico do motor WebKit com a app ATUAL: porque é que o primeiro [data-service] não fica visível (celular) e a chamada nativa não é registada (Mac).
Uso: ENGINE=webkit OUT=/tmp/out python3 webkit_diag.py   (escreve webkit-diag.json e capturas)"""
import os, json, sys
from playwright.sync_api import sync_playwright
from common import *
import estados as E
OUT = os.environ.get("OUT", "/tmp/out"); os.makedirs(OUT, exist_ok=True)
res = {}
with sync_playwright() as p:
    b = getattr(p, os.environ.get("ENGINE", "chromium")).launch()
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof, native=True); pg = ctx.new_page(); logs = []
        pg.on("console", lambda m: logs.append(m.type + ": " + m.text[:300])); pg.on("pageerror", lambda e: logs.append("pageerror: " + str(e)[:300]))
        old_login(pg, st); pg.goto(BASE + "/index.html"); pg.wait_for_timeout(12000)
        res[prof] = pg.evaluate("""()=>{const o={};o.n=document.querySelectorAll('[data-service]').length;
          o.cards=[...document.querySelectorAll('[data-service]')].slice(0,3).map(e=>{const r=e.getBoundingClientRect(),c=getComputedStyle(e);return {cls:e.className,rect:[r.x,r.y,r.width,r.height],display:c.display,vis:c.visibility,op:c.opacity,pos:c.position,parent:e.parentElement.className}});
          o.attrs=[document.documentElement.getAttribute('data-gf-app'),document.documentElement.getAttribute('data-gf-view'),document.documentElement.getAttribute('data-gf-route'),location.hash];
          o.hasCore=!!window.core;o.native=typeof window.GabiFlixNative;o.body=document.body.innerText.slice(0,200);return o}""")
        res[prof]["logs"] = logs[:40]
        pg.screenshot(path=f"{OUT}/diag-{prof}.png")
        ctx.close()
    b.close()
json.dump(res, open(f"{OUT}/webkit-diag.json", "w"), indent=1, ensure_ascii=False); print(json.dumps(res, indent=1, ensure_ascii=False)[:3000])
