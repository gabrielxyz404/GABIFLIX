"""Rolagem da Início das apps: a de agora (main, BASE_OLD) contra a nova (BASE), em rondas alternadas, no Chromium (telemóvel com CPU 4x mais lento; Mac normal). Mesmas imagens baratas e a mesma conta simulada nas duas.
Mede, com a página parada, o destaque a rodar (um ciclo de 9 s: o carrossel só pode usar transform e opacity) e, a rolar, a vertical (vai e volta por todo o comprimento da página, 3 gestos de 500 px para baixo e 3 para cima)
e a horizontal da fila de serviços (3 gestos): quadros (p50, p95, máximo, % acima de 25 ms), tarefas longas e trabalho de estilo/disposição. Mais o tamanho da página (para ver se rola o mesmo) e o que se descarregou.
Uso: ENGINE=chromium OUT=/tmp/flu BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 ROUNDS=3 python3 inicio_fluidez.py   -> tabela em Markdown (mediana das rondas) e inicio-fluidez.json"""
import json, os, statistics, sys
from playwright.sync_api import sync_playwright
import fluidez as F
from common import new_ctx, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/inicio-fluidez"); os.makedirs(OUT, exist_ok=True)
NEW = os.environ.get("BASE", "http://localhost:8099"); OLD = os.environ.get("BASE_OLD", "http://localhost:8098"); ROUNDS = int(os.environ.get("ROUNDS", "3"))
READY = "(function(){var i=document.querySelector('.fp-ini-bg, .fp-nv-img img');return !!i&&i.complete&&i.naturalWidth>0&&!!document.querySelector('.fp-ini-svc, .fp-nv-svc')})()"

def measure(b, base, prof, h=None):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(F.AUTH); ctx.add_init_script(F.INIT)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); cdp = ctx.new_cdp_session(pg); cdp.send("Performance.enable"); net = F.Net(cdp)
    if F.CPU[prof] > 1: cdp.send("Emulation.setCPUThrottlingRate", {"rate": F.CPU[prof]})
    if h: pg.set_viewport_size({"width": pg.viewport_size["width"], "height": h})   # janela baixa: a página tem de rolar nas duas
    touch = prof == "phone"; vp = pg.viewport_size; net.reset()
    pg.goto(base + "/ui/index.html#/"); pg.wait_for_function(READY, timeout=40000); pg.wait_for_timeout(2500)
    r = {"rede": net.snap()["kB"].get("total", 0)}
    r["pagina_px"] = pg.evaluate("document.documentElement.scrollHeight"); r["rolavel_px"] = pg.evaluate("document.documentElement.scrollHeight - innerHeight")
    # 1. parada: o destaque roda (9 s)
    pg.evaluate("window.__fr=[];window.__rec=true"); m0 = F.metrics(cdp); t0 = pg.evaluate("performance.now()"); pg.wait_for_timeout(9000); pg.evaluate("window.__rec=false")
    v = F.frames(pg); v.update(F.lt_since(pg, t0)); v["trabalho"] = F.mdiff(m0, F.metrics(cdp)); r["parada_9s"] = v
    # 2. vertical: para baixo e para cima, dentro do que a página deixa rolar
    room = max(0, r["rolavel_px"]); step = max(100, min(500, room // 3 or 100)) if room else 0
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(400)
    if step:
        pg.evaluate("window.__fr=[];window.__rec=true"); m0 = F.metrics(cdp); t0 = pg.evaluate("performance.now()")
        for _ in range(3): F.gesture(cdp, vp["width"] // 2, vp["height"] // 2, dy=step, touch=touch)
        for _ in range(3): F.gesture(cdp, vp["width"] // 2, vp["height"] // 2, dy=-step, touch=touch)
        pg.evaluate("window.__rec=false"); v = F.frames(pg); v.update(F.lt_since(pg, t0)); v["trabalho"] = F.mdiff(m0, F.metrics(cdp)); r["vertical"] = v
    # 3. horizontal: a fila de serviços
    sel = ".fp-ini-svcs, .fp-nv-svcs"
    rr = pg.evaluate("(function(s){var e=document.querySelector(s);if(!e)return null;e.scrollIntoView({block:'center'});var b=e.getBoundingClientRect();return [b.left+b.width/2,b.top+b.height/2,e.scrollWidth-e.clientWidth]})(%r)" % sel)
    if rr and rr[2] > 50:
        pg.wait_for_timeout(300); pg.evaluate("window.__fr=[];window.__rec=true"); t1 = pg.evaluate("performance.now()"); m1 = F.metrics(cdp)
        for _ in range(3): F.gesture(cdp, rr[0], rr[1], dx=min(400, rr[2] // 3), touch=touch)
        pg.evaluate("window.__rec=false"); h = F.frames(pg); h.update(F.lt_since(pg, t1)); h["trabalho"] = F.mdiff(m1, F.metrics(cdp)); r["horizontal"] = h
    r["erros"] = len(errs); ctx.close(); return r

def flat(d, p=""):
    o = {}
    for k, v in d.items():
        kk = f"{p}.{k}" if p else k
        if isinstance(v, dict): o.update(flat(v, kk))
        elif isinstance(v, (int, float)) and not isinstance(v, bool): o[kk] = v
    return o

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(); runs = {}
    for prof, h in (("phone", None), ("phone", 640), ("mac", None), ("mac", 600)):
        for rd in range(ROUNDS):
            for label, base in (("antes", OLD), ("depois", NEW)):
                try: runs.setdefault((prof + (str(h) if h else ""), label), []).append(flat(measure(b, base, prof, h)))
                except Exception as e: print("falhou", prof, label, rd, str(e)[:150], flush=True)
    b.close()
out = {}; lines = [f"# Início das apps: main (antes) x nova (depois), mediana de {ROUNDS} rondas, {ENGINE}\n"]
for prof in ("phone", "phone640", "mac", "mac600"):
    a, d = runs.get((prof, "antes"), []), runs.get((prof, "depois"), [])
    if not a or not d: continue
    med = lambda rs: {k: statistics.median([x[k] for x in rs if k in x]) for k in sorted({k for x in rs for k in x})}
    A, D = med(a), med(d); out[prof] = {"antes": A, "depois": D}
    lines.append(f"\n## {dict(phone='telemóvel 412x915 (CPU 4x mais lento)', phone640='telemóvel com a janela baixa, 412x640 (CPU 4x), para a página rolar nas duas', mac='Mac 1440x900', mac600='Mac com a janela baixa, 1440x600')[prof]}\n\n| métrica | antes | depois | variação |\n|---|---:|---:|---:|")
    for k in sorted(set(A) | set(D)):
        if "trabalho.Nodes" in k or "JSEvent" in k: continue
        x, y = A.get(k), D.get(k)
        ch = "" if x is None or y is None else ("" if x == 0 and y == 0 else ("novo" if x == 0 else f"{(y - x) / abs(x) * 100:+.0f}%"))
        lines.append(f"| {k} | {x if x is not None else ''} | {y if y is not None else ''} | {ch} |")
json.dump(out, open(f"{OUT}/inicio-fluidez.json", "w"), indent=1); open(f"{OUT}/inicio-fluidez.md", "w").write("\n".join(lines)); print("\n".join(lines))
