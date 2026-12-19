"""As capas das filas horizontais da página de serviço pedem-se e descodificam-se ANTES de entrarem no ecrã (rolagem rápida sem capas vazias nem «trava» de capas em capas).
Causa: o carregamento preguiçoso nativo (loading=lazy) não conta a margem dentro de uma fila com rolagem lateral: a imagem só era pedida quando a capa já aparecia, e a descodificação e o desenho
caíam em cima da rolagem. Prova (telemóvel e Mac, Netflix e Disney, dados simulados):
 1. com a página parada, cada fila tem as capas visíveis e as da margem à frente (>= 6 no Top 10, >= 9 nas outras) com a imagem pedida, e as do fim da fila ainda por pedir (nada de pedir tudo);
 2. as filas lá de baixo (fora da margem vertical) não pedem nenhuma imagem;
 3. rolar a fila para a frente, aos poucos, faz chegar as seguintes antes de aparecerem: no fim da fila todas têm imagem;
 4. num fling de toque a capa que entra no ecrã já está carregada (percentagem entrada sem imagem <= 20 %), melhor que sem a margem (>= 60 % no código anterior);
 5. a grelha dos separadores Filmes e Séries continua com o carregamento preguiçoso nativo.
Uso: ENGINE=chromium OUT=/tmp/o BASE=http://localhost:8099 python3 filas_pre.py"""
import os, sys, time
from playwright.sync_api import sync_playwright
import common, mocks
from common import PROFILES, NATIVE_JS, collect_errors
ENGINE = os.environ.get("ENGINE", "chromium"); BASE = os.environ.get("BASE", "http://localhost:8099")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:260], flush=True)
ESTADO = """()=>[].map.call(document.querySelectorAll('.fp-row'),function(r){var t=r.querySelector('.fp-row-title'),im=[].slice.call(r.querySelectorAll('.fp-row-track img'));
  return {t:t&&t.textContent,top10:r.classList.contains('fp-row-top10'),n:im.length,pedidas:im.filter(function(i){return i.getAttribute('src')}).length,prontas:im.filter(function(i){return i.complete&&i.naturalWidth}).length,
  eager:im.length&&im.every(function(i){return i.loading==='eager'}),top:Math.round(r.getBoundingClientRect().top)}})"""
def run():
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        for prof in ("phone", "mac"):
            for sv in ("netflix", "disney"):
                tag = f"{ENGINE} {prof} {sv}"; kw = dict(PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
                c = b.new_context(**kw); c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH)
                pg = c.new_page(); errs = []; collect_errors(pg, errs)
                pg.goto(f"{BASE}/ui/index.html#/servico/{sv}"); pg.wait_for_selector(".fp-row-track .fp-poster.is-filled.img-ready", timeout=30000); pg.wait_for_timeout(3000)
                est = [e for e in pg.evaluate(ESTADO) if e["n"]]
                vis = pg.evaluate("innerHeight"); linhas = [e for e in est if e["top"] < vis]
                check(f"{tag}: as filas têm a imagem pedida com margem à frente (não só as visíveis)", linhas and all(e["pedidas"] >= (6 if e["top10"] else 9) for e in linhas), [(e["t"], e["pedidas"], e["n"]) for e in linhas][:4])
                check(f"{tag}: nem todas as capas de cada fila são pedidas de uma vez (as do fim ficam por pedir)", linhas and all(e["pedidas"] < e["n"] for e in linhas if e["n"] > 12), [(e["t"], e["pedidas"], e["n"]) for e in linhas][:4])
                check(f"{tag}: as capas das filas não usam loading=lazy (o pedido é nosso)", est and all(e["eager"] for e in est), [e["t"] for e in est if not e["eager"]][:3])
                longe = [e for e in est if e["top"] > vis + 1300]
                check(f"{tag}: as filas bem abaixo do ecrã não pedem imagens", all(e["pedidas"] == 0 for e in longe), [(e["t"], e["pedidas"]) for e in longe][:4])
                # rolar a fila aos poucos até ao fim: as seguintes chegam antes de aparecer
                pg.evaluate("document.querySelector('.fp-row:not(.fp-row-top10) .fp-row-track').scrollIntoView({block:'center'})"); pg.wait_for_timeout(500)
                falta = pg.evaluate("""async()=>{var t=document.querySelector('.fp-row:not(.fp-row-top10) .fp-row-track'),mx=t.scrollWidth-t.clientWidth,atras=0;
                  for(var x=0;x<=mx+200;x+=150){t.scrollLeft=x;await new Promise(function(r){setTimeout(r,120)});
                    [].forEach.call(t.querySelectorAll('.fp-poster'),function(p){var r=p.getBoundingClientRect(),i=p.querySelector('img');if(r.right>0&&r.left<innerWidth&&i&&!i.getAttribute('src')&&!p.classList.contains('no-img'))atras++})}
                  await new Promise(function(r){setTimeout(r,800)});var im=[].slice.call(t.querySelectorAll('img'));return {atras:atras,semsrc:im.filter(function(i){return !i.getAttribute('src')}).length,n:im.length}}""")
                check(f"{tag}: rolando a fila, nenhuma capa chega ao ecrã ainda por pedir e no fim todas têm imagem", falta["atras"] == 0 and falta["semsrc"] == 0 and falta["n"] > 10, falta)
                check(f"{tag}: sem erros na consola", not errs, errs[:2])
                if ENGINE == "chromium" and prof == "phone" and sv == "netflix":   # toque por CDP: só Chromium
                    # fling de toque: a capa que entra já está carregada
                    pg.evaluate("window.scrollTo(0,0)"); pg.wait_for_timeout(300)
                    pg.evaluate("var t=document.querySelector('.fp-row-top10 .fp-row-track');window.__trk=t;t.scrollIntoView({block:'center'});t.scrollLeft=0"); pg.wait_for_timeout(800)
                    pg.evaluate("window.__pd=[];var seen=new Set();window.__io=new IntersectionObserver(function(es){es.forEach(function(e){if(!e.isIntersecting||seen.has(e.target))return;seen.add(e.target);var i=e.target.querySelector('img');window.__pd.push(!!(i&&i.complete&&i.naturalWidth))})},{threshold:0.01});__trk.querySelectorAll('.fp-poster').forEach(function(q){__io.observe(q)})")
                    cdp = c.new_cdp_session(pg); r = pg.evaluate("(()=>{var r=__trk.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2,__trk.scrollWidth-__trk.clientWidth]})()"); sgn = -1
                    for i in range(6):
                        sl = pg.evaluate("__trk.scrollLeft")
                        if sgn < 0 and sl >= r[2] - 40: sgn = 1
                        if sgn > 0 and sl <= 40: sgn = -1
                        x0 = int(r[0]) - 120 * sgn; y0 = int(r[1]); t0 = time.time()
                        cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": x0, "y": y0}], "timestamp": t0})
                        for k in range(1, 16): cdp.send("Input.dispatchTouchEvent", {"type": "touchMove", "touchPoints": [{"x": x0 + 300 * sgn * k / 15, "y": y0}], "timestamp": t0 + 0.03 * k / 15})
                        cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": [], "timestamp": t0 + 0.031}); pg.wait_for_timeout(750)
                    pd = pg.evaluate("__pd"); sem = 100 * sum(1 for x in pd if not x) / max(1, len(pd))
                    check(f"{tag}: fling de toque no Top 10: <= 20 % das capas entram no ecrã ainda sem imagem", len(pd) >= 8 and sem <= 20, f"{sem:.0f} % de {len(pd)}")
                c.close()
        # a grelha (separadores Filmes e Séries) fica com o carregamento preguiçoso nativo
        kw = dict(PROFILES["phone"]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
        c = b.new_context(**kw); c.add_init_script(NATIVE_JS); mocks.install(c, mocks.State()); c.add_init_script(AUTH); pg = c.new_page()
        pg.goto(f"{BASE}/ui/index.html#/servico/netflix"); pg.wait_for_selector(".fp-ctab", timeout=30000); pg.click(".fp-ctab:has-text('Filmes')"); pg.wait_for_selector(".fp-poster-grid .fp-poster.is-filled", timeout=30000); pg.wait_for_timeout(800)
        g = pg.evaluate("[].map.call(document.querySelectorAll('.fp-poster-grid img'),function(i){return i.loading})")
        check("grelha de Filmes: continua com loading=lazy", g and all(x == "lazy" for x in g), set(g))
        c.close(); b.close()
    bad = res.count(False); print(f"\n{len(res) - bad}/{len(res)} OK"); sys.exit(1 if bad else 0)
run()
