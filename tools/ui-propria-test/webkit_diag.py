"""Diagnóstico do motor WebKit com a app ATUAL: porque é que a sessão injetada não fica (a app abre em #/intro).
Variantes: A) normal; C) com service workers bloqueados. Regista os pedidos a strem.io (foram interceptados pelo simulador?).
Uso: ENGINE=webkit OUT=/tmp/out python3 webkit_diag.py"""
import os, json
from playwright.sync_api import sync_playwright
from common import *
OUT = os.environ.get("OUT", "/tmp/out"); os.makedirs(OUT, exist_ok=True)
INJ = """([user, items, addons]) => {
  const raw = localStorage.getItem('profile'); if (!raw) return 'sem perfil';
  const prof = JSON.parse(raw); prof.auth = { key: 'fake-auth-key', user }; prof.addons = addons;
  localStorage.setItem('profile', JSON.stringify(prof));
  const m = {}; items.forEach(i => m[i._id] = i);
  localStorage.setItem('library', JSON.stringify({ uid: user._id, items: m })); localStorage.setItem('library_recent', JSON.stringify({ uid: user._id, items: m })); return 'ok' }"""
STATE = "()=>{const p=JSON.parse(localStorage.getItem('profile')||'null');return {hash:location.hash,auth:!!(p&&p.auth),keys:Object.keys(localStorage).slice(0,20),services:document.querySelectorAll('[data-service]').length,vis:[...document.querySelectorAll('[data-service]')].filter(e=>e.getBoundingClientRect().width>0).length}}"
res = {}
with sync_playwright() as p:
    b = getattr(p, os.environ.get("ENGINE", "chromium")).launch()
    for prof in ("phone", "mac"):
        for var in ("A", "C"):
            ctx, st = new_ctx(b, prof, native=True, sw_block=(var == "C")); pg = ctx.new_page(); logs = []
            pg.on("request", lambda r: logs.append("req " + r.method + " " + r.url[:90]) if "strem.io" in r.url else None)
            pg.on("response", lambda r: logs.append("resp %s %s sw=%s" % (r.status, r.url[:90], r.from_service_worker)) if "strem.io" in r.url else None)
            pg.on("requestfailed", lambda r: logs.append("FAIL %s %s" % (r.url[:90], r.failure)) if "strem.io" in r.url else None)
            pg.on("pageerror", lambda e: logs.append("pageerror: " + str(e)[:200]))
            r = {}
            pg.goto(BASE + "/index.html?ui=off", wait_until="load"); pg.wait_for_timeout(4000); r["1-primeira"] = pg.evaluate(STATE)
            if var == "A": r["inj"] = pg.evaluate(INJ, [mocks.USER, st.lib, mocks.ADDONS]); r["2-depois-inj"] = pg.evaluate(STATE)
            else:
                pg.goto(BASE + "/LICENSE.md"); pg.wait_for_timeout(500)
                r["inj"] = pg.evaluate(INJ, [mocks.USER, st.lib, mocks.ADDONS]); r["2-depois-inj"] = pg.evaluate("()=>JSON.parse(localStorage.getItem('profile')||'null')&&!!JSON.parse(localStorage.getItem('profile')).auth")
            pg.goto(BASE + "/index.html?ui=off", wait_until="load"); pg.wait_for_timeout(8000); r["3-depois-goto"] = pg.evaluate(STATE)
            r["logs"] = logs[:40]; res[f"{prof}-{var}"] = r; pg.screenshot(path=f"{OUT}/diag-{prof}-{var}.png"); ctx.close()
    b.close()
json.dump(res, open(f"{OUT}/webkit-diag.json", "w"), indent=1, ensure_ascii=False); print(json.dumps(res, indent=1, ensure_ascii=False)[:4000])
