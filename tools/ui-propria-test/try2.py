from playwright.sync_api import sync_playwright
from common import *
import os; out = os.environ.get("SHOTS", "/tmp/claude-0/shots"); os.makedirs(out, exist_ok=True)
with sync_playwright() as p:
    b = p.chromium.launch()
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        old_login(pg, st)
        pg.goto(BASE + "/index.html?ui=off"); pg.wait_for_selector("[data-service]"); pg.wait_for_timeout(1000); pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.wait_for_selector(".gf-d-play", timeout=30000); pg.wait_for_timeout(2500)
        pg.screenshot(path=f"{out}/old-{prof}-movie.png")
        pg.click(".gf-d-play"); pg.wait_for_selector(".gf-src-row", timeout=15000); pg.wait_for_timeout(800)
        pg.screenshot(path=f"{out}/old-{prof}-sheet.png")
        pg.evaluate("document.getElementById('gf-sheet').click()"); pg.wait_for_timeout(500); pg.evaluate("location.hash='#/detail/series/tt0944947'"); pg.wait_for_selector(".gf-d-ep", timeout=30000); pg.wait_for_timeout(2500)
        pg.screenshot(path=f"{out}/old-{prof}-series.png"); print(prof, errs[:3])
        ctx.close()
    b.close()
