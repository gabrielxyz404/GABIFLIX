"""Tempo até à Início utilizável, a frio, abrindo a raiz do site (como fazem as apps instaladas) e abrindo ui/ diretamente: antes (BASE_OLD = main) x depois (BASE).
"Utilizável" = os serviços da Início desenhados (.fp-nv-svc) e as letras (Outfit e PlusJakartaSans) carregadas; mede-se também a imagem do destaque.
Os tempos contam desde o pedido da raiz, por isso incluem o desvio da raiz para ui/. Só dados inventados (mocks).
Chromium: rede simulada (80 ms de ida e volta, 12 Mbit/s) e CPU mais lento (telemóvel 4x, Mac 2x); conta pedidos, kB e pedidos à app antiga (9f991f0e..., gabiflix/).
WebKit: o Playwright não limita a rede nem o CPU; os tempos são os da máquina (servem para comparar o antes com o depois, não para os números absolutos).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 ROUNDS=5 python3 abertura_medir.py"""
import json, os, statistics, sys, time
import fluidez  # troca o gerador de imagens simuladas por um barato (a medição não é dominada por ele)
import ficha_mac as fm
from ficha_mac import ctx_for
from playwright.sync_api import sync_playwright

ENGINE, OUT, BASE, OLD, ROUNDS = fm.ENGINE, fm.OUT, fm.BASE, os.environ.get("BASE_OLD", ""), int(os.environ.get("ROUNDS", "5"))
PROFS = {"phone412": ("phone", 4), "mac1440": ("mac", 2), "mac1280": ("mac1280", 2)}
READY = "document.fonts.status==='loaded' && document.fonts.check('14px PlusJakartaSans') && document.fonts.check('700 14px Outfit')"
HERO = "(function(){var i=document.querySelector('.fp-nv-img img');return !!(i&&i.complete&&i.naturalWidth>0)})()"

def one(b, base, prof, cpu, entry):
    ctx, st = ctx_for(b, prof); pg = ctx.new_page(); tot = {"n": 0, "b": 0, "antiga": 0}; cdp = None
    if ENGINE == "chromium":
        cdp = ctx.new_cdp_session(pg); cdp.send("Network.enable")
        cdp.send("Network.emulateNetworkConditions", {"offline": False, "latency": 80, "downloadThroughput": 12e6 / 8, "uploadThroughput": 4e6 / 8})
        cdp.send("Emulation.setCPUThrottlingRate", {"rate": cpu})
        def fin(e): tot["b"] += e.get("encodedDataLength", 0)
        def req(e):
            tot["n"] += 1; u = e["request"]["url"]
            if "9f991f0e" in u or "/gabiflix/" in u or "/images/splash/" in u: tot["antiga"] += 1
        cdp.on("Network.loadingFinished", fin); cdp.on("Network.requestWillBeSent", req)
    else:
        pg.on("request", lambda r: tot.__setitem__("n", tot["n"] + 1))
    t0 = time.time()
    pg.goto(base + entry + "#/", wait_until="commit")
    pg.wait_for_selector(".fp-nv-svc", state="attached", timeout=60000); t_svc = time.time() - t0
    pg.wait_for_function(READY, timeout=60000); t_font = time.time() - t0
    pg.wait_for_function(HERO, timeout=60000); t_hero = time.time() - t0
    pg.wait_for_timeout(600)
    r = {"servicos_ms": round(t_svc * 1000), "utilizavel_ms": round(t_font * 1000), "destaque_ms": round(t_hero * 1000), "pedidos": tot["n"], "kB": round(tot["b"] / 1024), "pedidos_app_antiga": tot["antiga"], "caminho_final": pg.evaluate("location.pathname")}
    ctx.close(); return r

def main():
    out = {}; amostras = {}
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        for pk, (prof, cpu) in PROFS.items():
            # rondas alternadas (antes e depois lado a lado em cada ronda): o ruído da máquina atinge os dois por igual
            for _ in range(ROUNDS):
                for nome, base in (("antes", OLD), ("depois", BASE)):
                    if not base: continue
                    for ent in ("/index.html", "/ui/index.html"):
                        amostras.setdefault(f"{pk} {nome} {'raiz' if ent == '/index.html' else 'ui/'}", []).append(one(b, base, prof, cpu, ent))
        b.close()
    for k, rs in amostras.items():
        med = {c: round(statistics.median([r[c] for r in rs])) for c in rs[0] if c != "caminho_final"}
        med["caminho_final"] = rs[0]["caminho_final"]; med["amostras_utilizavel_ms"] = sorted(r["utilizavel_ms"] for r in rs)
        out[k] = med; print(f"{ENGINE} {k:24}", med, flush=True)
    json.dump(out, open(f"{OUT}/abertura-{ENGINE}.json", "w"), indent=1, ensure_ascii=False)

if __name__ == "__main__": main()
