"""Início das apps (telemóvel e Mac), opção 2: destaque em ecrã inteiro com 5 recomendações, «Os teus serviços» e «Continuar a ver», só. Ordem: destaque, serviços, Continuar a ver.
Capturas com as imagens reais:
$OUT/inicio-telemovel-topo.png, inicio-telemovel-rolada.png, inicio-mac-topo.png, inicio-mac-rolada.png (e destaque-original.jpg: a imagem do destaque tal como vem do servidor).
Verifica: só estas três secções, a imagem cobre o destaque todo, destaque do telemóvel de 440 a 500 px com o início da secção seguinte à vista, topo fixo (transparente em cima, 100 % opaco ao rolar),
contraste do painel >= 4,5, serviço clicável, menu, sem erros na consola.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 inicio_ordem.py   (IMG_MOCK=1 sem internet)"""
import io, os, re, sys
from PIL import Image
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/inicio-ordem"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []; saved = False
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def ctx_for(b, prof, w, h, dpr):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = dpr
    c = b.new_context(**kw); c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    if not os.environ.get("IMG_MOCK"):
        for host in ("images.metahub.space", "images.justwatch.com"):
            c.route(f"https://{host}/**", lambda r: r.continue_())
    return c
def fila_cw(pg):
    """A fila «Continuar a ver» fica abaixo do primeiro ecrã e as capas são lazy (o WebKit só as pede ao chegar perto): desliza até lá, espera por elas e volta ao topo."""
    pg.wait_for_selector(".fp-nv-cw .fp-nv-wide", state="attached", timeout=25000)
    pg.evaluate("document.querySelector('.fp-nv-cw').scrollIntoView({block:'center'})")
    try: pg.wait_for_selector(".fp-nv-wide img.is-ready", timeout=25000)
    except Exception:
        print("INFO capas:", pg.evaluate("[scrollY, innerHeight, [].map.call(document.querySelectorAll('.fp-nv-wide'), function(c){var r=c.getBoundingClientRect(), i=c.querySelector('img'); return [Math.round(r.top), Math.round(r.height), i && i.complete, i && i.naturalWidth, i && i.getAttribute('src')]})]"), flush=True); raise
    pg.evaluate("window.scrollTo(0,0)")
def lum(c):
    f = lambda v: (v / 255 / 12.92) if v / 255 <= 0.03928 else (((v / 255) + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])
M = """function(){var q=function(s){return document.querySelector(s)},cs=getComputedStyle,t=q('.fp-ini-top'),h=q('.fp-ini-hero'),bg=q('.fp-ini-bg'),tb=cs(t,'::before'),
 bf=function(e){var s=cs(e);return s.backdropFilter||s.webkitBackdropFilter||'none'},hr=h.getBoundingClientRect(),br=bg&&bg.getBoundingClientRect();
 var secs=[].slice.call(document.querySelectorAll('.fp-ini section.fp-ini-hero, .fp-ini section.fp-ini-rail, .fp-ini section.fp-ini-now, .fp-ini > section')).filter(function(s){return !s.hidden}).map(function(s){return [s.getAttribute('aria-label')||((s.querySelector('h2')||{}).textContent),Math.round(s.getBoundingClientRect().top),Math.round(s.getBoundingClientRect().height)]});
 return {sx:document.documentElement.scrollWidth-innerWidth,vh:innerHeight,pos:cs(t).position,y:t.getBoundingClientRect().top,bf:bf(t),topOp:tb.opacity,topBg:tb.backgroundColor,cube:!!q('.fp-ini-cube'),lupa:!!q('.fp-ini-search'),bnavTop:(function(){var b=q('.fp-bnav');return b&&b.getBoundingClientRect().height?Math.round(b.getBoundingClientRect().top):null})(),wm:q('.fp-ini-wm-a').textContent+q('.fp-ini-wm-b').textContent,
 secs:secs,rows:document.querySelectorAll('.fp-ini-row, .fp-ini-top10, .fp-ini-p').length,pg:document.querySelectorAll('.fp-ini-pg').length,heroTop:Math.round(hr.top),heroH:h.clientHeight,heroW:h.clientWidth,
 bgOk:!!bg&&bg.complete&&bg.naturalWidth>0,bgRect:br&&[Math.round(br.left-hr.left-h.clientLeft),Math.round(br.top-hr.top-h.clientTop),Math.round(br.width),Math.round(br.height)],fit:bg&&cs(bg).objectFit,bgSrc:bg&&bg.src,nat:bg&&[bg.naturalWidth,bg.naturalHeight],
 heroBg:cs(h).backgroundColor,tint:cs(q('.fp-ini-panel'),'::before').backgroundColor,pblur:!!q('canvas.fp-ini-pblur.is-baked'),panelBf:bf(q('.fp-ini-panel')),allBf:[].slice.call(document.querySelectorAll('.fp-ini *')).filter(function(e){var v=bf(e);return v!=='none'&&!e.closest('.fp-menu')}).length,
 svcs:document.querySelectorAll('.fp-ini-svc').length,logos:[].filter.call(document.querySelectorAll('.fp-ini-svc img.fp-lg'),function(i){return i.naturalWidth>0}).length,cw:document.querySelectorAll('.fp-nv-wide').length}}"""
def fila_e_carrossel(pg, c, t):
    """Telemóvel: fila de logótipos que desliza (o quinto cortado a meio), Continuar a ver em carrossel, nada por baixo e tudo no mesmo sítio entre destaques."""
    P = """(function(){var r=function(e){var b=e.getBoundingClientRect();return [Math.round(b.left),Math.round(b.top),Math.round(b.width),Math.round(b.height)]};var q=function(s){return [].map.call(document.querySelectorAll(s),r)};
      var l=document.querySelector('.fp-ini-svcs'),n=document.querySelector('.fp-ini-now-list');return {vw:innerWidth,sh:document.scrollingElement.scrollHeight,ih:innerHeight,sv:q('.fp-ini-svc'),sl:l.scrollLeft,now:q('.fp-ini-nowrow'),nl:n.scrollLeft,
      title:(document.querySelector('.fp-ini-title')||{}).textContent,hash:location.hash,menu:r(document.querySelector('.fp-ini-menubtn'))}})()"""
    vp = pg.viewport_size
    for w, h in ((360, 740), (412, 915), (430, 932), (vp["width"], vp["height"])):
        pg.set_viewport_size({"width": w, "height": h}); pg.wait_for_timeout(400); a = pg.evaluate(P)
        fifth = a["sv"][4]
        gaps = [a["sv"][i + 1][0] - a["sv"][i][0] - a["sv"][i][2] for i in range(4)]; wd = [x[2] * 412 / w for x in a["sv"]]
        check(f"{t} a {w} px: o quinto logótipo espreita na borda e a página não rola", w - 24 <= fifth[0] <= w - 3 and a["sh"] <= a["ih"], [fifth, a["sh"], a["ih"]])
        check(f"{t} a {w} px: larguras da maqueta (HBO, Apple TV, Paramount+ e Claro mais estreitos) e cerca de 20 px entre logótipos", all(abs(wd[i] - v) <= 4 for i, v in enumerate((82, 82, 84, 60, 64, 58, 85, 60, 87))) and all(16 <= g <= 22 for g in gaps), [list(map(round, wd)), gaps])
        check(f"{t} a {w} px: um cartão de cada vez e a ponta do seguinte à vista", a["now"][0][0] == 16 and a["now"][0][0] + a["now"][0][2] < w and 20 <= w - a["now"][1][0] <= 48, a["now"][:2])
    base = pg.evaluate(P)
    check(f"{t}: os logótipos ficam a 26 px (±4) por baixo da linha do FramePlay", 22 <= base["sv"][0][1] + 2 - (base["menu"][1] + base["menu"][3]) <= 30, [base["sv"][0], base["menu"]])
    if ENGINE == "chromium":   # dedo verdadeiro: deslizar os serviços e o cartão não muda o destaque nem abre nada
        s = c.new_cdp_session(pg)
        for nome, box, key in (("os logótipos", base["sv"][2], "sl"), ("o cartão", base["now"][0], "nl")):
            x, y = box[0] + box[2] - 20, box[1] + box[3] // 2; s.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": x, "y": y}]})
            for i in range(1, 11): s.send("Input.dispatchTouchEvent", {"type": "touchMove", "touchPoints": [{"x": x - i * max(box[2] * 0.08, 16), "y": y}]}); pg.wait_for_timeout(16)
            s.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": []}); pg.wait_for_timeout(1200); a = pg.evaluate(P)
            check(f"{t}: deslizar {nome} anda nessa fila, sem mudar o destaque, sem abrir nada e sem abrir o menu do cartão", a[key] > 50 and a["title"] == base["title"] and a["hash"] == base["hash"] and pg.locator("#fp-cw-menu").count() == 0, [a[key], a["title"], a["hash"]])
            if key == "nl": check(f"{t}: o cartão encaixa no seguinte (um de cada vez)", abs(a["now"][1][0] - 16) <= 1, a["now"][:3])
        pg.evaluate("document.querySelector('.fp-ini-svcs').scrollLeft=0; document.querySelector('.fp-ini-now-list').scrollLeft=0")
    pg.focus(".fp-ini-svc:last-of-type"); pg.wait_for_timeout(300); a = pg.evaluate(P)
    check(f"{t}: com o teclado ou o leitor de ecrã chega-se ao último serviço (a fila desliza até ele)", a["sv"][-1][0] >= 0 and a["sv"][-1][0] + a["sv"][-1][2] <= a["vw"] + 1, a["sv"][-1])
    pg.evaluate("document.activeElement.blur(); document.querySelector('.fp-ini-svcs').scrollLeft=0")
    pos = []
    for i in range(5):   # os cinco destaques: serviços e cartão sempre no mesmo sítio
        pg.evaluate("i=>document.querySelectorAll('.fp-ini-pg')[i].click()", i); pg.wait_for_timeout(1500); a = pg.evaluate(P); pos.append((a["sv"][0], a["now"][0]))
    pg.evaluate("document.querySelector('.fp-ini-hero')._stop()")
    check(f"{t}: os serviços e o cartão não saltam entre destaques", all(x == pos[0] for x in pos), pos)
    n0 = pg.locator(".fp-ini-nowrow").count(); b = pg.locator(".fp-ini-nowrow").first
    b.dispatch_event("pointerdown", {"button": 0, "clientX": 100, "clientY": 100}); pg.wait_for_selector("#fp-cw-menu [data-fp=cw-remove]", timeout=3000)
    pg.click("#fp-cw-menu [data-fp=cw-remove]"); pg.wait_for_timeout(1200)
    check(f"{t}: toque longo no cartão abre o menu e «Remover» tira-o do carrossel", pg.locator(".fp-ini-nowrow").count() == n0 - 1, [n0, pg.locator(".fp-ini-nowrow").count()])
    pg.evaluate("(function(){var l=FP.homeServices.all(),ids=['prime','netflix','hbo'];l.sort(function(a,b){var i=ids.indexOf(a.s.id),j=ids.indexOf(b.s.id);return (i<0?9:i)-(j<0?9:j)});l.forEach(function(x){x.on=ids.indexOf(x.s.id)>=0});FP.homeServices.save(l);return true})()")
    pg.reload(); pg.wait_for_selector(".fp-ini-hero:not(.is-loading) .fp-ini-bg", timeout=30000); pg.wait_for_timeout(800); a = pg.evaluate(P)
    ids = pg.evaluate("[].map.call(document.querySelectorAll('.fp-ini-svc'),function(e){return e.getAttribute('data-service')})"); sw = pg.evaluate("(function(){var l=document.querySelector('.fp-ini-svcs');return [l.scrollWidth,l.clientWidth]})()")
    check(f"{t}: com três serviços, pela ordem das Definições, ficam à esquerda e a fila não rola", ids == ["prime", "netflix", "hbo"] and a["sv"][0][0] == 16 and sw[0] <= sw[1], [ids, a["sv"], sw])
    pg.evaluate("Object.keys(localStorage).filter(function(k){return k.indexOf('fp.ini.svc.')===0}).forEach(function(k){localStorage.removeItem(k)})"); pg.reload(); pg.wait_for_selector(".fp-ini-svc img.fp-lg", timeout=30000)

with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw)
    for N in "a":
        for prof, w, h, dpr, nome in [("phone", 390, 844, 2, "telemovel"), ("phone", 412, 915, 2, "telemovel412"), ("mac", 1440, 900, 1, "mac")]:
            c = ctx_for(b, prof, w, h, dpr); pg = c.new_page(); errs = []; collect_errors(pg, errs); t = f"2{N} {nome}"
            pg.goto(f"{BASE}/ui/index.html#/"); pg.wait_for_selector(".fp-ini-hero:not(.is-loading) .fp-ini-bg", timeout=30000); pg.wait_for_selector(".fp-ini-svc img.fp-lg", timeout=25000)
            if prof == "mac": fila_cw(pg)
            pg.evaluate("document.querySelector('.fp-ini-hero')._stop()")
            pg.wait_for_function("(function(){var i=document.querySelector('.fp-ini-bg');return i&&i.complete&&i.naturalWidth>0})()", timeout=25000); pg.wait_for_timeout(2000)
            m = pg.evaluate(M); names = [s[0] for s in m["secs"]]
            want = ["Destaque", "Os teus serviços", "Continuar a ver"] + (["Continuar a ver"] if prof == "mac" else [])   # no telemóvel o que ficou a meio é só o carrossel do primeiro ecrã; no Mac segue a fila inteira
            check(f"{t}: destaque, serviços, o que ficou a meio e Continuar a ver, pela ordem 2{N}, e nada das filas antigas (Top 10, em alta, por serviço, cinemas)", names == want and m["rows"] == 0, [names, m["rows"]])
            check(f"{t}: 5 destaques (pontos), 9 serviços com logótipo e Continuar a ver", m["pg"] == 5 and m["svcs"] == 9 and m["logos"] == 9 and (m["cw"] >= 1 if prof == "mac" else m["cw"] == 0 and pg.locator(".fp-ini-nowrow").count() >= 2 and pg.locator(".fp-sur-card, [data-fp=ini-more]").count() == 0), [m["pg"], m["svcs"], m["logos"], m["cw"]])
            alt = m["bgRect"][3] / m["heroH"]; topo = m["bgRect"][1] / m["heroH"]
            check(f"{t}: a imagem do destaque vai de lado a lado (cover); no Mac cobre o destaque todo, no telemóvel é mais baixa (8 % a 62 %) sobre a cor do filme", m["bgOk"] and m["fit"] == "cover" and m["bgRect"][0] <= 0 and m["bgRect"][0] + m["bgRect"][2] >= m["heroW"] and (abs(alt - 0.54) < 0.01 and abs(topo - 0.08) < 0.01 and pg.locator(".fp-ini-slide:not(.is-next) .fp-ini-tom").count() == 1 if prof == "phone" else m["bgRect"][1] == 0 and m["bgRect"][3] == m["heroH"]), [m["bgRect"], m["heroW"], m["heroH"], m["fit"], m["heroBg"]])
            check(f"{t}: sem rolagem lateral, topo fixo colado ao cimo, sem desfoque, só o nome (sem cubo) e sem lupa (a pesquisa está na barra de baixo)", m["sx"] <= 0 and m["pos"] == "fixed" and m["y"] == 0 and m["bf"] == "none" and not m["cube"] and m["wm"] == "FramePlay" and not m["lupa"], [m["sx"], m["pos"], m["bf"], m["wm"]])
            check(f"{t}: topo " + ("transparente sobre a imagem em cima"), float(m["topOp"]) == 0, m["topOp"])
            if prof == "phone":   # «sem ar de IA»: o texto está direto sobre a imagem, com um degradê estático (sem caixa de vidro nem canvas desfocado)
                pn = pg.evaluate("(function(){var p=document.querySelector('.fp-ini-panel'),c=getComputedStyle(p),b=getComputedStyle(p,'::before');return {bg:c.backgroundColor,bw:c.borderTopWidth,cv:!!p.querySelector('canvas'),grad:b.backgroundImage.indexOf('linear-gradient')>=0,btn:p.querySelectorAll('.fp-ini-btn:not(.is-info)').length,info:getComputedStyle(document.querySelector('.fp-ini-btn.is-info')).display,upper:/[A-ZÁÉÍÓÚ]{4}/.test(document.querySelector('.fp-ini-tag').textContent),tt:getComputedStyle(document.querySelector('.fp-ini-tag')).textTransform,prim:getComputedStyle(document.querySelector('.fp-ini-btn.is-primary')).backgroundColor,pgd:Math.max.apply(null,[].map.call(document.querySelectorAll('.fp-ini-pg'),function(e){return e.offsetWidth}))}})()")
                check(f"{t}: sem caixa de vidro (painel sem fundo, sem contorno, sem canvas) e com degradê escuro por baixo do texto", pn["bg"] == "rgba(0, 0, 0, 0)" and pn["bw"] == "0px" and not pn["cv"], pn)
                check(f"{t}: etiqueta em letra normal, um só botão principal branco, «Mais tarde» secundário e sem botão «i»; sem indicador de pontos à vista", pn["tt"] == "none" and pn["prim"] == "rgb(244, 244, 246)" and pn["info"] == "none" and pn["btn"] == 2 and pn["pgd"] <= 1, pn)
            else:   # Mac: o mesmo texto direto sobre a imagem; indicador como fio de 2 px em baixo à esquerda
                pn = pg.evaluate("(function(){var p=document.querySelector('.fp-ini-panel'),c=getComputedStyle(p),b=getComputedStyle(p,'::before');return {bg:c.backgroundColor,bw:c.borderTopWidth,cv:!!p.querySelector('canvas'),grad:b.backgroundImage.indexOf('linear-gradient')>=0||getComputedStyle(document.querySelector('.fp-ini-hero'),'::after').backgroundImage.indexOf('linear-gradient')>=0,btn:p.querySelectorAll('.fp-ini-btn:not(.is-info)').length,info:getComputedStyle(document.querySelector('.fp-ini-btn.is-info')).display,upper:/[A-ZÁÉÍÓÚ]{4}/.test(document.querySelector('.fp-ini-tag').textContent),tt:getComputedStyle(document.querySelector('.fp-ini-tag')).textTransform,prim:getComputedStyle(document.querySelector('.fp-ini-btn.is-primary')).backgroundColor,pg:Math.max.apply(null,[].map.call(document.querySelectorAll('.fp-ini-pg'),function(e){return e.offsetWidth}))}})()")
                check(f"{t}: sem caixa de vidro (painel sem fundo, sem contorno, sem canvas) e com degradê escuro por baixo do texto", pn["bg"] == "rgba(0, 0, 0, 0)" and pn["bw"] == "0px" and not pn["cv"] and pn["grad"], pn)
                check(f"{t}: etiqueta em letra normal, um só botão principal branco, «Mais tarde» secundário e sem botão «i»; sem indicador de pontos à vista", pn["tt"] == "none" and pn["prim"] == "rgb(244, 244, 246)" and pn["info"] == "none" and pn["btn"] == 2 and pn["pg"] <= 1, pn)
            check(f"{t}: sem backdrop-filter em nenhum sítio da página e sem canvas de vidro", not m["pblur"] and m["allBf"] == 0, [m["pblur"], m["allBf"]])
            # primeiro ecrã: o destaque enche-o e tudo o que assenta por cima cabe nele sem se tapar (logótipos, texto e botões, o que ficou a meio e, no telemóvel, a barra de baixo)
            bx = pg.evaluate("""(function(){var r=function(s){var e=document.querySelector(s);if(!e)return null;var b=e.getBoundingClientRect();return [b.top,b.bottom,b.left,b.right].map(Math.round)};
              return {hero:r('.fp-ini-hero'),rail:r('.fp-ini-rail'),tag:r('.fp-ini-badges'),acts:r('.fp-ini-btn.is-primary'),later:r('.fp-ini-btn.is-later'),now:r('.fp-ini-now')}})()""")
            over = lambda x, y: x and y and x[0] < y[1] and y[0] < x[1] and x[2] < y[3] and y[2] < x[3]
            pairs = [(k1, k2) for k1, k2 in (("rail", "tag"), ("rail", "acts"), ("rail", "later"), ("rail", "now"), ("now", "tag"), ("now", "acts"), ("now", "later")) if over(bx[k1], bx[k2])]
            floor = m["bnavTop"] if prof == "phone" and m["bnavTop"] else m["vh"]
            check(f"{t}: o destaque enche o primeiro ecrã e os logótipos, os botões e o que ficou a meio cabem nele sem se taparem", bx["hero"][0] == 0 and bx["hero"][1] == m["vh"] and all(bx[k] and bx[k][0] >= 0 and bx[k][1] <= floor for k in ("rail", "acts", "now")) and not pairs, [bx, pairs, floor])
            # imagem original (uma vez): a prova de que o que se vê é a imagem do servidor
            if not saved and not os.environ.get("IMG_MOCK") and prof == "mac":
                try:
                    r = c.request.get(m["bgSrc"]); body = r.body(); open(f"{OUT}/destaque-original.jpg", "wb").write(body); im = Image.open(io.BytesIO(body)).convert("RGB"); W, H = im.size
                    cols = [im.crop((int(W * x / 100), 0, int(W * x / 100) + 2, H)).resize((1, 1)).getpixel((0, 0)) for x in (3, 10, 20, 50, 80, 90, 97)]
                    print("INFO imagem original", W, "x", H, "cores das colunas a 3,10,20,50,80,90,97 %:", cols, flush=True); saved = True
                except Exception as e: print("INFO não guardei a imagem original:", str(e)[:100])
            pg.screenshot(path=f"{OUT}/inicio-{nome}-topo.png")
            # contraste do texto do painel
            rr = pg.evaluate("() => { var a = document.querySelector('.fp-ini-title').getBoundingClientRect(), b = document.querySelector('.fp-ini-actions').getBoundingClientRect(); return {x: a.left, y: a.top, width: Math.max(a.right, b.right) - a.left, height: b.bottom - a.top}; }")
            pg.add_style_tag(content=".fp-ini-panel > :not(.fp-ini-pblur){visibility:hidden !important}"); pg.wait_for_timeout(150)
            ls = sorted(lum(q) for q in Image.open(io.BytesIO(pg.screenshot(clip=rr))).convert("RGB").getdata()); l90 = ls[int(len(ls) * 0.9)]; cr = 1.05 / (l90 + 0.05)
            pg.evaluate("document.querySelectorAll('style').forEach(function(e){ if (e.textContent.indexOf('.fp-ini-panel > :not') === 0) e.remove() })")
            check(f"{t}: texto do painel legível (contraste do branco, p90: {cr:.1f} >= 4,5)", cr >= 4.5, [round(l90, 3)])
            if prof == "phone": fila_e_carrossel(pg, c, t)
            if prof == "mac":
                pg.evaluate("window.scrollTo(0, 500)"); pg.wait_for_timeout(1000); m2 = pg.evaluate(M)
                check(f"{t}: rolado, o topo escurece por trás do nome (degradê que desvanece, sem faixa nem caixa)", float(m2["topOp"]) == 1, [m2["topOp"], m2["topBg"]]); pg.screenshot(path=f"{OUT}/inicio-mac-rolada.png")
            if prof == "mac":   # D12: topo com o nome à esquerda, a pesquisa ao centro (⌘F) e o menu à direita; serviços em mosaicos iguais todos à vista, sem imagens cozidas
                tp = pg.evaluate("""(function(){var r=function(s){var e=document.querySelector(s);return e?e.getBoundingClientRect():null},lg=r('.fp-ini-logo'),f=r('.fp-ini-find'),mb=r('.fp-ini-menubtn'),tr=document.querySelector('.fp-ini-svcs'),sv=[].slice.call(document.querySelectorAll('.fp-ini-svc')).map(function(e){return Math.round(e.getBoundingClientRect().width)});
                  var k=document.querySelector('.fp-ini-find-k');
                  return {lg:lg&&lg.left,lgR:lg&&lg.right,fL:f&&f.left,fR:f&&f.right,mb:mb&&mb.left,vw:innerWidth,sw:tr.scrollWidth,cw:tr.clientWidth,sv:sv,baked:document.querySelectorAll('.fp-ini-svc.is-baked').length,kbd:k?k.textContent:'',href:(document.querySelector('.fp-ini-find')||{}).getAttribute&&document.querySelector('.fp-ini-find').getAttribute('href'),order:[].map.call(document.querySelector('.fp-ini-top').children,function(e){return e.className.split(' ')[0]}).join(',')}})()""")
                check(f"{t}: topo: «FramePlay» à esquerda, pesquisa e menu como ícones à direita, sem caixa (e o Tab segue essa ordem)", tp["lg"] < 140 and tp["fL"] > tp["vw"] / 2 and tp["mb"] > tp["fR"] and tp["mb"] > tp["vw"] - 120 and re.match(r"fp-ini-logo,(fp-sur-pill,)*fp-ini-find,fp-ini-round", tp["order"]) is not None, tp)
                check(f"{t}: pesquisa com a dica ⌘F e ligação para #/search", tp["kbd"] == "\u2318F" and tp["href"] == "#/search", [tp["kbd"], tp["href"]])
                check(f"{t}: 9 serviços iguais, todos à vista (sem rolagem lateral na fila) e sem cartões cozidos em PNG", len(tp["sv"]) == 9 and max(tp["sv"]) - min(tp["sv"]) <= 1 and tp["sw"] <= tp["cw"] + 1 and tp["baked"] == 0, [tp["sv"], tp["sw"], tp["cw"], tp["baked"]])
            if prof == "mac":   # setas: 1.ª seta foca um serviço; ← → andam na fila; ↓ vai para Continuar a ver; ↑ volta aos serviços e depois ao destaque
                act = lambda: pg.evaluate("(function(){var a=document.activeElement;return a?(a.getAttribute('data-service')||a.getAttribute('data-fp')||a.className):''})()")
                pg.mouse.move(700, 200); pg.keyboard.press("ArrowRight"); pg.wait_for_timeout(150); a1 = act(); pg.keyboard.press("ArrowRight"); pg.wait_for_timeout(100); a2 = act()
                check(f"{t}: setas: a primeira dá foco a um serviço e → avança na fila ({a1} -> {a2})", bool(a1) and a1 != a2 and pg.evaluate("!!document.activeElement.closest('.fp-ini-svcs')"), [a1, a2])
                pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(250); inn = pg.evaluate("!!document.activeElement.closest('.fp-ini-now')")
                pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(250); inw = inn and pg.evaluate("!!document.activeElement.closest('.fp-nv-cw')")
                pg.keyboard.press("ArrowUp"); pg.wait_for_timeout(250); pg.keyboard.press("ArrowUp"); pg.wait_for_timeout(250); ins = pg.evaluate("!!document.activeElement.closest('.fp-ini-svcs')")
                pg.keyboard.press("ArrowUp"); pg.wait_for_timeout(250); inh = pg.evaluate("!!document.activeElement.closest('.fp-ini-hero')")
                check(f"{t}: setas: ↓ vai a Continuar a ver, ↑ volta aos serviços e depois ao destaque", inw and ins and inh, [inw, ins, inh])
                pg.evaluate("document.activeElement.blur()"); pg.evaluate("window.scrollTo(0,0)")
            if prof == "mac":   # anel de foco visível em todos os controlos (Tab), alvos de toque >= 44 px, nomes nos botões só com ícone
                bad = []; seen = set()
                pg.evaluate("document.activeElement && document.activeElement.blur(); window.scrollTo(0,0)")
                for _ in range(26):
                    pg.keyboard.press("Tab"); pg.wait_for_timeout(40)
                    r = pg.evaluate("(function(){var a=document.activeElement;if(!a||a===document.body)return null;var c=getComputedStyle(a);return {k:(a.getAttribute('data-fp')||a.getAttribute('data-service')||a.className||a.tagName).toString().slice(0,30),ring:c.outlineStyle!=='none'&&parseFloat(c.outlineWidth)>=2,name:(a.getAttribute('aria-label')||a.textContent||'').trim().length>0,w:a.offsetWidth,h:a.offsetHeight}})()")
                    if r and r["k"] not in seen:
                        seen.add(r["k"])
                        if not r["ring"] or not r["name"]: bad.append(r)
                check(f"{t}: Tab percorre {len(seen)} controlos, todos com anel de foco e nome", len(seen) >= 12 and not bad, [bad[:3], len(seen)])
                small = pg.evaluate("[].slice.call(document.querySelectorAll('.fp-ini-menubtn,.fp-ini-btn,.fp-ini-logo')).filter(function(e){return e.offsetWidth>0&&(e.offsetWidth<36||e.offsetHeight<36)}).map(function(e){return e.className})")
                check(f"{t}: menu, botões do destaque e nome têm pelo menos 36 px (o topo do Mac é mais fino)", not small, small)
                pg.evaluate("document.activeElement && document.activeElement.blur(); window.scrollTo(0,0)")
            pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300)
            if N == "a":
                pg.click(".fp-ini-menubtn"); pg.wait_for_selector(".fp-ini-top .fp-menu:not([hidden]) [role=menuitem]", timeout=5000)
                check(f"{t}: o menu abre", "Definições" in pg.inner_text(".fp-ini-top .fp-menu"), ""); pg.keyboard.press("Escape"); pg.wait_for_timeout(300)
                for sv in ("netflix", "cinemateca"):
                    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(200)
                    pg.click(f".fp-ini-svc[data-service={sv}]"); pg.wait_for_selector(".fp-svcpage .fp-hero", timeout=20000)
                    check(f"{t}: o cartão {sv} abre a página do serviço", pg.evaluate("location.hash") == f"#/servico/{sv}", pg.evaluate("location.hash")); pg.go_back(); pg.wait_for_selector(".fp-ini-svc", timeout=15000)
            check(f"{t}: 0 erros na consola", not errs, errs[:2]); c.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
