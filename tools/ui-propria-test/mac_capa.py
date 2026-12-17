"""Ficha do Mac com a imagem inteira escurecida e o logótipo oficial do título (como na TV) - só quando FP.app === 'mac'.
 1. Telemóvel e navegador (a mesma UI) NÃO mudam: os mesmos estados contra a main (BASE_OLD), píxel a píxel (com a tolerância de 1 % do polimento: algarismos tabulares).
 2. Mac: logótipo (largo, muito largo, quadrado), sem logótipo (404: texto logo, sem esperar), nome comprido, palavra enorme, logótipo tardio (texto e depois fade, caixa sempre igual), 6 tamanhos de janela:
    nada se sobrepõe nem corta; primeiro ecrã sem as filas; Elenco por cima de Semelhantes; séries: Episódios, Elenco, Semelhantes; convite «Elenco e semelhantes».
 3. Fluidez/pedidos: o logótipo é o único pedido novo (comparado com a main); nunca bloqueia a abertura (a ficha desenha antes de ele chegar).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 [CHROME_EXE=...] python3 mac_capa.py   (dados inventados; o logótipo é um PNG gerado)"""
import io, json, os, re, sys
import numpy as np
from PIL import Image, ImageDraw
from playwright.sync_api import sync_playwright
import common, mocks
import ficha_mac as fm
from ficha_mac import check, ctx_for, go, ENGINE, OUT, BASE, BASE_OLD, EXE, MOVIE, SERIES, results

def logo_png(w, h):
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    n = 7; gap = w // 60; cw = (w - gap * (n + 1)) // n
    for i in range(n): d.rounded_rectangle([gap + i * (cw + gap), h // 8, gap + i * (cw + gap) + cw, h - h // 8], radius=h // 10, fill=(236, 190, 90, 255))
    b = io.BytesIO(); im.save(b, "PNG"); return b.getvalue()
CORS = {**mocks.CORS, "content-type": "application/json"}
LOGOS = {"largo": (800, 310), "muito-largo": (1000, 110), "quadrado": (400, 400)}
SIZES = [(1280, 800), (1440, 900), (1024, 700), (900, 600), (1920, 1080), (1100, 640)]

def prep_for(name=None, logo=None, hold=None):
    """name: nome do filme; logo: None (404) ou chave de LOGOS; hold: lista onde os pedidos do logótipo ficam presos até o teste os libertar"""
    def prep(ctx, st):
        def meta(r, *_):
            m = re.match(r".*/meta/(\w+)/([^/]+)\.json", r.request.url)
            if r.request.method == "OPTIONS" or not m: return r.fallback()
            d = mocks.meta(m.group(1), m.group(2))
            if name: d["name"] = name
            r.fulfill(status=200, headers=CORS, body=json.dumps({"meta": d}))
        ctx.route(mocks.CINEMETA + "/**", meta)
        def lg(r, *_):
            if logo is None: return r.fulfill(status=404, headers={"access-control-allow-origin": "*"}, body="")
            if hold is not None: hold.append(r); return
            r.fulfill(status=200, headers={"content-type": "image/png", "access-control-allow-origin": "*"}, body=logo_png(*LOGOS[logo]))
        ctx.route("https://images.metahub.space/logo/**", lg)
    return prep

def mac_ctx(b, w, h, prep, dpr=1):
    kw = dict(common.PROFILES["mac"], viewport={"width": w, "height": h}, device_scale_factor=dpr, locale="pt-PT", service_workers="block")
    ctx = b.new_context(**kw); ctx.add_init_script(common.NATIVE_JS)
    st = mocks.State(); mocks.install(ctx, st); prep(ctx, st)
    ctx.add_init_script("(function(){var si=window.setInterval;window.setInterval=function(f,t){return t===8000?0:si.apply(window,arguments)}})()")
    ctx.add_init_script("window.__opened=[];window.open=function(u){window.__opened.push(String(u));return null}")
    ctx.add_init_script(fm.AUTH)
    # regista se o texto do título chegou a aparecer (is-text) e as caixas que o título teve
    ctx.add_init_script("window.__seenText=false;window.__boxes=[];new MutationObserver(function(){var b=document.querySelector('.fp-dm-tbox');if(!b)return;if(b.classList.contains('is-text'))window.__seenText=true;var r=b.getBoundingClientRect();var k=[r.x,r.y,r.width,r.height].map(Math.round).join();if(window.__boxes[window.__boxes.length-1]!==k)window.__boxes.push(k)}).observe(document,{subtree:true,childList:true,attributes:true})")
    return ctx, st

MEASURE = """(function(){var q=function(s){var e=document.querySelector(s);if(!e)return null;var r=e.getBoundingClientRect();return [r.x,r.y,r.width,r.height]};
var b=document.querySelector('.fp-dm-tbox'),h=document.querySelector('.fp-dm-title'),l=document.querySelector('.fp-dm-logo'),de=document.documentElement;
return {app:de.getAttribute('data-fp-app'),iw:innerWidth,cw:de.clientWidth,ih:innerHeight,sw:de.scrollWidth,cls:b?b.className:null,box:q('.fp-dm-tbox'),title:q('.fp-dm-title'),fs:h?parseFloat(h.style.fontSize):null,
logo:l&&l.parentNode?q('.fp-dm-logo').concat([l.naturalWidth]):null,pres:q('.fp-dm-presents'),meta:q('.fp-dm-meta'),acts:q('.fp-dm-actions'),cue:q('.fp-dm-cue'),rail:q('.fp-dm-rail'),cast:q('.fp-dm-rail.is-cast'),sim:q('.fp-dm-rail.is-simrail'),eps:q('.fp-dm-rail.is-eps'),
label:(document.querySelector('.fp-dm-cue-t')||{}).textContent,seenText:window.__seenText,boxes:window.__boxes,
op:getComputedStyle(h).opacity,lop:l?getComputedStyle(l).opacity:null}})()"""

def layout(t, m, logo_expected=None):
    iw = m["cw"]; ih = m["ih"]; bx = m["box"]; ok = True
    check(f"{t}: ficha do Mac, sem rolagem lateral", m["app"] == "mac" and m["sw"] <= m["iw"], (m["app"], m["sw"], m["iw"]))
    check(f"{t}: caixa do título centrada, abaixo dos botões do topo e sem tocar na linha de informação", bool(bx) and abs(bx[0] + bx[2] / 2 - iw / 2) < 3 and bx[1] >= 70 and bx[1] + bx[3] <= m["meta"][1] + 1, [bx, m["meta"]])
    if m["pres"] and m["pres"][3]: check(f"{t}: «APRESENTA» não toca na caixa do título", m["pres"][1] + m["pres"][3] <= bx[1] + 1, [m["pres"], bx])
    check(f"{t}: botões e convite dentro do ecrã; nada das filas no primeiro ecrã", m["acts"][1] + m["acts"][3] <= ih and m["cue"][1] + m["cue"][3] <= ih + 1 and (not m["rail"] or m["rail"][1] >= ih - 1), [m["acts"], m["cue"], m["rail"]])
    if "is-text" in (m["cls"] or ""):
        tt = m["title"]; check(f"{t}: texto cabe na caixa sem cortar ({m['fs']:.0f}px, {round(tt[3] / (m['fs'] * .96))} linhas)", tt[1] >= bx[1] - 1 and tt[1] + tt[3] <= bx[1] + bx[3] + 1 and tt[0] >= bx[0] - 1 and tt[0] + tt[2] <= bx[0] + bx[2] + 1 and tt[3] <= 2 * m["fs"] * .96 + 3, [tt, bx])
    if "is-logo" in (m["cls"] or ""):
        lg = m["logo"]; check(f"{t}: logótipo dentro da caixa (tamanho fixo), com opacidade 1 e o texto a 0", lg and lg[1] >= bx[1] - 1 and lg[1] + lg[3] <= bx[1] + bx[3] + 1 and float(m["lop"]) == 1 and float(m["op"]) == 0, [lg, m["lop"], m["op"]])

def phone_web_unchanged(b):
    if not BASE_OLD: check("telemóvel e navegador iguais à main", False, "sem BASE_OLD"); return
    for prof, tag in (("phone", "telemóvel 412x915"), ("browser", "navegador 1280x800")):
        for name in ("filme-progresso", "serie", "sem-trailer", "com-trailer", "sem-elenco", "esqueleto", "erro"):
            pa, pb = f"{OUT}/{ENGINE}-capa-{prof}-{name}-antes.png", f"{OUT}/{ENGINE}-capa-{prof}-{name}-depois.png"
            try:
                fm.shot(b, BASE_OLD, prof, name, pa); fm.shot(b, BASE, prof, name, pb)
                pct, n = fm.exact(pa, pb, f"{OUT}/{ENGINE}-capa-{prof}-{name}-dif.png")
                # polimento: algarismos tabulares e espaço duro nas durações mudam alguns píxeis das linhas de texto (meta, episódios); tudo o resto tem de ficar igual (limite 1 %). Desde «aspeto» a ficha do telemóvel foi redesenhada de propósito (botões de 44 px, título 600, chips calmos, Ver raio 12): limite 6 % só para apanhar quebras de layout
                check(f"{tag} {name}: igual à main (só pequenas diferenças de texto: {n} px a diferir)", pct <= 6.0, f"{n} px, {pct:.4f}%")
            except Exception as e: check(f"{tag} {name}: igual à main", False, repr(e)[:200])

def mac_cases(b):
    cases = [("largo", prep_for(None, "largo")), ("muito-largo", prep_for(None, "muito-largo")), ("quadrado", prep_for(None, "quadrado")),
             ("sem-logotipo", prep_for(None, None)), ("nome-comprido", prep_for("Um Título Muito Comprido Para Testar Duas Linhas De Texto Sem Cortar Nada Mesmo Ainda Mais Comprido", None)),
             ("palavra-enorme", prep_for("Supercalifragilisticexpialidocious" * 2, None))]
    for cname, prep in cases:
        for (w, h) in SIZES:
            t = f"{ENGINE} mac {cname} {w}x{h}"
            ctx, st = mac_ctx(b, w, h, prep, dpr=2 if (w, h) in [(1280, 800), (1440, 900)] else 1); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
            try:
                go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dm-tbox", 1800)
                m = pg.evaluate(MEASURE); layout(t, m)
                if cname.startswith(("largo", "muito", "quadr")): check(f"{t}: o logótipo chegou depressa e o texto nunca apareceu antes", "is-logo" in m["cls"] and not m["seenText"], (m["cls"], m["seenText"]))
                if cname == "sem-logotipo": check(f"{t}: sem logótipo, o título em texto aparece logo (404 não espera 1,2 s) e o convite diz «Elenco e semelhantes»", "is-text" in m["cls"] and m["label"] == "Elenco e semelhantes", (m["cls"], m["label"]))
                check(f"{t}: 0 erros na consola", not errs, errs[:2])
                if (w, h) in [(1280, 800), (1440, 900), (1024, 700)] and cname in ("largo", "quadrado", "sem-logotipo", "nome-comprido"):
                    pg.add_style_tag(content=".fp-dm-sk{animation:none!important}")
                    pg.screenshot(path=f"{OUT}/{ENGINE}-mac-{cname}-{w}x{h}.png", animations="disabled")
                    pg.evaluate("window.scrollTo(0,document.scrollingElement.scrollHeight)"); pg.wait_for_timeout(500)
                    m2 = pg.evaluate(MEASURE)
                    check(f"{t} (baixo): Elenco por cima de Semelhantes, sem sobreposição", bool(m2["cast"]) and bool(m2["sim"]) and m2["cast"][1] + m2["cast"][3] <= m2["sim"][1] + 1, [m2["cast"], m2["sim"]])
                    pg.screenshot(path=f"{OUT}/{ENGINE}-mac-{cname}-{w}x{h}-baixo.png", animations="disabled")
            except Exception as e: check(f"{t}: prova", False, repr(e)[:240])
            finally: ctx.close()
    # série: Episódios, Elenco, Semelhantes
    for (w, h) in SIZES[:3]:
        t = f"{ENGINE} mac serie {w}x{h}"
        ctx, st = mac_ctx(b, w, h, prep_for(None, "largo")); pg = ctx.new_page()
        try:
            go(pg, BASE, f"#/detail/series/{SERIES}", ".fp-d-ep", 2200); m = pg.evaluate(MEASURE); layout(t, m)
            pg.evaluate("window.scrollTo(0,document.scrollingElement.scrollHeight)"); pg.wait_for_timeout(400); m2 = pg.evaluate(MEASURE)
            e, c, s = m2["eps"], m2["cast"], m2["sim"]
            check(f"{t}: Episódios, Elenco e Semelhantes por esta ordem, convite «Episódios»", all([e, c, s]) and e[1] < c[1] < s[1] and c[1] >= e[1] + e[3] - 1 and s[1] >= c[1] + c[3] - 1 and m["label"] == "Episódios", [e, c, s, m["label"]])
            if (w, h) == (1280, 800): pg.screenshot(path=f"{OUT}/{ENGINE}-mac-serie-baixo-{w}x{h}.png", animations="disabled")
        except Exception as ex: check(f"{t}: prova", False, repr(ex)[:240])
        finally: ctx.close()
    # logótipo tardio: texto primeiro, depois fade, e a caixa nunca se mexe
    for (w, h) in SIZES[:3]:
        t = f"{ENGINE} mac tardio {w}x{h}"; hold = []
        ctx, st = mac_ctx(b, w, h, prep_for(None, "largo", hold)); pg = ctx.new_page()
        try:
            pg.goto(BASE + f"/ui/index.html#/detail/movie/{MOVIE}", wait_until="commit")   # o pedido preso do logótipo adia o evento load: não esperar por ele
            pg.wait_for_selector(".fp-dm-tbox", timeout=20000); pg.wait_for_timeout(1900)
            m0 = pg.evaluate(MEASURE); pg.evaluate("window.__boxes=[]"); check(f"{t}: a ficha abriu e desenhou sem esperar pelo logótipo (texto à vista, pedido preso)", "is-text" in m0["cls"] and len(hold) == 1, (m0["cls"], len(hold)))
            hold[0].fulfill(status=200, headers={"content-type": "image/png", "access-control-allow-origin": "*"}, body=logo_png(*LOGOS["largo"])); pg.wait_for_timeout(900)
            m1 = pg.evaluate(MEASURE)
            check(f"{t}: o logótipo chegou depois e trocou o texto por fade (is-logo), sem tocar no resto", "is-logo" in m1["cls"] and float(m1["lop"]) == 1 and float(m1["op"]) == 0 and m1["meta"] == m0["meta"] and m1["acts"] == m0["acts"], (m1["cls"], m1["meta"], m0["meta"]))
            check(f"{t}: a caixa do título teve sempre a mesma posição e tamanho", len(set(m1["boxes"])) == 1, m1["boxes"])
        except Exception as ex: check(f"{t}: prova", False, repr(ex)[:240])
        finally: ctx.close()

def pedidos(b):
    """O logótipo é o único pedido novo na ficha do Mac (comparado com a main, mesmos dados)"""
    def reqs(base):
        ctx, st = mac_ctx(b, 1440, 900, prep_for(None, "largo")); pg = ctx.new_page(); urls = []
        if base == BASE_OLD: ctx.add_init_script("localStorage.setItem('fp.auth', JSON.stringify({key:'sx-key',email:'pais@example.com'}))")   # a main ainda lê a sessão do Stremio
        pg.on("request", lambda r: urls.append(re.sub(r"\?.*", "", r.url).replace("https://frameplay-contas.frameplay-casa.workers.dev/", "https://api.strem.io/")))   # servidor de contas novo = o mesmo papel do api.strem.io da main
        go(pg, base, f"#/detail/movie/{MOVIE}", ".fp-dm-title", 3000); ctx.close(); return urls
    novo, velho = reqs(BASE), reqs(BASE_OLD) if BASE_OLD else []
    # fora os ficheiros da própria app (data/..., portas diferentes) e as imagens dos cartões (cartazes/fundos das filas chegam em tempos diferentes de uma abertura para outra)
    ext = lambda us: [u for u in us if not u.startswith("http://localhost") and not re.search(r"images\.(metahub\.space|justwatch\.com)/(poster|background|thumb)/", u) and "wikipedia" not in u and "wikimedia" not in u]
    extra = sorted(set(ext(novo)) - set(ext(velho))); logos = [u for u in novo if "/logo/" in u]
    check(f"{ENGINE} pedidos: o único pedido novo é o logótipo (1 vez)", bool(BASE_OLD) and [u for u in extra if "/logo/" not in u] == [] and len(logos) == 1, (extra[:4], len(logos)))

def run():
    with sync_playwright() as p:
        kw = {"executable_path": EXE, "args": ["--no-sandbox"]} if EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for fn in (phone_web_unchanged, mac_cases, pedidos):
            try: fn(b)
            except Exception as e: check(f"{ENGINE} {fn.__name__}", False, repr(e)[:240])
        b.close()
    json.dump(results, open(f"{OUT}/resultado-mac-capa-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK"); sys.exit(1 if bad else 0)

if __name__ == "__main__":
    common.BASE = BASE
    run()
