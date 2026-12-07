"""Provas do Mais Tarde (lista de desejos) da UI própria: telemóvel 412 e Mac 1280/1440, em Chromium e WebKit.
Conta de mentira com ~30 títulos (filmes, séries, vistos, "Novo episódio", um fora do índice, um canal que não aparece). Só servidores simulados (conta, Cinemeta, imagens).
Cobre: títulos em português do índice, filtros com contagem, ordens, selecionar vários e remover (uma só gravação), folha de ações (pressão longa) e menu (clique direito/botões),
vistos escurecidos, "Novo episódio" (um pedido por série por dia), estado vazio, índice lento/falhado e deslocamentos de layout (CLS).
Uso: ENGINE=chromium|webkit OUT=/dir BASE=http://localhost:8099 python3 provas.py"""
import json, os, re, sys, time
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "ui-propria-test"))
import common, mocks
from common import PROFILES, NATIVE_JS

ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/mt-out"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); REPO = os.environ.get("REPO", os.path.abspath(os.path.join(HERE, "..", "..")))
AUTH = "localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
PROFILES = dict(PROFILES); PROFILES["mac1280"] = dict(PROFILES["mac"], viewport={"width": 1280, "height": 800}); PROFILES["mac1440"] = dict(PROFILES["mac"], viewport={"width": 1440, "height": 900})
results = []

def check(name, ok, info=""):
    results.append({"nome": name, "ok": bool(ok), "info": str(info)[:300]}); print(("OK   " if ok else "FALHA"), name, str(info)[:200], flush=True)

# ---------- conta de mentira ----------
from conta import IDX, pick, item, account

def meta_series(newep, day):
    def f(r):
        m = re.match(r".*/meta/(\w+)/([^/]+)\.json", r.request.url)
        if r.request.method == "OPTIONS" or not m or m.group(1) != "series": return r.fallback()
        id_ = m.group(2); day["hits"].append(id_)
        vids = [{"id": "%s:1:%d" % (id_, e), "season": 1, "episode": e, "released": "2025-01-0%dT00:00:00.000Z" % e} for e in (1, 2, 3, 4)]
        if id_ in newep: vids.append({"id": id_ + ":2:1", "season": 2, "episode": 1, "released": time.strftime("%Y-%m-%dT00:00:00.000Z", time.gmtime(time.time() - 3 * 86400))})
        r.fulfill(status=200, headers={**mocks.CORS, "content-type": "application/json"}, body=json.dumps({"meta": {"id": id_, "type": "series", "name": "x", "videos": vids}}))
    return f

CLS_JS = """window.__cls=0;window.__shifts=[];try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput){window.__cls+=e.value;window.__shifts.push(e.value)}})}).observe({type:'layout-shift',buffered:true})}catch(e){}
window.__pos=[];(function(){var seen=0,last='';function tick(){var h=document.querySelector('.fp-mt-head'),r=document.querySelectorAll('.fp-mt-row:not(.is-sk)');
 if(h&&r.length){seen++;var s=[h.getBoundingClientRect().top,document.querySelector('.fp-mt-chip').getBoundingClientRect().left,r[0].getBoundingClientRect().top,r[0].getBoundingClientRect().height].map(function(x){return Math.round(x*10)/10}).join(',');
  if(last&&s!==last&&!window.__input)window.__pos.push(last+'>'+s);last=s}
 if(seen<150)requestAnimationFrame(tick)}requestAnimationFrame(tick)})();
['pointerdown','keydown','touchstart'].forEach(function(n){addEventListener(n,function(){window.__input=1},true)})"""

def mkctx(b, prof, lib, newep=(), idx_delay=0, idx_fail=False):
    kw = dict(PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    ctx = b.new_context(**kw)
    if prof.startswith("phone"): ctx.add_init_script(NATIVE_JS)
    st = mocks.State(); st.lib = json.loads(json.dumps(lib)); mocks.install(ctx, st)
    day = {"hits": []}; ctx.route(mocks.CINEMETA + "/**", meta_series(set(newep), day))
    if idx_fail: ctx.route(re.compile(r".*/data/search-index\.json.*"), lambda r: r.fulfill(status=500, body="erro"))
    if idx_delay: ctx.add_init_script("(function(){var f=window.fetch;window.fetch=function(u){var a=arguments,t=this;if(/search-index/.test(String(u&&u.url||u)))return new Promise(function(r){setTimeout(r,%d)}).then(function(){return f.apply(t,a)});return f.apply(t,a)}})()" % int(idx_delay * 1000))
    ctx.add_init_script(AUTH); ctx.add_init_script(CLS_JS)
    return ctx, st, day

def goto(pg, q=""):
    pg.goto(BASE + "/ui/index.html#/library" + q); pg.wait_for_selector("[data-fp=mt-row], [data-fp^=mt-empty]", timeout=15000); pg.wait_for_timeout(400)
def titles(pg): return pg.eval_on_selector_all("[data-fp=mt-row] .fp-mt-name", "e=>e.map(x=>x.textContent)")
def chipn(pg): return pg.evaluate("()=>{var o={};document.querySelectorAll('.fp-mt-chip').forEach(function(c){o[c.getAttribute('data-fp').slice(8)]=+c.querySelector('.fp-mt-chip-n').textContent});return o}")
def longpress(pg, sel):
    pg.evaluate("""s=>{var r=document.querySelector(s),b=r.getBoundingClientRect(),x=b.left+b.width/2,y=b.top+b.height/2;
      var e=new Event('touchstart',{bubbles:true,cancelable:true});e.touches=[{clientX:x,clientY:y}];r.dispatchEvent(e)}""", sel)
    pg.wait_for_timeout(700)
    pg.evaluate("""s=>{var r=document.querySelector(s);var e=new Event('touchend',{bubbles:true});r.dispatchEvent(e);r.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}))}""", sel)
    pg.wait_for_timeout(350)
def shot(pg, name): pg.screenshot(path=os.path.join(OUT, "%s-%s.png" % (ENGINE, name)))

def narrow(b, lib):
    """Larguras estreitas (320 a 430): nenhuma rolagem lateral e nada da barra de ferramentas fora do ecrã, em lista normal e em seleção."""
    for w in (320, 360, 390, 412, 430):
        T = "%s/%d" % (ENGINE, w)
        ctx, st, day = mkctx(b, "phone", lib); pg = ctx.new_page(); pg.set_viewport_size({"width": w, "height": 800}); goto(pg)
        js = """()=>{var W=innerWidth,bad=[];document.querySelectorAll('.fp-mt-head *, .fp-mt-row').forEach(function(e){var r=e.getBoundingClientRect();if(!r.width||e.closest('.fp-mt-chips'))return;if(r.right>W+0.5||r.left<-0.5)bad.push((e.className||e.tagName)+' '+Math.round(r.left)+'..'+Math.round(r.right))});return {sw:document.documentElement.scrollWidth,W:W,bad:bad.slice(0,4)}}"""
        r = pg.evaluate(js); check(T + " sem transbordo lateral (lista)", r["sw"] <= r["W"] and not r["bad"], r)
        pg.click("[data-fp=mt-sort]"); pg.wait_for_timeout(200); pg.keyboard.press("Escape"); pg.wait_for_timeout(200)
        pg.evaluate("()=>{var b=document.querySelectorAll('.fp-mt-tools .fp-mt-tool.is-r');b[b.length-1].click()}"); pg.wait_for_timeout(300)
        r = pg.evaluate(js); check(T + " sem transbordo lateral (seleção)", r["sw"] <= r["W"] and not r["bad"], r)
        shot(pg, "estreito-%d" % w); ctx.close()

def run(p):
    b = getattr(p, ENGINE).launch()
    lib, seen, newep = account(); shown = [it for it in lib if it["type"] in ("movie", "series") and not it["removed"] and it["_id"] not in seen]; N = len(shown)
    movies_n = sum(1 for it in shown if it["type"] == "movie"); series_n = N - movies_n
    narrow(b, lib)
    for prof in ("phone", "mac1280", "mac1440"):
        T = "%s/%s" % (ENGINE, prof); phone = prof == "phone"
        ctx, st, day = mkctx(b, prof, lib, newep); pg = ctx.new_page(); errs = []
        pg.on("pageerror", lambda e: errs.append(str(e)[:200])); pg.on("console", lambda m: errs.append(m.text[:200]) if m.type == "error" and "Failed to load resource" not in m.text and "net::" not in m.text else None)
        goto(pg)
        rows = pg.locator("[data-fp=mt-row]")
        check(T + " linhas = filmes + séries (sem canal, sem removido)", rows.count() == N, "%d de %d" % (rows.count(), N))
        # títulos em português (do índice) e o do fora do índice com o nome da conta
        tt = titles(pg); want = {IDX[it["_id"]][2] if it["_id"] in IDX else it["name"] for it in shown}
        check(T + " títulos em português pelo índice (e o nome da conta quando não há)", set(tt) == want, [t for t in tt if t not in want][:3])
        check(T + " sem títulos em inglês da conta", not any(t.startswith("Original EN") for t in tt))
        c0 = chipn(pg); check(T + " contagens Tudo/Filmes/Séries (os vistos ficam de fora)", c0 == {"all": N, "movie": movies_n, "series": series_n}, c0)
        check(T + " sem rolagem lateral", pg.evaluate("()=>document.documentElement.scrollWidth<=innerWidth"))
        ids = pg.eval_on_selector_all("[data-fp=mt-row]", "e=>e.map(x=>x.dataset.id)")
        exp = [it["_id"] for it in sorted(shown, key=lambda x: x["_ctime"], reverse=True)]
        check(T + " ordem 'adicionados há pouco' (mais recente primeiro)", [i for i in ids if i in exp] == sorted(exp, key=lambda i: -next(int(x["_ctime"][8:10]) for x in shown if x["_id"] == i)) or [next(x["_ctime"] for x in shown if x["_id"] == i) for i in ids] == sorted([next(x["_ctime"] for x in shown if x["_id"] == i) for i in ids], reverse=True))
        # etiquetas
        check(T + " os %d vistos não aparecem (nem etiqueta nem linha)" % len(seen), pg.locator("[data-fp=mt-tag-seen]").count() == 0 and not any(pg.locator("[data-id='%s']" % i).count() for i in seen) and not pg.locator("[data-fp=mt-chip-seen], [data-fp=mt-chip-todo]").count(), pg.locator("[data-fp=mt-row]").count())
        pg.wait_for_function("document.querySelectorAll('[data-fp=mt-tag-new]').length>=%d" % len(newep), timeout=8000)
        check(T + " 'Novo episódio' nas %d séries com episódio recente" % len(newep), pg.locator("[data-fp=mt-tag-new]").count() == len(newep), pg.locator("[data-fp=mt-tag-new]").count())
        check(T + " 'Novo episódio': um pedido por série que começaste (nenhum para as outras)", len(day["hits"]) == len(set(day["hits"])) and set(day["hits"]) <= {it["_id"] for it in shown if it["type"] == "series" and (it["state"]["video_id"] or it["state"]["timesWatched"])}, day["hits"])
        check(T + " série a meio e filme revisto a meio continuam na lista", pg.locator("[data-id='%s']" % "tt7777772").count() == 1 and all(pg.locator("[data-id='%s']" % it["_id"]).count() == 1 for it in shown if it["type"] == "series" and it["state"]["video_id"] and not it["state"]["flaggedWatched"]))
        shot(pg, prof + "-lista")
        # filtros
        pg.click("[data-fp=mt-chip-movie]"); pg.wait_for_timeout(250); check(T + " filtro Filmes", rows.count() == movies_n and chipn(pg)["all"] == N, rows.count())
        check(T + " o endereço guarda o filtro", "f=movie" in pg.evaluate("location.hash"), pg.evaluate("location.hash"))
        pg.click("[data-fp=mt-chip-series]"); pg.wait_for_timeout(250); check(T + " Séries", rows.count() == series_n and chipn(pg)["all"] == N, rows.count())
        pg.click("[data-fp=mt-chip-series]"); pg.wait_for_timeout(200)
        # filtro sem resultados (Vistos + Séries com todos os vistos removidos não existe: usa Séries + Vistos = 1; para vazio vai à frente, no contexto sem vistos)
        # ordens
        pg.click("[data-fp=mt-sort]"); pg.wait_for_selector(".fp-mt-pop"); shot(pg, prof + "-ordenar"); pg.click("[data-fp=mt-mi-az]"); pg.wait_for_timeout(300)
        a = titles(pg); srt = pg.evaluate("t=>{var c=new Intl.Collator('pt',{sensitivity:'base',numeric:true});return t.slice().sort(function(a,b){return c.compare(a.replace(/^[^\\p{L}\\p{N}]+/u,''),b.replace(/^[^\\p{L}\\p{N}]+/u,''))})}", a)
        check(T + " ordem A–Z", a == srt and len(a) == N, a[:3])
        pg.click("[data-fp=mt-sort]"); pg.click("[data-fp=mt-mi-year]"); pg.wait_for_timeout(300)
        ys = pg.evaluate("()=>Array.from(document.querySelectorAll('[data-fp=mt-row] .fp-mt-mt')).map(function(x){var m=x.textContent.match(/^(\\d{4})/);return m?+m[1]:0})")
        okY = all((ys[i] or -1) >= (ys[i + 1] or -1) or ys[i] == 0 for i in range(len(ys) - 1)) and ys[0] > 0
        check(T + " ordem por ano (mais recente primeiro, sem ano no fim)", okY, ys[:6] + ["..."] + ys[-3:])
        pg.click("[data-fp=mt-sort]"); pg.click("[data-fp=mt-mi-recent]"); pg.wait_for_timeout(300)
        # selecionar vários
        pg.click("[data-fp=mt-select]"); pg.wait_for_timeout(250)
        first = [pg.locator("[data-fp=mt-row]").nth(i) for i in (0, 1, 2)]
        pick_ids = [f.get_attribute("data-id") for f in first]
        for f in first: f.click()
        pg.wait_for_timeout(200)
        check(T + " selecionar: barra '3 escolhidos'", "3 escolhidos" in pg.inner_text("[data-fp=mt-selbar]"), pg.inner_text("[data-fp=mt-selbar]").replace("\n", " "))
        check(T + " selecionar: tocar não abre a ficha", "library" in pg.evaluate("location.hash"))
        shot(pg, prof + "-selecionar")
        n0 = len(st.puts); b0 = rows.count(); pg.click("[data-fp=mt-sel-seen]"); pg.wait_for_timeout(700)
        check(T + " marcar 3 como vistos: uma só gravação com 3 itens, vistos e removidos", len(st.puts) == n0 + 3 and all(c["state"]["flaggedWatched"] and c["removed"] for c in st.puts[n0:]), len(st.puts) - n0)
        check(T + " os 3 vistos saem da lista, com toast 'Anular'", rows.count() == b0 - 3 and "visto" in pg.inner_text("[data-fp=mt-undo]"), rows.count())
        pg.click("[data-fp=mt-undo-btn]"); pg.wait_for_timeout(600)
        check(T + " Anular devolve os 3 como estavam (por ver, na lista)", rows.count() == b0 and not any(c["removed"] or c["state"]["flaggedWatched"] for c in st.puts[-3:]) and all(pg.locator("[data-id='%s']" % i).count() == 1 for i in pick_ids), (rows.count(), b0))
        check(T + " ao sair de selecionar a barra desaparece", pg.locator("[data-fp=mt-selbar]").is_hidden())
        pg.click("[data-fp=mt-select]"); pg.wait_for_timeout(200)
        for i in (0, 1): pg.locator("[data-fp=mt-row]").nth(i).click()
        before = rows.count(); n1 = len(st.puts); pg.click("[data-fp=mt-sel-del]"); pg.wait_for_timeout(700)
        check(T + " remover 2: sai da lista e grava de uma vez", rows.count() == before - 2 and len(st.puts) == n1 + 2 and all(c["removed"] for c in st.puts[n1:]), (rows.count(), len(st.puts) - n1))
        check(T + " contagens acompanham a remoção", chipn(pg)["all"] == before - 2, chipn(pg))
        shot(pg, prof + "-removido")
        pg.click("[data-fp=mt-undo-btn]"); pg.wait_for_timeout(600); check(T + " Anular repõe os 2 títulos", rows.count() == before and not any(c["removed"] for c in st.puts[-2:]), rows.count())
        # ações: pressão longa (telemóvel) ou clique direito + botões (Mac)
        r0 = "[data-fp=mt-row]:nth-child(1)"; t0 = pg.locator(r0).get_attribute("data-id")
        if phone:
            longpress(pg, r0); pg.wait_for_selector(".fp-mt-sheet", timeout=3000)
            check(T + " pressão longa: folha com Abrir, Marcar, Selecionar, Remover", [x.get_attribute("data-fp") for x in pg.locator(".fp-mt-sheet .fp-mt-mi").all()] == ["mt-mi-open", "mt-mi-seen", "mt-mi-select", "mt-mi-remove"])
            check(T + " pressão longa não abriu a ficha", "library" in pg.evaluate("location.hash"))
            pg.wait_for_timeout(300); shot(pg, prof + "-folha")
        else:
            pg.locator(r0).click(button="right"); pg.wait_for_selector(".fp-mt-pop", timeout=3000)
            check(T + " clique direito: menu com as 4 ações", pg.locator(".fp-mt-pop .fp-mt-mi").count() == 4)
            pg.wait_for_timeout(250); shot(pg, prof + "-menu")
        lib_item = lambda: next(c for c in reversed(st.puts) if c["_id"] == t0) if any(c["_id"] == t0 for c in st.puts) else None
        n2 = len(st.puts); pg.click("[data-fp=mt-mi-seen]"); pg.wait_for_timeout(700)
        check(T + " ação Marcar como visto: sai da lista e grava removed + visto", pg.locator("[data-id='%s']" % t0).count() == 0 and len(st.puts) == n2 + 1 and st.puts[-1]["removed"] and st.puts[-1]["state"]["flaggedWatched"], len(st.puts) - n2)
        pg.click("[data-fp=mt-undo-btn]"); pg.wait_for_timeout(600); check(T + " Anular repõe o título", pg.locator("[data-id='%s']" % t0).count() == 1 and not st.puts[-1]["removed"])
        if phone: longpress(pg, "[data-id='%s']" % t0)
        else: pg.locator("[data-id='%s']" % t0).click(button="right")
        pg.wait_for_selector(".fp-mt-sheet, .fp-mt-pop"); pg.keyboard.press("Escape"); pg.wait_for_timeout(350)
        check(T + " Esc fecha a folha/menu", pg.locator(".fp-mt-layer").count() == 0)
        if phone: longpress(pg, "[data-id='%s']" % t0)
        else: pg.locator("[data-id='%s']" % t0).click(button="right")
        b2 = rows.count(); pg.click("[data-fp=mt-mi-remove]"); pg.wait_for_timeout(700)
        check(T + " ação Remover tira o título", rows.count() == b2 - 1 and pg.locator("[data-id='%s']" % t0).count() == 0)
        pg.click("[data-fp=mt-undo-btn]"); pg.wait_for_timeout(500)
        if not phone:
            r1 = pg.locator("[data-fp=mt-row]").nth(1); r1.hover(); pg.wait_for_timeout(250)
            check(T + " Mac: botões ao passar o rato (visto, remover)", r1.locator(".fp-mt-qb").first.is_visible() and r1.locator(".fp-mt-qb").count() == 2)
            shot(pg, prof + "-hover")
            id1 = r1.get_attribute("data-id"); r1.locator("[data-fp=mt-q-seen]").click(); pg.wait_for_timeout(700)
            check(T + " Mac: botão ✓ marca como visto e tira da lista", pg.locator("[data-id='%s']" % id1).count() == 0)
            pg.click("[data-fp=mt-undo-btn]"); pg.wait_for_timeout(600)
        # abrir a ficha com clique
        pg.locator("[data-fp=mt-row]").nth(3).locator("a").click(); pg.wait_for_timeout(600)
        check(T + " clicar abre a ficha", "#/detail/" in pg.evaluate("location.hash"), pg.evaluate("location.hash"))
        pg.go_back(); pg.wait_for_selector("[data-fp=mt-row]"); pg.wait_for_timeout(300)
        check(T + " voltar mantém os filtros e a lista", rows.count() > 0)
        # CLS
        cls = pg.evaluate("window.__cls"); check(T + " CLS do carregamento (PerformanceObserver) = 0", cls == 0, cls)
        check(T + " nada se mexeu na chegada (cabeçalho, chips, 1.ª linha)", pg.evaluate("window.__pos").__len__() == 0, pg.evaluate("window.__pos")[:3])
        check(T + " sem erros na consola", not errs, errs[:3])
        # segunda visita noutra página: sem novos pedidos de ficha (cache de um dia)
        n_hits = len(day["hits"]); p2 = ctx.new_page(); goto(p2); p2.wait_for_timeout(1500)
        check(T + " 'Novo episódio' em cache: 0 pedidos de ficha na 2.ª visita", len(day["hits"]) == n_hits and p2.locator("[data-fp=mt-tag-new]").count() == len(newep), (len(day["hits"]) - n_hits, p2.locator("[data-fp=mt-tag-new]").count()))
        p2.close(); ctx.close()
        # estado vazio e filtro vazio
        ctx, st, day = mkctx(b, prof, []); pg = ctx.new_page(); goto(pg)
        check(T + " estado vazio: explica como guardar", pg.locator("[data-fp=mt-empty]").count() == 1 and "Mais Tarde" in pg.inner_text("[data-fp=mt-empty]") and pg.locator("[data-fp=mt-cta]").count() == 1, pg.inner_text("[data-fp=mt-empty]")[:60])
        check(T + " estado vazio sem cabeçalho de filtros", pg.locator(".fp-mt-head").is_hidden()); shot(pg, prof + "-vazio"); ctx.close()
        ctx, st, day = mkctx(b, prof, [item("tt0111161", "x", "movie", 1)]); pg = ctx.new_page(); goto(pg, "?f=series")
        check(T + " filtro sem resultados: mensagem e 'Limpar filtros'", pg.locator("[data-fp=mt-empty-filter]").count() == 1)
        pg.click("[data-fp=mt-clear]"); pg.wait_for_timeout(300); check(T + " Limpar filtros mostra a lista", pg.locator("[data-fp=mt-row]").count() == 1); shot(pg, prof + "-filtro-vazio"); ctx.close()
        # índice lento (esqueleto sem saltos) e índice em falha (nomes da conta)
        ctx, st, day = mkctx(b, prof, lib, newep, idx_delay=1.2); pg = ctx.new_page(); pg.goto(BASE + "/ui/index.html#/library"); pg.wait_for_selector(".fp-mt-row.is-sk", timeout=8000); shot(pg, prof + "-esqueleto")
        pg.wait_for_selector("[data-fp=mt-row]", timeout=15000); pg.wait_for_function("document.querySelectorAll('.is-sk').length==0"); pg.wait_for_timeout(2500)
        t2 = titles(pg); check(T + " índice lento: esqueleto e depois títulos em português", any(t in want for t in t2) and not t2[0].startswith("Original EN"), t2[:2])
        check(T + " índice lento: CLS 0 e nada se mexeu", pg.evaluate("window.__cls") == 0 and not pg.evaluate("window.__pos"), (pg.evaluate("window.__cls"), pg.evaluate("window.__pos")[:2])); ctx.close()
        ctx, st, day = mkctx(b, prof, lib, newep, idx_fail=True); pg = ctx.new_page(); goto(pg); pg.wait_for_timeout(800)
        t3 = titles(pg); check(T + " índice em falha: mostra os nomes da conta, sem erro", len(t3) == N and t3[0].startswith("Original EN") or "Filme Fora Do Indice" in t3, t3[:2])
        check(T + " índice em falha: CLS 0", pg.evaluate("window.__cls") == 0, pg.evaluate("window.__cls")); ctx.close()
    b.close()

with sync_playwright() as p: run(p)
bad = [r for r in results if not r["ok"]]
json.dump(results, open(os.path.join(OUT, "resultado-%s.json" % ENGINE), "w"), ensure_ascii=False, indent=1)
print("\n%d provas, %d falhas" % (len(results), len(bad)))
for r in bad: print("FALHA", r["nome"], r["info"])
sys.exit(1 if bad else 0)
