"""Provas da ficha do telemóvel ("Imersiva com separadores") da UI própria, em 412x915 e 390x844 (DPR 2).
 1. Desenho: imagem a ~75%, dois botões redondos de 40 px sem a barra de vidro, título (Outfit 800, 40 px), serviço, meta com chips (só o que se sabe), Ver (52 px, raio 14),
    quatro ações redondas e separadores com sublinhado do acento; tudo cabe sem rolagem lateral e o Ver/ações ficam no primeiro ecrã.
 2. Funcional: Ver/Continuar, Mais tarde (e "Na lista"), Trailer (some sem trailer e as outras repartem-se), Visto (um só ✓ verde; por ver, ícone neutro), Fonte (abre os cartões por
    qualidade e tocar um cartão toca EXATAMENTE essa fonte), separadores (instantâneos, sem mexer no que está por cima), "mais" a expandir, série com "Episódios" (temporadas, episódio -> fontes).
 3. Estados: filme sem trailer/elenco/semelhantes (sem secções vazias), título muito longo, erro de metadados, esqueleto.
 4. Mac/computador INALTERADOS: os mesmos estados em 1440x900, 1280x800 (Mac) e 1280x800 (navegador) contra o ramo principal (BASE_OLD), píxel a píxel.
 5. Capturas (DPR 2) em OUT.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 [CHROME_EXE=/usr/bin/google-chrome] python3 ficha_tel.py
Só dados inventados (api.strem.io, Cinemeta e fontes simulados); nenhum endereço de addon real."""
import json, os, re, sys
from playwright.sync_api import sync_playwright
import ficha_mac as fm
from ficha_mac import check, ctx_for, go, meta_edit, no_progress, no_cast, add_trailer, fail_meta, hang_meta, MOVIE, SERIES, ENGINE, OUT, BASE, BASE_OLD, EXE, mocks, results
import common

fm.PROFILES["phone390"] = dict(fm.PROFILES["phone"], viewport={"width": 390, "height": 844})
PHONES = {"phone412": "phone", "phone390": "phone390"}
CHECK_D = "M5 12.5l4.5 4.5L19 7.5"
LONG = "O Senhor dos Anéis: A Sociedade do Anel (Edição Alargada Realizada e Restaurada em 4K) e Outras Histórias Muito Compridas"

def add_long(d): d["name"] = LONG
def add_age(d): d["certification"] = "M/12"
def photos(d): d["app_extras"] = {"cast": [{"name": n, "photo": "https://images.metahub.space/poster/small/tt0816692/img"} for n in d["cast"][:2]], "directors": [{"name": d["director"][0], "photo": ""}]}
def sim_fail(ctx, st):
    def h(r):
        if "/catalog/" in r.request.url: return r.fulfill(status=500, headers=mocks.CORS, body="erro")
        r.fallback()
    ctx.route(mocks.CINEMETA + "/**", h)
def no_homes(ctx, st):   # sem os inícios do site (candidatos locais): só a rede conta
    ctx.route(re.compile(r".*/data/[a-z]+-home\.json.*"), lambda r: r.fulfill(status=404, body="nao"))
def pt_subs(ctx, st):   # as fontes de sempre mais uma com "Legendas PT" (7 GB, ligação própria para provar que o cartão toca exatamente essa)
    def h(r):
        if r.request.method == "OPTIONS": return r.fulfill(status=204, headers=mocks.CORS)
        u = r.request.url; m = re.search(r"/stream/\w+/([^/]+)\.json", u); base = "https://mock-streams.test" if u.startswith("https://mock-streams.test") else "https://mock-streams2.test"
        l = mocks.streams(base, m.group(1) if m else "")
        if base == mocks.STREAM_BASE: l = l + [{"name": "Torrentio\n[RD+] 1080p", "title": "Interstellar.2014.1080p Legendas PT\n💾 7 GB", "url": "https://cdn.test/pt-sub.mkv"}]
        r.fulfill(status=200, headers={**mocks.CORS, "content-type": "application/json"}, body=json.dumps({"streams": l}))
    ctx.route("https://mock-streams.test/**", h); ctx.route("https://mock-streams2.test/**", h)
def prep_all(*fns):
    def p(ctx, st):
        for f in fns: f(ctx, st)
    return p
def merge_meta(*fns):
    def f(d):
        for g in fns: g(d)
    return meta_edit(f)

def rects(pg):
    return pg.evaluate("""(function(){var q=function(s){var e=document.querySelector(s);if(!e)return null;var r=e.getBoundingClientRect();return [Math.round(r.x*10)/10,Math.round((r.y+scrollY)*10)/10,Math.round(r.width*10)/10,Math.round(r.height*10)/10]};
 return {title:q('.fp-dp-title'),meta:q('.fp-dp-meta'),play:q('.fp-dp-play'),acts:q('.fp-dp-actions'),tabs:q('.fp-dp-tabs'),head:q('.fp-dp-head'),hero:q('.fp-dp-hero')}})()""")

LAYOUT = """(function(){var de=document.scrollingElement,cs=function(s,p){var e=document.querySelector(s);return e?getComputedStyle(e,p||null):null},r=function(s){var e=document.querySelector(s);if(!e)return null;var b=e.getBoundingClientRect();return {x:b.x,y:b.y,w:b.width,h:b.height,r:b.right,b:b.bottom}};
 var top=cs('.fp-top'),tb=cs('.fp-top','::before'),bb=cs('.fp-top-back'),mb=cs('.fp-top-menu'),ti=cs('.fp-dp-title'),pl=cs('.fp-dp-play'),im=cs('.fp-dp-chip.is-imdb'),tab=cs('.fp-dp-tab[aria-selected=true]');
 return {iw:innerWidth,ih:innerHeight,sw:de.scrollWidth,dp:document.documentElement.getAttribute('data-fp-dp'),dw:document.documentElement.getAttribute('data-fp-dw'),
  hero:r('.fp-dp-hero'),back:r('.fp-top-back'),menu:r('.fp-top-menu'),title:r('.fp-dp-title'),play:r('.fp-dp-play'),acts:r('.fp-dp-actions'),tabs:r('.fp-dp-tabs'),meta:r('.fp-dp-meta'),
  beforeDisp:tb&&tb.display,backBg:bb&&bb.backgroundColor,menuBg:mb&&mb.backgroundColor,backR:bb&&bb.borderTopLeftRadius,
  tFont:ti&&ti.fontFamily,tSize:ti&&ti.fontSize,tW:ti&&ti.fontWeight,tClamp:ti&&ti.webkitLineClamp,tAlign:ti&&ti.textAlign,
  pBg:pl&&pl.backgroundColor,pR:pl&&pl.borderTopLeftRadius,imdbBg:im&&im.backgroundColor,imdbFg:im&&im.color,tabBorder:tab&&tab.borderBottomColor,tabBW:tab&&tab.borderBottomWidth,
  chips:Array.from(document.querySelectorAll('.fp-dp-chip')).map(function(e){return e.textContent}),
  acts_t:Array.from(document.querySelectorAll('.fp-dp-act')).map(function(e){var b=e.getBoundingClientRect();return {t:e.textContent.trim(),cx:b.x+b.width/2,ic:e.querySelector('.fp-dp-ic').getBoundingClientRect().width}}),
  tabs_t:Array.from(document.querySelectorAll('.fp-dp-tab')).map(function(e){return e.getAttribute('data-t')}),
  nTopBtn:document.querySelectorAll('.fp-top-btn').length,fsShown:(function(){var f=document.querySelector('.fp-top-fs');return !!(f&&f.offsetParent)})()}})()"""

def played(pg):
    c = pg.evaluate("window.__native||[]"); return c[-1]["a"][0] if c else None

def phone_checks(b, prof_key, t):
    prof = PHONES[prof_key]; shots = prof_key == "phone390" or True
    def sh(pg, name): pg.screenshot(path=f"{OUT}/{ENGINE}-{prof_key}-{name}.png", animations="disabled")

    # ---------- 1. filme com progresso: desenho ----------
    ctx, st = ctx_for(b, prof, prep_all(merge_meta(add_trailer, add_age, photos), pt_subs)); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play", 2800)
    L = pg.evaluate(LAYOUT); iw, ih = L["iw"], L["ih"]
    check(f"{t} filme: desenho do telemóvel ativo (e o largo não)", L["dp"] == "1" and L["dw"] is None, (L["dp"], L["dw"]))
    check(f"{t} filme: 0 erros na consola", not errs, errs[:2])
    check(f"{t} filme: sem rolagem lateral", L["sw"] <= iw, f"sw={L['sw']} iw={iw}")
    check(f"{t} filme: imagem ~75% do primeiro ecrã", abs(L["hero"]["h"] / ih - 0.75) < 0.04 and L["hero"]["w"] == iw and L["hero"]["y"] == 0, f"{L['hero']['h'] / ih:.3f}")
    check(f"{t} filme: dois botões redondos de 40 px (voltar, menu), fundo #0B0B0F99, sem barra de vidro", L["nTopBtn"] == 2 and abs(L["back"]["w"] - 40) < .5 and abs(L["back"]["h"] - 40) < .5 and abs(L["menu"]["w"] - 40) < .5 and L["backR"] == "20px"
          and L["backBg"] == "rgba(11, 11, 15, 0.6)" and L["beforeDisp"] == "none" and not L["fsShown"], (L["nTopBtn"], L["backBg"], L["beforeDisp"], L["back"]))
    check(f"{t} filme: botões nos cantos (16 px) e a 8-60 px do topo", abs(L["back"]["x"] - 16) < 1 and abs(iw - L["menu"]["r"] - 16) < 1 and 8 <= L["back"]["y"] <= 60, (L["back"]["x"], L["back"]["y"]))
    check(f"{t} filme: título Outfit 800, 40 px, centrado, máx. 2 linhas", "Outfit" in L["tFont"] and L["tSize"] == "40px" and L["tW"] == "800" and L["tClamp"] == "2" and abs(L["title"]["x"] + L["title"]["w"] / 2 - iw / 2) < 2, (L["tFont"][:30], L["tSize"], L["tW"]))
    check(f"{t} filme: IMDb amarelo #F5C518 com texto escuro; chips só com dados (IMDb, M/12, 4K, HDR, PT)", L["imdbBg"] == "rgb(245, 197, 24)" and L["chips"] == ["IMDb 8.7", "M/12", "4K", "HDR", "PT"], L["chips"])
    check(f"{t} filme: Ver em toda a largura, 52 px, raio 14, branco", abs(L["play"]["h"] - 52) < .5 and abs(L["play"]["w"] - (iw - 40)) < 1 and L["pR"] == "14px" and L["pBg"] == "rgb(244, 244, 246)", (L["play"]["w"], L["play"]["h"], L["pR"], L["pBg"]))
    labs = [a["t"] for a in L["acts_t"]]
    check(f"{t} filme: quatro ações redondas e legendadas (Na lista, Trailer, Visto, Fonte)", labs == ["Na lista", "Trailer", "Visto", "Fonte"] and all(abs(a["ic"] - 46) < .5 for a in L["acts_t"]), labs)
    cx = [a["cx"] for a in L["acts_t"]]; step = [cx[i + 1] - cx[i] for i in range(3)]
    check(f"{t} filme: ações repartidas por igual", max(step) - min(step) < 1, step)
    check(f"{t} filme: separadores Sobre | Semelhantes | Elenco com sublinhado do acento #E2323A (2 px)", L["tabs_t"] == ["Sobre", "Semelhantes", "Elenco"] and L["tabBorder"] == "rgb(226, 50, 58)" and L["tabBW"] == "2px", (L["tabs_t"], L["tabBorder"], L["tabBW"]))
    check(f"{t} filme: Ver e ações cabem no primeiro ecrã e os separadores começam nele", L["acts"]["b"] <= ih and L["tabs"]["y"] < ih, f"ações b={L['acts']['b']:.0f} tabs y={L['tabs']['y']:.0f} de {ih}")
    check(f"{t} filme: etiqueta 'Continuar' com barra de progresso", "Continuar" in pg.inner_text(".fp-dp-play") and pg.locator(".fp-dp-bar").count() == 1, pg.inner_text(".fp-dp-play"))
    check(f"{t} filme: imagem carregada", pg.evaluate("(function(){var i=document.querySelector('.fp-dp-img');return !!(i&&i.complete&&i.naturalWidth>0&&i.classList.contains('is-ready'))})()"), "")
    check(f"{t} filme: strings em pt-PT (Géneros, Realização)", all(s in pg.inner_text(".fp-dp-dl") for s in ("Géneros", "Realização")) and "Gêneros" not in pg.inner_text("body") and "Direção" not in pg.inner_text("body"), pg.inner_text(".fp-dp-dl")[:80])
    sh(pg, "1-filme-topo")
    pg.screenshot(path=f"{OUT}/{ENGINE}-{prof_key}-1b-filme-pagina.png", full_page=True, animations="disabled")
    # Ver / Continuar: abre os cartões por qualidade
    pg.click(".fp-dp-play"); pg.wait_for_function("document.querySelectorAll('.fp-fs-card').length>=3", timeout=15000)
    check(f"{t} Continuar: abre a janela de fontes (cartões por qualidade)", pg.locator(".fp-fs-card").count() >= 3, pg.locator(".fp-fs-card").count())
    pg.keyboard.press("Escape"); pg.wait_for_timeout(400)
    # Fonte: abre o mesmo seletor e tocar um cartão toca EXATAMENTE essa fonte
    pg.click("[data-fp=choose]"); pg.wait_for_function("document.querySelectorAll('.fp-fs-card').length>=3 && [...document.querySelectorAll('.fp-fs-card')].some(c=>/7 GB/.test(c.textContent))", timeout=15000); pg.wait_for_timeout(900)
    sh(pg, "6-fonte-aberta")
    n_cards = pg.locator(".fp-fs-card").count()
    idx = pg.evaluate("[...document.querySelectorAll('.fp-fs-card')].findIndex(c=>/7 GB/.test(c.textContent))")
    pg.evaluate("window.__native=[]"); pg.click(f".fp-fs-card >> nth={idx}"); pg.wait_for_function("window.__native&&window.__native.length>0", timeout=8000)
    check(f"{t} Fonte: abre o seletor ({n_cards} cartões) e o cartão escolhido (7 GB) toca exatamente essa fonte", idx >= 0 and played(pg) == "https://cdn.test/pt-sub.mkv", (idx, played(pg)))
    ctx.close()

    # ---------- 2. sem progresso: Ver; Mais tarde; Visto ----------
    ctx, st = ctx_for(b, prof, no_progress); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play")
    check(f"{t} sem progresso: 'Ver', sem barra", pg.inner_text(".fp-dp-play").strip() == "Ver" and pg.locator(".fp-dp-bar").count() == 0, pg.inner_text(".fp-dp-play"))
    pg.click(".fp-dp-play"); pg.wait_for_function("document.querySelectorAll('.fp-fs-card').length>=3", timeout=15000); check(f"{t} Ver: abre os cartões", pg.locator(".fp-fs-card").count() >= 3, ""); pg.keyboard.press("Escape"); pg.wait_for_timeout(400)
    check(f"{t} Mais tarde: etiqueta e ícone + antes", "Mais tarde" in pg.inner_text("[data-fp=later]") and pg.locator("[data-fp=later] path[d^='M12 5v14']").count() == 1, pg.inner_text("[data-fp=later]"))
    pg.click("[data-fp=later]"); pg.wait_for_timeout(1500)
    ch = [c for c in st.puts if c.get("_id") == MOVIE]
    check(f"{t} Mais tarde: grava na biblioteca e passa a 'Na lista'", bool(ch) and not ch[-1].get("removed") and "Na lista" in pg.inner_text("[data-fp=later]"), pg.inner_text("[data-fp=later]"))
    pg.click("[data-fp=later]"); pg.wait_for_timeout(1500); ch = [c for c in st.puts if c.get("_id") == MOVIE]
    check(f"{t} Mais tarde: clicar outra vez tira da lista", bool(ch) and ch[-1].get("removed") and "Mais tarde" in pg.inner_text("[data-fp=later]"), pg.inner_text("[data-fp=later]"))
    # Visto: por ver = ícone neutro (sem ✓ nem verde); visto = um só ✓ verde
    vs = "[data-fp=seen]"
    d0 = pg.evaluate(f"document.querySelector('{vs} svg path').getAttribute('d')"); c0 = pg.evaluate(f"getComputedStyle(document.querySelector('{vs} .fp-dp-ic')).color")
    check(f"{t} Visto (por ver): ícone neutro, sem ✓ e sem verde", pg.locator(f"{vs} svg").count() == 1 and d0 != CHECK_D and c0 != "rgb(74, 222, 128)" and "✓" not in pg.inner_text("body") and pg.get_attribute(vs, "aria-pressed") == "false", (d0[:20], c0))
    pg.screenshot(path=f"{OUT}/{ENGINE}-{prof_key}-5a-visto-por-ver.png", clip=pg.evaluate("(function(){var r=document.querySelector('.fp-dp-actions').getBoundingClientRect();return {x:0,y:Math.max(0,r.y-8),width:innerWidth,height:r.height+16}})()"), animations="disabled")
    pg.click(vs); pg.wait_for_timeout(1500)
    ch = [c for c in st.puts if c.get("_id") == MOVIE]; s_ = ch[-1]["state"] if ch else {}
    d1 = pg.evaluate(f"document.querySelector('{vs} svg path').getAttribute('d')"); c1 = pg.evaluate(f"getComputedStyle(document.querySelector('{vs} .fp-dp-ic')).color")
    check(f"{t} Visto: grava e mostra um só ✓ verde #4ADE80", (s_.get("flaggedWatched", 0) > 0 or s_.get("timesWatched", 0) > 0) and pg.locator(f"{vs} svg").count() == 1 and d1 == CHECK_D and c1 == "rgb(74, 222, 128)" and "✓" not in pg.inner_text("body") and pg.get_attribute(vs, "aria-pressed") == "true", (d1[:20], c1, json.dumps(s_)[:80]))
    pg.screenshot(path=f"{OUT}/{ENGINE}-{prof_key}-5b-visto-visto.png", clip=pg.evaluate("(function(){var r=document.querySelector('.fp-dp-actions').getBoundingClientRect();return {x:0,y:Math.max(0,r.y-8),width:innerWidth,height:r.height+16}})()"), animations="disabled")
    pg.click(vs); pg.wait_for_timeout(1500)
    check(f"{t} Visto: clicar outra vez volta a por ver", pg.evaluate(f"document.querySelector('{vs} svg path').getAttribute('d')") != CHECK_D, "")
    # sem trailer: a ação some e as outras repartem-se
    L2 = pg.evaluate(LAYOUT); labs = [a["t"] for a in L2["acts_t"]]; cx = [a["cx"] for a in L2["acts_t"]]; w3 = (L2["iw"] - 40) / 3
    check(f"{t} sem trailer: 3 ações repartidas pela largura toda", pg.locator("[data-fp=trailer]").count() == 0 and len(labs) == 3 and all(abs(cx[i] - (20 + w3 * (i + .5))) < 1.5 for i in range(3)), (labs, cx))
    check(f"{t} sem dados: nada de chips vazios nem de classificação inventada", all(c.strip() for c in L2["chips"]) and not any(re.match(r"^(M/|\+|PG|TV)", c) for c in L2["chips"]) and "PT" not in L2["chips"], L2["chips"])
    ctx.close()

    # ---------- 3. trailer ----------
    ctx, st = ctx_for(b, prof, meta_edit(add_trailer)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=trailer]")
    pg.click("[data-fp=trailer]"); pg.wait_for_timeout(400); op = pg.evaluate("window.__opened")
    # no telemóvel o trailer toca dentro da app (trailer.js; prova própria em trailer_tel.py): já não abre o navegador
    check(f"{t} Trailer: abre dentro da app (sobreposição) e não abre o navegador", op == [] and pg.locator("[data-fp=trailer-view]").count() == 1, op)
    ctx.close()

    # ---------- 4. separadores (filme com elenco, semelhantes e sinopse longa) ----------
    ctx, st = ctx_for(b, prof, merge_meta(add_trailer, photos)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", "[data-fp=tab-sim]", 2500)
    R0 = rects(pg)
    sel_tab = lambda k: f"[data-fp=tab-{k}]"
    check(f"{t} separadores: Sobre ativo à entrada e painéis dos outros escondidos", pg.get_attribute(sel_tab("about"), "aria-selected") == "true" and pg.locator(".fp-dp-panel:visible").count() == 1, "")
    check(f"{t} Sobre: sinopse e Géneros / Realização / Onde", pg.locator(".fp-dp-desc").count() == 1 and pg.locator(".fp-dp-dl dt").all_inner_texts()[:2] == ["Géneros", "Realização"], pg.locator(".fp-dp-dl dt").all_inner_texts())
    # "mais": a sinopse (em português, do ficheiro de dados) passa das 4 linhas
    pg.wait_for_function("document.querySelector('.fp-dp-desc.is-clamped')", timeout=5000)
    h0 = pg.evaluate("document.querySelector('.fp-dp-desc').getBoundingClientRect().height"); lh = pg.evaluate("parseFloat(getComputedStyle(document.querySelector('.fp-dp-desc')).lineHeight)")
    check(f"{t} Sobre: sinopse em 4 linhas com '… mais'", abs(h0 - 4 * lh) < 2 and pg.locator(".fp-dp-more").is_visible(), (h0, lh))
    sh(pg, "2-tab-sobre")
    pg.click(".fp-dp-more"); pg.wait_for_timeout(150); h1 = pg.evaluate("document.querySelector('.fp-dp-desc').getBoundingClientRect().height")
    R1 = rects(pg)
    check(f"{t} 'mais': expande a sinopse inteira e esconde o 'mais'", h1 > h0 + lh * 0.9 and not pg.locator(".fp-dp-more").is_visible() and pg.evaluate("!!document.querySelector('.fp-dp-desc.is-open')"), (h0, h1))
    check(f"{t} 'mais': nada por cima dos separadores se mexe", R0 == R1, (R0, R1))
    pg.click(".fp-dp-desc"); pg.wait_for_timeout(100)
    # Semelhantes
    t0 = pg.evaluate("performance.now()"); pg.click(sel_tab("sim")); vis = pg.evaluate("[...document.querySelectorAll('.fp-dp-panel')].filter(p=>!p.hidden).map(p=>p.getAttribute('data-fp'))"); t1 = pg.evaluate("performance.now()")
    R2 = rects(pg)
    try: pg.wait_for_function("(function(){var s=document.querySelector('.fp-dp-sc .fp-dp-sm');return s&&/IMDb/.test(s.textContent)})()", timeout=6000)
    except Exception: pass
    pg.wait_for_timeout(300)
    ids = pg.eval_on_selector_all(".fp-dp-sc", "e=>e.map(x=>x.getAttribute('data-id'))")
    check(f"{t} Semelhantes: painel instantâneo ({t1 - t0:.0f} ms), grelha de cartazes sem o próprio título nem repetidos", vis == ["panel-sim"] and len(ids) >= 6 and MOVIE not in ids and len(ids) == len(set(ids)) and t1 - t0 < 100, (vis, len(ids)))
    asp = pg.evaluate("(function(){var p=document.querySelector('.fp-dp-poster').getBoundingClientRect();return p.height/p.width})()")
    check(f"{t} Semelhantes: cartazes 2:3 em 3 colunas, 'ano · IMDb' por baixo", abs(asp - 1.5) < .03 and pg.evaluate("new Set([...document.querySelectorAll('.fp-dp-sc')].slice(0,6).map(e=>Math.round(e.getBoundingClientRect().x))).size") == 3 and re.match(r"^\d{4} · IMDb \d", pg.inner_text(".fp-dp-sm") or ""), (asp, pg.inner_text(".fp-dp-sm")))
    check(f"{t} Semelhantes: trocar de separador não mexe em nada por cima", R0 == R2, (R0, R2))
    sh(pg, "3-tab-semelhantes")
    first = ids[0]; pg.click(".fp-dp-sc >> nth=0"); pg.wait_for_function("location.hash.indexOf('%s')>0" % first, timeout=8000)
    check(f"{t} Semelhantes: abre a ficha certa", f"#/detail/movie/{first}" in pg.evaluate("location.hash"), pg.evaluate("location.hash"))
    pg.go_back(); pg.wait_for_selector(".fp-dp-title", timeout=15000); pg.wait_for_timeout(800)
    # Elenco
    pg.click(sel_tab("cast")); R3 = rects(pg); pg.wait_for_timeout(500)
    names = pg.locator(".fp-dp-pn").all_inner_texts(); inis = pg.locator(".fp-dp-av").evaluate_all("e=>e.map(x=>x.firstChild.textContent)")
    check(f"{t} Elenco: avatares redondos com nomes e o realizador marcado 'Realizador'", names == ["Matthew McConaughey", "Anne Hathaway", "Jessica Chastain", "Christopher Nolan"] and pg.locator(".fp-dp-pr").all_inner_texts() == ["Realizador"] and inis[0] == "MM" and inis[3] == "CN", (names, inis))
    r_ = pg.evaluate("(function(){var a=document.querySelector('.fp-dp-av');var c=getComputedStyle(a);return [a.getBoundingClientRect().width,c.borderTopLeftRadius]})()")
    check(f"{t} Elenco: avatar 60 px redondo; a foto (quando existe) esmaece sobre as iniciais", r_[0] == 60 and r_[1] in ("50%", "30px") and pg.locator(".fp-dp-av img").count() >= 2, r_)
    check(f"{t} Elenco: trocar de separador não mexe em nada por cima", R0 == R3, (R0, R3))
    sh(pg, "4-tab-elenco")
    pg.click(sel_tab("about")); pg.wait_for_timeout(100)
    check(f"{t} voltar a Sobre: painel Sobre", pg.evaluate("[...document.querySelectorAll('.fp-dp-panel')].filter(p=>!p.hidden).map(p=>p.getAttribute('data-fp'))") == ["panel-about"], "")
    # teclado nos separadores
    pg.focus(sel_tab("about")); pg.keyboard.press("ArrowRight"); pg.wait_for_timeout(100)
    check(f"{t} separadores: setas mudam de separador e mantêm o foco", pg.get_attribute(sel_tab("sim"), "aria-selected") == "true" and pg.evaluate("document.activeElement.getAttribute('data-fp')") == "tab-sim", pg.evaluate("document.activeElement.getAttribute('data-fp')"))
    ctx.close()

    # ---------- 5. série ----------
    ctx, st = ctx_for(b, prof, meta_edit(add_trailer)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/series/{SERIES}", ".fp-d-ep", 2500)
    L3 = pg.evaluate(LAYOUT)
    check(f"{t} série: 'Episódios' é o primeiro separador e está ativo", L3["tabs_t"][:2] == ["Episódios", "Sobre"] and pg.get_attribute("[data-fp=tab-eps]", "aria-selected") == "true", L3["tabs_t"])
    check(f"{t} série: Ver diz Continuar/Ver + episódio e não há 'Visto' solto", re.match(r"^(Continuar|Ver)\s*· T\d+:E\d+$", pg.inner_text(".fp-dp-play").strip()) is not None and pg.locator("[data-fp=seen]").count() == 0 and len(L3["acts_t"]) == 3, (pg.inner_text(".fp-dp-play"), [a["t"] for a in L3["acts_t"]]))
    check(f"{t} série: temporadas e episódios", pg.locator("[data-fp=season]").count() == 2 and pg.locator(".fp-d-ep").count() == 3, pg.locator(".fp-d-ep").count())
    Rs = rects(pg); sh(pg, "7-serie-episodios")
    pg.click("[data-fp=season] >> nth=1"); pg.wait_for_timeout(500)
    check(f"{t} série: trocar de temporada mostra os episódios dela e mantém o separador", pg.locator(".fp-d-ep[data-vid^='tt0944947:2:']").count() == 3 and pg.get_attribute("[data-fp=tab-eps]", "aria-selected") == "true" and rects(pg) == Rs, pg.locator(".fp-d-ep").count())
    pg.click(".fp-d-ep >> nth=1"); pg.wait_for_selector(".fp-fs-card", timeout=15000); pg.wait_for_selector(".fp-fs-sub", timeout=5000)
    check(f"{t} série: um episódio abre as fontes dele", "T2:E2" in pg.inner_text(".fp-fs-sub"), pg.inner_text(".fp-fs-sub"))
    pg.keyboard.press("Escape"); pg.wait_for_timeout(300)
    pg.click("[data-fp=tab-about]"); pg.wait_for_timeout(200)
    check(f"{t} série: Sobre funciona", pg.locator(".fp-dp-dl").count() == 1 and pg.locator(".fp-d-ep:visible").count() == 0, "")
    pg.click("[data-fp=choose]"); pg.wait_for_selector(".fp-fs-card", timeout=15000)
    check(f"{t} série: Fonte abre as fontes do episódio a ver", "T1:E2" in pg.inner_text(".fp-fs-sub"), pg.inner_text(".fp-fs-sub"))
    ctx.close()

    # ---------- 6. sem trailer, sem elenco e sem semelhantes: nenhuma secção vazia ----------
    ctx, st = ctx_for(b, prof, prep_all(meta_edit(no_cast), sim_fail, no_homes)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play", 2600)
    L4 = pg.evaluate(LAYOUT)
    panels = pg.evaluate("[...document.querySelectorAll('.fp-dp-panel')].map(p=>[p.getAttribute('data-fp'),p.textContent.trim().length>0,p.children.length])")
    check(f"{t} sem trailer/elenco/semelhantes: só 'Sobre' e nenhuma secção vazia", L4["tabs_t"] == ["Sobre"] and pg.locator("[data-fp=trailer]").count() == 0 and pg.locator(".fp-dp-people, .fp-dp-sim").count() == 0 and all(p[1] for p in panels), (L4["tabs_t"], panels))
    check(f"{t} sem trailer/elenco/semelhantes: realização some do Sobre quando não há", "Realização" not in pg.inner_text(".fp-dp-dl"), pg.inner_text(".fp-dp-dl"))
    ctx.close()

    # ---------- 7. título muito longo ----------
    ctx, st = ctx_for(b, prof, meta_edit(add_long)); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play", 2200)
    L5 = pg.evaluate(LAYOUT); fs = float(L5["tSize"][:-2]); lines = pg.evaluate("(function(){var e=document.querySelector('.fp-dp-title');return e.scrollHeight/parseFloat(getComputedStyle(e).lineHeight)})()")
    check(f"{t} título longo: máx. 2 linhas, mais pequeno, sem rolagem lateral, Ver e ações no primeiro ecrã", L5["title"]["h"] <= 2 * fs * 1.12 + 1 and fs < 40 and L5["sw"] <= L5["iw"] and L5["acts"]["b"] <= L5["ih"] and L5["play"]["y"] == L["play"]["y"], (L5["title"]["h"], fs, round(lines, 1), L5["play"]["y"], L["play"]["y"]))
    sh(pg, "8-titulo-longo")
    ctx.close()

    # ---------- 8. erro e esqueleto ----------
    ctx, st = ctx_for(b, prof, fail_meta); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", None, 3500)
    check(f"{t} erro: 'Não foram encontrados metadados!' e Voltar acessível", "Não foram encontrados metadados" in pg.inner_text("body") and pg.locator(".fp-top-back").is_visible(), "")
    ctx.close()
    ctx, st = ctx_for(b, prof, hang_meta); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", None, 1800)
    Rk = rects(pg); check(f"{t} esqueleto: já com a imagem reservada, botão e separadores no sítio", Rk["hero"] is not None and Rk["play"] is not None and abs(Rk["play"][3] - 52) < .5, Rk)
    sh(pg, "9-esqueleto"); ctx.close()

    # ---------- 9. CLS (só Chromium) e chegada com o cartão (hint) ----------
    if ENGINE == "chromium":
        for how in ("url", "cartao", "serie"):
            ctx, st = ctx_for(b, prof); pg = ctx.new_page()
            pg.add_init_script("window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}")
            if how == "cartao":
                pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_timeout(1500)
                pg.evaluate("window.__cls=0"); pg.evaluate("FP.openTitle({id:'%s',type:'movie',name:'Interstellar',poster:'https://images.metahub.space/poster/medium/%s/img'})" % (MOVIE, MOVIE)); pg.wait_for_selector(".fp-dp-play", timeout=15000); pg.wait_for_timeout(3000)
            else:
                go(pg, BASE, f"#/detail/series/{SERIES}" if how == "serie" else f"#/detail/movie/{MOVIE}", ".fp-dp-play", 3500)
            cls = pg.evaluate("window.__cls"); check(f"{t} CLS ao abrir ({how}) = 0", cls < 0.001, f"CLS={cls:.4f}")
            ctx.close()

# ---------- Semelhantes rápidos + fotos do elenco (telemóvel e ecrã largo) ----------
TAP_SIM = """(sel)=>new Promise(res=>{if(!document.querySelector(sel)){res(-2);return}var t0=performance.now();document.querySelector(sel).click();(function f(){var cs=document.querySelectorAll('.fp-dp-panel[data-fp=panel-sim]:not([hidden]) .fp-dp-sc'),ok=cs.length>=6&&!document.querySelector('.fp-dp-sim .fp-dp-sk')&&[].slice.call(cs,0,6).every(function(c){var i=c.querySelector('img');return i&&i.complete&&i.naturalWidth>0&&i.classList.contains('is-ready')});
 if(ok)res(Math.round(performance.now()-t0));else if(performance.now()-t0>9000)res(-1);else requestAnimationFrame(f)})()})"""
CLS_JS = "window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift',buffered:true})}catch(e){}"
def avatars(pg, sel=".fp-dp-av"):
    return pg.evaluate("(function(s){return [...document.querySelectorAll(s)].map(function(a){var i=a.querySelector('img'),r=a.getBoundingClientRect();return {k:a.getAttribute('data-pk'),w:Math.round(r.width),h:Math.round(r.height),ini:a.firstChild&&a.firstChild.textContent,img:!!(i&&i.complete&&i.naturalWidth>0&&i.classList.contains('is-ready'))}})})(%s)" % json.dumps(sel))

def sim_cast_phone(b, prof_key, t):
    prof = PHONES[prof_key]
    # 1. aquecido: a ficha já esteve aberta tempo suficiente; tocar em Semelhantes mostra os cartazes em < 300 ms
    ctx, st = ctx_for(b, prof, None); ctx.add_init_script(CLS_JS); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play", 2500)
    ms = pg.evaluate(TAP_SIM, "[data-fp=tab-sim]")
    check(f"{t} Semelhantes (aquecido): cartazes visíveis em {ms} ms depois do toque (< 300 ms)", 0 <= ms < 300, ms)
    names = pg.eval_on_selector_all(".fp-dp-sn", "e=>e.map(x=>x.textContent)")
    check(f"{t} Semelhantes: 14 cartazes sem repetidos, sem o próprio título, sem esqueletos", len(names) == 14 and len(set(names)) == 14 and "Interstellar" not in names and pg.locator(".fp-dp-sim .fp-dp-sk").count() == 0, names[:4])
    check(f"{t} Semelhantes: 1 pedido por género (3, em vez de 5), do tipo certo", sorted(set(x.split('genre=')[-1] for x in st.cat_hits)) == ["Adventure.json", "Drama.json", "Sci-Fi.json"] and all("/catalog/movie/" in x for x in st.cat_hits), st.cat_hits)
    # 2. Elenco: iniciais já lá, fotos entram por cima sem mexer em nada
    pg.click("[data-fp=tab-cast]")
    try: pg.wait_for_function("document.querySelectorAll('.fp-dp-av img.is-ready').length>=4", timeout=6000)
    except Exception: pass
    av = avatars(pg)
    check(f"{t} Elenco: fotos da Wikipédia nos que têm página (McConaughey, Hathaway, Chastain e Nolan via 2.ª tentativa), iniciais mantidas", [a["img"] for a in av] == [True, True, True, True] and [a["ini"] for a in av] == ["MM", "AH", "JC", "CN"] and all(a["w"] == 60 and a["h"] == 60 for a in av), av)
    nw = len(st.wiki_hits)
    check(f"{t} Elenco: no máximo 2 pedidos à Wikipédia (lote + 2.ª tentativa da desambiguação)", nw == 2, nw)
    cls = pg.evaluate("window.__cls"); check(f"{t} Semelhantes/Elenco: CLS 0 (fotos e cartazes entram sem deslocar)", cls < 0.001, cls)
    check(f"{t} Semelhantes/Elenco: 0 erros na consola", not errs, errs[:2])
    pg.screenshot(path=f"{OUT}/{ENGINE}-{prof_key}-10-elenco-fotos.png", animations="disabled")
    pg.click("[data-fp=tab-sim]"); pg.wait_for_timeout(500); pg.screenshot(path=f"{OUT}/{ENGINE}-{prof_key}-11-semelhantes.png", animations="disabled")
    # 3. cache: outra ficha na mesma sessão pede à rede só o que falta; a mesma ficha outra vez: nada (memória e localStorage)
    c0, w0 = len(st.cat_hits), len(st.wiki_hits)
    pg2 = ctx.new_page(); go(pg2, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play", 1500)
    ms2 = pg2.evaluate(TAP_SIM, "[data-fp=tab-sim]")
    pg2.click("[data-fp=tab-cast]")
    try: pg2.wait_for_function("document.querySelectorAll('.fp-dp-av img.is-ready').length>=4", timeout=6000)
    except Exception: pass
    check(f"{t} cache: a mesma ficha outra vez (nova página): Semelhantes em {ms2} ms, 0 pedidos novos de catálogos e de fotos, fotos de volta", 0 <= ms2 < 300 and len(st.cat_hits) == c0 and len(st.wiki_hits) == w0 and len([a for a in avatars(pg2) if a["img"]]) == 4, (ms2, len(st.cat_hits) - c0, len(st.wiki_hits) - w0))
    ctx.close()
    # 4. um catálogo que nunca responde não prende os outros; e se a rede toda falha, fica a lista local
    for how in ("lento", "falha"):
        def prep(ctx, st, how=how):
            pend = []
            def h(r):
                u = r.request.url
                if r.request.method == "OPTIONS" or "/catalog/" not in u: return r.fallback()
                if how == "falha": return r.fulfill(status=500, headers=mocks.CORS, body="erro")
                if "genre=Drama" in u: pend.append(r); return   # nunca responde
                r.fallback()
            ctx.route(mocks.CINEMETA + "/**", h)
        ctx, st = ctx_for(b, prof, prep); pg = ctx.new_page(); go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dp-play", 800)
        pg.wait_for_selector("[data-fp=tab-sim]", timeout=8000)
        ms = pg.evaluate(TAP_SIM, "[data-fp=tab-sim]")
        check(f"{t} Semelhantes com catálogo {'que não responde' if how == 'lento' else 'a falhar'}: cartazes em {ms} ms (< 1500 ms), sem esperar pelo limite de tempo", 0 <= ms < 1500, ms)
        ctx.close()

def sim_cast_wide(b, wp, t):
    prof = fm.WIDE[wp]
    ctx, st = ctx_for(b, prof, None); ctx.add_init_script(CLS_JS); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-dm-title", 3000)
    n = pg.locator(".fp-dm-rail.is-simrail .fp-dm-card").count()
    check(f"{t} largo filme: fila Semelhantes com {n} cartões (3 pedidos de catálogo)", n == 14 and len(st.cat_hits) == 3, (n, len(st.cat_hits)))
    pg.evaluate("document.querySelector('.fp-dm-rail.is-cast').scrollIntoView({block:'center'})")
    try: pg.wait_for_function("document.querySelectorAll('.fp-dm-rail.is-cast .fp-dp-av img.is-ready').length>=4", timeout=6000)
    except Exception: pass
    av = avatars(pg, ".fp-dm-rail.is-cast .fp-dp-av")
    check(f"{t} largo filme: fila do Elenco com 4 fotos, 88 px, iniciais mantidas", len(av) == 4 and all(a["img"] and a["w"] == 88 for a in av) and [a["ini"] for a in av] == ["MM", "AH", "JC", "CN"], av)
    cls = pg.evaluate("window.__cls"); check(f"{t} largo filme: CLS {cls:.4f} = 0", cls < 0.001, cls)
    check(f"{t} largo filme: sem rolagem lateral e 0 erros", pg.evaluate("document.scrollingElement.scrollWidth<=innerWidth") and not errs, errs[:2])
    pg.screenshot(path=f"{OUT}/{ENGINE}-{wp}-10-elenco-fotos.png", animations="disabled")
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300)
    pg.screenshot(path=f"{OUT}/{ENGINE}-{wp}-11-ficha.png", animations="disabled")
    ctx.close()
    ctx, st = ctx_for(b, prof, None); ctx.add_init_script(CLS_JS); pg = ctx.new_page(); go(pg, BASE, f"#/detail/series/{SERIES}", ".fp-d-ep", 3000)
    check(f"{t} largo série: Episódios, Elenco e Semelhantes por esta ordem (Mac), sem sobreposição", pg.evaluate("(function(){var r=['.fp-dm-rail.is-eps','.fp-dm-rail.is-cast','.fp-dm-rail.is-more'].map(function(s){var e=document.querySelector(s);return e&&e.getBoundingClientRect()});if(r.some(function(x){return !x}))return false;return r[0].top<r[1].top&&r[1].top<r[2].top&&r[1].top>=r[0].bottom-170&&r[2].top>=r[1].bottom-1})()") and pg.evaluate("window.__cls") < 0.001, pg.evaluate("window.__cls"))
    ctx.close()


def maxdiff(a, b):
    import numpy as np
    from PIL import Image
    A = np.asarray(Image.open(a).convert("RGB"), dtype=np.int16); B = np.asarray(Image.open(b).convert("RGB"), dtype=np.int16)
    return int(np.abs(A - B).max()) if A.shape == B.shape else 255

CUT_JS = "(function(){var t=[];['.fp-dm-badges','.fp-dm-desc','.fp-dm-play'].forEach(function(s){var e=document.querySelector(s);if(e)t.push(Math.round(e.getBoundingClientRect().top))});return t.length?Math.min.apply(null,t):0})()"
def shot_top(b, base, prof, name, path):
    """como fm.shot, mas devolve a altura (px) em que começam as etiquetas/sinopse/botão: só o que está ACIMA muda zero (por baixo há agora a fila do Elenco e os Semelhantes mais rápidos)"""
    prep, hash_, sel, extra = fm.STATES[name]
    ctx, st = ctx_for(b, prof, prep); pg = ctx.new_page()
    try:
        go(pg, base, hash_, sel, 3500 if extra == "erro" else (2500 if name == "esqueleto" else 2200))
        if extra == "fontes":
            cut = pg.evaluate("(function(){var r=document.querySelector('.fp-dm-rail');return r?Math.round(r.getBoundingClientRect().top):0})()"); fm.open_sheet(pg)
        else:
            try: pg.wait_for_function("(function(){var b=document.querySelector('.fp-dm-badges');return !b||!b.classList.contains('is-empty')})()", timeout=6000)
            except Exception: pass
            pg.wait_for_timeout(400)
        pg.add_style_tag(content=".fp-d-sk,.fp-dm-sk{animation:none!important}")
        if extra != "fontes":
            try: pg.wait_for_function("document.getAnimations().filter(function(a){var t=a.effect&&a.effect.getComputedTiming();return a.playState==='running'&&t&&isFinite(t.endTime)}).length===0", timeout=5000)
            except Exception: pass
            pg.wait_for_timeout(300)
        if extra != "fontes": cut = pg.evaluate(CUT_JS) if extra != "erro" and name != "esqueleto" else 0
        pg.screenshot(path=path, animations="disabled")
    finally: ctx.close()
    return cut

def mac_unchanged(b):
    """O Mac/computador mantém o desenho; muda só o que o pedido autorizou: a fila do Elenco por baixo e os Semelhantes mais depressa. Por isso compara-se (px a px) tudo o que está acima das etiquetas/sinopse/botão e, nos estados sem fila (erro, esqueleto, janela de fontes), o ecrã inteiro."""
    print("INFO o desenho largo mudou de propósito (mac-ajustes: primeiro ecrã livre, convite, sem barra lateral): a prova passou para mac_ajustes.py; o telemóvel continua igual (ver lá)"); return
    if not BASE_OLD: print("INFO sem BASE_OLD: a prova do Mac inalterado não correu"); return
    from PIL import Image
    for wp, prof in fm.WIDE.items():
        for name in fm.STATES:
            if name == "fontes": continue   # a janela de fontes tem a sua própria prova (fontes_web.py, 122 verificações); o foco do 1.º cartão difere com o momento em que a ficha por baixo se redesenha
            pa, pb = f"{OUT}/{ENGINE}-{wp}-{name}-antes.png", f"{OUT}/{ENGINE}-{wp}-{name}-depois.png"
            try:
                ca = shot_top(b, BASE_OLD, prof, name, pa); cb = shot_top(b, BASE, prof, name, pb)
                A = Image.open(pa).convert("RGB"); B = Image.open(pb).convert("RGB")
                cut = min(ca, cb) if (ca and cb) else A.size[1]
                if ca and cb and abs(ca - cb) > 0: check(f"{ENGINE} {wp} {name}: o bloco de cima começa no mesmo sítio ({ca} x {cb} px)", False, (ca, cb)); continue
                if name == "erro":
                    # a caixa vazia (images/empty.png) é ilustração própria desde a limpeza do Stremio: só ela pode diferir (fica no centro, 220 px no máximo); o resto tem de ser igual à main
                    from PIL import ImageChops
                    bb = ImageChops.difference(A, B).getbbox(); W = A.size[0]
                    check(f"{ENGINE} {wp} {name}: Mac/computador igual à main, a não ser a caixa vazia ({bb})", bb is None or (bb[0] >= W / 2 - 150 and bb[2] <= W / 2 + 150 and bb[3] - bb[1] <= 220), str(bb)); continue
                A.crop((0, 0, A.size[0], cut)).save(pa.replace(".png", "-c.png")); B.crop((0, 0, B.size[0], cut)).save(pb.replace(".png", "-c.png"))
                pct, n = fm.exact(pa.replace(".png", "-c.png"), pb.replace(".png", "-c.png"), f"{OUT}/{ENGINE}-{wp}-{name}-dif.png")
                import numpy as np
                mx = int(np.abs(np.asarray(A.crop((0, 0, A.size[0], cut)), dtype=np.int16) - np.asarray(B.crop((0, 0, B.size[0], cut)), dtype=np.int16)).max())
                check(f"{ENGINE} {wp} {name}: Mac/computador igual à main acima das filas ({cut} px, {n} px a diferir, {pct:.4f}%, máx. {mx}/255)", pct <= 0.02 and mx <= 24, f"{n} px")
                if wp == "mac1440" and name in ("filme-progresso", "serie"): os.replace(pb, f"{OUT}/{ENGINE}-mac-inalterado-{name}.png")
            except Exception as e: check(f"{ENGINE} {wp} {name}: Mac inalterado", False, repr(e))

def run():
    with sync_playwright() as p:
        kw = {"executable_path": EXE, "args": ["--no-sandbox"]} if EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for pk in PHONES:
            try: phone_checks(b, pk, f"{ENGINE} {pk}")
            except Exception as e: check(f"{ENGINE} {pk}: prova inteira", False, repr(e)[:280])
            try: sim_cast_phone(b, pk, f"{ENGINE} {pk}")
            except Exception as e: check(f"{ENGINE} {pk}: Semelhantes e Elenco", False, repr(e)[:280])
        for wp in ("mac1440", "mac1280"):
            try: sim_cast_wide(b, wp, f"{ENGINE} {wp}")
            except Exception as e: check(f"{ENGINE} {wp}: Semelhantes e Elenco (largo)", False, repr(e)[:280])
        if not os.environ.get("SKIP_MAC"): mac_unchanged(b)
        b.close()
    json.dump(results, open(f"{OUT}/resultado-ficha-tel-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK")
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    common.BASE = BASE
    run()
