"""Página de cada serviço no desenho «Vidro» (opção B): pré-visualização com as imagens REAIS (cartazes e fundos vêm da internet; o resto é simulado).
 Provas: fundo com duas manchas (cor do serviço e cor do fundo do destaque), destaque de cantos de 28 px com painel de vidro (backdrop-filter), título Inter 800,
 separadores em controlo segmentado de vidro, barra de baixo de vidro (telemóvel), capas de 18 px, sem «Continuar a ver», sem rolagem lateral, 0 erros na consola.
Capturas: $OUT/<perfil>-<serviço>-<topo|fila>.png (perfil: telemovel 390 ou mac 1440; serviços: netflix e disney)
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 servico_vidro_fiel.py   (IMG_MOCK=1 sem internet)"""
import os, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/servico-vidro-fiel"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
SERVICOS = ["netflix", "disney"]
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:260], flush=True)

def ctx_for(b, prof, w, h, dpr):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = dpr
    c = b.new_context(**kw)
    c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    if not os.environ.get("IMG_MOCK"):   # as imagens verdadeiras (registadas depois das simuladas, passam à frente)
        for host in ("images.metahub.space", "images.justwatch.com"):
            c.route(f"https://{host}/**", lambda r: r.continue_())
    return c

MEASURE = """function(){
  var q=function(s){return document.querySelector(s)},cs=function(e,p){return e?getComputedStyle(e,p||null):null};
  var hero=q('.fp-hero'),inner=q('.fp-hero-inner'),title=q('.fp-hero-title'),tabs=q('.fp-ctabs'),bnav=q('.fp-bnav'),poster=q('.fp-vd-card-img'),bg=q('.fp-hero-bg'),
      btns=[].map.call(document.querySelectorAll('.fp-hero-actions .fp-hero-btn'),function(b){return b.getAttribute('aria-label')||b.textContent.trim()});
  var bf=function(e){var c=cs(e);return e&&(c.backdropFilter||c.webkitBackdropFilter)};
  var ir=inner&&inner.getBoundingClientRect(),hr=hero&&hero.getBoundingClientRect();
  return {vw:innerWidth,sx:document.documentElement.scrollWidth-innerWidth,heroR:hero&&parseFloat(cs(hero).borderTopLeftRadius),innerBf:bf(inner),innerInside:!!ir&&ir.left>=hr.left-1&&ir.right<=hr.right+1&&ir.bottom<=hr.bottom+1&&ir.top>=hr.top-1,
    titleW:title&&cs(title).fontWeight,titleF:title&&cs(title).fontFamily,titleOk:document.fonts.check('800 30px Inter'),tabsBf:bf(tabs),tabsR:tabs&&parseFloat(cs(tabs).borderTopLeftRadius),
    bnavBf:bnav&&bf(bnav),posterR:poster&&parseFloat(cs(poster).borderTopLeftRadius),bgOk:!!bg&&bg.naturalWidth>0,btns:btns,
    blobA:cs(document.body,'::after').filter,blobB:cs(document.body,'::before').filter,svc:getComputedStyle(document.documentElement).getPropertyValue('--vd-svc').trim(),img:getComputedStyle(document.documentElement).getPropertyValue('--vd-img').trim(),amb:document.documentElement.getAttribute('data-amb'),
    mark:(function(){var e=q('.fp-vd-mark'),r=e&&e.getBoundingClientRect();return e&&r.width>0?[r.width,r.height,parseFloat(cs(e).borderTopLeftRadius),e.textContent]:null})(),hk:(function(){var e=q('.fp-vd-head-k'),n=q('.fp-vd-head-n');return e&&e.getBoundingClientRect().width>0?[e.textContent,parseFloat(cs(n).fontSize),cs(n).fontWeight]:null})(),
    srch:(function(){var e=q('.fp-vd-search'),r=e&&e.getBoundingClientRect();return e&&r.width>0?[r.width,r.height,parseFloat(cs(e).borderTopLeftRadius)]:null})(),barName:(function(){var e=q('.fp-vd-bar-name');return e&&e.getBoundingClientRect().width>0?e.textContent:null})(),
    cols:tabs&&cs(tabs).gridTemplateColumns.split(' ').length,heroH:hr.height,gapB:hr.bottom-ir.bottom,gapL:ir.left-hr.left,appTop:(function(){var e=q('.fp-top');return e?cs(e).display:null})(),
    btnSz:[].map.call(document.querySelectorAll('.fp-hero-actions .fp-hero-btn'),function(b){var r=b.getBoundingClientRect();return [Math.round(r.width),Math.round(r.height)]}),bcols:bnav&&cs(bnav).gridTemplateColumns.split(' ').length,
    cont:[].some.call(document.querySelectorAll('.fp-row-title'),function(t){return t.textContent==='Continuar a ver'}),tabsTxt:[].map.call(document.querySelectorAll('.fp-ctab'),function(t){return t.textContent})}}"""

with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw)
    for prof, w, h, dpr, nome in [("phone", 390, 844, 2, "telemovel"), ("mac", 1440, 900, 1, "mac")]:
        c = ctx_for(b, prof, w, h, dpr); pg = c.new_page(); errs = []; collect_errors(pg, errs)
        for sv in SERVICOS:
            t = f"{nome} {w} {sv}"
            pg.goto(BASE + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); pg.wait_for_selector(".fp-vd-card.img-ready", timeout=25000); pg.wait_for_timeout(1800)
            m = pg.evaluate(MEASURE)
            check(f"{t}: duas manchas desfocadas (serviço {m['svc']} e imagem {m['img']} [{m['amb']}])", "blur" in (m["blobA"] or "") and "blur" in (m["blobB"] or "") and bool(m["svc"]) and bool(m["img"]), [m["blobA"], m["blobB"]])
            check(f"{t}: destaque de cantos 28 px (Mac 32) com a imagem real", m["bgOk"] and m["heroR"] >= (28 if prof == "phone" else 32), [m["bgOk"], m["heroR"]])
            check(f"{t}: painel de vidro (backdrop-filter blur) dentro do destaque", "blur" in (m["innerBf"] or "") and m["innerInside"], [m["innerBf"], m["innerInside"]])
            check(f"{t}: título Inter 800", "Inter" in (m["titleF"] or "") and m["titleW"] == "800" and m["titleOk"], [m["titleF"], m["titleW"], m["titleOk"]])
            check(f"{t}: botões Ver / Mais tarde / Detalhes", m["btns"] and m["btns"][0] == "Ver" and "Mais tarde" in m["btns"] and "Detalhes" in m["btns"], m["btns"])
            check(f"{t}: separadores em controlo segmentado de vidro", "blur" in (m["tabsBf"] or "") and m["tabsR"] >= 16, [m["tabsBf"], m["tabsR"], m["tabsTxt"]])
            if prof == "phone": check(f"{t}: barra de baixo de vidro", "blur" in (m["bnavBf"] or ""), m["bnavBf"])
            check(f"{t}: cartões do Top 10 com imagem real e cantos do desenho (18 px; Mac 22)", m["posterR"] == (18 if prof == "phone" else 22), m["posterR"])
            check(f"{t}: sem a barra da app no topo", m["appTop"] == "none", m["appTop"])
            if prof == "phone":
                check(f"{t}: cabeçalho do desenho (quadrado 44 px com a inicial, «Serviço», nome 20/700, pesquisa redonda 44 px)", m["mark"] and m["mark"][:3] == [44, 44, 14] and m["hk"] and m["hk"][0] == "Serviço" and m["hk"][1] == 20 and m["hk"][2] == "700" and m["srch"] and m["srch"][:3] == [44, 44, 22], [m["mark"], m["hk"], m["srch"]])
                check(f"{t}: separadores em grelha de 4 colunas" + (" (Disney: rola)" if sv == "disney" else ""), sv == "disney" or m["cols"] == 4, m["cols"])
                check(f"{t}: destaque 400 px, painel a 12 px da base e dos lados", abs(m["heroH"] - 400) <= 1 and abs(m["gapB"] - 12) <= 1.5 and abs(m["gapL"] - 12) <= 1.5, [m["heroH"], m["gapB"], m["gapL"]])
                check(f"{t}: botões Ver largo e dois quadrados de 46 px", m["btnSz"][0][0] > 150 and m["btnSz"][1] == [46, 46] and m["btnSz"][2] == [46, 46], m["btnSz"])
                check(f"{t}: barra de baixo em grelha de 3 colunas", m["bcols"] == 3, m["bcols"])
            else:
                check(f"{t}: nome do serviço dentro do controlo de vidro", m["barName"] == (sv == "netflix" and "Netflix" or "Disney+"), m["barName"])
            check(f"{t}: sem «Continuar a ver»", not m["cont"], "")
            check(f"{t}: sem rolagem lateral", m["sx"] <= 0, m["sx"])
            pg.screenshot(path=f"{OUT}/{nome}-{sv}-topo.png")
            pg.evaluate("window.scrollTo(0, innerHeight * 0.62)"); pg.wait_for_timeout(900); pg.screenshot(path=f"{OUT}/{nome}-{sv}-fila.png")
            pg.evaluate("window.scrollTo(0, 0)"); pg.wait_for_timeout(300)
        check(f"{nome} {w}: 0 erros na consola", not errs, errs[:2]); c.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
