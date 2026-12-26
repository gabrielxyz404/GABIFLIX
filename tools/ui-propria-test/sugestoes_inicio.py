"""Destaque da Início com as sugestões do perfil: 5 títulos do nosso ficheiro (nunca vistos nem guardados), o porquê certo, o cartaz grande; iguais ao reabrir, outros no dia seguinte e noutro perfil;
sem o ficheiro nunca voltam os destaques dos serviços. Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 sugestoes_inicio.py"""
import io, json, os, sys
from PIL import Image
from playwright.sync_api import sync_playwright
import mocks
from common import PROFILES, NATIVE_JS, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); EXE = os.environ.get("CHROME_EXE", ""); bad = []
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:330], flush=True)
    if not ok: bad.append(n)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
G = [[9, 15], [2, 12], [0, 13], [5]]
C = [{"id": "tt9%06d" % i, "type": "movie" if i % 3 else "series", "name": "Sugestão %d" % i, "poster": "https://images.metahub.space/poster/medium/tt9%06d/img" % i, "background": "", "cz": "https://image.tmdb.org/t/p/w1280/s%d.jpg" % i,
      "g": G[i % 4], "n": 7.5, "d": [], "c": [], "releaseInfo": "2024"} for i in range(200)]
C.append({**C[0], "id": "tt0816692", "name": "Visto de Terror", "g": [9, 15]})
b_ = io.BytesIO(); Image.new("RGB", (1280, 1920), (70, 50, 40)).save(b_, "PNG"); FOTO = b_.getvalue()
def ctx_(b, prof, itens, ficheiro=True):
    st = mocks.State(); st.lib = itens; c = b.new_context(**{**PROFILES[prof], "locale": "pt-PT", "service_workers": "block"}); c.add_init_script(NATIVE_JS); mocks.install(c, st); c.add_init_script(AUTH)
    c.route("**/data/sugestoes.json*", (lambda r: r.fulfill(status=200, content_type="application/json", body=json.dumps({"t": C}))) if ficheiro else (lambda r: r.fulfill(status=404, body="")))
    c.route("**/image.tmdb.org/**", lambda r: r.fulfill(status=200, content_type="image/png", body=FOTO)); return c
LE = "()=>{const s=[...document.querySelectorAll('.fp-ini-slide')].filter(x=>!x.classList.contains('is-next')).pop();return s&&[s.querySelector('.fp-ini-title').textContent,s.querySelector('.fp-ini-tag').textContent,s.querySelector('.fp-ini-bg').getAttribute('src')]}"
def abre(pg): pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-ini-hero:not(.is-loading) .fp-ini-title", timeout=30000); pg.wait_for_timeout(700)
def cinco(pg):
    v = []
    for i in range(5): pg.evaluate("i=>document.querySelectorAll('.fp-ini-pg')[i].click()", i); pg.wait_for_timeout(900); v.append(pg.evaluate(LE))
    return v
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    visto = mocks.lib_item("tt0816692", "Visto de Terror", "movie", 1); visto["state"].update(timesWatched=1, flaggedWatched=1, timeOffset=0)
    c = ctx_(b, "phone", [visto]); pg = c.new_page(); errs = []; collect_errors(pg, errs); abre(pg); v = cinco(pg); n1 = [x[0] for x in v]
    check("telemóvel: cinco sugestões diferentes, do nosso ficheiro, sem o que já viu", len(set(n1)) == 5 and all(x.startswith("Sugestão") for x in n1), n1)
    check("telemóvel: quase sempre «Porque viste…», e o cartaz grande", sum(x[1] == "Porque viste Visto de Terror" for x in v) >= 1 and all(x[1] in ("Porque viste Visto de Terror", "Escolhido para ti") for x in v) and all("image.tmdb.org" in x[2] for x in v), [x[1] for x in v])
    z = pg.evaluate("()=>{const s=[...document.querySelectorAll('.fp-ini-slide')].filter(x=>!x.classList.contains('is-next')).pop(),i=s.querySelector('.fp-ini-bg'),r=i.getBoundingClientRect(),t=s.querySelector('.fp-ini-title').getBoundingClientRect(),b=s.querySelector('.fp-ini-actions').getBoundingClientRect();return {w:r.width,h:r.height,vw:innerWidth,cz:i.classList.contains('is-cz'),base:t.bottom<b.top,larg:Math.abs((t.left+t.right)/2-innerWidth/2),fundo:getComputedStyle(document.documentElement).getPropertyValue('--fp-bg').trim()}}")
    check("telemóvel: o cartaz enche a largura e só é cortado em baixo; nome por cima dos botões; fundo preto", z["cz"] and abs(z["w"] - z["vw"]) < 1 and z["h"] <= z["vw"] * 1.5 + 1 and z["h"] > z["vw"] and z["base"] and z["larg"] < 2 and z["fundo"] == "#000", z)
    abre(pg); check("telemóvel: ao reabrir no mesmo dia são as mesmas", pg.evaluate(LE)[0] in n1 and [m["name"] for m in pg.evaluate("Object.keys(localStorage).filter(k=>/^fp\\.sug\\./.test(k)&&localStorage[k][0]==='{'&&localStorage[k].includes('\"dia\"')).map(k=>JSON.parse(localStorage[k]).l)[0]")] == n1)
    h = pg.evaluate("Object.keys(localStorage).filter(k=>/^fp\\.sugh\\./.test(k)).map(k=>Object.keys(JSON.parse(localStorage[k])).length)"); check("telemóvel: fica anotado o que já saiu, para não se repetir", h == [5], h)
    check("telemóvel: sem erros", not errs, errs[:2]); c.close()
    import datetime
    c = ctx_(b, "phone", [visto]); pg = c.new_page(); pg.clock.install(time=datetime.datetime.now() + datetime.timedelta(days=1)); abre(pg) if False else None
    pg.goto(BASE + "/ui/index.html#/"); 
    for _ in range(40):
        pg.clock.run_for(500)
        if pg.evaluate("!!document.querySelector('.fp-ini-hero:not(.is-loading) .fp-ini-title')"): break
        pg.wait_for_timeout(200)
    n2 = pg.evaluate("(Object.keys(localStorage).filter(k=>/^fp\\.sug\\./.test(k)&&localStorage[k].includes('\"dia\"')).map(k=>JSON.parse(localStorage[k]).l)[0]||[]).map(m=>m.name)"); check("no dia seguinte são outras", len(n2) == 5 and len(set(n1) & set(n2)) <= 2, [n1, n2]); c.close()
    c = ctx_(b, "phone", []); pg = c.new_page(); abre(pg); x = pg.evaluate(LE); check("perfil novo: também há sugestões, sem dizer que viu", x[0].startswith("Sugestão") and x[1] == "Para começares", x); c.close()
    c = ctx_(b, "mac", [visto]); pg = c.new_page(); abre(pg); x = pg.evaluate(LE); check("Mac: também são as do perfil", x[0].startswith("Sugestão") or x[0] == "", x); c.close()
    c = ctx_(b, "phone", [visto]); c.route("**/image.tmdb.org/**", lambda r: r.abort()); pg = c.new_page(); abre(pg); pg.wait_for_timeout(1500); x = pg.evaluate("()=>{const i=document.querySelector('.fp-ini-slide:not(.is-next) .fp-ini-bg');return [i.src,i.classList.contains('is-cz')]}"); check("se o cartaz falhar: a foto larga de sempre, com o arranjo dela", "metahub" in x[0] and not x[1], x); c.close()
    c = ctx_(b, "phone", [visto], False); pg = c.new_page(); pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-ini-hero:not(.is-loading)", timeout=30000); pg.wait_for_timeout(900)
    check("sem o ficheiro: nunca aparecem os destaques dos serviços", "Em alta" not in pg.inner_text(".fp-ini-hero"), pg.inner_text(".fp-ini-hero")); c.close(); b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
