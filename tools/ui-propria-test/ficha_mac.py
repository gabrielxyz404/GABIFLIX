"""Provas da ficha larga ("A3+ Central", só em ecrãs largos) da UI própria.
 1. Estados novos em 1440x900 (Mac), 1280x800 (Mac e navegador): filme com/sem progresso, série, com/sem trailer, sem elenco, esqueleto, erro, fontes.
 2. (O telemóvel mudou de propósito para a ficha "Imersiva com separadores": provado em ficha_tel.py, que também compara o Mac píxel a píxel com a main.)
 3. Funcional: Continuar, Mais Tarde, Visto, Trailer, Semelhantes, Voltar, episódios; medidas de layout (sem rolagem lateral, nada fora do ecrã, só transform/opacity).
 4. Lado a lado antes/depois (BASE_OLD x BASE) em 1440x900.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 [BASE_OLD=http://localhost:8098] [CHROME_EXE=/usr/bin/google-chrome] python3 ficha_mac.py
Só usa dados inventados (api.strem.io, Cinemeta e fontes simulados); nenhum endereço de addon real."""
import json, os, sys, re
import numpy as np
from PIL import Image, ImageDraw
from playwright.sync_api import sync_playwright
import common
from common import PROFILES, UA_MAC, NATIVE_JS, new_ctx, collect_errors
import mocks

ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/ficha-out"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); BASE_OLD = os.environ.get("BASE_OLD", "")
EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
MOVIE, SERIES = "tt0816692", "tt0944947"
CORS = {**mocks.CORS, "content-type": "application/json"}
PROFILES = dict(PROFILES); PROFILES["mac1280"] = dict(PROFILES["mac"], viewport={"width": 1280, "height": 800})
WIDE = {"mac1440": "mac", "mac1280": "mac1280", "web1280": "browser"}
results = []

def check(name, ok, info=""):
    results.append({"nome": name, "ok": bool(ok), "info": str(info)[:300]}); print(("OK   " if ok else "FALHA"), name, str(info)[:220], flush=True)

def ctx_for(b, prof, prep=None, lib=None):
    kw = dict(PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    ctx = b.new_context(**kw); native = prof != "browser" and prof != "web1280"
    if native: ctx.add_init_script(NATIVE_JS)
    st = mocks.State()
    if lib is not None: st.lib = lib
    mocks.install(ctx, st)
    if prep: prep(ctx, st)
    ctx.add_init_script("(function(){var si=window.setInterval;window.setInterval=function(f,t){return t===8000?0:si.apply(window,arguments)}})()")
    ctx.add_init_script("window.__opened=[];window.open=function(u){window.__opened.push(String(u));return null}")
    ctx.add_init_script(AUTH)
    return ctx, st

# ---------- variações dos dados simulados ----------
def meta_edit(fn):
    def prep(ctx, st):
        def h(r):
            m = re.match(r".*/meta/(\w+)/([^/]+)\.json", r.request.url)
            if r.request.method == "OPTIONS" or not m: return r.fallback()
            d = mocks.meta(m.group(1), m.group(2)); fn(d)
            r.fulfill(status=200, headers=CORS, body=json.dumps({"meta": d}))
        ctx.route(mocks.CINEMETA + "/**", h)
    return prep
def add_trailer(d): d["trailerStreams"] = [{"title": "Trailer", "ytId": "abc123XYZ"}]
def no_cast(d):
    d["cast"] = []; d["director"] = []; d["links"] = [l for l in d["links"] if l["category"] not in ("Cast", "Directors")]
def fail_meta(ctx, st):
    def h(r):
        if "/meta/" in r.request.url: return r.fulfill(status=500, headers=mocks.CORS, body="erro")
        r.fallback()
    ctx.route(mocks.CINEMETA + "/**", h)
def hang_meta(ctx, st):
    pend = []; ctx.route(mocks.CINEMETA + "/meta/**", lambda r: pend.append(r))
def no_progress(ctx, st): st.lib = []

def go(pg, base, hash_, sel, wait=2200):
    pg.goto(base + "/ui/index.html" + hash_)
    if sel: pg.wait_for_selector(sel, timeout=20000)
    try: pg.wait_for_function("(function(){var v=innerHeight,w=innerWidth;return [...document.images].every(function(i){var b=i.getBoundingClientRect();if(b.bottom<0||b.top>v||b.right<0||b.left>w||!b.width)return true;return i.complete&&i.naturalWidth>0})})()", timeout=15000)
    except Exception: pass
    pg.wait_for_timeout(wait)

def open_sheet(pg): pg.click(".fp-d-choose" if pg.evaluate("!window.GabiFlixNative") else ".fp-d-play"); pg.wait_for_selector(".fp-fs-card, .fp-src-row, .fp-sheet-item", timeout=20000); pg.wait_for_timeout(1200)

# nome: (prep, hash, seletor, ação extra)
STATES = {
    "filme-progresso": (None, f"#/detail/movie/{MOVIE}", ".fp-d-play", None),
    "filme-sem-progresso": (no_progress, f"#/detail/movie/{MOVIE}", ".fp-d-play", None),
    "serie": (None, f"#/detail/series/{SERIES}", ".fp-d-ep", None),
    "sem-trailer": (None, f"#/detail/movie/{MOVIE}", ".fp-d-play", None),
    "com-trailer": (meta_edit(add_trailer), f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", None),
    "sem-elenco": (meta_edit(no_cast), f"#/detail/movie/{MOVIE}", ".fp-d-play", None),
    "esqueleto": (hang_meta, f"#/detail/movie/{MOVIE}", None, None),
    "erro": (fail_meta, f"#/detail/movie/{MOVIE}", None, "erro"),
    "fontes": (None, f"#/detail/movie/{MOVIE}", ".fp-d-play", "fontes"),
}
PHONE_STATES = [n for n in STATES if n != "fontes"]   # a janela de fontes do telemóvel mudou de propósito (cartões por qualidade): provada em fontes_web.py

def shot(b, base, prof, name, path):
    prep, hash_, sel, extra = STATES[name]
    ctx, st = ctx_for(b, prof, prep); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    # a main (BASE_OLD) ainda fala com o Stremio e lê a sessão de fp.auth: sem ela ficava sem conta (sem fontes nem progresso) e a comparação dava ~7 %
    if BASE_OLD and base == BASE_OLD: ctx.add_init_script("localStorage.setItem('fp.auth', JSON.stringify({key:'sx-key',email:'pais@example.com'}))")
    try:
        go(pg, base, hash_, sel, 3500 if extra == "erro" else (2500 if name == "esqueleto" else 2200))
        if extra == "fontes": open_sheet(pg)
        pg.add_style_tag(content=".fp-d-sk,.fp-dm-sk{animation:none!important}")
        pg.screenshot(path=path, animations="disabled")
    finally:
        ctx.close()
    return errs

def exact(a_path, b_path, out=None):
    a = Image.open(a_path).convert("RGB"); b = Image.open(b_path).convert("RGB")
    if a.size != b.size: return 100.0, 0
    A = np.asarray(a, dtype=np.int16); B = np.asarray(b, dtype=np.int16); d = np.abs(A - B).max(axis=2); n = int((d > 0).sum())
    if out and n:
        diff = np.zeros(A.shape, dtype=np.uint8); diff[..., 0] = np.clip(d * 8, 0, 255); Image.fromarray(diff).save(out)
    return 100.0 * n / d.size, n

def side_by_side(old, new, out, l1="antes (principal)", l2="depois (ficha-mac)"):
    a = Image.open(old).convert("RGB"); b = Image.open(new).convert("RGB"); h = max(a.height, b.height)
    c = Image.new("RGB", (a.width + b.width + 24, h + 40), (30, 30, 34)); c.paste(a, (0, 40)); c.paste(b, (a.width + 24, 40))
    dr = ImageDraw.Draw(c); dr.text((12, 12), l1, fill=(230, 230, 230)); dr.text((a.width + 36, 12), l2, fill=(230, 230, 230)); c.save(out)

MEASURE = """(function(){var q=function(s){var e=document.querySelector(s);if(!e)return null;var r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height,r:r.right,b:r.bottom}};
 var de=document.scrollingElement;
 return {iw:innerWidth,ih:innerHeight,sw:de.scrollWidth,sh:de.scrollHeight,title:q('.fp-dm-title'),play:q('.fp-d-play'),acts:q('.fp-dm-actions'),rail:q('.fp-dm-rail'),img:q('.fp-dm-img'),
 imgok:(function(){var i=document.querySelector('.fp-dm-img');return !!(i&&i.complete&&i.naturalWidth>0)})(),
 fs:parseFloat(getComputedStyle(document.querySelector('.fp-dm-title')||document.body).fontSize),dw:document.documentElement.getAttribute('data-fp-dw')}})()"""
KEYFRAMES = """(function(){var bad=[];function walk(rs){Array.prototype.forEach.call(rs,function(r){if(r.type===7&&/^fp-dm-/.test(r.name)){Array.prototype.forEach.call(r.cssRules,function(k){for(var i=0;i<k.style.length;i++){var p=k.style[i];if(p!=='opacity'&&p!=='transform')bad.push(r.name+':'+p)}})}
 if(r.cssRules)walk(r.cssRules)})}
 Array.prototype.forEach.call(document.styleSheets,function(s){try{walk(s.cssRules)}catch(e){}});
 var tr=[];document.querySelectorAll('.fp-dm-bg *, .fp-dm *').forEach(function(e){var c=getComputedStyle(e);c.transitionProperty.split(',').forEach(function(p){p=p.trim();if(p!=='all'&&p!=='opacity'&&p!=='transform'&&p!=='none')tr.push(p)});if(c.transitionProperty==='all'&&parseFloat(c.transitionDuration)>0)tr.push('all')});
 return {bad:bad,tr:Array.from(new Set(tr))}})()"""

def run():
    with sync_playwright() as p:
        kw = {}
        if EXE: kw = dict(executable_path=EXE, args=["--no-sandbox"])
        b = getattr(p, ENGINE).launch(**kw)
        tag = ENGINE
        # ---------- 1. estados novos ----------
        for wp in WIDE:
            for name in STATES:
                path = f"{OUT}/{tag}-{wp}-{name}.png"
                try:
                    errs = shot(b, BASE, WIDE[wp], name, path); check(f"{tag} {wp} {name}: captura e 0 erros na consola", not errs, errs[:2])
                except Exception as e: check(f"{tag} {wp} {name}: captura", False, repr(e))
        # ---------- 2. telemóvel: a ficha do telemóvel mudou de propósito ("Imersiva com separadores", provada em ficha_tel.py); aqui só as capturas ----------
        if BASE_OLD:
            # ---------- 4. antes/depois ----------
            for name in ("filme-progresso", "filme-sem-progresso", "serie", "erro"):
                try:
                    pa, pb = f"{OUT}/{tag}-mac1440-{name}-antes.png", f"{OUT}/{tag}-mac1440-{name}.png"
                    shot(b, BASE_OLD, "mac", name, pa); side_by_side(pa, pb, f"{OUT}/{tag}-antes-depois-{name}-1440x900.png")
                except Exception as e: print("lado a lado", name, repr(e)[:120])
        else: print("INFO sem BASE_OLD: a prova do telemóvel (0%) não correu")
        # ---------- 3. funcional e medidas (Mac 1440x900 e web 1280x800) ----------
        for wp in ("mac1440", "web1280"):
            prof = WIDE[wp]; native = wp != "web1280"; t = f"{tag} {wp}"
            # medidas
            for name in ("filme-progresso", "serie"):
                prep, hash_, sel, _ = STATES[name]
                ctx, st = ctx_for(b, prof, prep); pg = ctx.new_page(); go(pg, BASE, hash_, sel)
                m = pg.evaluate(MEASURE); k = pg.evaluate(KEYFRAMES)
                iw, ih = m["iw"], m["ih"]
                check(f"{t} {name}: ficha larga ativa", m["dw"] == "1" and m["title"] is not None, m["dw"])
                check(f"{t} {name}: sem rolagem lateral", m["sw"] <= iw, f"sw={m['sw']} iw={iw}")
                check(f"{t} {name}: título, botão e ações dentro do ecrã", m["title"]["y"] >= 84 and m["acts"]["b"] <= ih, f"título y={m['title']['y']:.0f} ações b={m['acts']['b']:.0f} de {ih}")
                check(f"{t} {name}: primeiro ecrã sem filas (a fila começa logo a seguir)", m["rail"] is not None and m["acts"]["b"] < ih and ih - 1 <= m["rail"]["y"] < ih + 4, m["rail"] and f"rail y={m['rail']['y']:.0f}")
                if native:   # Mac: título numa caixa fixa (logótipo ou texto adaptado a 1-2 linhas), centrada, sem cortar nem passar da caixa (prova própria em mac_capa.py)
                    bx = pg.evaluate("(function(){var b=document.querySelector('.fp-dm-tbox'),h=document.querySelector('.fp-dm-title');if(!b)return null;var r=b.getBoundingClientRect(),q=h.getBoundingClientRect();return {x:r.x,w:r.width,h:r.height,th:q.height,ty:q.y-r.y}})()")
                    check(f"{t} {name}: título do Mac numa caixa fixa, centrada, sem passar da caixa", bool(bx) and abs((bx["x"] + bx["w"] / 2) - iw / 2) < 4 and bx["th"] <= bx["h"] + 1 and bx["ty"] >= -1, bx)
                else:
                    check(f"{t} {name}: título centrado e escalado com a largura", abs((m["title"]["x"] + m["title"]["w"] / 2) - iw / 2) < 4 and (name != "filme-progresso" or abs(m["fs"] - min(6.2 * iw / 100, 10 * ih / 100)) < 6), f"fonte {m['fs']:.0f}px")
                check(f"{t} {name}: imagem de fundo cobre o ecrã e carregou", m["imgok"] and abs(m["img"]["w"] - iw) < 2 and abs(m["img"]["h"] - ih) < 2, m["img"])
                check(f"{t} {name}: animações só transform/opacity", not k["bad"] and not k["tr"], k)
                ctx.close()
            # Continuar: o botão e a janela de fontes
            ctx, st = ctx_for(b, prof); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play")
            txt = pg.inner_text(".fp-d-play")
            if native:
                check(f"{t} Continuar: etiqueta com o tempo que falta", "Continuar" in txt and "faltam 1h 49min" in txt.replace("\u00a0", " "), txt)
                pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=15000)
                check(f"{t} Continuar: abre a janela de fontes (como hoje)", pg.locator(".fp-fs-card").count() >= 3, pg.locator(".fp-fs-card").count())
                pg.click(".fp-fs-card >> nth=0"); pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
                check(f"{t} Continuar: toca a fonte escolhida", pg.evaluate("window.__native[0].m") in ("playSession", "playSessionX"), "")
            else:
                pg.wait_for_function("!document.querySelector('.fp-d-play').disabled", timeout=15000)
                check(f"{t} Continuar (navegador): etiqueta", "Continuar" in pg.inner_text(".fp-d-play"), pg.inner_text(".fp-d-play"))
                pg.click(".fp-d-choose"); pg.wait_for_selector(".fp-sheet-item", timeout=15000)
                check(f"{t} Escolher fonte (navegador): lista de fontes", pg.locator(".fp-sheet-item").count() >= 3, pg.locator(".fp-sheet-item").count())
            ctx.close()
            # sem progresso: "Ver"
            ctx, st = ctx_for(b, prof, no_progress); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play")
            if not native: pg.wait_for_function("!document.querySelector('.fp-d-play').disabled", timeout=15000)
            check(f"{t} sem progresso: botão 'Ver', sem barra", pg.inner_text(".fp-d-play").strip() == "Ver" and pg.locator(".fp-dm-bar").count() == 0, pg.inner_text(".fp-d-play"))
            # Mais Tarde grava
            pg.click("[data-fp=later]"); pg.wait_for_timeout(1500)
            ch = [c for c in st.puts if c.get("_id") == MOVIE]
            check(f"{t} Mais Tarde: grava na biblioteca", bool(ch) and not ch[-1].get("removed"), json.dumps(ch[-1])[:120] if ch else "nada")
            check(f"{t} Mais Tarde: o botão passa a 'Em Mais tarde'", "Em Mais tarde" in pg.inner_text("[data-fp=later]"), pg.inner_text("[data-fp=later]"))
            # Visto grava
            pg.click("[data-fp=seen]"); pg.wait_for_timeout(1500)
            ch = [c for c in st.puts if c.get("_id") == MOVIE]; s_ = ch[-1]["state"] if ch else {}
            check(f"{t} Marcar visto: grava", bool(ch) and (s_.get("flaggedWatched", 0) > 0 or s_.get("timesWatched", 0) > 0), json.dumps(s_)[:140])
            check(f"{t} Marcar visto: o botão passa a 'Visto'", "Visto" in pg.inner_text("[data-fp=seen]"), pg.inner_text("[data-fp=seen]"))
            ctx.close()
            # Trailer
            ctx, st = ctx_for(b, prof, meta_edit(add_trailer)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]")
            pg.click("[data-fp=trailer]"); pg.wait_for_timeout(500)
            op = pg.evaluate("window.__opened")
            check(f"{t} Trailer: abre o endereço do trailer", len(op) == 1 and op[0] == "https://www.youtube.com/watch?v=abc123XYZ", op)
            ctx.close()
            ctx, st = ctx_for(b, prof); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play")
            check(f"{t} sem trailer: a ação não aparece", pg.locator("[data-fp=trailer]").count() == 0 and pg.locator("[data-fp=later]").count() == 1, "")
            # Semelhantes: pedido, ficha certa, Voltar
            ctx.close()
            ctx, st = ctx_for(b, prof); pg = ctx.new_page(); reqs = []; pg.on("request", lambda r: reqs.append(r.url) if "/catalog/" in r.url else None)
            go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dm-card")
            check(f"{t} Semelhantes: pede o catálogo do primeiro género, do mesmo tipo", any("/catalog/movie/top/genre=Adventure.json" in u for u in reqs), [u[-60:] for u in reqs][:3])
            ids = pg.eval_on_selector_all(".fp-dm-card", "e=>e.map(x=>x.getAttribute('data-id'))")
            check(f"{t} Semelhantes: sem o próprio título e sem repetidos", MOVIE not in ids and len(ids) == len(set(ids)) and len(ids) >= 6, len(ids))
            first = ids[0]; pg.click(".fp-dm-card >> nth=0"); pg.wait_for_function("location.hash.indexOf('%s')>0" % first, timeout=8000)
            check(f"{t} Semelhantes: abre a ficha certa", f"#/detail/movie/{first}" in pg.evaluate("location.hash"), pg.evaluate("location.hash"))
            pg.wait_for_selector(".fp-dm-title", timeout=15000)
            pg.click(".fp-top-back"); pg.wait_for_function("location.hash.indexOf('%s')>0" % MOVIE, timeout=8000); pg.wait_for_selector(".fp-dm-title", timeout=15000)
            check(f"{t} Voltar: regressa à ficha anterior", pg.evaluate("location.hash").endswith(MOVIE) and "Interstellar" in pg.inner_text(".fp-dm-title"), pg.evaluate("location.hash"))
            ctx.close()
            # Semelhantes falha: a fila não aparece
            def sim_fail(ctx, st):
                def h(r):
                    if "/catalog/" in r.request.url: return r.fulfill(status=500, headers=mocks.CORS, body="erro")
                    r.fallback()
                ctx.route(mocks.CINEMETA + "/**", h)
                ctx.route(re.compile(r".*/data/[a-z]+-home\.json.*"), lambda r: r.fulfill(status=404, body="nao"))   # sem os inícios do site também não há candidatos locais
            ctx, st = ctx_for(b, prof, sim_fail); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play", 2500)
            check(f"{t} Semelhantes: se o pedido falha e não há candidatos locais a fila não aparece (a ficha fica inteira)", pg.locator(".fp-dm-rail:not(.is-cast)").count() == 0 and pg.locator(".fp-dm-title").count() == 1, "")
            ctx.close()
            # sem elenco
            ctx, st = ctx_for(b, prof, meta_edit(no_cast)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play")
            check(f"{t} sem elenco: a linha 'Com … Realização …' não aparece", pg.locator(".fp-dm-credits").count() == 0, "")
            ctx.close()
            # série: episódios no lugar dos semelhantes
            ctx, st = ctx_for(b, prof); pg = ctx.new_page(); go(pg, BASE, f"#/detail/series/{SERIES}", ".fp-d-ep")
            check(f"{t} série: temporadas e episódios na fila de baixo", pg.locator("[data-fp=season]").count() == 2 and pg.locator(".fp-d-ep").count() == 3 and pg.locator(".fp-dm-rail.is-eps").count() == 1, pg.locator(".fp-d-ep").count())
            check(f"{t} série: a fila de semelhantes vem depois dos episódios", pg.locator(".fp-dm-rail.is-more .fp-dm-card").count() >= 6, pg.locator(".fp-dm-rail.is-more .fp-dm-card").count())
            pg.click("[data-fp=season] >> nth=1"); pg.wait_for_timeout(600)
            check(f"{t} série: trocar de temporada mostra os episódios dela", pg.locator(".fp-d-ep[data-vid^='tt0944947:2:']").count() == 3, pg.locator(".fp-d-ep").count())
            pg.click(".fp-d-ep >> nth=1"); pg.wait_for_selector(".fp-fs-card, .fp-sheet-item", timeout=15000)
            check(f"{t} série: um episódio abre a janela de fontes dele", "T2:E2" in pg.inner_text(".fp-fs-sub, .fp-sheet-sub"), pg.inner_text(".fp-fs-sub, .fp-sheet-sub"))
            ctx.close()
            # erro e esqueleto
            ctx, st = ctx_for(b, prof, fail_meta); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", None, 3500)
            check(f"{t} erro: mensagem 'Não foram encontrados metadados!' e Voltar acessível", "Não foram encontrados metadados" in pg.inner_text("body") and pg.locator(".fp-top-back").is_visible(), "")
            ctx.close()
        # CLS (só Chromium)
        if ENGINE == "chromium":
            ctx, st = ctx_for(b, "mac"); pg = ctx.new_page()
            pg.add_init_script("window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}")
            go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play", 3500)
            cls = pg.evaluate("window.__cls"); check(f"{tag} mac1440: deslocamento de layout ao carregar (CLS) baixo", cls < 0.1, f"CLS={cls:.4f}")
            ctx.close()
        b.close()
    json.dump(results, open(f"{OUT}/resultado-ficha-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK")
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    common.BASE = BASE
    run()
