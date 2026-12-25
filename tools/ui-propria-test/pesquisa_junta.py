"""Pesquisa: os resultados aparecem todos de uma vez, quando a última fonte responde, e já não mudam. Uma fonte presa não prende a pesquisa (6 s).
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 pesquisa_junta.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); bad = []
def seed(st):
    m = lambda i, n, y: {"id": i, "type": "movie", "name": n, "releaseInfo": y, "poster": "https://images.metahub.space/poster/small/%s/img" % i}
    st.tmdb = {"pt-PT:movie": [m("tt13223398", "A Besta", "2022"), m("tt0000555", "A Besta Humana", "1938")]}
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
    if not ok: bad.append(n)
# atrasa os pedidos no próprio browser (a rede de mentira responde logo): o addon TMDB ms1, o Cinemeta ms2; regista cada mudança da grelha
JS = """(function(){var o=window.fetch;window.fetch=function(u,x){var s=String(u&&u.url||u),ms=/tmdb\\.elfhosted/.test(s)?%d:/\\/search=/.test(s)?%d:0;return ms?new Promise(function(r){setTimeout(r,ms)}).then(function(){return o.call(window,u,x)}):o.apply(window,arguments)};
 window.__h=[];var t0=0,last='';setInterval(function(){var n=[].map.call(document.querySelectorAll('.fp-s-item'),function(e){return e.getAttribute('href')}).join();var l=!!document.querySelector('[data-fp=search-loading]');if(!t0&&(l||n))t0=performance.now();if(n!==last){last=n;window.__h.push([Math.round(performance.now()-t0),n?n.split(',').length:0])}},30)})();"""
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in ("phone", "mac"):
        for nome, a, c, lo, hi in (("fontes lentas", 700, 1800, 1700, 5900), ("uma fonte presa", 20000, 100, 5800, 7500)):
            ctx, st = new_ctx(b, prof); seed(st); ctx.add_init_script(JS % (a, c))
            ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
            pg = ctx.new_page(); errs = []; collect_errors(pg, errs); pg.goto(f"{BASE}/ui/index.html#/search?search=a%20besta"); pg.wait_for_selector("[data-fp=search-loading]", timeout=20000)
            pg.wait_for_selector(".fp-s-item", timeout=25000); pg.wait_for_timeout(3500); h = pg.evaluate("window.__h")
            check(f"{prof}, {nome}: aparece tudo de uma vez e não muda", len(h) == 1 and h[0][1] >= 2 and lo <= h[0][0] <= hi, h); check(f"{prof}, {nome}: sem erros", not errs, errs[:2]); ctx.close()
    b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
