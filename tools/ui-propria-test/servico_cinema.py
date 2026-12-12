"""Página de cada serviço no desenho "Cinema" (telemóvel e Mac): provas de aspeto e capturas com as imagens REAIS (as capas e os fundos vêm da internet; o resto é simulado).
 1. Fundo quase preto (#07070A); destaque de ecrã inteiro (de ponta a ponta da janela) com o fundo do título e degradês; título em Instrument Serif; sobretítulo em maiúsculas espaçadas.
 2. Botão principal claro (#F4F1EA) em pílula e «Mais tarde» de contorno (alterna para «Na lista»); sem logótipo do serviço no topo (nome em texto, na cor do serviço).
 3. Separadores com sublinhado na cor do serviço; «Top 10» com números em contorno fino (Instrument Serif); títulos das filas em Instrument Serif; capas com cantos de 10-12 px.
 4. Sem rolagem lateral, CLS 0, 0 erros na consola. Capturas: SHOTS/<perfil>-<serviço>-<topo|fila>.png
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 servico_cinema.py"""
import os, re, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/servico-cinema"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
CLS = "window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}"
SERVICOS = [("netflix", "#E50914"), ("disney", None), ("prime", None), ("hbo", None), ("appletv", None)]
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:260], flush=True)

def ctx_for(b, prof, w, h, dpr):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = dpr
    c = b.new_context(**kw)
    c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH); c.add_init_script(CLS)
    # as imagens dos cartazes e dos fundos: as verdadeiras (registadas depois das simuladas, passam à frente)
    if not os.environ.get("IMG_MOCK"):   # IMG_MOCK=1: sem internet (as imagens simuladas de sempre)
        for host in ("images.metahub.space", "images.justwatch.com"):
            c.route(f"https://{host}/**", lambda r: r.continue_())
    return c

MEASURE = """function(){
  var q=function(s){return document.querySelector(s)},cs=function(e,p){return e?getComputedStyle(e,p||null):null},r=function(e){return e?e.getBoundingClientRect():null};
  var hero=q('.fp-hero'),hr=r(hero),title=q('.fp-hero-title'),tag=q('.fp-hero-tag'),play=q('.fp-hero-btn.is-primary'),later=q('.fp-hero-btn.is-later'),bg=q('.fp-hero-bg'),
      act=q('.fp-ctab.is-active'),num=q('.fp-top10-num'),rt=q('.fp-row-title'),poster=q('.fp-row-track .fp-poster.is-filled'),svc=q('.fp-top-svc:not([hidden]) .fp-svc-top-name');
  return {vw:innerWidth,sx:document.documentElement.scrollWidth-innerWidth,heroL:hr&&hr.left,heroR:hr&&hr.right,heroT:hr&&hr.top,heroH:hr&&hr.height,
    bodyBg:cs(document.body,'::after').backgroundColor,titleFont:title&&cs(title).fontFamily,titleSize:title&&parseFloat(cs(title).fontSize),titleFontOk:document.fonts.check('40px "Instrument Serif"'),
    tagUp:tag&&cs(tag).textTransform,tagLs:tag&&cs(tag).letterSpacing,playBg:play&&cs(play).backgroundColor,playRadius:play&&parseFloat(cs(play).borderTopLeftRadius),playH:play&&play.getBoundingClientRect().height,
    laterBorder:later&&cs(later).borderTopColor,laterTxt:later&&later.getAttribute('aria-label'),bgOk:!!bg&&bg.naturalWidth>0,bgFit:bg&&cs(bg).objectFit,
    tabBar:act&&cs(act,'::after').backgroundColor,numFont:num&&cs(num).fontFamily,numColor:num&&cs(num).color,numStroke:num&&cs(num).webkitTextStrokeWidth,
    rowFont:rt&&cs(rt).fontFamily,posterR:poster&&parseFloat(cs(poster).borderTopLeftRadius),svcImg:svc?!!svc.querySelector('img'):null,svcColor:svc&&cs(svc).color,svcUp:svc&&cs(svc).textTransform,
    svcTxt:svc&&svc.textContent,cls:window.__cls}}"""

def rgb(s):
    m = re.match(r"rgba?\((\d+), (\d+), (\d+)", s or ""); return tuple(int(x) for x in m.groups()) if m else None

with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw)
    for prof, w, h, dpr in [("phone", 390, 844, 2), ("mac", 1440, 900, 1)]:
        c = ctx_for(b, prof, w, h, dpr); pg = c.new_page(); errs = []; collect_errors(pg, errs)
        for sv, cor in SERVICOS:
            t = f"{prof} {w} {sv}"
            pg.goto(BASE + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=25000); pg.wait_for_timeout(1500)
            m = pg.evaluate(MEASURE)
            check(f"{t}: fundo quase preto #07070A", rgb(m["bodyBg"]) == (7, 7, 10), m["bodyBg"])
            check(f"{t}: destaque de ponta a ponta e a começar no topo da janela", m["heroL"] <= 0.5 and m["heroR"] >= m["vw"] - 0.5 and m["heroT"] <= 0.5, [m["heroL"], m["heroR"], m["heroT"]])
            check(f"{t}: fundo real do título carregado e a cobrir o destaque", m["bgOk"] and m["bgFit"] == "cover", [m["bgOk"], m["bgFit"]])
            check(f"{t}: título do destaque em Instrument Serif (fonte carregada) e grande", "Instrument Serif" in (m["titleFont"] or "") and m["titleFontOk"] and m["titleSize"] >= 36, [m["titleFont"], m["titleFontOk"], m["titleSize"]])
            check(f"{t}: sobretítulo em maiúsculas espaçadas", m["tagUp"] == "uppercase" and m["tagLs"] not in ("normal", "0px"), [m["tagUp"], m["tagLs"]])
            check(f"{t}: botão principal claro #F4F1EA em pílula", rgb(m["playBg"]) == (244, 241, 234) and m["playRadius"] >= m["playH"] / 2 - 1, [m["playBg"], m["playRadius"], m["playH"]])
            check(f"{t}: «Mais tarde» de contorno", m["laterTxt"] == "Mais tarde" and m["laterBorder"] not in (None, "rgba(0, 0, 0, 0)"), [m["laterTxt"], m["laterBorder"]])
            check(f"{t}: nome do serviço no topo em texto espaçado, sem logótipo, na cor do serviço", m["svcImg"] is False and m["svcUp"] == "uppercase" and (cor is None or rgb(m["svcColor"]) == tuple(int(cor[i:i + 2], 16) for i in (1, 3, 5))), [m["svcImg"], m["svcUp"], m["svcColor"], m["svcTxt"]])
            check(f"{t}: sublinhado do separador ativo na cor do serviço", (rgb(m["tabBar"]) == rgb(m["svcColor"]) or (cor is None and m["tabBar"] not in (None, "rgba(0, 0, 0, 0)"))), [m["tabBar"], m["svcColor"]])
            check(f"{t}: Top 10 com números em contorno fino em Instrument Serif", "Instrument Serif" in (m["numFont"] or "") and m["numColor"] == "rgba(0, 0, 0, 0)" and float((m["numStroke"] or "0").replace("px", "")) > 0, [m["numFont"], m["numColor"], m["numStroke"]])
            check(f"{t}: títulos das filas em Instrument Serif e capas com cantos de 10-12 px", "Instrument Serif" in (m["rowFont"] or "") and 10 <= m["posterR"] <= 13, [m["rowFont"], m["posterR"]])
            check(f"{t}: sem rolagem lateral", m["sx"] <= 0, m["sx"])
            pg.screenshot(path=f"{OUT}/{prof}-{sv}-topo.png")
            if sv in ("netflix", "disney"):
                pg.evaluate("window.scrollTo(0, innerHeight * 0.62)"); pg.wait_for_timeout(900); pg.screenshot(path=f"{OUT}/{prof}-{sv}-fila.png")
                pg.evaluate("window.scrollTo(0, 0)"); pg.wait_for_timeout(300)
            if sv == "netflix":
                pg.click(".fp-hero-btn.is-later"); pg.wait_for_timeout(700)
                check(f"{t}: «Mais tarde» põe o título na lista e passa a «Na lista»", pg.evaluate("document.querySelector('.fp-hero-btn.is-later').getAttribute('aria-label')") == "Na lista" and pg.evaluate("document.querySelector('.fp-hero-btn.is-later').getAttribute('aria-pressed')") == "true", pg.evaluate("document.querySelector('.fp-hero-btn.is-later').getAttribute('aria-label')"))
                pg.click(".fp-hero-btn.is-later"); pg.wait_for_timeout(500)
                check(f"{t}: segundo toque tira da lista", pg.evaluate("document.querySelector('.fp-hero-btn.is-later').getAttribute('aria-label')") == "Mais tarde", "")
                pg.click(".fp-ctab >> nth=1"); pg.wait_for_timeout(1800); pg.screenshot(path=f"{OUT}/{prof}-{sv}-filmes.png")
                pg.click(".fp-ctab >> nth=0"); pg.wait_for_timeout(900)
        pg.wait_for_timeout(300)
        check(f"{prof} {w}: CLS 0", pg.evaluate("window.__cls") < 0.0001, pg.evaluate("window.__cls"))
        check(f"{prof} {w}: 0 erros na consola", not errs, errs[:2]); c.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
