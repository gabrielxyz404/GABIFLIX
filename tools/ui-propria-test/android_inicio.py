"""Fluidez da INÍCIO (rota #/ da app, não a página de serviço) no Chromium DE ANDROID (emulador da CI, toques reais com `input swipe`): versão antiga contra a nova.
Liga-se ao Chrome do emulador por CDP, instala os dados simulados (mocks.py; sem chaves, sem addons), põe GabiFlixApp/android + GfSemAbertura no agente (a Início da app só existe com esse agente; sem abertura animada)
e mede, com Tracing + rAF + gfxinfo:
  (a) vertical: descer e subir a página inteira (gestos reais), (b) horizontal: flings rápidos na fila de serviços, (c) destaque parado 10 s (o carrossel avança sozinho),
  (d) tempo até pintar as imagens (capas/fundos) que vão sendo reveladas ao rolar (IntersectionObserver + decode + 2 rAF), numa página acabada de abrir, cache desligada.
Uso: BASES="antiga=8097|nova=8098" RONDAS=3 OUT=/tmp/o python3 android_inicio.py   (números = portas de servidores no PC, ligadas com adb reverse)"""
import collections, json, os, re, statistics, subprocess, sys, time
from playwright.sync_api import sync_playwright
from PIL import Image
import io
import common, mocks
from common import NATIVE_JS
def _img(url):
    w, h = (332, 498) if "poster" in url else (1280, 720)
    im = Image.effect_noise((w, h), 40).convert("RGB"); im = Image.blend(im, Image.linear_gradient("L").resize((w, h)).convert("RGB"), 0.6)
    b = io.BytesIO(); im.save(b, "JPEG", quality=72); return b.getvalue()
mocks.image_bytes = _img
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
UA_EXTRA = " GabiFlixApp/android/1.0 GfSemAbertura"
BASES = [x.split("=") for x in os.environ.get("BASES", "nova=8098").split("|")]; RONDAS = int(os.environ.get("RONDAS", "3")); OUT = os.environ.get("OUT", "/tmp/android-inicio"); os.makedirs(OUT, exist_ok=True)
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=60).stdout
def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
wm = adb("shell", "wm", "size").split(":")[-1].strip().split("x"); SW, SH = int(wm[0]), int(wm[1])
READY = "(function(){var i=document.querySelector('.fp-ini-bg, .fp-nv-img img');return !!i&&i.complete&&i.naturalWidth>0&&!!document.querySelector('.fp-ini-svc, .fp-nv-svc')})()"
SVC_SEL = ".fp-ini-svcs, .fp-nv-svcs"; CW_SEL = ".fp-ini-cw, .fp-nv-row"
INIT = """(function(){window.__fr=[];window.__rec=false;window.__lt=[];
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push([e.startTime,e.duration])})}).observe({type:'longtask',buffered:true})}catch(e){}
 window.__fm=[];window.__gaps=[];window.__advT=[];var l=0,ls=0,ly=0,r=null;function t(x){if(!r||!r.isConnected)r=document.querySelector('.fp-ini-svcs,.fp-nv-svcs');var sl=r?r.scrollLeft:0,sy=window.scrollY;
 if(window.__rec&&l){if(x-l>33)window.__gaps.push([x,x-l]);window.__fr.push(x-l);if(sl!==ls||sy!==ly)window.__fm.push(x-l)}ls=sl;ly=sy;l=x;requestAnimationFrame(t)}requestAnimationFrame(t)})()"""
# observador de revelação: cada <img> que entra no ecrã depois de armado -> tempo até estar descodificada e pintada (2 rAF) e até visível (opacidade)
REVEAL = """(function(){var R=window.__rv={recs:[],armed:false,n:0};var seen=new WeakSet();
 function track(img){if(seen.has(img))return;seen.add(img);io.observe(img)}
 var io=new IntersectionObserver(function(es){es.forEach(function(e){if(!e.isIntersecting||!R.armed||e.target.__rvd)return;var im=e.target;im.__rvd=1;
   var t0=performance.now(),rec={ti:t0,pronta:!!(im.complete&&im.naturalWidth>0),src:(im.currentSrc||im.src||'').slice(-40),hero:!!im.closest('.fp-ini-hero,.fp-nv-hero')};R.recs.push(rec);
   (function wait(){if(performance.now()-t0>6000){rec.timeout=1;return}
     if(!(im.complete&&im.naturalWidth>0)){requestAnimationFrame(wait);return}
     (im.decode?im.decode():Promise.resolve()).catch(function(){}).then(function(){requestAnimationFrame(function(){requestAnimationFrame(function(){rec.pintada=performance.now()-t0;
        (function vis(){var o=parseFloat(getComputedStyle(im).opacity);if(o>=0.95||performance.now()-t0>6000){rec.visivel=performance.now()-t0;return}requestAnimationFrame(vis)})()})})})})()
 })},{rootMargin:'0px'});
 function scan(){document.querySelectorAll('img').forEach(track)}
 new MutationObserver(scan).observe(document.documentElement,{childList:true,subtree:true});scan();
 R.arm=function(){document.querySelectorAll('img').forEach(function(i){var b=i.getBoundingClientRect();if(b.bottom>0&&b.top<innerHeight&&b.right>0&&b.left<innerWidth)i.__rvd=1});R.armed=true}})()"""

def stats(a, lim=None):
    a = [x for x in a if x > 0 and (lim is None or x < lim)]
    n = len(a)
    return {"n": n, "p50": round(pct(a, .5), 1), "p90": round(pct(a, .9), 1), "p99": round(pct(a, .99), 1), "max": round(max(a), 1) if a else 0,
            "gt16": round(100 * sum(1 for x in a if x > 16.7) / max(1, n), 1), "gt33": round(100 * sum(1 for x in a if x > 33.4) / max(1, n), 1)}

VARIANTES = {   # diagnóstico: CSS injetado só pela bancada (nunca em ui/) para isolar o que pesa na fila de serviços da nova
    "nova-cam": ".fp-ini-svc{will-change:transform}",
    "nova-cam2": ".fp-ini-svc,.fp-ini-svc .fp-lg{will-change:transform}",
    "nova-120": ".fp-ini-svcs{--w:120px!important;--h:75px!important}",
    "nova-120-cam": ".fp-ini-svcs{--w:120px!important;--h:75px!important}.fp-ini-svc{will-change:transform}",
    "nova-pista": ".fp-ini-svcs{transform:translateZ(0)}",
    "nova-trilho": ".fp-ini-track{scroll-snap-type:none!important;overscroll-behavior:auto!important;touch-action:auto!important;scroll-padding:0!important}.fp-ini-sec{content-visibility:visible!important;contain:none!important}",
    "nova-trilho-solinha": ".fp-ini-track{scroll-snap-type:none!important;overscroll-behavior:auto!important;touch-action:auto!important;scroll-padding:0!important}.fp-ini-sec{content-visibility:visible!important;contain:none!important}.fp-ini-hero,.fp-ini-top,.fp-bnav,.fp-nv-cw{display:none!important}html[data-fp-ini] body::after{display:none!important}",
    "nova-opaco": ".fp-ini-track{scroll-snap-type:none!important;overscroll-behavior:auto!important;touch-action:auto!important;scroll-padding:0!important}.fp-ini-sec{content-visibility:visible!important;contain:none!important}.fp-ini-hero,.fp-ini-top,.fp-bnav,.fp-nv-cw{display:none!important}html[data-fp-ini] body::after{display:none!important}.fp-ini-svc{background:#2a1a1f!important;border:0!important;border-radius:0!important;box-shadow:none!important;transition:none!important;overflow:visible!important}.fp-ini-svc .fp-lg{display:none!important}",
    "nova-opaco-pequeno": ".fp-ini-track{scroll-snap-type:none!important;overscroll-behavior:auto!important;touch-action:auto!important;scroll-padding:0!important}.fp-ini-sec{content-visibility:visible!important;contain:none!important}.fp-ini-hero,.fp-ini-top,.fp-bnav,.fp-nv-cw{display:none!important}html[data-fp-ini] body::after{display:none!important}.fp-ini-svc{background:#2a1a1f!important;border:0!important;border-radius:0!important;box-shadow:none!important;transition:none!important;overflow:visible!important}.fp-ini-svc .fp-lg{display:none!important}.fp-ini-svcs{--w:64px!important;--h:64px!important}",
    "nova-cartoes-tri": ".fp-ini-svc{background:#2a1a1f!important;border:0!important;border-radius:0!important;box-shadow:none!important;transition:none!important;overflow:visible!important}.fp-ini-svc .fp-lg{display:none!important}",
    "nova-semfundo": "html[data-fp-ini] body::after{display:none!important}",
    "nova-semtopo": ".fp-ini-top{display:none!important}",
    "nova-sembnav": ".fp-bnav{display:none!important}",
    "nova-semcw": ".fp-nv-cw{display:none!important}",
    "nova-solinha": ".fp-ini-hero,.fp-ini-top,.fp-bnav,.fp-nv-cw{display:none!important}html[data-fp-ini] body::after{display:none!important}",
    "nova-solinha-hero": ".fp-ini-top,.fp-bnav,.fp-nv-cw{display:none!important}html[data-fp-ini] body::after{display:none!important}",
    "nova-camadas": ".fp-ini-svc{will-change:transform;contain:layout paint}",
    "nova-plano": ".fp-ini-svc{background:color-mix(in srgb,var(--nv-b) 22%,#0d0e14)!important;box-shadow:none!important}",
    "nova-plano-camadas": ".fp-ini-svc{background:color-mix(in srgb,var(--nv-b) 22%,#0d0e14)!important;box-shadow:none!important;will-change:transform;contain:layout paint}",
    "nova-sembordas": ".fp-ini-svc{border-radius:0!important;box-shadow:none!important;background:#1c1d26!important;border:none!important}",
    "nova-pequena": ".fp-ini-svcs{--w:104px!important;--h:64px!important}",
    "nova-semlogo": ".fp-ini-svc .fp-lg{display:none!important}",
    "nova-fixo": ".fp-ini-track{scroll-snap-type:none!important;overscroll-behavior-x:auto!important}.fp-ini-svc{will-change:transform;contain:layout paint}",
    "nova-snap0": ".fp-ini-track{scroll-snap-type:none!important}",
    "nova-sombra0": ".fp-ini-svc{box-shadow:none!important}",
    "nova-fundo0": ".fp-ini-svc{background:#1c1d26!important;box-shadow:none!important}",
    "nova-cv0": ".fp-ini-sec{content-visibility:visible!important;contain:none!important}",
    "nova-hero0": ".fp-ini-hero{display:none!important}",
    "nova-sembake": "@JS@",
    "nova-semfade": ".fp-ini-slide.is-in{animation:none!important}",
    "nova-tudo0": ".fp-ini-track{scroll-snap-type:none!important}.fp-ini-svc{background:#1c1d26!important;box-shadow:none!important}.fp-ini-sec{content-visibility:visible!important;contain:none!important}",
}
FASES = os.environ.get("FASES", "parado,vertical,horizontal,imagens").split(",")
def medir(p, port, lb=""):
    br = p.chromium.connect_over_cdp("http://localhost:9222"); ctx = br.contexts[0]; mocks.install(ctx, mocks.State(), site_host=f"localhost:{port}"); ctx.add_init_script(NATIVE_JS); ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    if lb == "nova-sembake": ctx.add_init_script("CanvasRenderingContext2D.prototype.drawImage=function(){}")   # o vidro do painel deixa de ser desenhado (desfoque no canvas)
    elif lb in VARIANTES: ctx.add_init_script("document.addEventListener('DOMContentLoaded',function(){var s=document.createElement('style');s.textContent=%s;document.head.appendChild(s)})" % json.dumps(VARIANTES[lb]))
    ctx.add_init_script("document.addEventListener('DOMContentLoaded',function(){var s=document.createElement('style');s.textContent='html,body{overscroll-behavior-y:none}';document.head.appendChild(s)})")   # sem puxar-para-recarregar do Chrome (igual nas duas versões)
    R = {}
    def abrir(extra_reveal=False):
        for _t in range(4):
            try: pg = ctx.new_page(); break
            except Exception as e:
                print('new_page falhou', str(e)[:80], flush=True); time.sleep(3)
        pc = ctx.new_cdp_session(pg)
        ua = pg.evaluate("navigator.userAgent") if False else None
        pc.send("Network.enable"); pc.send("Network.setCacheDisabled", {"cacheDisabled": os.environ.get("CACHE", "0") != "1"})
        base_ua = pc.send("Browser.getVersion")["userAgent"] if False else None
        pc.send("Emulation.setUserAgentOverride", {"userAgent": UA_BASE[0] + UA_EXTRA})
        if extra_reveal: pg.add_init_script("if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',function(){" + REVEAL + "});else{" + REVEAL + "}")
        pg.goto(f"http://localhost:{port}/ui/index.html#/"); pg.wait_for_function(READY, timeout=60000); pg.wait_for_timeout(2500); pg.evaluate('window.__mark=1')
        return pg
    def fase(pg, nome, fn, janela=None):
        pg.evaluate("window.__fr=[];window.__fm=[];window.__gaps=[];window.__rec=true"); lt0 = pg.evaluate("performance.now()"); adb("shell", "dumpsys", "gfxinfo", "com.android.chrome", "reset")
        t0 = time.time(); fn(); dur = time.time() - t0; time.sleep(0.3)
        pg.evaluate("window.__rec=false"); fr = pg.evaluate("window.__fr"); fm = pg.evaluate("window.__fm"); lt = pg.evaluate("window.__lt.filter(function(x){return x[0]>=%f}).map(function(x){return x[1]})" % lt0); gi = adb("shell", "dumpsys", "gfxinfo", "com.android.chrome")
        jk = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", gi); tot = re.search(r"Total frames rendered: (\d+)", gi)
        R[nome] = {"duracao_s": round(dur, 2), "quadros_raf": len(fr), "quadros_raf_por_s": round(len(fr) / max(dur, .1), 1), "raf": stats(fr), "movendo": stats(fm), "movendo_ms": round(sum(fm)),
                   "longtasks_n": len(lt), "longtask_max": round(max(lt), 0) if lt else 0, "longtask_soma": round(sum(lt), 0),
                   "gfx_total": int(tot[1]) if tot else None, "gfx_janky_pct": float(jk[2]) if jk else None, "recarregou": not pg.evaluate("!!window.__mark")}
    # ---- pagina principal ----
    pg = abrir()
    R["pagina"] = pg.evaluate("({alto:document.documentElement.scrollHeight,vh:innerHeight,dpr:devicePixelRatio,rolavel:document.documentElement.scrollHeight-innerHeight,ua:/GabiFlixApp/.test(navigator.userAgent),versao:document.documentElement.getAttribute('data-fp-ini')||'',novo:!!document.querySelector('.fp-ini'),antigo:!!document.querySelector('.fp-nova'),svcs:document.querySelectorAll('.fp-ini-svc,.fp-nv-svc').length,imgs:document.querySelectorAll('img').length,cw:!!document.querySelector('.fp-nv-cw:not([hidden]),.fp-ini-cw .fp-nv-wide')})")
    # (c) destaque parado 10 s: o carrossel avança sozinho (conta as trocas)
    pg.evaluate("window.__adv=0;(function(){var b=document.querySelector('.fp-ini-pager,.fp-nv-pager');if(!b)return;new MutationObserver(function(ms){ms.forEach(function(m){if(m.target.classList&&m.target.classList.contains('is-on')){window.__adv++;window.__advT.push(performance.now())}})}).observe(b,{attributes:true,subtree:true,attributeFilter:['class']})})()")
    if "parado" in FASES:
        fase(pg, "parado", lambda: time.sleep(10)); R["parado"]["trocas_destaque"] = pg.evaluate("window.__adv")
        gp = pg.evaluate("window.__gaps"); at = pg.evaluate("window.__advT")   # onde caem os quadros lentos (> 33 ms): logo a seguir à troca do destaque?
        near = [(round(t - max([a for a in at if a <= t], default=-1e9)), round(d)) for t, d in gp]
        R["parado"]["lentos_total"] = len(gp); R["parado"]["lentos_ms_total"] = round(sum(d for _, d in gp))
        R["parado"]["lentos_ate_1s_apos_troca"] = len([1 for o, d in near if 0 <= o <= 1000]); R["parado"]["lentos_ms_ate_1s_apos_troca"] = sum(d for o, d in near if 0 <= o <= 1000)
        R["parado"]["lentos_lista"] = near[:40]
    # (a) vertical
    pg.evaluate("window.scrollTo(0,0)"); time.sleep(0.6)
    def vert():
        for _ in range(4):
            adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .80)), str(SW // 2), str(int(SH * .25)), "380"); time.sleep(0.5)
        for _ in range(4):
            adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .25)), str(SW // 2), str(int(SH * .80)), "380"); time.sleep(0.5)
    if "vertical" in FASES: fase(pg, "vertical", vert); R["vertical"]["scrollY_fim"] = pg.evaluate("scrollY")
    # (b) horizontal: flings rápidos sobre a fila de serviços
    pg.evaluate("window.scrollTo(0,0)"); time.sleep(0.4)
    pg.evaluate("(function(s){var t=document.querySelector(s);t.scrollIntoView({block:'center'});t.scrollLeft=0})(%r)" % SVC_SEL); time.sleep(0.9)
    y = pg.evaluate("(function(s){var b=document.querySelector(s).getBoundingClientRect();return b.top+b.height/2})(%r)" % SVC_SEL)
    dpr = pg.evaluate("devicePixelRatio"); chrome_h = (SH / dpr - pg.evaluate("innerHeight")) * dpr; ypx = int(chrome_h + y * dpr)
    R["horizontal_info"] = pg.evaluate("(function(s){var t=document.querySelector(s);return {sw:t.scrollWidth,cw:t.clientWidth}})(%r)" % SVC_SEL)
    def horiz():
        for _ in range(6):
            adb("shell", "input", "swipe", str(int(SW * .92)), str(ypx), str(int(SW * .08)), str(ypx), "120"); time.sleep(0.7)
            adb("shell", "input", "swipe", str(int(SW * .08)), str(ypx), str(int(SW * .92)), str(ypx), "120"); time.sleep(0.7)
    fase(pg, "horizontal", horiz); R["horizontal"]["scrollLeft_fim"] = pg.evaluate("(function(s){return document.querySelector(s).scrollLeft})(%r)" % SVC_SEL)
    pg.close()
    if "imagens" not in FASES: br.close(); return R
    # (d) imagens reveladas ao rolar, numa página nova (cache desligada), sem tracing
    pg = abrir(True); pg.evaluate("window.__rv.arm()"); time.sleep(0.3)
    for _ in range(4):
        adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .80)), str(SW // 2), str(int(SH * .25)), "380"); time.sleep(1.2)
    time.sleep(1.5)
    # e na horizontal (fila de serviços e fila de Continuar a ver), e deixa passar a troca automática do destaque (8-9 s)
    for sel in (SVC_SEL, CW_SEL):
        yy = pg.evaluate("(function(s){var t=document.querySelector(s);if(!t||t.scrollWidth<=t.clientWidth+4)return null;t.scrollIntoView({block:'center'});t.scrollLeft=0;return null})(%r)" % sel); time.sleep(0.8)
        y = pg.evaluate("(function(s){var t=document.querySelector(s);if(!t||t.scrollWidth<=t.clientWidth+4)return null;var b=t.getBoundingClientRect();return b.top+b.height/2})(%r)" % sel)
        if y is None: continue
        dpr = pg.evaluate("devicePixelRatio"); yp = int(((SH / dpr - pg.evaluate("innerHeight")) + y) * dpr)
        for _ in range(3):
            adb("shell", "input", "swipe", str(int(SW * .92)), str(yp), str(int(SW * .08)), str(yp), "150"); time.sleep(0.9)
            adb("shell", "input", "swipe", str(int(SW * .08)), str(yp), str(int(SW * .92)), str(yp), "150"); time.sleep(0.9)
    pg.evaluate("window.scrollTo(0,0)"); time.sleep(10)
    recs = pg.evaluate("window.__rv.recs"); pg.close(); br.close()
    ok = [x for x in recs if "pintada" in x]; vis = [x for x in recs if "visivel" in x]
    nao = [x for x in recs if not x["pronta"]]
    hh = [x for x in ok if x.get("hero")]; cc = [x for x in ok if not x.get("hero")]
    R["imagens"] = {"hero_n": len(hh), "hero_pintada_max": round(max([x["pintada"] for x in hh], default=0), 0), "hero_pintada_p50": round(pct([x["pintada"] for x in hh], .5), 0), "outras_n": len(cc), "outras_pintada_p50": round(pct([x["pintada"] for x in cc], .5), 0), "outras_pintada_max": round(max([x["pintada"] for x in cc], default=0), 0),
                    "lista": [{k: (round(v) if isinstance(v, float) else v) for k, v in x.items() if k != "ti"} for x in recs], "reveladas": len(recs), "sem_pintar_a_tempo": len([x for x in recs if "pintada" not in x]), "nao_prontas_ao_entrar": len(nao),
                    "pintada_p50": round(pct([x["pintada"] for x in ok], .5), 0), "pintada_p90": round(pct([x["pintada"] for x in ok], .9), 0), "pintada_max": round(max([x["pintada"] for x in ok], default=0), 0),
                    "visivel_p50": round(pct([x["visivel"] for x in vis], .5), 0), "visivel_p90": round(pct([x["visivel"] for x in vis], .9), 0), "visivel_max": round(max([x["visivel"] for x in vis], default=0), 0)}
    return R

with sync_playwright() as p:
    import urllib.request
    UA_BASE = [json.load(urllib.request.urlopen("http://localhost:9222/json/version"))["User-Agent"]]; print("UA base:", UA_BASE[0], flush=True)
    res = {lb: [] for lb, _ in BASES}
    for k in range(RONDAS):
        for lb, port in BASES[k % len(BASES):] + BASES[:k % len(BASES)]:
            try: r = medir(p, port, lb); res[lb].append(r); print("RONDA", k, lb, json.dumps(r), flush=True)
            except Exception as e: import traceback; traceback.print_exc(); print("ERRO", lb, str(e)[:300], flush=True)
json.dump(res, open(f"{OUT}/android-inicio.json", "w"), indent=1)

def med(rs, path):
    v = []
    for r in rs:
        x = r
        try:
            for k in path: x = x[k]
            v.append(x)
        except Exception: pass
    return round(statistics.median(v), 2) if v else None
for lb, _ in BASES:
    for fase_ in [f for f in ("vertical", "horizontal", "parado") if f in FASES]:
        if fase_ == "parado": print(f"{lb:14s} parado lentos(>33ms)={med(res[lb], [fase_, 'lentos_total'])} soma_ms={med(res[lb], [fase_, 'lentos_ms_total'])} ate1s_apos_troca={med(res[lb], [fase_, 'lentos_ate_1s_apos_troca'])} ms={med(res[lb], [fase_, 'lentos_ms_ate_1s_apos_troca'])} lista={[r[fase_].get('lentos_lista') for r in res[lb] if fase_ in r][:2]}", flush=True)
        print(f"{lb:14s} {fase_:10s} MOVENDO " + " ".join(f"{k}={med(res[lb], [fase_, 'movendo', k])}" for k in ("n", "p50", "p90", "p99", "max", "gt16", "gt33")) + f" tempo_ms={med(res[lb], [fase_, 'movendo_ms'])}", flush=True)
        print(f"{lb:14s} {fase_:10s} raf " + " ".join(f"{k}={med(res[lb], [fase_, 'raf', k])}" for k in ("n", "p50", "p90", "p99", "max", "gt16", "gt33")) + f" | por_s={med(res[lb], [fase_, 'quadros_raf_por_s'])} dur={med(res[lb], [fase_, 'duracao_s'])}s longtasks={med(res[lb], [fase_, 'longtasks_n'])} soma={med(res[lb], [fase_, 'longtask_soma'])}ms max={med(res[lb], [fase_, 'longtask_max'])} gfx_janky%={med(res[lb], [fase_, 'gfx_janky_pct'])} recarregou={[r[fase_]['recarregou'] for r in res[lb] if fase_ in r]}", flush=True)
    if "imagens" in FASES: print(f"{lb:8s} imagens " + " ".join(f"{k}={med(res[lb], ['imagens', k])}" for k in ("reveladas", "hero_n", "hero_pintada_p50", "hero_pintada_max", "outras_n", "outras_pintada_p50", "outras_pintada_max", "nao_prontas_ao_entrar", "sem_pintar_a_tempo", "pintada_p90", "visivel_p50", "visivel_p90", "visivel_max")), flush=True)
    if "parado" in FASES and "vertical" in FASES: print(f"{lb:8s} pagina alto={med(res[lb], ['pagina', 'alto'])} vh={med(res[lb], ['pagina', 'vh'])} rolavel={med(res[lb], ['pagina', 'rolavel'])} trocas_destaque={med(res[lb], ['parado', 'trocas_destaque'])} scrollY_fim_vertical={med(res[lb], ['vertical', 'scrollY_fim'])}", flush=True)
