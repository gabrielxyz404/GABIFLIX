"""Prova dos nomes das fases nas temporadas (data/temporadas-nomes.json), na ficha do telemóvel (412 px) e do Mac (1440 px):
 1. «Pokémon» (tt0168366, 20 temporadas): o chip diz «Temporada 20 · Horizons» e «Temporada 1 · Indigo League»; sem rolagem lateral da página; o chip ativo cabe inteiro no ecrã quando visível.
 2. Série sem entrada no ficheiro (tt0944947): chips «Temporada 1», «Temporada 2», como antes.
 3. Ficheiro em falta (404): só os números, sem erro.
Uso: ENGINE=chromium OUT=/tmp/out BASE=http://localhost:8099 python3 temporadas_nomes.py. Só dados inventados (episódios simulados); os nomes vêm do ficheiro real do repositório."""
import json, re, sys
import ficha_mac as fm
from ficha_mac import check, ctx_for, go, meta_edit, results, SERIES
from playwright.sync_api import sync_playwright

OUT, BASE, ENGINE = fm.OUT, fm.BASE, fm.ENGINE
PK = "tt0168366"

def pokemon(d):
    d["id"] = PK; d["name"] = "Pokémon"; d["releaseInfo"] = "1997–2023"
    d["videos"] = [{"id": f"{PK}:{s}:{e}", "season": s, "episode": e, "number": e, "title": f"Episódio {s}x{e}", "released": f"{1996 + s}-06-0{e}T00:00:00.000Z", "overview": "Resumo."} for s in range(1, 21) for e in (1, 2)]

def chips(pg): return pg.evaluate("[...document.querySelectorAll('[data-fp=season]')].map(function(e){return e.textContent.trim()})")
def sem_rolagem(pg): return pg.evaluate("document.scrollingElement.scrollWidth <= innerWidth + 1")
def ativo_cabe(pg):
    return pg.evaluate("(function(){var a=document.querySelector('.fp-d-season.is-active'),c=a&&a.parentElement;if(!a)return null;var r=a.getBoundingClientRect(),q=c.getBoundingClientRect();return [Math.round(r.width),Math.round(q.width),r.left>=q.left-1&&r.right<=q.right+1&&a.scrollWidth<=a.clientWidth+3]})()")

def run():
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE} if fm.EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for prof in ("phone", "mac1440"):
            prof_p = prof if prof == "phone" else fm.WIDE[prof]
            ctx, st = ctx_for(b, prof_p, meta_edit(pokemon)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/series/{PK}", "[data-fp=season]", 2500)
            c = chips(pg)
            check(f"{prof} Pokémon: chips com o nome da fase", len(c) == 20 and c[0] == "Temporada 1 · Indigo League" and c[19] == "Temporada 20 · Horizons" and c[17] == "Temporada 18 · Sun & Moon / Ultra", c[:2] + c[-2:])
            check(f"{prof} Pokémon: a página não ganha rolagem lateral", sem_rolagem(pg), pg.evaluate("document.scrollingElement.scrollWidth"))
            pg.click("[data-fp=season] >> nth=17"); pg.wait_for_timeout(500)
            ac = ativo_cabe(pg)
            check(f"{prof} Pokémon: o chip escolhido não corta o texto", ac and ac[2], ac)
            check(f"{prof} Pokémon: trocar de temporada mostra os episódios dela", pg.locator(f".fp-d-ep[data-vid^='{PK}:18:']").count() == 2, "")
            pg.screenshot(path=f"{OUT}/temporadas-nomes-{prof}-pokemon.png", animations="disabled"); ctx.close()
        # série sem entrada: como hoje
        ctx, st = ctx_for(b, "phone"); pg = ctx.new_page(); go(pg, BASE, f"#/detail/series/{SERIES}", "[data-fp=season]", 1500)
        check("série sem entrada: só «Temporada N»", chips(pg) == ["Temporada 1", "Temporada 2"], chips(pg)); ctx.close()
        # ficheiro em falta: só números
        def sem_ficheiro(ctx, st): ctx.route(re.compile(r".*/data/temporadas-nomes\.json.*"), lambda r: r.fulfill(status=404, body="nao"))
        ctx, st = ctx_for(b, "phone", lambda c, s: (meta_edit(pokemon)(c, s), sem_ficheiro(c, s))); pg = ctx.new_page(); go(pg, BASE, f"#/detail/series/{PK}", "[data-fp=season]", 1500)
        check("sem ficheiro (404): só números e a ficha funciona", chips(pg)[:2] == ["Temporada 1", "Temporada 2"] and pg.locator(".fp-d-ep").count() == 2, chips(pg)[:2]); ctx.close()
        b.close()
    json.dump(results, open(f"{OUT}/resultado-temporadas-nomes-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK")
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    import common; common.BASE = BASE
    run()
