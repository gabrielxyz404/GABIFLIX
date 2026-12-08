"""Fluidez do Mais Tarde no telemóvel (Chromium, CPU 4x mais lento): 48 títulos simulados, rolagem de cima a baixo e de volta, tempos de quadro, tarefas longas, nós do DOM e imagens.
Uso: BASE=http://localhost:8191 LABEL=depois OUT=/dir POSTERS=/pasta python3 maistarde_medir.py   (grava $OUT/medida-$LABEL.json)"""
import json, os, re, statistics
from playwright.sync_api import sync_playwright
from common import *
import mocks
import maistarde_v2 as M

OUT = os.environ.get("OUT", "/tmp/mt-med"); LABEL = os.environ.get("LABEL", "medida"); os.makedirs(OUT, exist_ok=True)
JS = """()=>new Promise(function(done){var fr=[],last=0,y=0,dir=1,t0=performance.now(),max=document.documentElement.scrollHeight-innerHeight,lt=[];
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){lt.push(e.duration)})}).observe({type:'longtask'})}catch(e){}
 function tick(t){if(last)fr.push(t-last);last=t;var el=t-t0;var p=el<2500?el/2500:1-(el-2500)/2500;window.scrollTo(0,Math.max(0,Math.min(1,p))*max);
  if(el<5000)requestAnimationFrame(tick);else done({fr:fr,lt:lt,max:max})}requestAnimationFrame(tick)})"""
def big_lib():
    base = M.lib(); out = []
    for k in range(4):
        for it in base:
            c = json.loads(json.dumps(it)); c["_id"] = "tt9%d%07d" % (k + 1, int(it["_id"][2:]) % 10000); c["_ctime"] = c["_mtime"] = "2026-11-%02dT10:00:00.000Z" % (28 - k * 3 - (int(it["_id"][-2:]) % 3)); out.append(c)
    return out
def main():
    ids = {}
    with sync_playwright() as p:
        b = p.chromium.launch(); ctx = M.setup(b, "phone"); lib = big_lib(); 
        # os cartazes de cada cópia saem do mesmo ficheiro do original
        for c in lib: M.FILES[c["_id"]] = M.FILES.get(c["_id"]) or next(i[4] for i in M.ITEMS if i[0][-2:] == c["_id"][-2:])
        # (o contexto já tem o estado inicial: troca-o)
        st = None
        ctx.close(); ctx2, st = new_ctx(b, "phone"); M_setup = None
        ctx = ctx2; ctx.add_init_script(M.AUTH); ctx.add_init_script("try{localStorage.setItem('fp.mt.hint','1')}catch(e){}"); st.lib = lib
        def img(route):
            m = re.search(r"/poster/small/(tt\d+)/", route.request.url); f = M.FILES.get(m.group(1)) if m else None
            if not f: return route.fulfill(status=404)
            fp = f"{M.POSTERS}/{f}.jpg"; body = open(fp, "rb").read() if os.path.exists(fp) else mocks.image_bytes("https://x/poster/" + f)
            route.fulfill(status=200, headers={"access-control-allow-origin": "*", "content-type": "image/jpeg"}, body=body)
        ctx.route("https://images.metahub.space/**", img)
        def idx(route):
            r = route.fetch(); d = r.json(); d["t"] = [x for x in d["t"] if x[0] not in M.FILES] + [[c["_id"], "m" if c["type"] == "movie" else "s", c["name"], "2024", ""] for c in lib]
            route.fulfill(status=200, headers={**r.headers, "content-type": "application/json"}, body=json.dumps(d))
        ctx.route("**/data/search-index.json*", idx)
        pg = ctx.new_page(); errs = []; collect_errors(pg, errs); cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": 4})
        t0 = __import__("time").time(); pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector("[data-fp=mt-row]", timeout=30000)
        pg.wait_for_function("document.querySelectorAll('[data-fp=mt-row]').length>=%d" % len(lib), timeout=30000); pg.wait_for_timeout(2500)
        res = {"titulos": len(lib), "ate_linhas_ms": round((__import__("time").time() - t0) * 1000), "nos_dom": pg.evaluate("document.getElementsByTagName('*').length"), "altura_pagina": pg.evaluate("document.documentElement.scrollHeight")}
        runs = []
        for i in range(3):
            r = pg.evaluate(JS); fr = sorted(r["fr"]); n = len(fr)
            runs.append({"quadros": n, "p50": round(fr[n // 2], 1), "p95": round(fr[int(n * .95)], 1), "max": round(fr[-1], 1), "lentos_gt33": sum(1 for x in fr if x > 33.4), "lentos_gt50": sum(1 for x in fr if x > 50), "tarefas_longas": len(r["lt"]), "tarefa_longa_max": round(max(r["lt"] or [0]), 1)})
        res["rolagem_4x"] = runs; res["mediana_p95"] = statistics.median(x["p95"] for x in runs); res["mediana_lentos_gt33"] = statistics.median(x["lentos_gt33"] for x in runs)
        res["erros"] = errs[:3]; json.dump(res, open(f"{OUT}/medida-{LABEL}.json", "w"), indent=1, ensure_ascii=False); print(json.dumps(res, ensure_ascii=False)); b.close()
main()
