"""Fluidez da rolagem da página de serviço no Chromium DE ANDROID (emulador da CI, toques reais com `input swipe`): o motor e o compositor do telemóvel, não o do desktop.
Liga-se ao Chrome do emulador por CDP (adb forward), instala os dados simulados (mocks.py) e mede, com Tracing, o tempo de desenho de cada quadro (Display::DrawAndSwap) e os intervalos entre quadros.
Sem GPU real no emulador da CI (swiftshader): serve para comparar versões entre si, não como valor absoluto.
Uso: BASES="9ffae1f51=8097|7a349086c=8098|novo=8099" RONDAS=3 SERV=netflix OUT=/tmp/o python3 android_fluidez.py   (os números são portas de servidores no PC, ligadas ao emulador com adb reverse)"""
import io, json, os, random, statistics, subprocess, sys, time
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
BASES = [x.split("=") for x in os.environ.get("BASES", "novo=8099").split("|")]; RONDAS = int(os.environ.get("RONDAS", "3")); SERV = os.environ.get("SERV", "netflix").split(","); OUT = os.environ.get("OUT", "/tmp/android-fluidez"); os.makedirs(OUT, exist_ok=True)
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=60).stdout
def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
wm = adb("shell", "wm", "size").split(":")[-1].strip().split("x"); SW, SH = int(wm[0]), int(wm[1])
def swipes(vertical):
    # toques reais: 4 passagens (descer e subir) com 380 ms cada; ou na horizontal, sobre a fila indicada
    pass
def medir(p, port, sv):
    br = p.chromium.connect_over_cdp("http://localhost:9222"); ctx = br.contexts[0]; mocks.install(ctx, mocks.State(), site_host=f"localhost:{port}"); ctx.add_init_script(NATIVE_JS); ctx.add_init_script(AUTH)
    pg = ctx.new_page(); pg.goto(f"http://localhost:{port}/ui/index.html#/servico/{sv}"); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=60000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=60000); pg.wait_for_timeout(3000)
    cdp = br.new_browser_cdp_session(); r = {}
    pg.add_init_script("window.__fr=[];(function(){var l=0;function t(x){if(window.__rec&&l)window.__fr.push(x-l);l=x;requestAnimationFrame(t)}requestAnimationFrame(t)})()"); pg.evaluate("window.__fr=[];window.__rec=false;(function(){var l=0;function t(x){if(window.__rec&&l)window.__fr.push(x-l);l=x;requestAnimationFrame(t)}requestAnimationFrame(t)})()")
    def fase(nome, fn):
        ev = []; done = []; cdp.on("Tracing.dataCollected", lambda e: ev.extend(e["value"])); cdp.on("Tracing.tracingComplete", lambda e: done.append(1))
        pg.evaluate("window.__fr=[];window.__rec=true"); adb("shell", "dumpsys", "gfxinfo", "com.android.chrome", "reset")
        cdp.send("Tracing.start", {"categories": "cc,viz,gpu,benchmark,disabled-by-default-cc.debug.display_trace", "transferMode": "ReportEvents"}); fn(); time.sleep(0.4); cdp.send("Tracing.end")
        pg.evaluate("window.__rec=false"); fr = pg.evaluate("window.__fr"); gi = adb("shell", "dumpsys", "gfxinfo", "com.android.chrome")
        for _ in range(150):
            if done: break
            time.sleep(0.1)
        import collections
        nomes = collections.Counter(e.get("name") for e in ev)
        if os.environ.get("CENSO"): print("EVENTOS", nome, len(ev), nomes.most_common(25), flush=True)
        dr = sorted((e["ts"] / 1000, e["dur"] / 1000) for e in ev if e.get("name") in ("Display::DrawAndSwap",) and e.get("ph") == "X")
        if not dr: dr = sorted((e["ts"] / 1000, max(e.get("dur", 0), 1) / 1000) for e in ev if e.get("name") in ("DrawAndSwap", "Graphics.Pipeline.DrawAndSwap", "SwapBuffers", "ProxyImpl::ScheduledActionDraw") and e.get("ph") in ("X", "b"))
        import re
        jk = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", gi); tot = re.search(r"Total frames rendered: (\d+)", gi); pc = {k: re.search(k + r" percentile: (\d+)ms", gi) for k in ("50th", "90th", "95th", "99th")}
        iv = [b[0] - a[0] for a, b in zip(dr, dr[1:]) if b[0] - a[0] < 120]; d = [x[1] for x in dr]
        r[nome] = {"quadros": len(dr), "intervalo_p50": round(pct(iv, .5), 1), "intervalo_p90": round(pct(iv, .9), 1), "intervalo_p99": round(pct(iv, .99), 1), "perdidos25": round(100 * sum(1 for x in iv if x > 25) / max(1, len(iv)), 1),
                   "raf_p50": round(pct(fr, .5), 1), "raf_p90": round(pct(fr, .9), 1), "raf_p99": round(pct(fr, .99), 1), "raf_n": len(fr), "gfx_total": int(tot[1]) if tot else None, "gfx_janky_pct": float(jk[2]) if jk else None, "gfx_p": {k: int(v[1]) if v else None for k, v in pc.items()},
                   "desenho_p50": round(pct(d, .5), 2), "desenho_p90": round(pct(d, .9), 2), "desenho_p99": round(pct(d, .99), 2), "desenho_medio": round(sum(d) / max(1, len(d)), 2)}
    def vert():
        for _ in range(3):
            adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .75)), str(SW // 2), str(int(SH * .30)), "380"); time.sleep(0.5)
            adb("shell", "input", "swipe", str(SW // 2), str(int(SH * .30)), str(SW // 2), str(int(SH * .75)), "380"); time.sleep(0.5)
    fase("vertical", vert)
    pg.evaluate("window.scrollTo(0,0)"); time.sleep(0.4)
    pg.evaluate("""()=>{var t=document.querySelector('.fp-row-top10 .fp-row-track')||document.querySelector('.fp-row-track');t.scrollIntoView({block:'center'});t.scrollLeft=0}"""); time.sleep(0.8)
    y = pg.evaluate("""()=>{var t=document.querySelector('.fp-row-top10 .fp-row-track')||document.querySelector('.fp-row-track');var b=t.getBoundingClientRect();return b.top+b.height/2}""")
    dpr = pg.evaluate("devicePixelRatio"); ytop = pg.evaluate("(window.outerHeight-window.innerHeight)") if False else 0
    # coordenadas do ecrã: altura da barra do navegador = SH/dpr - innerHeight (em px CSS)
    chrome_h = (SH / dpr - pg.evaluate("innerHeight")) * dpr; ypx = int(chrome_h + y * dpr)
    def horiz():
        for _ in range(4):
            adb("shell", "input", "swipe", str(int(SW * .85)), str(ypx), str(int(SW * .15)), str(ypx), "300"); time.sleep(0.5)
            adb("shell", "input", "swipe", str(int(SW * .15)), str(ypx), str(int(SW * .85)), str(ypx), "300"); time.sleep(0.5)
    fase("horizontal", horiz); pg.close(); br.close(); return r
res = {lb: {sv: [] for sv in SERV} for lb, _ in BASES}
with sync_playwright() as p:
    for k in range(RONDAS):
        for sv in SERV:
            for lb, port in BASES[k % len(BASES):] + BASES[:k % len(BASES)]:
                try: res[lb][sv].append(medir(p, port, sv))
                except Exception as e: print("ERRO", lb, sv, str(e)[:200], flush=True)
for lb, _ in BASES:
    for sv, rs in res[lb].items():
        for fase in ("vertical", "horizontal"):
            xs = [x[fase] for x in rs if fase in x]
            if not xs: continue
            g = lambda k: round(statistics.median(x[k] for x in xs), 2)
            print(f"{lb:10s} {sv:8s} {fase:10s} desenho p50/p90/p99 {g('desenho_p50')}/{g('desenho_p90')}/{g('desenho_p99')} ms (médio {g('desenho_medio')}) | intervalo p50/p90/p99 {g('intervalo_p50')}/{g('intervalo_p90')}/{g('intervalo_p99')} ms | quadros perdidos > 25 ms {g('perdidos25')}% | rAF p50/p90/p99 {g('raf_p50')}/{g('raf_p90')}/{g('raf_p99')} ms ({g('raf_n')} quadros) | {len(xs)} rondas", flush=True)
json.dump(res, open(f"{OUT}/android-fluidez.json", "w"), indent=1)
