"""Línguas da interface (ui/js/i18n.js, ui/js/i18n/<lg>.js): Início, serviço, ficha, pesquisa, Mais tarde e Definições em pt, en, es, fr e de, no telemóvel (412) e no Mac (1440).
Por língua e ecrã: sem chaves por traduzir ({x}, undefined, NaN), sem frases da interface em português quando a língua não é pt, sem rolagem lateral e sem botões/separadores com o texto cortado
(o alemão é mais comprido); a <html lang> segue a língua; no fim, a troca em Definições refaz a vista atual sem recarregar a página. GRAVA CAPTURAS em OUT (linguas-<lg>-<perfil>-<ecrã>.png).
Títulos, sinopses e legendas dos catálogos não se traduzem (não entram na verificação de português). Só dados inventados (api.strem.io, Cinemeta e fontes simulados).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 linguas.py"""
import datetime, os, re, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/linguas"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
LANGS = ["pt", "en", "es", "fr", "de"]
MOVIE = "tt0816692"
VIEWS = [("inicio", "#/", ".fp-ini-h, .fp-hero-title, .fp-ini-title"), ("servico", "#/servico/netflix", ".fp-hero-title"), ("ficha", f"#/detail/movie/{MOVIE}", ".fp-d-play, .fp-dm-play, .fp-dp-play"),
         ("pesquisa", "#/search", ".fp-s-hint, .fp-s-idle, .fp-s-genres"), ("maistarde", "#/library", "[data-fp=mt-row]"), ("definicoes", "#/settings", ".fp-sa-card"), ("definicoes-lingua", "#/settings?sec=interface", "[data-fp=set-lingua]")]
# frases/palavras da interface em português que não podem aparecer noutra língua (nada que possa vir do nome de um título)
IGUAIS = {"es": ("Marcar como visto", "Ordenar", "Detalhes")}   # palavras que em espanhol se escrevem como em português (não contam)
PT_UI = ["Pesquisar", "Início", "Mais tarde", "Continuar a ver", "Definições", "Escolher fonte", "Episódios", "Semelhantes", "Ainda não", "Nenhum ", "Nenhuma ", "Tentar de novo", "Os teus ", "Género", "Terminar sessão",
         "Utilizador anónimo", "Zoom da interface", "Ver catálogo", "Detalhes", "Marcar como visto", "Ordenar", "Iniciar sessão", "Língua da app", "Automática", "Conta"]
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
CUT = """(function(){var o=[];[].forEach.call(document.querySelectorAll('button,[role=tab],.fp-tab,.fp-ctab,.fp-set-seg-b,.fp-mt-chip,.fp-hero-btn,.fp-sa-tab,.fp-d-action,.fp-s-chip,.fp-ap-pill'),function(e){if(e.closest('[hidden]')||!e.offsetWidth)return;
 var s=getComputedStyle(e);if(e.scrollWidth>e.clientWidth+2&&(s.overflowX!=='visible'||s.textOverflow==='ellipsis'))o.push((e.className||e.tagName)+':'+(e.textContent||'').trim().slice(0,30)+' '+e.scrollWidth+'>'+e.clientWidth)});return o.slice(0,6)})()"""
def langs_ctx(b, prof, lg):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script(f"try{{localStorage.setItem('fp.lang','{lg}');localStorage.setItem('fp.mt.hint','1')}}catch(e){{}}"); st.lib = lib()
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
                pg.screenshot(path=f"{OUT}/linguas-{lg}-{prof}-{nome}.png")
            if lg != "pt":   # o ecrã pesquisa também com resultados e a ficha com o menu
                pg.goto(f"{BASE}/ui/index.html#/search?search=inter"); pg.wait_for_selector(".fp-s-item", timeout=25000); pg.wait_for_timeout(800)
                txt = pg.evaluate(TEXT); pt = [w for w in PT_UI if w not in IGUAIS.get(lg, ()) and w.strip() in txt]
                check(f"{prof} {lg} resultados da pesquisa: sem texto da interface em português e sem corte", not pt and not pg.evaluate(CUT), [pt, pg.evaluate(CUT)])
                pg.screenshot(path=f"{OUT}/linguas-{lg}-{prof}-pesquisa-resultados.png")
            check(f"{prof} {lg}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # troca em Definições, sem recarregar: a vista atual refaz-se e a escolha fica guardada
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); st.lib = lib(); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(f"{BASE}/ui/index.html#/settings?sec=interface"); pg.wait_for_selector("[data-fp=set-lingua]", timeout=25000); pg.wait_for_timeout(800)
        check(f"{prof} troca: arranca em português (a do aparelho, pt-PT)", pg.evaluate("document.documentElement.lang") == "pt-PT" and "Língua da app" in pg.inner_text("body"))
        pg.evaluate("window.__fica = 123")
        for lg, titulo in (("de", "App-Sprache"), ("fr", "Langue de l'app"), ("es", "Idioma de la app"), ("en", "App language"), ("pt", "Língua da app")):
            pg.click(f"[data-fp=lang-{lg}]"); pg.wait_for_function(f"document.documentElement.lang.indexOf('{lg}')===0", timeout=8000); pg.wait_for_timeout(500)
            check(f"{prof} troca: «{lg}» refaz a vista sem recarregar a página", pg.evaluate("window.__fica") == 123 and titulo in pg.inner_text("body"), pg.inner_text(".fp-sa-card")[:60])
            check(f"{prof} troca: «{lg}» fica a opção marcada e guardada", pg.get_attribute(f"[data-fp=lang-{lg}]", "aria-checked") == "true" and pg.evaluate("localStorage.getItem('fp.lang')") == lg)
            if lg == "de":
                nav = pg.evaluate("[].map.call(document.querySelectorAll('.fp-tab-label,.fp-logo-title'),function(e){return e.textContent}).join('|')")
                check(f"{prof} troca: a barra de navegação também muda", "Einstellungen" in nav or "Start" in nav, nav)
                pg.screenshot(path=f"{OUT}/linguas-troca-{prof}-de.png")
        pg.click("[data-fp=lang-auto]"); pg.wait_for_timeout(500)
        check(f"{prof} troca: «Automática» apaga a escolha e segue o aparelho", pg.evaluate("localStorage.getItem('fp.lang')") is None and pg.evaluate("document.documentElement.lang") == "pt-PT")
        check(f"{prof} troca: 0 erros na consola", not errs, errs[:2]); ctx.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
