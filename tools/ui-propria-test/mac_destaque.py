"""Mac/Windows: o destaque roda com o rato parado em cima da imagem (enche a janela) e não pára ao fim de uma volta; o cartão «Continuar a ver» rola quando há muitos e existe em janelas baixas;
um trailer que não arranca sozinho mostra o leitor do YouTube. Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 mac_destaque.py (IMG_MOCK=1 sem internet)"""
import os, sys
from playwright.sync_api import sync_playwright
import mocks, trailers
from common import PROFILES, NATIVE_JS
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/out"); os.makedirs(OUT, exist_ok=True); BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
bad = []
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
    if not ok: bad.append(n)
RAPIDO = "(function(){var o=setTimeout;window.setTimeout=function(f,t){return o(f,t===8000?700:t)}})()"
YT = "window.YT={Player:function(f,o){var s=this;window.__n=0;s.playVideo=function(){window.__n++};s.pauseVideo=s.mute=s.unMute=s.loadVideoById=s.cueVideoById=s.destroy=function(){};s.isMuted=function(){return true};setTimeout(function(){o.events.onReady()},50)}};window.onYouTubeIframeAPIReady&&window.onYouTubeIframeAPIReady()"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    def nova(w, h, n, rapido=False):
        st = mocks.State(); st.lib = [mocks.lib_item("tt08166%02d" % i, "Filme a meio %d" % i, "movie", i + 1) for i in range(n)]
        c = b.new_context(**{**PROFILES["mac"], "viewport": {"width": w, "height": h}, "locale": "pt-PT", "service_workers": "block"})
        c.add_init_script(NATIVE_JS); mocks.install(c, st); c.add_init_script(AUTH + (";" + RAPIDO if rapido else ""))
        c.route("https://www.youtube.com/iframe_api", lambda r: r.fulfill(status=200, content_type="application/javascript", body=YT)); c.route("https://www.youtube-nocookie.com/**", lambda r: r.fulfill(status=200, content_type="text/html", body="<body style='background:#234'>"))
        pg = c.new_page(); pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-ini-hero:not(.is-loading) .fp-ini-bg", timeout=30000); return c, pg
    c, pg = nova(1440, 900, 1, True); pg.mouse.move(700, 350)
    ver = lambda: pg.evaluate("[].findIndex.call(document.querySelectorAll('.fp-ini-pg'),function(e){return e.classList.contains('is-on')})")
    vis = []
    for _ in range(60): vis.append(ver()); pg.wait_for_timeout(120)
    trocas = sum(1 for x, y in zip(vis, vis[1:]) if x != y); check("com o rato em cima da imagem o destaque muda, e continua depois da primeira volta", trocas >= 7 and len(set(vis)) == 5, [trocas, vis])
    pg.hover(".fp-ini-btn.is-primary"); pg.wait_for_timeout(300); x = ver(); pg.wait_for_timeout(1800); check("com o rato no botão «Ver» não muda", ver() == x, [x, ver()]); c.close()
    for w, h, n in ((1440, 900, 1), (1440, 900, 8), (1000, 700, 8), (1100, 560, 8), (900, 420, 3), (820, 1180, 8)):
        c, pg = nova(w, h, n); pg.wait_for_selector(".fp-ini-nowrow", timeout=20000); pg.wait_for_timeout(1500)
        r = pg.evaluate("""(function(){var q=function(s){var b=document.querySelector(s).getBoundingClientRect();return [b.left,b.top,b.right,b.bottom].map(Math.round)},l=document.querySelector('.fp-ini-now-list');
          return {now:q('.fp-ini-now'),rail:q('.fp-ini-rail'),pan:q('.fp-ini-slide:not(.is-next) .fp-ini-panel'),rows:l.children.length,sh:l.scrollHeight,ch:l.clientHeight,doc:document.scrollingElement.scrollHeight,ih:innerHeight}})()""")
        over = lambda a, z: a[0] < z[2] and z[0] < a[2] and a[1] < z[3] and z[1] < a[3]
        check(f"{w}x{h}, {n} a meio: um só «Continuar a ver», à vista, sem tapar os serviços nem o texto", r["now"][2] > r["now"][0] and r["now"][3] <= r["ih"] and r["rows"] == n and not over(r["now"], r["rail"]) and not over(r["now"], r["pan"]) and pg.get_by_text("Continuar a ver", exact=True).count() == 1, r)
        if n > 3: check(f"{w}x{h}: com {n} o cartão rola", r["sh"] > r["ch"] + 20, r)
        pg.screenshot(path=f"{OUT}/{ENGINE}-mac-{w}x{h}-{n}.png"); c.close()
    # trailers: um leitor de imitação que nunca arranca sozinho, e depois um normal que a janela escondida pára e retoma
    normal = trailers.STUB
    trailers.STUB = YT; c, st, pg, errs, metas = trailers.run(b, "mac", hash_="#/trailers"); pg.wait_for_selector(".fp-trl-frame", state="attached", timeout=30000); pg.wait_for_timeout(1200)
    check("trailer: volta a pedir para tocar", pg.evaluate("window.__n") >= 2, pg.evaluate("window.__n")); check("trailer: enquanto tenta, fica a imagem", pg.locator(".fp-trl-player.is-on").count() == 0)
    pg.wait_for_timeout(5000); check("trailer: se não arranca, aparece o leitor do YouTube para clicar", pg.locator(".fp-trl-player.is-on").count() == 1); c.close()
    trailers.STUB = normal; c, st, pg, errs, metas = trailers.run(b, "mac", hash_="#/trailers"); pg.wait_for_selector(".fp-trl-player.is-on", timeout=30000)
    ESC = "h=>{Object.defineProperty(document,'hidden',{configurable:true,get:()=>h});document.dispatchEvent(new Event('visibilitychange'))}"
    pg.evaluate(ESC, True); pg.wait_for_timeout(200); a = trailers.yt(pg)["state"]; pg.evaluate(ESC, False); pg.wait_for_timeout(400); d = trailers.yt(pg)["state"]
    check("trailer: a janela escondida pára-o e ao voltar continua", a == 2 and d == 1 and not errs, [a, d, errs[:2]]); c.close(); b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
