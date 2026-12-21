"""Pesquisa pelo nome em português (addon TMDB de mentira, sem rede): «a besta» acha a Besta de 2022 (tt13223398) ao lado da de 2024 do índice local, com o ano a distinguir;
«a besta 2022» põe a de 2022 em 1.º; «tmdb:» converte-se em «tt»; o que não converte fica de fora; sem repetidos; falha do addon não estraga a pesquisa; em inglês nem o pede.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 [BASE_OLD=...] [SHOTS=pasta] python3 pesquisa_tmdb.py"""
import os, json
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", ""); BASE_OLD = os.environ.get("BASE_OLD", "")
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def poster(i): return f"https://images.metahub.space/poster/small/{i}/img"
def tm(i, name, y): return {"id": i, "type": "movie", "name": name, "releaseInfo": y, "poster": poster(i if i.startswith("tt") else "tt0000555")}
def seed(st):
    st.tmdb = {"pt-PT:movie": [tm("tt13223398", "A Besta", "2022"), tm("tmdb:555", "A Besta Humana", "1938")],
               "pt-BR:movie": [tm("tt13223398", "A Fera", "2022")],
               "pt-PT:series": [tm("tmdb:999", "A Besta Sem Ficha", "2020")],
               "meta:tmdb:555": {"id": "tmdb:555", "imdb_id": "tt0000555", "name": "A Besta Humana"}}
def names(pg): return pg.evaluate("[].map.call(document.querySelectorAll('.fp-s-item .fp-s-name'),function(e){return e.textContent})")
def hrefs(pg): return pg.evaluate("[].map.call(document.querySelectorAll('.fp-s-item'),function(e){return e.getAttribute('href')})")
def go(pg, base, q):
    pg.goto(f"{base}/ui/index.html#/search?search={q}"); pg.wait_for_selector(".fp-s-item", timeout=25000); pg.wait_for_timeout(2500)
def run(prof):
    b = getattr(run.p, ENGINE).launch(); ctx, st = new_ctx(b, prof); seed(st)
    ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    go(pg, BASE, "a%20besta"); n = names(pg); h = hrefs(pg); print(prof, n[:6], h[:6])
    check(prof + ": «a besta» acha a de 2022 (tt13223398) com o nome em português", any("tt13223398" in x for x in h) and "A Besta (2022)" in n, n[:6])
    check(prof + ": a de 2024 do índice local continua, com o ano a distinguir", "A Besta (2024)" in n, n[:6])
    check(prof + ": as duas «A Besta» vêm primeiro", set(n[:2]) == {"A Besta (2022)", "A Besta (2024)"}, n[:3])
    check(prof + ": «tmdb:555» converteu-se em tt0000555", any("tt0000555" in x for x in h), h[:8])
    check(prof + ": sem ficha IMDb fica de fora; o título brasileiro repetido não entra", not any("tmdb" in x for x in h) and "A Fera" not in n and "A Besta Sem Ficha" not in n, n)
    check(prof + ": sem códigos repetidos", len(h) == len(set(h)), h)
    check(prof + ": pediu pt-PT e pt-BR", any("pt-PT" in u or "pt%2DPT" in u for u in st.tmdb_hits) and any("pt-BR" in u for u in st.tmdb_hits), st.tmdb_hits[:4])
    if SHOTS: pg.screenshot(path=os.path.join(SHOTS, f"depois-{prof}-a-besta.png"))
    go(pg, BASE, "a%20besta%202022"); n = names(pg); h = hrefs(pg); print(prof, n[:4], h[:4])
    check(prof + ": «a besta 2022» põe tt13223398 em 1.º", h[:1] and "tt13223398" in h[0], h[:3])
    if SHOTS: pg.screenshot(path=os.path.join(SHOTS, f"depois-{prof}-a-besta-2022.png"))
    st.tmdb_fail = True
    go(pg, BASE, "interstellar"); n = names(pg)
    check(prof + ": addon TMDB em erro: a pesquisa segue com o resto", any(x in n for x in ("Interstellar", "Interestelar")), n[:4]); st.tmdb_fail = False
    check(prof + ": 0 erros na consola", not errs, errs[:2]); ctx.close()
    # em inglês nem pede ao addon
    ctx, st = new_ctx(b, prof); seed(st); ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.lang','en')")
    pg = ctx.new_page(); go(pg, BASE, "interstellar")
    check(prof + ": em inglês não pede ao addon TMDB", not [u for u in st.tmdb_hits if "/catalog/" in u], st.tmdb_hits[:2]); ctx.close()
    if BASE_OLD and SHOTS:   # antes (main), só a captura
        ctx, st = new_ctx(b, prof); seed(st); ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
        pg = ctx.new_page(); go(pg, BASE_OLD, "a%20besta"); pg.screenshot(path=os.path.join(SHOTS, f"antes-{prof}-a-besta.png")); ctx.close()
    b.close()
with sync_playwright() as p:
    run.p = p
    for prof in ("phone", "mac"): run(prof)
bad = res.count(False); print("FALHAS:", bad); raise SystemExit(1 if bad else 0)
