"""FLING horizontal das filas da página de serviço (Top 10 e «Filmes em alta») no Chrome DO EMULADOR Android da CI, com toques reais (`input swipe` rápido, largar) e inércia do compositor.
Liga-se por CDP (adb forward), instala os dados simulados (mocks.py) e mede, por versão: intervalos de quadro (rAF e Display::DrawAndSwap por tracing da página), quadros perdidos, pior quadro,
custo de rasterização (RasterTask), gfxinfo do Chrome e o ATRASO DA CAPA (da entrada no ecrã até descodificada) e a % que entrou sem imagem.
Sinal comparativo (emulador sem GPU real, swiftshader): serve para comparar versões entre si, não como valor absoluto num telemóvel.
Uso: BASES="old=8097|main=8098|novo=8099" RONDAS=3 SERV=netflix OUT=/tmp/o python3 android_filas.py"""
import io, json, os, re, statistics, subprocess, time
from playwright.sync_api import sync_playwright
from PIL import Image
import common, mocks
from common import NATIVE_JS
def _img(url):
    w, h = (332, 498) if "poster" in url else (1280, 720)
    im = Image.effect_noise((w, h), 40).convert("RGB"); im = Image.blend(im, Image.linear_gradient("L").resize((w, h)).convert("RGB"), 0.6)
    b = io.BytesIO(); im.save(b, "JPEG", quality=72); return b.getvalue()
mocks.image_bytes = _img
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
BASES = [x.split("=") for x in os.environ.get("BASES", "novo=8099").split("|")]; RONDAS = int(os.environ.get("RONDAS", "3")); SERV = os.environ.get("SERV", "netflix").split(","); OUT = os.environ.get("OUT", "/tmp/android-filas"); os.makedirs(OUT, exist_ok=True)
FLINGS = int(os.environ.get("FLINGS", "8"))
INIT = """(function(){window.__fr=[];window.__fm=[];window.__dist=0;window.__rec=false;var l=0,ls=0,ly=0;function t(x){var k=window.__trk,sl=k?k.scrollLeft:0,sy=window.scrollY;
 if(window.__rec&&l){var d=x-l;window.__fr.push(d);if(sl!==ls||sy!==ly){window.__fm.push(d);window.__dist+=Math.abs(sl-ls)+Math.abs(sy-ly)}}ls=sl;ly=sy;l=x;requestAnimationFrame(t)}requestAnimationFrame(t)})();"""
WATCH = """(row)=>{window.__pd=[];window.__pn=0;var seen=new Set();var io=new IntersectionObserver(function(es){es.forEach(function(e){if(!e.isIntersecting||seen.has(e.target))return;seen.add(e.target);
 var b=e.target,img=b.querySelector('img'),t0=performance.now();window.__pn++;var ready=img&&img.complete&&img.naturalWidth>0&&b.classList.contains('img-ready');
 if(!img){return}
 var p=img.decode?img.decode():Promise.resolve();p.then(function(){requestAnimationFrame(function(){requestAnimationFrame(function(){window.__pd.push({d:performance.now()-t0,blank:!ready})})})},function(){window.__pd.push({d:performance.now()-t0,blank:true,err:1})})})},{threshold:0.01});
 row.querySelectorAll('.fp-poster').forEach(function(p){io.observe(p)})}"""
ROW = """(pred)=>{var rows=[].slice.call(document.querySelectorAll('.fp-row'));var row=pred==='top10'?document.querySelector('.fp-row-top10'):rows.filter(function(r){var t=r.querySelector('.fp-row-title');return t&&/alta/i.test(t.textContent)&&!r.classList.contains('fp-row-top10')})[0]||rows[1];window.__trk=row.querySelector('.fp-row-track');window.__trk.scrollIntoView({block:'center'});window.__trk.scrollLeft=0}"""
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=60).stdout
def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
wm = adb("shell", "wm", "size").split(":")[-1].strip().split("x"); SW, SH = int(wm[0]), int(wm[1])
def medir(p, port, sv):
    br = p.chromium.connect_over_cdp("http://localhost:9222"); ctx = br.contexts[0]; mocks.install(ctx, mocks.State(), site_host=f"localhost:{port}"); ctx.add_init_script(NATIVE_JS); ctx.add_init_script(AUTH); ctx.add_init_script(INIT)
    pg = ctx.new_page(); cdp = ctx.new_cdp_session(pg); cdp.send("Network.enable"); cdp.send("Network.setCacheDisabled", {"cacheDisabled": True}); pg.goto(f"http://localhost:{port}/ui/index.html#/servico/{sv}"); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=60000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=60000); pg.wait_for_timeout(3000)
    r = {}
    dpr = pg.evaluate("devicePixelRatio")
    def fase(nome, fn):
        ev = []; done = []; cdp.on("Tracing.dataCollected", lambda e: ev.extend(e["value"])); cdp.on("Tracing.tracingComplete", lambda e: done.append(1))
        pg.evaluate("window.__fr=[];window.__rec=true"); adb("shell", "dumpsys", "gfxinfo", "com.android.chrome", "reset")
        try: cdp.send("Tracing.start", {"categories": "cc,viz,benchmark", "transferMode": "ReportEvents"}); tr = True
        except Exception as e: print("tracing indisponível", str(e)[:120], flush=True); tr = False
        fn(); time.sleep(0.9); pg.evaluate("window.__rec=false")
        if tr:
            cdp.send("Tracing.end")
            for _ in range(600):
                if done: break
                time.sleep(0.1)
        pg.evaluate("window.__rec=false"); fr = pg.evaluate("window.__fr"); fm = pg.evaluate("window.__fm"); dist = pg.evaluate("window.__dist"); pd = pg.evaluate("window.__pd||[]"); pn = pg.evaluate("window.__pn||0"); gi = adb("shell", "dumpsys", "gfxinfo", "com.android.chrome")
        dr = sorted(e["ts"] / 1000 for e in ev if e.get("name") == "Display::DrawAndSwap" and e.get("ph") == "X")
        rt = [e["dur"] / 1000 for e in ev if e.get("name") == "RasterTask" and e.get("ph") == "X"]
        iv = [b - a for a, b in zip(dr, dr[1:]) if b - a < 200]; fa = [x for x in fr if x < 200]; d = [x["d"] for x in pd]
        jk = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", gi); tot = re.search(r"Total frames rendered: (\d+)", gi)
        r[nome] = {"quadros": len(dr), "intervalo_p95": round(pct(iv, .95), 1), "intervalo_max": round(max(iv or [0]), 1), "perdidos25": round(100 * sum(1 for x in iv if x > 25) / max(1, len(iv)), 1),
                   "mov_n": len(fm), "mov_p50": round(pct(fm, .5), 1), "mov_p95": round(pct(fm, .95), 1), "mov_max": round(max(fm or [0]), 1), "mov_gt16": round(100 * sum(1 for x in fm if x > 16.7) / max(1, len(fm)), 1), "mov_gt33": round(100 * sum(1 for x in fm if x > 33.4) / max(1, len(fm)), 1), "dist_px": round(dist), "raf_n": len(fa), "raf_p50": round(pct(fa, .5), 1), "raf_p95": round(pct(fa, .95), 1), "raf_max": round(max(fa or [0]), 1), "raf_perdidos25": round(100 * sum(1 for x in fa if x > 25) / max(1, len(fa)), 1),
                   "gfx_total": int(tot[1]) if tot else None, "gfx_janky_pct": float(jk[2]) if jk else None,
                   "raster_n": len(rt), "raster_total_ms": round(sum(rt), 1), "raster_p95_ms": round(pct(rt, .95), 2), "raster_max_ms": round(max(rt or [0]), 2),
                   "capas_medidas": len(d), "capa_atraso_p50": round(pct(d, .5), 1), "capa_atraso_p95": round(pct(d, .95), 1), "capa_atraso_max": round(max(d or [0]), 1), "capa_sem_imagem_pct": round(100 * sum(1 for x in pd if x["blank"]) / max(1, len(pd)), 1)}
    for nome, pred in (("top10", "top10"), ("alta", "alta")):
        pg.evaluate("window.scrollTo(0,0)"); time.sleep(0.4); pg.evaluate(ROW, pred); time.sleep(0.9); pg.evaluate("(" + WATCH + ")(window.__trk)")
        y = pg.evaluate("(()=>{var b=window.__trk.getBoundingClientRect();return b.top+b.height/2})()"); sw = pg.evaluate("window.__trk.scrollWidth-window.__trk.clientWidth")
        chrome_h = (SH / dpr - pg.evaluate("innerHeight")) * dpr; ypx = int(chrome_h + y * dpr)
        def fling():
            sgn = -1
            for i in range(FLINGS):
                sl = pg.evaluate("window.__trk.scrollLeft")
                if sgn < 0 and sl >= sw - 40: sgn = 1
                if sgn > 0 and sl <= 40: sgn = -1
                a, b = (0.80, 0.25) if sgn < 0 else (0.25, 0.80)
                adb("shell", "input", "swipe", str(int(SW * a)), str(ypx), str(int(SW * b)), str(ypx), "120"); time.sleep(0.8)
        fase("h_" + nome, fling); r["fila_" + nome] = {"rolavel_px": round(sw)}
    pg.evaluate("window.scrollTo(0,0)"); time.sleep(0.5)
    def vert():
        for _ in range(3):
            adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .75)), str(SW // 2), str(int(SH * .30)), "90"); time.sleep(0.9)
            adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .30)), str(SW // 2), str(int(SH * .75)), "90"); time.sleep(0.9)
    fase("vertical", vert); pg.close(); return r
def reiniciar():
    """se o Chrome do emulador morrer (acontece com o emulador sem GPU), volta a abri-lo e a ligar a porta de depuração"""
    adb("shell", "am", "force-stop", "com.android.chrome"); time.sleep(2)
    adb("shell", "am", "start", "-a", "android.intent.action.VIEW", "-d", "about:blank", "com.android.chrome"); time.sleep(6)
    adb("forward", "tcp:9222", "localabstract:chrome_devtools_remote"); time.sleep(1)
res = {lb: {sv: [] for sv in SERV} for lb, _ in BASES}
with sync_playwright() as p:
    for k in range(RONDAS):
        for sv in SERV:
            for lb, port in BASES[k % len(BASES):] + BASES[:k % len(BASES)]:
                for tent in range(2):
                    try: res[lb][sv].append(medir(p, port, sv)); break
                    except Exception as e: print("ERRO", lb, sv, str(e)[:200].replace("\n", " "), flush=True); reiniciar()
CH = ["mov_n", "mov_p50", "mov_p95", "mov_max", "mov_gt16", "mov_gt33", "dist_px", "quadros", "intervalo_p95", "intervalo_max", "perdidos25", "raf_n", "raf_p50", "raf_p95", "raf_max", "raf_perdidos25", "gfx_total", "gfx_janky_pct", "raster_total_ms", "raster_p95_ms", "raster_max_ms", "capas_medidas", "capa_atraso_p50", "capa_atraso_p95", "capa_atraso_max", "capa_sem_imagem_pct"]
sumario = {}
for lb, _ in BASES:
    for sv, rs in res[lb].items():
        for fase in ("h_top10", "h_alta", "vertical"):
            xs = [x[fase] for x in rs if fase in x]
            if not xs: continue
            if fase != "vertical" and statistics.median(x["dist_px"] for x in xs) < 600: print("AVISO: os toques quase não moveram a fila (dist_px baixo): medição sem valor", lb, fase, flush=True)
            sumario[f"{lb}-{sv}-{fase}"] = d = {k: round(statistics.median([x[k] or 0 for x in xs]), 2) for k in CH}
            print(f"{lb:8s} {sv:8s} {fase:9s} " + " | ".join(f"{k} {v}" for k, v in d.items()) + f" | {len(xs)} rondas", flush=True)
json.dump({"ondas": res, "sumario": sumario}, open(f"{OUT}/android-filas.json", "w"), indent=1)
