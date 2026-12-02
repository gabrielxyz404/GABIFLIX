from playwright.sync_api import sync_playwright
from common import *
import os; out = os.environ.get("SHOTS", "/tmp/claude-0/shots"); os.makedirs(out, exist_ok=True)
with sync_playwright() as p:
    b = p.chromium.launch()
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        old_login(pg, st)
        pg.goto(BASE + "/index.html?ui=off", wait_until="load"); pg.wait_for_selector("[data-service]", timeout=30000); pg.wait_for_timeout(4000)
        pg.screenshot(path=f"{out}/old-{prof}-home.png"); print(prof, "old", errs[:3])
        ctx.close()
        ctx, st = new_ctx(b, prof); ctx.add_init_script("localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(BASE + "/ui/index.html"); pg.wait_for_selector("[data-service]", timeout=15000); pg.wait_for_timeout(2500)
        pg.screenshot(path=f"{out}/new-{prof}-home.png"); print(prof, "new", errs[:5])
        ctx.close()
    b.close()
