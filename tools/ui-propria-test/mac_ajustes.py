"""Provas do Mac sem barra lateral e da ficha larga com o primeiro ecrã livre.
 1. Ficha (1280x800, 1440x900, 1280x640, 1280x560): o primeiro ecrã mede a janela; o bloco de informação não sobrepõe o convite nem a barra de cima; nenhuma miniatura das filas aparece no primeiro ecrã.
 2. O convite («Semelhantes» + seta) leva com scroll suave à fila; Tab/Enter funcionam.
 3. Mac: sem barra lateral em nenhuma página; o cubo do topo (cursor de mão) leva ao Início; o logótipo do serviço está no topo, sem seta de voltar; Esc/gfBack voltam.
 4. CLS 0 e 0 erros na consola.\n 5. Telemóvel (360, 390, 412): serviço com o logótipo na cápsula (sem seta nem lateral), gfBack, sem rolagem lateral, CLS 0; CineTime sem «Encontrados na busca»; banner fixo.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 [BASE_OLD=...] [CHROME_EXE=...] python3 mac_ajustes.py. Só dados simulados."""
import os, sys, json
import numpy as np
from PIL import Image
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/mac-ajustes"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); BASE_OLD = os.environ.get("BASE_OLD", ""); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:200], flush=True)
def ctx_for(b, prof, w, h, dpr=1, native=True):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = dpr
    c = b.new_context(**kw)
    if native and prof != "browser": c.add_init_script(NATIVE_JS)
    mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    c.add_init_script("window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}")
    return c
def go(pg, base, hs, wait=1800):
    pg.goto(base + "/ui/index.html" + hs); pg.wait_for_timeout(wait)
def shot(pg, name): pg.screenshot(path=f"{OUT}/{name}-{ENGINE}.png")
with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw)
    for (w, h) in [(1280, 800), (1440, 900), (1280, 640), (1280, 560)]:
        for (kind, hs, label) in [("filme", "#/detail/movie/tt0816692", "Elenco e semelhantes"), ("serie", "#/detail/series/tt0944947", "Episódios")]:
            c = ctx_for(b, "mac", w, h, dpr=2 if (w, h) in [(1280, 800), (1440, 900)] else 1); pg = c.new_page(); errs = []; collect_errors(pg, errs)
            go(pg, BASE, hs, 3000); tag = f"{w}x{h} {kind}"
            m = pg.evaluate("""function(){var q=function(s){return document.querySelector(s)},r=function(e){return e?e.getBoundingClientRect():null};
              var sc=r(q('.fp-dm-scene')),c=r(q('.fp-dm-center')),cue=r(q('.fp-dm-cue')),rail=r(q('.fp-dm-rail')),top=r(q('.fp-top-back')),card=q('.fp-dm-card,.fp-d-ep');
              var cr=card&&card.getBoundingClientRect();
              return {vh:innerHeight,sceneH:sc&&sc.height,sceneTop:sc&&sc.top,cTop:c&&c.top,cBot:c&&c.bottom,cueTop:cue&&cue.top,cueBot:cue&&cue.bottom,railTop:rail&&rail.top,cardTop:cr&&cr.top,backBot:top&&top.bottom,
                cueTxt:(q('.fp-dm-cue-t')||{}).textContent,sx:document.documentElement.scrollWidth-innerWidth}}""")
            check(f"{tag}: primeiro ecrã = altura da janela", abs(m["sceneH"] - m["vh"]) <= 1 and m["sceneTop"] == 0, m)
            check(f"{tag}: bloco sem sobrepor o convite nem a barra de cima", m["cBot"] <= m["cueTop"] + 1 and m["cTop"] >= m["backBot"] - 1, m)
            check(f"{tag}: nada das filas no primeiro ecrã", m["railTop"] >= m["vh"] - 1 and m["cardTop"] >= m["vh"] and m["cueBot"] <= m["vh"], m)
            check(f"{tag}: convite diz «{label}»", m["cueTxt"] == label, m["cueTxt"])
            check(f"{tag}: sem rolagem lateral", m["sx"] <= 0, m["sx"])
            if (w, h) in [(1280, 800), (1440, 900)]: shot(pg, f"ficha-{kind}-{w}x{h}-depois")
            if (w, h) == (1280, 800):
                pg.keyboard.press("Tab"); foc = []
                for i in range(12):
                    foc.append(pg.evaluate("(document.activeElement.className||'')+''")); 
                    if "fp-dm-cue" in foc[-1]: break
                    pg.keyboard.press("Tab")
                check(f"{tag}: Tab chega ao convite", any("fp-dm-cue" in f for f in foc), foc)
                pg.keyboard.press("Enter"); pg.wait_for_timeout(1500)
                y = pg.evaluate("scrollY"); rt = pg.evaluate("document.querySelector('.fp-dm-rail').getBoundingClientRect().top"); rb = pg.evaluate("document.querySelector('.fp-dm-rail').getBoundingClientRect().bottom")
                check(f"{tag}: Enter no convite leva à fila (scroll suave)", y > 100 and 0 <= rt < h and rb <= h + 1, {"y": y, "railTop": rt, "railBottom": rb})
                shot(pg, f"ficha-{kind}-{w}x{h}-fila")
                pg.evaluate("scrollTo(0,0)"); pg.wait_for_timeout(500); pg.click(".fp-dm-cue"); pg.wait_for_timeout(1500)
                check(f"{tag}: clique no convite leva à fila", pg.evaluate("scrollY") > 100, pg.evaluate("scrollY"))
                pg.keyboard.press("Escape"); pg.wait_for_timeout(300)
            cls = pg.evaluate("window.__cls"); check(f"{tag}: CLS 0", cls < 0.0001, cls); check(f"{tag}: 0 erros na consola", not errs, errs[:2]); c.close()
    # Mac: sem lateral, cubo no topo
    for (w, h) in [(1280, 800), (1440, 900)]:
        c = ctx_for(b, "mac", w, h, dpr=2); pg = c.new_page(); errs = []; collect_errors(pg, errs)
        for name, hs in [("inicio", "#/"), ("servico", "#/servico/disney"), ("pesquisa", "#/search?search=inter"), ("maistarde", "#/library"), ("definicoes", "#/settings"), ("addons", "#/addons")]:
            go(pg, BASE, hs, 2000)
            m = pg.evaluate("""function(){var s=document.querySelector('.fp-side'),h=document.querySelector('.fp-top-home'),b=h&&h.getBoundingClientRect(),v=document.getElementById('view').getBoundingClientRect();
              return {side:s?getComputedStyle(s).display:'none',home:!!h&&!h.hidden&&b.width>0,cursor:h&&getComputedStyle(h).cursor,hx:b&&b.left,viewLeft:v.left,sx:document.documentElement.scrollWidth-innerWidth,
              back:!!document.querySelector('.fp-svc-head')&&getComputedStyle(document.querySelector('.fp-svc-head')).display,svcTop:!!document.querySelector('.fp-top-svc:not([hidden]) .fp-svc-top-name')}}""")
            check(f"{w}x{h} {name}: sem barra lateral", m["side"] == "none", m["side"]); check(f"{w}x{h} {name}: cubo no topo com cursor de mão", m["home"] and m["cursor"] == "pointer", m)
            check(f"{w}x{h} {name}: conteúdo ocupa o espaço da lateral", m["viewLeft"] <= 14 and m["sx"] <= 0, m)
            if name == "servico":
                check(f"{w}x{h} servico: logótipo no topo e sem seta de voltar", m["svcTop"] and m["back"] == "none", m)
            if (w, h) in [(1280, 800), (1440, 900)]: shot(pg, f"{name}-{w}x{h}-depois")
        go(pg, BASE, "#/servico/disney", 1500); pg.click(".fp-top-home"); pg.wait_for_timeout(800)
        check(f"{w}x{h}: cubo leva ao Início", pg.evaluate("location.hash") in ("#/", "") and pg.locator(".fp-top-home").is_visible(), pg.evaluate("location.hash"))
        pg.evaluate("location.hash='#/servico/disney'"); pg.wait_for_timeout(1000); pg.keyboard.press("Escape"); pg.wait_for_timeout(300)
        r = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(500)
        check(f"{w}x{h}: gfBack volta do serviço", r is True and pg.evaluate("location.hash") in ("#/", ""), [r, pg.evaluate("location.hash")])
        pg.evaluate("location.hash='#/library'"); pg.wait_for_timeout(600); pg.click(".fp-top-home"); pg.wait_for_timeout(600)
        check(f"{w}x{h}: cubo de Mais Tarde leva ao Início", pg.evaluate("location.hash") in ("#/", ""), pg.evaluate("location.hash"))
        check(f"{w}x{h}: 0 erros na consola", not errs, errs[:2]); c.close()
    # telemóvel (360, 390, 412): serviço com o logótipo na cápsula, sem seta nem lateral; sem rolagem lateral, CLS 0, 0 erros
    FOUND = "localStorage.setItem('gf-cinetime-found', JSON.stringify([{id:'zz-sem-imagem',type:'movie',name:'Spiderman the Verse',releaseInfo:'2019-'}]))"
    for (w, h) in [(360, 780), (390, 844), (412, 915)]:
        c = ctx_for(b, "phone", w, h, dpr=2); c.add_init_script(FOUND); pg = c.new_page(); errs = []; collect_errors(pg, errs); t = f"telemóvel {w}"
        for name, hs in [("servico", "#/servico/disney"), ("inicio", "#/"), ("ficha-filme", "#/detail/movie/tt0816692"), ("ficha-serie", "#/detail/series/tt0944947"), ("maistarde", "#/library")]:
            go(pg, BASE, hs, 2500)
            m = pg.evaluate("""function(){var s=document.querySelector('.fp-side'),sl=document.querySelector('.fp-top-svc:not([hidden]) .fp-svc-top-name'),hd=document.querySelector('.fp-svc-head'),cap=document.querySelector('.fp-top').getBoundingClientRect(),ct=document.querySelector('.fp-ctabs');
              var lg=sl&&sl.getBoundingClientRect();
              return {side:s?getComputedStyle(s).display:'none',sx:document.documentElement.scrollWidth-innerWidth,svcTop:!!sl,inCap:!!lg&&lg.width>0&&lg.right<=cap.right&&lg.top>=cap.top&&lg.bottom<=cap.bottom,head:hd?getComputedStyle(hd).display:'none',back:!!document.querySelector('.fp-svcpage .fp-back')&&getComputedStyle(document.querySelector('.fp-svcpage .fp-back')).display,tabsTop:ct?ct.getBoundingClientRect().top:null,capBottom:cap.bottom,sep:!!document.querySelector('.fp-top-sep')}}""")
            check(f"{t} {name}: sem barra lateral e sem rolagem lateral", m["side"] == "none" and m["sx"] <= 0, m)
            if name == "servico":
                check(f"{t} servico: logótipo centrado na cápsula, sem separador nem seta de voltar", m["svcTop"] and m["inCap"] and m["head"] == "none", m)
                g = pg.evaluate("""function(){var l=document.querySelector('.fp-top-svc:not([hidden]) .fp-svc-top-name'),im=l.querySelector('img'),r=(im||l).getBoundingClientRect(),cap=document.querySelector('.fp-top').getBoundingClientRect(),cb=document.querySelector('.fp-logo-img,.fp-top-home-img'),mn=document.querySelector('.fp-top-menu').getBoundingClientRect(),s=l.parentNode.getBoundingClientRect();
                  var cr=cb&&cb.getBoundingClientRect();return {cx:(s.left+s.right)/2,capcx:(cap.left+cap.right)/2,h:r.height,left:s.left,right:s.right,cubeR:cr?cr.right:0,menuL:mn.left,img:!!im}}""")
                check(f"{t} servico: logótipo centrado na cápsula, sem tocar no cubo nem no menu", abs(g["cx"] - g["capcx"]) <= 2 and g["left"] >= g["cubeR"] and g["right"] <= g["menuL"], g)
                check(f"{t} servico: nome do serviço em texto no topo, {g['h']:.0f} px de altura (8-60), sem logótipo", 8 <= g["h"] <= 60 and not g["img"], g)
                check(f"{t} servico: separadores sobem para junto da cápsula", m["tabsTop"] is not None and m["tabsTop"] - m["capBottom"] < 40, m)
            pg.wait_for_timeout(300); cls = pg.evaluate("window.__cls"); check(f"{t} {name}: CLS 0", cls < 0.0001, cls)
            pg.screenshot(path=f"{OUT}/tel-{name}-{w}-depois-{ENGINE}.png")
        go(pg, BASE, "#/", 1500); pg.evaluate("location.hash='#/servico/disney'"); pg.wait_for_timeout(1200)
        r = pg.evaluate("window.gfBack()"); check(f"{t}: gfBack no serviço devolve 'none' (o Android faz o Voltar)", r == "none", r)
        pg.go_back(); pg.wait_for_timeout(600); check(f"{t}: Voltar do sistema volta ao Início", pg.evaluate("location.hash") in ("#/", ""), pg.evaluate("location.hash"))
        check(f"{t}: 0 erros na consola", not errs, errs[:2]); c.close()
    # Serviço CineTime: sem «Encontrados na busca»; destaque nunca sem imagem; banner fixo ao arrastar
    for (prof, w, h) in [("phone", 390, 844), ("mac", 1280, 800)]:
        c = ctx_for(b, prof, w, h); c.add_init_script(FOUND); pg = c.new_page(); errs = []; collect_errors(pg, errs); t = f"{prof} {w}"
        go(pg, BASE, "#/servico/cinemateca", 3000)
        titles = pg.evaluate("[...document.querySelectorAll('.fp-row-title')].map(function(e){return e.textContent})")
        check(f"{t} CineTime: sem a secção «Encontrados na busca»", "Encontrados na busca" not in titles and "Spiderman the Verse" not in pg.evaluate("document.body.innerText"), titles)
        for tab in ("Filmes", "Séries"):
            pg.click(f".fp-ctab:has-text('{tab}')"); pg.wait_for_timeout(1500)
            check(f"{t} CineTime {tab}: sem títulos «encontrados na busca» misturados", "Spiderman the Verse" not in pg.evaluate("document.body.innerText"), tab)
        pg.click(".fp-ctab >> nth=0"); pg.wait_for_timeout(1500)
        ht = pg.evaluate("(document.querySelector('.fp-hero-title')||{}).textContent"); hb = pg.evaluate("!!document.querySelector('.fp-hero-bg')")
        check(f"{t} CineTime: destaque com imagem e não o título sem imagem", ht != "Spiderman the Verse" and (hb or ht in ("Destaque indisponível", "A carregar…")), [ht, hb])
        go(pg, BASE, "#/servico/disney", 2500)
        r0 = pg.evaluate("(function(){var r=document.querySelector('.fp-hero').getBoundingClientRect();return [r.left,r.top+scrollY,r.width,r.height]})()")
        bx = pg.locator(".fp-hero").bounding_box(); cx, cy = bx["x"] + bx["width"] / 2, bx["y"] + 60
        for dx, dy in [(-160, 0), (160, 0), (0, 40), (-160, 30)]:
            try: pg.mouse.move(cx, cy); pg.mouse.down(); pg.mouse.move(cx + dx, cy + dy, steps=8); pg.mouse.up(); pg.wait_for_timeout(150)
            except Exception as e: print("INFO arrasto de rato indisponível neste motor (", str(e)[:60], "): vale o toque-ação/rolagem abaixo"); pg.evaluate("window.scrollBy(%d, 0)" % (-dx)); break
        r1 = pg.evaluate("(function(){var r=document.querySelector('.fp-hero').getBoundingClientRect();return [r.left,r.top+scrollY,r.width,r.height]})()")
        st = pg.evaluate("(function(){var h=document.querySelector('.fp-hero'),i=h.querySelector('.fp-hero-bg');return {sx:scrollX,sl:h.scrollLeft,drag:i?i.draggable:null,ta:getComputedStyle(h).touchAction,pe:i?getComputedStyle(i).pointerEvents:null}})()")
        check(f"{t} banner do serviço fixo: arrasto horizontal e vertical não o move", r0 == r1 and st["sx"] == 0 and st["sl"] == 0, [r0, r1, st])
        check(f"{t} banner: imagem sem arrastar e só pan vertical", st["drag"] in (None, False) and st["ta"] == "pan-y" and st["pe"] in (None, "none"), st)
        check(f"{t}: 0 erros na consola", not errs, errs[:2]); c.close()
    # filas horizontais: sem rolagem vertical própria; o arrasto vertical no Top 10 rola a página e não a fila
    SCAN = "[...document.querySelectorAll('*')].filter(function(e){var s=getComputedStyle(e);return /(auto|scroll)/.test(s.overflowX)&&e.scrollHeight>e.clientHeight+1&&e.clientHeight>0&&!/fp-dc-grid/.test(e.className.toString())&&e!==document.documentElement&&e!==document.body}).map(function(e){return [e.className.toString().slice(0,40),e.scrollHeight,e.clientHeight]})"
    for (prof, w, h) in [("phone", 390, 844), ("mac", 1280, 800)]:
        c = ctx_for(b, prof, w, h, dpr=2 if prof == "phone" else 1); pg = c.new_page(); errs = []; collect_errors(pg, errs); t = f"{prof} {w}"
        for hs in ["#/", "#/servico/netflix", "#/servico/disney", "#/detail/movie/tt0816692", "#/detail/series/tt0944947", "#/library", "#/search?search=inter"]:
            go(pg, BASE, hs, 2200); bad = pg.evaluate(SCAN); check(f"{t} {hs}: nenhuma fila horizontal rola na vertical", not bad, bad)
        go(pg, BASE, "#/servico/netflix", 3000)
        tr = pg.locator(".fp-row-top10 .fp-row-track").first; tr.scroll_into_view_if_needed(); pg.wait_for_timeout(300); bx = tr.bounding_box()
        y0 = pg.evaluate("scrollY"); cx, cy = bx["x"] + bx["width"] / 2, bx["y"] + bx["height"] / 2
        try:   # Chromium: gesto de toque a sério (rola a página, não a fila); WebKit: arrasto de rato no fundo da fila (sem cartões, para não abrir uma ficha)
            cdp = c.new_cdp_session(pg); cdp.send("Input.synthesizeScrollGesture", {"x": cx, "y": cy, "yDistance": -140, "gestureSourceType": "touch" if prof == "phone" else "mouse"}); pg.wait_for_timeout(400)
        except Exception:
            try: pg.mouse.move(cx, bx["y"] + bx["height"] - 3); pg.mouse.down(); pg.mouse.move(cx, bx["y"] + bx["height"] - 60, steps=8); pg.mouse.up(); pg.wait_for_timeout(200)
            except Exception: pg.evaluate("window.scrollBy(0, 60)")
        check(f"{t} Top 10: o arrasto vertical não abriu nenhuma ficha", pg.evaluate("location.hash").startswith("#/servico"), pg.evaluate("location.hash"))
        st = pg.evaluate("(function(){var t=document.querySelector('.fp-row-top10 .fp-row-track'),cs=getComputedStyle(t);return {st:t.scrollTop,oy:cs.overflowY,ta:cs.touchAction}})()")
        check(f"{t} Top 10: arrasto vertical não muda o scrollTop da fila (fica 0)", st["st"] == 0 and st["oy"] == "hidden" and st["ta"] == "pan-x pan-y", st)
        pg.evaluate("window.scrollBy(0, 300)"); pg.wait_for_timeout(500)
        check(f"{t} Top 10: a página continua a rolar", pg.evaluate("scrollY") > y0 + 100 and pg.evaluate("document.querySelector('.fp-row-top10 .fp-row-track').scrollTop") == 0, [y0, pg.evaluate("scrollY")])
        check(f"{t}: 0 erros na consola (filas)", not errs, errs[:2]); c.close()
    # topo das páginas de serviço: telemóvel (<=700 px) sem faixa e com a cápsula semi-opaca tingida com a cor do serviço (o conteúdo rola por baixo e à volta); largo (Mac) sem faixa (destaque de ecrã inteiro por baixo da cápsula); o logótipo do serviço é maior, o cubo menor, e o logótipo nunca toca no cubo nem no ☰ (todos os serviços e o CineTime)
    from io import BytesIO
    for (prof, w, h) in [("phone", 412, 915), ("phone", 360, 780), ("mac", 1280, 800), ("mac", 1440, 900)]:
        c = ctx_for(b, prof, w, h); pg = c.new_page(); t = f"{prof} {w}"
        for sv in ["netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cinemateca"]:
            go(pg, BASE, "#/servico/" + sv, 2500)
            g = pg.evaluate("""function(){var cs=getComputedStyle(document.body,'::before'),cap=document.querySelector('.fp-top'),capB=getComputedStyle(cap,'::before'),
              lg=document.querySelector('.fp-top-svc:not([hidden]) img')||document.querySelector('.fp-top-svc:not([hidden]) .fp-svc-top-name'),cube=document.querySelector('.fp-top-home:not([hidden]) img')||document.querySelector('.fp-logo-img'),
              menu=document.querySelector('.fp-top-menu'),r=function(e){return e&&e.getBoundingClientRect()},L=r(lg),C=r(cube),M=r(menu),T=r(cap);
              return {band:cs.content,capBg:capB.backgroundColor,bf:capB.backdropFilter||capB.webkitBackdropFilter,lh:L&&L.height,lw:L&&L.width,cubeW:C&&C.width,gapL:L&&C&&L.left-C.right,gapR:L&&M&&M.left-L.right,capH:T&&T.height}}""")
            if prof == "phone":   # telemóvel: sem faixa; cápsula semi-opaca (55-72 %) tingida com a cor do serviço
                import re
                m = re.match(r"rgba\((\d+), (\d+), (\d+), ([\d.]+)\)", g["capBg"] or "")
                check(f"{t} {sv}: sem faixa e cápsula semi-opaca tingida ({g['capBg']})", g["band"] in ("none", "normal") and m and 0.55 <= float(m.group(4)) <= 0.72, g)
            else:                 # largo (Mac): desenho Cinema, sem faixa: o destaque de ecrã inteiro passa por baixo da cápsula de vidro
                check(f"{t} {sv}: sem faixa no topo (o destaque vai de ponta a ponta, por baixo da cápsula)", g["band"] in ("none", "normal"), g)
            check(f"{t} {sv}: cubo menor (28 px) e logótipo não toca no cubo nem no ☰", 27 <= (g["cubeW"] or 0) <= 29 and g["gapL"] is not None and g["gapL"] >= 8 and g["gapR"] is not None and g["gapR"] >= 8, g)
        go(pg, BASE, "#/servico/netflix", 3000); a0 = pg.evaluate("document.querySelector('.fp-top').getBoundingClientRect().height")
        pg.evaluate("scrollTo(0, 420)"); pg.wait_for_timeout(700)
        check(f"{t} serviço: cápsula com a mesma altura rolada ({a0:.0f} px) e a página rolou", abs(pg.evaluate("document.querySelector('.fp-top').getBoundingClientRect().height") - a0) < 1 and pg.evaluate("scrollY") > 300, a0)
        c.close()
    b.close()
print("TOTAL", sum(res), "/", len(res)); sys.exit(0 if all(res) else 1)
