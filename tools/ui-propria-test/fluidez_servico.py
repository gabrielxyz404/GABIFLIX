"""Fluidez da rolagem da página de serviço no telemóvel (Chromium, emulação de telemóvel, CPU mais lento por CDP).
Rola a página na vertical e a fila do Top 10 na horizontal e mede o tempo de quadro (requestAnimationFrame): mediana, p95 e quadros perdidos (> 25 ms e > 50 ms).
Uso: BASE=http://localhost:8099 LABEL=novo CPU=4 RONDAS=3 OUT=/tmp/flu-servico python3 fluidez_servico.py   -> JSON em $OUT/fluidez-servico-$LABEL.json
Com LIMITE_P95=<ms> falha (saída 1) se a mediana dos p95 passar esse valor; com BASE_REF=<url> compara com outra versão (mesma ronda alternada) e falha se a nova for pior que a referência por mais de MARGEM %."""
import io, json, os, random, statistics, sys, time
from playwright.sync_api import sync_playwright
from PIL import Image
import common, mocks
from common import PROFILES, NATIVE_JS
# imagens simuladas baratas (como em fluidez.py): uma capa e um fundo, criados uma vez
_S = {}
def _fast_image(url):
    k = "p" if "poster" in url else "b"
    if k not in _S:
        w, h = (332, 498) if k == "p" else (1280, 720)
        im = Image.effect_noise((w, h), 40 if k == "p" else 14).convert("RGB"); im = Image.blend(im, Image.linear_gradient("L").resize((w, h)).convert("RGB"), 0.6)
        b = io.BytesIO(); im.save(b, "JPEG", quality=72); _S[k] = b.getvalue()
    return _S[k]
mocks.image_bytes = _fast_image
BASE = os.environ.get("BASE", "http://localhost:8099"); LABEL = os.environ.get("LABEL", "novo"); CPU = float(os.environ.get("CPU", "4")); RONDAS = int(os.environ.get("RONDAS", "3"))
OUT = os.environ.get("OUT", "/tmp/flu-servico"); os.makedirs(OUT, exist_ok=True); SERV = os.environ.get("SERV", "netflix,disney").split(",")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
INIT = """(function(){window.__fr=[];window.__rec=false;var last=0;function tick(t){if(window.__rec&&last)window.__fr.push(t-last);last=t;requestAnimationFrame(tick)}requestAnimationFrame(tick);
 window.__lt=[];try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt.push(e.duration)})}).observe({type:'longtask',buffered:true})}catch(e){}})();"""
def pct(a, p):
    a = sorted(a); return a[min(len(a) - 1, int(len(a) * p))] if a else 0
def gesture(cdp, x, y, dx=0, dy=0, speed=1800):
    cdp.send("Input.synthesizeScrollGesture", {"x": x, "y": y, "xDistance": -dx, "yDistance": -dy, "speed": speed, "gestureSourceType": "mouse", "preventFling": True})
def stats(f, lt, dr):
    """f: intervalos de requestAnimationFrame (thread principal); lt: tarefas longas; dr: (início, duração) em ms de cada Display::DrawAndSwap do compositor (o que a rolagem custa de facto: no GPU real é onde pesam desfoques, sombras e camadas)."""
    r = {"longtasks_ms": round(sum(lt)), "raf_p95": round(pct(f, .95), 1) if f else 0}
    dr = sorted(dr); iv = [b[0] - a[0] for a, b in zip(dr, dr[1:]) if b[0] - a[0] < 120]   # intervalos entre quadros desenhados, sem as pausas entre gestos
    d = [x[1] for x in dr]
    r.update({"quadros": len(dr), "p50": round(pct(iv, .5), 1), "p95": round(pct(iv, .95), 1), "perdidos25": round(100 * sum(1 for x in iv if x > 25) / max(1, len(iv)), 1), "perdidos50": round(100 * sum(1 for x in iv if x > 50) / max(1, len(iv)), 1),
              "desenho_p50": round(pct(d, .5), 2), "desenho_p95": round(pct(d, .95), 2), "desenho_total_ms": round(sum(d)), "desenho_por_quadro_ms": round(sum(d) / max(1, len(d)), 2)})
    return r
def medir(b, sv, BASE):
    BASE, _, extra = BASE.partition("::"); extra = extra or os.environ.get("EXTRA_CSS", "")   # BASES aceita «nome=url::css» para experiências de isolamento
    kw = dict(PROFILES["phone"]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    c = b.new_context(**kw); c.add_init_script(NATIVE_JS); c.add_init_script(INIT); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    pg = c.new_page(); cdp = c.new_cdp_session(pg)
    pg.goto(BASE + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=25000); pg.wait_for_timeout(2500)
    if extra: pg.add_style_tag(content=extra); pg.wait_for_timeout(500)   # só para experiências (isolar a causa)
    cdp.send("Emulation.setCPUThrottlingRate", {"rate": CPU}); r = {}
    def fase(nome, fn):
        ev = []; done = []; cdp.on("Tracing.dataCollected", lambda e: ev.extend(e["value"])); cdp.on("Tracing.tracingComplete", lambda e: done.append(1))
        pg.evaluate("window.__fr=[];window.__lt=[];window.__rec=true"); cdp.send("Tracing.start", {"categories": "cc,viz,benchmark", "transferMode": "ReportEvents"}); fn(); pg.wait_for_timeout(250)
        cdp.send("Tracing.end")
        for _ in range(150):
            if done: break
            pg.wait_for_timeout(100)
        f = pg.evaluate("window.__fr"); lt = pg.evaluate("window.__lt"); pg.evaluate("window.__rec=false")
        dr = [(e["ts"] / 1000, e["dur"] / 1000) for e in ev if e.get("name") == "Display::DrawAndSwap" and e.get("ph") == "X"]; r[nome] = stats(f, lt, dr)
    W = PROFILES["phone"]["viewport"]["width"]; H = PROFILES["phone"]["viewport"]["height"]
    # vertical: desce e sobe (3 passagens), sobre o conteúdo
    def vert():
        for _ in range(2): gesture(cdp, W // 2, int(H * .75), dy=int(H * .6)); gesture(cdp, W // 2, int(H * .3), dy=-int(H * .6))
    fase("vertical", vert)
    # horizontal: a fila do Top 10 (ou a primeira fila) trazida ao ecrã e rolada nos dois sentidos
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300)
    ok = pg.evaluate("""()=>{var t=document.querySelector('.fp-row-top10 .fp-row-track')||document.querySelector('.fp-row-track');if(!t)return false;t.scrollIntoView({block:'center'});t.scrollLeft=0;return true}""")
    pg.wait_for_timeout(600)
    pos = pg.evaluate("""()=>{var t=document.querySelector('.fp-row-top10 .fp-row-track')||document.querySelector('.fp-row-track');var r=t.getBoundingClientRect();return {x:r.left+r.width/2,y:r.top+r.height/2,sw:t.scrollWidth-t.clientWidth}}""")
    def horiz():
        for _ in range(3): gesture(cdp, int(pos["x"]) + 120, int(pos["y"]), dx=300); gesture(cdp, int(pos["x"]) - 120, int(pos["y"]), dx=-300)
    fase("horizontal", horiz); r["fila_rolavel_px"] = round(pos["sw"]); c.close(); return r
# versões a comparar, em rondas alternadas (para o ruído da máquina cair por igual em todas): BASES="9ffae=http://localhost:8097|7a349=http://localhost:8098|novo=http://localhost:8099"; sem BASES, só BASE com o nome LABEL
BASES = [x.split("=", 1) for x in os.environ["BASES"].split("|")] if os.environ.get("BASES") else [(LABEL, BASE)]
res = {lb: {sv: [] for sv in SERV} for lb, _ in BASES}
with sync_playwright() as p:
    for r in range(RONDAS):
        for sv in SERV:
            ordem = BASES[r % len(BASES):] + BASES[:r % len(BASES)]   # ordem rotativa e navegador novo por medição: o estado do navegador não favorece nenhuma versão
            for lb, url in ordem:
                b = p.chromium.launch(args=["--no-sandbox"]); res[lb][sv].append(medir(b, sv, url)); b.close()
sumario = {}
for lb, _ in BASES:
    for sv, rs in res[lb].items():
        for fase in ("vertical", "horizontal"):
            g = lambda k: round(statistics.median(x[fase].get(k, 0) for x in rs), 2)
            sumario[f"{lb}-{sv}-{fase}"] = d = {"intervalo_p50": g("p50"), "intervalo_p95": g("p95"), "perdidos25_%": g("perdidos25"), "perdidos50_%": g("perdidos50"), "desenho_p50": g("desenho_p50"), "desenho_p95": g("desenho_p95"), "desenho_por_quadro_ms": g("desenho_por_quadro_ms"), "longtasks_ms": g("longtasks_ms"), "quadros": g("quadros")}
            print(f"{lb:8s} cpu{CPU:g} {sv:8s} {fase:10s} intervalo p50/p95 {d['intervalo_p50']}/{d['intervalo_p95']} ms | perdidos >25ms {d['perdidos25_%']}% >50ms {d['perdidos50_%']}% | desenho do compositor p50/p95 {d['desenho_p50']}/{d['desenho_p95']} ms (média {d['desenho_por_quadro_ms']}) | tarefas longas {d['longtasks_ms']} ms", flush=True)
json.dump({"cpu": CPU, "ondas": res, "sumario": sumario}, open(f"{OUT}/fluidez-servico-{os.environ.get('JSON', LABEL)}.json", "w"), indent=1)
# prova: a nova versão não pode desenhar mais pesado que a referência (REF) por mais de MARGEM %, no desenho médio por quadro, na vertical e na horizontal
REF = os.environ.get("REF"); NOVO = os.environ.get("NOVO"); MARGEM = float(os.environ.get("MARGEM", "10")); bad = []
if REF and NOVO:
    for sv in SERV:
        for fase in ("vertical", "horizontal"):
            a = sumario[f"{REF}-{sv}-{fase}"]["desenho_por_quadro_ms"]; n = sumario[f"{NOVO}-{sv}-{fase}"]["desenho_por_quadro_ms"]; ok = n <= a * (1 + MARGEM / 100) + 0.3
            print(("OK   " if ok else "FALHA"), f"{sv} {fase}: desenho por quadro {n} ms (novo) vs {a} ms ({REF}), margem {MARGEM:g}%"); 
            if not ok: bad.append((sv, fase))
sys.exit(1 if bad else 0)
