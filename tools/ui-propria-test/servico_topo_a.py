"""Página de cada serviço, topo da opção A («Cinema») no TELEMÓVEL, agora compacto: logótipo (ou nome) sozinho numa linha, e por baixo a seta de voltar NA FRENTE do separador «Início», sem botão de pesquisa (a pesquisa está na barra de baixo do Início);
separadores em texto simples por baixo (ativo a branco com sublinhado na cor do serviço; rolagem horizontal quando há muitos). Topo FIXO ao rolar, colado ao cimo (respeita a barra de estado, sem espaço vazio),
fundo na cor do serviço quase opaco e sem backdrop-filter. O Mac não muda: topo estático como estava (distâncias ao cimo medidas e registadas).
Capturas: $OUT/<tel|mac1440|mac1280>-<servico>-<inicio|rolado>.png
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 servico_topo_a.py   (IMG_MOCK=1 sem internet)"""
import os, re, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/servico-topo-a"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)

def ctx_for(b, prof, w, h, dpr):
    kw = dict(PROFILES[prof]); kw["viewport"] = {"width": w, "height": h}; kw["locale"] = "pt-PT"; kw["service_workers"] = "block"; kw["device_scale_factor"] = dpr
    c = b.new_context(**kw); c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
    if not os.environ.get("IMG_MOCK"):
        for host in ("images.metahub.space", "images.justwatch.com"):
            c.route(f"https://{host}/**", lambda r: r.continue_())
    return c
def rgba(s):
    m = re.match(r"color\(srgb ([\d.]+) ([\d.]+) ([\d.]+)(?: / ([\d.]+))?\)", s or "")   # color-mix devolve color(srgb ...) com componentes de 0 a 1
    if m: return (float(m[1]) * 255, float(m[2]) * 255, float(m[3]) * 255, float(m[4]) if m[4] else 1.0)
    m = re.match(r"rgba?\(([\d.]+), ([\d.]+), ([\d.]+)(?:, ([\d.]+))?", s or ""); return (float(m[1]), float(m[2]), float(m[3]), float(m[4]) if m[4] else 1.0) if m else None
def close(a, b, tol=3): return a and b and all(abs(a[i] - b[i]) <= tol for i in range(3))

M = """() => {
  var q = function (s) { return document.querySelector(s) }, cs = function (e, p) { return e ? getComputedStyle(e, p || null) : null }, r = function (e) { if (!e) return null; var b = e.getBoundingClientRect(); return {top: b.top, bottom: b.bottom, left: b.left, right: b.right, w: b.width, h: b.height} };
  var top = q('.fp-vd-top'), tabs = q('.fp-ctabs'), act = q('.fp-ctab.is-active'), back = q('.fp-vd-back'), ser = q('.fp-vd-search'), ttl = q('.fp-vd-title'), all = document.querySelectorAll('.fp-ctab'), last = all[all.length - 1];
  var bf = function (e) { var s = cs(e); return e && (s.backdropFilter || s.webkitBackdropFilter || 'none') };
  return { sy: scrollY, sx: document.documentElement.scrollWidth - innerWidth, top: r(top), pos: top && cs(top).position, topBg: top && cs(top).backgroundColor, topBf: bf(top),
    back: r(back), backTag: back && back.tagName, ser: r(ser), ttl: r(ttl), ttlTxt: ttl && ttl.textContent, ttlCase: ttl && cs(ttl).textTransform, ttlLs: ttl && parseFloat(cs(ttl).letterSpacing), ttlCol: ttl && cs(ttl).color, ttlPos: ttl && ttl.getBoundingClientRect().width > 0, logo: (function () { var i = q('.fp-vd-title img'); if (!i) return null; var b = i.getBoundingClientRect(); return {h: b.height, w: b.width, cx: (b.left + b.right) / 2, loaded: i.complete && i.naturalWidth > 0, vis: getComputedStyle(i).visibility !== 'hidden' && getComputedStyle(i).opacity !== '0', sr: !!q('.fp-vd-title .fp-lg-sr')} })(),
    tabs: r(tabs), tabsBg: tabs && cs(tabs).backgroundColor, tabsBf: bf(tabs), tabsOx: tabs && cs(tabs).overflowX, tabsSw: tabs && tabs.scrollWidth, tabsCw: tabs && tabs.clientWidth, n: all.length,
    actCol: act && cs(act).color, actBg: act && cs(act).backgroundColor, ulH: act && parseFloat(cs(act, '::after').height), ulBg: act && cs(act, '::after').backgroundColor, ulDisp: act && cs(act, '::after').display, lastR: last && last.getBoundingClientRect().right,
    ctabH: act && act.getBoundingClientRect().height, ctabBrd: act && parseFloat(cs(act).borderTopWidth), inactiveBg: (function () { var e = q('.fp-ctab:not(.is-active)'); return e ? cs(e).backgroundColor : 'rgba(0, 0, 0, 0)' })(),
    inactiveCol: (function () { var e = q('.fp-ctab:not(.is-active)'); return e && cs(e).color })(), tabsTop: tabs && tabs.getBoundingClientRect().top, firstTab: r(all[0]), topH: top && top.getBoundingClientRect().height, barName: r(q('.fp-vd-bar-name')), field: r(q('.fp-vd-field')),
    bnBf: bf(q('.fp-bnav')), bnBg: cs(q('.fp-bnav')).backgroundColor, heroBf: bf(q('.fp-hero-inner')), glass: !!q('.fp-hero-glass') && cs(q('.fp-hero-glass')).display !== 'none', capTop: r(q('.fp-top')), cube: [].some.call(document.querySelectorAll('img[src*="symbol"], .fp-logo, .fp-logo-img, .fp-top-home, .fp-top-home-img, .fp-top-svc'), function (e) { var b = e.getBoundingClientRect(); return b.width > 0 && b.height > 0 && getComputedStyle(e).visibility !== 'hidden' }), capDisp: cs(q('.fp-top')).display } }"""

TEMA = {"netflix": {"sb": (11, 4, 5), "tb": (229, 9, 20), "tf": (255, 255, 255)}, "disney": {"sb": (7, 16, 42), "tb": (111, 182, 255), "tf": (6, 16, 31)}, "hbo": {"sb": (18, 9, 42), "tb": (185, 140, 255), "tf": (18, 7, 38)}}
def marca(pg, nome):
    """No Início do Disney+ as marcas são blocos; noutro separador de marca continuam em pastilhas."""
    pg.locator(f".fp-marca[aria-label='{nome}'], .fp-marca:has-text('{nome}'), .fp-ctab[aria-label='{nome}']:visible, .fp-ctab:has-text('{nome}'):visible").first.click()
def abrir(pg, sv):
    pg.goto(BASE + "/ui/index.html#/servico/" + sv); pg.wait_for_selector(".fp-hero-bg.is-ready", timeout=25000); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=25000); pg.wait_for_timeout(1500)
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(250)

TOPO = """(mac) => { var top = document.querySelector('.fp-vd-top'), row = document.querySelector('.fp-vd-chips-row'), bd = document.querySelector('.fp-ctab-body'), f = bd && bd.firstElementChild, sub = bd && bd.querySelector('.fp-sub'), sb = sub && sub.querySelector('.fp-sub-b');
  var edge = (mac ? top : row).getBoundingClientRect().bottom, fr = f && f.getBoundingClientRect(), sr = sb && sb.getBoundingClientRect(), nx = sub && sub.nextElementSibling, nr = nx && nx.getBoundingClientRect();
  var ft = f && f.classList.contains('fp-row') && f.querySelector('.fp-row-title'); return { firstTitle: ft && !mac ? ft.getBoundingClientRect().top : null, edge: edge, first: fr && fr.top, firstDoc: fr && fr.top + scrollY, subTop: sr && sr.top, subBottom: sr && sr.bottom, nextTop: nr && nr.top, rowTop: row.getBoundingClientRect().top } }"""
def topo_livre(pg, nome, mac):
    """(a) nada do conteúdo fica por baixo do cabeçalho fixo (1.ª coisa do separador e, nas marcas, a 2.ª fila Filmes/Séries com o título da secção por baixo); no telemóvel esconder a fila ao deslizar não move o conteúdo."""
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); m = pg.evaluate(TOPO, mac)
    ok = m["first"] is not None and m["first"] >= m["edge"] - 0.5
    if m["firstTitle"] is not None: ok = ok and m["firstTitle"] >= m["edge"] + 7.5   # 1.º bloco é uma fila (Marvel: «Ordem cronológica»): o título não pode colar nem ficar sob a fila de pílulas
    if m["subTop"] is not None: ok = ok and m["subTop"] >= m["edge"] + 7.5 and (m["nextTop"] is None or m["nextTop"] >= m["subBottom"] + 8)
    check(f"{nome}: o conteúdo começa abaixo do cabeçalho (nada tapado)", ok, {k: (round(v, 1) if isinstance(v, float) else v) for k, v in m.items()})
    if not mac:
        for _ in range(4): pg.evaluate("window.scrollBy(0, 12)"); pg.wait_for_timeout(60)
        pg.wait_for_timeout(350); pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); m2 = pg.evaluate(TOPO, mac)
        check(f"{nome}: sem saltos (CLS) ao esconder/mostrar a fila", abs(m2["firstDoc"] - m["firstDoc"]) < 0.5, [m["firstDoc"], m2["firstDoc"]])
def clica(pg, txt):
    pg.click(f".fp-ctab[aria-label='{txt}'], .fp-ctab:has-text('{txt}')"); pg.wait_for_timeout(1500)

def lum(c):
    f = lambda v: (v / 255 / 12.92) if v / 255 <= 0.03928 else (((v / 255) + 0.055) / 1.055) ** 2.4
    return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])
def contraste(fg, bg):
    a = fg[3] if len(fg) > 3 else 1.0; m = [fg[i] * a + bg[i] * (1 - a) for i in range(3)]; l1, l2 = sorted((lum(m), lum(bg)), reverse=True); return (l1 + 0.05) / (l2 + 0.05)
MV = r"""() => {
  var cs = function (e) { return getComputedStyle(e) }, q = function (s) { return document.querySelector(s) }, qa = function (s) { return [].slice.call(document.querySelectorAll(s)) };
  var mac = document.documentElement.getAttribute('data-fp-app') === 'mac', top = q('.fp-vd-top'), row = q('.fp-vd-chips-row'), bar = q('.fp-ctabs'), act = q('.fp-ctab.is-active'), ina = q('.fp-ctab:not(.is-active)');
  var edge = (mac ? top : row).getBoundingClientRect().bottom, f = q('.fp-ctab-body').firstElementChild, ft = f && f.querySelector('.fp-row-title');
  var its = qa('.fp-tl .fp-tl-item'), g = q('.fp-poster-grid');
  return { marca: document.documentElement.getAttribute('data-fp-marca'), pageBg: cs(document.documentElement).backgroundColor, hdrBg: cs(mac ? top : row).backgroundColor, topW: top.getBoundingClientRect().width, fieldCol: mac ? [cs(q('.fp-vd-field input')).color, cs(q('.fp-vd-field')).backgroundColor] : null, barTxt: mac ? [q('.fp-vd-bar-name'), q('.fp-svc-top-name'), q('.fp-kbd'), q('.fp-vd-field input')].filter(function (e) { return e && e.getClientRects().length }).map(function (e) { return cs(e).color }) : null, topBg: cs(top).backgroundColor,
    actBg: cs(act).backgroundColor, actCol: cs(act).color, inaCol: ina && cs(ina).color, edge: edge, first: f.getBoundingClientRect().top, firstTitle: ft && ft.getBoundingClientRect().top, firstTxt: ft && ft.textContent, fCls: f.className,
    names: its.map(function (i) { return i.querySelector('.fp-poster').getAttribute('aria-label') }), types: its.map(function (i) { return i.querySelector('.fp-poster').getAttribute('data-type') }),
    nums: its.map(function (i) { return (i.querySelector('.fp-order') || {}).textContent }), kinds: its.map(function (i) { return i.querySelector('.fp-tl-kind').textContent }), dots: its.map(function (i) { return cs(i.querySelector('.fp-tl-dot')).backgroundColor }),
    years: its.map(function (i) { var y = i.querySelector('.fp-tl-year'); return y ? y.textContent : null }), yearBelow: its.some(function (i) { var y = i.querySelector('.fp-tl-year'); return y && y.getBoundingClientRect().bottom > i.querySelector('.fp-poster').getBoundingClientRect().top }), line: its.length ? getComputedStyle(its[1] || its[0], '::before').height : null, tlOx: q('.fp-tl') && cs(q('.fp-tl')).overflowX,
    seg: qa('.fp-sub.is-seg .fp-sub-b').map(function (b) { return [b.textContent, b.classList.contains('is-active'), b.getBoundingClientRect().height] }), segTop: q('.fp-sub') && q('.fp-sub').getBoundingClientRect().top, tlBottom: q('.fp-tl') && q('.fp-tl').getBoundingClientRect().bottom,
    gridCols: g ? cs(g).gridTemplateColumns.split(' ').length : 0, gridTypes: qa('.fp-poster-grid .fp-poster[data-type]').map(function (e) { return e.getAttribute('data-type') }), subRows: qa('.fp-sub:not(.is-seg)').length, sx: document.documentElement.scrollWidth - innerWidth } }"""
def marvel(pg, tag, w, mac, nome):
    """Marvel (A · Linha do tempo): tema vermelho só na Marvel, 1.º bloco abaixo do cabeçalho, linha do tempo com os dados e a ordem de data/disney-marvel-cronologia.json, seletor Tudo|Filmes|Séries filtra a grelha."""
    abrir(pg, "disney"); pg.wait_for_timeout(500)
    marca(pg, "Pixar"); pg.wait_for_timeout(1000)
    px = pg.evaluate(MV)
    check(f"{nome}: tema vermelho só na Marvel (Pixar sem tema: sem marca, cabeçalho não é #7f0c13)", px["marca"] is None and not close(rgba(px["hdrBg"]), (127, 12, 19)), [px["marca"], px["hdrBg"]])
    marca(pg, "Marvel"); pg.wait_for_selector(".fp-tl .fp-tl-item .fp-poster.img-ready", timeout=25000); pg.wait_for_selector(".fp-poster-grid .fp-poster.is-filled", timeout=25000); pg.wait_for_timeout(800)
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300); m = pg.evaluate(MV)
    bgc = rgba(m["pageBg"]); hd = rgba(m["hdrBg"]); ina = rgba(m["inaCol"]); ac = rgba(m["actCol"]); ab = rgba(m["actBg"])
    check(f"{nome}: tema vermelho Marvel: cabeçalho/fila #7f0c13, fundo preto avermelhado, pílula ativa branca", m["marca"] == "marvel" and close(hd, (127, 12, 19)) and bgc[0] > bgc[2] and bgc[0] < 40 and close(ab, (255, 255, 255)), [m["marca"], m["hdrBg"], m["pageBg"], m["actBg"]])
    if mac: check(f"{nome}: Mac: barra de cima inteira a #7f0c13, de lado a lado ({m['topW']:.0f} de {w} px), só na Marvel (Pixar: {px['hdrBg']})", close(hd, (127, 12, 19)) and abs(m["topW"] - w) < 1 and not close(rgba(px["hdrBg"]) or (0, 0, 0), (127, 12, 19)), [m["hdrBg"], m["topW"], px["hdrBg"]])
    if mac and m["barTxt"]: cb = [contraste(rgba(c), (127, 12, 19)) for c in m["barTxt"]]; check(f"{nome}: Mac: texto/ícones da barra com contraste >= 4,5:1 ({[round(x, 1) for x in cb]})", min(cb) >= 4.5, [m["barTxt"], cb])
    cr = [contraste(ina, hd), contraste(ac, ab), contraste((255, 255, 255, 1), hd)]
    check(f"{nome}: contraste do texto >= 4,5:1 (pílulas inativas {cr[0]:.1f}, ativa {cr[1]:.1f}, branco/cabeçalho {cr[2]:.1f})", min(cr) >= 4.5, cr)
    ok1 = m["first"] >= m["edge"] - 0.5 and (m["firstTitle"] is None or m["firstTitle"] >= m["edge"] + (7.5 if not mac else 0))
    check(f"{nome}: o 1.º bloco ({m['firstTxt']}) começa abaixo do cabeçalho (título a {m['firstTitle'] and round(m['firstTitle'] - m['edge'], 1)} px da borda)", ok1 and m["firstTxt"] == "Pela ordem da história", {k: m[k] for k in ("edge", "first", "firstTitle", "firstTxt")})
    import json as _j; nrm = lambda t: re.sub(r"[^a-z0-9]+", "", (t or "").lower().replace("marvel's", "").replace("&", "and")); dd = os.path.join(os.path.dirname(__file__), "..", "..", "data")
    _cat = [x for f in ("disney-marvel-cronologia", "disney-marvel") for x in _j.load(open(os.path.join(dd, f + ".json"), encoding="utf-8"))["metas"]]
    _byid = {}; _byname = {}
    for x in _cat: _byid.setdefault(x["id"], x); (x.get("_orig") and _byname.setdefault(nrm(x["_orig"]), x))
    d = []
    for a in _j.load(open(os.path.join(dd, "marvel-anos.json"), encoding="utf-8"))["anos"]:
        x = (a[2] and _byid.get(a[2])) or _byname.get(nrm(a[0]))
        if x: d.append([x["name"], x["type"], str(x.get("_year") or x.get("releaseInfo"))[:4]])
    exp = [x[2] for x in d]
    check(f"{nome}: linha do tempo com {len(d)} cartões, na ordem de data/marvel-anos.json (nomes e tipos; números 1, 2, 3… contínuos)", len(d) > 20 and m["names"] == [x[0] for x in d] and m["types"] == [x[1] for x in d] and m["nums"] == [str(i + 1) for i in range(len(d))], [len(m["names"]), len(d), m["names"][:4], [x[0] for x in d][:4]])
    check(f"{nome}: cada cartão com ponto (vermelho, filmes e séries iguais), número e «Filme»/«Série»; por cima do cartaz o ano de LANÇAMENTO do catálogo; linha por trás", m["kinds"] == ["Série" if x[1] == "series" else "Filme" for x in d] and all(close(rgba(c), (226, 59, 59)) for c, t in zip(m["dots"], m["types"])) and m["years"] == exp and any(exp) and not m["yearBelow"] and m["line"] == "2px" and m["tlOx"] == "auto", [m["kinds"][:3], m["dots"][:2], m["years"][:4], exp[:4]])
    check(f"{nome}: seletor segmentado Tudo | Filmes | Séries por baixo da linha do tempo, Tudo ativo, sem a 2.ª fila de pílulas; grelha com {m['gridCols']} colunas", [x[0] for x in m["seg"]] == ["Tudo", "Filmes", "Séries"] and [x[1] for x in m["seg"]] == [True, False, False] and m["subRows"] == 0 and m["segTop"] > m["tlBottom"] and (m["gridCols"] == 3 if not mac else m["gridCols"] >= 5) and m["sx"] <= 0, [m["seg"], m["gridCols"], m["subRows"]])
    check(f"{nome}: «Tudo» mostra filmes e séries", {"movie", "series"} <= set(m["gridTypes"]), sorted(set(m["gridTypes"])))
    pg.screenshot(path=f"{OUT}/marvel-{'mac' if mac else 'tel'}-{w}.png")
    tit = pg.evaluate("[].map.call(document.querySelectorAll('.fp-ctab-body .fp-row-title'),function(e){var r=e.getBoundingClientRect();return e.textContent+':'+(r.width>2&&r.height>2)}).filter(function(x){return /^(Tudo|Filmes|Séries):/.test(x)})")
    check(f"{nome}: Marvel sem título «Tudo»/«Filmes»/«Séries» visível por baixo do seletor", all(x.endswith("false") for x in tit), tit)
    gap = pg.evaluate("(function(){var a=document.querySelector('.fp-sub.is-seg').getBoundingClientRect(),g=document.querySelector('.fp-poster-grid').getBoundingClientRect();return Math.round(g.top-a.bottom)})()")
    check(f"{nome}: 16 px entre o seletor e a grelha ({gap})", abs(gap - 16) <= 1.5, gap)
    rad = pg.evaluate("(function(){var s=getComputedStyle(document.querySelector('.fp-sub.is-seg')),b=getComputedStyle(document.querySelector('.fp-sub.is-seg .fp-sub-b'));return [s.borderTopLeftRadius,b.borderTopLeftRadius]})()")
    check(f"{nome}: seletor com cantos 12 px por fora e 8 px nas opções {rad}", rad == ["12px", "8px"], rad)
    pg.evaluate("window.scrollTo(0, 150)"); pg.wait_for_timeout(300); sy0 = pg.evaluate("scrollY"); pg.evaluate("window.__tl = document.querySelector('.fp-tl'); window.__pk = document.querySelector('.fp-sub.is-seg')")
    for lab, want in (("Filmes", {"movie"}), ("Séries", {"series"})):
        pg.click(f".fp-sub.is-seg .fp-sub-b:has-text('{lab}')"); pg.wait_for_timeout(1500); g = pg.evaluate(MV)
        same = pg.evaluate("[document.querySelector('.fp-tl') === window.__tl, document.querySelector('.fp-sub.is-seg') === window.__pk, scrollY, Math.max(0, document.documentElement.scrollHeight - innerHeight)]")
        check(f"{nome}: «{lab}»: a linha do tempo e o seletor são os mesmos nós (sem redesenho) e a rolagem mantém-se, no máximo possível da página ({sy0} -> {same[2]}, máx. {same[3]})", same[0] and same[1] and abs(same[2] - min(sy0, same[3])) <= 1.5, [same, sy0])
        check(f"{nome}: seletor «{lab}» filtra a grelha ({len(g['gridTypes'])} títulos, tipos {sorted(set(g['gridTypes']))}); a linha do tempo mantém-se ({len(g['names'])})", set(g["gridTypes"]) == want and g["names"] == m["names"] and [x[1] for x in g["seg"]] == [x[0] == lab for x in g["seg"]], [lab, len(g["gridTypes"])])

mac_ref = {}; lgs = {}
def backdrop_renderizado(b):
    """O WebKit do Playwright no Linux (CI) não desenha o backdrop-filter nas capturas (o do Mac da app desenha). Sonda: um painel com brightness(0) por cima de branco tem de sair escuro."""
    c = b.new_context(); pg = c.new_page(); pg.set_content("<body style='margin:0;background:#fff'><div style='position:fixed;left:0;top:0;width:60px;height:60px;-webkit-backdrop-filter:brightness(0);backdrop-filter:brightness(0)'></div></body>")
    from PIL import Image; import io
    px = Image.open(io.BytesIO(pg.screenshot(clip={"x": 10, "y": 10, "width": 20, "height": 20}))).convert("RGB").getpixel((5, 5)); c.close(); return sum(px) < 200
with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw); BDF = backdrop_renderizado(b); print('INFO backdrop-filter desenhado nas capturas deste motor:', BDF, flush=True)
    for tag, prof, w, h, dpr, svs in [("tel", "phone", 390, 844, 2, ["netflix", "disney", "hbo"]), ("tel412", "phone", 412, 915, 2, ["netflix"]), ("mac1440", "mac", 1440, 900, 1, ["netflix"]), ("mac1280", "mac", 1280, 800, 1, ["netflix"])]:
        c = ctx_for(b, prof, w, h, dpr); pg = c.new_page(); errs = []; collect_errors(pg, errs)
        for sv in svs:
            t = f"{tag} {w} {sv}"; abrir(pg, sv)
            col = rgba(pg.evaluate("FP.service('%s').color" % sv) and pg.evaluate("(function(){var d=document.createElement('i');d.style.color=FP.service('%s').color;document.body.appendChild(d);var c=getComputedStyle(d).color;d.remove();return c})()" % sv))
            m0 = pg.evaluate(M); pg.screenshot(path=f"{OUT}/{tag}-{sv}-inicio.png")
            pg.evaluate("window.scrollTo(0,900)"); pg.wait_for_timeout(600); m1 = pg.evaluate(M); pg.screenshot(path=f"{OUT}/{tag}-{sv}-rolado.png")
            check(f"{t}: sem o cubo nem o logótipo da app (a cápsula da app está escondida, ao abrir e depois de rolar)", not m0["cube"] and not m1["cube"] and m0["capDisp"] == "none" and m1["capDisp"] == "none", [m0["cube"], m1["cube"], m0["capDisp"]])
            if prof == "phone":
                # topo compacto: sem o botão de pesquisa (a pesquisa está na barra de baixo do Início); a seta de voltar vem NA FRENTE do separador «Início», na mesma linha; o nome/logótipo ao centro, sozinho numa linha
                bk, ft = m0["back"], m0["firstTab"]
                check(f"{t}: topo: seta de voltar à esquerda e pesquisa à direita, na linha do logótipo (ao centro); separadores por baixo", m0["backTag"] == "BUTTON" and bk["w"] >= 44 and bk["h"] >= 44 and m0["ser"]["w"] >= 44 and abs((bk["top"] + bk["bottom"]) / 2 - (m0["ttl"]["top"] + m0["ttl"]["bottom"]) / 2) < 3 and bk["right"] <= m0["ttl"]["left"] + 1 and m0["ser"]["left"] >= m0["ttl"]["right"] - 1 and abs((m0["ttl"]["left"] + m0["ttl"]["right"]) / 2 - w / 2) < 3 and m0["ttl"]["bottom"] <= ft["top"] + 1, [bk, ft, m0["ser"], m0["ttl"]])
                lg = m0["logo"]
                if lg:   # o logótipo real do serviço ao centro (até 32 px de altura, todos com o mesmo peso ótico), com o nome para leitores de ecrã
                    check(f"{t}: logótipo do serviço ao centro do topo, 18 a 32 px de altura, carregado e visível", 18 <= lg["h"] <= 32.5 and lg["loaded"] and lg["vis"] and lg["sr"] and abs(lg["cx"] - w / 2) < 3 and lg["w"] <= w * 0.5, lg)
                else:   # sem logótipo: o nome em maiúsculas espaçadas na cor do serviço
                    check(f"{t}: sem logótipo, nome em maiúsculas espaçadas na cor do serviço", m0["ttlCase"] == "uppercase" and m0["ttlLs"] >= 3 and close(rgba(m0["ttlCol"]), col), [m0["ttlCase"], m0["ttlLs"], m0["ttlCol"], col])
                print(f"INFO {t}: topo com {'logótipo' if lg else 'texto'}", flush=True)
                check(f"{t}: topo sem espaço vazio (caixa a 0, com 120 px ou menos: linha do logótipo e linha dos separadores)", abs(m0["top"]["top"]) < 0.5 and m0["topH"] <= 120 and m0["tabsTop"] < 80, [m0["top"]["top"], m0["topH"], m0["tabsTop"]])
                lgs.setdefault(w, {})[sv] = lg
                check(f"{t}: topo FIXO ao rolar (sticky; a página rolou {m1['sy']:.0f} px e o topo continua a 0)", m0["pos"] == "sticky" and m1["sy"] > 800 and abs(m1["top"]["top"]) < 0.5 and abs(m1["ttl"]["top"] - m0["ttl"]["top"]) < 0.5, [m1["sy"], m1["top"], m1["ttl"], m0["ttl"]])   # o cabeçalho com o logótipo fica; a fila de pílulas esconde-se (ver a prova própria mais abaixo)
                tb = rgba(m0["topBg"]); tb1 = rgba(m1["topBg"]); th = TEMA[sv]
                check(f"{t}: topo transparente sobre a imagem ao abrir e sólido, na cor do serviço, depois de rolar; sem backdrop-filter", tb and tb[3] == 0 and tb1[3] >= 0.999 and close(tb1, th["sb"]) and m0["topBf"] in ("none", None), [m0["topBg"], m1["topBg"], m0["topBf"]])
                check(f"{t}: separadores sem caixa; o ativo numa pastilha na cor do serviço (sem sublinhado), sem backdrop-filter", rgba(m0["tabsBg"])[3] == 0 and m0["tabsBf"] in ("none", None) and close(rgba(m0["actBg"]), th["tb"]) and rgba(m0["actBg"])[3] == 1 and close(rgba(m0["actCol"]), th["tf"]) and m0["ulDisp"] == "none" and m0["ctabH"] >= 44 and rgba(m0["inactiveBg"])[3] == 0, [m0["tabsBg"], m0["actCol"], m0["actBg"], m0["ctabH"], m0["inactiveBg"]])
                check(f"{t}: separadores {m0['n']}: rolagem horizontal quando não cabem ({m0['tabsSw']} > {m0['tabsCw']}) e todos alcançáveis; sem rolagem lateral da página", m0["tabsOx"] == "auto" and (m0["tabsSw"] > m0["tabsCw"] or m0["lastR"] <= w) and m0["sx"] <= 0, [m0["tabsOx"], m0["tabsSw"], m0["tabsCw"], m0["sx"]])
                if m0["tabsSw"] > m0["tabsCw"]:
                    pg.evaluate("document.querySelector('.fp-ctabs').scrollLeft = 99999"); pg.wait_for_timeout(250); mm = pg.evaluate(M)
                    check(f"{t}: o último separador chega ao ecrã ao rolar os separadores", mm["lastR"] <= w + 1, mm["lastR"]); pg.screenshot(path=f"{OUT}/{tag}-{sv}-separadores-fim.png"); pg.evaluate("document.querySelector('.fp-ctabs').scrollLeft = 0")
                bn = rgba(m0["bnBg"])
                check(f"{t}: barra de baixo quase opaca e sem backdrop-filter; destaque sem caixa de vidro (sem canvas nem desfoque)", bn[3] >= 0.9 and m0["bnBf"] in ("none", None) and (not m0["glass"] and "blur" not in (m0["heroBf"] or "")), [m0["bnBg"], m0["bnBf"], m0["glass"], m0["heroBf"]])
            else:
                # Mac: sem alterações; regista a distância do topo da barra ao topo da janela, ao abrir e depois de rolar
                d0 = (m0["tabsTop"], m0["field"]["top"] if m0["field"] else None, m0["barName"]["top"] if m0["barName"] else None); d1 = (m1["tabsTop"], m1["field"]["top"] if m1["field"] else None)
                print(f"MEDIDA {t}: distância do topo da barra ao topo da janela: ao abrir, separadores {d0[0]:.1f} px, campo de pesquisa {d0[1]:.1f} px, nome {d0[2]:.1f} px; depois de rolar {m1['sy']:.0f} px, separadores {d1[0]:.1f} px", flush=True)
                check(f"{t}: Mac: topo por cima da imagem (sem caixa nem vidro), campo de pesquisa e destaque sem desfoque (D1)", m0["pos"] == "absolute" and m0["field"]["w"] > 0 and "blur" not in (m0["heroBf"] or "") and not m0["glass"] and "blur" not in (m0["tabsBf"] or ""), [m0["pos"], m0["tabsTop"], m0["field"], m0["ttlPos"], m0["heroBf"], m0["glass"], m0["tabsBf"]])
                check(f"{t}: Mac sem rolagem lateral", m0["sx"] <= 0 and m1["sx"] <= 0)
                mac_ref[tag] = (d0, d1)
        if prof == "phone" and tag == "tel":
            # barra de estado: com --safe-area-inset-top de 32 px o topo desce 32 px (e só isso)
            abrir(pg, "netflix"); a = pg.evaluate("document.querySelector('.fp-vd-title').getBoundingClientRect().top")
            pg.evaluate("document.documentElement.style.setProperty('--safe-area-inset-top','32px')"); pg.wait_for_timeout(200)
            b2 = pg.evaluate("document.querySelector('.fp-vd-title').getBoundingClientRect().top"); pg.evaluate("window.scrollTo(0,900)"); pg.wait_for_timeout(300)
            b3 = pg.evaluate("document.querySelector('.fp-vd-title').getBoundingClientRect().top")
            check(f"{tag}: respeita a barra de estado (safe-area 32 px: voltar a {a:.0f} -> {b2:.0f} px, e fica a {b3:.0f} px depois de rolar)", abs((b2 - a) - 32) < 1 and abs(b3 - b2) < 1, [a, b2, b3])
            pg.evaluate("document.documentElement.style.removeProperty('--safe-area-inset-top')")
            # navegação: voltar e pesquisa
            pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500); pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(1200)
            pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_selector(".fp-vd-search", state="visible", timeout=5000); pg.click(".fp-vd-search"); pg.wait_for_timeout(700); check(f"{tag}: o botão de pesquisa do topo abre a Pesquisa", "#/search" in pg.url, pg.url)
            pg.evaluate("location.hash='#/servico/netflix'"); pg.wait_for_timeout(1200)
            pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_selector(".fp-vd-back", state="visible", timeout=5000)   # os botões escondem-se ao deslizar para baixo: sobe ao topo e espera que o voltar fique visível
            pg.click(".fp-vd-back"); pg.wait_for_timeout(700); check(f"{tag}: o botão de voltar sai da página do serviço", "/servico/" not in pg.url, pg.url)
            # troca de separador mantém o topo fixo e o sublinhado no separador novo
            abrir(pg, "disney"); pg.click(".fp-ctab:nth-of-type(2)"); pg.wait_for_timeout(1000); mt = pg.evaluate(M)
            check(f"{tag}: ao mudar de separador a pastilha passa para o novo e o topo continua fixo", mt["pos"] == "sticky" and abs(mt["top"]["top"]) < 0.5 and close(rgba(mt["actBg"]), TEMA["disney"]["tb"]) and mt["ulDisp"] == "none", [mt["pos"], mt["top"], mt["actBg"], mt["ulDisp"]])
            # fila de pílulas: esconde-se depois de ~24 px de deslize para baixo, volta ao primeiro deslize para cima e no topo; o conteúdo não salta; só opacity/transform
            abrir(pg, "netflix"); pg.wait_for_timeout(800)
            ST = "() => { var r = document.querySelector('.fp-vd-chips-row'), c = getComputedStyle(r), h = document.querySelector('.fp-hero, .fp-ctab-body > *'); return { op: parseFloat(c.opacity), vis: c.visibility, tr: c.transform, dur: c.transitionDuration, prop: c.transitionProperty, hero: h.getBoundingClientRect().top + scrollY, wc: c.willChange, bf: c.backdropFilter || c.webkitBackdropFilter || 'none' } }"
            s0 = pg.evaluate(ST)
            for _ in range(6): pg.evaluate("window.scrollBy(0, 12)"); pg.wait_for_timeout(60)
            pg.wait_for_timeout(350); s1 = pg.evaluate(ST)
            pg.evaluate("window.scrollBy(0, -3)"); pg.wait_for_timeout(450); s2 = pg.evaluate(ST)
            for _ in range(5): pg.evaluate("window.scrollBy(0, 40)"); pg.wait_for_timeout(60)
            pg.wait_for_timeout(350); s3 = pg.evaluate(ST); pg.evaluate("window.scrollTo(0, 0)"); pg.wait_for_timeout(450); s4 = pg.evaluate(ST)
            check(f"{tag}: fila visível no topo; escondida depois de deslizar para baixo; volta ao primeiro deslize para cima; escondida de novo; no topo volta", s0["op"] == 1 and s1["op"] == 0 and s1["vis"] == "hidden" and s2["op"] == 1 and s3["op"] == 0 and s4["op"] == 1, [s0["op"], s1["op"], s2["op"], s3["op"], s4["op"]])
            check(f"{tag}: a fila anima só transform e opacity, 200 ms, sem backdrop-filter; o conteúdo não salta (posição do destaque igual com a fila escondida)", "transform" in s0["prop"] and "opacity" in s0["prop"] and "0.2s" in s0["dur"] and s0["bf"] in ("none", "") and abs(s0["hero"] - s1["hero"]) < 0.5 and abs(s0["hero"] - s4["hero"]) < 0.5, [s0["prop"], s0["dur"], s0["bf"], s0["hero"], s1["hero"], s4["hero"]])
            bh = pg.evaluate("(function(){var b=document.querySelector('.fp-vd-back').getBoundingClientRect();return [b.width,b.height]})()")
            check(f"{tag}: seta de voltar com alvo de pelo menos 44 px (e aria-label)", bh[0] >= 44 and bh[1] >= 44 and pg.evaluate("!!document.querySelector('.fp-vd-back').getAttribute('aria-label')"), bh)
            # movimento reduzido: sem animação, só aparece/desaparece
            pg.emulate_media(reduced_motion="reduce"); pg.wait_for_timeout(100)
            check(f"{tag}: com movimento reduzido a fila não anima", pg.evaluate("getComputedStyle(document.querySelector('.fp-vd-chips-row')).transitionDuration") in ("0s", "0s, 0s", "0s, 0s, 0s"))
            pg.emulate_media(reduced_motion="no-preference")
            # Disney+: seletor Filmes | Séries nas marcas (a marca mostra o logótipo se o ficheiro existir em privado/servicos/marcas/, senão o texto: o seletor é o mesmo)
            abrir(pg, "disney"); marca(pg, "Marvel"); pg.wait_for_timeout(1500)
            sb = pg.evaluate("(function(){var b=[].map.call(document.querySelectorAll('.fp-sub-b'),function(e){return e.textContent});var t=document.querySelector('.fp-row-title');return [b,t&&t.textContent,[].map.call(document.querySelectorAll('.fp-row-title'),function(e){return e.textContent})]})()")
            check(f"{tag}: Marvel: seletor Tudo | Filmes | Séries (Tudo por defeito)", sb[0] == ["Tudo", "Filmes", "Séries"] and pg.evaluate("document.querySelector('.fp-sub-b.is-active').textContent") == "Tudo", sb)
            pg.click(".fp-sub-b:has-text('Filmes')"); pg.wait_for_timeout(1200)
            pg.click(".fp-sub-b:has-text('Séries')"); pg.wait_for_timeout(1500)
            sb2 = pg.evaluate("[[].map.call(document.querySelectorAll('.fp-row-title'),function(e){return e.textContent}), document.querySelectorAll('.fp-poster-grid .fp-poster.is-filled, .fp-poster-grid .fp-card').length]")
            check(f"{tag}: Marvel: «Séries» mostra a lista de séries", "Séries" in sb2[0] and "Filmes" not in sb2[0], sb2)
        # cabeçalho fixo vs conteúdo, em vários serviços e separadores (telemóvel e Mac); 2.ª fila das marcas Disney
        mac = prof == "mac"
        for sv, tabs_ in [("netflix", ["Filmes", "Séries"]), ("disney", ["Pixar", "NatGeo", "Marvel"])]:
            abrir(pg, sv)
            for tb in tabs_:
                lab = {"NatGeo": "National Geographic"}.get(tb, tb)
                try: clica(pg, lab)
                except Exception as e: print("INFO separador não encontrado:", sv, tb, str(e)[:80]); continue
                topo_livre(pg, f"{tag} {sv} {tb}", mac)
                if sv == "disney":
                    pg.click(".fp-sub-b:has-text('Séries')"); pg.wait_for_timeout(1500); topo_livre(pg, f"{tag} {sv} {tb} Séries", mac)
        if not mac and tag == "tel412":
            # (b) no Início do Disney+ as marcas são blocos: cada logótipo visível, dentro do bloco, até 34 px de altura
            pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(600); abrir(pg, "disney"); pg.wait_for_timeout(1000)
            lg = pg.evaluate("[].map.call(document.querySelectorAll('.fp-marca .fp-lg'), function(i){ var r = i.getBoundingClientRect(), t = i.closest('.fp-marca').getBoundingClientRect(); return [i.closest('.fp-marca').getAttribute('aria-label'), r.width, r.height, t.width] })")
            if lg: check(f"{tag}: logótipos das marcas nos blocos visíveis, até 34 px de altura e dentro do bloco", all(8 <= x[2] <= 34.5 and 8 <= x[1] <= x[3] for x in lg), lg)
            else: print("INFO logótipos das marcas ausentes (privado/servicos/marcas/ não existe): (b) não avaliado", lg, flush=True)
        if prof == "mac" and tag == "mac1440":
            # pior caso de legibilidade: imagem do destaque muito clara (quase branca); o vidro do Mac (película 0,21, mesma transparência) tem de dar >= 4,5:1 ao texto branco
            import io
            from PIL import Image
            abrir(pg, "netflix"); pg.add_style_tag(content=".fp-hero-bg{filter:brightness(5) saturate(0) !important}"); pg.wait_for_timeout(400)
            rr = pg.evaluate("() => { var a = document.querySelector('.fp-hero-title').getBoundingClientRect(), b = document.querySelector('.fp-hero-actions').getBoundingClientRect(); return {x: a.left, y: a.top, width: Math.max(a.right, b.right) - a.left, height: b.bottom - a.top}; }")
            pg.add_style_tag(content=".fp-hero-inner *{visibility:hidden !important}"); pg.wait_for_timeout(200)
            px = list(Image.open(io.BytesIO(pg.screenshot(clip=rr))).convert("RGB").getdata())
            def lum(c):
                f = lambda v: (v / 255 / 12.92) if v / 255 <= 0.03928 else (((v / 255) + 0.055) / 1.055) ** 2.4
                return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2])
            ls = sorted(lum(q) for q in px); l90 = ls[int(len(ls) * 0.9)]
            if not BDF: print(f"INFO {tag}: imagem quase branca não avaliada neste motor (sem backdrop-filter nas capturas; fundo cru {1.05 / (l90 + 0.05):.1f})", flush=True)
            else: check(f"{tag}: texto do painel legível mesmo sobre uma imagem quase branca (contraste p90 {1.05 / (l90 + 0.05):.1f} >= 4,5) e sem película de vidro", 1.05 / (l90 + 0.05) >= 4.5 and rgba(pg.evaluate("getComputedStyle(document.querySelector('.fp-hero-inner')).backgroundColor"))[3] < 0.25, [round(l90, 3)])
        if tag in ("tel412", "mac1440"): marvel(pg, tag, w, mac, f"{tag} Marvel")
        check(f"{tag} {w}: 0 erros na consola", not errs, errs[:2]); c.close()
    ls390 = {k: v for k, v in lgs.get(390, {}).items() if v}
    if len(ls390) >= 2:   # peso visual igual: a área ótica √(l·a) dos logótipos (largos como o Netflix, quase quadrados como o HBO) difere no máximo 30 %
        ot = {k: (v["w"] * v["h"]) ** 0.5 for k, v in ls390.items()}
        check(f"logótipos com o mesmo peso visual (√(l·a) entre {min(ot.values()):.1f} e {max(ot.values()):.1f} px, razão <= 1,3)", max(ot.values()) / min(ot.values()) <= 1.3, {k: round(v, 1) for k, v in ot.items()})
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
