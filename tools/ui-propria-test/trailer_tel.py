"""Prova do trailer DENTRO da app no telemóvel (perfil phone, UA GabiFlixApp/android), 412x915 e horizontal 915x412.
 1. Carregar em Trailer: nenhuma janela nova (window.open nem popup), nenhuma navegação do quadro principal, nenhum pedido a youtube.com/watch ou m.youtube.com;
    cria a sobreposição com a moldura youtube-nocookie.com/embed/<id> (autoplay, playsinline, ecrã inteiro permitido, sem allow-popups/allow-top-navigation) e o leitor (YT.Player) ligado a ela.
 2. Voltar (gfBack, o que o botão Voltar do Android chama) fecha o trailer e deixa a ficha; também o ✕ e Escape; reabre e fecha sem sobras (leitor destruído, sem janela).
 3. Erro 153 (e 101, 150, 152): mensagem dentro da app "Este trailer não pode ser visto dentro da app" com o botão "Abrir no YouTube"; nada abre sozinho; só o clique abre.
    Erro 100: mensagem sem botão. API do YouTube que não carrega: mensagem, sem sair.
 4. Horizontal: a moldura enche a altura, 16:9, sem sair do ecrã.
 5. Navegador (sem GabiFlixApp): continua a abrir o endereço do YouTube como antes e sem sobreposição.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 trailer_tel.py. Só dados inventados; o YouTube é simulado (nenhum pedido sai)."""
import json, os, sys
from playwright.sync_api import sync_playwright
import ficha_mac as fm
from ficha_mac import check, ctx_for, go, meta_edit, MOVIE, ENGINE, OUT, BASE, EXE, results
import common

STUB = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "trailer_stub.js")).read()
PAGE = "<!doctype html><meta charset=utf-8><body style='margin:0;background:#101820;color:#fff;font:600 28px sans-serif;display:flex;align-items:center;justify-content:center;height:100vh'>PLAYER SIMULADO (teste automático, não é o YouTube)"

def trailer_with(yt):
    def f(d): d["trailerStreams"] = [{"title": "Trailer", "ytId": yt}]
    return meta_edit(f)

def prep(yt, api="stub"):
    inner = trailer_with(yt)
    def p(ctx, st):
        inner(ctx, st)
        if api == "stub": ctx.route("https://www.youtube.com/iframe_api", lambda r: r.fulfill(status=200, content_type="application/javascript", body=STUB))
        else: ctx.route("https://www.youtube.com/iframe_api", lambda r: r.abort())
        ctx.route("https://www.youtube-nocookie.com/**", lambda r: r.fulfill(status=200, content_type="text/html", body=PAGE))
    return p

def arm(ctx, pg, log):
    ctx.on("page", lambda p: log["popups"].append(p.url))
    pg.on("request", lambda r: log["reqs"].append(r.url))
    pg.on("framenavigated", lambda f: log["navs"].append(f.url) if f == pg.main_frame else None)

def opened(pg): return pg.evaluate("window.__opened")
def present(pg): return pg.locator("[data-fp=trailer-view]").count() == 1

def run(b):
    t = f"{ENGINE} phone412"
    # ---------- 1 e 2: abrir, tocar, fechar ----------
    ctx, st = ctx_for(b, "phone", prep("abc123XYZ")); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs); log = {"popups": [], "reqs": [], "navs": []}
    go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]"); arm(ctx, pg, log); url0 = pg.url
    check(f"{t} UA do app reconhecido (FP.app=android)", pg.evaluate("FP.app") == "android", pg.evaluate("FP.app"))
    pg.click("[data-fp=trailer]"); pg.wait_for_selector("[data-fp=trailer-frame]", timeout=5000); pg.wait_for_timeout(900)
    ifr = pg.evaluate("(function(){var f=document.querySelector('[data-fp=trailer-frame]');return {src:f.src,sb:f.getAttribute('sandbox'),al:f.getAttribute('allow'),fs:f.hasAttribute('allowfullscreen')}})()")
    check(f"{t} Trailer: o leitor aparece dentro da app (sobreposição)", present(pg) and pg.locator("[data-fp=trailer-close]").is_visible(), "")
    check(f"{t} Trailer: moldura youtube-nocookie.com/embed/<id> com autoplay e playsinline", ifr["src"].startswith("https://www.youtube-nocookie.com/embed/abc123XYZ?") and "autoplay=1" in ifr["src"] and "playsinline=1" in ifr["src"] and "enablejsapi=1" in ifr["src"], ifr["src"][:140])
    check(f"{t} Trailer: ecrã inteiro permitido; sandbox sem allow-popups nem allow-top-navigation", ifr["fs"] and "fullscreen" in ifr["al"] and "autoplay" in ifr["al"] and "allow-popups" not in ifr["sb"] and "allow-top-navigation" not in ifr["sb"], ifr)
    check(f"{t} Trailer: nenhuma janela nem window.open", opened(pg) == [] and log["popups"] == [], (opened(pg), log["popups"]))
    check(f"{t} Trailer: o quadro principal não navegou e o endereço é o mesmo", log["navs"] == [] and pg.url == url0, (log["navs"], pg.url))
    check(f"{t} Trailer: nenhum pedido a youtube.com/watch nem m.youtube.com", not [u for u in log["reqs"] if "/watch" in u or "m.youtube.com" in u], [u for u in log["reqs"] if "youtube" in u])
    yt = pg.evaluate("window.__yt")
    check(f"{t} Trailer: o leitor (YT.Player) foi criado sobre a moldura e mandou tocar", len(yt["created"]) == 1 and yt["created"][0]["tag"] == "IFRAME" and yt["created"][0]["id"] == "abc123XYZ" and "play" in yt["calls"], yt)
    pg.screenshot(path=f"{OUT}/{ENGINE}-phone-trailer-retrato.png", animations="disabled")
    r = pg.evaluate("(function(){var f=document.querySelector('[data-fp=trailer-frame]').getBoundingClientRect();return {w:f.width,h:f.height,l:f.left,t:f.top,iw:innerWidth,ih:innerHeight}})()")
    check(f"{t} Trailer: retrato, a moldura ocupa a largura toda em 16:9", abs(r["w"] - r["iw"]) < 1.5 and abs(r["w"] / r["h"] - 16 / 9) < 0.05, r)
    # horizontal
    pg.set_viewport_size({"width": 915, "height": 412}); pg.wait_for_timeout(500)
    r = pg.evaluate("(function(){var f=document.querySelector('[data-fp=trailer-frame]').getBoundingClientRect();return {w:f.width,h:f.height,l:f.left,t:f.top,iw:innerWidth,ih:innerHeight,sw:document.scrollingElement.scrollWidth}})()")
    check(f"{t} Horizontal: a moldura enche a altura, 16:9, dentro do ecrã e sem rolagem lateral", abs(r["h"] - r["ih"]) < 1.5 and abs(r["w"] / r["h"] - 16 / 9) < 0.05 and r["l"] >= -0.5 and r["l"] + r["w"] <= r["iw"] + 0.5 and r["sw"] <= r["iw"], r)
    check(f"{t} Horizontal: o ✕ continua à vista", pg.locator("[data-fp=trailer-close]").is_visible(), "")
    pg.screenshot(path=f"{OUT}/{ENGINE}-phone-trailer-horizontal.png", animations="disabled")
    pg.set_viewport_size({"width": 412, "height": 915}); pg.wait_for_timeout(300)
    # Voltar do Android = gfBack
    back = pg.evaluate("String(window.gfBack())")
    check(f"{t} Voltar (gfBack): fecha o trailer (devolve true) e fica na ficha", back == "true" and not present(pg) and pg.locator("[data-fp=trailer]").is_visible() and "#/detail/movie/" in pg.url, (back, pg.url))
    check(f"{t} Voltar: o leitor foi destruído e nada abriu fora", pg.evaluate("window.__yt.destroyed") == 1 and opened(pg) == [] and log["popups"] == [], pg.evaluate("window.__yt.destroyed"))
    back2 = pg.evaluate("String(window.gfBack())")
    check(f"{t} Voltar sem trailer: volta ao comportamento de antes (none)", back2 == "none", back2)
    # ✕ e Escape
    pg.click("[data-fp=trailer]"); pg.wait_for_selector("[data-fp=trailer-view]"); pg.click("[data-fp=trailer-close]"); pg.wait_for_timeout(200)
    check(f"{t} ✕ fecha o trailer", not present(pg), "")
    pg.click("[data-fp=trailer]"); pg.wait_for_selector("[data-fp=trailer-view]"); pg.keyboard.press("Escape"); pg.wait_for_timeout(200)
    check(f"{t} Escape fecha o trailer", not present(pg) and pg.locator("iframe").count() == 0, "")
    check(f"{t} Trailer repetido: um leitor por abertura, nada saiu para fora", len(pg.evaluate("window.__yt.created")) == 3 and opened(pg) == [] and log["popups"] == [], (len(pg.evaluate("window.__yt.created")), opened(pg)))
    check(f"{t} Trailer: 0 erros na consola", not errs, errs[:2])
    ctx.close()

    # ---------- 3. erros do leitor ----------
    for code in (153, 152, 150, 101):
        ctx, st = ctx_for(b, "phone", prep(f"ERR{code}abc12")); pg = ctx.new_page(); log = {"popups": [], "reqs": [], "navs": []}
        go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800); arm(ctx, pg, log)
        pg.click("[data-fp=trailer]"); pg.wait_for_selector(".fp-tr-msg", timeout=5000); pg.wait_for_timeout(500)
        txt = pg.inner_text(".fp-tr-msg")
        check(f"{t} Erro {code}: mensagem dentro da app e botão 'Abrir no YouTube'", "Este trailer não pode ser visto dentro da app" in txt and pg.locator("[data-fp=trailer-open]").is_visible() and pg.inner_text("[data-fp=trailer-open]") == "Abrir no YouTube", txt)
        check(f"{t} Erro {code}: nada abriu sozinho", opened(pg) == [] and log["popups"] == [] and log["navs"] == [], (opened(pg), log["popups"]))
        if code == 153:
            pg.screenshot(path=f"{OUT}/{ENGINE}-phone-trailer-erro153.png", animations="disabled")
            pg.click("[data-fp=trailer-open]"); pg.wait_for_timeout(300)
            check(f"{t} Erro 153: só o clique em 'Abrir no YouTube' abre o endereço", opened(pg) == [f"https://www.youtube.com/watch?v=ERR153abc12"] and present(pg), opened(pg))
            check(f"{t} Erro 153: Voltar fecha a mensagem", pg.evaluate("String(window.gfBack())") == "true" and not present(pg), "")
        ctx.close()
    ctx, st = ctx_for(b, "phone", prep("ERR100abc12")); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800)
    pg.click("[data-fp=trailer]"); pg.wait_for_selector(".fp-tr-msg", timeout=5000)
    check(f"{t} Erro 100: mensagem 'já não está disponível', sem botão", "já não está disponível" in pg.inner_text(".fp-tr-msg") and pg.locator("[data-fp=trailer-open]").count() == 0 and opened(pg) == [], pg.inner_text(".fp-tr-msg"))
    ctx.close()
    ctx, st = ctx_for(b, "phone", prep("abc123XYZ", api="falha")); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800)
    pg.click("[data-fp=trailer]"); pg.wait_for_selector(".fp-tr-msg", timeout=8000)
    check(f"{t} API do YouTube sem rede: mensagem dentro da app e nada abre sozinho", "Sem ligação" in pg.inner_text(".fp-tr-msg") and opened(pg) == [], pg.inner_text(".fp-tr-msg"))
    ctx.close()

    # ---------- 4b. a carregar e foco dentro da janela ----------
    HANG = "window.YT={Player:function(){}};setTimeout(function(){window.onYouTubeIframeAPIReady&&window.onYouTubeIframeAPIReady()},0);"
    def prep_hang(ctx, st):
        trailer_with("abc123XYZ")(ctx, st)
        ctx.route("https://www.youtube.com/iframe_api", lambda r: r.fulfill(status=200, content_type="application/javascript", body=HANG))
        ctx.route("https://www.youtube-nocookie.com/**", lambda r: r.fulfill(status=200, content_type="text/html", body=PAGE))
    ctx, st = ctx_for(b, "phone", prep_hang); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800)
    pg.click("[data-fp=trailer]"); pg.wait_for_selector("[data-fp=trailer-frame]", timeout=5000); pg.wait_for_timeout(400)
    check(f"{t} A carregar: enquanto o leitor não está pronto aparece 'A carregar…' (aviso de estado) por cima da moldura", pg.locator(".fp-tr-load").is_visible() and "A carregar…" in pg.inner_text(".fp-tr-load") and pg.get_attribute(".fp-tr-load", "role") == "status", "")
    inside = []
    for _ in range(6):
        pg.keyboard.press("Tab"); pg.wait_for_timeout(60); inside.append(pg.evaluate("!!document.activeElement.closest('[data-fp=trailer-view]')"))
    for _ in range(3):
        pg.keyboard.press("Shift+Tab"); pg.wait_for_timeout(60); inside.append(pg.evaluate("!!document.activeElement.closest('[data-fp=trailer-view]')"))
    check(f"{t} Tab e Shift+Tab ficam dentro da janela do trailer", all(inside), inside)
    ctx.close()
    ctx, st = ctx_for(b, "phone", prep("abc123XYZ")); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800)
    pg.click("[data-fp=trailer]"); pg.wait_for_selector("[data-fp=trailer-frame]", timeout=5000); pg.wait_for_timeout(900)
    check(f"{t} Leitor pronto: o 'A carregar…' sai", pg.locator(".fp-tr-load").count() == 0, "")
    ctx.close()
    ctx, st = ctx_for(b, "phone", prep("ERR153abc12")); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800)
    pg.click("[data-fp=trailer]"); pg.wait_for_selector(".fp-tr-msg", timeout=5000)
    check(f"{t} 'Abrir no YouTube' é uma ligação a sério (a[href]) e mostra o contorno de foco com o teclado", pg.evaluate("(function(){var a=document.querySelector('[data-fp=trailer-open]');return a.tagName==='A'&&a.getAttribute('href')==='https://www.youtube.com/watch?v=ERR153abc12'&&a.rel.indexOf('noopener')>=0})()"), "")
    pg.keyboard.press("Tab"); pg.wait_for_timeout(100)
    check(f"{t} Foco visível no ✕ do trailer (contorno)", pg.evaluate("(function(){var e=document.activeElement;return !!e.closest('[data-fp=trailer-view]')&&getComputedStyle(e).outlineStyle==='solid'&&parseFloat(getComputedStyle(e).outlineWidth)>=2})()"), pg.evaluate("document.activeElement.className"))
    ctx.close()

    # ---------- 5. navegador (sem o app) ----------
    ctx, st = ctx_for(b, "browser", prep("abc123XYZ")); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", 800)
    pg.click("[data-fp=trailer]"); pg.wait_for_timeout(500)
    check(f"{t} Navegador: continua a abrir o YouTube como antes, sem sobreposição", opened(pg) == ["https://www.youtube.com/watch?v=abc123XYZ"] and not present(pg), opened(pg))
    ctx.close()

def main():
    with sync_playwright() as p:
        kw = {"executable_path": EXE, "args": ["--no-sandbox"]} if EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        try: run(b)
        except Exception as e: check(f"{ENGINE}: prova inteira", False, repr(e)[:280])
        b.close()
    json.dump(results, open(f"{OUT}/resultado-trailer-tel-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK")
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    common.BASE = BASE
    main()
