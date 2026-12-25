"""Página de um serviço: o destaque roda pelos primeiros títulos, espera quando ninguém o vê ou alguém está nos botões, desliza com o dedo, e a imagem não leva a cor do serviço.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 servico_destaque.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); EXE = os.environ.get("CHROME_EXE", ""); bad = []
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
    if not ok: bad.append(n)
RAPIDO = "(function(){var o=setTimeout;window.setTimeout=function(f,t){return o(f,t===8000?900:t)}})()"
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
# num telefone a mesma foto pode ter de vir outra vez quando muda de elemento: cada <img> pede um endereço só dele
SEMCACHE = "(function(){var d=Object.getOwnPropertyDescriptor(HTMLImageElement.prototype,'src'),n=0;Object.defineProperty(HTMLImageElement.prototype,'src',{configurable:true,enumerable:true,get:d.get,set:function(v){d.set.call(this,/backdrop|background/.test(v)?v+'?n='+(++n):v)}})})()"
T = "(document.querySelector('.fp-hero-title')||{}).textContent"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script(RAPIDO); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        def nomes(ms):
            v = []
            for _ in range(ms // 150): v.append(pg.evaluate(T)); pg.wait_for_timeout(150)
            return v
        for sv in ("prime", "hbo", "cinemateca", "paramount"):
            pg.goto(f"{BASE}/ui/index.html#/servico/{sv}"); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); v = nomes(7500); u = list(dict.fromkeys(v))
            check(f"{prof} {sv}: o destaque roda por vários títulos", 3 <= len(u) <= 5, u)
            check(f"{prof} {sv}: a foto sem filtro de cor", pg.evaluate("getComputedStyle(document.querySelector('.fp-hero-bg')).filter") == "none")
            check(f"{prof} {sv}: nunca fica mais de uma imagem antiga", pg.locator(".fp-hero-bg").count() <= 2)
        if prof == "mac":
            pg.hover(".fp-hero-btn.is-primary"); pg.wait_for_timeout(500); a = pg.evaluate(T); pg.wait_for_timeout(2500); check("mac: com o rato no botão não muda", pg.evaluate(T) == a, [a, pg.evaluate(T)]); pg.mouse.move(5, 500)
        pg.evaluate("window.scrollTo(0, 2000)"); pg.wait_for_timeout(700); a = pg.evaluate(T); pg.wait_for_timeout(2500); check(prof + ": fora do ecrã não muda", pg.evaluate(T) == a, a); pg.evaluate("window.scrollTo(0, 0)")
        n = pg.evaluate("[document.querySelectorAll('.fp-ctab').length, (document.querySelectorAll('.fp-ctab')[1]).click()][0]"); pg.wait_for_timeout(2500); check(prof + ": mudar de separador pára a roda, sem erros", not errs, errs[:2]); ctx.close()
    # deslizar com o dedo (só o gesto, sem esperar pela roda)
    ctx, st = new_ctx(b, "phone"); ctx.add_init_script(AUTH); ctx.add_init_script(RAPIDO.replace('?900:', '?600000:')); pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html#/servico/prime"); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); a = pg.evaluate(T)
    G = """d=>{const h=document.querySelector('.fp-hero'),e=(t,x)=>{const ev=new Event(t,{bubbles:true});const p=[{clientX:x,clientY:300}];ev.touches=t==='touchend'?[]:p;ev.changedTouches=p;h.dispatchEvent(ev)};e('touchstart',200);e('touchend',200+d)}"""
    pg.evaluate(G, -120); pg.wait_for_timeout(1500); c = pg.evaluate(T); pg.evaluate(G, 120); pg.wait_for_timeout(1500); d = pg.evaluate(T); pg.evaluate(G, 20); pg.wait_for_timeout(900)
    check("telemóvel: deslizar passa ao seguinte e volta", c != a and d == a and pg.evaluate(T) == a, [a, c, d])
    # rede lenta: o nome nunca muda antes da foto, e deslizar depressa não a deixa trocada
    ctx.close(); ctx, st = new_ctx(b, "phone"); ctx.add_init_script(AUTH); ctx.add_init_script(SEMCACHE); ctx.add_init_script(RAPIDO.replace('?900:', '?600000:')); import re, time
    ctx.route(re.compile(r"https://images\.(justwatch\.com/backdrop|metahub\.space/background)/.*"), lambda r: (time.sleep(0.25), r.fallback())[1])
    pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html#/servico/prime"); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000)
    pg.evaluate("""()=>{window._v=[];const h=document.querySelector('.fp-hero');new MutationObserver(()=>{const t=[...h.querySelectorAll('.fp-hero-title')].pop(),i=[...h.querySelectorAll('.fp-hero-bg')].pop();if(t&&i)window._v.push([t.textContent,i.getAttribute('src').split('?')[0],i.complete&&i.naturalWidth>0])}).observe(h,{childList:true})}""")
    for dx in (-120, -120, -120, 120, -120, 120, 120): pg.evaluate(G, dx); pg.wait_for_timeout(330)
    pg.wait_for_timeout(2500); v = pg.evaluate("window._v"); par = {}
    for n, u, k in v: par.setdefault(n, set()).add(u)
    check("telemóvel, rede lenta: a foto já está pronta quando o nome muda, e é sempre a desse nome", len(par) >= 2 and all(k for _, _, k in v) and all(len(u) == 1 for u in par.values()), [len(v), par])
    # quadro a quadro: enquanto a foto nova ainda está a aparecer, o nome novo não pode já estar à vista
    pg.evaluate("""()=>{window._q=[];const h=document.querySelector('.fp-hero'),t0=h.querySelector('.fp-hero-title').textContent;(function f(){const t=[...h.querySelectorAll('.fp-hero-title')].pop(),i=[...h.querySelectorAll('.fp-hero-bg')].pop();if(t.textContent!==t0&&i)window._q.push([+getComputedStyle(t).opacity,+getComputedStyle(i).opacity]);if(window._q.length<60)requestAnimationFrame(f)})()}""")
    pg.evaluate(G, -120); pg.wait_for_timeout(2500); q = pg.evaluate("window._q"); check("telemóvel: o nome nunca aparece antes da foto dele", len(q) > 5 and all(n <= f + 0.12 for n, f in q) and q[-1] == [1, 1], [x for x in q if x[0] > x[1] + 0.12][:4] or q[:6])
    # a folha segue o dedo: a foto e o nome mexem-se sempre o mesmo, com a vizinha encostada; largar cedo volta atrás
    pg.wait_for_timeout(1200); K = """()=>[...document.querySelectorAll('.fp-hero .fp-hero-bg,.fp-hero .fp-hero-inner')].map(e=>[e.className.includes('bg')?'foto':'nome',Math.round(new DOMMatrix(getComputedStyle(e).transform).e)])"""
    M = """([t,d])=>{const h=document.querySelector('.fp-hero'),p=[{clientX:300+d,clientY:300}],ev=new Event(t,{bubbles:true});ev.touches=t==='touchend'?[]:p;ev.changedTouches=p;h.dispatchEvent(ev)}"""
    n0 = pg.evaluate(T); pg.evaluate(M, ["touchstart", 0]); W = pg.evaluate("document.querySelector('.fp-hero').offsetWidth")
    for d in (-20, -60, -140): pg.evaluate(M, ["touchmove", d])
    k = pg.evaluate(K); check("telemóvel: a foto e o nome seguem o dedo juntos, com a folha vizinha encostada", sorted(k) == sorted([["foto", -140], ["nome", -140], ["foto", W - 140], ["nome", W - 140]]), k)
    pg.evaluate(M, ["touchmove", -40]); pg.wait_for_timeout(200); pg.evaluate(M, ["touchend", -40]); pg.wait_for_timeout(900); k = pg.evaluate(K); check("telemóvel: largar cedo volta ao mesmo título", pg.evaluate(T) == n0 and sorted(k) == [["foto", 0], ["nome", 0]], k)
    pg.evaluate("""()=>{window._j=[];const h=document.querySelector('.fp-hero');(function f(){const r=e=>Math.round(new DOMMatrix(getComputedStyle(e).transform).e),b=[...h.querySelectorAll('.fp-hero-bg')].map(r).sort((a,c)=>a-c),i=[...h.querySelectorAll('.fp-hero-inner')].map(r).sort((a,c)=>a-c);window._j.push([b,i]);if(window._j.length<60)requestAnimationFrame(f)})()}""")
    pg.evaluate(G, -150); pg.wait_for_timeout(2500); j = pg.evaluate("window._j"); mex = [x for x in j if len(x[0]) == 2]
    check("telemóvel: ao mudar, cada foto anda colada ao seu nome, quadro a quadro", len(mex) >= 3 and all(len(b) == len(i) and all(abs(u - v) <= 2 for u, v in zip(b, i)) for b, i in j) and j[-1] == [[0], [0]] and pg.evaluate(T) != n0, [len(mex), mex[:3]])
    check("telemóvel, rede lenta: no fim fica só uma foto, à vista", pg.locator(".fp-hero-bg").count() == 1 and pg.evaluate("getComputedStyle(document.querySelector('.fp-hero-bg')).opacity") == "1"); ctx.close(); b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
