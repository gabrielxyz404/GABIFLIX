"""Etapa de troca: a UI própria é a normal ao abrir a raiz do site. Primeira abertura depois da atualização com sessão já existente (sem novo login),
interruptor ?ui=off (e que fica guardado), ?ui=nova, endereço (#/...) preservado, ecrãs que passam à app atual, e a ponte nativa (player) na UI nova.
Uso: [ENGINE=chromium|webkit] [PROFS=browser,mac,phone] python3 troca_test.py   (sai com 1 se alguma prova falhar)"""
import os, sys, json
from playwright.sync_api import sync_playwright
from common import *
import estados, mocks
ENGINE = os.environ.get("ENGINE", "chromium"); PROFS = os.environ.get("PROFS", "browser,mac,phone").split(",")
fails = []; oks = 0
def ok(c, name, info=""):
    global oks
    if c: oks += 1; print("OK   ", name, info)
    else: fails.append(name); print("FALHA", name, info)
def is_new(pg): return "/ui/" in pg.url
def old_marker(pg): return pg.evaluate("!!document.querySelector('[class*=horizontal-nav-bar], [class*=nav-bar-container], [data-service]') && !document.querySelector('.fp-top')")
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in PROFS:
        print("===", ENGINE, prof); native = prof != "browser"
        # 1. primeira abertura depois da atualização: a sessão já existe na app anterior (profile no localStorage), sem nenhum sinal de UI
        ctx, st = new_ctx(b, prof, native=native); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        estados.old_login(pg, st); pg.evaluate("localStorage.removeItem('fp-ui'); sessionStorage.clear()"); errs.clear()
        keys = []; pg.on("request", lambda r: keys.append(r.post_data or "") if "/api/" in r.url else None)
        pg.goto(BASE + "/index.html"); pg.wait_for_selector("[data-service]", timeout=25000); pg.wait_for_timeout(2500)
        ok(is_new(pg), f"{prof} raiz sem sinal abre a UI própria", pg.url)
        ok(pg.evaluate("!document.querySelector('.fp-intro')"), f"{prof} sem novo login (a sessão da app anterior serve)")
        ok(any("fake-auth-key" in k for k in keys), f"{prof} os pedidos à conta usam a mesma sessão", f"{len(keys)} pedidos")
        ok(pg.evaluate("document.documentElement.getAttribute('data-fp-app')") == {"browser": "web", "mac": "mac", "phone": "android"}[prof], f"{prof} reconhece a app", pg.evaluate("document.documentElement.getAttribute('data-fp-app')"))
        ok(not errs, f"{prof} sem erros na consola", str(errs[:2]))
        # ponte nativa: tocar num título com fonte guardada chama o player nativo
        if native:
            pg.goto(BASE + "/index.html#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play", timeout=20000); pg.wait_for_timeout(1500)
            ok(is_new(pg) and pg.evaluate("typeof window.GabiFlixNative.playSession") == "function", f"{prof} ficha na UI nova com a ponte nativa presente")
        # 2. endereço preservado
        pg.goto(BASE + "/index.html#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play", timeout=20000)
        ok(is_new(pg) and pg.evaluate("location.hash") == "#/detail/movie/tt0816692", f"{prof} o endereço #/... é preservado", pg.evaluate("location.hash"))
        pg.goto(BASE + "/index.html#/metadetails/movie/tt0816692"); pg.wait_for_selector(".fp-d-play", timeout=20000)
        ok(is_new(pg), f"{prof} metadetails abre a ficha")
        # 3. interruptor de emergência
        pg.goto(BASE + "/index.html?ui=off#/"); pg.wait_for_selector("[data-service]", timeout=25000); pg.wait_for_timeout(1500)
        ok(not is_new(pg) and old_marker(pg), f"{prof} ?ui=off abre a app anterior", pg.url)
        ok(pg.evaluate("!!JSON.parse(localStorage.getItem('profile')||'{}').auth"), f"{prof} a sessão continua na app anterior")
        pg.goto(BASE + "/index.html"); pg.wait_for_selector("[data-service]", timeout=25000); pg.wait_for_timeout(1000)
        ok(not is_new(pg), f"{prof} o interruptor fica guardado (a raiz continua na app anterior)")
        pg.goto(BASE + "/index.html?ui=nova"); pg.wait_for_selector("[data-service]", timeout=25000); pg.wait_for_timeout(1000)
        ok(is_new(pg), f"{prof} ?ui=nova volta a ligar a UI própria")
        # 4. ?ui=off dentro da própria UI nova
        pg.goto(BASE + "/ui/index.html?ui=off#/"); pg.wait_for_timeout(3000)
        ok(not is_new(pg), f"{prof} ?ui=off dentro de /ui/ também volta atrás", pg.url)
        pg.evaluate("localStorage.removeItem('fp-ui')")
        # 5. ecrãs que ainda passam à app atual: Calendário (e Menu do Mac) e o leitor da web
        pg.goto(BASE + "/index.html#/calendar"); pg.wait_for_timeout(3500)
        ok(not is_new(pg) and pg.evaluate("location.hash") == "#/calendar", f"{prof} Calendário passa à app atual", pg.url)
        pg2 = ctx.new_page(); pg2.goto(BASE + "/index.html"); pg2.wait_for_selector("[data-service]", timeout=25000); pg2.wait_for_timeout(1000)
        ok(is_new(pg2), f"{prof} num separador novo volta à UI própria (a passagem só vale na sessão)"); ctx.close()
        # 6. sem sessão: abre a Início (como a app atual, que não obriga a entrar) e o login continua a um toque
        ctx, st = new_ctx(b, prof, native=native); pg = ctx.new_page(); pg.goto(BASE + "/index.html"); pg.wait_for_selector("[data-service]", timeout=25000); pg.wait_for_timeout(1500)
        ok(is_new(pg) and pg.evaluate("!document.querySelector('.fp-intro')"), f"{prof} sem sessão: a Início abre (sem obrigar a entrar)", pg.url); ctx.close()
        ctx, st = new_ctx(b, prof, native=native); pg = ctx.new_page(); pg.goto(BASE + "/index.html#/intro"); pg.wait_for_selector(".fp-intro", timeout=25000)
        ok(is_new(pg), f"{prof} sem sessão: #/intro mostra o login da UI nova", pg.url); ctx.close()
    b.close()
print(f"\n{oks} provas OK, {len(fails)} falhas"); sys.exit(1 if fails else 0)
