"""Provas cruzadas dos Addons: a app atual e a UI nova com os mesmos dados simulados (so endereços inventados https://fake-addon-N.test; nunca chaves reais).
Instalar por endereço, desinstalar, protegido, instalar de um catálogo remoto, o que é gravado na conta (addonCollectionSet) e o que a outra app mostra a seguir,
filtros de tipo/catálogo/pesquisa, configurar (window.open), partilhar (ligações, copiar).
Uso: [ENGINE=chromium|webkit] [PROFS=browser,mac,phone] python3 ad_cross.py   (sai com 1 se alguma prova falhar)"""
import os, sys, json, urllib.parse as up
from playwright.sync_api import sync_playwright
from common import *
import estados, mocks
from estados import adsel, ad_addons, ad_details

PROFS = os.environ.get("PROFS", "browser,mac,phone").split(","); ENGINE = os.environ.get("ENGINE", "chromium")
fails = []; oks = 0
def ok(c, name, info=""):
    global oks
    if c: oks += 1; print("OK   ", name, info)
    else: fails.append(name); print("FALHA", name, info)

mocks.fake_addon(1, "Addon Novo", configurable=True)
mocks.fake_addon(11, "Pede confiança", resources=["stream", "library"])
STOP_OPEN = "window.__opened=[];window.open=function(u){window.__opened.push(String(u));return null};"
CARD_T = {False: "Array.from(document.querySelectorAll('[class*=addons-list-container] [class*=addon-container] [class*=name-container]')).map(e=>e.textContent.trim())",
          True: "Array.from(document.querySelectorAll('.fp-ad-card .fp-ad-name')).map(e=>e.textContent.trim())"}

def session(b, prof, new, extra=1, hash_="#/addons", addons=None):
    ctx, st = new_ctx(b, prof, native=prof != "browser"); ctx.add_init_script(STOP_OPEN)
    if new: ctx.add_init_script(estados.AUTH)
    pg = ctx.new_page(); estados.ad_open(pg, st, new, hash_=hash_, extra=extra, addons=addons, wait=1500)
    return ctx, st, pg
def names(pg, new): return pg.evaluate(CARD_T[new])
def OPT(new, prof): return adsel(new, 'opt') if not (new and prof == 'phone') else '.fp-md .fp-lib-opt:visible'
def last_green(pg, new): pg.locator(adsel(new, "confirm")).last.click()
def dif(a, b, path=""):
    if type(a) != type(b): return [path + ": tipo " + type(a).__name__ + "/" + type(b).__name__]
    if isinstance(a, dict):
        o = []
        for k in sorted(set(a) | set(b)):
            if k not in a or k not in b: o.append(path + "/" + k + (": só na nova" if k in b else ": só na atual"))
            else: o += dif(a[k], b[k], path + "/" + k)
        return o
    if isinstance(a, list):
        if len(a) != len(b): return [path + ": tamanho %d/%d" % (len(a), len(b))]
        o = []
        for i, (x, y) in enumerate(zip(a, b)): o += dif(x, y, path + "[%d]" % i)
        return o
    return [] if a == b else [path + ": %r / %r" % (a, b)]
def clean(sets):  # só o que interessa: ordem, endereço, bandeiras e manifesto
    return [[{"u": a["transportUrl"], "f": a.get("flags"), "m": a["manifest"]} for a in s] for s in sets]

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in PROFS:
        print("===", ENGINE, prof); res = {}
        # ---------- 1. instalar por endereço ----------
        for new in (False, True):
            ctx, st, pg = session(b, prof, new)
            pg.click(adsel(new, "add")); pg.wait_for_timeout(400); pg.fill(adsel(new, "url"), FA1 := estados.FA1); pg.press(adsel(new, "url"), "Enter"); pg.wait_for_timeout(1500)
            ok(pg.evaluate("location.hash").find("addon=") > 0 or pg.evaluate("location.search").find("addon=") > 0, f"{prof} {'nova' if new else 'atual'}: endereço válido abre a ficha (?addon=)")
            last_green(pg, new); pg.wait_for_timeout(1800)
            res[("inst", new)] = (clean(st.addon_sets), names(pg, new), [a["transportUrl"] for a in st.addons]); ctx.close()
        a, c = res[("inst", False)], res[("inst", True)]
        ok(len(a[0]) == 1 and len(c[0]) == 1, f"{prof} instalar: uma gravação em cada app", f"atual={len(a[0])} nova={len(c[0])}")
        ok(a[0] == c[0], f"{prof} instalar: mesma lista gravada (ordem, endereços, bandeiras, manifestos)", str(dif(a[0], c[0])[:8]))
        ok(a[2][-1] == c[2][-1] == FA1, f"{prof} instalar: o addon novo fica no fim da lista")
        ok(a[1] == c[1] and "Addon Novo" in c[1], f"{prof} instalar: a lista mostra o mesmo a seguir", f"{a[1]} / {c[1]}")
        # a outra app lê o que a primeira gravou
        for first, second in ((True, False), (False, True)):
            lst = json.loads(json.dumps(res[("inst", first)][0][0])); addons = [{"transportUrl": x["u"], "transportName": "http", "flags": x["f"], "manifest": x["m"]} for x in lst]
            ctx, st, pg = session(b, prof, second, extra=0, addons=addons); n = names(pg, second); ctx.close()
            ok("Addon Novo" in n and n[-1] == "Addon Novo", f"{prof} instalado na {'nova' if first else 'atual'}: a {'nova' if second else 'atual'} mostra-o no fim", f"{n}")
        # ---------- 2. desinstalar, e o protegido fica ----------
        for idx, label in ((1, "desinstalar"), (0, "protegido")):
            for new in (False, True):
                ctx, st, pg = session(b, prof, new)
                pg.locator(adsel(new, "uninst")).nth(idx).click(); pg.wait_for_timeout(1800)
                if pg.locator(adsel(new, "uninstm")).count() and pg.locator(adsel(new, "uninstm")).first.is_visible():
                    pg.locator(adsel(new, "uninstm")).last.click(); pg.wait_for_timeout(1500)
                res[(label, new)] = (clean(st.addon_sets), names(pg, new)); ctx.close()
            a, c = res[(label, False)], res[(label, True)]
            ok(a[0] == c[0], f"{prof} {label}: mesma gravação", str(dif(a[0], c[0])[:8]))
            ok(a[1] == c[1], f"{prof} {label}: mesma lista a seguir", f"{a[1]} / {c[1]}")
            if label == "protegido": ok("Cinemeta" in c[1], f"{prof} o Cinemeta (protegido) continua instalado")
            else: ok("Torrentio" not in c[1] and "Torrentio" not in str(c[0]), f"{prof} desinstalar: o addon sai da lista e da gravação")
        # ---------- 3. instalar de um catálogo remoto ----------
        h = "#/addons/all/" + up.quote("https://fake-addon-4.test/manifest.json", safe="") + "/community"
        for new in (False, True):
            ctx, st, pg = session(b, prof, new, hash_=h); pg.wait_for_timeout(1500)
            avail = names(pg, new)
            pg.locator(adsel(new, "inst")).first.click(); pg.wait_for_timeout(1500)
            if pg.locator(adsel(new, "confirm")).count() and pg.locator(adsel(new, "confirm")).last.is_visible(): last_green(pg, new); pg.wait_for_timeout(1500)
            res[("cat", new)] = (clean(st.addon_sets), avail); ctx.close()
        a, c = res[("cat", False)], res[("cat", True)]
        ok(a[1] == c[1] and len(c[1]) > 0, f"{prof} catálogo remoto: mesmos addons listados", f"{a[1]} / {c[1]}")
        ok(len(a[0]) == len(c[0]) == 1 and a[0] == c[0], f"{prof} catálogo remoto: instalar grava o mesmo", str(dif(a[0], c[0])[:8]))
        # ---------- 4. filtros de tipo, catálogo e pesquisa ----------
        for new in (False, True):
            ctx, st, pg = session(b, prof, new, extra=1); out = {}
            for hh in ("#/addons/movie", "#/addons/series", "#/addons/channel", "#/addons/tv", "#/addons/anime", "#/addons/other", "#/addons"):
                pg.evaluate(f"location.hash='{hh}'"); pg.wait_for_timeout(900); out[hh] = names(pg, new)
            for q in ("tor", "TORR", "descrição", "zzz", "  "):
                pg.evaluate("location.hash='#/addons'"); pg.wait_for_timeout(500)
                pg.fill(adsel(new, "search"), q); pg.wait_for_timeout(500); out["q:" + q] = names(pg, new)
            res[("filt", new)] = out; ctx.close()
        a, c = res[("filt", False)], res[("filt", True)]
        for k in a: ok(a[k] == c[k], f"{prof} filtro {k}: mesmos addons", f"{a[k]} / {c[k]}" if a[k] != c[k] else f"({len(c[k])})")
        # hashes ao escolher no seletor
        for new in (False, True):
            ctx, st, pg = session(b, prof, new, extra=1)
            if prof == "phone": pg.click(adsel(new, "filter")); pg.wait_for_timeout(600)
            sel = pg.locator(adsel(new, "select") if prof != "phone" else ("[class*=modals-container] [class*=multiselect-menu] >> [class*=button-]" if not new else ".fp-md .fp-lib-select-btn"))
            sel.nth(1).click(); pg.wait_for_timeout(400); pg.locator(OPT(new, prof)).nth(2).click(); pg.wait_for_timeout(800); h2 = pg.evaluate("location.hash")
            pg.evaluate("location.hash='#/addons'"); pg.wait_for_timeout(500)
            if prof == "phone" and pg.locator(adsel(new, "modal")).count() == 0: pg.click(adsel(new, "filter")); pg.wait_for_timeout(600)
            sel.nth(0).click(); pg.wait_for_timeout(400); opts = pg.locator(OPT(new, prof)); n_o = opts.count(); opts.nth(1).click(); pg.wait_for_timeout(1000)
            res[("hash", new)] = (h2, n_o, pg.evaluate("location.hash")); ctx.close()
        ok(res[("hash", False)] == res[("hash", True)] and res[("hash", True)][0] != "#/addons", f"{prof} escolher tipo/catálogo: mesmos endereços", f"{res[('hash', False)]} / {res[('hash', True)]}")
        # ---------- 5. configurar e partilhar ----------
        for new in (False, True):
            ctx, st, pg = session(b, prof, new, extra=1)
            pg.locator(adsel(new, "cfg")).first.click(); pg.wait_for_timeout(800); opened = pg.evaluate("window.__opened")
            pg.locator(adsel(new, "share")).nth(1).click(); pg.wait_for_timeout(900)
            root = "[class*=modals-container]" if not new else ".fp-md"
            hrefs = pg.evaluate("(r)=>Array.from(document.querySelectorAll(r+' a[href]')).map(a=>a.getAttribute('href'))", root)
            val = pg.evaluate("(r)=>{const i=document.querySelector(r+' input');return i&&i.value}", root)
            pg.click(adsel(new, "copy")); pg.wait_for_timeout(700)
            toast = pg.evaluate("Array.from(document.querySelectorAll('[class*=toast-item-container], .fp-toast')).map(e=>e.textContent.trim())")
            res[("cfg", new)] = (opened, hrefs, val, toast); ctx.close()
        a, c = res[("cfg", False)], res[("cfg", True)]
        ok(a[0] == c[0] and len(c[0]) == 1 and c[0][0].endswith("/configure"), f"{prof} configurar: abre …/configure", f"atual={a[0]} nova={c[0]}")
        ok(a[1] == c[1] and len(c[1]) == 3, f"{prof} partilhar: mesmas 3 ligações", f"{a[1]} / {c[1]}")
        ok(a[2] == c[2], f"{prof} partilhar: mesmo endereço no campo")
        ok(a[3] == c[3] and len(c[3]) == 1, f"{prof} copiar: mesmo aviso", f"{a[3]} / {c[3]}")
    b.close()
print(f"\n{oks} OK, {len(fails)} FALHAS")
for f in fails: print("  -", f)
sys.exit(1 if fails else 0)
