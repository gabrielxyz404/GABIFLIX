#!/usr/bin/env python3
"""Prova do filtro por género (Filmes e Séries de cada serviço): Chromium e WebKit, telemóvel 360/412 e Mac 1280/1440.
Serve o site semeado (semear.py) em BASE; compara tudo com o que está nos ficheiros de dados. Escreve capturas em OUT."""
import json, os, sys, time, re
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "ui-propria-test"))
import common, mocks
from playwright.sync_api import sync_playwright

BASE = os.environ.get("BASE", "http://localhost:8099"); SITE = os.environ.get("SITE", ".")
OUT = os.environ.get("OUT", "/tmp/filtro-genero-out"); ENGINE = os.environ.get("ENGINE", "chromium"); os.makedirs(OUT, exist_ok=True)
QUICK = os.environ.get("QUICK") == "1"
NAMES = ['Ação e aventura', 'Animação', 'Comédia', 'Crime', 'Documentário', 'Drama', 'Família', 'Fantasia', 'História', 'Terror', 'Música e musical', 'Reality show', 'Romance', 'Ficção científica', 'Desporto', 'Thriller e mistério', 'Guerra', 'Western']
SVCS = ["netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo", "cinemateca"]
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
CLS = """window.__cls=0;window.__clsIn=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(e.hadRecentInput)window.__clsIn+=e.value;else window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}"""
VIEWS = [("tel360", "phone", 360, 780), ("tel412", "phone", 412, 915), ("mac1280", "mac", 1280, 800), ("mac1440", "mac", 1440, 900)]
fails = []; checks = [0]
def ok(c, msg):
    checks[0] += 1
    if not c: fails.append(msg); print("FALHA", msg)
def data(f):
    try: return json.load(open(os.path.join(SITE, "data", f + ".json")))["metas"]
    except Exception: return []
def expected(svc, kind):
    if svc == "cinemateca": return data("cine-" + kind)
    l = data(f"{svc}-{kind}"); seen = {m["id"] for m in l}   # nas apps junta o -extra
    return l + [m for m in data(f"{svc}-{kind}-extra") if m["id"] not in seen]
def tab_click(pg, name): pg.evaluate("n=>[].filter.call(document.querySelectorAll('.fp-ctab'),t=>t.textContent===n)[0].click()", name)
def ids_in_grid(pg): return pg.evaluate("[].map.call(document.querySelectorAll('.fp-poster-grid .fp-poster[data-id]'),b=>b.getAttribute('data-id'))")
def scroll_all(pg):
    last, still = -1, 0
    for _ in range(80):
        n = pg.evaluate("document.querySelectorAll('.fp-poster-grid .fp-poster[data-id]').length")
        still = still + 1 if n == last else 0
        if still >= 4: break
        last = n; pg.evaluate("window.scrollTo(0, document.documentElement.scrollHeight)"); pg.wait_for_timeout(150)
    pg.evaluate("window.scrollTo(0,0)")
def noscroll(pg, msg): ok(pg.evaluate("document.documentElement.scrollWidth<=window.innerWidth+1"), msg + ": rolagem lateral")

def run(b, vname, prof, w, h):
    kw = dict(common.PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    ctx = b.new_context(**kw)
    if prof != "browser": ctx.add_init_script(common.NATIVE_JS)
    st = mocks.State(); mocks.install(ctx, st); ctx.add_init_script(AUTH); ctx.add_init_script(CLS)
    pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    phone = prof == "phone"; tag = f"{ENGINE}/{vname}"
    svcs = ["prime", "cinemateca"] if QUICK else SVCS
    first = True
    for svc in svcs:
        for tab, kind, titulo in (("Filmes", "movie", None), ("Séries", "series", None)):
            exp = expected(svc, kind)
            pg.goto(f"{BASE}/ui/index.html#/servico/{svc}", wait_until="load"); pg.wait_for_selector(".fp-ctab", timeout=20000)
            tab_click(pg, tab); pg.wait_for_selector(".fp-poster-grid .fp-poster[data-id]", timeout=20000)
            all_title = pg.inner_text(".fp-grid-head .fp-row-title"); where = f"{tag} {svc} {tab}"
            counts = {}
            for m in exp:
                for i in m.get("g", []): counts[i] = counts.get(i, 0) + 1
            if not counts:
                ok(pg.locator(".fp-genre-btn").count() == 0, where + ": sem géneros nos dados, o seletor não devia aparecer"); continue
            pg.wait_for_selector(".fp-genre-btn.is-in", timeout=10000)
            ok(all_title == ("Todos os filmes" if kind == "movie" and svc != "cinemateca" else "Todas as séries" if kind == "series" and svc != "cinemateca" else all_title), where + ": título " + all_title)
            if svc == "cinemateca": ok(all_title in ("Filmes fora dos streamings", "Séries fora dos streamings"), where + ": título " + all_title)
            # o seletor está ao lado do título, na mesma linha
            rt = pg.evaluate("(()=>{const a=document.querySelector('.fp-grid-head .fp-row-title').getBoundingClientRect(),b=document.querySelector('.fp-genre-btn').getBoundingClientRect();return {ta:a.top+a.height/2,tb:b.top+b.height/2,ra:a.right,lb:b.left}})()")
            ok(abs(rt["ta"] - rt["tb"]) < 4 and rt["lb"] >= rt["ra"] - 1, where + ": seletor ao lado do título " + json.dumps(rt))
            ok(pg.get_attribute(".fp-genre-btn", "aria-haspopup") == "listbox" and pg.get_attribute(".fp-genre-btn", "aria-expanded") == "false", where + ": aria do botão")
            # por omissão: Todos (primeiros 60 e a lista completa depois de rolar)
            n0 = len(ids_in_grid(pg)); ok(n0 == len(exp) or (n0 % 60 == 0 and 0 < n0 < len(exp)), where + f": {n0} capas no início")
            pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-pop .fp-genre-opt", timeout=5000); pg.wait_for_timeout(300)
            opts = pg.evaluate("[].map.call(document.querySelectorAll('.fp-genre-opt'),o=>({n:o.querySelector('.fp-genre-name').textContent,c:+o.querySelector('.fp-genre-n').textContent,on:o.getAttribute('aria-selected')==='true',g:o.getAttribute('data-g')}))")
            want = sorted([(NAMES[i], c) for i, c in counts.items()], key=lambda x: x[0].lower().replace("ç", "c").replace("ã", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u").replace("â", "a"))
            ok(opts[0]["n"] == all_title and opts[0]["on"] and opts[0]["c"] == len(exp), where + f": primeira opção {opts[0]}")
            ok([(o["n"], o["c"]) for o in opts[1:]] == want, where + f": géneros {[(o['n'], o['c']) for o in opts[1:]]} != {want}")
            ok(sum(1 for o in opts if o["on"]) == 1, where + ": só uma opção escolhida")
            ok(pg.get_attribute(".fp-genre-btn", "aria-expanded") == "true", where + ": aria-expanded aberto")
            noscroll(pg, where + " (aberto)")
            if phone:
                try: pg.wait_for_function("(()=>{const p=document.querySelector('.fp-genre-pop').getBoundingClientRect();return Math.abs(p.bottom-innerHeight)<2})()", timeout=4000)   # a folha sobe em 0,26 s (mais devagar no WebKit frio)
                except Exception: pass
                r = pg.evaluate("(()=>{const p=document.querySelector('.fp-genre-pop').getBoundingClientRect();return {b:p.bottom,l:p.left,r:p.right,h:innerHeight,w:innerWidth}})()")
                ok(abs(r["b"] - r["h"]) < 2 and r["l"] <= 1 and r["r"] >= r["w"] - 1, where + f": folha no fundo {r}")
                ok(pg.locator(".fp-genre-scrim").count() == 1, where + ": cortina")
            if first or (svc in ("prime", "cinemateca") and tab == "Séries"): pg.screenshot(path=f"{OUT}/{ENGINE}-{vname}-{svc}-{kind}-aberto.png")
            # escolhe o género com mais títulos (ou, se houver, o raro)
            pick = max(counts, key=lambda i: counts[i]) if kind == "series" or svc != "netflix" else 17
            if pick not in counts: pick = max(counts, key=lambda i: counts[i])
            pg.click(f'.fp-genre-opt[data-g="{pick}"]'); pg.wait_for_timeout(450)
            ok(pg.locator(".fp-genre-pop").count() == 0, where + ": a lista fecha ao escolher")
            sel_ids = {m["id"] for m in exp if pick in m.get("g", [])}
            got = ids_in_grid(pg); ok((len(got) == len(sel_ids) or (len(got) % 60 == 0 and 0 < len(got) < len(sel_ids))) and set(got) <= sel_ids, where + f": filtro {NAMES[pick]} deu {len(got)} de {len(sel_ids)}")
            scroll_all(pg); got = ids_in_grid(pg); ok(set(got) == sel_ids and len(got) == len(sel_ids), where + f": depois de rolar {len(got)}/{len(sel_ids)}")
            ok(pg.inner_text(".fp-grid-head .fp-row-title") == f"{all_title} › {NAMES[pick]}", where + ": título acompanha " + pg.inner_text(".fp-grid-head .fp-row-title"))
            ok(pg.inner_text(".fp-genre-btn") == NAMES[pick], where + ": rótulo do botão")
            ok("is-set" in (pg.get_attribute(".fp-genre-btn", "class") or ""), where + ": botão marcado")
            ok(pg.evaluate("document.activeElement.classList.contains('fp-genre-btn')"), where + ": o foco volta ao botão")
            if first: pg.screenshot(path=f"{OUT}/{ENGINE}-{vname}-{svc}-{kind}-filtrado.png")
            noscroll(pg, where + " (filtrado)")
            # voltar a Todos
            pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-opt.is-all"); pg.wait_for_timeout(250)
            ok(pg.evaluate("document.querySelector('.fp-genre-opt.is-on').getAttribute('data-g')") == str(pick), where + ": a escolhida vem marcada")
            pg.click(".fp-genre-opt.is-all"); pg.wait_for_timeout(400)
            ok(pg.inner_text(".fp-grid-head .fp-row-title") == all_title and set(ids_in_grid(pg)) <= {m["id"] for m in exp} and len(ids_in_grid(pg)) in (len(exp), n0), where + ": Todos repõe a grelha")
            first = False
        # 'cinemateca' e outros: só a primeira volta faz o resto
    # --- teclado, vazio, voltar de um título, sair e entrar (só num serviço) ---
    svc = "netflix"; exp = expected(svc, "movie")
    pg.goto(f"{BASE}/ui/index.html#/servico/{svc}", wait_until="load"); pg.wait_for_selector(".fp-ctab"); tab_click(pg, "Filmes"); pg.wait_for_selector(".fp-genre-btn.is-in")
    pg.focus(".fp-genre-btn"); pg.keyboard.press("ArrowDown"); pg.wait_for_selector(".fp-genre-pop")
    ok(pg.evaluate("document.activeElement.classList.contains('fp-genre-opt') && document.activeElement.classList.contains('is-all')"), f"{tag}: o foco entra em 'Todos'")
    pg.keyboard.press("ArrowDown"); pg.keyboard.press("ArrowDown")
    sec = pg.evaluate("document.activeElement.querySelector('.fp-genre-name').textContent")
    pg.keyboard.press("End"); last = pg.evaluate("document.activeElement.querySelector('.fp-genre-name').textContent"); pg.keyboard.press("Home")
    ok(pg.evaluate("document.activeElement.classList.contains('is-all')"), f"{tag}: Home")
    pg.keyboard.press("c"); ok(pg.evaluate("document.activeElement.querySelector('.fp-genre-name').textContent").startswith("C"), f"{tag}: letra salta para o género")
    pg.keyboard.press("Escape"); pg.wait_for_timeout(250)
    ok(pg.locator(".fp-genre-pop").count() == 0 and "servico" in pg.url and pg.evaluate("document.activeElement.classList.contains('fp-genre-btn')"), f"{tag}: Esc fecha, fica na página e o foco volta ao botão")
    pg.keyboard.press("ArrowDown"); pg.wait_for_selector(".fp-genre-pop"); pg.keyboard.press("ArrowDown"); pg.keyboard.press("Enter"); pg.wait_for_timeout(450)
    chosen = pg.inner_text(".fp-genre-btn"); ok(chosen != "Género" and pg.locator(".fp-genre-pop").count() == 0, f"{tag}: Enter escolhe ({chosen})")
    gi = NAMES.index(chosen); sel_ids = {m["id"] for m in exp if gi in m.get("g", [])}
    # Esc via gfBack (Voltar do sistema) também fecha a lista antes de sair da página
    pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-pop"); ok(pg.evaluate("window.gfBack()") is True and pg.evaluate("location.hash").startswith("#/servico/"), f"{tag}: gfBack fecha a lista e não sai")
    pg.wait_for_timeout(300); ok(pg.locator(".fp-genre-pop").count() == 0, f"{tag}: lista fechada pelo gfBack")
    # tocar fora fecha sem abrir o título que estava por baixo
    pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-pop"); pg.wait_for_timeout(250)
    if phone: pg.mouse.click(w // 2, 40)
    else: pg.mouse.click(w - 60, 400)
    pg.wait_for_timeout(350); ok(pg.locator(".fp-genre-pop").count() == 0 and "servico" in pg.url, f"{tag}: toque fora fecha sem abrir nada")
    # vazio: um género que o serviço não tem (índice sem títulos) mostra a mensagem
    absent = next((i for i in range(19) if i not in {g for m in exp for g in m.get("g", [])}), 19)   # com dados reais há todos os géneros: um número que não existe serve igual
    pg.evaluate("i=>document.querySelector('.fp-grid-head').dispatchEvent(new CustomEvent('fp-genre',{detail:i}))", absent); pg.wait_for_timeout(300)
    ok(pg.locator(".fp-row-msg").count() == 1 and "Nenhum título" in pg.inner_text(".fp-row-msg") and len(ids_in_grid(pg)) == 0, f"{tag}: grelha vazia com mensagem")
    pg.screenshot(path=f"{OUT}/{ENGINE}-{vname}-vazio.png"); noscroll(pg, f"{tag} (vazio)")
    pg.evaluate("i=>document.querySelector('.fp-grid-head').dispatchEvent(new CustomEvent('fp-genre',{detail:i}))", gi); pg.wait_for_timeout(300)
    ok(pg.locator(".fp-row-msg").count() == 0 and len(ids_in_grid(pg)) > 0 and set(ids_in_grid(pg)) <= sel_ids, f"{tag}: sai do vazio")
    # abre um título e volta: a escolha mantém-se; sair do serviço e entrar de novo abre em Todos
    pg.evaluate("document.querySelector('.fp-poster-grid .fp-poster[data-id]').click()"); pg.wait_for_function("location.hash.startsWith('#/detail')", timeout=10000); pg.wait_for_timeout(600)
    pg.go_back(); pg.wait_for_selector(".fp-ctab", timeout=15000); pg.wait_for_selector(".fp-genre-btn.is-in", timeout=15000); pg.wait_for_timeout(400)
    ok(pg.inner_text(".fp-genre-btn") == chosen and pg.inner_text(".fp-grid-head .fp-row-title").endswith(chosen), f"{tag}: ao voltar do título mantém {chosen} ({pg.inner_text('.fp-genre-btn')})")
    pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(700); pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_selector(".fp-ctab"); tab_click(pg, "Filmes"); pg.wait_for_selector(".fp-genre-btn.is-in")
    ok(pg.inner_text(".fp-genre-btn") == "Género" and pg.inner_text(".fp-grid-head .fp-row-title") == "Todos os filmes", f"{tag}: ao entrar de novo abre em Todos")
    # Séries guarda a sua escolha à parte
    tab_click(pg, "Séries"); pg.wait_for_selector(".fp-genre-btn.is-in"); ok(pg.inner_text(".fp-genre-btn") == "Género", f"{tag}: Séries abre em Todas")
    # mudar de separador com a lista aberta fecha-a
    pg.click(".fp-genre-btn"); pg.wait_for_selector(".fp-genre-pop"); pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500)
    ok(pg.locator(".fp-genre-pop").count() == 0 and pg.locator(".fp-genre-scrim").count() == 0, f"{tag}: sair da página fecha a lista")
    # CLS: página nova (o contador não herda o que se passou antes), carregar a grelha e o seletor sem mexer em nada
    pg2 = ctx.new_page(); pg2.goto(f"{BASE}/ui/index.html#/servico/prime", wait_until="load"); pg2.wait_for_selector(".fp-ctab"); tab_click(pg2, "Séries"); pg2.wait_for_selector(".fp-genre-btn.is-in"); pg2.wait_for_timeout(1500)
    cls = pg2.evaluate("window.__cls"); ok(cls == 0, f"{tag}: CLS {cls}"); print(f"  {tag}: CLS ao carregar o separador {cls:.4f}")
    pg2.click(".fp-genre-btn"); pg2.wait_for_timeout(400); ok(pg2.evaluate("window.__cls") == 0, f"{tag}: CLS ao abrir a lista")
    pg2.click(".fp-genre-opt:nth-child(3)"); pg2.wait_for_timeout(900)
    print(f"  {tag}: CLS depois de escolher: {pg2.evaluate('window.__cls'):.4f} (conta) + {pg2.evaluate('window.__clsIn'):.4f} (movimento do seletor logo a seguir ao toque, não conta)")
    ok(pg2.evaluate("window.__cls") == 0, f"{tag}: CLS depois do filtro")
    pg2.close()
    ok(not errs, f"{tag}: erros na consola {errs[:3]}")
    ctx.close()

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    views = VIEWS[:2] + VIEWS[2:3] if QUICK else VIEWS
    for v in views:
        t = time.time(); n0 = checks[0]; f0 = len(fails); run(b, *v); print(f"{ENGINE} {v[0]}: {checks[0]-n0} verificações, {len(fails)-f0} falhas, {time.time()-t:.0f}s")
    b.close()
print(f"TOTAL {ENGINE}: {checks[0]} verificações, {len(fails)} falhas")
for f in fails: print(" -", f)
sys.exit(1 if fails else 0)
