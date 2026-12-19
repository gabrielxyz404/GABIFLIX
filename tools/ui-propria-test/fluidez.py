"""Medição de fluidez da UI própria (Chromium): tempos, long tasks, jank no scroll, rede, memória após 50 fichas e fugas.
Uso: ENGINE=chromium OUT=/tmp/flu LABEL=antes|depois python3 fluidez.py   -> grava $OUT/fluidez-$LABEL.json e imprime uma tabela.
Perfis: phone (412x915, CPU 4x mais lento) e mac (1440x900) com a ponte nativa simulada, mais browser (1280x800). Dados e rede simulados (mocks.py)."""
import json, os, sys, time, statistics
from playwright.sync_api import sync_playwright
from common import *

import io, random
from PIL import Image
import mocks
# imagens simuladas baratas (o gerador de mocks.py demora ~0,5 s por imagem e isso dominaria as medições): 2 JPEG realistas (capa 332x498, fundo 1280x720) criados uma vez
_SHAPES = {}
def _fast_image(url):
    k = "p" if "poster" in url else "b"
    if k not in _SHAPES:
        w, h = (332, 498) if k == "p" else (1280, 720); rnd = random.Random(7)
        im = Image.effect_noise((w, h), 40 if k == "p" else 14).convert("RGB"); im = Image.blend(im, Image.linear_gradient("L").resize((w, h)).convert("RGB"), 0.6)
        b = io.BytesIO(); im.save(b, "JPEG", quality=72); _SHAPES[k] = b.getvalue()
    return _SHAPES[k]
mocks.image_bytes = _fast_image
OUT = os.environ.get("OUT", "/tmp/flu"); os.makedirs(OUT, exist_ok=True)
LABEL = os.environ.get("LABEL", "medida"); PROFS = os.environ.get("PROFS", "phone,mac,browser").split(",")
CPU = {"phone": 4, "mac": 1, "browser": 1}
# a ficha tem dois desenhos: estreito (.fp-dp-*, telemóvel) e largo (.fp-dm-*, Mac e navegador); o botão tem sempre .fp-d-play
SEL_TITLE = ".fp-dp-title, .fp-dm-title"; SEL_PLAY = ".fp-d-play"; SEL_IMG = ".fp-dp-img.is-ready, .fp-dm-img.is-ready"
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"

INIT = r"""
(function(){
  window.__lt=[]; window.__fr=[]; window.__rec=false; window.__lcp=0; window.__fcp=0;
  try{ new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push([e.startTime,e.duration])})}).observe({type:'longtask',buffered:true}); }catch(e){}
  try{ new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lcp=e.startTime})}).observe({type:'largest-contentful-paint',buffered:true}); }catch(e){}
  try{ new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(e.name==='first-contentful-paint')window.__fcp=e.startTime})}).observe({type:'paint',buffered:true}); }catch(e){}
  var last=0; function tick(t){ if(window.__rec&&last)window.__fr.push(t-last); last=t; requestAnimationFrame(tick); } requestAnimationFrame(tick);
  // registo de intervalos/ouvintes ainda ativos (deteção de fugas)
  var iv=new Set(), oi=window.setInterval, oc=window.clearInterval;
  window.setInterval=function(){var id=oi.apply(window,arguments);iv.add(id);return id}; window.clearInterval=function(id){iv.delete(id);return oc.call(window,id)};
  window.__intervals=function(){return iv.size};
  var reg={};
  function key(t){return t===document?'document':t===window?'window':null}
  var ae=EventTarget.prototype.addEventListener, re=EventTarget.prototype.removeEventListener;
  EventTarget.prototype.addEventListener=function(type,fn,o){var k=key(this);if(k&&fn){var cap=(typeof o==='boolean'?o:(o&&o.capture))?1:0;var s=reg[k+'|'+type+'|'+cap]=reg[k+'|'+type+'|'+cap]||new Set();s.add(fn)}return ae.apply(this,arguments)};
  EventTarget.prototype.removeEventListener=function(type,fn,o){var k=key(this);if(k&&fn){var cap=(typeof o==='boolean'?o:(o&&o.capture))?1:0;var s=reg[k+'|'+type+'|'+cap];if(s)s.delete(fn)}return re.apply(this,arguments)};
  window.__listeners=function(){var o={};Object.keys(reg).forEach(function(k){if(reg[k].size)o[k]=reg[k].size});return o};
})();
"""

def pct(a, p):
    if not a: return 0
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))]

class Net:
    """soma pedidos e bytes (CDP) por tipo"""
    def __init__(self, cdp):
        self.cdp = cdp; self.reset(); cdp.send("Network.enable")
        cdp.on("Network.requestWillBeSent", self.req); cdp.on("Network.loadingFinished", self.fin)
    def reset(self): self.t = {}; self.by = {}; self.n = {"total": 0}; self.b = {"total": 0}; self.urls = []
    def req(self, e):
        ty = e.get("type", "Other"); self.t[e["requestId"]] = ty; self.n[ty] = self.n.get(ty, 0) + 1; self.n["total"] += 1; self.urls.append(e["request"]["url"].split("?")[0])
    def fin(self, e):
        ty = self.t.get(e["requestId"], "Other"); l = e.get("encodedDataLength", 0); self.b[ty] = self.b.get(ty, 0) + l; self.b["total"] += l
    def snap(self): return {"pedidos": dict(self.n), "kB": {k: round(v / 1024) for k, v in self.b.items()}, "duplicados": len(self.urls) - len(set(self.urls)), "dup_urls": [u.split("//")[-1][:90] + " x" + str(self.urls.count(u)) for u in sorted(set(self.urls)) if self.urls.count(u) > 1][:6]}

def metrics(cdp):
    m = {x["name"]: x["value"] for x in cdp.send("Performance.getMetrics")["metrics"]}
    return {k: m.get(k, 0) for k in ("LayoutCount", "RecalcStyleCount", "LayoutDuration", "RecalcStyleDuration", "ScriptDuration", "TaskDuration", "Nodes", "JSEventListeners")}
def mdiff(a, b): return {k: round(b[k] - a[k], 3) for k in b}

def lt_since(pg, t0):
    l = pg.evaluate("window.__lt.filter(function(x){return x[0]>=%f})" % t0)
    return {"n": len(l), "total_ms": round(sum(x[1] for x in l)), "max_ms": round(max([x[1] for x in l] or [0]))}

def frames(pg):
    f = pg.evaluate("window.__fr"); pg.evaluate("window.__fr=[]")
    if not f: return {"frames": 0}
    return {"frames": len(f), "p50_ms": round(pct(f, .5), 1), "p95_ms": round(pct(f, .95), 1), "max_ms": round(max(f), 1), "janky_%": round(100 * sum(1 for x in f if x > 25) / len(f), 1)}

def gesture(cdp, x, y, dx=0, dy=0, speed=2500, touch=True):
    cdp.send("Input.synthesizeScrollGesture", {"x": x, "y": y, "xDistance": -dx, "yDistance": -dy, "speed": speed, "gestureSourceType": "touch" if touch else "mouse", "preventFling": True})

def scroll_test(pg, cdp, prof, sel_row):
    """scroll vertical (3 gestos de 700px) e horizontal (uma fila, 3 gestos de 400px)"""
    touch = prof == "phone"; vp = pg.viewport_size
    pg.evaluate("window.__fr=[];window.__rec=true"); pg.wait_for_timeout(200); pg.evaluate("window.__fr=[]")
    m0 = metrics(cdp); t0 = pg.evaluate("performance.now()")
    for _ in range(3): gesture(cdp, vp["width"] // 2, vp["height"] // 2, dy=700, touch=touch)
    pg.evaluate("window.__rec=false"); v = frames(pg); v.update(lt_since(pg, t0)); v["trabalho"] = mdiff(m0, metrics(cdp))
    # horizontal na primeira fila
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(200)
    r = pg.evaluate("(function(s){var e=document.querySelector(s);if(!e)return null;e.scrollIntoView({block:'center'});var b=e.getBoundingClientRect();return [b.left+b.width/2,b.top+b.height/2,e.scrollWidth-e.clientWidth]})", ) if False else pg.evaluate("(function(s){var e=document.querySelector(s);if(!e)return null;e.scrollIntoView({block:'center'});var b=e.getBoundingClientRect();return [b.left+b.width/2,b.top+b.height/2,e.scrollWidth-e.clientWidth]})(%s)" % json.dumps(sel_row))
    h = {"frames": 0}
    if r and r[2] > 50:
        pg.wait_for_timeout(300); pg.evaluate("window.__fr=[];window.__rec=true"); t1 = pg.evaluate("performance.now()"); m1 = metrics(cdp)
        for _ in range(3): gesture(cdp, r[0], r[1], dx=min(400, r[2] // 3), touch=touch)
        pg.evaluate("window.__rec=false"); h = frames(pg); h.update(lt_since(pg, t1)); h["trabalho"] = mdiff(m1, metrics(cdp))
    return {"vertical": v, "horizontal": h}

def run_profile(b, prof):
    res = {}
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    cdp = ctx.new_cdp_session(pg); cdp.send("Performance.enable"); net = Net(cdp)
    if CPU[prof] > 1: cdp.send("Emulation.setCPUThrottlingRate", {"rate": CPU[prof]})
    app = prof != "browser"
    # ---- 1. Início: tempo até conteúdo útil ----
    net.reset(); t_nav = time.time()
    pg.goto(BASE + "/ui/index.html#/", wait_until="commit")
    sel_first = ".fp-nv-svc" if app else ".fp-card"
    pg.wait_for_selector(sel_first, timeout=20000, state="attached")
    r = {"servicos_visiveis_ms": round(pg.evaluate("performance.now()"))}
    if app:
        pg.wait_for_function("(function(){var i=document.querySelector('.fp-nv-img img, .fp-ini-bg');return i&&i.complete&&i.naturalWidth>0})()", timeout=20000)
        r["destaque_com_imagem_ms"] = round(pg.evaluate("performance.now()"))
        pg.wait_for_function("document.querySelector('.fp-nv-wide img')==null||[].every.call(document.querySelectorAll('.fp-nv-wide img'),function(i){return i.complete})", timeout=20000)
    pg.wait_for_timeout(1500)
    r["fcp_ms"] = round(pg.evaluate("window.__fcp")); r["lcp_ms"] = round(pg.evaluate("window.__lcp"))
    r["long_tasks"] = lt_since(pg, 0); r["rede"] = net.snap(); r["nos_dom"] = pg.evaluate("document.getElementsByTagName('*').length")
    res["inicio"] = r
    # ---- 2. página de serviço (Netflix) ----
    net.reset(); m0 = metrics(cdp); pg.evaluate("window.__marks=performance.now()"); t0 = pg.evaluate("performance.now()")
    pg.evaluate("location.hash='#/servico/netflix'")
    pg.wait_for_selector(".fp-row-track .fp-poster.img-ready", timeout=20000)
    s = {"primeiras_capas_ms": round(pg.evaluate("performance.now()") - t0)}
    pg.wait_for_function("document.querySelectorAll('.fp-genres > .fp-row').length>=3", timeout=20000); pg.wait_for_timeout(1200)
    s["fim_ms"] = round(pg.evaluate("performance.now()") - t0); s["long_tasks"] = lt_since(pg, t0); s["trabalho"] = mdiff(m0, metrics(cdp)); s["rede"] = net.snap()
    s["nos_dom"] = pg.evaluate("document.getElementsByTagName('*').length"); s["imagens_na_pagina"] = pg.evaluate("document.images.length")
    s["imagens_carregadas"] = pg.evaluate("[].filter.call(document.images,function(i){return i.complete&&i.naturalWidth>0}).length")
    mi = metrics(cdp); pg.evaluate("window.__fr=[];window.__rec=true"); pg.wait_for_timeout(2000); pg.evaluate("window.__rec=false")
    s["ocioso_2s"] = {"frames_pintados": len(pg.evaluate("window.__fr")), "trabalho": mdiff(mi, metrics(cdp))}; pg.evaluate("window.__fr=[]")
    s["scroll"] = scroll_test(pg, cdp, prof, ".fp-genres .fp-row-track")
    res["servico"] = s
    # ---- 3. troca de separador (Filmes) ----
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); net.reset(); m0 = metrics(cdp); t0 = pg.evaluate("performance.now()")
    pg.evaluate("document.querySelectorAll('.fp-ctab')[1].click()")
    pg.wait_for_selector(".fp-poster-grid .fp-poster.img-ready", timeout=20000)
    res["separador"] = {"primeiras_capas_ms": round(pg.evaluate("performance.now()") - t0)}
    pg.wait_for_timeout(1200); res["separador"]["long_tasks"] = lt_since(pg, t0); res["separador"]["trabalho"] = mdiff(m0, metrics(cdp)); res["separador"]["rede"] = net.snap()
    res["separador"]["scroll"] = scroll_test(pg, cdp, prof, ".fp-poster-grid")
    # ---- 4. ficha: abrir por clique numa capa ----
    pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(400); pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_selector(".fp-row-track .fp-poster[data-id]", timeout=20000); pg.wait_for_timeout(800)
    net.reset(); m0 = metrics(cdp)
    pg.evaluate("window.__t0=performance.now(); document.querySelector('.fp-row-track .fp-poster[data-id]').click()")
    pg.wait_for_selector(SEL_TITLE, timeout=20000); d = {"titulo_ms": round(pg.evaluate("performance.now()-window.__t0"))}
    pg.wait_for_selector(SEL_PLAY, timeout=20000); d["play_ms"] = round(pg.evaluate("performance.now()-window.__t0"))
    pg.wait_for_function("document.querySelector(%s)" % json.dumps(SEL_IMG), timeout=20000); d["imagem_ms"] = round(pg.evaluate("performance.now()-window.__t0"))
    pg.wait_for_timeout(1500); d["long_tasks"] = lt_since(pg, pg.evaluate("window.__t0")); d["trabalho"] = mdiff(m0, metrics(cdp)); d["rede"] = net.snap()
    d["redesenhos"] = None
    res["ficha"] = d
    # ---- 5. Pesquisa: abrir e resultados (1.ª vez: carrega o índice) ----
    pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(600); net.reset(); m0 = metrics(cdp)
    inp = ".fp-search-input"; pg.evaluate("location.hash='#/search'"); pg.wait_for_selector(inp, state="visible", timeout=10000); pg.wait_for_timeout(200)
    pg.fill(inp, "inter"); t_enter = pg.evaluate("performance.now()"); pg.evaluate("window.__t0=performance.now()"); pg.press(inp, "Enter")
    pg.wait_for_selector(".fp-s-item", timeout=20000); q = {"1a_pesquisa_resultados_ms": round(pg.evaluate("performance.now()-window.__t0"))}
    pg.wait_for_function("!document.querySelector('[data-fp=search-loading]')", timeout=20000); q["1a_pesquisa_completa_ms"] = round(pg.evaluate("performance.now()-window.__t0"))
    q["long_tasks"] = lt_since(pg, pg.evaluate("window.__t0")); q["rede"] = net.snap()
    pg.fill(inp, "intern"); pg.evaluate("window.__t0=performance.now()"); pg.press(inp, "Enter")
    pg.wait_for_function("!document.querySelector('[data-fp=search-loading]') && document.querySelector('.fp-s-item')", timeout=20000); q["2a_pesquisa_completa_ms"] = round(pg.evaluate("performance.now()-window.__t0"))
    res["pesquisa"] = q
    # ---- 6. trocar de página (custo síncrono da rota + 2 frames) ----
    tr = {}
    for h in ("#/library", "#/settings", "#/addons", "#/"):
        pg.wait_for_timeout(500)
        t = pg.evaluate("""(h)=>new Promise(function(res){var t0=performance.now();addEventListener('hashchange',function(){requestAnimationFrame(function(){requestAnimationFrame(function(){res(performance.now()-t0)})})},{once:true});location.hash=h})""", h)
        tr[h] = round(t)
    res["rotas_ms"] = tr
    res["erros_consola"] = errs[:8]
    ctx.close(); return res

def run_memoria(p, prof):
    """50 fichas num navegador novo (o contador de nós é do processo: páginas anteriores contaminavam-no); esperas dentro da página (os handles do Playwright retêm o DOM)"""
    b = p.chromium.launch(args=["--enable-precise-memory-info", "--js-flags=--expose-gc"])
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); cdp = ctx.new_cdp_session(pg); cdp.send("Performance.enable"); net = Net(cdp); res = {}
    sel_first = ".fp-nv-svc" if prof != "browser" else ".fp-card"
    if CPU[prof] > 1: cdp.send("Emulation.setCPUThrottlingRate", {"rate": CPU[prof]})
    pg.goto(BASE + "/ui/index.html#/"); pg.locator(sel_first).first.wait_for(state="attached"); pg.wait_for_timeout(800)
    def gc(): cdp.send("HeapProfiler.collectGarbage")
    def mem():
        gc(); pg.wait_for_timeout(150); gc()
        c = cdp.send("Memory.getDOMCounters"); h = cdp.send("Runtime.getHeapUsage")
        return {"heap_MB": round(h["usedSize"] / 1048576, 2), "nos": c["nodes"], "ouvintes_js": c["jsEventListeners"], "documentos": c["documents"], "intervalos": pg.evaluate("window.__intervals()")}
    ids = ["tt0816692", "tt0944947"] + ["tt%07d" % (i + 1) for i in range(60)]
    WAIT = "(h)=>new Promise(function(res){location.hash=h;var n=0,t=setInterval(function(){if(document.querySelector('.fp-dp-title,.fp-dm-title')||++n>600){clearInterval(t);setTimeout(res,60)}},10)})"
    def visit(i):
        id_ = ids[i % len(ids)]; typ = "movie" if i % 2 == 0 else "series"
        pg.evaluate(WAIT, "#/detail/%s/%s" % (typ, id_))
    pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(300)
    for i in range(5): visit(i)
    pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(300); m5 = mem(); l5 = pg.evaluate("window.__listeners()")
    t0 = time.time(); net.reset()
    for i in range(5, 55):
        visit(i)
        if i % 5 == 0: pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(40)
    pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500); m55 = mem(); l55 = pg.evaluate("window.__listeners()")
    res["memoria_50_fichas"] = {"apos_5": m5, "apos_55": m55, "crescimento_heap_MB": round(m55["heap_MB"] - m5["heap_MB"], 2), "crescimento_ouvintes": m55["ouvintes_js"] - m5["ouvintes_js"],
                                "crescimento_nos": m55["nos"] - m5["nos"], "ouvintes_document_window": {k: [l5.get(k, 0), l55.get(k, 0)] for k in sorted(set(l5) | set(l55)) if l5.get(k, 0) != l55.get(k, 0)},
                                "tempo_50_fichas_s": round(time.time() - t0, 1), "rede_50_fichas": net.snap()}
    # separadores do serviço e janela de fontes (abrir, trocar de aba, fechar) x20: nós e ouvintes antes/depois
    if prof != "browser":
        P = "(function(ms){return new Promise(function(r){setTimeout(r,ms)})})"
        pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(1200); pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500); a = mem(); pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(1000)
        for i in range(20): pg.evaluate("(i)=>new Promise(function(res){document.querySelectorAll('.fp-ctab')[i%2?0:1].click();setTimeout(res,150)})", i)
        pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(300); pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(800); pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(400); c = mem()
        res["memoria_50_fichas"]["separadores_x20"] = {"nos": [a["nos"], c["nos"]], "ouvintes_js": [a["ouvintes_js"], c["ouvintes_js"]]}
        pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.locator(".fp-d-play").wait_for(); pg.wait_for_timeout(500); pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(300); a = mem(); w0 = pg.evaluate("window.__listeners()")
        for i in range(15):
            pg.evaluate("(i)=>new Promise(function(res){location.hash='#/detail/movie/tt0816692';var n=0,t=setInterval(function(){var p=document.querySelector('.fp-d-play');if(p||++n>300){clearInterval(t);p&&p.click();var m=0,u=setInterval(function(){var tabs=document.querySelectorAll('.fp-fs-card, .fp-src-tab');if(tabs.length||++m>300){clearInterval(u);for(var k=0;k<4;k++)tabs[k%tabs.length]&&tabs[k%tabs.length].focus();var x=document.querySelector('.fp-fs-close, .fp-sheet-close');x&&x.click();setTimeout(res,200)}},10)}},10)})", i)
        pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500); c = mem(); w1 = pg.evaluate("window.__listeners()")
        res["memoria_50_fichas"]["janela_fontes_x15"] = {"nos": [a["nos"], c["nos"]], "ouvintes_js": [a["ouvintes_js"], c["ouvintes_js"]], "ouvintes_document_window": {k: [w0.get(k, 0), w1.get(k, 0)] for k in sorted(set(w0) | set(w1)) if w0.get(k, 0) != w1.get(k, 0)}}
    b.close(); return res["memoria_50_fichas"], errs[:4]

def main():
    out = {}
    with sync_playwright() as p:
        b = p.chromium.launch(args=["--enable-precise-memory-info", "--js-flags=--expose-gc"])
        for prof in PROFS:
            print("== perfil", prof, flush=True)
            try:
                out[prof] = run_profile(b, prof); out[prof]["memoria_50_fichas"], e2 = run_memoria(p, prof); out[prof]["erros_consola"] += e2
            except Exception as e:
                import traceback; traceback.print_exc(); out[prof] = {"erro": str(e)[:300]}
        b.close()
    fn = f"{OUT}/fluidez-{LABEL}.json"; json.dump(out, open(fn, "w"), indent=1, ensure_ascii=False); print("gravado", fn)
    print(json.dumps(out, indent=1, ensure_ascii=False)[:6000])

if __name__ == "__main__": main()
