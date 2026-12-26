"""Os destaques pedem sempre a foto grande no tablet e no computador: a medida (background), nunca a de 1440 do JustWatch; os títulos sem foto nítida (fr) ficam de fora; se a foto falhar há outra.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 destaque_nitido.py"""
import os, json, re
from playwright.sync_api import sync_playwright
from common import new_ctx, BASE, PROFILES
ENGINE = os.environ.get("ENGINE", "chromium"); res = []
def check(n, ok, info=""): res.append(bool(ok)); print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
ENTRADA = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
JW = "https://images.justwatch.com/backdrop/%d/s1440/img"; BOA = "https://image.tmdb.org/t/p/original/boa%d.jpg"
def m(i, **k): return dict({"id": f"tt000{i}", "type": "movie", "name": f"Filme {i}", "poster": f"https://images.justwatch.com/poster/{i}/s332/img", "releaseInfo": "2020"}, **k)
FILAS = {"destaque": m(1001, background=JW % 1, fr=1), "filas": [{"id": "top10-movie", "title": "Top 10 filmes hoje", "top10": True, "metas": [m(1002, background=BOA % 2), m(1003, background=JW % 3), m(1004, background=JW % 4, fr=1), m(1005, background=BOA % 5)] + [m(1010 + k) for k in range(8)]}]}
PROFILES['tablet'] = dict(PROFILES['phone'], viewport={'width': 1280, 'height': 800})
def run(p, prof, larg, alt):
    b = getattr(p, ENGINE).launch(); PROFILES[prof] = dict(PROFILES[prof], viewport={'width': larg, 'height': alt}); ctx, st = new_ctx(b, prof); ctx.add_init_script(ENTRADA)
    ctx.route("**/data/netflix-filas.json*", lambda r: r.fulfill(status=200, content_type="application/json", body=json.dumps(FILAS)))
    ctx.route("**/boa*", lambda r: r.fulfill(status=200, content_type="image/svg+xml", body='<svg xmlns="http://www.w3.org/2000/svg" width="1920" height="1080"><rect width="1920" height="1080" fill="#456"/></svg>'))
    pg = ctx.new_page(); ped = []; pg.on("request", lambda r: ped.append(r.url)); pg.goto(BASE + "/ui/index.html#/servico/netflix"); pg.wait_for_selector(".fp-hero-bg", timeout=25000); pg.wait_for_timeout(2500)
    nome = f"{prof} {larg}x{alt}"; src = pg.evaluate("document.querySelector('.fp-hero-bg').getAttribute('src')")
    check(nome + ": o 1.º destaque tem a foto medida e não é o título sem foto nítida", "boa2" in src, src)
    if larg > 700: check(nome + ": as não medidas pedem-se a 1920", any("/backdrop/3/s1920/" in u for u in ped) and not any("/backdrop/3/s1440/" in u for u in ped), [u for u in ped if "backdrop" in u][:4])
    check(nome + ": os títulos sem foto nítida nem se pedem", not any("/backdrop/1/" in u or "/backdrop/4/" in u for u in ped)); ctx.close()
    # a foto medida falha: fica a do metahub
    PROFILES[prof] = dict(PROFILES[prof], viewport={'width': larg, 'height': alt}); ctx, st = new_ctx(b, prof); ctx.add_init_script(ENTRADA); ctx.route("**/data/netflix-filas.json*", lambda r: r.fulfill(status=200, content_type="application/json", body=json.dumps(FILAS)))
    ctx.route("**/boa*", lambda r: r.fulfill(status=404, body="")); pg = ctx.new_page(); pg.goto(BASE + "/ui/index.html#/servico/netflix"); pg.wait_for_selector(".fp-hero-bg", timeout=25000); pg.wait_for_timeout(2500)
    src = pg.evaluate("(document.querySelector('.fp-hero-bg')||{getAttribute:function(){return ''}}).getAttribute('src')"); check(nome + ": se a foto falhar há outra", "metahub" in src, src); b.close()
with sync_playwright() as p:
    for a in (("phone", 412, 915), ("tablet", 1280, 800), ("tablet", 800, 1280), ("mac", 1440, 900)): run(p, *a)
bad = res.count(False); print("FALHAS:", bad); raise SystemExit(1 if bad else 0)
