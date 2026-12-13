"""Pesquisa nova do telemóvel (v-pesquisa.js): estado inicial com pesquisas recentes e «Em alta esta semana», resultados em lista (ano, tipo e «Disponível em»), filtros Tudo/Filmes/Séries,
campo com «limpar», sem desfoque, sem erros na consola; e o Mac continua com a Pesquisa de sempre (grelha de capas).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 pesquisa_nova.py"""
import json, os, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/pesquisa-nova"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
HIST = {"uid": "u1", "items": {"interstellar": "2026-12-10T10:00:00.000Z", "percy jackson": "2026-12-09T10:00:00.000Z", "o corpo": "2026-12-07T10:00:00.000Z"}}
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
BF = "(function(){var o=[];[].forEach.call(document.querySelectorAll('.psq, .psq *, .fp-top, .fp-top *'),function(e){if(e.closest('[hidden]'))return;var s=getComputedStyle(e),v=s.backdropFilter||s.webkitBackdropFilter||'none';if(v!=='none')o.push(e.className)});return o})()"

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    # ---- telemóvel ----
    ctx, st = new_ctx(b, "phone"); ctx.add_init_script(AUTH)
    ctx.add_init_script("try{localStorage.setItem('search_history'," + json.dumps(json.dumps(HIST)) + ");localStorage.setItem('fp.uid','u1')}catch(e){}")
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/search"); pg.wait_for_selector(".psq-t", timeout=25000); pg.wait_for_timeout(500)
    check("tel: página nova (html[data-fp-psq]) com o campo visível e o texto «Pesquisar filmes e séries»", pg.evaluate("document.documentElement.hasAttribute('data-fp-psq')") and pg.is_visible(".fp-search-input") and pg.evaluate("document.querySelector('.fp-search-input').placeholder") == "Pesquisar filmes e séries")
    check("tel: filtros Tudo, Filmes, Séries (Tudo ativo)", pg.evaluate("[].map.call(document.querySelectorAll('.psq .fp-s-chip'),function(b){return b.textContent+(b.classList.contains('is-active')?'*':'')}).join(',')") == "Tudo*,Filmes,Séries")
    check("tel: 3 pesquisas recentes, cada uma com botão para apagar", pg.locator("[data-fp=search-recent]").count() == 3 and pg.locator("[data-fp=search-recent-x]").count() == 3)
    check("tel: «Em alta esta semana» com 6 capas que abrem a ficha", pg.locator("[data-fp=search-trend]").count() == 6 and (pg.get_attribute("[data-fp=search-trend]", "href") or "").startswith("#/detail/"), pg.locator("[data-fp=search-trend]").count())
    check("tel: sem backdrop-filter na página nem no topo", pg.evaluate(BF) == [], pg.evaluate(BF))
    check("tel: sem rolagem lateral", pg.evaluate("document.documentElement.scrollWidth-innerWidth") <= 0)
    pg.click("[data-fp=search-recent-x]"); pg.wait_for_timeout(200)
    check("tel: apagar uma recente tira-a da lista e do armazenamento", pg.locator("[data-fp=search-recent]").count() == 2 and "interstellar" not in pg.evaluate("localStorage.getItem('search_history')"))
    pg.click("[data-fp=search-filter-movie]"); pg.wait_for_timeout(300)
    check("tel: o filtro Filmes também filtra «Em alta» (só filmes)", pg.evaluate("[].every.call(document.querySelectorAll('[data-fp=search-trend]'),function(a){return /\\/detail\\/movie\\//.test(a.getAttribute('href'))})"))
    pg.click("[data-fp=search-filter-all]")
    # escrever: resultados em lista enquanto se escreve, sem gravar a pesquisa parcial nas recentes
    pg.fill(".fp-search-input", "inter"); pg.wait_for_selector("[data-fp=search-item]", timeout=20000)
    pg.wait_for_function("!document.querySelector('[data-fp=search-loading]')", timeout=20000); pg.wait_for_timeout(600)
    n = pg.locator("[data-fp=search-item]").count()
    check(f"tel: resultados em lista ({n}) com «N resultados para «inter»»", n >= 4 and "resultados para «inter»" in pg.inner_text(".psq-count"), pg.inner_text(".psq-count"))
    check("tel: o endereço acompanha o que se escreve (sem nova entrada no histórico)", pg.evaluate("location.hash") == "#/search?search=inter", pg.evaluate("location.hash"))
    metas = pg.evaluate("[].map.call(document.querySelectorAll('.psq-meta'),function(e){return e.textContent})")
    check("tel: cada linha traz «ano · Filme/Série»", all(__import__('re').match(r"^(\d{4} · )?(Filme|Série)$", m) for m in metas[:8]), metas[:5])
    check("tel: «Disponível em ...» aparece nos títulos que estão num serviço (Interstellar)", pg.evaluate("(function(){var a=document.querySelector('[data-fp=search-item][data-id=tt0816692] .psq-av');return a?a.textContent:''})()").startswith("Disponível em "), pg.evaluate("(function(){var a=document.querySelector('[data-fp=search-item][data-id=tt0816692] .psq-av');return a?a.textContent:'-'})()"))
    check("tel: escrever não gravou «inter» nas recentes", "\"inter\"" not in pg.evaluate("localStorage.getItem('search_history')"))
    check("tel: botão de limpar o campo visível", pg.is_visible(".psq-clear"))
    pg.click("[data-fp=search-filter-series]"); pg.wait_for_timeout(300)
    metas = pg.evaluate("[].map.call(document.querySelectorAll('.psq-meta'),function(e){return e.textContent})")
    check("tel: o filtro Séries deixa só séries", metas and all("Série" in m for m in metas), metas[:4])
    pg.click("[data-fp=search-filter-all]"); pg.wait_for_timeout(200)
    pg.press(".fp-search-input", "Enter"); pg.wait_for_timeout(500)
    check("tel: Enter guarda a pesquisa nas recentes", "\"inter\"" in pg.evaluate("localStorage.getItem('search_history')"))
    check("tel: sem desfoque nos resultados", pg.evaluate(BF) == [], pg.evaluate(BF))
    pg.click(".psq-clear"); pg.wait_for_selector("[data-fp=search-trending]", timeout=5000)
    check("tel: limpar o campo volta ao estado inicial", pg.input_value(".fp-search-input") == "" and pg.locator("[data-fp=search-item]").count() == 0 and pg.evaluate("location.hash") == "#/search", pg.evaluate("location.hash"))
    pg.fill(".fp-search-input", "zzzz"); pg.wait_for_selector("[data-fp=search-empty]", timeout=20000)
    check("tel: sem resultados: mensagem com saída", "Nada encontrado para «zzzz»" in pg.inner_text("[data-fp=search-empty]") and "Tenta outro nome" in pg.inner_text("[data-fp=search-empty]"), pg.inner_text("[data-fp=search-empty]"))
    pg.fill(".fp-search-input", "inter"); pg.wait_for_selector("[data-fp=search-item]", timeout=20000)
    pg.click("[data-fp=search-item]"); pg.wait_for_function("location.hash.indexOf('#/detail/')===0", timeout=10000)
    pg.go_back(); pg.wait_for_selector("[data-fp=search-item]", timeout=20000)
    check("tel: voltar de uma ficha mostra os mesmos resultados e o campo com o texto", pg.input_value(".fp-search-input") == "inter" and pg.locator("[data-fp=search-item]").count() >= 4)
    check("tel: 0 erros na consola", not errs, errs[:2]); pg.screenshot(path=f"{OUT}/pesquisa-telemovel.png"); ctx.close()
    # ---- Mac: a Pesquisa de sempre ----
    ctx, st = new_ctx(b, "mac"); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/search?search=inter"); pg.wait_for_selector(".fp-s-item", timeout=25000)
    check("mac: continua a grelha de capas, sem a página nova", not pg.evaluate("document.documentElement.hasAttribute('data-fp-psq')") and pg.locator(".fp-s-grid").count() == 1 and pg.locator(".psq").count() == 0)
    check("mac: 0 erros na consola", not errs, errs[:2]); ctx.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
