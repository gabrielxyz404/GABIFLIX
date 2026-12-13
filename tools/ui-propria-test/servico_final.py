"""Página de cada serviço, versão final «Vidro»: topo da B fiel, fundo com a cor do SERVIÇO (contínua, sem faixa), destaque da B (painel do Mac igual ao do telemóvel),
 Top 10 e capas como na A (números pesados em degradê atrás das capas, cor do serviço em hover), barra de baixo mais opaca e legível, Inter 800 nos títulos, sem «Continuar a ver».
Capturas: $OUT/<telemovel|mac>-<netflix|disney|hbo>-<topo|top10|meio>.png
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 servico_final.py   (IMG_MOCK=1 sem internet)"""
import os, re, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/servico-final"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
SERVICOS = {"netflix": (26, 7, 9), "disney": (7, 16, 42), "hbo": (18, 10, 38)}   # tom de base esperado (R, G, B)
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:260], flush=True)

def ctx_for(b, prof, w, h, dpr):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = dpr
    c = b.new_context(**kw); c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    if not os.environ.get("IMG_MOCK"):
        for host in ("images.metahub.space", "images.justwatch.com"):
            c.route(f"https://{host}/**", lambda r: r.continue_())
    return c

def rgba(s):
    m = re.match(r"rgba?\(([\d.]+), ([\d.]+), ([\d.]+)(?:, ([\d.]+))?", s or ""); return (float(m[1]), float(m[2]), float(m[3]), float(m[4]) if m[4] else 1.0) if m else None
def lum(c):
    f = lambda v: (v / 255 / 12.92) if v / 255 <= 0.03928 else (((v / 255) + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])
def contrast(a, b):
    la, lb = lum(a), lum(b); la, lb = max(la, lb), min(la, lb); return (la + 0.05) / (lb + 0.05)
def over(fg, bg):   # fg rgba sobre bg rgb
    a = fg[3]; return tuple(fg[i] * a + bg[i] * (1 - a) for i in range(3))

MEASURE = """function(){
  var q=function(s){return document.querySelector(s)},cs=function(e,p){return e?getComputedStyle(e,p||null):null};
  var inner=q('.fp-hero-inner'),n=q('.fp-top10-num'),po=q('.fp-top10-item .fp-poster'),bn=q('.fp-bnav'),lab=q('.fp-tab:not(.selected) .fp-tab-label'),tab=q('.fp-tab:not(.selected)'),t=q('.fp-hero-title'),c=q('.fp-poster.is-filled');
  var bf=function(e){var s=cs(e);return e&&(s.backdropFilter||s.webkitBackdropFilter)};
  return {sx:document.documentElement.scrollWidth-innerWidth,htmlBg:cs(document.documentElement).backgroundColor,pageH:document.documentElement.scrollHeight,
    innerBg:inner&&cs(inner).backgroundColor,innerBf:bf(inner),titleF:t&&cs(t).fontFamily,titleW:t&&cs(t).fontWeight,
    nf:n&&cs(n).fontFamily,nw:n&&cs(n).fontWeight,nclip:n&&(cs(n).webkitBackgroundClip||cs(n).backgroundClip),nimg:n&&cs(n).backgroundImage,posterShadow:(function(){var q=document.querySelector('.fp-row-track .fp-poster.is-filled');return q?cs(q).boxShadow:null})(),nov:(n&&po)?n.getBoundingClientRect().right-po.getBoundingClientRect().left:null,
    posterR:c&&parseFloat(cs(c).borderTopLeftRadius),
    bnBg:bn&&cs(bn).backgroundColor,bnBf:bn&&bf(bn),tabCol:tab&&cs(tab).color,labOp:lab&&cs(lab).opacity,
    cont:[].some.call(document.querySelectorAll('.fp-row-title'),function(x){return x.textContent==='Continuar a ver'}),appTop:(function(){var e=q('.fp-top');return e?cs(e).display:null})(),
    mark:!!q('.fp-vd-title')&&q('.fp-vd-title').getBoundingClientRect().width>0,bar:!!q('.fp-vd-bar-name')&&q('.fp-vd-bar-name').getBoundingClientRect().width>0,field:!!q('.fp-vd-field')&&q('.fp-vd-field').getBoundingClientRect().width>0,
    baked:!!q('.fp-hero-glass')&&getComputedStyle(q('.fp-hero-glass')).display!=='none'&&!!(inner&&inner.classList.contains('is-baked')),live:!!(inner&&inner.classList.contains('fp-glass-live')),
    blobs:[cs(document.body,'::before').display,cs(document.body,'::after').filter]}}"""

glass = {}
def backdrop_renderizado(b):
    """O WebKit do Playwright no Linux (CI) não desenha o backdrop-filter nas capturas (o do Mac da app desenha). Sonda: um painel com brightness(0) por cima de branco tem de sair escuro."""
    c = b.new_context(); pg = c.new_page(); pg.set_content("<body style='margin:0;background:#fff'><div style='position:fixed;left:0;top:0;width:60px;height:60px;-webkit-backdrop-filter:brightness(0);backdrop-filter:brightness(0)'></div></body>")
    from PIL import Image; import io
    px = Image.open(io.BytesIO(pg.screenshot(clip={"x": 10, "y": 10, "width": 20, "height": 20}))).convert("RGB").getpixel((5, 5)); c.close(); return sum(px) < 200
with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw); BDF = backdrop_renderizado(b); print('INFO backdrop-filter desenhado nas capturas deste motor:', BDF, flush=True)
    for prof, w, h, dpr, nome in [("phone", 390, 844, 2, "telemovel"), ("mac", 1440, 900, 1, "mac")]:
        c = ctx_for(b, prof, w, h, dpr); pg = c.new_page(); errs = []; collect_errors(pg, errs)
        for sv, (r0, g0, b0) in SERVICOS.items():
            t = f"{nome} {w} {sv}"
            pg.goto(BASE + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=25000); pg.wait_for_timeout(1800)
            m = pg.evaluate(MEASURE); hb = rgba(m["htmlBg"])
            esp = (11, 11, 15) if prof == "phone" else (r0, g0, b0)   # telemóvel «sem ar de IA»: fundo neutro (a cor do serviço só no topo, a desvanecer)
            check(f"{t}: fundo {'neutro' if prof == 'phone' else 'no tom do serviço'} ({m['htmlBg']})", hb and all(abs(hb[i] - e) <= 2 for i, e in enumerate(esp)), [m["htmlBg"], esp])
            check(f"{t}: sem manchas fortes (a mancha de baixo desligada; só um brilho suave)", m["blobs"][0] == "none" and m["blobs"][1] == "none", m["blobs"])
            check(f"{t}: topo da B fiel", m["appTop"] == "none" and ((m["mark"] and not m["field"]) if prof == "phone" else (m["bar"] and m["field"])), [m["appTop"], m["mark"], m["bar"], m["field"]])
            if prof == "phone": check(f"{t}: título Outfit 600 (telemóvel)", "Outfit" in (m["titleF"] or "") and m["titleW"] == "600", [m["titleF"], m["titleW"]])
            else: check(f"{t}: título Inter 800", "Inter" in (m["titleF"] or "") and m["titleW"] == "800", [m["titleF"], m["titleW"]])
            if prof == "phone": check(f"{t}: Top 10 no telemóvel (Outfit 800, número liso sem recorte pelo texto, sobreposto à capa, capas sem sombra)", "Outfit" in (m["nf"] or "") and int(m["nw"]) >= 700 and m["nclip"] != "text" and "gradient" not in (m["nimg"] or "") and (m["nov"] or 0) > 4 and m["posterShadow"] == "none", [m["nf"], m["nw"], m["nclip"], m["nimg"], m["nov"], m["posterShadow"]])
            else: check(f"{t}: Top 10 como na A (Outfit 800, degradê, sobreposto à capa)", "Outfit" in (m["nf"] or "") and int(m["nw"]) >= 700 and m["nclip"] == "text" and "linear-gradient" in (m["nimg"] or "") and (m["nov"] or 0) > 4, [m["nf"], m["nw"], m["nclip"], m["nov"]])
            check(f"{t}: capas das filas como na A (cantos ~11 px)", 10 <= m["posterR"] <= 13, m["posterR"])
            check(f"{t}: sem «Continuar a ver» e sem rolagem lateral", not m["cont"] and m["sx"] <= 0, [m["cont"], m["sx"]])
            if sv == "netflix": glass[prof] = (m["innerBg"], m["innerBf"], m["baked"], m["live"])
            if prof == "phone":
                bb = rgba(m["bnBg"]); tc = rgba(m["tabCol"]); op = float(m["labOp"])
                # pior caso: por trás do vidro uma capa branca; o texto (branco com a opacidade da etiqueta) sobre o vidro
                bg = over(bb, (255, 255, 255)); fg = over((tc[0], tc[1], tc[2], op), bg)
                check(f"{t}: barra de baixo quase opaca (>= 0,9, sem desfoque em tempo real) e contraste do texto >= 4,5 (pior caso {contrast(fg, bg):.1f})", bb[3] >= 0.9 and contrast(fg, bg) >= 4.5, [m["bnBg"], m["bnBf"], m["labOp"]])
            pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); pg.screenshot(path=f"{OUT}/{nome}-{sv}-topo.png")
            # legibilidade do painel: sem o texto, mede o fundo atrás do título, dos metadados e dos botões (o que se vê através do vidro) e calcula o contraste do branco sobre os 90 % mais claros
            rr = pg.evaluate("""() => { var a = document.querySelector('.fp-hero-title').getBoundingClientRect(), b = document.querySelector('.fp-hero-actions').getBoundingClientRect(); return {x: a.left, y: a.top, width: Math.max(a.right, b.right) - a.left, height: b.bottom - a.top}; }""")
            pg.add_style_tag(content=".fp-hero-inner *:not(.fp-hero-glass){visibility:hidden !important}"); pg.wait_for_timeout(150)
            import io
            from PIL import Image
            im = Image.open(io.BytesIO(pg.screenshot(clip=rr))).convert("RGB"); px = list(im.getdata())
            ls = sorted(lum(q) for q in px); l90 = ls[int(len(ls) * 0.9)]
            if prof == "mac" and not BDF: print(f"INFO {t}: legibilidade do painel do Mac não avaliada neste motor (sem backdrop-filter nas capturas; p90 do fundo cru {1.05 / (l90 + 0.05):.1f}); o Chromium avalia-a", flush=True)
            else: check(f"{t}: texto do painel legível sobre a imagem (contraste do branco sobre o fundo, p90: {1.05 / (l90 + 0.05):.1f})", 1.05 / (l90 + 0.05) >= 4.5, [round(l90, 3)])
            pg.evaluate("document.querySelectorAll('style').forEach(function(e){ if (e.textContent.indexOf('.fp-hero-inner *:not(.fp-hero-glass){visibility') === 0) e.remove() })")
            pg.evaluate("""() => { var r = document.querySelector('.fp-row-top10'); if (!r) return; window.scrollTo(0, r.getBoundingClientRect().top + scrollY - innerHeight * 0.15); }""")
            pg.wait_for_timeout(900)
            if prof == "mac" and sv == "netflix":
                pg.hover(".fp-top10-item:nth-child(3) .fp-poster"); pg.wait_for_timeout(500)
                chk = pg.evaluate("getComputedStyle(document.querySelectorAll('.fp-top10-num')[2]).backgroundImage")
                check(f"{t}: número em hover na cor do serviço", "rgb(229" in chk or "srgb" in chk or "color(" in chk or "229, 9, 20" in chk, chk[:140])
            pg.screenshot(path=f"{OUT}/{nome}-{sv}-top10.png"); pg.mouse.move(2, 2)
            pg.evaluate("window.scrollTo(0, Math.max(0, (document.documentElement.scrollHeight - innerHeight) / 2))"); pg.wait_for_timeout(1200); pg.screenshot(path=f"{OUT}/{nome}-{sv}-meio.png")
            pg.evaluate("window.scrollTo(0, 0)"); pg.wait_for_timeout(300)
        check(f"{nome} {w}: 0 erros na consola", not errs, errs[:2]); c.close()
    b.close()
# Mac: desfoque em tempo real, película 0,21. Telemóvel: o desfoque vem de um canvas desenhado uma vez (sem backdrop-filter a cada quadro; a película 0,55 está no canvas) ou, se o motor não desenha filtros no canvas, do desfoque em tempo real com película <= 0,6
ph = glass["phone"]; mc = glass["mac"]
check("painel de vidro: Mac com desfoque em tempo real e película 0,21; telemóvel SEM caixa de vidro (fundo transparente, sem desfoque, sem canvas cozido)", "blur(22px)" in (mc[1] or "") and rgba(mc[0])[3] < 0.3 and rgba(ph[0])[3] == 0 and "blur" not in (ph[1] or "") and not ph[2] and not ph[3], glass)
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
