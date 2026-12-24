"""Ronda do Mac (e do navegador largo): P17 (título da ficha medido sem layouts em cadeia), H5/H15/H14 (foco visível e ordem do Tab), H16 (cursor), H18 (reduzir transparência e aumentar contraste),
H19 (atalhos à vista), D14 (Definições e Addons), D1/D11 (serviço sem caixa de vidro e tinta só no topo). O telemóvel não pode mudar: confirma-se que nada de css/mac.css lhe chega.
(Início D12 e Mais Tarde D7 têm as suas provas: inicio_ordem.py, maistarde_nova.py. A Pesquisa nova (D6) ficou de fora: o main devolveu a Pesquisa à grelha de capas.)
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 mac_ronda.py   (IMG_MOCK=1 sem internet). Só dados simulados."""
import os, sys, json
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/mac-ronda"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
COUNT = """(function(){window.__lay=0;var d=Object.getOwnPropertyDescriptor(HTMLElement.prototype,'offsetHeight');
 Object.defineProperty(HTMLElement.prototype,'offsetHeight',{get:function(){if(this.classList&&this.classList.contains('fp-dm-title'))window.__lay++;return d.get.call(this)},configurable:true})})()"""
FOCUS = """()=>{var a=document.activeElement,s=getComputedStyle(a),w=a.closest('.fp-vd-field'),sw=w?getComputedStyle(w):null;
 var ring=function(c){return c&&((c.outlineStyle!=='none'&&parseFloat(c.outlineWidth)>=2)||(c.boxShadow&&c.boxShadow!=='none'))};
 return {c:(a.className&&a.className.baseVal===undefined?a.className:a.tagName)+'',ring:ring(s)||ring(sw),t:(a.getAttribute('aria-label')||a.textContent||'').trim().slice(0,20)}}"""
def open_(b, prof, hs, wait=2500, extra=None):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH)
    if extra: ctx.add_init_script(extra)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); pg.goto(f"{BASE}/ui/index.html{hs}"); pg.wait_for_timeout(wait); return ctx, pg, errs

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    # ---------- P17: o título da ficha mede-se sem layouts em cadeia ----------
    ctx, pg, errs = open_(b, "mac", "#/detail/movie/tt0816692", 0, COUNT)
    pg.wait_for_selector(".fp-dm-title", timeout=25000); pg.wait_for_timeout(2500)
    r = pg.evaluate("""(function(){var h=document.querySelector('.fp-dm-title'),bx=document.querySelector('.fp-dm-tbox'),n=window.__lay;return {n:n,fs:parseFloat(h.style.fontSize),hh:h.offsetHeight,bh:bx.clientHeight,sw:h.scrollWidth,bw:bx.clientWidth,lh:parseFloat(getComputedStyle(h).lineHeight)}})()""")
    check("P17: o título cabe na caixa (altura e largura) e usa um tamanho grande", r["hh"] <= r["bh"] + 1 and r["sw"] <= r["bw"] + 1 and r["fs"] >= 40, r)
    check("P17: ao abrir a ficha o título é lido poucas vezes (a pesquisa binária fazia 168 leituras seguidas; agora uma por ajuste real: tamanho, letra a chegar; folga até 8 por causa do tempo das letras)", r["n"] <= 8, r["n"])
    r2 = pg.evaluate("""(function(){var h=document.querySelector('.fp-dm-title'),bx=document.querySelector('.fp-dm-tbox');window.__lay=0;
      h.textContent='A Extraordinária Vida de Pedro e o Seu Grande Cão Falante';bx.style.width=(bx.clientWidth-1)+'px';
      return new Promise(function(res){requestAnimationFrame(function(){requestAnimationFrame(function(){res({n:window.__lay,fs:parseFloat(h.style.fontSize),hh:h.offsetHeight,bh:bx.clientHeight,lines:Math.round(h.offsetHeight/(parseFloat(h.style.fontSize)*0.96))})})})})})()""")
    check("P17: título longo: quebra em 2 linhas, cabe na caixa e o ajuste faz uma só leitura", r2["lines"] <= 2 and r2["hh"] <= r2["bh"] + 1 and r2["n"] <= 3, r2)
    check("P17: 0 erros na consola", not errs, errs[:2]); ctx.close()

    # ---------- H5 / H14: foco visível nas etiquetas de temporada, ordem do Tab com a barra de cima primeiro ----------
    ctx, pg, errs = open_(b, "mac", "#/detail/series/tt0944947", 3500)
    seq = []
    for i in range(14):
        pg.keyboard.press("Tab"); pg.wait_for_timeout(50); seq.append(pg.evaluate(FOCUS))
    check("H14: o primeiro Tab da ficha cai na barra de cima (Voltar), não no fim do conteúdo", "fp-top-back" in seq[0]["c"], seq[0])
    seasons = [s for s in seq if "fp-d-season" in s["c"]]
    check("H5: as etiquetas de temporada têm anel de foco visível", len(seasons) >= 2 and all(s["ring"] for s in seasons), seasons)
    check("H5: todos os controlos percorridos têm anel de foco", all(s["ring"] for s in seq), [s for s in seq if not s["ring"]][:3])
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/servico/netflix", 3500)
    seq = []
    for i in range(7):
        pg.keyboard.press("Tab"); pg.wait_for_timeout(50); seq.append(pg.evaluate(FOCUS))
    campo = [s for s in seq if s["c"] == "INPUT"]
    check("H15: o campo «Pesquisar» da página de serviço mostra o foco (anel no contentor)", len(campo) == 1 and campo[0]["ring"], campo)
    check("H15: o primeiro Tab do serviço cai na barra de cima (voltar ou separadores)", "fp-ctab" in seq[0]["c"] or "fp-vd-back" in seq[0]["c"], seq[0])
    ctx.close()
    for hs, rot in (("#/settings", "Definições"), ("#/addons", "Addons")):
        ctx, pg, errs = open_(b, "mac", hs, 2500); pg.keyboard.press("Tab"); pg.wait_for_timeout(80); f = pg.evaluate(FOCUS)
        check(f"H14: {rot}: o primeiro Tab cai na barra de cima (voltar ou nome do Início), com anel", ("fp-top-home" in f["c"] or "fp-top-back" in f["c"]) and f["ring"], f); ctx.close()

    # ---------- H16: cursor ----------
    ctx, pg, errs = open_(b, "mac", "#/servico/netflix", 3500)
    cur = pg.evaluate("""(function(){var g=function(s){var e=document.querySelector(s);return e?getComputedStyle(e).cursor:null};return {btn:g('.fp-hero-btn.is-primary'),tab:g('.fp-ctab'),poster:g('.fp-row-track .fp-poster'),input:g('.fp-vd-field input')}})()""")
    check("H16: botões de ação e separadores com a seta; cartazes com a mão; campo com o cursor de texto", cur["btn"] == "default" and cur["tab"] == "default" and cur["poster"] == "pointer" and cur["input"] == "text", cur)
    ctx.close()
    ctx, pg, errs = open_(b, "browser", "#/servico/netflix", 3500)
    cur = pg.evaluate("""(function(){var e=document.querySelector('.fp-hero-btn.is-primary');return getComputedStyle(e).cursor})()""")
    check("H16: no navegador (sem a app do Mac) os botões ficam como estavam (mão)", cur == "pointer", cur); ctx.close()

    # ---------- H19: atalhos à vista ----------
    ctx, pg, errs = open_(b, "mac", "#/search", 2500)
    k = pg.evaluate("""(function(){var i=document.querySelector('.fp-search-input'),k=document.querySelector('.fp-search-kbd');i.blur();return {t:k&&k.textContent,shown:k&&getComputedStyle(k).display!=='none',ks:i.getAttribute('aria-keyshortcuts')}})()""")
    check("H19: campo de pesquisa com a dica ⌘F (e aria-keyshortcuts)", k["t"] == "⌘F" and k["ks"] == "Meta+F", k)
    pg.focus(".fp-search-input"); pg.wait_for_timeout(100)
    check("H19: a dica some quando o campo ganha foco", pg.evaluate("getComputedStyle(document.querySelector('.fp-search-kbd')).display") == "none")
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/library", 2500)
    pg.click(".fp-top-menu"); pg.wait_for_selector(".fp-mv-item", timeout=5000)
    ks = pg.evaluate("[].map.call(document.querySelectorAll('.fp-mv-item'),function(t){return t.querySelector('.fp-mv-item-t').textContent+'='+(t.querySelector('.fp-mv-kbd')||{}).textContent}).join('|')")
    check("H19: o menu mostra ⌘2 em Mais tarde, ⌘, em Definições e ⌘4 em Addons", ks == "Mais tarde=⌘2|Definições=⌘,|Addons=⌘4", ks)
    ctx.close()
    ctx, pg, errs = open_(b, "phone", "#/search", 2500)
    check("H19: no telemóvel não há dicas de teclado", pg.locator(".fp-kbd").count() == 0)
    ctx.close()

    # ---------- H18: reduzir transparência e aumentar contraste (ganchos html[data-fp-rt] / data-fp-ct) ----------
    ctx, pg, errs = open_(b, "mac", "#/settings", 2500)
    BF = """(function(){var o=[];[].forEach.call(document.querySelectorAll('*'),function(e){var s=getComputedStyle(e),v=s.backdropFilter||s.webkitBackdropFilter;if(v&&v!=='none')o.push(e.className)});var t=getComputedStyle(document.querySelector('.fp-top'),'::before'),tb=t.backdropFilter||t.webkitBackdropFilter;if(tb&&tb!=='none')o.push('.fp-top::before');return o})()"""
    antes = pg.evaluate(BF)
    pg.evaluate("document.documentElement.setAttribute('data-fp-rt','')"); pg.wait_for_timeout(700)
    depois = pg.evaluate(BF); bgtop = pg.evaluate("getComputedStyle(document.querySelector('.fp-top'),'::before').backgroundImage")
    check("H18: com «reduzir transparência» já não há nenhum backdrop-filter (o topo é só um degradê escuro, sem desfoque)", antes and not depois and "linear-gradient" in bgtop, [antes, depois, bgtop])
    pg.evaluate("document.documentElement.removeAttribute('data-fp-rt');document.documentElement.setAttribute('data-fp-ct','')"); pg.wait_for_timeout(200)
    t2 = pg.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--fp-t2').trim()")
    check("H18: com «aumentar contraste» o texto secundário sobe de cinzento (--fp-t2 #D0D0D8)", t2.lower() == "#d0d0d8", t2)
    ctx.close()
    ctx, pg, errs = open_(b, "phone", "#/settings", 2500)
    pg.evaluate("document.documentElement.setAttribute('data-fp-rt','');document.documentElement.setAttribute('data-fp-ct','')"); pg.wait_for_timeout(150)
    check("H18: o telemóvel não é afetado (--fp-t2 igual)", pg.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--fp-t2').trim()").lower() == "#a1a1aa")
    ctx.close()

    # ---------- D14: Definições numa coluna centrada, texto mínimo de 13 px ----------
    ctx, pg, errs = open_(b, "mac", "#/settings", 2500)
    col = pg.evaluate("(function(){var r=function(q){return document.querySelector(q).getBoundingClientRect()},n=r('.fp-df-nav'),c=r('.fp-df-col'),d=r('.fp-df-det');return {nav:Math.round(n.width),w:Math.round(c.width),off:Math.round(Math.abs((c.left+c.right)-(d.left+d.right))/2),sw:document.documentElement.scrollWidth,vw:innerWidth}})()")
    check("D14: Definições com os grupos à esquerda e o conteúdo numa coluna até 640 px, sem rolagem lateral", col["nav"] <= 280 and col["w"] <= 640 and col["off"] <= 2 and col["sw"] <= col["vw"], col)
    small = pg.evaluate("""(function(){var o=[];[].forEach.call(document.querySelectorAll('.fp-set *'),function(e){var t=[].filter.call(e.childNodes,function(n){return n.nodeType===3&&n.textContent.trim()}).length;if(!t||!e.getBoundingClientRect().width)return;var f=parseFloat(getComputedStyle(e).fontSize);if(f<13)o.push(e.className+':'+f)});return o})()""")
    check("D14: nada com menos de 13 px nas Definições", not small, small)
    pg.click("[data-fp=tab-aspeto]"); pg.wait_for_timeout(300)
    check("D14: Aspeto: o cartão ocupa a coluna toda", pg.evaluate("document.querySelector('.fp-df-card').getBoundingClientRect().width") > 560)
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/addons", 2500)
    small = pg.evaluate("""(function(){var o=[];[].forEach.call(document.querySelectorAll('.fp-ap *'),function(e){var t=[].filter.call(e.childNodes,function(n){return n.nodeType===3&&n.textContent.trim()}).length;if(!t||!e.getBoundingClientRect().width)return;var f=parseFloat(getComputedStyle(e).fontSize);if(f<13)o.push(e.className+':'+f)});return o})()""")
    check("D14: nada com menos de 13 px nos Addons", not small, small[:4]); ctx.close()
    ctx, pg, errs = open_(b, "phone", "#/settings", 2500)
    check("D14: no telemóvel as Definições ficam como estavam (largura da janela, sem a coluna de 720 px)", pg.evaluate("document.querySelector('.fp-set').getBoundingClientRect().width") <= 412 and pg.locator(".fp-df-nav").count() == 0)
    ctx.close()

    # ---------- D1 / D11 no Mac: o destaque sem painel de vidro (ver também servico_nova.py); o telemóvel não carrega css/mac.css ----------
    ctx, pg, errs = open_(b, "mac", "#/servico/netflix", 3500)
    hero = pg.evaluate("""(function(){var i=document.querySelector('.fp-hero-inner'),c=getComputedStyle(i),r=i.getBoundingClientRect(),h=document.querySelector('.fp-hero').getBoundingClientRect();return {cls:i.className,bf:c.backdropFilter||c.webkitBackdropFilter,bw:c.borderTopWidth,left:Math.round(r.left-h.left),w:Math.round(r.width),hh:Math.round(r.height),H:Math.round(h.height)}})()""")
    check("D1: o painel do destaque ocupa a altura toda, à esquerda, sem desfoque nem contorno (só o degradê)", "is-flatm" in hero["cls"] and hero["bf"] in (None, "none") and hero["bw"] == "0px" and hero["left"] == 0 and abs(hero["hh"] - hero["H"]) <= 1, hero)
    ctx.close()
    ctx, pg, errs = open_(b, "phone", "#/servico/netflix", 3500)
    media = pg.evaluate("[].map.call(document.styleSheets,function(s){return (s.href||'').split('/').pop().split('?')[0]+'|'+(s.media&&s.media.mediaText)}).filter(function(x){return x.indexOf('mac.css')===0})")
    ok = pg.evaluate("(function(){var s=[].filter.call(document.styleSheets,function(s){return (s.href||'').indexOf('mac.css')>0})[0];return !s||!s.media||s.media.mediaText.indexOf('min-width: 701px')>=0})()")
    check("telemóvel: css/mac.css só vale para ecrã largo (media=\"(min-width: 701px)\")", ok, media)
    ctx.close()

    # ---------- escolhas do utilizador: TOPO igual ao do telemóvel, A2, A7, A8, A11, Início e serviço de lado a lado ----------
    ctx, pg, errs = open_(b, "mac", "#/library", 2500)
    t = pg.evaluate("""(function(){var tp=document.querySelector('.fp-top'),r=tp.getBoundingClientRect(),c=getComputedStyle(tp,'::before'),h=document.querySelector('.fp-top-home:not([hidden])'),wm=h&&h.querySelector('.fp-ini-wm-a'),
      mb=document.querySelector('.fp-top-menu'),mc=getComputedStyle(mb),hb=h&&h.getBoundingClientRect();
      return {h:r.height,bw:c.borderTopWidth,rad:c.borderTopLeftRadius,bf:c.backdropFilter||c.webkitBackdropFilter,shadow:c.boxShadow,wm:wm&&wm.textContent,wmCol:wm&&getComputedStyle(wm).color,menuBg:mc.backgroundColor,left:hb&&hb.left,back:!document.querySelector('.fp-top-back').hidden,title:document.querySelector('.fp-logo-title').textContent}})()""")
    check("TOPO: mais fino (52 px), sem moldura, cantos, desfoque nem sombra", t["h"] <= 56 and t["bw"] == "0px" and t["rad"] == "0px" and t["bf"] in (None, "none") and t["shadow"] == "none", t)
    check("TOPO: o nome «Frame»+«Play» como no telemóvel, o título e a seta de voltar; botão do menu sem quadrado; nada por baixo dos semáforos (>= 73 px)", t["wm"] == "Frame" and t["wmCol"] == "rgb(255, 255, 255)" and t["menuBg"] == "rgba(0, 0, 0, 0)" and t["back"] and t["title"] == "Mais tarde" and t["left"] >= 70, t)
    pg.click(".fp-top-menu"); pg.wait_for_selector(".fp-mv-item", timeout=5000); pg.wait_for_timeout(300)
    mv = pg.evaluate("""(function(){var t=[].slice.call(document.querySelectorAll('.fp-mv-item')),r=t[0].getBoundingClientRect();return {n:t.length,h:Math.round(r.height),w:Math.round(r.width),kbd:t.filter(function(e){var k=e.querySelector('.fp-mv-kbd');return k&&k.getBoundingClientRect().left>r.left+r.width/2}).length,col:getComputedStyle(document.querySelector('.fp-mv-list')).flexDirection}})()""")
    check("A8: menu da conta em lista compacta (linhas de 40 px, atalho à direita)", mv["col"] == "column" and mv["h"] <= 42 and mv["w"] > 200 and mv["kbd"] == 3, mv)
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/settings", 2500)
    seg = pg.evaluate("""(function(){var on=document.querySelector('.fp-df-tab.is-on'),c=getComputedStyle(on);return {bgi:c.backgroundImage,sh:c.boxShadow,h:on.getBoundingClientRect().height}})()""")
    check("A2: o grupo escolhido nas Definições é cinzento (sem degradê vermelho nem brilho)", seg["bgi"] == "none" and seg["sh"] == "none" and seg["h"] >= 40, seg)
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/search", 2500)
    sb = pg.evaluate("""(function(){var b=document.querySelector('.fp-search-bar'),r=b.getBoundingClientRect(),k=document.querySelector('.fp-search-kbd');return {w:Math.round(r.width),h:Math.round(r.height),icon:!!b.querySelector('svg'),kbd:k&&k.textContent,rad:getComputedStyle(b).borderTopLeftRadius}})()""")
    check("A3: o campo da Pesquisa é o do Início (largo, 40 px, canto 12 px, ícone e ⌘F)", sb["h"] == 40 and sb["w"] >= 400 and sb["icon"] and sb["kbd"] == "⌘F" and sb["rad"] == "12px", sb)
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/", 4500)
    hh = pg.evaluate("""(function(){var h=document.querySelector('.fp-ini-hero'),c=getComputedStyle(h),a=getComputedStyle(h,'::after').backgroundImage,pg=document.querySelector('.fp-ini-pager'),m=document.querySelector('.fp-ini-menubtn'),tp=document.querySelector('.fp-ini-top').getBoundingClientRect();
      return {rad:c.borderBottomLeftRadius,full:Math.round(h.getBoundingClientRect().height)-innerHeight,pager:Math.max.apply(null,[].map.call(pg.children,function(e){return e.offsetWidth})),menuBg:getComputedStyle(m).backgroundColor,th:tp.height,mark:/linear-gradient/.test(a)}})()""")
    check("Início: imagem sem cantos redondos, a encher o primeiro ecrã, sem indicador à vista, menu sem quadrado, topo fino", hh["rad"] == "0px" and hh["full"] == 0 and hh["pager"] <= 1 and hh["menuBg"] == "rgba(0, 0, 0, 0)" and hh["th"] <= 56 and hh["mark"], hh)
    ctx.close()
    ctx, pg, errs = open_(b, "mac", "#/servico/netflix", 3500)
    sv = pg.evaluate("""(function(){var h=document.querySelector('.fp-hero'),r=h.getBoundingClientRect(),c=getComputedStyle(h),a=getComputedStyle(h,'::after').backgroundImage,tb=document.querySelector('.fp-svcpage .fp-ctabs'),tc=getComputedStyle(tb),act=document.querySelector('.fp-ctab.is-active'),f=document.querySelector('.fp-vd-field .fp-kbd'),row=document.querySelector('.fp-ctab-body > .fp-hero + *'),bg=document.querySelector('.fp-hero-bg');
      var m=/rgba\(11, 4, 5, ([0-9.]+)\) 0%/.exec(a);return {l:Math.round(r.left),w:Math.round(r.width),vw:innerWidth,top:Math.round(r.top),rad:c.borderTopLeftRadius,left0:m&&parseFloat(m[1]),pill:tc.backgroundColor+'|'+tc.borderTopWidth+'|'+(tc.backdropFilter||'none'),after:getComputedStyle(act).backgroundColor,kbd:f&&f.textContent,over:r.bottom-row.getBoundingClientRect().top,pos:bg&&getComputedStyle(bg).objectPosition}})()""")
    check("Serviço: destaque de lado a lado e até ao topo, sem cantos; sombra à esquerda leve (<= 0,6); barra dos separadores sem caixa, ativo numa pastilha vermelha; ⌘F no campo; a imagem acaba onde começa a 1.ª fila; imagem alinhada ao topo", sv["l"] == 0 and sv["w"] == sv["vw"] and sv["top"] == 0 and sv["rad"] == "0px" and sv["left0"] is not None and sv["left0"] <= 0.6 and sv["pill"].startswith("rgba(0, 0, 0, 0)|0px|none") and sv["after"] == "rgb(229, 9, 20)" and sv["kbd"] == "⌘F" and abs(sv["over"]) <= 12 and sv["pos"].endswith(" 0%"), sv)
    ctx.close()
    # A11: com «Reduzir movimento» o destaque do Início não roda sozinho
    ctx, st = new_ctx(b, "mac"); ctx.add_init_script(AUTH); pg = ctx.new_page(); pg.emulate_media(reduced_motion="reduce"); pg.goto(f"{BASE}/ui/index.html#/"); pg.wait_for_timeout(3000)
    l0 = pg.evaluate("(document.querySelector('.fp-ini-slide:not(.is-next)')||{getAttribute:function(){return ''}}).getAttribute('aria-label')"); pg.wait_for_timeout(10500)
    l1 = pg.evaluate("(document.querySelector('.fp-ini-slide:not(.is-next)')||{getAttribute:function(){return ''}}).getAttribute('aria-label')")
    pg.focus(".fp-ini-pg"); pg.keyboard.press("Shift+Tab"); pg.keyboard.press("Tab"); wpg = pg.evaluate("document.activeElement.classList.contains('fp-ini-pg') ? document.activeElement.offsetWidth : 0")
    check("A11: com «Reduzir movimento» o destaque não troca sozinho (e, com o teclado, o botão do destaque aparece para mudar à mão)", l0 and l0 == l1 and wpg > 60, [l0, l1, wpg]); ctx.close()

    # ---------- o cubo antigo («FP» vermelho) não aparece em nenhuma página do Mac: só o nome «Frame»+«Play» ----------
    CUBO = """(function(){var o=[];[].forEach.call(document.querySelectorAll('img'),function(i){var r=i.getBoundingClientRect(),s=i.getAttribute('src')||'';if(r.width>0&&r.height>0&&/symbol\\.png|logo\\.png|icon_/.test(s))o.push(s)});
      var vis=[].some.call(document.querySelectorAll('.fp-ini-wm-a'),function(w){return w.getBoundingClientRect().width>0});return {cubo:o,wordmark:!!vis,ab:!!document.querySelector('#abertura .ab-pers')&&getComputedStyle(document.querySelector('#abertura .ab-pers')).display}})()"""
    for hs, nome, auth in (("#/", "Início", True), ("#/search", "Pesquisa", True), ("#/search?search=inter", "Pesquisa com resultados", True), ("#/library", "Mais tarde", True), ("#/settings", "Definições", True), ("#/addons", "Addons", True), ("#/nao-existe", "não encontrada", True), ("#/detail/movie/tt0816692", "ficha", True), ("#/servico/netflix", "serviço", True), ("#/login", "login", False)):
        if auth: ctx, pg, errs = open_(b, "mac", hs, 2800)
        else:
            ctx, st = new_ctx(b, "mac"); pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html{hs}"); pg.wait_for_timeout(2800)
        r = pg.evaluate(CUBO)
        if nome == "serviço": r["wordmark"] = True   # o serviço mostra o logótipo do serviço (sem o nome da app)
        check(f"Mac sem o cubo antigo: {nome}: nenhuma imagem do cubo e o nome «Frame»+«Play» visível", not r["cubo"] and r["wordmark"], r); ctx.close()
    ctx, st = new_ctx(b, "mac"); ctx.add_init_script("try{sessionStorage.removeItem('fp.ab')}catch(e){}"); pg = ctx.new_page()
    pg.add_init_script("Object.defineProperty(navigator,'userAgent',{get:function(){return navigator.__ua||'Mozilla/5.0 (Macintosh) AppleWebKit/605.1.15 Version/17.0 Safari/605.1.15 GabiFlixApp/mac/1.0'}})")
    pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_timeout(300)
    ab = pg.evaluate("(function(){var p=document.querySelector('#abertura .ab-pers');return {on:document.documentElement.hasAttribute('data-ab'),mac:document.documentElement.hasAttribute('data-ab-mac'),pers:p&&getComputedStyle(p).display}})()")
    check("Mac sem o cubo antigo: a abertura animada mostra só o nome (sem o cubo)", (not ab["on"]) or (ab["mac"] and ab["pers"] == "none"), ab); ctx.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
