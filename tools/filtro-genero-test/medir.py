#!/usr/bin/env python3
"""Fluidez da aba Filmes: antes (main em BASE_OLD) x depois (BASE), telemóvel com CPU 4x mais lenta. Mede CLS, tarefas longas e quadros ao carregar e ao rolar a grelha;
no depois mede ainda quanto demora trocar de género (do toque até ao quadro pintado) e as tarefas longas nessa troca. Várias voltas, mediana."""
import json, os, statistics, sys, time
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "ui-propria-test"))
import common, mocks
from playwright.sync_api import sync_playwright
BASE = os.environ["BASE"]; OLD = os.environ["BASE_OLD"]; ROUNDS = int(os.environ.get("ROUNDS", "3")); OUT = os.environ.get("OUT", "/tmp/medir"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
INIT = """window.__cls=0;window.__lt=[];window.__fr=[];window.__rec=false;
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push([e.startTime,e.duration])})}).observe({type:'longtask',buffered:true})}catch(e){}
var last=0;function tick(t){if(window.__rec&&last)window.__fr.push(t-last);last=t;requestAnimationFrame(tick)}requestAnimationFrame(tick);"""
def med(l): return round(statistics.median(l), 2) if l else None
def run(b, base, genero):
    kw = dict(common.PROFILES["phone"]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    ctx = b.new_context(**kw); ctx.add_init_script(common.NATIVE_JS); st = mocks.State(); mocks.install(ctx, st); ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": 4})
    pg.goto(base + "/ui/index.html#/servico/prime", wait_until="load"); pg.wait_for_selector(".fp-ctab")
    t0 = pg.evaluate("performance.now()")
    pg.evaluate("[].filter.call(document.querySelectorAll('.fp-ctab'),t=>t.textContent==='Filmes')[0].click()")
    pg.wait_for_selector(".fp-poster-grid .fp-poster[data-id]", timeout=30000); pg.wait_for_timeout(1500)
    r = {"abrir_ms": round(pg.evaluate("performance.now()") - t0), "cls": round(pg.evaluate("window.__cls"), 4), "tarefas_longas_abrir": len(pg.evaluate("window.__lt"))}
    pg.evaluate("window.__fr=[];window.__rec=true")
    for _ in range(8): pg.evaluate("window.scrollBy(0, 700)"); pg.wait_for_timeout(250)
    pg.evaluate("window.__rec=false"); fr = pg.evaluate("window.__fr")
    r["quadros_lentos_%"] = round(100 * sum(1 for x in fr if x > 20) / max(len(fr), 1), 1); r["p95_ms"] = round(sorted(fr)[int(len(fr) * .95)], 1) if fr else None
    if genero:
        pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); pg.wait_for_selector(".fp-genre-btn.is-in", timeout=15000)
        ts = []; lt = []
        for k in range(4):
            pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-opt"); pg.wait_for_timeout(300)
            n0 = len(pg.evaluate("window.__lt")); a = pg.evaluate("performance.now()")
            pg.evaluate("window.__ok=0"); pg.click(f".fp-genre-opt:nth-child({3 + k})")
            pg.evaluate("new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(()=>r())))"); ts.append(pg.evaluate("performance.now()") - a); pg.wait_for_timeout(500)
            lt.append(len(pg.evaluate("window.__lt")) - n0)
        r["trocar_genero_ms"] = round(statistics.median(ts)); r["tarefas_longas_na_troca"] = max(lt)
    ctx.close(); return r
with sync_playwright() as p:
    b = p.chromium.launch(); res = {"antes": [], "depois": []}
    for i in range(ROUNDS):
        res["antes"].append(run(b, OLD, False)); res["depois"].append(run(b, BASE, True)); print("volta", i + 1, res["antes"][-1], res["depois"][-1], flush=True)
    b.close()
resumo = {k: {m: med([x[m] for x in v if x.get(m) is not None]) for m in v[0]} for k, v in res.items()}
json.dump({"voltas": res, "mediana": resumo}, open(f"{OUT}/medir.json", "w"), indent=1, ensure_ascii=False)
print(json.dumps(resumo, indent=1, ensure_ascii=False))
