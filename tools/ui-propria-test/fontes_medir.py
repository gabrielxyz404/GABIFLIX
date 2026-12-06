"""Fluidez da janela de fontes: antes (BASE_OLD) x depois (BASE), Chromium, com o telemóvel (CPU 4x mais lento) e o computador (CPU 1x).
Mede, durante a chegada progressiva de 3 addons x N fontes e durante a interação (arrastar/rolar/passar o rato): tarefas longas (>50 ms), tempos entre quadros,
deslocamentos de layout e o tempo até ao 1.º e último cartão. Mediana de várias rondas alternadas.
Uso: ENGINE=chromium OUT=/tmp/out BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 ROUNDS=3 N=30 python3 fontes_medir.py"""
import json, os, statistics, sys, time
os.environ.setdefault("FONTES_BULK", os.environ.get("N", "30"))
import ficha_mac as fm
import fontes_mock as fmk
from ficha_mac import ctx_for
from playwright.sync_api import sync_playwright
OUT = fm.OUT; BASE = fm.BASE; OLD = os.environ.get("BASE_OLD", ""); ROUNDS = int(os.environ.get("ROUNDS", "3")); MOVIE = fm.MOVIE
PROF = {"phone": ("phone", 4), "mac": ("mac", 1)}
INIT = r"""(function(){window.__lt=[];window.__fr=[];window.__cls=0;window.__rec=false;
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(window.__rec)window.__lt.push(e.duration)})}).observe({type:'longtask',buffered:false})}catch(e){}
 try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(window.__rec&&!e.hadRecentInput){window.__cls+=e.value;(window.__sh=window.__sh||[]).push([Math.round(performance.now()-window.__t0),+e.value.toFixed(4),(e.sources||[]).slice(0,3).map(function(x){var n=x.node,r=x.previousRect,c=x.currentRect;return (n?((n.className&&n.className.baseVal===undefined?n.className:n.nodeName)+'').slice(0,30):'?')+' '+[r.x,r.y,r.width,r.height].map(Math.round)+'>'+[c.x,c.y,c.width,c.height].map(Math.round)})])}})}).observe({type:'layout-shift',buffered:false})}catch(e){}
 var last=0;(function tick(t){if(window.__rec&&last){window.__fr.push(t-last);if(t-last>33)(window.__frt=window.__frt||[]).push([Math.round(t-window.__t0),Math.round(t-last)])}last=t;requestAnimationFrame(tick)})(0);
 window.__tshift=0;var d=Date.now.bind(Date);Date.now=function(){return d()+window.__tshift}})()"""

def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
def summary(pg):
    lt, fr, cls = pg.evaluate("[window.__lt, window.__fr, window.__cls]")
    return {"longtasks": len(lt), "longtask_ms": round(sum(lt)), "longtask_max_ms": round(max(lt) if lt else 0), "frames": len(fr), "frame_p50": round(pct(fr, .5), 1), "frame_p95": round(pct(fr, .95), 1),
            "frame_max": round(max(fr) if fr else 0, 1), "frames_gt33": sum(1 for x in fr if x > 33), "frames_gt50": sum(1 for x in fr if x > 50), "cls": round(cls, 4)}

def one(b, base, prof, mock):
    name, cpu = PROF[prof]; new = base == BASE
    def prep(ctx, st): fmk.install_addons(st)
    ctx, st = ctx_for(b, name, prep, lib=[]); ctx.add_init_script(INIT); pg = ctx.new_page()
    cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": cpu})
    mock.reset(()); mock.delay_ms = {"Torrentio": 0, "TorrentsDB": 500, "Comet": 1000}
    pg.goto(base + "/ui/index.html#/detail/movie/" + MOVIE); pg.wait_for_selector(".fp-d-play", timeout=30000); pg.wait_for_timeout(800)
    card = ".fp-fs-card" if new else ".fp-src-row"
    # --- chegada progressiva ---
    pg.evaluate("window.__lt=[];window.__fr=[];window.__frt=[];window.__cls=0;window.__rec=true;window.__t0=performance.now()")
    pg.click(".fp-d-play"); mock.open(*fmk.ORDER)
    pg.wait_for_selector(card, timeout=30000); t1 = pg.evaluate("performance.now()-window.__t0")
    n_final = 3 * fmk.BULK
    pg.wait_for_function("(a)=>document.querySelectorAll(a[0]).length>=a[1]||(document.querySelector('.fp-sheet-loading,.fp-fs-loading')===null&&document.querySelectorAll(a[0]).length>0)", arg=[card, 20], timeout=30000)
    pg.wait_for_function("()=>document.querySelector('.fp-sheet-loading,.fp-fs-loading')===null", timeout=30000)
    pg.wait_for_timeout(1500); t2 = pg.evaluate("performance.now()-window.__t0")
    if os.environ.get('FONTES_SHIFTS') and new: print(prof, 'DESLOC', json.dumps(pg.evaluate('window.__sh||[]'))[:3000], 'LENTOS', pg.evaluate('window.__frt||[]'), flush=True)
    arr = summary(pg); arr["primeiro_cartao_ms"] = round(t1); arr["tudo_ms"] = round(t2); arr["cartoes"] = pg.locator(card).count()
    # --- interação ---
    pg.evaluate("window.__lt=[];window.__fr=[];window.__cls=0")
    # rolagem guiada por quadros (a lista na vertical e as filas/abas na horizontal) durante 2,5 s: mede o custo de rolar com tudo carregado
    sels = [".fp-fs-body", ".fp-fs-row"] if new else [".fp-sheet-list", ".fp-src-tabs"]
    pg.evaluate("""(sels)=>new Promise(res=>{var t0=performance.now();(function f(){var t=performance.now()-t0;sels.forEach(function(s){document.querySelectorAll(s).forEach(function(e,i){var my=e.scrollHeight-e.clientHeight,mx=e.scrollWidth-e.clientWidth;if(my>0)e.scrollTop=(Math.sin(t/400+i)+1)/2*my;if(mx>0)e.scrollLeft=(Math.sin(t/330+i)+1)/2*mx})});if(t<2500)requestAnimationFrame(f);else res()})()})""", sels)
    if prof != "phone":
        bx = pg.locator(card).first.bounding_box(); pg.mouse.move(bx["x"] + 30, bx["y"] + 30)
        for i in range(60): pg.mouse.move(bx["x"] + 30 + (i * 23) % 900, bx["y"] + 30 + (i * 11) % 300); pg.wait_for_timeout(16)
    pg.wait_for_timeout(500); inter = summary(pg)
    pg.evaluate("window.__rec=false"); ctx.close()
    return {"chegada": arr, "interacao": inter}

def med(rs, k1, k2):
    v = [r[k1][k2] for r in rs]; return statistics.median(v)

def main():
    mock = fmk.Mock(); res = {}
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else {"args": ["--no-sandbox"]}
        b = p.chromium.launch(**kw)
        for prof in PROF:
            for r in range(ROUNDS):
                for label, base in (("antes", OLD), ("depois", BASE)):
                    if not base: continue
                    try: res.setdefault((prof, label), []).append(one(b, base, prof, mock)); print("ronda", r + 1, prof, label, "ok", flush=True)
                    except Exception as e: print("ronda", r + 1, prof, label, "ERRO", repr(e)[:200], flush=True)
        b.close()
    mock.close()
    rows = []; keys = ["longtasks", "longtask_ms", "longtask_max_ms", "frame_p50", "frame_p95", "frame_max", "frames_gt33", "frames_gt50", "cls"]
    md = ["| perfil | fase | medida | antes | depois |", "|---|---|---|---|---|"]
    for prof in PROF:
        for ph, lab in (("chegada", "chegada progressiva"), ("interacao", "interação")):
            for k in keys + (["primeiro_cartao_ms", "tudo_ms", "cartoes"] if ph == "chegada" else []):
                a = res.get((prof, "antes")); d = res.get((prof, "depois"))
                va = med(a, ph, k) if a else "-"; vd = med(d, ph, k) if d else "-"
                md.append(f"| {prof} ({'CPU 4x' if prof == 'phone' else 'CPU 1x'}) | {lab} | {k} | {va} | {vd} |")
    open(f"{OUT}/medidas-fontes.md", "w").write("\n".join(md) + "\n")
    json.dump({f"{k[0]}-{k[1]}": v for k, v in res.items()}, open(f"{OUT}/medidas-fontes.json", "w"), indent=1)
    print("\n".join(md))

if __name__ == "__main__":
    import common; common.BASE = BASE
    main()
