"""Rotas: intro, 404, aliases (metadetails), Continuar a ver e Calendário na UI nova contra a app atual.
Uso: [ENGINE=chromium|webkit] python3 rotas_cross.py   (sai com 1 se alguma prova falhar)"""
import os, sys
from playwright.sync_api import sync_playwright
from common import *
import estados, mocks
ENGINE = os.environ.get("ENGINE", "chromium"); PROFS = os.environ.get("PROFS", "browser,phone").split(",")
fails = []; oks = 0
def ok(c, name, info=""):
    global oks
    if c: oks += 1; print("OK   ", name, info)
    else: fails.append(name); print("FALHA", name, info)
T = "document.body.innerText.replace(/\\s+/g,' ')"
def open_(b, prof, new, h, signed=True):
    ctx, st = new_ctx(b, prof, native=False)
    if new and signed: ctx.add_init_script(estados.AUTH)
    pg = ctx.new_page()
    if signed:
        if new: estados.new_open(pg, h)
        else: estados.old_open(pg, st, h)
    else: pg.goto(BASE + ("/ui/index.html" if new else "/index.html?ui=off") + h)
    pg.wait_for_timeout(3500); return ctx, pg
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in PROFS:
        print("===", ENGINE, prof)
        for signed in (True, False):
            for h in ("#/intro", "#/board", "#/nada/outra", "#/metadetails/movie/" + estados.MOVIE):
                R = {}
                for new in (False, True):
                    ctx, pg = open_(b, prof, new, h, signed); R[new] = (pg.evaluate("location.hash"), pg.evaluate(T) + (" ##DET" if pg.evaluate("!!document.querySelector('.fp-d-play, .gf-d-play, .fp-d-ep')") else "")); ctx.close()
                t = lambda x: ("404" if "Página não encontrada" in x else "login" if ("Iniciar sessão" in x or "Entrar" in x or "Agora não" in x) else "detalhe" if ("##DET" in x or "Marcar como visto" in x or "Mais Tarde" in x and "Gosto" in x or "Adicionar ao Mais Tarde" in x) else "inicio" if "Netflix" in x else "outro")
                a, c = R[False], R[True]
                if prof == "phone" and h.startswith("#/metadetails") and t(a[1]) == "outro": ok(t(c[1]) == "detalhe", f"{prof} metadetails: a app atual mostra o ecrã em branco no celular; a nova abre a ficha", f"nova={c[0]} {t(c[1])}"); continue
                ok(t(a[1]) == t(c[1]) and (a[0] == c[0] or h.startswith("#/intro") and signed), f"{prof} {'com' if signed else 'sem'} sessão {h[:24]}: mesmo resultado", f"atual={a[0]} {t(a[1])} | nova={c[0]} {t(c[1])}")
        # Continuar a ver: vai para o Início (decisão); Calendário continua na app atual
        ctx, pg = open_(b, prof, True, "#/continuewatching"); ok(pg.evaluate("location.hash") in ("#/", "") and "Netflix" in pg.evaluate(T), f"{prof} continuewatching vai para o Início", pg.evaluate("location.hash")); ctx.close()
        ctx, pg = open_(b, prof, True, "#/continuewatching/movie"); ok(pg.evaluate("location.hash") in ("#/", ""), f"{prof} continuewatching/movie vai para o Início"); ctx.close()
        ctx, st = new_ctx(b, prof, native=False); pg = ctx.new_page(); estados.old_login(pg, st); pg.evaluate("localStorage.removeItem('fp-ui'); sessionStorage.clear()"); pg.goto(BASE + "/index.html#/calendar/2026/5"); pg.wait_for_timeout(4000); ok("/ui/" not in pg.url and pg.evaluate("location.hash") == "#/calendar/2026/5" and "maio" in pg.evaluate(T), f"{prof} calendário passa à app atual", pg.url[-40:] + " " + pg.evaluate("location.hash")); ctx.close()
    b.close()
print(f"\n{oks} provas OK, {len(fails)} falhas"); sys.exit(1 if fails else 0)
