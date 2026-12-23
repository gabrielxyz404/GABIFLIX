"""«Trailers» (#/trailers): entradas, um só iframe, começa sem som e o som fica, «Mais tarde»/«Guardado», ficha e volta ao mesmo sítio, dados móveis a tocar sozinho (só a poupança de dados pede toque),
trailer recusado sai sem aviso, pausa em segundo plano, teclas no Mac, menu em ecrãs pequenos e a 125 %, nada no modo offline. YouTube de imitação: nenhum pedido sai.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 trailers.py"""
import json, os, re, sys
from playwright.sync_api import sync_playwright
import common, mocks
from ficha_mac import AUTH

ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/out"); BASE = os.environ.get("BASE", "http://localhost:8099")
fails = []
STUB = """(function(){var Y=window.__yt={created:0,loads:[],muted:null,state:-1,pauses:0,ids:[]};var P=function(el,o){Y.created++;var s=this,id=(/embed\\/([^?]+)/.exec(el.src)||[])[1];s.m=/[?&]mute=1/.test(el.src);
function st(n){Y.state=n;o.events.onStateChange({data:n,target:s})}
Y.end=function(){st(0)};s.seekTo=function(t){Y.seeks=(Y.seeks||0)+1};
function go(i,play){Y.ids.push(i);Y.id=i;Y.muted=s.m;if(/^bad/.test(i))return setTimeout(function(){o.events.onError({data:150,target:s})},60);if(play)setTimeout(function(){st(1)},60)}
s.loadVideoById=function(i){Y.loads.push(i);go(i,true)};s.cueVideoById=function(i){go(i,false)};s.playVideo=function(){if(!/^bad/.test(Y.id))setTimeout(function(){st(1)},30)};s.pauseVideo=function(){Y.pauses++;if(Y.state==1)st(2)};
s.mute=function(){s.m=Y.muted=true};s.unMute=function(){s.m=Y.muted=false};s.isMuted=function(){return s.m};s.destroy=function(){Y.destroyed=1};
setTimeout(function(){if(/^bad/.test(id)){Y.id=id;return o.events.onError({data:150,target:s})}Y.id=id;Y.ids.push(id);Y.muted=s.m;o.events.onReady({target:s})},60)};
window.YT={Player:P};setTimeout(function(){window.onYouTubeIframeAPIReady&&window.onYouTubeIframeAPIReady()},0)})();"""

def check(name, ok, info=""):
    if not ok: fails.append(name)
    print(("OK   " if ok else "FALHA"), name, str(info)[:200], flush=True)

def run(b, prof, size=None, net=None, scale=None, query="", hash_="#/", bad=(), st=None, dl=False):
    ctx, st = common.new_ctx(b, prof, st=st)
    metas = []; order = []
    if dl: ctx.add_init_script("window.GabiFlixNative={playSession:function(){},version:function(){return 6},dl:function(){},transferencias:function(){return true}}")
    def cine(r):
        m = re.match(r".*/meta/(\w+)/(tt\d+)\.json", r.request.url)
        if not m: return r.fallback()
        t, i = m.groups(); metas.append(i); order.append(i)
        d = mocks.meta(t, "tt0816692" if t == "movie" else "tt0944947")
        d.update(id=i, imdb_id=i, videos=[], genres=["Drama"])
        yt = ("bad" if len(order) - 1 in bad else "yt_") + i
        d["trailerStreams"] = [] if len(order) % 7 == 0 else [{"title": "Trailer", "ytId": yt}]
        r.fulfill(status=200, headers=mocks.CORS, content_type="application/json", body=json.dumps({"meta": d}))
    ctx.route(mocks.CINEMETA + "/**", cine)
    ctx.route("https://www.youtube.com/iframe_api", lambda r: r.fulfill(status=200, content_type="application/javascript", body=STUB))
    ctx.route("https://www.youtube-nocookie.com/**", lambda r: r.fulfill(status=200, content_type="text/html", body="<meta charset=utf-8><body style='margin:0;background:#123;color:#fff;font:600 20px sans-serif'>LEITOR DE IMITAÇÃO"))
    ctx.route("https://i.ytimg.com/**", lambda r: r.fulfill(status=200, content_type="image/jpeg", body=mocks.image_bytes(r.request.url)))
    ctx.add_init_script("localStorage.setItem('authKey','x');window.__opened=[];window.open=function(u){window.__opened.push(String(u));return null}")
    ctx.add_init_script(AUTH)
    if net: ctx.add_init_script("Object.defineProperty(navigator,'connection',{configurable:true,get:function(){return {type:'cellular',saveData:%s,addEventListener:function(){},removeEventListener:function(){}}}})" % ("true" if net == "poupar" else "false"))
    if scale: ctx.add_init_script("localStorage.setItem('fp.settings', JSON.stringify({interfaceScale:%d}))" % scale)
    pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    if size: pg.set_viewport_size(size)
    pg.goto(BASE + "/ui/index.html" + query + hash_); pg.wait_for_selector("#view > *", timeout=20000); pg.wait_for_timeout(1800)
    return ctx, st, pg, errs, metas

def yt(pg): return pg.evaluate("window.__yt || {created:0,loads:[],ids:[]}")
def frames(pg): return pg.locator("iframe").count()
def rows(pg): return pg.locator("[data-fp=trailers-row]")
def cur(pg): return pg.get_attribute(".fp-trl-row.is-cur", "data-title")
def roll(pg, n=1): pg.evaluate("n=>{var f=document.querySelector('.fp-trl-feed');f.scrollBy(0,n*f.clientHeight)}", n)
def top(pg): return pg.evaluate("document.querySelector('.fp-trl-feed').scrollTop")
# o que se vê no trailer atual cabe, não se sobrepõe e não tapa o vídeo
LAYOUT = """(()=>{var q=s=>document.querySelector('.fp-trl-row.is-cur '+s).getBoundingClientRect(),v=q('.fp-trl-video'),i=q('.fp-trl-info'),a=q('.fp-trl-acts'),n=document.querySelector('.fp-bnav').getBoundingClientRect();
var b=[...document.querySelectorAll('.fp-trl-row.is-cur :is(button,a)')].map(e=>e.getBoundingClientRect());
return {v:[v.top,v.bottom],a:[a.top,a.bottom],i:[i.top,i.bottom],n:n.top,h:innerHeight,
ok:b.every(r=>r.left>=-1&&r.right<=innerWidth+1)&&a.top>=v.bottom-1&&i.top>=v.bottom-1&&i.right<=a.left+1&&a.bottom<=n.top+1&&i.bottom<=n.top+1&&v.top>=0&&document.documentElement.scrollWidth<=document.documentElement.clientWidth+1}})()"""

def main():
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        # ---------- telemóvel ----------
        ctx, st, pg, errs, metas = run(b, "phone")
        check("phone: nada de fichas de trailers antes de entrar", pg.locator("[data-fp=trailers]").count() == 0)
        pg.click("[data-fp=ini-top] [aria-haspopup=menu]"); pg.wait_for_selector("[data-fp=menu-trailers]"); pg.wait_for_timeout(400)
        pg.screenshot(path=f"{OUT}/{ENGINE}-phone-menu.png"); metas.clear(); pg.click("[data-fp=menu-trailers]")
        pg.wait_for_selector("[data-fp=trailers-row]", timeout=20000); pg.wait_for_timeout(1500)
        check("phone: fichas pedidas aos poucos (<= 12 à entrada)", len(metas) <= 12, len(metas))
        y = yt(pg); check("phone: um só iframe, a tocar o do centro sem som", frames(pg) == 1 and y["created"] == 1 and y["muted"] is True and y["id"].endswith(cur(pg)), y)
        check("phone: a moldura está sobre a linha atual", pg.evaluate("(()=>{var a=document.querySelector('.fp-trl-player').getBoundingClientRect(),v=document.querySelector('.is-cur .fp-trl-video').getBoundingClientRect();return Math.abs(a.top-v.top)<2&&Math.abs(a.height-v.height)<2})()"))
        check("phone: um trailer por ecrã, até por trás da barra de estado, sem cabeçalho", pg.evaluate("(()=>{var r=document.querySelector('.is-cur').getBoundingClientRect();return Math.abs(r.top)<1&&Math.abs(r.height-innerHeight)<2&&!document.querySelector('.fp-top').getClientRects().length&&!document.querySelector('.fp-bnav').hidden&&scrollY===0})()"))
        check("phone: nada nosso por cima do vídeo e o toque atravessa o leitor", pg.evaluate("(()=>{var v=document.querySelector('.is-cur .fp-trl-video').getBoundingClientRect();return [[.5,.5],[.04,.06],[.96,.94],[.96,.06],[.04,.94]].every(p=>{var e=document.elementFromPoint(v.left+v.width*p[0],v.top+v.height*p[1]);return !!e.closest('.is-cur .fp-trl-video')})})()"))
        check("phone: sem ligação nossa ao YouTube no texto", "YouTube" not in pg.inner_text(".is-cur .fp-trl-below"))
        check("phone: disposição sem sobreposições", pg.evaluate(LAYOUT)["ok"], pg.evaluate(LAYOUT))
        n0 = yt(pg)["pauses"]; pg.click(".is-cur .fp-trl-video"); pg.wait_for_timeout(300); y = yt(pg)
        check("phone: toque no vídeo pausa", y["pauses"] > n0 and y["state"] == 2, y)
        check("phone: em pausa fica a nossa imagem", pg.locator(".fp-trl-player.is-on").count() == 0 and pg.evaluate("getComputedStyle(document.querySelector('.is-cur .fp-trl-go')).opacity") == "1" and pg.evaluate("getComputedStyle(document.querySelector('.is-cur').nextElementSibling.querySelector('.fp-trl-go')).opacity") == "0"); pg.wait_for_timeout(400); pg.screenshot(path=f"{OUT}/{ENGINE}-phone-pausa.png")
        pg.click(".is-cur .fp-trl-video"); pg.wait_for_timeout(300); check("phone: novo toque toca", pg.locator(".fp-trl-player.is-on").count() == 1 and yt(pg)["state"] == 1 and yt(pg)["created"] == 1)
        pg.evaluate("window.__yt.end()"); pg.wait_for_timeout(300)
        check("phone: quando acaba, repete", yt(pg).get("seeks") == 1 and yt(pg)["state"] == 1, yt(pg))
        check("phone: imagem do seguinte já carregada", pg.evaluate("(()=>{var r=document.querySelector('.is-cur').nextElementSibling,i=r.querySelector('.fp-trl-video img');return !!i&&i.complete&&i.naturalWidth>0&&r.querySelector('.fp-trl-bg').classList.contains('is-ready')})()"))
        pg.screenshot(path=f"{OUT}/{ENGINE}-phone-trailers.png")
        ids = pg.evaluate("[...document.querySelectorAll('[data-fp=trailers-row]')].map(e=>e.dataset.title)")
        check("phone: sem repetidos nem já vistos", len(ids) == len(set(ids)) and not ({"tt0816692", "tt0944947"} & set(ids)), ids)
        pg.click(".is-cur [data-fp=trailers-som]"); check("phone: liga o som", yt(pg)["muted"] is False)
        first = cur(pg)
        roll(pg); pg.wait_for_timeout(1200)
        y = yt(pg); check("phone: rolar muda de trailer no mesmo iframe e mantém o som", cur(pg) != first and frames(pg) == 1 and y["created"] == 1 and y["muted"] is False and y["id"].endswith(cur(pg)), y)
        for i in range(4): roll(pg); pg.wait_for_timeout(700)
        pg.wait_for_timeout(900)
        check("phone: a lista cresce ao rolar", rows(pg).count() > len(ids), (len(ids), rows(pg).count()))
        sel = ".is-cur [data-fp=trailers-tarde]"; n = len(st.puts)
        pg.click(sel); pg.wait_for_timeout(500)
        check("phone: «Mais tarde» passa a «Guardado»", pg.inner_text(sel).strip() == "Guardado" and len(st.puts) > n, pg.inner_text(sel))
        pg.click(sel); pg.wait_for_timeout(500); check("phone: novo toque tira", pg.inner_text(sel).strip() == "Mais tarde" and st.puts[-1]["removed"] is True)
        pauses = yt(pg)["pauses"]
        pg.evaluate("Object.defineProperty(document,'hidden',{configurable:true,get:()=>true});document.dispatchEvent(new Event('visibilitychange'))")
        check("phone: pausa em segundo plano", yt(pg)["pauses"] > pauses)
        pg.evaluate("delete document.hidden")
        y0 = top(pg); title = cur(pg)
        pg.click(".is-cur [data-fp=trailers-nome]"); pg.wait_for_timeout(1200)
        check("phone: o nome abre a ficha e o leitor sai", "#/detail/" in pg.url and pg.locator("[data-fp=trailers-frame]").count() == 0, pg.url)
        pg.go_back(); pg.wait_for_selector("[data-fp=trailers-row]"); pg.wait_for_timeout(1200)
        check("phone: voltar da ficha regressa ao mesmo sítio", abs(top(pg) - y0) < 4 and cur(pg) == title, (y0, top(pg), title, cur(pg)))
        pg.go_back(); pg.wait_for_timeout(900); check("phone: «Voltar» sai dos trailers e o cabeçalho volta", pg.locator("[data-fp=trailers]").count() == 0 and pg.locator("iframe").count() == 0 and "trailers" not in pg.url, pg.url)
        check("phone: sem erros", not errs, errs[:3]); 
        old = pg.evaluate("Object.keys(JSON.parse(localStorage.getItem('fp.trl.shown')))")
        pg.goto(BASE + "/ui/index.html?r=2#/trailers"); pg.wait_for_selector("[data-fp=trailers-row]", timeout=20000); pg.wait_for_timeout(1500)
        now = pg.evaluate("[...document.querySelectorAll('[data-fp=trailers-row]')].map(e=>e.dataset.title)")
        check("phone: ao abrir outra vez, os trailers que já passaram não voltam ao princípio", len(old) >= 5 and not set(old) & set(now), (old, now)); ctx.close()

        ctx, st, pg, errs, metas = run(b, "phone", net="cellular", hash_="#/trailers")
        pg.wait_for_selector("[data-fp=trailers-row]", timeout=20000); pg.wait_for_timeout(1500)
        check("dados móveis: toca sozinho, sem som", frames(pg) == 1 and yt(pg)["state"] == 1 and yt(pg)["muted"] is True, yt(pg))
        roll(pg); pg.wait_for_timeout(1200); check("dados móveis: o seguinte começa sozinho", yt(pg)["state"] == 1 and yt(pg)["id"].endswith(cur(pg)), yt(pg)); ctx.close()

        ctx, st, pg, errs, metas = run(b, "phone", net="poupar", hash_="#/trailers")
        pg.wait_for_selector("[data-fp=trailers-row]", timeout=20000); pg.wait_for_timeout(1500)
        check("poupança de dados: não toca sozinho", frames(pg) == 0 and yt(pg)["created"] == 0, frames(pg))
        pg.screenshot(path=f"{OUT}/{ENGINE}-phone-dados-moveis.png")
        pg.locator(".fp-trl-video").first.click(); pg.wait_for_timeout(900)
        check("poupança de dados: o toque toca", frames(pg) == 1 and yt(pg)["state"] == 1)
        roll(pg); pg.wait_for_timeout(1000); check("poupança de dados: o seguinte pede outro toque", yt(pg)["state"] != 1 and not pg.locator(".fp-trl-player.is-on").count(), yt(pg))
        ctx.close()

        ctx, st, pg, errs, metas = run(b, "phone", hash_="#/trailers")
        if ENGINE == "chromium":   # dedo a sério (toques do Chromium) com o início em cima do vídeo
            cdp = ctx.new_cdp_session(pg)
            v = pg.locator(".is-cur .fp-trl-video").bounding_box(); x, y_ = v["x"] + v["width"] / 2, v["y"] + v["height"] - 10
            for nome, dist, steps, want in (("devagar", -500, 12, 1), ("rápido", -700, 4, 2), ("para trás", 500, 12, 1)):
                touch = lambda k, yy=None: cdp.send("Input.dispatchTouchEvent", {"type": k, "touchPoints": [] if yy is None else [{"x": x, "y": yy}]})
                touch("touchStart", y_ if dist < 0 else v["y"] + 10)
                for i in range(1, steps + 1): touch("touchMove", (y_ if dist < 0 else v["y"] + 10) + dist * i / steps); pg.wait_for_timeout(16)
                touch("touchEnd"); pg.wait_for_timeout(1500)
                h = pg.evaluate("document.querySelector('.fp-trl-feed').clientHeight")
                check("dedo em cima do vídeo, gesto %s: um trailer de cada vez e encaixa" % nome, abs(top(pg) - want * h) < 2, (top(pg), h))
            check("depois dos gestos: um só iframe a tocar o do ecrã", frames(pg) == 1 and yt(pg)["state"] == 1 and yt(pg)["id"].endswith(cur(pg)), yt(pg))
        ctx.close()

        ctx, st, pg, errs, metas = run(b, "phone", hash_="#/trailers", bad=(0, 1, 2))
        pg.wait_for_timeout(2500)
        left = pg.evaluate("[...document.querySelectorAll('[data-fp=trailers-row]')].length")
        y = yt(pg)
        check("trailer recusado: sai da lista sem aviso e toca o seguinte", left >= 1 and y.get("state") == 1 and not y["id"].startswith("bad") and pg.locator("[role=alert]").count() == 0, (left, y)); ctx.close()

        for size, scale in (({"width": 320, "height": 568}, None), ({"width": 360, "height": 640}, None), ({"width": 360, "height": 640}, 125), ({"width": 412, "height": 915}, 125)):
            ctx, st, pg, errs, metas = run(b, "phone", size=size, scale=scale, dl=True)
            tag = "%dx%d %s%%" % (size["width"], size["height"], scale or 100)
            pg.click("[data-fp=ini-top] [aria-haspopup=menu]"); pg.wait_for_selector("[data-fp=menu-trailers]"); pg.wait_for_timeout(500)
            fit = pg.evaluate("(()=>{var m=document.querySelector('.fp-ini-top .fp-menu'),r=[...m.querySelectorAll('.fp-mv-tile,[data-fp=logout]')].map(e=>e.getBoundingClientRect()),b=m.getBoundingClientRect();return {n:r.length,ok:r.every(x=>x.left>=-1&&x.right<=innerWidth+1&&x.top>=-1&&x.bottom<=innerHeight+1),scroll:m.scrollHeight>m.clientHeight+1,h:innerHeight,top:b.top,bottom:b.bottom}})()")
            pg.screenshot(path=f"{OUT}/{ENGINE}-menu-{size['width']}-{scale or 100}.png")
            check("menu: nomes dentro dos cartões em " + tag, pg.evaluate("[...document.querySelectorAll('.fp-ini-top .fp-mv-tile-t')].every(e=>{var a=e.getBoundingClientRect(),b=e.parentNode.getBoundingClientRect();return a.left>=b.left-1&&a.right<=b.right+1})"))
            check("menu com 5 cartões cabe em " + tag, fit["n"] == 6 and (fit["ok"] or fit["scroll"]), fit)
            pg.click("[data-fp=menu-trailers]"); pg.wait_for_selector("[data-fp=trailers-row]", timeout=20000); pg.wait_for_timeout(900)
            check("trailers sem transbordo nem sobreposição em " + tag, pg.evaluate(LAYOUT)["ok"], pg.evaluate(LAYOUT))
            pg.screenshot(path=f"{OUT}/{ENGINE}-trailers-{size['width']}-{scale or 100}.png"); ctx.close()

        ctx, st, pg, errs, metas = run(b, "phone", query="?gfoff=1", hash_="#/trailers")
        check("offline: não há página nem entrada", pg.locator("[data-fp=trailers]").count() == 0 and pg.locator("[data-fp=ini-trailers]").count() == 0); ctx.close()

        # ---------- Mac ----------
        ctx, st, pg, errs, metas = run(b, "mac")
        pg.wait_for_selector("[data-fp=ini-trailers]"); pg.screenshot(path=f"{OUT}/{ENGINE}-mac-botao.png")
        pg.click("[data-fp=ini-trailers]"); pg.wait_for_selector("[data-fp=trailers-frame]", timeout=20000); pg.wait_for_timeout(900)
        nm = lambda: pg.inner_text("[data-fp=trailers-nome] .fp-trl-t")
        a = nm(); y = yt(pg); check("mac: um iframe, a tocar sem som", frames(pg) == 1 and y["muted"] is True and y["state"] == 1, y)
        pg.screenshot(path=f"{OUT}/{ENGINE}-mac-trailers.png")
        pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(700); b2 = nm(); check("mac: ↓ passa ao seguinte", b2 != a and yt(pg)["created"] == 1, (a, b2))
        pg.keyboard.press("ArrowUp"); pg.wait_for_timeout(700); check("mac: ↑ volta", nm() == a)
        pg.keyboard.press("m"); check("mac: M liga o som", yt(pg)["muted"] is False)
        pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(700); check("mac: o som fica no seguinte", yt(pg)["muted"] is False)
        n = len(st.puts); pg.keyboard.press("g"); pg.wait_for_timeout(500); check("mac: G guarda", len(st.puts) > n and "Guardado" in pg.inner_text("[data-fp=trailers-tarde]"))
        c = nm(); pg.mouse.move(700, 400); pg.wait_for_timeout(400); pg.locator(".fp-trl-hint").hover(); pg.mouse.wheel(0, 200); pg.wait_for_timeout(700); check("mac: a roda passa ao seguinte", nm() != c)
        pg.evaluate("document.querySelector('[data-fp=trailers-frame]').focus()"); pg.evaluate("window.dispatchEvent(new Event('blur'))"); pg.wait_for_timeout(1600)
        check("mac: o teclado não fica preso no leitor", pg.evaluate("document.activeElement.tagName !== 'IFRAME'"))
        d = nm(); pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(700); check("mac: depois disso as setas continuam", nm() != d)
        for i in range(8): pg.keyboard.press("ArrowDown"); pg.wait_for_timeout(350)
        check("mac: os botões cabem", pg.evaluate("[...document.querySelectorAll('.fp-trl button')].every(e=>{var r=e.getBoundingClientRect();return r.bottom<=innerHeight+1&&r.right<=innerWidth+1})"))
        check("mac: sem erros", not errs, errs[:3]); ctx.close()
        b.close()
    print("falhas:", fails); sys.exit(1 if fails else 0)

if __name__ == "__main__": main()
