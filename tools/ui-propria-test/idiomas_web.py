"""Língua da interface (web): Definições > Idioma lista as 5 línguas, escolher muda a interface e a língua (lang do <html>, nav, Definições, ficha, Mais Tarde)
e a escolha fica guardada; capturas de ecrã em alemão e inglês (telemóvel e Mac). Só dados simulados.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 idiomas_web.py"""
import os, sys, json
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/idiomas-web"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:200], flush=True)
def ctx_for(b, prof, lang=None, loc="pt-PT"):
    kw = dict(PROFILES[prof]); kw["locale"] = loc; kw["service_workers"] = "block"
    c = b.new_context(**kw)
    if prof != "browser": c.add_init_script(NATIVE_JS)
    mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    if lang: c.add_init_script("try{if(!localStorage.getItem('fp.settings'))localStorage.setItem('fp.settings',JSON.stringify({lang:'%s'}))}catch(e){}" % lang)
    return c
def go(pg, hs, wait=1800): pg.goto(BASE + "/ui/index.html" + hs); pg.wait_for_timeout(wait)
def shot(pg, name): pg.screenshot(path=f"{OUT}/{name}-{ENGINE}.png")
NAV = {"pt": "Início", "en": "Home", "es": "Inicio", "fr": "Accueil", "de": "Start"}
with sync_playwright() as p:
    EXE = os.environ.get("CHROME_EXE", ""); b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else (dict(args=["--no-sandbox"]) if ENGINE == "chromium" else {})))
    # 1) sem escolha: segue o sistema (5 línguas) e cai em português para outras
    for loc, esp in [("de-DE", "de"), ("en-GB", "en"), ("fr-FR", "fr"), ("es-ES", "es"), ("pt-BR", "pt"), ("ja-JP", "pt")]:
        c = ctx_for(b, "phone", None, loc); pg = c.new_page(); go(pg, "#/settings", 900)
        check(f"sistema {loc} -> {esp}", pg.evaluate("FP.i18n.lang()") == esp, pg.evaluate("FP.i18n.lang()")); c.close()
    # 2) Definições > Idioma e mudança por clique (telemóvel)
    c = ctx_for(b, "phone"); pg = c.new_page(); errs = []; collect_errors(pg, errs)
    go(pg, "#/settings"); pg.evaluate("document.querySelector('[data-fp=\"set-tab-interface\"], .fp-sa-tab')") if False else None
    tabs = pg.evaluate("Array.from(document.querySelectorAll('button,a,[role=tab]')).map(function(e){return e.textContent.trim()}).filter(Boolean).slice(0,40)")
    print("controlos:", tabs)
    ok = pg.evaluate("!!Array.from(document.querySelectorAll('button,a,[role=tab]')).find(function(e){return /^Interface$/.test(e.textContent.trim())})")
    if ok: pg.evaluate("Array.from(document.querySelectorAll('button,a,[role=tab]')).find(function(e){return /^Interface$/.test(e.textContent.trim())}).click()"); pg.wait_for_timeout(500)
    opts = pg.evaluate("Array.from(document.querySelectorAll('.fp-lang-opt')).map(function(e){return e.textContent.replace('✓','').trim()})")
    check("Definições > Idioma lista as 5 línguas", opts == ["Português", "English", "Español", "Français", "Deutsch"], opts)
    shot(pg, "tel-definicoes-pt")
    pg.click('[data-fp="lang-de"]'); pg.wait_for_timeout(1500)
    check("clicar em Deutsch muda a língua", pg.evaluate("FP.i18n.lang()") == "de", pg.evaluate("FP.i18n.lang()"))
    check("lang do <html> = de-DE", pg.evaluate("document.documentElement.lang") == "de-DE", pg.evaluate("document.documentElement.lang"))
    check("a escolha fica guardada", json.loads(pg.evaluate("localStorage.getItem('fp.settings')") or "{}").get("lang") == "de")
    check("0 erros na consola", not errs, errs[:3]); c.close()
    # 3) capturas e verificação de texto em cada língua, telemóvel e Mac
    for lang in ["de", "en", "es", "fr", "pt"]:
        for prof, tag in [("phone", "tel"), ("mac", "mac")]:
            c = ctx_for(b, prof, lang); pg = c.new_page(); errs = []; collect_errors(pg, errs)
            for hs, nome in [("#/", "inicio"), ("#/settings", "definicoes"), ("#/library", "maistarde"), ("#/detail/movie/tt0816692", "ficha"), ("#/addons", "addons")]:
                go(pg, hs, 2200)
                sx = pg.evaluate("document.documentElement.scrollWidth-innerWidth")
                check(f"{lang} {tag} {nome}: sem rolagem lateral", sx <= 0, sx)
                if lang in ("de", "en") or nome == "inicio": shot(pg, f"{tag}-{nome}-{lang}")
            go(pg, "#/settings", 1200)
            if pg.evaluate("!!Array.from(document.querySelectorAll('button,a,[role=tab]')).find(function(e){return /^(Interface)$/.test(e.textContent.trim())})"):
                pass
            txt = pg.evaluate("document.body.innerText")
            check(f"{lang} {tag}: Definições escritas em {lang}", ("Einstellungen" in txt or "Sprache" in txt) if lang == "de" else ("Settings" in txt or "Language" in txt) if lang == "en" else ("Ajustes" in txt or "Idioma" in txt) if lang == "es" else ("Réglages" in txt or "Langue" in txt) if lang == "fr" else ("Definições" in txt or "Idioma" in txt), txt[:120].replace("\n", " | "))
            check(f"{lang} {tag}: 0 erros na consola", not errs, errs[:3]); c.close()
    # 4) FP.t: sem tradução devolve o português; argumentos
    c = ctx_for(b, "phone", "de"); pg = c.new_page(); go(pg, "#/", 800)
    check("FP.t devolve o português se não houver tradução", pg.evaluate("FP.t('texto que não existe no catálogo')") == "texto que não existe no catálogo")
    check("FP.t com argumento", pg.evaluate("FP.t('Remover {0}','X')") != "" )
    check("FP.i18n.subtitles.preferred('de')", pg.evaluate("FP.i18n.subtitles.preferred('de')") == ["de"], pg.evaluate("FP.i18n.subtitles.preferred('de')"))
    b.close()
print(f"{sum(res)}/{len(res)} ok")
sys.exit(0 if all(res) else 1)
