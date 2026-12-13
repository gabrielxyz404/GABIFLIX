"""A raiz do site é só um desvio para ui/. As apps já instaladas (Android e Mac) ainda abrem a raiz: esta prova abre-a como elas (agente de utilizador da app, ponte nativa simulada, o endereço do site
com e sem parâmetros) e confere que chegam à UI com os parâmetros e o #/... intactos, sem erros e sem pedir nada à app antiga (que já não está no site).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 raiz_leve.py   (só dados inventados)"""
import json, os, sys, urllib.request
import ficha_mac as fm
from ficha_mac import ctx_for, check, results
from playwright.sync_api import sync_playwright
import common

ENGINE, OUT, BASE = fm.ENGINE, fm.OUT, fm.BASE
APAGADOS = ("9f991f0e5de35babe83e7d632d2521e8a22855cb/styles/main.css", "gabiflix/home.js", "images/splash/apple-splash-640-1136.jpg", "images/background_1.svg", "images/calendar_placeholder.png", "fonts/Outfit.ttf", "fonts/PlusJakartaSans.ttf")

def abre(b, prof, entry, hash_="", init=None, js=True):
    """abre a raiz como a app: devolve (página, erros da consola, pedidos de rede com falha, pedidos à app antiga)"""
    ctx, st = ctx_for(b, prof)
    if init: ctx.add_init_script(init)
    pg = ctx.new_page(); errs = []; falhas = []; antigos = []
    common.collect_errors(pg, errs)
    pg.on("response", lambda r: falhas.append(f"{r.status} {r.url.split('?')[0][-70:]}") if r.status >= 400 and r.url.startswith(BASE) else None)
    pg.on("request", lambda r: antigos.append(r.url) if ("9f991f0e" in r.url or "/gabiflix/" in r.url or "/images/splash/" in r.url) else None)
    pg.route("http://10.0.2.2:*/**", lambda r: r.abort())   # o ?fpt= aponta para um servidor de teste que aqui não existe
    pg.goto(BASE + entry + hash_, wait_until="commit")
    return ctx, pg, errs, falhas, antigos

def run():
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        for prof, app in (("phone", "android"), ("mac", "mac"), ("mac1280", "mac")):
            tag = f"{ENGINE} {prof}"
            # 1. o endereço do site tal e qual as apps o carregam (a pasta, sem index.html, sem parâmetros)
            ctx, pg, errs, falhas, antigos = abre(b, prof, "/")
            pg.wait_for_selector(".fp-nv-svc", state="attached", timeout=30000); pg.wait_for_timeout(1200)
            info = pg.evaluate("[location.pathname, location.search, location.hash, document.documentElement.getAttribute('data-fp-app'), typeof window.GabiFlixNative]")
            check(f"{tag}: o endereço do site abre a UI (/ui/), com a app reconhecida ({app}) e a ponte nativa", info[0].startswith("/ui/") and info[3] == app and (info[4] == "object" or prof.startswith("mac")), info)
            check(f"{tag}: sem erros na consola, sem pedidos falhados e nada pedido à app antiga", not errs and not falhas and not antigos, (errs[:2], falhas[:3], antigos[:2]))
            fontes = pg.evaluate("[document.fonts.check('14px PlusJakartaSans'), document.fonts.check('700 14px Outfit'), performance.getEntriesByType('resource').map(function(r){return r.name.split('/').pop().split('?')[0]}).filter(function(n){return /\\.(woff2|woff|ttf)$/.test(n)})]")
            check(f"{tag}: as letras vêm em WOFF/WOFF2 (Inter na Início das apps, Outfit e, fora da Início das apps, PlusJakartaSans) e o TTF nem é pedido", ("Outfit.woff2" in fontes[2] or "Inter-ExtraBold.woff" in fontes[2]) and (pg.evaluate("!!document.querySelector('.fp-ini')") or (fontes[0] and fontes[1] and "PlusJakartaSans.woff2" in fontes[2])) and not any(n.endswith(".ttf") for n in fontes[2]), fontes)
            if prof != "phone":
                pronto = pg.evaluate("typeof window.gfMacReady === 'function' ? window.gfMacReady() : 'sem gfMacReady'")
                check(f"{tag}: o gancho da tela de abertura do Mac (gfMacReady) responde true quando a Início está desenhada", pronto is True, pronto)
            ctx.close()
            # 2. parâmetros e #/... preservados (o ?fpt= dos testes do emulador e do Mac, mais um parâmetro qualquer)
            for entry, hash_, quer in (("/index.html?fpt=http://10.0.2.2:8097", "#/search?search=inter", None), ("/?x=1&y=a%20b", "#/library", None), ("/index.html", "#/detail/movie/tt0816692", ".fp-dp-title, .fp-dm-title"), ("/index.html", "#/servico/netflix", ".fp-genres")):
                ctx, pg, errs, falhas, antigos = abre(b, prof, entry, hash_)
                if quer: pg.wait_for_selector(quer, timeout=30000)
                else: pg.wait_for_selector("#view > *", state="attached", timeout=30000)
                pg.wait_for_timeout(500)
                loc = pg.evaluate("[location.pathname, location.search, location.hash]")
                esperado_q = entry.split("?", 1)[1] if "?" in entry else ""
                ok = loc[0].startswith("/ui/") and loc[1] == ("?" + esperado_q if esperado_q else "") and loc[2] == hash_
                check(f"{tag}: {entry}{hash_} chega a ui/ com os parâmetros e o hash iguais", ok, loc)
                check(f"{tag}: {entry}{hash_}: sem erros nem pedidos à app antiga", not errs and not antigos, (errs[:2], antigos[:2]))
                ctx.close()
            # 3. o interruptor antigo (?ui=off e a chave guardada) já não faz nada: fica na UI
            ctx, pg, errs, falhas, antigos = abre(b, prof, "/index.html?ui=off", "", init="try{localStorage.setItem('fp-ui','off');sessionStorage.setItem('fp-ui-skip','1')}catch(e){}")
            pg.wait_for_selector(".fp-nv-svc", state="attached", timeout=30000); pg.wait_for_timeout(800)
            check(f"{tag}: ?ui=off e a chave guardada fp-ui=off são ignorados (continua na UI, sem laço)", pg.evaluate("location.pathname").startswith("/ui/") and not antigos and not errs, (pg.evaluate("location.href"), antigos[:2], errs[:2]))
            ctx.close()
            # 4. rotas que saíram: não levam para fora de ui/; as herdadas do Stremio caem no Início, as outras mostram a página não encontrada
            for h in ("#/calendar", "#/player/abc", "#/continuewatching", "#/discover"):
                ctx, pg, errs, falhas, antigos = abre(b, prof, "/ui/index.html", h)
                pg.wait_for_selector("#view > *", state="attached", timeout=30000); pg.wait_for_timeout(900)
                herdada = h in ("#/continuewatching", "#/discover")
                loc = pg.evaluate("[location.pathname, location.hash, document.querySelector('#view').innerText.slice(0, 80), !!document.querySelector('.fp-nf'), !!document.querySelector('.fp-nv-svc')]")
                bom = loc[0].startswith("/ui/") and loc[1] == h and not errs and (loc[4] and not loc[3] if herdada else loc[3])
                check(f"{tag}: {h} fica em ui/ ({'cai no Início' if herdada else 'página não encontrada'}), sem erros", bom, (loc, errs[:2]))
                ctx.close()
        # 5. sem JavaScript a raiz também passa para ui/ (meta refresh dentro de noscript)
        ctx = b.new_context(java_script_enabled=False, service_workers="block"); pg = ctx.new_page()
        try:
            pg.goto(BASE + "/index.html", wait_until="load"); pg.wait_for_url("**/ui/**", timeout=8000)
            check(f"{ENGINE}: sem JavaScript a raiz passa para ui/", True, pg.url)
        except Exception as e:
            check(f"{ENGINE}: sem JavaScript a raiz passa para ui/", False, repr(e)[:160])
        ctx.close(); b.close()
    # 6. o que as apps testam no site e o que tem de ter saído
    for ficheiro in ("manifest.json", "service-worker.js", "tv/index.html", "fonts/Outfit.woff2", "fonts/PlusJakartaSans.woff2"):
        try: st = urllib.request.urlopen(BASE + "/" + ficheiro).status
        except Exception as e: st = getattr(e, "code", repr(e))
        check(f"{ENGINE}: /{ficheiro} responde 200", st == 200, st)
    for ficheiro in APAGADOS:
        try: st = urllib.request.urlopen(BASE + "/" + ficheiro).status
        except Exception as e: st = getattr(e, "code", repr(e))
        check(f"{ENGINE}: /{ficheiro} já não existe (404)", st == 404, st)
    json.dump(results, open(f"{OUT}/resultado-raiz-leve-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    falhas = [r for r in results if not r["ok"]]
    print(f"\n{len(results) - len(falhas)}/{len(results)} OK")
    sys.exit(1 if falhas else 0)

if __name__ == "__main__": run()
