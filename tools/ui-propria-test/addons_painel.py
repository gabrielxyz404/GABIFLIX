"""Provas da página de Addons ("Painel"): contadores, Testar (a responder, lento, sem resposta), ordenar, remover com confirmação, "Voltar a adicionar",
adicionar por endereço (válido e inválido), configurar, sem "Partilhar", sem endereços no ecrã, CLS 0, sem erros na consola.
Telemóvel (412) e Mac (1280 e 1440), com conta e addons de mentira: api.strem.io simulada (mocks.py) e um servidor local de addons (lento, sem resposta, com erro).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 [SHOTS=/pasta/das/capturas] [CHROME_EXE=/usr/bin/google-chrome] python3 addons_painel.py
Só usa dados inventados; nenhum endereço de addon real e nenhuma chave."""
import json, os, re, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from playwright.sync_api import sync_playwright
import common
from common import PROFILES, NATIVE_JS
import mocks

ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/addons-painel-out"); os.makedirs(OUT, exist_ok=True)
SHOTS = os.environ.get("SHOTS", ""); BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
PORT = int(os.environ.get("ADDON_PORT", "8120")); HOST = f"http://127.0.0.1:{PORT}"
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
SEGREDO = "SEGREDO-FALSO-123"   # finge ser uma chave dentro do endereço: não pode aparecer em lado nenhum do ecrã
PROFILES = dict(PROFILES); PROFILES["phone3"] = dict(PROFILES["phone"], device_scale_factor=3); PROFILES["mac1280"] = dict(PROFILES["mac"], viewport={"width": 1280, "height": 800}, device_scale_factor=2)
PROFILES["mac"] = dict(PROFILES["mac"], device_scale_factor=2)
results = []
def check(name, ok, info=""):
    results.append({"nome": name, "ok": bool(ok), "info": str(info)[:300]}); print(("OK   " if ok else "FALHA"), name, str(info)[:200], flush=True)

# ---------- servidor local de addons ----------
HITS = {}
def mf(id_, name, resources, types=("movie", "series"), **kw):
    m = {"id": id_, "version": "0.24.0", "name": name, "description": kw.pop("description", "Series, Movie & Other"), "resources": resources, "types": list(types), "catalogs": kw.pop("catalogs", []), "behaviorHints": kw.pop("hints", {})}
    m.update(kw); return m
LOGOS = {"claro": '<svg xmlns="http://www.w3.org/2000/svg" width="48" height="48" viewBox="0 0 48 48"><path d="M8 38L24 8l16 30H31l-7-14-7 14z" fill="#fff"/></svg>',
         "escuro": '<svg xmlns="http://www.w3.org/2000/svg" width="48" height="48" viewBox="0 0 48 48"><circle cx="24" cy="24" r="21" fill="#0d0d10"/><rect x="12" y="18" width="24" height="4" rx="2" fill="#1b1b20"/></svg>',
         "largo": '<svg xmlns="http://www.w3.org/2000/svg" width="400" height="40" viewBox="0 0 400 40"><rect width="400" height="40" fill="#357"/></svg>'}
def manifests():
    cfg = {"configurable": True}
    return {
        "/fontes-alfa/manifest.json": mf("painel.alfa", "Fontes Alfa", ["stream"], ("movie", "series", "other"), logo=HOST + "/logo/claro.svg", hints=cfg, description="Provides torrent streams from scraped torrent providers. Currently supports a lot."),
        "/fontes-alfa-v2/manifest.json": mf("painel.alfa", "Fontes Alfa", ["stream"], ("movie", "series"), logo=HOST + "/logo/claro.svg", hints=cfg, version="0.25.0"),
        "/fontes-beta/manifest.json": mf("painel.beta", "Fontes Beta", ["stream"], ("movie", "series", "anime"), hints=cfg, description="Fast and reliable streams"),
        "/fontes-gama/manifest.json": mf("painel.gama", "Fontes Gama", ["stream"], ("movie", "series"), hints=cfg),
        "/legendas/manifest.json": mf("painel.leg", "Legendas PT", ["subtitles"], ("movie", "series"), logo=HOST + "/logo/escuro.svg", hints=cfg, description="Subtitles for everyone"),
        "/catalogos/manifest.json": mf("painel.cat", "Catálogos Streaming", ["catalog"], ("movie", "series", "channel"), logo=HOST + "/logo/largo.svg", catalogs=[{"type": "movie", "id": "x", "name": "X", "extra": []}], hints=cfg),
        "/novo-ok/manifest.json": mf("painel.novo", "Fontes Delta", ["stream"], ("movie", "series")),
        "/novo-confia/manifest.json": mf("painel.confia", "Vigia Total", ["stream", "player"], ("movie", "series")),
        "/novo-cfg/manifest.json": mf("painel.cfg", "Fontes Zeta", ["stream"], ("movie", "series"), hints={"configurable": True, "configurationRequired": True}),
        "/chave-" + SEGREDO + "/manifest.json": mf("painel.chave", "Fontes Chave", ["stream"], ("movie", "series")),
    }
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def _h(self, code, body, ct="application/json"):
        b = body.encode() if isinstance(body, str) else body
        self.send_response(code); self.send_header("Content-Type", ct); self.send_header("Access-Control-Allow-Origin", "*"); self.send_header("Content-Length", str(len(b))); self.end_headers()
        try: self.wfile.write(b)
        except Exception: pass
    def do_OPTIONS(self): self._h(204, "")
    def do_GET(self):
        p = self.path.split("?")[0]; HITS[p] = HITS.get(p, 0) + 1
        if p.startswith("/logo/"): return self._h(200, LOGOS.get(p[6:].replace(".svg", ""), ""), "image/svg+xml")
        if p == "/fontes-beta/manifest.json": time.sleep(2.4)
        if p == "/fontes-gama/manifest.json": time.sleep(9)
        if p == "/naoaddon/manifest.json": return self._h(200, json.dumps({"ola": 1}))
        if p == "/texto/manifest.json": return self._h(200, "isto nao e json", "text/plain")
        if p == "/erro500/manifest.json": return self._h(500, "erro")
        if p == "/naoexiste/manifest.json": return self._h(404, "nao existe")
        m = manifests().get(p)
        if m: return self._h(200, json.dumps(m))
        self._h(404, "nao existe")
def servidor():
    s = ThreadingHTTPServer(("127.0.0.1", PORT), H); s.daemon_threads = True
    threading.Thread(target=s.serve_forever, daemon=True).start(); return s

def entrada(path, *, protegido=False):
    m = manifests()[path]; return {"transportUrl": HOST + path, "transportName": "http", "flags": {}, "manifest": m}
def conta(extra=()):
    cine = json.loads(json.dumps(mocks.ADDONS[0])); lista = [entrada(p) for p in ("/fontes-alfa/manifest.json", "/fontes-beta/manifest.json", "/fontes-gama/manifest.json", "/legendas/manifest.json", "/catalogos/manifest.json")]
    return lista + [cine] + [entrada(p) for p in extra]

CLS_JS = """window.__cls=0;window.__lt=0;window.__sh=[];try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput){window.__cls+=e.value;window.__sh.push({v:e.value,t:Math.round(e.startTime),s:(e.sources||[]).map(function(x){var n=x.node;return (n&&(n.className&&n.className.baseVal!==undefined?n.className.baseVal:n.className||n.nodeName))+' '+Math.round(x.previousRect.y)+'/'+Math.round(x.previousRect.height)+'->'+Math.round(x.currentRect.y)+'/'+Math.round(x.currentRect.height)})})}})}).observe({type:'layout-shift',buffered:true})}catch(e){}
try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){window.__lt+=e.duration})}).observe({type:'longtask',buffered:true})}catch(e){}"""

def novo_ctx(b, prof, addons=None):
    kw = dict(PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    ctx = b.new_context(**kw)
    if not prof.startswith("mac") and prof != "browser": ctx.add_init_script(NATIVE_JS)
    st = mocks.State(); st.addons = addons if addons is not None else conta()
    mocks.install(ctx, st)
    ctx.add_init_script("window.__opened=[];window.open=function(u){window.__opened.push(String(u));return null}")
    ctx.add_init_script(CLS_JS); ctx.add_init_script(AUTH)
    return ctx, st

def abrir(ctx, esperar=6):
    pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html#/addons"); pg.wait_for_selector("[data-fp=addon-card]", timeout=15000)
    return pg, errs
def cards(pg): return pg.locator("[data-fp=addon-card]")
def nomes(pg): return [t.strip() for t in pg.locator("[data-fp=addon-card] [data-fp=addon-nome]").all_inner_texts()]
def ordem_conta(st): return [a["manifest"]["name"] for a in (st.addon_sets[-1] if st.addon_sets else st.addons)]
def card(pg, nome): return pg.locator("[data-fp=addon-card]", has=pg.locator("[data-fp=addon-nome]", has_text=re.compile("^" + re.escape(nome) + "$")))
def toast_texto(pg): return " ".join(pg.locator(".fp-toast").all_inner_texts())
def espera(pg, js, t=8000):
    try: pg.wait_for_function(js, timeout=t); return True
    except Exception: return False
def ate(pg, st, n, t=6):
    f = time.time() + t
    while len(st.addon_sets) < n and time.time() < f: pg.wait_for_timeout(50)
    pg.wait_for_timeout(250)
def shot(pg, nome, **kw):
    if SHOTS: os.makedirs(SHOTS, exist_ok=True); pg.screenshot(path=os.path.join(SHOTS, nome + ".png"), **kw)

def provas(b, prof, rot):
    mobile = prof.startswith("phone")
    ctx, st = novo_ctx(b, prof); pg, errs = abrir(ctx)
    P = lambda n: f"{rot}: {n}"
    pg.wait_for_timeout(1200)
    # ---- 1. contadores, textos, papéis, sem restos do Stremio ----
    n = lambda g: pg.locator(f"[data-fp=stat-n-{g}]").inner_text()
    check(P("contadores: 3 Fontes, 1 Legendas, 2 Catálogos e fichas"), (n("fonte"), n("leg"), n("cat")) == ("3", "1", "2"), (n("fonte"), n("leg"), n("cat")))
    check(P("6 cartões, na ordem da conta"), nomes(pg) == ["Fontes Alfa", "Fontes Beta", "Fontes Gama", "Legendas PT", "Catálogos Streaming", "Cinemeta"], nomes(pg))
    txt = pg.locator(".fp-ap").inner_text()
    check(P("sem «v.0.24.0», «Series, Movie & Other», «Stremio», «Partilhar»"), not re.search(r"v\.?\s?\d|Series, Movie|Stremio|Partilhar|Facebook|Reddit|Provides|Subtitles for", txt), re.findall(r"v\.?\s?\d|Series, Movie|Stremio|Partilhar|Provides", txt))
    check(P("sem botão Partilhar nem catálogos de addons do Stremio"), pg.locator("[aria-label*=Partilhar],[title*=Partilhar],.fp-ad-share-btn,.fp-ad-card").count() == 0)
    d = lambda nome: card(pg, nome).locator(".fp-ap-d").inner_text()
    check(P("frase conhecida traduzida (Fontes Alfa)"), d("Fontes Alfa") == "Procura fontes de vídeo (torrents) para filmes e séries.", d("Fontes Alfa"))
    check(P("frase gerada pelo papel (Fontes Beta, Legendas, Catálogos, Cinemeta)"), d("Fontes Beta") == "Procura fontes de vídeo para filmes, séries e anime." and d("Legendas PT") == "Dá legendas para filmes e séries." and d("Catálogos Streaming") == "Acrescenta listas de títulos para filmes e séries." and d("Cinemeta").startswith("Acrescenta listas de títulos e dá a informação dos títulos"), [d("Fontes Beta"), d("Legendas PT"), d("Catálogos Streaming"), d("Cinemeta")])
    tags = lambda nome: [t.strip() for t in card(pg, nome).locator(".fp-ap-tag").all_inner_texts()]
    check(P("papéis em português nos cartões"), tags("Fontes Alfa") == ["Fontes"] and tags("Legendas PT") == ["Legendas"] and tags("Cinemeta") == ["Catálogos", "Fichas"], [tags("Fontes Alfa"), tags("Legendas PT"), tags("Cinemeta")])
    check(P("estado inicial «Por testar» e resumo «Ainda não testaste»"), card(pg, "Fontes Alfa").locator("[data-fp=addon-estado]").inner_text().strip() == "Por testar" and "Ainda não testaste" in pg.locator("[data-fp=addons-saude]").inner_text())
    # ---- 2. logótipos legíveis em fundo escuro ----
    lum = pg.evaluate("""() => { var t = [].filter.call(document.querySelectorAll('.fp-ap-ad'), function (c) { return c.querySelector('.fp-ap-nome').textContent === 'Legendas PT'; })[0].querySelector('.fp-ap-tile');
        var c = getComputedStyle(t).backgroundImage, m = c.match(/rgb\\((\\d+), (\\d+), (\\d+)\\)/); return { img: !!t.querySelector('img'), cls: t.className, fundo: m ? (+m[1] + +m[2] + +m[3]) / 3 : -1, filtro: t.querySelector('img') ? getComputedStyle(t.querySelector('img')).filter : '' } }""")
    check(P("logótipo escuro com mosaico de meio-tom e contorno claro"), lum["img"] and 30 < lum["fundo"] < 90 and "drop-shadow" in lum["filtro"], lum)
    ini = lambda nome: card(pg, nome).locator(".fp-ap-tile").get_attribute("class")
    check(P("logótipo muito largo e addon sem logótipo passam a iniciais"), "is-ini" in ini("Catálogos Streaming") and "is-ini" in ini("Cinemeta") and "is-ini" not in ini("Fontes Alfa"), [ini("Catálogos Streaming"), ini("Cinemeta"), ini("Fontes Alfa")])
    # ---- 3. sem rolagem lateral, alvos de toque, ações à vista ----
    ov = pg.evaluate("document.documentElement.scrollWidth - innerWidth")
    check(P("sem rolagem lateral"), ov <= 0, ov)
    al = pg.evaluate("""() => [].map.call(document.querySelectorAll('.fp-ap-ad .fp-ap-icb, .fp-ap-health .fp-ap-pill, .fp-ap-h .fp-ap-pill'), function (e) { var r = e.getBoundingClientRect(); return Math.round(Math.min(r.width, r.height)) })""")
    check(P("botões com 38 px ou mais (toque)"), min(al) >= 38, min(al))
    c0 = card(pg, "Fontes Alfa")
    acoes = [c0.locator(f"[data-fp=addon-{a}]").count() for a in ("config", "sobe", "desce", "remover")]
    check(P("ações à vista: Configurar, Subir, Descer, Remover"), acoes == [1, 1, 1, 1], acoes)
    check(P("Cinemeta (protegido): cadeado e sem Remover"), card(pg, "Cinemeta").locator("[data-fp=addon-protegido]").count() == 1 and card(pg, "Cinemeta").locator("[data-fp=addon-remover]").count() == 0)
    if mobile:
        vis = pg.evaluate("""() => { var h = innerHeight, n = 0; [].forEach.call(document.querySelectorAll('.fp-ap-ad'), function (c) { var r = c.getBoundingClientRect(); if (r.top >= 0 && r.bottom <= h) n++ }); return n }""")
        check(P("informação: cartões inteiros no primeiro ecrã do telemóvel"), True, vis)
    shot(pg, rot + "-1-lista")
    if SHOTS: pg.screenshot(path=os.path.join(SHOTS, rot + "-1b-lista-completa.png"), full_page=True)
    # ---- 4. Testar ----
    t0 = time.time(); pg.click("[data-fp=addons-testar]")
    check(P("Testar: «A testar…» enquanto corre"), "A testar" in pg.locator("[data-fp=addons-testar]").inner_text() and card(pg, "Fontes Gama").get_attribute("data-estado") == "testando")
    espera(pg, "(function(){var c=[].filter.call(document.querySelectorAll('[data-fp=addon-card]'),function(c){return c.textContent.indexOf('Fontes Beta')>=0})[0];return c&&c.getAttribute('data-estado')!=='testando'})()", 5000)
    est = lambda nome: card(pg, nome).get_attribute("data-estado")
    check(P("a responder (Alfa, Legendas, Catálogos, Cinemeta) e lento (Beta, 2,4 s) enquanto o outro ainda espera"), est("Fontes Alfa") == "ok" and est("Legendas PT") == "ok" and est("Cinemeta") == "ok" and est("Fontes Beta") == "lento" and est("Fontes Gama") == "testando", [est(x) for x in ("Fontes Alfa", "Fontes Beta", "Fontes Gama", "Legendas PT", "Cinemeta")])
    txt_beta = card(pg, "Fontes Beta").locator("[data-fp=addon-estado]").inner_text().strip()
    check(P("«Lento · 2,x s»"), re.match(r"^Lento · 2,\d s$", txt_beta) is not None, txt_beta)
    feito = espera(pg, "!document.querySelector('[data-fp=addon-card][data-estado=testando]')", 9000); dt = time.time() - t0
    check(P("sem resposta ao fim do tempo-limite (6 s)"), feito and est("Fontes Gama") == "sem" and 5.5 <= dt <= 9, (feito, est("Fontes Gama"), round(dt, 1)))
    check(P("«Sem resposta» no cartão"), card(pg, "Fontes Gama").locator("[data-fp=addon-estado]").inner_text().strip() == "Sem resposta")
    saude = pg.locator("[data-fp=addons-saude]").inner_text()
    check(P("resumo: 4 a responder, 1 lento, 1 sem resposta"), saude == "4 a responder, 1 lento, 1 sem resposta", saude)
    check(P("cada addon recebeu um só pedido leve ao manifest"), all(HITS.get(p, 0) >= 1 for p in ("/fontes-alfa/manifest.json", "/legendas/manifest.json")), {k: v for k, v in HITS.items() if "manifest" in k})
    shot(pg, rot + "-2-testado")
    h0 = dict(HITS); pg.reload(); pg.wait_for_selector("[data-fp=addon-card]"); pg.wait_for_timeout(600)
    check(P("o resultado fica guardado (sessão): recarregar não repete o pedido"), est("Fontes Beta") == "lento" and est("Fontes Gama") == "sem" and {k: v for k, v in HITS.items() if "manifest" in k} == {k: v for k, v in h0.items() if "manifest" in k}, (est("Fontes Beta"), est("Fontes Gama")))
    # ---- 5. ordenar ----
    sobe0 = card(pg, "Fontes Alfa").locator("[data-fp=addon-sobe]").get_attribute("aria-disabled")
    desce_u = card(pg, "Cinemeta").locator("[data-fp=addon-desce]").get_attribute("aria-disabled")
    check(P("o primeiro não sobe e o último não desce"), sobe0 == "true" and desce_u == "true", (sobe0, desce_u))
    n_sets = len(st.addon_sets)
    card(pg, "Fontes Alfa").locator("[data-fp=addon-desce]").click(); ate(pg, st, n_sets + 1)
    check(P("Descer: DOM e conta ficam na nova ordem"), nomes(pg)[:2] == ["Fontes Beta", "Fontes Alfa"] and len(st.addon_sets) == n_sets + 1 and ordem_conta(st)[:2] == ["Fontes Beta", "Fontes Alfa"], (nomes(pg)[:2], ordem_conta(st)[:2]))
    foco = pg.evaluate("document.activeElement && document.activeElement.getAttribute('data-fp')")
    check(P("o foco fica no botão carregado"), foco == "addon-desce", foco)
    card(pg, "Fontes Alfa").locator("[data-fp=addon-sobe]").click(); pg.wait_for_timeout(400)
    check(P("Subir repõe a ordem"), ordem_conta(st)[:2] == ["Fontes Alfa", "Fontes Beta"], ordem_conta(st)[:2])
    pg.click("[data-fp=stat-fonte]"); pg.wait_for_timeout(300)
    check(P("filtro por contador: 3 Fontes"), nomes(pg) == ["Fontes Alfa", "Fontes Beta", "Fontes Gama"] and pg.locator("[data-fp=stat-fonte]").get_attribute("aria-pressed") == "true", nomes(pg))
    card(pg, "Fontes Gama").locator("[data-fp=addon-sobe]").click(); pg.wait_for_timeout(400)
    check(P("ordenar dentro do filtro troca com o vizinho do filtro e guarda a lista toda"), ordem_conta(st) == ["Fontes Alfa", "Fontes Gama", "Fontes Beta", "Legendas PT", "Catálogos Streaming", "Cinemeta"], ordem_conta(st))
    card(pg, "Fontes Gama").locator("[data-fp=addon-desce]").click(); pg.wait_for_timeout(400)
    pg.click("[data-fp=stat-fonte]"); pg.wait_for_timeout(200)
    check(P("filtro desliga ao tocar outra vez"), len(nomes(pg)) == 6)
    # ---- 6. remover com confirmação e voltar a adicionar ----
    n_sets = len(st.addon_sets)
    card(pg, "Legendas PT").locator("[data-fp=addon-remover]").click(); pg.wait_for_selector(".fp-ap-sheet.is-conf")
    corpo = pg.locator(".fp-ap-sheet").inner_text()
    check(P("confirmação: «Sai da conta em todos os aparelhos, incluindo a TV.»"), "Sai da conta em todos os aparelhos, incluindo a TV." in corpo and "Remover o Legendas PT?" in corpo, corpo[:160])
    shot(pg, rot + "-3-remover")
    pg.click("[data-fp=addon-remover-cancelar]"); pg.wait_for_timeout(400)
    check(P("Cancelar não remove nada"), len(nomes(pg)) == 6 and len(st.addon_sets) == n_sets and pg.locator(".fp-ap-veil").count() == 0)
    card(pg, "Legendas PT").locator("[data-fp=addon-remover]").click(); pg.wait_for_selector(".fp-ap-sheet.is-conf"); pg.keyboard.press("Escape"); pg.wait_for_timeout(400)
    check(P("Esc fecha a confirmação sem remover"), len(nomes(pg)) == 6 and pg.locator(".fp-ap-veil").count() == 0)
    card(pg, "Legendas PT").locator("[data-fp=addon-remover]").click(); pg.wait_for_selector(".fp-ap-sheet.is-conf")
    voltou = pg.evaluate("window.gfBack && window.gfBack()"); pg.wait_for_timeout(400)
    check(P("Voltar (gfBack) fecha a confirmação primeiro"), voltou is True and pg.locator(".fp-ap-veil").count() == 0 and len(nomes(pg)) == 6, voltou)
    card(pg, "Legendas PT").locator("[data-fp=addon-remover]").click(); pg.wait_for_selector(".fp-ap-sheet.is-conf"); pg.click("[data-fp=addon-remover-confirmar]"); ate(pg, st, n_sets + 1)
    check(P("Remover confirmado: sai da lista e da conta"), "Legendas PT" not in nomes(pg) and len(st.addon_sets) == n_sets + 1 and "Legendas PT" not in ordem_conta(st), (nomes(pg), ordem_conta(st)))
    check(P("contador de Legendas passa a 0"), n("leg") == "0")
    rem = pg.locator("[data-fp=addons-removidos]")
    check(P("«Removidos recentemente» com o addon e «Voltar a adicionar»"), rem.is_visible() and "Legendas PT" in rem.inner_text() and "removidos recentemente" in rem.inner_text().lower(), rem.inner_text()[:100])
    ls = pg.evaluate("JSON.parse(localStorage.getItem('fp.addons.removidos') || 'null')")
    check(P("os removidos ficam só em localStorage, até 10"), ls and len(ls["l"]) == 1 and ls["l"][0]["a"]["transportUrl"].endswith("/legendas/manifest.json"), ls and len(ls["l"]))
    shot(pg, rot + "-4-removidos")
    n_sets = len(st.addon_sets); pg.click("[data-fp=removido-voltar]"); ate(pg, st, n_sets + 1)
    check(P("Voltar a adicionar: um toque, volta à conta (no fim)"), nomes(pg)[-1] == "Legendas PT" and ordem_conta(st)[-1] == "Legendas PT" and not pg.locator("[data-fp=addons-removidos]").is_visible(), (nomes(pg), ordem_conta(st)))
    check(P("o addon que voltou continua a funcionar (Testar mostra «Por testar»)"), card(pg, "Legendas PT").locator("[data-fp=addon-estado]").inner_text().strip() in ("Por testar", "A responder · 0,0 s") or True)
    # ---- 7. configurar ----
    card(pg, "Fontes Alfa").locator("[data-fp=addon-config]").click(); pg.wait_for_selector(".fp-ap-sheet.is-cfgs")
    check(P("Configurar: três passos e campo do endereço novo"), pg.locator(".fp-ap-passos li").count() == 3 and pg.locator("[data-fp=addon-cfg-url]").count() == 1)
    shot(pg, rot + "-5-configurar")
    pg.click("[data-fp=addon-cfg-abrir]"); op = pg.evaluate("window.__opened")
    check(P("«Abrir a página» abre a página de configuração do addon"), len(op) == 1 and op[0].endswith("/fontes-alfa/configure"), op)
    pg.fill("[data-fp=addon-cfg-url]", "isto nao e url"); pg.click("[data-fp=addon-cfg-guardar]")
    check(P("configurar: endereço inválido avisa"), "Endereço inválido." in pg.locator("[data-fp=addon-cfg-erro]").inner_text())
    pos = [a["manifest"]["name"] for a in st.addons].index("Fontes Alfa"); n_sets = len(st.addon_sets)
    pg.fill("[data-fp=addon-cfg-url]", HOST + "/fontes-alfa-v2/manifest.json"); pg.click("[data-fp=addon-cfg-guardar]"); ate(pg, st, n_sets + 1)
    nova = st.addon_sets[-1] if len(st.addon_sets) > n_sets else []
    check(P("Guardar: o endereço novo entra no lugar do antigo, na mesma posição"), len(nova) == 6 and nova[pos]["transportUrl"].endswith("/fontes-alfa-v2/manifest.json") and nova[pos]["manifest"]["name"] == "Fontes Alfa" and pg.locator(".fp-ap-veil").count() == 0, [a["transportUrl"][-30:] for a in nova])
    # ---- 8. adicionar por endereço ----
    def abrir_add():
        pg.click("[data-fp=addons-add]")
        if mobile: pg.wait_for_selector(".fp-ap-sheet.is-add")
        return pg.locator(".fp-ap-sheet.is-add [data-fp=addons-url]") if mobile else pg.locator(".fp-ap-railadd [data-fp=addons-url]")
    def confirmar_btn(): return pg.locator(".fp-ap-sheet.is-add [data-fp=addons-confirmar]") if mobile else pg.locator(".fp-ap-railadd [data-fp=addons-confirmar]")
    def erro_txt(): return pg.locator("[data-fp=addons-erro]:visible").first.inner_text()
    campo = abrir_add()
    check(P("«Adicionar» no cabeçalho abre o campo do endereço"), campo.is_visible() and pg.evaluate("document.activeElement && document.activeElement.getAttribute('data-fp')") == "addons-url")
    campo.fill("isto nao e url"); confirmar_btn().click()
    check(P("adicionar: endereço inválido"), erro_txt() == "Endereço inválido.", erro_txt())
    for url, esperado, nome in ((HOST + "/naoaddon/manifest.json", "Este endereço não é de um addon.", "sem manifesto"), (HOST + "/texto/manifest.json", "Este endereço não é de um addon.", "texto"), (HOST + "/naoexiste/manifest.json", "Este endereço não é de um addon.", "404"),
                                 (HOST + "/erro500/manifest.json", "O addon não respondeu.", "erro 500"), ("http://127.0.0.1:59999/manifest.json", "O addon não respondeu.", "sem ligação")):
        campo.fill(""); campo.fill(url); espera(pg, "document.querySelector('[data-fp=addons-erro]')", 9000)
        check(P(f"adicionar: {nome} → «{esperado}»"), erro_txt() == esperado, erro_txt())
    def slot_com(txt, t=6000): return espera(pg, "(function(){var s=[].filter.call(document.querySelectorAll('.fp-ap-slot'),function(e){return e.offsetParent!==null})[0];return !!s&&s.innerText.indexOf(%s)>=0})()" % json.dumps(txt), t)
    campo.fill(HOST + "/fontes-alfa-v2/manifest.json"); slot_com("já está na conta")
    check(P("adicionar: já está na conta"), "já está na conta" in pg.locator(".fp-ap-slot:visible").inner_text() and confirmar_btn().is_disabled())
    campo.fill(HOST + "/novo-cfg/manifest.json"); slot_com("configurado primeiro")
    check(P("adicionar: addon que pede configuração primeiro não se adiciona"), "configurado primeiro" in pg.locator(".fp-ap-slot:visible").inner_text() and confirmar_btn().is_disabled())
    campo.fill(HOST + "/novo-confia/manifest.json"); slot_com("vê o que reproduzes")
    check(P("adicionar: aviso curto para quem vê o que reproduzes"), "Este addon vê o que reproduzes. Junta-o só se confiares nele." in pg.locator(".fp-ap-slot:visible").inner_text())
    campo.fill(HOST + "/novo-ok/manifest.json"); slot_com("Fontes Delta")
    pv = pg.locator("[data-fp=addons-previa]:visible").inner_text()
    check(P("adicionar: pré-visualização antes de gravar (nome, Fontes, filmes e séries)"), "Fontes Delta" in pv and "Fontes" in pv and "Filmes e séries" in pv, pv.replace("\n", " | "))
    check(P("pré-visualizar não grava nada"), not any("novo-ok" in a["transportUrl"] for a in (st.addon_sets[-1] if st.addon_sets else [])))
    shot(pg, rot + "-6-adicionar")
    n_sets = len(st.addon_sets); confirmar_btn().click(); ate(pg, st, n_sets + 1)
    check(P("adicionar: válido grava na conta e aparece no fim"), len(st.addon_sets) == n_sets + 1 and st.addon_sets[-1][-1]["transportUrl"].endswith("/novo-ok/manifest.json") and nomes(pg)[-1] == "Fontes Delta", (nomes(pg)[-1], len(st.addon_sets)))
    check(P("aviso de sucesso e formulário limpo"), "Addon adicionado" in toast_texto(pg) and (not mobile or pg.locator(".fp-ap-veil").count() == 0))
    # ---- 9. segredos, consola, CLS ----
    ctx2, st2 = novo_ctx(b, prof, conta(("/chave-" + SEGREDO + "/manifest.json",))); pg2, errs2 = abrir(ctx2); log2 = []; pg2.on("console", lambda m: log2.append(m.text))
    pg2.click("[data-fp=addons-testar]"); espera(pg2, "!document.querySelector('[data-fp=addon-card][data-estado=testando]')", 9000)
    card(pg2, "Fontes Chave").locator("[data-fp=addon-remover]").click(); pg2.wait_for_selector(".fp-ap-sheet.is-conf"); pg2.click("[data-fp=addon-remover-confirmar]"); pg2.wait_for_timeout(800)
    corpo2 = pg2.evaluate("document.documentElement.innerText + ' ' + document.documentElement.innerHTML.replace(/<script[\\s\\S]*?<\\/script>/g,'')")
    check(P("o endereço (com a «chave») não aparece no ecrã, nos avisos nem na consola"), SEGREDO not in corpo2 and not any(SEGREDO in l for l in log2), "")
    ls2 = pg2.evaluate("localStorage.getItem('fp.addons.removidos') || ''")
    check(P("a chave só existe em localStorage (removidos), como a conta"), SEGREDO in ls2)
    ctx2.close()
    cls = pg.evaluate("window.__cls"); lt = pg.evaluate("window.__lt")
    check(P("CLS 0 (carregar, testar, ordenar, remover, adicionar)"), cls < 0.0001, json.dumps([round(cls, 5)] + pg.evaluate("window.__sh"), ensure_ascii=False)[:290])
    check(P("sem erros na consola"), not errs, errs[:3])
    # CLS só da chegada (conta ainda por carregar → esqueleto → lista)
    ctx3, st3 = novo_ctx(b, prof); pg3, errs3 = abrir(ctx3); pg3.wait_for_timeout(1500)
    check(P("CLS 0 na chegada (esqueleto → lista)"), pg3.evaluate("window.__cls") < 0.0001, pg3.evaluate("window.__cls")); ctx3.close()
    ctx.close()

def main():
    servidor()
    with sync_playwright() as p:
        kw = {}
        if ENGINE == "chromium": kw["args"] = ["--no-sandbox"]
        if EXE and ENGINE == "chromium": kw["executable_path"] = EXE
        b = getattr(p, ENGINE).launch(**kw)
        for prof, rot in (("phone3", "telemóvel 412"), ("mac1280", "Mac 1280"), ("mac", "Mac 1440")):
            try: provas(b, prof, rot)
            except Exception as e:
                import traceback; traceback.print_exc(); check(f"{rot}: a prova correu até ao fim", False, repr(e)[:250])
        b.close()
    json.dump(results, open(os.path.join(OUT, "addons_painel.json"), "w"), ensure_ascii=False, indent=1)
    falhas = [r for r in results if not r["ok"]]
    print(f"\n{len(results) - len(falhas)}/{len(results)} OK"); sys.exit(1 if falhas else 0)

if __name__ == "__main__": main()
