"""A Início de cada serviço, tal como a página a mostra (telemóvel e Mac): nenhum título repetido entre as filas, o Top 10 e o destaque;
sem as filas «em alta» nem a aba «Em alta». Também com data/<serviço>-filas.json em falta (recuo). FALHA se houver um id repetido.
Capturas da página inteira da Netflix e da Disney+ em $OUT, deste ramo (depois) e, com BASE_OLD, da main (antes).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 BASE_OLD=http://localhost:8098 python3 filas_repetidos.py   (IMG_MOCK=1 sem internet)"""
import os, re, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/filas-rep"); os.makedirs(OUT, exist_ok=True)
BASE = os.environ.get("BASE", "http://localhost:8099"); OLD = os.environ.get("BASE_OLD", ""); EXE = os.environ.get("CHROME_EXE", "")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
SERVICOS = ["netflix", "disney", "prime", "hbo", "appletv", "paramount", "globoplay", "clarovideo"]
FOTOS = ["netflix", "disney"]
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

def carregar(pg, base, sv):
    """abre o serviço e percorre a página até todas as filas estarem preenchidas"""
    pg.goto(f"{base}/ui/index.html#/servico/{sv}"); pg.reload()
    pg.wait_for_selector(".fp-row .fp-poster.is-filled", timeout=30000)
    y = 0
    for _ in range(120):
        y += 600; pg.evaluate(f"window.scrollTo(0,{y})"); pg.wait_for_timeout(120)
        if y > pg.evaluate("document.documentElement.scrollHeight"): break
    pg.wait_for_timeout(800)

def foto(pg, path):
    """página inteira: desliga o content-visibility (as filas fora do ecrã não se pintariam), passa por todas e espera pelas capas à vista"""
    pg.add_style_tag(content=".fp-svcpage .fp-row{content-visibility:visible !important}")
    for y in range(0, pg.evaluate("document.documentElement.scrollHeight"), 500):
        pg.evaluate(f"window.scrollTo(0,{y})"); pg.wait_for_timeout(150)
    try: pg.wait_for_function("[].every.call(document.querySelectorAll('.fp-row-track img[src]'),function(i){return i.complete})", timeout=20000)
    except Exception: pass
    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(1200); pg.screenshot(path=path, full_page=True)

PAGINA = """(function(){
  var rows=[].map.call(document.querySelectorAll('.fp-ctab-body section.fp-row:not([hidden])'),function(r){
    return {t:(r.querySelector('.fp-row-title')||{}).textContent||'',ids:[].map.call(r.querySelectorAll('.fp-poster.is-filled'),function(p){return p.getAttribute('data-id')}),
      n:[].map.call(r.querySelectorAll('.fp-poster.is-filled'),function(p){return p.getAttribute('aria-label')})}});
  var h=document.querySelector('.fp-hero-title');
  return {rows:rows,hero:h?h.textContent:'',tabs:[].map.call(document.querySelectorAll('.fp-ctab'),function(x){return x.textContent})}})()"""

def verifica(pg, rot, sv, recuo=False):
    d = pg.evaluate(PAGINA)
    ids = [i for r in d["rows"] for i in r["ids"]]
    rep = sorted({i for i in ids if ids.count(i) > 1})
    check(f"{rot}: nenhum id repetido ({len(ids)} capas, {len(set(ids))} únicas, {len(d['rows'])} filas)", ids and not rep, rep[:8])
    titulos = [r["t"] for r in d["rows"]]
    mau = [t for t in titulos if re.search(r"em alta|bombando", t, re.I)]
    check(f"{rot}: sem filas «em alta»", not mau, mau)
    check(f"{rot}: sem a aba «Em alta»", "Em alta" not in d["tabs"], d["tabs"])
    if not recuo:
        check(f"{rot}: filas com 8 ou mais títulos", all(len(r["ids"]) >= 8 for r in d["rows"]), [(r["t"], len(r["ids"])) for r in d["rows"] if len(r["ids"]) < 8])
        check(f"{rot}: o destaque não está em nenhuma fila", d["hero"] and d["hero"] not in [n for r in d["rows"] for n in r["n"]], d["hero"])
        print("   filas:", " | ".join(titulos), flush=True)

with sync_playwright() as p:
    kw = dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}
    b = getattr(p, ENGINE).launch(**kw)
    for prof, w, h, dpr, nome in [("phone", 412, 915, 1, "telemovel"), ("mac", 1280, 800, 1, "mac")]:
        c = ctx_for(b, prof, w, h, dpr); pg = c.new_page(); errs = []; collect_errors(pg, errs)
        for sv in SERVICOS:
            carregar(pg, BASE, sv); verifica(pg, f"{nome} {sv}", sv)
            if sv in FOTOS:
                foto(pg, f"{OUT}/{nome}-{sv}-depois.png")
        check(f"{nome}: sem erros de JavaScript", not errs, errs[:3]); c.close()
        if OLD:
            c = ctx_for(b, prof, w, h, dpr); pg = c.new_page()
            for sv in FOTOS:
                carregar(pg, OLD, sv); foto(pg, f"{OUT}/{nome}-{sv}-antes.png")
            c.close()
        # recuo: sem o ficheiro novo
        c = ctx_for(b, prof, w, h, dpr); c.route(re.compile(r".*/data/[a-z]+-filas\.json.*"), lambda r: r.fulfill(status=404, body="nao")); pg = c.new_page()
        for sv in ["netflix", "disney", "hbo"]:
            carregar(pg, BASE, sv); verifica(pg, f"{nome} {sv} (sem filas.json)", sv, recuo=True)
        c.close()
    b.close()
print(f"{sum(res)}/{len(res)} passaram"); sys.exit(0 if all(res) else 1)
