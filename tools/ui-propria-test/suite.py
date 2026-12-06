"""Provas da UI própria (etapa 1): Chromium e WebKit, celular e Mac, com api.strem.io e addons simulados.
Uso: ENGINE=chromium|webkit OUT=/tmp/out python3 suite.py   (serve BASE, por omissão http://localhost:8099)"""
import json, os, sys, statistics
from playwright.sync_api import sync_playwright
from common import *

ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/out"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
results = []
def check(name, ok, info=""):
    results.append({"nome": name, "ok": bool(ok), "info": str(info)[:300]}); print(("OK   " if ok else "FALHA"), name, str(info)[:200], flush=True)

def norm(call):
    """normaliza a chamada à ponte nativa para comparar app atual e UI nova (metaBase sem /manifest.json)"""
    a = list(call["a"])
    try:
        x = json.loads(a[5]); x["metaBase"] = (x.get("metaBase") or "").replace("/manifest.json", ""); a[5] = x
    except Exception: pass
    return [call["m"]] + a

def first_source(page, prefix):
    page.click(f".{prefix}-d-play"); page.wait_for_selector(".fp-fs-card" if prefix == "fp" else f".{prefix}-src-row", timeout=15000); page.wait_for_timeout(500)
    page.click(".fp-fs-card" if prefix == "fp" else f".{prefix}-src-row")
    page.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
    return page.evaluate("window.__native[0]")

def run(b, prof):
    tag = f"{ENGINE}-{prof}"
    # --- login na UI nova ---
    ctx, st = new_ctx(b, prof); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html#/login"); pg.wait_for_selector(".fp-intro-input", timeout=15000); pg.wait_for_timeout(500)
    pg.screenshot(path=f"{OUT}/{tag}-login.png")
    pg.fill("input[type=email]", "tester@example.com"); pg.fill("input[type=password]", "errada"); pg.click(".fp-intro-btn")
    pg.wait_for_selector(".fp-toast", timeout=8000); check(f"{tag} login: erro com palavra-passe errada", True)
    pg.fill("input[type=password]", "certa"); pg.click(".fp-intro-btn")
    pg.wait_for_selector(".fp-nv-sec, .fp-nv-row", timeout=15000); pg.wait_for_timeout(1500)
    check(f"{tag} login: entra e mostra a Início", st.logins >= 2)
    pg.screenshot(path=f"{OUT}/{tag}-inicio.png")
    pg.reload(); pg.wait_for_selector(".fp-nv-sec, .fp-nv-row", timeout=15000)
    check(f"{tag} sessão mantida após recarregar", True)
    rows = pg.locator(".fp-nv-sec").count(); check(f"{tag} Início tem fiadas", rows >= 2, rows)
    check(f"{tag} Início tem Continuar a ver", "Continuar a ver" in pg.inner_text("body"))
    check(f"{tag} 0 erros na consola (login e Início)", not errs, errs[:3]); ctx.close()

    # --- filme: fontes e hand-off, comparado com a app atual ---
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play", timeout=15000); pg.wait_for_timeout(1500)
    pg.screenshot(path=f"{OUT}/{tag}-filme.png")
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=15000); pg.wait_for_timeout(600)
    n = pg.locator(".fp-fs-card").count(); check(f"{tag} filme: fontes listadas", n >= 3, n)
    pg.screenshot(path=f"{OUT}/{tag}-fontes.png")
    pg.click(".fp-fs-card"); pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
    new_call = pg.evaluate("window.__native[0]")
    check(f"{tag} filme: abre o player nativo", new_call["m"] in ("playSession", "playSessionX"), new_call["a"][0])
    # progresso
    pg.evaluate("window.gfNativeProgress(5400000, 10140000, false, %s, 'tt0816692')" % json.dumps(new_call["a"][0])); pg.wait_for_timeout(1500)
    saved = [c for c in st.puts if c.get("_id") == "tt0816692"]
    check(f"{tag} progresso gravado na biblioteca", saved and saved[-1]["state"]["timeOffset"] == 5400000, saved[-1]["state"]["timeOffset"] if saved else "nada")
    check(f"{tag} 0 erros na consola (filme)", not errs, errs[:3]); ctx.close()

    ctx, st = new_ctx(b, prof); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    old_login(pg, st); pg.goto(BASE + "/index.html?ui=off"); pg.wait_for_selector("[data-service]", timeout=30000); pg.wait_for_timeout(1000)
    pg.evaluate("location.hash='#/detail/movie/tt0816692'"); pg.wait_for_selector(".gf-d-play", timeout=30000); pg.wait_for_timeout(1500)
    pg.click(".gf-d-play"); pg.wait_for_selector(".gf-src-row", timeout=15000); pg.wait_for_timeout(600)
    pg.click(".gf-src-row"); pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
    old_call = pg.evaluate("window.__native[0]"); ctx.close()
    a, o = norm(new_call), norm(old_call)
    # a hora de início pode diferir só se a biblioteca diferir; aqui é a mesma
    check(f"{tag} play: carga igual à da app atual (mesma fonte)", a == o, "" if a == o else json.dumps({"nova": a, "atual": o})[:600])

    # --- série ---
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html#/detail/series/tt0944947"); pg.wait_for_selector(".fp-d-ep", timeout=15000); pg.wait_for_timeout(1500)
    pg.screenshot(path=f"{OUT}/{tag}-serie.png")
    eps = pg.locator(".fp-d-ep").count(); check(f"{tag} série: episódios listados", eps >= 2, eps)
    pg.click(".fp-d-ep >> nth=1"); pg.wait_for_selector(".fp-fs-card", timeout=15000)
    pg.click(".fp-fs-card"); pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
    c = pg.evaluate("window.__native[0]"); check(f"{tag} série: play do episódio escolhido", c["a"][3].startswith("tt0944947:"), c["a"][3])
    check(f"{tag} 0 erros na consola (série)", not errs, errs[:3]); ctx.close()

def tti(b, prof):
    """tempo até a Início ter capas visíveis: UI nova contra app atual (mediana de 5)"""
    new_t, old_t = [], []
    for _ in range(5):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page()
        pg.goto(BASE + "/ui/index.html", wait_until="commit"); pg.wait_for_selector(".fp-nv-row img, .fp-nv-sec img", timeout=20000, state="attached")
        new_t.append(pg.evaluate("performance.now()")); ctx.close()
        ctx, st = new_ctx(b, prof); pg = ctx.new_page(); old_login(pg, st)
        pg.goto(BASE + "/index.html?ui=off", wait_until="commit"); pg.wait_for_selector("[data-service]", timeout=30000, state="attached")
        old_t.append(pg.evaluate("performance.now()")); ctx.close()
    return statistics.median(new_t), statistics.median(old_t)

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in ("phone", "mac"):
        try: run(b, prof)
        except Exception as e: check(f"{ENGINE}-{prof} execução completa", False, repr(e))
    try:
        n, o = tti(b, "phone"); check(f"{ENGINE} tempo até a Início aparecer: nova {n:.0f} ms, atual {o:.0f} ms", n <= o * 1.1, f"nova={n:.0f} atual={o:.0f}")
    except Exception as e: check(f"{ENGINE} tempo da Início", False, repr(e))
    b.close()
json.dump(results, open(f"{OUT}/resultado-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
sys.exit(0 if all(r["ok"] for r in results) else 1)
