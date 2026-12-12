"""Caça-bugs da UI própria (Chromium): larguras 360..1920, navegação rápida, voltar atrás com a rolagem, janela de fontes reaberta, duplo clique, fugas.
Uso: BASE=http://localhost:8099 SHOTS=/tmp/bugs python3 bugs_fluidez.py   (cada prova imprime OK ou BUG com a descrição)"""
import json, os, random, sys
from playwright.sync_api import sync_playwright
from common import *

SHOTS = os.environ.get("SHOTS", "/tmp/bugs"); os.makedirs(SHOTS, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
bugs = []
def rep(ok, name, info=""):
    print(("OK   " if ok else "BUG  ") + name, str(info)[:260], flush=True)
    if not ok: bugs.append(name)

# a ficha tem dois desenhos: estreito (telemóvel, .fp-dp-*) e largo (Mac e navegador, .fp-dm-*)
TITLE = ".fp-dp-title, .fp-dm-title"
ROUTES = ["#/", "#/servico/netflix", "#/detail/movie/tt0816692", "#/detail/series/tt0944947", "#/search?search=inter", "#/library", "#/addons", "#/settings", "#/nao-existe"]
OVER = """() => {
  const vw = document.documentElement.clientWidth, out = [];
  const sc = (e) => { for (let p = e.parentElement; p && p !== document.body; p = p.parentElement) { const o = getComputedStyle(p); if (/(auto|scroll|hidden|clip)/.test(o.overflowX)) return true; } return false; };
  document.querySelectorAll('body *').forEach(e => {
    const cs = getComputedStyle(e); if (cs.position === 'fixed' && e.closest('.fp-top, .fp-bnav, .fp-side')) { }
    const r = e.getBoundingClientRect(); if (!r.width || !r.height) return;
    if ((r.right > vw + 1 || r.left < -1) && !sc(e) && cs.visibility !== 'hidden' && cs.display !== 'none' && !e.closest('[hidden]')) out.push((e.className && e.className.baseVal === undefined ? '.' + String(e.className).split(' ')[0] : e.tagName) + ' ' + Math.round(r.left) + '..' + Math.round(r.right));
  });
  return { docOver: document.documentElement.scrollWidth - vw, items: out.slice(0, 6), n: out.length };
}"""

def width_sweep(b):
    sizes = [(360, 780), (390, 844), (412, 915), (430, 932), (768, 1024), (1280, 800), (1920, 1080)]
    for w, h in sizes:
        prof = "phone" if w < 700 else ("mac" if w < 1500 else "browser")
        for web in ([False] if w < 700 else [False, True]):
            kw = dict(PROFILES["phone" if w < 700 else "mac"]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
            if web: kw["user_agent"] = UA_WEB; kw["device_scale_factor"] = 1
            ctx = b.new_context(**kw); st = mocks.State(); mocks.install(ctx, st); ctx.add_init_script(AUTH)
            if not web: ctx.add_init_script(NATIVE_JS)
            pg = ctx.new_page(); errs = []; collect_errors(pg, errs); bad = []
            for r in ROUTES:
                pg.goto(BASE + "/ui/index.html" + r); pg.wait_for_timeout(1400)
                o = pg.evaluate(OVER)
                if o["docOver"] > 1 or o["n"]: bad.append((r, o["docOver"], o["items"][:3]))
            rep(not bad and not errs, f"larguras {w}x{h} {'web' if web else 'app'}: sem transbordo nem erros", (bad[:3], errs[:2]))
            ctx.close()

def rapid_nav(b, prof="phone"):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-nv-svc"); pg.wait_for_timeout(500)
    rnd = random.Random(3); last = None
    for i in range(60):
        last = rnd.choice(ROUTES); pg.evaluate("location.hash=%s" % json.dumps(last)); pg.wait_for_timeout(rnd.choice([0, 5, 20, 60]))
    pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.wait_for_timeout(1500)
    rep(pg.locator(TITLE).count() == 1 and pg.locator("#fp-sheet").count() == 0, "navegação rápida [%s]: a última rota é a que fica" % prof, pg.evaluate("document.querySelector('#view').innerText.slice(0,60)"))
    rep(not errs, "navegação rápida [%s]: sem erros na consola" % prof, errs[:3]); ctx.close()

def sheet_reopen(b, prof="phone"):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page()
    pg.goto(BASE + "/ui/index.html#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play"); pg.wait_for_timeout(800)
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card"); pg.wait_for_timeout(300)
    pg.evaluate("document.querySelector('.fp-fs-close').click(); setTimeout(function(){document.querySelector('.fp-d-play').click()}, 40)")
    pg.wait_for_timeout(700)
    ok = pg.locator("#fp-sheet.fp-fs").count() == 1
    pg.screenshot(path=f"{SHOTS}/janela-fontes-reaberta-{prof}-{os.environ.get('TAG', 'x')}.png")
    rep(ok, "janela de fontes [%s]: fechar e voltar a abrir em 40 ms mantém a janela aberta" % prof, pg.locator("#fp-sheet").count()); ctx.close()

def sheet_close_keys(b, prof="phone"):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page()
    pg.goto(BASE + "/ui/index.html#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play"); pg.wait_for_timeout(800)
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card"); pg.keyboard.press("Escape"); pg.wait_for_timeout(400)
    rep(pg.locator("#fp-sheet").count() == 0, "janela de fontes [%s]: Esc fecha" % prof, pg.locator("#fp-sheet").count())
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card"); r = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(400)
    rep(pg.locator("#fp-sheet").count() == 0 and r is True and pg.evaluate("location.hash").startswith("#/detail"), "janela de fontes [%s]: o Voltar da app fecha só a janela (fica na ficha)" % prof, f"gfBack={r} hash={pg.evaluate('location.hash')}"); ctx.close()

def back_restore(b, prof="phone"):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html#/servico/netflix"); pg.wait_for_selector(".fp-genres > .fp-row", timeout=15000); pg.wait_for_timeout(1500)
    pg.evaluate("window.scrollTo(0, document.querySelector('.fp-genres').getBoundingClientRect().top + scrollY + 150)"); pg.wait_for_timeout(800); y0 = pg.evaluate("scrollY")   # a zona dos géneros (o destaque de ecrã inteiro e as filas mais altas empurram-na: um valor fixo já não a apanha)
    pg.screenshot(path=f"{SHOTS}/voltar-antes-de-sair-{prof}-{os.environ.get('TAG', 'x')}.png")
    pg.evaluate("(function(){var p=[].filter.call(document.querySelectorAll('.fp-genres .fp-poster[data-id]'),function(x){var r=x.getBoundingClientRect();return r.top>100&&r.top<700})[0];p.click()})()")
    pg.wait_for_selector(TITLE); pg.wait_for_timeout(400)
    pg.evaluate("history.back()"); pg.wait_for_selector(".fp-genres > .fp-row", timeout=15000); pg.wait_for_timeout(1800)
    y = pg.evaluate("window.scrollY"); filled = pg.evaluate("(function(){var r=[].filter.call(document.querySelectorAll('.fp-genres .fp-poster.is-filled'),function(x){var b=x.getBoundingClientRect();return b.top>0&&b.top<innerHeight});return r.length})()")
    pg.screenshot(path=f"{SHOTS}/voltar-restaura-{prof}-{os.environ.get('TAG', 'x')}.png")
    rep(abs(y - y0) < 40 and filled > 0, "voltar da ficha [%s]: a rolagem e as capas da zona ficam como estavam" % prof, f"scrollY ao sair={y0} ao voltar={y} capas visiveis={filled}")
    rep(not errs, "voltar da ficha [%s]: sem erros" % prof, errs[:3]); ctx.close()

def dblclick(b):
    ctx, st = new_ctx(b, "mac"); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    hits = []; pg.on("request", lambda r: hits.append(r.url) if "/meta/" in r.url or "/stream/" in r.url else None)
    pg.goto(BASE + "/ui/index.html#/servico/netflix"); pg.wait_for_selector(".fp-row-track .fp-poster[data-id]"); pg.wait_for_timeout(600)
    n0 = pg.evaluate("history.length"); del hits[:]; pg.locator(".fp-row-track .fp-poster[data-id]").first.dblclick(); pg.wait_for_timeout(1500)
    rep(pg.evaluate("history.length") - n0 <= 1, "duplo clique numa capa: uma só entrada no histórico", pg.evaluate("history.length") - n0)
    metas = [u for u in hits if "/meta/" in u]; streams = [u for u in hits if "/stream/" in u]
    rep(len(metas) <= 1 and len(streams) <= 2, "duplo clique numa capa: sem pedidos duplicados", f"meta={len(metas)} fontes={len(streams)}")
    rep(not errs, "duplo clique: sem erros", errs[:3]); ctx.close()

def hover_prefetch(b):
    ctx, st = new_ctx(b, "mac"); ctx.add_init_script(AUTH); pg = ctx.new_page()
    hits = []; pg.on("request", lambda r: hits.append(r.url) if "/meta/" in r.url else None)
    pg.goto(BASE + "/ui/index.html#/servico/netflix"); pg.wait_for_selector(".fp-row-track .fp-poster[data-id]"); pg.wait_for_timeout(800)
    first = pg.locator(".fp-row-track .fp-poster[data-id]").first; first.hover(); pg.wait_for_timeout(500)
    rep(len(hits) >= 1, "pairar numa capa pede a ficha antes do clique (prefetch)", hits[:1]); ctx.close()

def main():
    with sync_playwright() as p:
        b = p.chromium.launch()
        for f in (sheet_reopen, sheet_close_keys, back_restore, dblclick, hover_prefetch, rapid_nav, width_sweep):
            # as provas da ficha correm nos dois desenhos (telemóvel e Mac); as outras só uma vez
            for prof in (("phone", "mac") if f in (sheet_reopen, sheet_close_keys, back_restore, rapid_nav) else (None,)):
                try: f(b) if prof is None else f(b, prof)
                except Exception as e: rep(False, f.__name__ + (" [%s]" % prof if prof else "") + " (excepção)", repr(e)[:200])
        b.close()
    print("\nBUGS:", len(bugs)); [print(" -", x) for x in bugs]

if __name__ == "__main__": main()
