"""Fluidez da rolagem HORIZONTAL das filas da página de serviço (Top 10 e «Filmes em alta») com FLING real (dedo rápido e largar), Chromium com emulação de telemóvel.
Mede por fling: intervalos entre quadros (rAF e Display::DrawAndSwap), quadros perdidos, o pior quadro, o custo de rasterização (RasterTask do compositor: é o que faz «travar» quando entra um bloco novo de capas)
e o ATRASO DA CAPA: do instante em que a capa entra no ecrã até estar descarregada e descodificada (img.decode()), mais a percentagem que entrou ainda sem imagem.
Uso: BASES="9ffae=http://localhost:8097|main=http://localhost:8099" CPU=4 RONDAS=3 SERV=netflix OUT=/tmp/o python3 filas_fluidez.py
Experiências de isolamento: «nome=url::css» injeta css depois de carregar. Com REF/NOVO/MARGEM falha (saída 1) se NOVO for pior que REF por mais de MARGEM % na rasterização por fling, no atraso da capa ou na percentagem de capas que entram sem imagem.
Sinal de CI/emulação, não é um telemóvel real: serve para comparar versões entre si."""
import io, json, os, statistics, sys, time
from playwright.sync_api import sync_playwright
from PIL import Image
import common, mocks
from common import PROFILES, NATIVE_JS
_S = {}
def _img(url):
    k = "p" if "poster" in url else "b"
    if k not in _S:
        w, h = (332, 498) if k == "p" else (1280, 720)
        im = Image.effect_noise((w, h), 40 if k == "p" else 14).convert("RGB"); im = Image.blend(im, Image.linear_gradient("L").resize((w, h)).convert("RGB"), 0.6)
        b = io.BytesIO(); im.save(b, "JPEG", quality=72); _S[k] = b.getvalue()
    return _S[k]
mocks.image_bytes = _img
CPU = float(os.environ.get("CPU", "4")); RONDAS = int(os.environ.get("RONDAS", "3")); OUT = os.environ.get("OUT", "/tmp/filas-fluidez"); os.makedirs(OUT, exist_ok=True)
SERV = os.environ.get("SERV", "netflix").split(","); DPR = float(os.environ.get("DPR", "2.6")); FLINGS = int(os.environ.get("FLINGS", "8"))
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
INIT = """(function(){window.__fr=[];window.__fm=[];window.__dist=0;window.__rec=false;var l=0,ls=0,ly=0;function t(x){var k=window.__trk,sl=k?k.scrollLeft:0,sy=window.scrollY;
 if(window.__rec&&l){var d=x-l;window.__fr.push(d);if(sl!==ls||sy!==ly){window.__fm.push(d);window.__dist+=Math.abs(sl-ls)+Math.abs(sy-ly)}}ls=sl;ly=sy;l=x;requestAnimationFrame(t)}requestAnimationFrame(t)})();"""
# atraso da capa: observa todas as capas da fila; no primeiro instante em que entram no ecrã conta o tempo até estarem descodificadas
WATCH = """(row)=>{window.__pd=[];window.__pn=0;var seen=new Set();var io=new IntersectionObserver(function(es){es.forEach(function(e){if(!e.isIntersecting||seen.has(e.target))return;seen.add(e.target);
 var b=e.target,img=b.querySelector('img'),t0=performance.now();window.__pn++;var ready=img&&img.complete&&img.naturalWidth>0&&b.classList.contains('img-ready');
 if(!img){return}
 var p=img.decode?img.decode():Promise.resolve();p.then(function(){requestAnimationFrame(function(){requestAnimationFrame(function(){window.__pd.push({d:performance.now()-t0,blank:!ready})})})},function(){window.__pd.push({d:performance.now()-t0,blank:true,err:1})})})},{threshold:0.01});
 row.querySelectorAll('.fp-poster').forEach(function(p){io.observe(p)});window.__pio=io}"""
def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
def medir(b, sv, url):
    url, _, extra = url.partition("::"); extra = extra or os.environ.get("EXTRA_CSS", "")
    kw = dict(PROFILES["phone"]); kw["viewport"] = {"width": 412, "height": 915}; kw["device_scale_factor"] = DPR; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    c = b.new_context(**kw); c.add_init_script(NATIVE_JS); c.add_init_script(INIT); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    pg = c.new_page(); cdp = c.new_cdp_session(pg)
    pg.goto(url + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=30000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=30000); pg.wait_for_timeout(2500)
    if extra: pg.add_style_tag(content=extra); pg.wait_for_timeout(500)
    cdp.send("Emulation.setCPUThrottlingRate", {"rate": CPU}); r = {}
    def fase(nome, fn):
        ev = []; done = []; cdp.on("Tracing.dataCollected", lambda e: ev.extend(e["value"])); cdp.on("Tracing.tracingComplete", lambda e: done.append(1))
        pg.evaluate("window.__fr=[];window.__rec=true"); cdp.send("Tracing.start", {"categories": "cc,viz,benchmark", "transferMode": "ReportEvents"}); fn(); pg.wait_for_timeout(900); pg.evaluate("window.__rec=false")
        cdp.send("Tracing.end")
        for _ in range(600):
            if done: break
            pg.wait_for_timeout(100)
        f = pg.evaluate("window.__fr"); pg.evaluate("window.__rec=false"); fm = pg.evaluate("window.__fm"); dist = pg.evaluate("window.__dist"); pd = pg.evaluate("window.__pd||[]"); pn = pg.evaluate("window.__pn||0")
        dr = sorted((e["ts"] / 1000) for e in ev if e.get("name") == "Display::DrawAndSwap" and e.get("ph") == "X")
        rt = [e["dur"] / 1000 for e in ev if e.get("name") == "RasterTask" and e.get("ph") == "X"]
        iv = [y - x for x, y in zip(dr, dr[1:]) if y - x < 120]; fa = [x for x in f if x < 120]
        d = [x["d"] for x in pd]
        r[nome] = {"quadros": len(dr), "intervalo_p50": round(pct(iv, .5), 1), "intervalo_p95": round(pct(iv, .95), 1), "intervalo_max": round(max(iv or [0]), 1), "perdidos25": round(100 * sum(1 for x in iv if x > 25) / max(1, len(iv)), 1),
                   "raf_p95": round(pct(fa, .95), 1), "raf_max": round(max(fa or [0]), 1), "raf_perdidos25": round(100 * sum(1 for x in fa if x > 25) / max(1, len(fa)), 1), "mov_n": len(fm), "mov_p50": round(pct(fm, .5), 1), "mov_p95": round(pct(fm, .95), 1), "mov_max": round(max(fm or [0]), 1), "mov_gt16": round(100 * sum(1 for x in fm if x > 16.7) / max(1, len(fm)), 1), "mov_gt33": round(100 * sum(1 for x in fm if x > 33.4) / max(1, len(fm)), 1), "dist_px": round(dist), "raf_n": len(fa),
                   "raster_n": len(rt), "raster_total_ms": round(sum(rt), 1), "raster_p95_ms": round(pct(rt, .95), 2), "raster_max_ms": round(max(rt or [0]), 2),
                   "capas_entradas": pn, "capas_medidas": len(d), "capa_atraso_p50": round(pct(d, .5), 1), "capa_atraso_p95": round(pct(d, .95), 1), "capa_atraso_max": round(max(d or [0]), 1), "capa_sem_imagem_pct": round(100 * sum(1 for x in pd if x["blank"]) / max(1, len(pd)), 1)}
    def linha(pred):
        return pg.evaluate("""(pred)=>{var rows=[].slice.call(document.querySelectorAll('.fp-row'));var row=pred==='top10'?document.querySelector('.fp-row-top10'):rows.filter(function(r){var t=r.querySelector('.fp-row-title');return t&&/alta/i.test(t.textContent)&&!r.classList.contains('fp-row-top10')})[0];
          if(!row)row=rows[1];var t=row.querySelector('.fp-row-track');t.scrollIntoView({block:'center'});t.scrollLeft=0;return true}""", pred)
    def pos():
        return pg.evaluate("""()=>{var t=window.__trk;var r=t.getBoundingClientRect();return {x:r.left+r.width/2,y:r.top+r.height/2,sw:t.scrollWidth-t.clientWidth,n:t.querySelectorAll('.fp-poster').length}}""")
    for nome, pred in (("top10", "top10"), ("alta", "alta")):
        pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); linha(pred); pg.wait_for_timeout(700)
        pg.evaluate("""(pred)=>{var rows=[].slice.call(document.querySelectorAll('.fp-row'));var row=pred==='top10'?document.querySelector('.fp-row-top10'):rows.filter(function(r){var t=r.querySelector('.fp-row-title');return t&&/alta/i.test(t.textContent)&&!r.classList.contains('fp-row-top10')})[0]||rows[1];window.__trk=row.querySelector('.fp-row-track');window.__row=row}""", pred)
        pg.evaluate("(w)=>{window.__pdrow=1}", 0); pg.evaluate("document.querySelector('.fp-svcpage')&&0")
        pg.evaluate("(src)=>{(" + WATCH + ")(window.__trk)}", 0)
        ps = pos()
        def fling():
            # dedo rápido (300 px em 30 ms, ~10 000 px/s) e largar, com eventos de toque reais (CDP, instantes explícitos): o compositor continua com a inércia; avança até ao fim da fila e volta
            sgn = -1
            for i in range(FLINGS):
                sl = pg.evaluate("window.__trk.scrollLeft")
                if sgn < 0 and sl >= ps["sw"] - 40: sgn = 1
                if sgn > 0 and sl <= 40: sgn = -1
                x0 = int(ps["x"]) - 120 * sgn; y0 = int(ps["y"]); t0 = time.time(); steps = 15
                cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": x0, "y": y0}], "timestamp": t0})
                for k in range(1, steps + 1): cdp.send("Input.dispatchTouchEvent", {"type": "touchMove", "touchPoints": [{"x": x0 + 300 * sgn * k / steps, "y": y0}], "timestamp": t0 + 0.030 * k / steps})
                cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": [], "timestamp": t0 + 0.031})
                pg.wait_for_timeout(750)
        fase("h_" + nome, fling); r["fila_" + nome] = {"rolavel_px": round(ps["sw"]), "capas": ps["n"]}
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(500)
    W, H = 412, 915
    def vert():
        for _ in range(3):
            for sgn in (-1, 1):
                x0 = W // 2; y0 = int(H * (.75 if sgn < 0 else .3)); t0 = time.time(); steps = 15
                cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": x0, "y": y0}], "timestamp": t0})
                for k in range(1, steps + 1): cdp.send("Input.dispatchTouchEvent", {"type": "touchMove", "touchPoints": [{"x": x0, "y": y0 + 450 * sgn * k / steps}], "timestamp": t0 + 0.060 * k / steps})
                cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": [], "timestamp": t0 + 0.061}); pg.wait_for_timeout(800)
    fase("vertical", vert); c.close(); return r
BASES = [x.split("=", 1) for x in (open(os.environ["BASES_FILE"]).read().split("\n") if os.environ.get("BASES_FILE") else os.environ["BASES"].split("|")) if x.strip()]   # BASES_FILE: uma versão por linha («nome=url» ou «nome=url::css»)
res = {lb: {sv: [] for sv in SERV} for lb, _ in BASES}
with sync_playwright() as p:
    for r in range(RONDAS):
        for sv in SERV:
            for lb, url in BASES[r % len(BASES):] + BASES[:r % len(BASES)]:
                b = p.chromium.launch(args=["--no-sandbox"])
                try: res[lb][sv].append(medir(b, sv, url))
                except Exception as e: print("ERRO", lb, str(e)[:300], flush=True)
                b.close()
CH = ["mov_n", "mov_p50", "mov_p95", "mov_max", "mov_gt16", "mov_gt33", "dist_px", "intervalo_p95", "intervalo_max", "perdidos25", "raf_p95", "raf_max", "raf_perdidos25", "raster_total_ms", "raster_p95_ms", "raster_max_ms", "capa_atraso_p50", "capa_atraso_p95", "capa_atraso_max", "capa_sem_imagem_pct", "capas_medidas"]
sumario = {}
for lb, _ in BASES:
    for sv, rs in res[lb].items():
        for fase in ("h_top10", "h_alta", "vertical"):
            xs = [x[fase] for x in rs if fase in x]
            if not xs: continue
            sumario[f"{lb}-{sv}-{fase}"] = d = {k: round(statistics.median(x[k] for x in xs), 2) for k in CH}
            print(f"{lb:8s} cpu{CPU:g} {sv:8s} {fase:9s} " + " | ".join(f"{k} {v}" for k, v in d.items()) + f" | {len(xs)} rondas", flush=True)
json.dump({"cpu": CPU, "ondas": res, "sumario": sumario}, open(f"{OUT}/filas-fluidez-{os.environ.get('JSON', 'r')}.json", "w"), indent=1)
REF = os.environ.get("REF"); NOVO = os.environ.get("NOVO"); MARGEM = float(os.environ.get("MARGEM", "10")); bad = []
if REF and NOVO:
    for sv in SERV:
        for fase in ("h_top10", "h_alta"):
            a = sumario[f"{REF}-{sv}-{fase}"]; n = sumario[f"{NOVO}-{sv}-{fase}"]
            for k, tol in (("raster_total_ms", 5), ("capa_atraso_p95", 15), ("capa_sem_imagem_pct", 10)):
                ok = n[k] <= a[k] * (1 + MARGEM / 100) + tol; print(("OK   " if ok else "FALHA"), f"{sv} {fase} {k}: {n[k]} (novo) vs {a[k]} ({REF}), margem {MARGEM:g}%")
                if not ok: bad.append((sv, fase, k))
sys.exit(1 if bad else 0)
