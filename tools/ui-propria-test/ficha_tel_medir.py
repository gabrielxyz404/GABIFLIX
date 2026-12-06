"""Fluidez da ficha: antes (BASE_OLD = main) x depois (BASE), Chromium: telemóvel 412x915 a CPU 4x mais lento e, no Mac/computador (1440x900 e 1280x800), a CPU 2x mais lento.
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
TAP = """()=>new Promise(res=>{var t0=performance.now();var tab=document.querySelector('[data-fp=tab-sim]');if(!tab){res(-2);return}tab.click();(function f(){var cs=document.querySelectorAll('.fp-dp-panel[data-fp=panel-sim]:not([hidden]) .fp-dp-sc'),ok=cs.length>=6&&!document.querySelector('.fp-dp-sim .fp-dp-sk')&&[].slice.call(cs,0,6).every(function(c){var i=c.querySelector('img');return i&&i.complete&&i.naturalWidth>0});
 if(ok)res(Math.round(performance.now()-t0));else if(performance.now()-t0>9000)res(-1);else requestAnimationFrame(f)})()})"""
PROFS = {"phone": ("phone", 4), "mac1440": ("mac", 2), "mac1280": ("mac1280", 2)}
def one(b, base, kind, pk="phone"):
    hash_ = f"#/detail/movie/{MOVIE}" if kind == "filme" else f"#/detail/series/{SERIES}"
    prof, cpu = PROFS[pk]
    ctx, st = ctx_for(b, prof); ctx.add_init_script(INIT); pg = ctx.new_page()
    cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": cpu})
    pg.goto(base + "/ui/index.html#/"); pg.wait_for_timeout(1500)
    pg.evaluate("window.__lt=[];window.__fr=[];window.__cls=0;window.__rec=true")
    pg.evaluate("location.hash=%s" % json.dumps(hash_))
    pg.wait_for_selector(".fp-d-play", timeout=30000); pg.wait_for_function("document.querySelector('.fp-d-hero-img.is-ready, .fp-dm-img.is-ready')", timeout=30000); pg.wait_for_timeout(3500)
    abrir = summary(pg)
    simtap = pg.evaluate(TAP) if pk == "phone" and kind == "filme" else None
    pg.evaluate("window.__lt=[];window.__fr=[];window.__cls=0")
    pg.evaluate(SCROLL); pg.wait_for_timeout(300)
    rolar = summary(pg); pg.evaluate("window.__rec=false"); ctx.close()
    return {"abrir": abrir, "rolar": rolar, "simtap": simtap}
def main():
    res = {}
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else {"args": ["--no-sandbox"]}
        b = p.chromium.launch(**kw)
        for pk in PROFS:
            for kind in ("filme", "serie"):
                for r in range(ROUNDS):
                    for label, base in (("antes", OLD), ("depois", BASE)):
                        if not base: continue
                        try: res.setdefault((pk, kind, label), []).append(one(b, base, kind, pk)); print("ronda", r + 1, pk, kind, label, "ok", flush=True)
                        except Exception as e: print("ronda", r + 1, pk, kind, label, "ERRO", repr(e)[:200], flush=True)
        b.close()
    keys = ["cls", "longtasks", "longtask_ms", "longtask_max_ms", "frame_p50", "frame_p95", "frame_max", "frames_gt33", "frames_gt50"]
    md = ["| ecrã | ficha | fase | medida | antes (main) | depois |", "|---|---|---|---|---|---|"]
    med = lambda rs, ph, k: statistics.median([r[ph][k] for r in rs]) if rs else "-"
    for pk in PROFS:
        for kind in ("filme", "serie"):
            for ph, lab in (("abrir", "abrir"), ("rolar", "rolar 3 s")):
                for k in keys: md.append(f"| {pk} (CPU {PROFS[pk][1]}x) | {kind} | {lab} | {k} | {med(res.get((pk, kind, 'antes')), ph, k)} | {med(res.get((pk, kind, 'depois')), ph, k)} |")
    vs = {l: [r["simtap"] for r in res.get(("phone", "filme", l), []) if r.get("simtap") is not None] for l in ("antes", "depois")}
    md.append("| phone (CPU 4x) | filme | toque | Semelhantes visíveis (ms, aquecido, dados simulados) | %s | %s |" % tuple(statistics.median(vs[l]) if vs[l] else "-" for l in ("antes", "depois")))
    open(f"{OUT}/medidas-ficha-telemovel.md", "w").write("\n".join(md) + "\n")
    json.dump({f"{k[0]}-{k[1]}-{k[2]}": v for k, v in res.items()}, open(f"{OUT}/medidas-ficha-telemovel.json", "w"), indent=1)
    print("\n".join(md))
if __name__ == "__main__":
    import common; common.BASE = BASE
    main()
