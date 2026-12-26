"""Pesquisa pelo nome em português (addon TMDB de mentira, sem rede): «a besta» acha a Besta de 2022 (tt13223398) ao lado da de 2024 do índice local, com o ano a distinguir;
«a besta 2022» põe a de 2022 em 1.º; «tmdb:» converte-se em «tt»; o que não converte fica de fora; sem repetidos; falha do addon não estraga a pesquisa; em inglês nem o pede.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 [BASE_OLD=...] [SHOTS=pasta] python3 pesquisa_tmdb.py"""
import os, json, re
import urllib.parse as up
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
def cm(i, n, y): return {"id": i, "type": "movie", "name": n, "releaseInfo": y, "poster": poster(i), "imdb_id": i}
# resposta real do Cinemeta a «beast» (1.ª página): há DOIS «Beast» de 2022 (tt13223398 é o do Idris Elba) e muito «Beast» à volta
BEAST = [cm("tt7526136", "Heart of the Beast", "2026"), cm("tt13223398", "Beast", "2022"), cm("tt7708226", "Beast", "2026"), cm("tt11301946", "Beast", "2022"),
         cm("tt4123432", "Fantastic Beasts: The Secrets of Dumbledore", "2022"), cm("tt3183660", "Fantastic Beasts and Where to Find Them", "2016"), cm("tt1152398", "Beastly", "2011"),
         cm("tt0101414", "Beauty and the Beast", "1991"), cm("tt29256561", "The Beast", "2026"), cm("tt5090568", "Transformers: Rise of the Beasts", "2023"), cm("tt5628302", "Beast", "2017"),
         cm("tt2771200", "Beauty and the Beast", "2017"), cm("tt9288046", "The Sea Beast", "2022"), cm("tt15006566", "The Beasts", "2022"), cm("tt0203119", "Sexy Beast", "2000"),
         cm("tt29468874", "Beast of War", "2025"), cm("tt1365050", "Beasts of No Nation", "2015"), cm("tt14407336", "The Beast", "2023")]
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
    check(prof + ": pediu pt-PT, pt-BR e en-US", all(any(l in u for u in st.tmdb_hits) for l in ("pt-PT", "pt-BR", "en-US")), st.tmdb_hits[:4])
    if SHOTS: pg.screenshot(path=os.path.join(SHOTS, f"depois-{prof}-a-besta.png"))
    go(pg, BASE, "a%20besta%202022"); n = names(pg); h = hrefs(pg); print(prof, n[:4], h[:4])
    check(prof + ": «a besta 2022» põe tt13223398 em 1.º", h[:1] and "tt13223398" in h[0], h[:3])
    if SHOTS: pg.screenshot(path=os.path.join(SHOTS, f"depois-{prof}-a-besta-2022.png"))
    # «beast» (inglês): o Cinemeta devolve vários «Beast» e dois de 2022; o do Idris Elba tem de aparecer, entre os primeiros
    def cine(route):
        if "/catalog/movie/top/search=" in route.request.url: return route.fulfill(status=200, headers={"access-control-allow-origin": "*", "content-type": "application/json"}, body=json.dumps({"metas": BEAST}))
        route.fallback()
    ctx.route(re.compile(r".*cinemeta.*/catalog/movie/top/search=.*"), cine)
    # (o addon TMDB de mentira devolve «A Besta» tt13223398 a qualquer pesquisa: o termo «beast» é o nome do Cinemeta para o mesmo código)
    go(pg, BASE, "beast"); n = names(pg); h = hrefs(pg); print(prof, n[:5], h[:5])
    check(prof + ": «beast» mostra tt13223398 (Beast 2022) entre os 3 primeiros", any("tt13223398" in x for x in h[:3]), h[:5])
    if SHOTS: pg.screenshot(path=os.path.join(SHOTS, f"depois-{prof}-beast.png"))
    ctx.unroute(re.compile(r".*cinemeta.*/catalog/movie/top/search=.*"), cine)
    st.tmdb_fail = True
    go(pg, BASE, "interstellar"); n = names(pg)
    check(prof + ": addon TMDB em erro: a pesquisa segue com o resto", any(x in n for x in ("Interstellar", "Interestelar")), n[:4]); st.tmdb_fail = False
    check(prof + ": 0 erros na consola", not errs, errs[:2]); ctx.close()
    # em inglês pede ao addon em inglês e em português (o mesmo filme por qualquer dos dois nomes)
    ctx, st = new_ctx(b, prof); seed(st); ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.lang','en')")
    pg = ctx.new_page(); go(pg, BASE, "interstellar")
    check(prof + ": em inglês pede ao addon TMDB em en-US e pt-PT", any("en-US" in u and "/catalog/" in u for u in st.tmdb_hits) and any("pt-PT" in u and "/catalog/" in u for u in st.tmdb_hits), st.tmdb_hits[:3]); ctx.close()
    if BASE_OLD and SHOTS:   # antes (main), só a captura
        ctx, st = new_ctx(b, prof); seed(st); ctx.add_init_script("localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))")
        pg = ctx.new_page(); go(pg, BASE_OLD, "a%20besta"); pg.screenshot(path=os.path.join(SHOTS, f"antes-{prof}-a-besta.png")); ctx.close()
    b.close()
# «homem aranha» = «spider man» = «uomo ragno»: a mesma lista, pela mesma ordem, e aos serviços pede-se sempre o nome inglês (nomes: tools/pesquisa-test/dados.json)
NOMES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "pesquisa-test", "dados.json")
ENTRADA = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
def linguas(prof):
    b = getattr(run.p, ENGINE).launch()
    corpo = open(NOMES, encoding="utf-8").read()
    for grupo in (["spider man", "homem aranha", "uomo ragno", "el hombre araña", "spiderman", "homen aranha"], ["star wars", "la guerra de las galaxias", "krieg der sterne"], ["james bond", "007"]):
        base = None
        for q in grupo:
            ctx, st = new_ctx(b, prof); st.tmdb = {l + ":movie": [tm("tt9990001", "Só no TMDB", "2001")] for l in ("pt-PT", "pt-BR", "en-US")}
            ctx.add_init_script(ENTRADA); ctx.route("**/data/pesquisa-nomes.json*", lambda r: r.fulfill(status=200, content_type="application/json", body=corpo))
            pg = ctx.new_page(); go(pg, BASE, up.quote(q)); h = hrefs(pg)
            if base is None: base = h; check(f"{prof}: «{q}» dá resultados do índice e de fora", len(h) > 5 and any("tt9990001" in x for x in h), len(h))
            else: check(f"{prof}: «{q}» dá a mesma lista que «{grupo[0]}»", h == base, (len(h), len(base), [x for x in h if x not in base][:5], [x for x in base if x not in h][:5]))
            ped = {re.search(r"search=(.*?)(?:&skip=\d+)?\.json", up.unquote(u)).group(1) for u in st.tmdb_hits if "search=" in up.unquote(u)}
            check(f"{prof}: «{q}» pede «{grupo[0]}» aos serviços", ped == {grupo[0]}, ped)
            if SHOTS: pg.screenshot(path=os.path.join(SHOTS, f"lingua-{prof}-{norm_f(q)}.png"))
            ctx.close()
    # sem o ficheiro dos nomes a pesquisa continua a funcionar
    ctx, st = new_ctx(b, prof); ctx.add_init_script(ENTRADA); ctx.route("**/data/pesquisa-nomes.json*", lambda r: r.fulfill(status=404, body="")); pg = ctx.new_page(); go(pg, BASE, "homem aranha")
    check(f"{prof}: sem o ficheiro dos nomes ainda há resultados", len(hrefs(pg)) > 5); ctx.close(); b.close()
def norm_f(q): return re.sub(r"[^a-z0-9]+", "-", q)
with sync_playwright() as p:
    run.p = p
    for prof in ("phone", "mac"): run(prof); linguas(prof)
bad = res.count(False); print("FALHAS:", bad); raise SystemExit(1 if bad else 0)
