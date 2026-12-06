from playwright.sync_api import sync_playwright
from common import *
import os; out = os.environ.get("SHOTS", "/tmp/claude-0/shots"); os.makedirs(out, exist_ok=True)
with sync_playwright() as p:
    b = p.chromium.launch()
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script("localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
        pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(BASE + "/ui/index.html#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play", timeout=15000); pg.wait_for_timeout(2500)
        pg.screenshot(path=f"{out}/new-{prof}-movie.png")
        pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=15000); pg.wait_for_timeout(800)
        pg.screenshot(path=f"{out}/new-{prof}-sheet.png")
        pg.evaluate("document.getElementById('fp-sheet').click()"); pg.wait_for_timeout(500)
        pg.evaluate("location.hash='#/detail/series/tt0944947'"); pg.wait_for_selector(".fp-d-ep", timeout=15000); pg.wait_for_timeout(2500)
        pg.screenshot(path=f"{out}/new-{prof}-series.png"); print(prof, errs[:4])
        ctx.close()
    b.close()
