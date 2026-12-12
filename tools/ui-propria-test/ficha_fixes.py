"""Provas das três correções da ficha, parte web (ficha larga no Mac e no navegador, telemóvel só observado):
 1. Visto: visto = um só ✓ verde; por ver = só a palavra "Visto", sem ✓ nem ícone. O telemóvel não muda (relata o que mostra).
 2. Semelhantes: pede o catálogo de TODOS os géneros do título e ordena por semelhança (géneros, ano, realizador/elenco, nota); mede o tempo até a fila aparecer.
 3. Géneros em português na ficha ("Action, Sci-Fi, Thriller" -> "Ação, Ficção científica, Suspense").
Uso: ENGINE=chromium OUT=/tmp/out BASE=http://localhost:8099 python3 ficha_fixes.py. Só dados inventados."""
import json, os, re, sys, time
import ficha_mac as fm
from ficha_mac import check, ctx_for, go, results, MOVIE, mocks, WIDE
from playwright.sync_api import sync_playwright

OUT, BASE, ENGINE = fm.OUT, fm.BASE, fm.ENGINE
H = {**mocks.CORS, "content-type": "application/json"}

def mm(id_, name, year, rating, genres, poster=True, **kw):
    d = {"id": id_, "type": "movie", "name": name, "releaseInfo": str(year), "imdbRating": str(rating), "genres": genres}
    if poster: d["poster"] = "https://images.metahub.space/poster/medium/%s/img" % id_
    d.update(kw); return d

# Candidatos do Cinemeta de mentira para o Interstellar (2014; Adventure, Drama, Sci-Fi; realizador Christopher Nolan)
POOL = [
    mm("tt9000001", "Drama Muito Popular", 2024, 9.2, ["Drama"]),                                   # nota altíssima, mas só 1 de 3 géneros
    mm("tt9000002", "Aventura Antiga", 1960, 7.0, ["Adventure"]),
    mm("tt9000003", "A Chegada", 2016, 7.9, ["Drama", "Sci-Fi", "Mystery"]),
    mm("tt9000004", "Origem", 2010, 8.8, ["Action", "Adventure", "Sci-Fi"], director=["Christopher Nolan"], cast=["Outro Ator"]),
    mm("tt9000005", "Sob Outra Órbita", 2013, 7.7, ["Adventure", "Drama", "Sci-Fi"]),               # os 3 géneros, ano próximo: 1o
    mm("tt9000006", "Clássico dos Três Géneros", 1977, 8.0, ["Adventure", "Drama", "Sci-Fi"]),       # os 3 géneros, mas muito antigo: 2o
    mm("tt9000007", "Sem Capa", 2014, 8.0, ["Adventure", "Drama", "Sci-Fi"], poster=False),         # fora
    mm("tt9000008", "Uma Série", 2014, 8.0, ["Adventure", "Drama", "Sci-Fi"], type="series"),       # tipo errado: fora
]

def prep_pool(genres_en, log):
    def prep(ctx, st):
        def h(r):
            u = r.request.url
            if r.request.method == "OPTIONS": return r.fallback()
            m = re.match(r".*/catalog/(\w+)/top/genre=([^/]+)\.json", u)
            if m:
                import urllib.parse as up
                g = up.unquote(m.group(2)); log.append((m.group(1), g, time.time()))
                items = [dict(x) for x in POOL if g in x["genres"]] + [mm(MOVIE, "Interstellar", 2014, 8.7, ["Adventure", "Drama", "Sci-Fi"])]
                return r.fulfill(status=200, headers=H, body=json.dumps({"metas": items}))
            m = re.match(r".*/meta/(\w+)/([^/]+)\.json", u)
            if m and genres_en:
                d = mocks.meta(m.group(1), m.group(2)); d["genres"] = genres_en; d["genre"] = genres_en
                d["links"] = [l for l in d["links"] if l["category"] != "Genres"] + [{"name": g, "category": "Genres", "url": "https://example.com/x"} for g in genres_en]
                return r.fulfill(status=200, headers=H, body=json.dumps({"meta": d}))
            r.fallback()
        ctx.route(mocks.CINEMETA + "/**", h)
    return prep

def run():
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE} if fm.EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for wp in ("mac1440", "web1280"):
            prof = WIDE[wp]; t = wp
            # ---------- 1. Visto ----------
            ctx, st = ctx_for(b, prof, fm.no_progress); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play")
            lab = pg.inner_text("[data-fp=seen]").strip()
            check(f"{t} Visto (por ver): só o texto 'Visto', sem ✓ nem ícone", lab == "Visto" and pg.locator("[data-fp=seen] svg").count() == 0 and "✓" not in pg.inner_text("body"), lab)
            pg.locator(".fp-dm-actions").screenshot(path=f"{OUT}/visto-web-{wp}-por-ver.png")
            pg.screenshot(path=f"{OUT}/ficha-web-{wp}-por-ver.png")
            pg.click("[data-fp=seen]"); pg.wait_for_timeout(1500); pg.mouse.move(5, 5)
            lab = pg.inner_text("[data-fp=seen]").strip()
            col = pg.evaluate("getComputedStyle(document.querySelector('[data-fp=seen] svg')).color")
            nchk = pg.locator("[data-fp=seen] svg").count()
            check(f"{t} Visto (visto): um só ✓, verde, e 'Visto' sem ✓ no texto", lab == "Visto" and nchk == 1 and col == "rgb(74, 222, 128)" and "✓" not in pg.inner_text("body"), f"{lab!r} svg={nchk} cor={col}")
            check(f"{t} Visto (visto): o ícone é um visto (check), não um olho", pg.evaluate("document.querySelector('[data-fp=seen] svg path').getAttribute('d')").startswith("M5 12"), pg.evaluate("document.querySelector('[data-fp=seen] svg').innerHTML")[:80])
            pg.locator(".fp-dm-actions").screenshot(path=f"{OUT}/visto-web-{wp}-visto.png")
            pg.screenshot(path=f"{OUT}/ficha-web-{wp}-visto.png")
            pg.click("[data-fp=seen]"); pg.wait_for_timeout(1500)
            check(f"{t} Visto: clicar outra vez volta a 'por ver' (sem ícone)", pg.locator("[data-fp=seen] svg").count() == 0 and pg.inner_text("[data-fp=seen]").strip() == "Visto", pg.inner_text("[data-fp=seen]"))
            ctx.close()
            # ---------- 2 + 3. Semelhantes e géneros ----------
            log = []
            ctx, st = ctx_for(b, prof, prep_pool(["Action", "Sci-Fi", "Thriller"] if False else None, log)); pg = ctx.new_page()
            t0 = time.time(); pg.goto(BASE + "/ui/index.html" + f"#/detail/movie/{MOVIE}")
            pg.wait_for_selector(".fp-dm-title", timeout=20000); t_title = time.time() - t0
            pg.wait_for_selector(".fp-dm-card", timeout=20000); t_rail = time.time() - t0
            pg.wait_for_timeout(2500)
            gs = sorted(g for _, g, _ in log)
            check(f"{t} Semelhantes: pede o catálogo de TODOS os géneros (3), do mesmo tipo, em paralelo", gs == ["Adventure", "Drama", "Sci-Fi"] and all(ty == "movie" for ty, _, _ in log) and (max(x[2] for x in log) - min(x[2] for x in log)) < 2.0, [gs, round(max(x[2] for x in log) - min(x[2] for x in log), 2)])   # em paralelo: os 3 pedidos saem juntos (margem de 2 s: no WebKit do CI, mais lento, 0,5 s dava falhas intermitentes com os mesmos 3 pedidos certos)
            names = pg.eval_on_selector_all(".fp-dm-card", "e=>e.map(x=>x.getAttribute('aria-label'))")
            check(f"{t} Semelhantes: sem o próprio título, sem capa em falta, só filmes", "Interstellar" not in names and "Sem Capa" not in names and "Uma Série" not in names, names)
            check(f"{t} Semelhantes: ordem por semelhança (3 géneros e ano próximo primeiro; nota alta com 1 género por último)", names[:3] == ["Sob Outra Órbita", "Clássico dos Três Géneros", "Origem"] and names[-1] in ("Drama Muito Popular", "Aventura Antiga"), names)
            print(f"INFO {t} tempo: título visível {t_title * 1000:.0f} ms; fila Semelhantes visível {t_rail * 1000:.0f} ms (a ficha não espera por ela)", flush=True)
            results.append({"nome": f"{t} medida", "ok": True, "info": f"titulo={t_title * 1000:.0f}ms fila={t_rail * 1000:.0f}ms"})
            pg.screenshot(path=f"{OUT}/semelhantes-web-{wp}.png")
            pg.evaluate("(function(){var r=document.querySelector('.fp-dm-rail');if(r){var s=r.closest('.fp-dm-scroll')||document.scrollingElement;r.scrollIntoView({block:'end'})}})()"); pg.wait_for_timeout(600)
            pg.screenshot(path=f"{OUT}/semelhantes-web-{wp}-fila.png")
            ctx.close()
            ctx, st = ctx_for(b, prof, prep_pool(["Action", "Sci-Fi", "Thriller"], [])); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dm-title")
            body = pg.inner_text("body")
            check(f"{t} Géneros em português (ficha larga)", "Ação, Ficção científica, Suspense" in body and "Sci-Fi" not in body and "Thriller" not in body, re.findall(r"[^\n]*Ação[^\n]*", body)[:2])
            pg.screenshot(path=f"{OUT}/generos-web-{wp}.png")
            ctx.close()
        # ---------- telemóvel: observa, não deve mudar ----------
        ctx, st = ctx_for(b, "phone", fm.no_progress); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=seen]")
        lab = pg.inner_text("[data-fp=seen]").strip()
        info = f"rótulo={lab!r}, ícone={pg.evaluate('document.querySelector(\"[data-fp=seen] svg path\").getAttribute(\"d\")')[:30]}, '✓' no corpo={'✓' in pg.inner_text('body')}"
        check("telemóvel: o Visto não mostra duplo ✓ (nada a mudar; relatório)", "✓" not in pg.inner_text("body") and pg.locator("[data-fp=seen] svg").count() == 1, info)
        pg.screenshot(path=f"{OUT}/visto-telemovel-por-ver.png"); ctx.close()
        b.close()
    json.dump(results, open(f"{OUT}/resultado-ficha-fixes-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK")
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    import common; common.BASE = BASE
    run()
