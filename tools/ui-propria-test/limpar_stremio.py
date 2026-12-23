"""Limpeza do que restava do Stremio na web (WEB-2/3/4): todas as páginas abrem sem erros e sem rolagem lateral (telemóvel 412, Mac 1280 e 1440),
Definições (Conta, Interface com o zoom e a Língua da app, Leitor só com a ponte nativa; sem opções herdadas), zoom guardado em fp.settings e migrado de profile.settings,
?addon=<endereço> abre o formulário dos Addons (no endereço, no #/addons e noutra rota), as rotas herdadas do Stremio (#/discover, #/continuewatching, #/metadetails, #/intro) caem no Início, ícones de traço e imagens novas.
Uso: [ENGINE=chromium|webkit] [SHOTS=dir] [BASE=http://localhost:8099] python3 limpar_stremio.py"""
import os, sys, json
from playwright.sync_api import sync_playwright
from common import *
import estados
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", "/tmp/out/limpar-stremio"); os.makedirs(SHOTS, exist_ok=True)
fails = []; oks = 0
def ok(c, name):
    global oks
    if c: oks += 1; print("OK   ", name)
    else: fails.append(name); print("FALHA", name)
SPY = "window.__sub=[];window.GabiFlixNative={openSubtitleTest:function(k){window.__sub.push(k)},version:function(){return 5}};"
SIZES = (("phone", 412, 915), ("mac", 1280, 800), ("mac", 1440, 900))
ROUTES = ["#/", "#/servico/netflix", "#/detail/movie/tt0816692", "#/detail/series/tt0944947", "#/search?search=inter", "#/library", "#/addons",
          "#/settings", "#/settings?sec=interface", "#/nao-existe", "#/metadetails/movie/tt0816692"]
def open_(b, prof, w, h, hash_="#/", auth=True, bridge=False, pre=None, url=None):
    ctx, st = new_ctx(b, prof, native=False)
    ctx.add_init_script("try{if(!localStorage.getItem('fp.lang'))localStorage.setItem('fp.lang','pt')}catch(e){}")   # textos em português, seja qual for a língua do navegador
    if auth: ctx.add_init_script(estados.AUTH)
    if bridge: ctx.add_init_script(SPY)
    if pre: ctx.add_init_script(pre)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); pg.set_viewport_size({"width": w, "height": h})
    pg.goto(url or (BASE + "/ui/index.html" + hash_)); pg.wait_for_timeout(1800)
    return ctx, pg, errs, st
def overflow(pg): return pg.evaluate("Math.max(document.documentElement.scrollWidth, document.body.scrollWidth) - innerWidth")
def addon_inputs(pg): return pg.evaluate("[].map.call(document.querySelectorAll('[data-fp=addons-url]'), function(i){return i.value})")

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    # ---- 1. todas as páginas: sem erros e sem rolagem lateral ----
    for prof, w, h in SIZES:
        tag = f"{w}px"
        ctx, pg, errs, st = open_(b, prof, w, h); print("===", ENGINE, tag)
        for r in ROUTES:
            pg.evaluate(f"location.hash={json.dumps(r)}"); pg.wait_for_timeout(1500 if "detail" in r or "search" in r or "servico" in r else 900)
            ov = overflow(pg); vazio = pg.evaluate("!document.getElementById('view') || document.getElementById('view').children.length === 0")
            ok(ov <= 0 and not vazio, f"{tag} {r}: abre, com conteúdo e sem rolagem lateral (excesso {ov}px)")
            if r in ("#/settings", "#/addons", "#/") and w != 1280: pg.screenshot(path=f"{SHOTS}/{r.strip('#/') or 'inicio'}-{w}-{ENGINE}.png")
        # rotas antigas: já não têm página nem tratamento próprio, desenham o Início (o endereço fica como está)
        for h in ("#/discover", "#/discover/x/movie/top?genre=Drama", "#/continuewatching", "#/metadetails/movie/tt0816692", "#/intro"):
            pg.evaluate("location.hash='#/nao-existe'"); pg.wait_for_timeout(500)
            pg.evaluate(f"location.hash={json.dumps(h)}")
            try: pg.wait_for_selector(".fp-nv-svc", state="attached", timeout=8000); inicio = True
            except Exception: inicio = False
            ok(inicio and pg.evaluate("document.querySelector('.fp-nf') === null"), f"{tag}: {h} (rota herdada) cai no Início")
        ok(not errs, f"{tag}: sem erros na consola ({errs[:2]})")
        # nada do Stremio carregado
        gone = pg.evaluate("({t: typeof FP.t, old: typeof FP.oldIcon, langs: typeof FP.LANGNAMES, scripts: [].map.call(document.scripts, function(s){return s.src}).filter(function(s){return /discover|icons\\.js|settings-data/.test(s)}).length, i18n: [].map.call(document.scripts, function(s){return s.src}).filter(function(s){return /\\/i18n\\.js/.test(s)}).length, dic: [].map.call(document.scripts, function(s){return s.src}).filter(function(s){return /\\/i18n\\/[a-z]{2}\\.js/.test(s)}).length})")
        # o i18n antigo (FP.oldIcon, FP.LANGNAMES, icons.js, settings-data, Descobrir) não volta; só o novo FP.t + ui/js/i18n.js e no máximo 1 dicionário ui/js/i18n/xx.js (pt é o texto de origem)
        ok(gone["old"] == "undefined" and gone["langs"] == "undefined" and gone["scripts"] == 0 and gone["t"] == "function" and gone["i18n"] == 1 and gone["dic"] <= 1, f"{tag}: Descobrir, ícones e idiomas herdados não voltam; só o i18n novo (FP.t, i18n.js, <=1 dicionário) ({gone})")
        ctx.close()

    # ---- 2. Definições ----
    for prof, w, h in (("phone", 412, 915), ("mac", 1440, 900)):
        tag = f"{w}px"
        ctx, pg, errs, st = open_(b, prof, w, h, "#/settings"); print("=== Definições", tag)
        pg.wait_for_selector(".fp-sa-tab", timeout=20000)
        tabs = pg.evaluate("[].map.call(document.querySelectorAll('.fp-sa-tab'), function(t){return t.textContent})")
        ok([t for t in tabs if not t.startswith("Perfis")] == ["Conta", "Interface"], f"{tag}: sem a ponte nativa há dois separadores: Conta e Interface, mais Perfis ({tabs})")
        ok(pg.locator("[data-fp=set-logout]").count() == 1 and "tester@example.com" in pg.evaluate("document.querySelector('.fp-menu-mail').textContent"), f"{tag}: Conta mostra o e-mail e Terminar sessão")
        ok(pg.locator("[data-fp=set-export]").count() == 0, f"{tag}: «Exportar dados» saiu")
        ok(pg.evaluate("document.querySelector('[data-fp=set-version]').textContent.indexOf('FramePlay') === 0"), f"{tag}: versão no fim da Conta")
        pg.click("[data-fp=tab-interface]"); pg.wait_for_timeout(300)
        ok(pg.locator("[data-fp=set-interfaceScale] button").count() == 5, f"{tag}: Interface tem o zoom (5 valores)")
        ok(pg.locator(".fp-sa-card").count() == 4 and pg.locator("[data-fp=set-amoled]").count() == 1 and pg.locator("[data-fp=set-audioLang]").count() == 1 and pg.locator("[data-fp=set-interfaceScale]").count() == 1 and pg.locator("[data-fp=set-lingua]").count() == 1 and pg.locator("[data-fp=set-lingua] button").count() == 6 and pg.locator("select, .fp-set-toggle, .fp-set-colors").count() == 0, f"{tag}: Interface só tem o zoom, a Língua da app, o «Fundo preto puro» e a Língua do áudio (sem seletores, interruptores nem cores)")
        pg.screenshot(path=f"{SHOTS}/definicoes-interface-{w}-{ENGINE}.png")
        pg.click("[data-fp=set-interfaceScale] button >> nth=2"); pg.wait_for_timeout(500)   # 125%
        ok(pg.evaluate("FP.scale") == 1.25 and abs(pg.evaluate("parseFloat(document.documentElement.style.zoom)") - 1.25) < 1e-6, f"{tag}: o zoom 125% aplica-se")
        ok(json.loads(pg.evaluate("localStorage.getItem('fp.settings')")) == {"interfaceScale": 125}, f"{tag}: o zoom fica em fp.settings")
        ok(pg.evaluate("localStorage.getItem('profile')") is None, f"{tag}: já não escreve no objeto 'profile'")
        if w >= 1280: ok(overflow(pg) <= 0, f"{tag}: sem rolagem lateral com zoom 125%")   # no telemóvel o 125% já excedia a largura na main (propriedade zoom): não mudou
        pg.screenshot(path=f"{SHOTS}/definicoes-zoom125-{w}-{ENGINE}.png")
        pg.reload(); pg.wait_for_timeout(1500)
        ok(pg.evaluate("FP.scale") == 1.25, f"{tag}: o zoom mantém-se depois de recarregar")
        pg.evaluate("location.hash='#/settings?sec=interface'"); pg.wait_for_timeout(500)
        pg.click("[data-fp=set-interfaceScale] button >> nth=1"); pg.wait_for_timeout(300)
        ok(pg.evaluate("FP.scale") == 1, f"{tag}: voltar a 100%")
        pg.click("[data-fp=tab-conta]"); pg.wait_for_timeout(300); pg.click("[data-fp=set-logout]"); pg.wait_for_timeout(800)
        ok(pg.evaluate("location.hash") == "#/login" and pg.evaluate("localStorage.getItem('fp.auth2')") is None, f"{tag}: Terminar sessão limpa a sessão e vai para o login")
        ok(not errs, f"{tag}: Definições sem erros ({errs[:2]})")
        ctx.close()
    # migração do zoom guardado no objeto antigo
    ctx, pg, errs, st = open_(b, "phone", 412, 915, "#/", pre="localStorage.setItem('profile', JSON.stringify({settings:{interfaceScale:150, subtitlesLanguage:'por'}}))"); print("=== migração")
    ok(pg.evaluate("FP.scale") == 1.5 and json.loads(pg.evaluate("localStorage.getItem('fp.settings')")) == {"interfaceScale": 150}, "migração: o zoom de profile.settings passa para fp.settings")
    ok(not errs, f"migração: sem erros ({errs[:2]})"); ctx.close()
    # com a ponte nativa (app Android): aparece o separador Leitor com o Teste de legendas
    ctx, pg, errs, st = open_(b, "phone", 412, 915, "#/settings", bridge=True); pg.wait_for_selector(".fp-sa-tab", timeout=20000)
    ok(pg.evaluate("[].map.call(document.querySelectorAll('.fp-sa-tab'), function(t){return t.textContent})") == ["Conta", "Perfis (0 de 5)", "Interface", "Leitor"], "ponte nativa: separadores Conta, Perfis, Interface e Leitor")
    pg.click("[data-fp=tab-leitor]"); pg.wait_for_timeout(300); ok(pg.locator("[data-fp=set-subtest]").count() == 1, "ponte nativa: o Teste de legendas está no Leitor"); ctx.close()

    # ---- 3. ?addon=<endereço> ----
    A = "https://addon.exemplo.test/abc123/manifest.json"
    for prof, w, h in (("phone", 412, 915), ("mac", 1280, 800)):
        tag = f"{w}px"
        for nome, hash_, search in (("no #/addons", "#/addons?addon=" + A, ""), ("noutra rota", "#/library?addon=" + A, ""), ("no endereço da página", "#/", "?addon=" + A), ("ligação stremio://", "#/addons?addon=stremio://addon.exemplo.test/abc123/manifest.json", "")):
            ctx, pg, errs, st = open_(b, prof, w, h, url=BASE + "/ui/index.html" + search + hash_); pg.wait_for_timeout(1200)
            vals = addon_inputs(pg)
            ok(pg.evaluate("location.hash") == "#/addons" and A in vals, f"{tag} ?addon= {nome}: abre os Addons com o endereço no formulário ({pg.evaluate('location.hash')}, {len(vals)} campos)")
            ok("addon=" not in pg.evaluate("location.search + location.hash"), f"{tag} ?addon= {nome}: o endereço da página fica limpo")
            if nome == "no #/addons": pg.screenshot(path=f"{SHOTS}/addon-link-{w}-{ENGINE}.png")
            ok(overflow(pg) <= 0, f"{tag} ?addon= {nome}: sem rolagem lateral"); ctx.close()

    # ---- 4. ícones e imagens nossos ----
    ctx, pg, errs, st = open_(b, "phone", 412, 915); print("=== ícones")
    ic = pg.evaluate("[].map.call(document.querySelectorAll('.fp-bnav .fp-tab'), function(a){var s=a.querySelector('svg');return [a.getAttribute('data-fp'), s && s.getAttribute('viewBox'), s && !!s.querySelector('path[stroke]'), s && s.querySelector('path').getAttribute('stroke-width')]})")
    ok(len(ic) == 3 and all(x[1] == "0 0 24 24" and x[2] for x in ic), f"barra de baixo: três ícones de traço próprios ({ic})")
    ok([x[3] for x in ic] == ["2.1", "1.75", "1.75"], "barra de baixo: o separador escolhido tem o traço mais grosso")
    pg.screenshot(path=f"{SHOTS}/barra-baixo-412-{ENGINE}.png", clip={"x": 0, "y": 915 - 110, "width": 412, "height": 110})
    pg.evaluate("location.hash='#/nao-existe'"); pg.wait_for_timeout(700)
    im = pg.evaluate("(function(){var i=document.querySelector('.fp-nf img');return i?[i.naturalWidth,i.naturalHeight,i.getAttribute('src')]:null})()")
    ok(im == [300, 300, "../images/empty.png"], f"página não encontrada: caixa vazia própria 300x300 ({im})")
    pg.screenshot(path=f"{SHOTS}/nao-encontrada-412-{ENGINE}.png")
    pg.evaluate("FP.toast('error', 'Erro de teste', 'Mensagem de teste')"); pg.evaluate("FP.toast('success', 'Feito', 'Mensagem de teste')"); pg.wait_for_timeout(500)
    ok(pg.locator(".fp-toast svg path[d]").count() >= 3 and pg.locator(".fp-toast svg[viewBox='0 0 512 512']").count() == 0, "avisos: ícones de traço (24x24)")
    pg.screenshot(path=f"{SHOTS}/avisos-412-{ENGINE}.png"); ctx.close()
    ctx, pg, errs, st = open_(b, "browser", 1280, 800); pg.evaluate("location.hash='#/library'"); pg.wait_for_timeout(900)
    side = pg.evaluate("[].map.call(document.querySelectorAll('.fp-side-link'), function(a){var s=a.querySelector('svg');return [a.getAttribute('data-fp'), s && s.getAttribute('viewBox')]})")
    ok(len(side) == 4 and all(x[1] == "0 0 24 24" for x in side), f"barra lateral do navegador: quatro ícones próprios ({side})")
    pg.screenshot(path=f"{SHOTS}/barra-lateral-1280-{ENGINE}.png"); ctx.close()
    # avatar do menu
    ctx, pg, errs, st = open_(b, "mac", 1440, 900); pg.click(".fp-top-menu:visible, .fp-ini-menubtn:visible"); pg.wait_for_timeout(700); pg.screenshot(path=f"{SHOTS}/menu-avatar-1440-{ENGINE}.png"); ctx.close()
    b.close()
print(f"\n{oks} OK, {len(fails)} FALHAS")
for f in fails: print("FALHA:", f)
sys.exit(1 if fails else 0)
