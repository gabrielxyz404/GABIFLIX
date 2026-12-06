"""Fluidez da ficha do telemóvel: antes (BASE_OLD = main) x depois (BASE), Chromium, telemóvel 412x915 a CPU 4x mais lento.
Mede (mediana de várias rondas alternadas): deslocamentos de layout (CLS) e tarefas longas (>50 ms) ao abrir a ficha (do pedido até estabilizar) e, com tudo carregado,
quadros lentos (>33 ms e >50 ms) e tarefas longas durante 3 s de rolagem guiada por quadros (vertical, e nos separadores/filas na horizontal no desenho novo).
Uso: ENGINE=chromium OUT=/tmp/out BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 ROUNDS=3 python3 ficha_tel_medir.py   (só dados inventados)"""
import json, os, statistics, sys
import ficha_mac as fm
from ficha_mac import ctx_for
from playwright.sync_api import sync_playwright
OUT, BASE, OLD, ROUNDS, MOVIE, SERIES = fm.OUT, fm.BASE, os.environ.get("BASE_OLD", ""), int(os.environ.get("ROUNDS", "3")), fm.MOVIE, fm.SERIES
INIT = r"""(function(){window.__lt=[];window.__fr=[];window.__cls=0;window.__rec=false;window.__t0=performance.now();
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(window.__rec)window.__lt.push(e.duration)})}).observe({type:'longtask',buffered:true})}catch(e){}
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(window.__rec&&!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}
 var last=0;(function tick(t){if(window.__rec&&last)window.__fr.push(t-last);last=t;requestAnimationFrame(tick)})(0)})()"""
def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
def summary(pg):
    lt, fr, cls = pg.evaluate("[window.__lt, window.__fr, window.__cls]")
    return {"cls": round(cls, 4), "longtasks": len(lt), "longtask_ms": round(sum(lt)), "longtask_max_ms": round(max(lt) if lt else 0), "frames": len(fr), "frame_p50": round(pct(fr, .5), 1), "frame_p95": round(pct(fr, .95), 1),
            "frame_max": round(max(fr) if fr else 0, 1), "frames_gt33": sum(1 for x in fr if x > 33), "frames_gt50": sum(1 for x in fr if x > 50)}
SCROLL = """()=>new Promise(res=>{var t0=performance.now(),de=document.scrollingElement;(function f(){var t=performance.now()-t0,my=de.scrollHeight-innerHeight;if(my>0)de.scrollTop=(Math.sin(t/500)+1)/2*my;
 document.querySelectorAll('.fp-dp-tabs,.fp-d-seasons,.fp-dm-row,.fp-dm-eps').forEach(function(e,i){var mx=e.scrollWidth-e.clientWidth;if(mx>0)e.scrollLeft=(Math.sin(t/330+i)+1)/2*mx});
 if(t<3000)requestAnimationFrame(f);else res()})()})"""
def one(b, base, kind):
    hash_ = f"#/detail/movie/{MOVIE}" if kind == "filme" else f"#/detail/series/{SERIES}"
    ctx, st = ctx_for(b, "phone"); ctx.add_init_script(INIT); pg = ctx.new_page()
    cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": 4})
    pg.goto(base + "/ui/index.html#/"); pg.wait_for_timeout(1500)
    pg.evaluate("window.__lt=[];window.__fr=[];window.__cls=0;window.__rec=true")
    pg.evaluate("location.hash=%s" % json.dumps(hash_))
    pg.wait_for_selector(".fp-d-play", timeout=30000); pg.wait_for_function("document.querySelector('.fp-d-hero-img.is-ready, .fp-dm-img.is-ready')", timeout=30000); pg.wait_for_timeout(3500)
    abrir = summary(pg)
    pg.evaluate("window.__lt=[];window.__fr=[];window.__cls=0")
    pg.evaluate(SCROLL); pg.wait_for_timeout(300)
    rolar = summary(pg); pg.evaluate("window.__rec=false"); ctx.close()
    return {"abrir": abrir, "rolar": rolar}
def main():
    res = {}
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else {"args": ["--no-sandbox"]}
        b = p.chromium.launch(**kw)
        for kind in ("filme", "serie"):
            for r in range(ROUNDS):
                for label, base in (("antes", OLD), ("depois", BASE)):
                    if not base: continue
                    try: res.setdefault((kind, label), []).append(one(b, base, kind)); print("ronda", r + 1, kind, label, "ok", flush=True)
                    except Exception as e: print("ronda", r + 1, kind, label, "ERRO", repr(e)[:200], flush=True)
        b.close()
    keys = ["cls", "longtasks", "longtask_ms", "longtask_max_ms", "frame_p50", "frame_p95", "frame_max", "frames_gt33", "frames_gt50"]
    md = ["| ficha | fase | medida | antes (main) | depois |", "|---|---|---|---|---|"]
    med = lambda rs, ph, k: statistics.median([r[ph][k] for r in rs]) if rs else "-"
    for kind in ("filme", "serie"):
        for ph, lab in (("abrir", "abrir (CPU 4x)"), ("rolar", "rolar 3 s (CPU 4x)")):
            for k in keys: md.append(f"| {kind} | {lab} | {k} | {med(res.get((kind, 'antes')), ph, k)} | {med(res.get((kind, 'depois')), ph, k)} |")
    open(f"{OUT}/medidas-ficha-telemovel.md", "w").write("\n".join(md) + "\n")
    json.dump({f"{k[0]}-{k[1]}": v for k, v in res.items()}, open(f"{OUT}/medidas-ficha-telemovel.json", "w"), indent=1)
    print("\n".join(md))
if __name__ == "__main__":
    import common; common.BASE = BASE
    main()
