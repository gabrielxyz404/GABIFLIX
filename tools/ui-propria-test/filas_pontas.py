"""Filas que deslizam: as pontas desvanecem-se só do lado em que ainda há mais (início: só à direita; meio: dos dois; fim: só à esquerda), sem tapar cliques nem mexer na largura da página.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 filas_pontas.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); EXE = os.environ.get("CHROME_EXE", ""); bad = []
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
    if not ok: bad.append(n)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
E = """()=>[...document.querySelectorAll('.fp-svcpage .fp-row')].filter(r=>{const t=r.querySelector('.fp-row-track');return t&&t.scrollWidth>t.clientWidth+250}).slice(0,3).map(r=>[+getComputedStyle(r,'::before').opacity,+getComputedStyle(r,'::after').opacity,r.classList.contains('tem-antes'),r.classList.contains('tem-depois')])"""
IR = """x=>document.querySelectorAll('.fp-svcpage .fp-row-track').forEach(t=>{t.style.scrollSnapType='none';t.scrollLeft=x<0?t.scrollWidth:x})"""
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        for sv in ("disney", "netflix"):
            pg.goto(f"{BASE}/ui/index.html#/servico/{sv}"); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled", timeout=25000); pg.evaluate("window.scrollTo(0, 500)"); pg.wait_for_timeout(1500)
            if prof == "mac": pg.set_viewport_size({"width": 1000, "height": 800}); pg.wait_for_timeout(700)
            for nome, x, quer in (("no início", 0, [0, 1]), ("a meio", 150, [1, 1]), ("no fim", -1, [1, 0])):
                pg.evaluate(IR, x); pg.wait_for_timeout(900); v = pg.evaluate(E); check(f"{prof} {sv}: {nome} desvanece-se só onde há mais", len(v) >= 1 and all(r[:2] == quer for r in v), v)
            m = pg.evaluate("""()=>{const r=[...document.querySelectorAll('.fp-svcpage .fp-row')][0].getBoundingClientRect(),e=document.elementFromPoint(innerWidth-4,r.top+r.height/2);return [document.documentElement.scrollWidth<=innerWidth,!!(e&&e.closest('.fp-row-track'))]}"""); check(f"{prof} {sv}: a página não alarga e a ponta continua a receber o toque", m == [True, True], m)
        check(f"{prof}: sem erros", not errs, errs[:2]); ctx.close()
    b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
