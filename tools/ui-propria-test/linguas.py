"""Línguas da interface (ui/js/i18n.js, ui/js/i18n/<lg>.js): Início, serviço, ficha, pesquisa, Mais tarde e Definições em pt, en, es, fr e de, no telemóvel (412) e no Mac (1440).
Por língua e ecrã: sem chaves por traduzir ({x}, undefined, NaN), sem frases da interface em português quando a língua não é pt, sem rolagem lateral e sem botões/separadores com o texto cortado
(o alemão é mais comprido); a <html lang> segue a língua; no fim, a troca em Definições refaz a vista atual sem recarregar a página. GRAVA CAPTURAS em OUT (linguas-<lg>-<perfil>-<ecrã>.png).
Títulos, sinopses e legendas dos catálogos não entram na verificação de português. Fora do português: o NOME do título é o internacional (inglês) e a SINOPSE (e os episódios) vêm na língua escolhida
(addon público TMDB, simulado aqui); em português tudo como sempre. Só dados inventados (api.strem.io, Cinemeta, TMDB e fontes simulados; o campo «en» dos catálogos é acrescentado a nomes conhecidos).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 linguas.py"""
import datetime, os, re, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/linguas"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
LANGS = ["pt", "en", "es", "fr", "de"]
MOVIE = "tt0816692"
VIEWS = [("inicio", "#/", ".fp-ini-h, .fp-hero-title, .fp-ini-title"), ("servico", "#/servico/netflix", ".fp-hero-title"), ("ficha", f"#/detail/movie/{MOVIE}", ".fp-d-play, .fp-dm-play, .fp-dp-play"),
         ("pesquisa", "#/search", ".fp-s-hint, .fp-s-idle, .fp-s-genres"), ("maistarde", "#/library", "[data-fp=mt-row]"), ("definicoes", "#/settings", "[data-fp=set-logout]"), ("definicoes-lingua", "#/settings?sec=lingua", "[data-fp=set-lingua]")]
# frases/palavras da interface em português que não podem aparecer noutra língua (nada que possa vir do nome de um título)
IGUAIS = {"es": ("Marcar como visto", "Ordenar", "Detalhes")}   # palavras que em espanhol se escrevem como em português (não contam)
PT_UI = ["Pesquisar", "Início", "Mais tarde", "Continuar a ver", "Definições", "Escolher fonte", "Episódios", "Semelhantes", "Ainda não", "Nenhum ", "Nenhuma ", "Tentar de novo", "Os teus ", "Género", "Terminar sessão",
         "Utilizador anónimo", "Zoom da interface", "Ver catálogo", "Detalhes", "Marcar como visto", "Ordenar", "Iniciar sessão", "Língua da app", "Automática", "Conta"]
# nomes em português dos destaques (data/destaques.json real) trocados por títulos conhecidos, com o nome internacional («en»), como os catálogos terão depois da próxima atualização
DEST = {"netflix": ("tt0816692", "Interestelar", "Interstellar"), "hbo": ("tt1160419", "Duna", "Dune"), "disney": ("tt0110357", "O Rei Leão", "The Lion King"), "prime": ("tt0120737", "O Senhor dos Anéis: A Sociedade do Anel", "The Lord of the Rings: The Fellowship of the Ring"),
        "appletv": ("tt0133093", "Matrix", "The Matrix"), "paramount": ("tt0109830", "Forrest Gump: O Contador de Histórias", "Forrest Gump"), "globoplay": ("tt0317248", "Cidade de Deus", "City of God"), "clarovideo": ("tt0245429", "A Viagem de Chihiro", "Spirited Away")}
# sinopse e episódios do addon TMDB simulado, por língua (o código do filme/série é o do Cinemeta simulado)
LOC = {"es": ("Un equipo de exploradores viaja a través de un agujero de gusano en el espacio para asegurar la supervivencia de la humanidad.", "Episodio", "Resumen del episodio en español."),
       "fr": ("Une équipe d'explorateurs traverse un trou de ver pour tenter d'assurer la survie de l'humanité.", "Épisode", "Résumé de l'épisode en français."),
       "de": ("Ein Team von Forschern reist durch ein Wurmloch im Weltraum, um das Überleben der Menschheit zu sichern.", "Folge", "Zusammenfassung der Folge auf Deutsch.")}
def titulos(ctx, lg):
    import json as J
    cors = {"access-control-allow-origin": "*", "content-type": "application/json"}
    def dest(route):
        d = J.load(open(os.path.join(os.path.dirname(__file__), "..", "..", "data", "destaques.json")))
        for k, (i, pt, en) in DEST.items():
            if k in d: d[k].update({"id": i, "name": pt, "en": en})
        route.fulfill(status=200, headers=cors, body=J.dumps(d))
    ctx.route(re.compile(r".*/data/destaques\.json.*"), dest)
    import mocks as _m
    ctx.route(re.compile(r".*/data/sugestoes\.json.*"), lambda r: r.fulfill(status=200, headers=cors, body=J.dumps({"t": _m.sugestoes(("Interestelar", "Interstellar"))})))   # o destaque da Início
    def tmdb(route):
        u = route.request.url
        if route.request.method == "OPTIONS": return route.fulfill(status=204, headers=cors)
        m = re.search(r"/meta/(\w+)/(tt\d+)\.json", u)
        if not m: return route.fulfill(status=200, headers=cors, body=J.dumps({"metas": [], "catalogs": []}))   # pesquisa por nome e manifesto (v-search.js): nada
        ty, tt = m.group(1), m.group(2)
        d, ep, ov = LOC.get(lg, LOC["es"]); meta = {"id": tt, "type": ty, "name": "Nome local " + lg, "description": d if ty == "movie" else d + " (série)"}
        if ty == "series": meta["videos"] = [{"id": f"{tt}:{s}:{e}", "season": s, "episode": e, "name": f"{ep} {s}x{e} ({lg})", "overview": ov} for s in (1, 2) for e in (1, 2, 3)]
        route.fulfill(status=200, headers=cors, body=J.dumps({"meta": meta}))
    ctx.route(re.compile(r"^https://tmdb\.elfhosted\.com/.*"), tmdb)
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:400], flush=True)
def lib():
    now = datetime.datetime.now(datetime.timezone.utc); out = []
    for i, (name, ty, d) in enumerate([("Alfa", "series", 0), ("Beta", "movie", 2), ("Gama", "series", 6), ("Delta", "movie", 12)]):
        t = (now - datetime.timedelta(days=d, hours=1)).strftime("%Y-%m-%dT%H:%M:%S.000Z"); id_ = f"tt91000{i}"
        out.append({"_id": id_, "name": name, "type": ty, "poster": f"https://images.metahub.space/poster/small/{id_}/img", "posterShape": "poster", "removed": False, "temp": False, "_ctime": t, "_mtime": t,
                    "state": {"lastWatched": None, "timeWatched": 0, "timeOffset": 0, "overallTimeWatched": 0, "timesWatched": 0, "flaggedWatched": 0, "duration": 0, "video_id": "", "watched": None, "noNotif": False},
                    "behaviorHints": {"defaultVideoId": None, "featuredVideoId": None, "hasScheduledVideos": False}})
    return out
# o texto visível da interface (sem o dos títulos e sinopses, que vêm dos catálogos)
TEXT = """(function(){var skip='.fp-poster,.fp-card,.fp-s-item,.fp-mt-row,.fp-ini-title,.fp-hero-title,.fp-dm-title,.fp-d-title,.fp-dp-title,.fp-dm-desc,.fp-dp-desc,.fp-d-desc,.fp-ini-meta,.fp-hero-meta,.fp-d-ep-name,.fp-s-hint-t';
 var t=[];var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT);while(w.nextNode()){var n=w.currentNode,p=n.parentElement;if(!p||/^(SCRIPT|STYLE|NOSCRIPT)$/.test(p.tagName))continue;if(p.closest(skip)&&!p.closest('.fp-mt-chip,.fp-mt-tool'))continue;var s=n.textContent.trim();if(s)t.push(s)}
 [].forEach.call(document.querySelectorAll('[aria-label],[title],[placeholder]'),function(e){if(e.closest(skip))return;['aria-label','title','placeholder'].forEach(function(a){var v=e.getAttribute(a);if(v)t.push(v)})});return t.join(' | ')})()"""
CUT = """(function(){var o=[];[].forEach.call(document.querySelectorAll('button,[role=tab],.fp-tab,.fp-ctab,.fp-set-seg-b,.fp-mt-chip,.fp-hero-btn,.fp-df-tab,.fp-df-row,.fp-d-action,.fp-s-chip,.fp-ap-pill'),function(e){if(e.closest('[hidden]')||!e.offsetWidth)return;
 var s=getComputedStyle(e);if(e.scrollWidth>e.clientWidth+2&&(s.overflowX!=='visible'||s.textOverflow==='ellipsis'))o.push((e.className||e.tagName)+':'+(e.textContent||'').trim().slice(0,30)+' '+e.scrollWidth+'>'+e.clientWidth)});return o.slice(0,6)})()"""
def langs_ctx(b, prof, lg):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script(f"try{{localStorage.setItem('fp.lang','{lg}');localStorage.setItem('fp.mt.hint','1')}}catch(e){{}}"); st.lib = lib()
    titulos(ctx, lg)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); return ctx, pg, errs
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in ("phone", "mac"):
        for lg in LANGS:
            ctx, pg, errs = langs_ctx(b, prof, lg)
            for nome, h, sel in VIEWS:
                t = f"{prof} {lg} {nome}"
                pg.goto(f"{BASE}/ui/index.html{h}")
                try: pg.wait_for_selector(sel, timeout=25000)
                except Exception: check(f"{t}: o ecrã abre", False, "seletor não apareceu")
                pg.wait_for_timeout(1500)
                if nome == "pesquisa":   # também com resultados
                    pass
                txt = pg.evaluate(TEXT); lang = pg.evaluate("document.documentElement.lang")
                check(f"{t}: <html lang> segue a língua ({lang})", lang.split("-")[0] == lg, lang)
                check(f"{t}: sem chaves por traduzir nem undefined/NaN", not re.search(r"\{\w+\}|\bundefined\b|\bNaN\b|\bui\.\w+", txt), re.findall(r"\{\w+\}|\bundefined\b|\bNaN\b|\bui\.\w+", txt)[:5])
                if lg != "pt":
                    pt = [w for w in PT_UI if w not in IGUAIS.get(lg, ()) and re.search(r"(?<![\wÀ-ÿ])" + re.escape(w.strip()) + (r"(?![\wÀ-ÿ])" if w.endswith(" ") is False else r""), txt)]
                    check(f"{t}: sem texto da interface em português", not pt, pt)
                sx = pg.evaluate("document.documentElement.scrollWidth-innerWidth")
                check(f"{t}: sem rolagem lateral", sx <= 0, sx)
                cut = pg.evaluate(CUT)
                check(f"{t}: nenhum botão ou separador com o texto cortado", not cut, cut)
                if nome == "inicio":   # o destaque: nome internacional fora do português, o de sempre em português
                    tit = pg.evaluate("[].map.call(document.querySelectorAll('.fp-ini-title'),function(e){return e.textContent.trim()}).join('|')")
                    check(f"{t}: destaque com o nome {'em português' if lg == 'pt' else 'internacional (inglês)'}", ("Interestelar" in tit and "Interstellar" not in tit) if lg == "pt" else ("Interstellar" in tit and "Interestelar" not in tit and "Dune" in tit or "Interstellar" in tit), tit)
                if nome == "ficha":    # nome internacional e sinopse na língua escolhida (em português: a sinopse portuguesa de sempre)
                    body = pg.inner_text("body")
                    if lg == "pt": check(f"{t}: sinopse portuguesa como sempre", ("Com o nosso tempo no planeta Terra" in body or "reservas naturais da Terra" in body) and "Interstellar" in body, body[:80])
                    elif lg == "en": check(f"{t}: nome e sinopse em inglês (Cinemeta)", "Interstellar" in body and "explorers travel through a wormhole" in body, body[:80])
                    else: check(f"{t}: nome em inglês e sinopse em {lg}", "Interstellar" in body and LOC[lg][0][:40] in body and "explorers travel through a wormhole" not in body and "Com o nosso tempo" not in body, body[:120])
                    # a ficha aberta a partir de um cartão (nome português no «hint»): fora do português mostra o nome internacional
                    pg.evaluate("FP.hint = { tt0816692: { id: 'tt0816692', type: 'movie', name: 'Interestelar', en: 'Interstellar' } }; location.hash = '#/'"); pg.wait_for_timeout(300)
                    pg.evaluate("location.hash = '#/detail/movie/tt0816692'"); pg.wait_for_timeout(1500)
                    tl = pg.evaluate("(document.querySelector('.fp-dm-title,.fp-d-title,.fp-dp-title')||{}).textContent||''").strip()
                    check(f"{t}: título da ficha vindo de um cartão ({tl})", tl in ("Interestelar", "Interstellar") if lg == "pt" else tl == "Interstellar", tl)   # em português: como hoje (o do cartão e depois o da ficha)
                pg.screenshot(path=f"{OUT}/linguas-{lg}-{prof}-{nome}.png")
            if lg != "pt" and lg != "en":   # série: nomes e sinopses dos episódios na língua escolhida
                pg.goto(f"{BASE}/ui/index.html#/detail/series/tt0944947")
                try: pg.wait_for_function(f"document.body.innerText.indexOf('{LOC[lg][1]} 1x') >= 0", timeout=10000)
                except Exception: pass
                body = pg.inner_text("body")
                check(f"{prof} {lg} série: episódios com nomes na língua escolhida", f"{LOC[lg][1]} 1x1 ({lg})" in body or f"{LOC[lg][1]} 1x2 ({lg})" in body, body[:200])
                pg.screenshot(path=f"{OUT}/linguas-{lg}-{prof}-serie.png")
            if lg != "pt":   # o ecrã pesquisa também com resultados e a ficha com o menu
                pg.goto(f"{BASE}/ui/index.html#/search?search=inter"); pg.wait_for_selector(".fp-s-item", timeout=25000); pg.wait_for_timeout(800)
                txt = pg.evaluate(TEXT); pt = [w for w in PT_UI if w not in IGUAIS.get(lg, ()) and w.strip() in txt]
                check(f"{prof} {lg} resultados da pesquisa: sem texto da interface em português e sem corte", not pt and not pg.evaluate(CUT), [pt, pg.evaluate(CUT)])
                pg.screenshot(path=f"{OUT}/linguas-{lg}-{prof}-pesquisa-resultados.png")
            check(f"{prof} {lg}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # troca em Definições, sem recarregar: a vista atual refaz-se e a escolha fica guardada
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); st.lib = lib(); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(f"{BASE}/ui/index.html#/settings?sec=lingua"); pg.wait_for_selector("[data-fp=set-lingua]", timeout=25000); pg.wait_for_timeout(800)
        check(f"{prof} troca: arranca em português (a do aparelho, pt-PT)", pg.evaluate("document.documentElement.lang") == "pt-PT" and "Língua da app" in pg.inner_text("body"))
        pg.evaluate("window.__fica = 123")
        for lg, titulo in (("de", "App-Sprache"), ("fr", "Langue de l'app"), ("es", "Idioma de la app"), ("en", "App language"), ("pt", "Língua da app")):
            pg.click(f"[data-fp=lang-{lg}]"); pg.wait_for_function(f"document.documentElement.lang.indexOf('{lg}')===0", timeout=8000); pg.wait_for_timeout(500)
            check(f"{prof} troca: «{lg}» refaz a vista sem recarregar a página", pg.evaluate("window.__fica") == 123 and titulo in pg.inner_text("body"), pg.inner_text(".fp-set")[:60])
            check(f"{prof} troca: «{lg}» fica a opção marcada e guardada", pg.get_attribute(f"[data-fp=lang-{lg}]", "aria-checked") == "true" and pg.evaluate("localStorage.getItem('fp.lang')") == lg)
            if lg == "de":
                nav = pg.evaluate("[].map.call(document.querySelectorAll('.fp-tab-label,.fp-logo-title'),function(e){return e.textContent}).join('|')")
                check(f"{prof} troca: o cabeçalho e a barra também mudam", "Einstellungen" in nav or "Start" in nav or "Sprache der App" in nav, nav)
                pg.screenshot(path=f"{OUT}/linguas-troca-{prof}-de.png")
        pg.click("[data-fp=lang-auto]"); pg.wait_for_timeout(500)
        check(f"{prof} troca: «Automática» apaga a escolha e segue o aparelho", pg.evaluate("localStorage.getItem('fp.lang')") is None and pg.evaluate("document.documentElement.lang") == "pt-PT")
        check(f"{prof} troca: 0 erros na consola", not errs, errs[:2]); ctx.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
