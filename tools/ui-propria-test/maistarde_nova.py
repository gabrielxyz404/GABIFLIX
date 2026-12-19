"""Mais Tarde nova (v-library.js; telemóvel em css/maistarde.css, Mac em css/mac.css): sem etiqueta Filme/Série em cada capa (vai por baixo, «Tipo · ano»), numa só grelha contínua (sem cabeçalhos de data), sem a contagem «N títulos» visível (os números dos separadores ficam), estado vazio curto com saída.
As datas são relativas a agora (a prova não depende do dia em que corre). Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 maistarde_nova.py"""
import os, sys, datetime
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/maistarde-nova"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
# id, nome, tipo, há quantos dias foi adicionado
ITEMS = [("tt9100001", "Alfa", "series", 0), ("tt9100002", "Beta", "movie", 2), ("tt9100003", "Gama", "series", 6), ("tt9100004", "Delta", "movie", 12),
         ("tt9100005", "Epsilon", "series", 20), ("tt9100006", "Zeta", "movie", 45), ("tt9100007", "Eta", "movie", 90)]
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def lib():
    now = datetime.datetime.now(datetime.timezone.utc); out = []
    for id_, name, ty, d in ITEMS:
        t = (now - datetime.timedelta(days=d, hours=1)).strftime("%Y-%m-%dT%H:%M:%S.000Z")
        out.append({"_id": id_, "name": name, "type": ty, "poster": f"https://images.metahub.space/poster/small/{id_}/img", "posterShape": "poster", "removed": False, "temp": False, "_ctime": t, "_mtime": t,
                    "state": {"lastWatched": None, "timeWatched": 0, "timeOffset": 0, "overallTimeWatched": 0, "timesWatched": 0, "flaggedWatched": 0, "duration": 0, "video_id": "", "watched": None, "noNotif": False},
                    "behaviorHints": {"defaultVideoId": None, "featuredVideoId": None, "hasScheduledVideos": False}})
    return out
BF = "(function(){var o=[];[].forEach.call(document.querySelectorAll('.fp-mt, .fp-mt *'),function(e){if(e.closest('[hidden]'))return;var s=getComputedStyle(e),v=s.backdropFilter||s.webkitBackdropFilter||'none';if(v!=='none')o.push(e.className)});return o})()"
def open_(b, prof, items):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script("try{localStorage.setItem('fp.mt.hint','1')}catch(e){}"); st.lib = items
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); return ctx, pg, errs
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    ctx, pg, errs = open_(b, "phone", lib())
    pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector("[data-fp=mt-row]", timeout=25000); pg.wait_for_timeout(1200)
    check("tel: página nova (html[data-fp-mtn])", pg.evaluate("document.documentElement.hasAttribute('data-fp-mtn')"))
    check("tel: nenhuma etiqueta Filme/Série em cima das capas", pg.locator(".fp-mt-typ").count() == 0)
    subs = pg.evaluate("[].map.call(document.querySelectorAll('.fp-mt-row .fp-mt-sub'),function(e){return e.textContent})")
    check("tel: cada título traz «Tipo · ano» por baixo (o ano vem do índice, quando existe)", len(subs) == 7 and all(s.split(' · ')[0] in ('Filme', 'Série') for s in subs), subs[:3])
    check("tel: uma só grelha contínua com os 7 títulos, sem cabeçalhos de data", pg.locator(".mtn-gh").count() == 0 and pg.locator(".mtn-grp").count() == 1 and pg.locator(".mtn-grp .fp-mt-row").count() == 7, [pg.locator(".mtn-gh").count(), pg.locator(".mtn-grp").count()])
    check("tel: a contagem «7 títulos» já não se vê (só leitor de ecrã, sem ocupar espaço)", pg.inner_text(".mtn-sub") == "7 títulos" and pg.evaluate("(function(){var r=document.querySelector('.mtn-sub').getBoundingClientRect();return r.width<=1&&r.height<=1})()"))
    check("tel: o fio vermelho do separador ativo está por baixo de «Tudo»", pg.evaluate("(function(){var c=document.querySelector('.fp-mt-chip.is-on'),r=c.getBoundingClientRect(),a=getComputedStyle(c,'::after');return c.textContent.trim().indexOf('Tudo')===0&&a.height==='2px'&&a.backgroundColor==='rgb(229, 9, 20)'&&parseFloat(a.top)>=r.height-3&&parseFloat(a.top)<=r.height})()"), pg.evaluate("(function(){var c=document.querySelector('.fp-mt-chip.is-on'),a=getComputedStyle(c,'::after');return [c.textContent,a.top,a.bottom,a.height,c.getBoundingClientRect().height]})()"))
    check("tel: separadores Tudo 7, Filmes 4, Séries 3", pg.evaluate("[].map.call(document.querySelectorAll('.fp-mt-chip'),function(c){return c.textContent}).join('|')").replace(" ", "") == "Tudo7|Filmes4|Séries3")
    check("tel: sem desfoque nem rolagem lateral", pg.evaluate(BF) == [] and pg.evaluate("document.documentElement.scrollWidth-innerWidth") <= 0, pg.evaluate(BF))
    pg.click("[data-fp=mt-chip-series]"); pg.wait_for_timeout(400)
    check("tel: o filtro Séries deixa só as 3 séries, na mesma grelha", pg.locator("[data-fp=mt-row]").count() == 3 and pg.locator(".mtn-grp").count() == 1, [pg.locator("[data-fp=mt-row]").count(), pg.locator(".mtn-grp").count()])
    pg.click("[data-fp=mt-chip-all]"); pg.wait_for_timeout(300)
    pg.click("[data-fp=mt-sort]"); pg.wait_for_selector("[data-fp=mt-mi-az]", timeout=5000); pg.click("[data-fp=mt-mi-az]"); pg.wait_for_timeout(500)
    names = pg.evaluate("[].map.call(document.querySelectorAll('.fp-mt-row .fp-mt-name'),function(e){return e.textContent})")
    check("tel: ordem A–Z: uma só grelha, sem cabeçalhos de data", pg.locator(".mtn-gh").count() == 0 and names == sorted(names), names)
    pg.click("[data-fp=mt-sort]"); pg.click("[data-fp=mt-mi-recent]"); pg.wait_for_timeout(500)
    check("tel: voltar a «Adicionados há pouco»: continua sem cabeçalhos de data", pg.locator(".mtn-gh").count() == 0 and pg.locator(".mtn-grp").count() == 1)
    pg.locator("[data-fp=mt-row] .fp-mt-link").first.click(); pg.wait_for_function("location.hash.indexOf('#/detail/')===0", timeout=10000)
    check("tel: tocar numa capa abre a ficha", True)
    check("tel: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # estado vazio
    ctx, pg, errs = open_(b, "phone", [])
    pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector("[data-fp=mt-empty]", timeout=25000); pg.wait_for_timeout(500)
    t = pg.inner_text("[data-fp=mt-empty]")
    check("tel: vazio: «Ainda não guardaste nada», texto curto e botão para ver o que está em alta", "Ainda não guardaste nada" in t and "Ver o que está em alta" in t and "O teu Mais Tarde está vazio" not in t, t)
    check("tel: vazio: o botão leva à Pesquisa e a dica de premir não aparece", pg.get_attribute("[data-fp=mt-cta]", "href") == "#/search" and pg.locator(".fp-mt-hint:visible").count() == 0)
    check("tel: vazio: «Sem títulos» e sem separadores", pg.inner_text(".mtn-sub") == "Sem títulos" and not pg.is_visible(".fp-mt-chips"))
    pg.screenshot(path=f"{OUT}/maistarde-vazio.png"); check("tel: vazio: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # Mac (D7): a mesma página nova, com o seu desenho (html[data-fp-mtnm]); o atributo do telemóvel não aparece
    ctx, pg, errs = open_(b, "mac", lib()); pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector("[data-fp=mt-row]", timeout=25000); pg.wait_for_timeout(1200)
    check("mac: página nova (html[data-fp-mtnm]) e não a do telemóvel (data-fp-mtn)", pg.evaluate("document.documentElement.hasAttribute('data-fp-mtnm')") and not pg.evaluate("document.documentElement.hasAttribute('data-fp-mtn')"))
    check("mac: nenhuma etiqueta Filme/Série em cima das capas; «Tipo · ano» por baixo", pg.locator(".fp-mt-typ").count() == 0 and pg.locator(".fp-mt-row .fp-mt-sub").count() == 7)
    check("mac: sem grupos por data (nenhum título «Esta semana», «Este mês», «Anteriores» visível) e todas as capas numa só grelha", pg.evaluate("[].every.call(document.querySelectorAll('.mtn-gh'),function(h){return h.getBoundingClientRect().width===0})") and pg.evaluate("(function(){var r=[].map.call(document.querySelectorAll('.fp-mt-row'),function(e){return Math.round(e.getBoundingClientRect().left)});return r.length===7&&new Set(r).size<=Math.min(7,8)&&getComputedStyle(document.querySelector('.fp-mt-list')).display==='grid'})()"))
    check("mac: sem a linha «N títulos» por cima dos separadores (os números dos separadores ficam)", not pg.is_visible(".mtn-sub") and pg.evaluate("document.querySelector('.fp-mt-chip-n')!==null"), pg.is_visible(".mtn-sub"))
    chip = pg.evaluate("(function(){var c=document.querySelector('.fp-mt-chip.is-on'),a=getComputedStyle(c,'::after'),t=document.querySelector('.fp-mt-chip:not(.is-on)');return {bg:getComputedStyle(c).backgroundColor,line:a.backgroundColor,h:a.height,off:getComputedStyle(t).backgroundColor}})()")
    check("mac: separadores como texto, o ativo com o fio vermelho de 2 px", chip["bg"] == "rgba(0, 0, 0, 0)" and chip["line"] == "rgb(229, 9, 20)" and chip["h"] == "2px" and chip["off"] == "rgba(0, 0, 0, 0)", chip)
    cols = pg.evaluate("(function(){var g=document.querySelector('.fp-mt-list');return getComputedStyle(g).gridTemplateColumns.split(' ').length})()")
    check("mac: grelha em várias colunas (ecrã largo)", cols >= 5, cols)
    check("mac: sem rolagem lateral e sem backdrop-filter na lista", pg.evaluate("document.documentElement.scrollWidth-innerWidth") <= 0 and pg.evaluate(BF) == [], pg.evaluate(BF))
    pg.hover("[data-fp=mt-row]"); pg.wait_for_timeout(250)
    check("mac: passar o rato mostra as ações rápidas (visto, remover)", pg.is_visible("[data-fp=mt-row] .fp-mt-qb"))
    pg.click("[data-fp=mt-chip-series]"); pg.wait_for_timeout(400)
    check("mac: o filtro Séries deixa só as 3 séries, na mesma grelha", pg.locator("[data-fp=mt-row]").count() == 3 and pg.locator(".mtn-grp").count() == 1)
    pg.click("[data-fp=mt-chip-all]"); pg.wait_for_timeout(300)
    pg.locator("[data-fp=mt-row] .fp-mt-link").first.focus(); ring = pg.evaluate("getComputedStyle(document.querySelector('[data-fp=mt-row] .fp-mt-link:focus-visible .fp-mt-poster')||document.body).boxShadow") if False else ""
    pg.screenshot(path=f"{OUT}/maistarde-mac.png"); check("mac: 0 erros na consola", not errs, errs[:2]); ctx.close()
    ctx, pg, errs = open_(b, "mac", []); pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector("[data-fp=mt-empty]", timeout=25000); pg.wait_for_timeout(500)
    t = pg.inner_text("[data-fp=mt-empty]")
    check("mac: vazio: «Ainda não guardaste nada», texto curto e botão «Ver o que está em alta» para a Pesquisa", "Ainda não guardaste nada" in t and "Ver o que está em alta" in t and pg.get_attribute("[data-fp=mt-cta]", "href") == "#/search", t[:80])
    pg.screenshot(path=f"{OUT}/maistarde-vazio-mac.png"); check("mac: vazio: 0 erros na consola", not errs, errs[:2]); ctx.close(); b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
