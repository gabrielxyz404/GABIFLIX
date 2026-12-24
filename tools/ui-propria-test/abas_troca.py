"""Troca de abas (Tudo/Início · Filmes · Séries) numa página de serviço do Mac e do telemóvel: mede o tempo desde o clique até a grelha estar pintada e estável,
as tarefas longas (PerformanceObserver) e os nós criados. Só regista (sem limiares); falha apenas se a grelha não aparecer, se a rolagem/página ficar vazia ou houver erros.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 ROUNDS=4 SERVICES=netflix,disney python3 abas_troca.py"""
import json, os, statistics, sys
from playwright.sync_api import sync_playwright
import common
from common import PROFILES, NATIVE_JS, collect_errors
import mocks
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/abas"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); ROUNDS = int(os.environ.get("ROUNDS", "4"))
SERVICES = os.environ.get("SERVICES", "netflix").split(","); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:240], flush=True)

PROBE = """() => { window.__lt = []; window.__laf = [];
  try { new PerformanceObserver(l => l.getEntries().forEach(e => window.__lt.push(Math.round(e.duration)))).observe({type: 'longtask', buffered: false}); } catch (e) {}
  try { new PerformanceObserver(l => l.getEntries().forEach(e => window.__laf.push(Math.round(e.duration)))).observe({type: 'long-animation-frame', buffered: false}); } catch (e) {} }"""
# clique -> a grelha existe (1.ª pintura) -> estável: 4 quadros seguidos sem mudar o n.º de nós e com as capas visíveis prontas (ou sem imagem)
CLICK = """(label) => new Promise(res => {
  const btn = [...document.querySelectorAll('.fp-ctab')].find(b => b.textContent.trim() === label);
  const n0 = document.getElementsByTagName('*').length, t0 = performance.now(); window.__lt.length = 0; window.__laf.length = 0;
  const frames = []; let last = t0, firstGrid = null, stable = 0, prev = -1, tStable = null;
  btn.click(); const tClick = performance.now() - t0;
  const vis = () => { const ps = [...document.querySelectorAll('.fp-poster-grid .fp-poster, .fp-grid .fp-card')].filter(p => { const r = p.getBoundingClientRect(); return r.bottom > 0 && r.top < innerHeight; }); return ps; };
  function tick(t0_) {
    const t = performance.now();
    frames.push(Math.round(t - last)); last = t;
    const ps = vis(); const n = document.getElementsByTagName('*').length;
    if (ps.length && firstGrid === null) firstGrid = t - t0;
    const ready = ps.length > 0 && ps.every(p => p.classList.contains('img-ready') || p.classList.contains('no-img') || !p.querySelector('img'));
    if (ready && n === prev) { if (!stable) tStable = t - t0; stable++; } else { stable = 0; tStable = null; } prev = n;
    if ((stable >= 4 && t - t0 > 1400) || t - t0 > 6000) { setTimeout(() => res({tClick: Math.round(tClick), firstGrid: firstGrid === null ? null : Math.round(firstGrid), stable: tStable === null ? null : Math.round(tStable), lafSum: window.__laf.reduce((a, b) => a + b, 0), lafN: window.__laf.length, nodesAdded: n - n0, posters: document.querySelectorAll('.fp-poster').length,
        lt: window.__lt.slice(), laf: window.__laf.slice(), maxFrame: Math.max(...frames), frames: frames.length, ready}), 0); return; }
    requestAnimationFrame(tick);
  }
  requestAnimationFrame(tick);
})"""

def run(b, prof, w, h, sv, cpu, base, tag):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    c = b.new_context(**kw); c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    pg = c.new_page(); errs = []; collect_errors(pg, errs)
    if cpu > 1 and ENGINE == "chromium":
        cd = c.new_cdp_session(pg); cd.send("Emulation.setCPUThrottlingRate", {"rate": cpu})
    pg.goto(base + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-ctab", timeout=25000); pg.wait_for_timeout(2500)
    pg.evaluate(PROBE)
    seq = ["Filmes", "Séries"] * ROUNDS * 3
    out = []
    for lab in seq:
        if not pg.query_selector(f".fp-ctab:text-is('{lab}')"): continue
        if pg.evaluate("(l) => [...document.querySelectorAll('.fp-ctab')].find(b => b.textContent.trim() === l).classList.contains('is-active')", lab): continue
        r = pg.evaluate(CLICK, lab); r["aba"] = lab; out.append(r); pg.wait_for_timeout(300)
    ok_grid = all(r["firstGrid"] is not None for r in out if r["aba"] != "Início")
    st = pg.evaluate("({y: scrollY, sx: document.documentElement.scrollWidth - innerWidth, n: document.querySelectorAll('.fp-poster').length})")
    pg.screenshot(path=f"{OUT}/{prof}-{sv}-{cpu}x-{tag}-fim.png")
    c.close()
    return out, ok_grid, st, errs

def med(v): return round(statistics.median(v)) if v else None
summary = {}
with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw)
    versoes = [("depois", BASE)] + ([("antes", os.environ["BASE_OLD"])] if os.environ.get("BASE_OLD") else [])   # antes = a main (BASE_OLD), depois = o ramo
    for prof, w, h in [("mac", 1440, 900), ("phone", 412, 915)]:
        for cpu in ([1, 4] if ENGINE == "chromium" else [1]):
            for sv in SERVICES:
                for tag, base in versoes:
                    out, ok_grid, st, errs = run(b, prof, w, h, sv, cpu, base, tag)
                    for lab in ("Filmes", "Séries"):
                        rr = [r for r in out if r["aba"] == lab]
                        if not rr: continue
                        s = dict(n=len(rr), firstGrid=med([r["firstGrid"] for r in rr if r["firstGrid"] is not None]), stable=med([r["stable"] for r in rr if r["stable"] is not None]), lafSum=med([r["lafSum"] for r in rr]), lafN=med([r["lafN"] for r in rr]), click=med([r["tClick"] for r in rr]),
                                 nodes=med([r["nodesAdded"] for r in rr]), posters=med([r["posters"] for r in rr]), longtasks=sum(len(r["lt"]) for r in rr), ltMax=max([max(r["lt"] or [0]) for r in rr]),
                                 lafMax=max([max(r["laf"] or [0]) for r in rr]), maxFrame=max(r["maxFrame"] for r in rr))
                        summary[f"{tag}/{prof}/{cpu}x/{sv}/{lab}"] = s
                        print("MEDIDA", ENGINE, tag, prof, f"cpu{cpu}x", sv, lab, json.dumps(s, ensure_ascii=False), flush=True)
                    check(f"{tag} {prof} {sv} cpu{cpu}x: a grelha aparece em todas as trocas", ok_grid, [r["firstGrid"] for r in out])
                    check(f"{tag} {prof} {sv} cpu{cpu}x: sem rolagem lateral e sem erros", st["sx"] <= 0 and not errs, [st, errs[:2]])
    b.close()
json.dump(summary, open(f"{OUT}/abas.json", "w"), ensure_ascii=False, indent=1)
print("RESUMO", sum(res), "/", len(res)); sys.exit(0 if all(res) else 1)
