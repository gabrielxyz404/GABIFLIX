#!/usr/bin/env python3
"""Fluidez ao rolar a página de serviço: antes (BASE_OLD = base do ramo, com a faixa opaca) x depois (BASE, topo transparente com vidro).
Telemóvel 412, CPU 4x mais lenta. Rola a página várias vezes (gestos de 700 px) e mede os intervalos entre quadros (requestAnimationFrame), as tarefas longas e o CLS.
Várias voltas, mediana. Só dados simulados."""
import json, os, statistics, sys
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "ui-propria-test"))
import common, mocks
from playwright.sync_api import sync_playwright
BASE = os.environ["BASE"]; OLD = os.environ["BASE_OLD"]; ROUNDS = int(os.environ.get("ROUNDS", "5")); OUT = os.environ.get("OUT", "/tmp/medir"); os.makedirs(OUT, exist_ok=True)
SVCS = os.environ.get("SVCS", "netflix,paramount,prime").split(",")
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
INIT = """window.__cls=0;window.__lt=[];window.__fr=[];window.__rec=false;
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push([e.startTime,e.duration])})}).observe({type:'longtask',buffered:true})}catch(e){}
var last=0;function tick(t){if(window.__rec&&last)window.__fr.push(t-last);last=t;requestAnimationFrame(tick)}requestAnimationFrame(tick);"""
def med(l): return round(statistics.median(l), 2) if l else None
def run(b, base, svc):
    kw = dict(common.PROFILES["phone"]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    ctx = b.new_context(**kw); ctx.add_init_script(common.NATIVE_JS); mocks.install(ctx, mocks.State()); ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": 4})
    pg.goto(base + "/ui/index.html#/servico/" + svc, wait_until="load"); pg.wait_for_selector(".fp-row .fp-poster", timeout=30000); pg.wait_for_timeout(2500)
    pg.evaluate("window.__fr=[];window.__lt=[];window.__rec=true")
    for _ in range(14): pg.evaluate("window.scrollBy(0, 600)"); pg.wait_for_timeout(180)
    for _ in range(14): pg.evaluate("window.scrollBy(0, -600)"); pg.wait_for_timeout(180)
    pg.evaluate("window.__rec=false"); fr = pg.evaluate("window.__fr"); lt = pg.evaluate("window.__lt")
    r = {"quadros": len(fr), "lentos_>20ms_%": round(100 * sum(1 for x in fr if x > 20) / max(len(fr), 1), 1), "muito_lentos_>34ms_%": round(100 * sum(1 for x in fr if x > 34) / max(len(fr), 1), 1),
         "p50_ms": round(sorted(fr)[len(fr) // 2], 1) if fr else None, "p95_ms": round(sorted(fr)[int(len(fr) * .95)], 1) if fr else None, "max_ms": round(max(fr), 1) if fr else None,
         "tarefas_longas": len(lt), "cls": round(pg.evaluate("window.__cls"), 4)}
    ctx.close(); return r
with sync_playwright() as p:
    b = p.chromium.launch(); res = {}
    for svc in SVCS:
        res[svc] = {"antes": [], "depois": []}
        for i in range(ROUNDS):
            res[svc]["antes"].append(run(b, OLD, svc)); res[svc]["depois"].append(run(b, BASE, svc))
            print(svc, "volta", i + 1, res[svc]["antes"][-1], res[svc]["depois"][-1], flush=True)
    b.close()
resumo = {s: {k: {m: med([x[m] for x in v if x.get(m) is not None]) for m in v[0]} for k, v in d.items()} for s, d in res.items()}
json.dump({"voltas": res, "mediana": resumo}, open(f"{OUT}/medir.json", "w"), indent=1, ensure_ascii=False)
print(json.dumps(resumo, indent=1, ensure_ascii=False))
