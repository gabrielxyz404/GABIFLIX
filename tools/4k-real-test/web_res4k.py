"""4K de verdade na UI web (telemóvel e Mac): a janela de fontes e as etiquetas da ficha, com nomes REAIS de fontes (tools/fontes-fixtures/res4k.json) servidos por um addon de mentira.
 - a fila "4K (ampliado)" vem entre o "4K" nativo e o "1080p"; o cartão nativo é o da "Tocar a melhor"; Real-Debrid e TorBox à frente (só eles tocam)
 - etiquetas da ficha: "4K" só com 4K de verdade; só ampliado diz "4K (ampliado)" e o HDR dessa fonte não conta
 - o leitor nativo avisa a página (window.gfNot4k): a fonte que dizia 4K e não era volta como "não é 4K" na qualidade medida, e a memória sobrevive a recarregar a página
 - o que a página manda ao leitor: a chave (nome do ficheiro + tamanho, sem endereços) e se a fonte dizia 4K
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 web_res4k.py   (só dados inventados; nenhum endereço de addon real)"""
import json, os, sys, re
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "ui-propria-test"))
import ficha_mac as fm
from ficha_mac import check, ctx_for, results, MOVIE
import fontes_mock as fmk
from playwright.sync_api import sync_playwright

OUT, ENGINE = fm.OUT, fm.ENGINE
FX = json.load(open(os.path.join(HERE, "..", "fontes-fixtures", "res4k.json"), encoding="utf-8"))
BY = {s["id"]: s for s in FX["streams"]}
fm.PROFILES["phone390"] = dict(fm.PROFILES["phone"], viewport={"width": 390, "height": 844})
PROFS = {"phone": "phone", "mac1440": "mac"}
STREAMS = []   # o que o addon de mentira devolve agora

def set_streams(ids):
    global STREAMS
    STREAMS = [BY[i] for i in ids]

def streams_of(addon):
    if addon != "Torrentio": return []
    out = []
    for s in STREAMS:
        out.append({"name": s["name"], "title": s["title"], "url": fmk.url_of(s["id"]), "behaviorHints": {"filename": s["id"] + ".mkv"} if False else {}})
    return out
fmk.streams_of = streams_of

def labels(pg):
    return pg.evaluate("[...document.querySelectorAll('.fp-fs-group')].filter(g=>g.querySelector('.fp-fs-card')).map(g=>[g.querySelector('.fp-fs-glabel').textContent,[...g.querySelectorAll('.fp-fs-card')].map(c=>c.querySelector('.fp-fs-kind').textContent+'|'+c.querySelector('.fp-fs-meta').textContent)])")

def badges(pg):
    return pg.evaluate("[...document.querySelectorAll('.fp-dm-badges span, .fp-dp-chips span, .fp-dp-chip')].map(x=>x.textContent.trim()).filter(Boolean)")

def new_page(b, prof, errs):
    def prep(ctx, st): fmk.install_addons(st)
    ctx, st = ctx_for(b, prof, prep, lib=[])
    pg = ctx.new_page()
    pg.on("pageerror", lambda e: errs.append("pageerror: " + str(e)[:200]))
    pg.on("console", lambda m: errs.append("console: " + m.text[:200]) if m.type == "error" and "Failed to load resource" not in m.text and "net::ERR" not in m.text else None)
    return ctx, pg

def open_detail(pg, mock):
    mock.reset(("Torrentio", "TorrentsDB", "Comet"))
    pg.goto(fm.BASE + "/ui/index.html#/detail/movie/" + MOVIE); pg.wait_for_selector(".fp-d-play", timeout=20000)
    pg.wait_for_timeout(1800)

def open_sheet(pg, n):
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=20000)
    pg.wait_for_function("(n)=>document.querySelectorAll('.fp-fs-card').length===n", arg=n, timeout=15000); pg.wait_for_timeout(900)

def run():
    mock = fmk.Mock()
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for tag, prof in PROFS.items():
            t = f"{ENGINE} {tag}"; errs = []
            # ======= 1. nativo + ampliado + 1080p: as filas e a melhor =======
            set_streams(["native-web-dl", "real-steel-upscaled", "ai-upscale", "real-steel-1080", "native-4k-text"])
            ctx, pg = new_page(b, prof, errs); open_detail(pg, mock)
            bd = badges(pg)
            check(f"{t}: ficha com 4K nativo: etiqueta '4K' (e nunca '4K (ampliado)' ao lado)", "4K" in bd and "4K (ampliado)" not in bd, bd)
            open_sheet(pg, 5)
            g = labels(pg); names = [x[0] for x in g]
            check(f"{t}: filas por ordem: 4K, 4K (ampliado), 1080p", names == ["4K", "4K (ampliado)", "1080p"], names)
            check(f"{t}: 4K nativo tem 2 cartões, ampliado 2, 1080p 1", [len(x[1]) for x in g] == [2, 2, 1], g)
            pg.screenshot(path=f"{OUT}/{tag}-1-filas.png")
            pg.click("[data-fp=best]"); pg.wait_for_timeout(500)
            c = pg.evaluate("window.__native||[]")
            url = c[-1]["a"][0] if c else ""
            check(f"{t}: 'Tocar a melhor' toca o 4K nativo (o ampliado não passa à frente)", url.endswith("native-web-dl.mkv") or url.endswith("native-4k-text.mkv"), url)
            x = json.loads(c[-1]["a"][5]) if c and len(c[-1]["a"]) > 5 and c[-1]["a"][5] else {}
            check(f"{t}: a página manda ao leitor a chave da fonte (nome do ficheiro + tamanho) e que dizia 4K, sem endereços", re.match(r"^[a-z0-9]+\|\d+$", x.get("srcKey", "")) and x.get("srcClaim4k") == 1 and "http" not in x.get("srcKey", ""), x.get("srcKey"))
            ctx.close()
            # ======= 2. só ampliado + 1080p: "4K (ampliado)" e o HDR dele não conta =======
            set_streams(["real-steel-upscaled", "ai-upscale", "real-steel-1080"])
            ctx, pg = new_page(b, prof, errs); open_detail(pg, mock)
            bd = badges(pg)
            check(f"{t}: ficha só com 4K ampliado: etiqueta '4K (ampliado)', sem 4K, sem HDR nem Dolby Vision", "4K (ampliado)" in bd and "4K" not in bd and "HDR" not in bd and "Dolby Vision" not in bd, bd)
            pg.screenshot(path=f"{OUT}/{tag}-2-ficha-ampliado.png")
            open_sheet(pg, 3)
            g = labels(pg)
            check(f"{t}: o 4K ampliado fica à frente do 1080p, e não se esconde", [x[0] for x in g] == ["4K (ampliado)", "1080p"], g)
            pg.click("[data-fp=best]"); pg.wait_for_timeout(400)
            c = pg.evaluate("window.__native||[]"); url = c[-1]["a"][0] if c else ""
            check(f"{t}: sem 4K nativo, a melhor é a de 4K (ampliado) (prioridade 4K, depois 1080p)", url.endswith("real-steel-upscaled.mkv") or url.endswith("ai-upscale.mkv"), url)
            ctx.close()
            # ======= 3. o leitor mediu: não é 4K (e sobrevive a recarregar) =======
            set_streams(["native-web-dl", "real-steel-1080", "native-4k-text"])
            ctx, pg = new_page(b, prof, errs); open_detail(pg, mock)
            key = pg.evaluate("(t)=>FP.sources.res.key('', t, 0)", BY["native-web-dl"]["title"])
            pg.evaluate("(k)=>window.gfNot4k([[k, 1080]])", key)
            pg.reload(); pg.wait_for_selector(".fp-d-play", timeout=20000); pg.wait_for_timeout(1800)
            open_sheet(pg, 3)
            g = labels(pg)
            check(f"{t}: depois de medida, a fonte volta no 1080p e diz 'não é 4K'", [x[0] for x in g] == ["4K", "1080p"] and any("não é 4K" in c for c in g[1][1]) and not any("não é 4K" in c for c in g[0][1]), g)
            pg.screenshot(path=f"{OUT}/{tag}-3-nao-e-4k.png")
            bd = badges(pg)
            check(f"{t}: a ficha continua a dizer '4K' (há outra fonte nativa) e o HDR/DV da medida não conta", "4K" in bd and "Dolby Vision" not in bd, bd)
            ctx.close()
            # ======= 4. tudo medido: nenhuma fonte 4K =======
            ctx, pg = new_page(b, prof, errs); open_detail(pg, mock)
            k2 = pg.evaluate("(t)=>FP.sources.res.key('', t, 0)", BY["native-4k-text"]["title"])
            pg.evaluate("(a)=>window.gfNot4k(a)", [[key, 1080], [k2, 720]])
            pg.reload(); pg.wait_for_selector(".fp-d-play", timeout=20000); pg.wait_for_timeout(1800)
            bd = badges(pg)
            check(f"{t}: com as duas medidas já não há '4K' na ficha", "4K" not in bd and "4K (ampliado)" not in bd, bd)
            open_sheet(pg, 3)
            g = labels(pg)
            check(f"{t}: filas pela qualidade medida (1080p e 720p)", [x[0] for x in g] == ["1080p", "720p"], g)
            ctx.close()
            check(f"{t}: sem erros na consola", not errs, errs[:3])
        mock.close(); b.close()
    json.dump(results, open(f"{OUT}/web-res4k-{ENGINE}.json", "w"), indent=1, ensure_ascii=False)
    bad = [r for r in results if not r["ok"]]
    print(f"\n{len(results) - len(bad)} OK, {len(bad)} FALHAS"); sys.exit(1 if bad else 0)

run()
