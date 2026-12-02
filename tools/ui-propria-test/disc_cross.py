"""Provas cruzadas de Descobrir: app atual e UI nova com os mesmos dados simulados.
Morada ao escolher tipo/catálogo/filtro, pedidos aos catálogos (incl. skip=), abrir o cartão (1.º clique seleciona, 2.º abre), adicionar ao Mais Tarde e marcar visto (o que é gravado), ligações do painel.
Uso: [ENGINE=chromium|webkit] [PROFS=browser,mac] python3 disc_cross.py   (sai com 1 se alguma prova falhar)"""
import os, sys, json, urllib.parse as up
from playwright.sync_api import sync_playwright
from common import *
import estados, mocks
from estados import dcsel, dc_open, dc_hash
def dif(a, b, path=""):
    if type(a) != type(b): return [path + ": tipo"]
    if isinstance(a, dict):
        o = []
        for k in sorted(set(a) | set(b)):
            if k not in a or k not in b: o.append(path + "/" + k + (": só na nova" if k in b else ": só na atual"))
            else: o += dif(a[k], b[k], path + "/" + k)
        return o
    if isinstance(a, list):
        if len(a) != len(b): return [path + ": tamanho %d/%d" % (len(a), len(b))]
        return [x for i, (u, v) in enumerate(zip(a, b)) for x in dif(u, v, path + "[%d]" % i)]
    return [] if a == b else [path + ": %r / %r" % (a, b)]

PROFS = os.environ.get("PROFS", "browser,mac").split(","); ENGINE = os.environ.get("ENGINE", "chromium")
fails = []; oks = 0
def ok(c, name, info=""):
    global oks
    if c: oks += 1; print("OK   ", name, info)
    else: fails.append(name); print("FALHA", name, info)
VOL = ("_mtime", "_ctime", "lastWatched", "timeWatched", "timeOffset", "overallTimeWatched")
def strip(o):
    if isinstance(o, dict): return {k: strip(v) for k, v in o.items() if k not in VOL}
    if isinstance(o, list): return [strip(x) for x in o]
    return o
def sess(b, prof, new, hash_="#/discover"):
    ctx, st = new_ctx(b, prof, native=prof != "browser")
    if new: ctx.add_init_script(estados.AUTH)
    pg = ctx.new_page(); reqs = []
    pg.on("request", lambda r: reqs.append(r.url) if "/catalog/" in r.url else None)
    dc_open(pg, st, new, hash_=hash_, wait=1800); return ctx, st, pg, reqs
def pick(pg, new, sel_i, opt_i):
    pg.locator(dcsel(new, "select")).nth(sel_i).click(); pg.wait_for_timeout(300); pg.locator(dcsel(new, "opt")).nth(opt_i).click(); pg.wait_for_timeout(1500)
def h(pg): return up.unquote(pg.evaluate("location.hash"))

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in PROFS:
        print("===", ENGINE, prof); R = {}
        # 1. morada e pedidos ao escolher cada seletor
        for new in (False, True):
            ctx, st, pg, reqs = sess(b, prof, new); out = [("inicio", h(pg), [u for u in reqs][-1:])]
            for label, si, oi in (("genero", 2, 2), ("tipo", 0, 1), ("catalogo", 1, 1)):
                n = len(reqs)
                try: pick(pg, new, si, oi); out.append((label, h(pg), reqs[n:]))
                except Exception as e: out.append((label, "ERRO " + repr(e)[:80], []))
            R[new] = out; ctx.close()
        for a, c in zip(R[False], R[True]):
            ok(a == c, f"{prof} seletor {a[0]}: morada e pedidos iguais", f"{a[1]} | {c[1]}" if a != c else a[1])
            if a != c: print("   atual:", a, "\n   nova: ", c)
        # 2. mais páginas (skip=)
        R = {}
        for new in (False, True):
            ctx, st, pg, reqs = sess(b, prof, new); pg.mouse.move(600, 500)
            for _ in range(14): pg.mouse.wheel(0, 3000); pg.wait_for_timeout(1800)
            R[new] = [u for u in reqs if "skip=" in u and "skip=250" not in u]; ctx.close()  # o pedido vazio a seguir à última página curta depende do instante do evento de rolagem nas duas apps
        ok(R[False] == R[True] and len(R[True]) >= 1, f"{prof} páginas seguintes: pedidos com skip iguais", str([u.split("/catalog/")[1] for u in R[False]]) + " | " + str([u.split("/catalog/")[1] for u in R[True]]))
        # 3. clicar no cartão: 1.º seleciona, 2.º abre a ficha
        R = {}
        for new in (False, True):
            ctx, st, pg, reqs = sess(b, prof, new); it = pg.locator(dcsel(new, "item")).nth(2); it.click(); pg.wait_for_timeout(700); h1 = h(pg); it.click(); pg.wait_for_timeout(1500)
            R[new] = (h1, h(pg)); ctx.close()
        ok(R[False] == R[True], f"{prof} cartão: 1.º clique seleciona, 2.º abre", f"{R[False]} | {R[True]}")
        # 4. adicionar ao Mais Tarde e marcar visto
        for label, gi in (("adicionar", 0), ("visto", 1)):
            R = {}
            for new in (False, True):
                ctx, st, pg, reqs = sess(b, prof, new); st.puts.clear(); pg.locator(dcsel(new, "grp")).nth(gi).click(); pg.wait_for_timeout(2000)
                R[new] = strip(list(st.puts)); ctx.close()
            d = dif(R[False], R[True]); ok(not d and len(R[True]) == 1, f"{prof} {label}: o que é gravado é igual", str(d[:4]) if d else "")
        # 5. ligação do painel (género) abre o Descobrir com o filtro
        R = {}
        for new in (False, True):
            ctx, st, pg, reqs = sess(b, prof, new); pg.locator(dcsel(new, "chip")).first.click(); pg.wait_for_timeout(1800); R[new] = h(pg); ctx.close()
        ok(R[False] == R[True], f"{prof} ligação do painel: mesma morada", f"{R[False]} | {R[True]}")
    b.close()
print(f"\n{oks} provas OK, {len(fails)} falhas"); sys.exit(1 if fails else 0)
