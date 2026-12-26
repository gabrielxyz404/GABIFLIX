"""No telemóvel o destaque da Início e o dos serviços usam a foto mais nítida (hd) e o enquadramento das caras (fx) dos dados; se essa foto falhar volta a de sempre, com o enquadramento de sempre. No Mac nada muda.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 foto_destaque.py"""
import io, json, os, sys
from PIL import Image
from playwright.sync_api import sync_playwright
from common import new_ctx, BASE
ENGINE = os.environ.get("ENGINE", "chromium"); EXE = os.environ.get("CHROME_EXE", ""); bad = []
def check(n, ok, info=""):
    print("OK   " if ok else "FALHA", n, str(info)[:300], flush=True)
    if not ok: bad.append(n)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
HD = "https://image.tmdb.org/t/p/w1920/%s.jpg"
_b = io.BytesIO(); Image.new("RGB", (1920, 1080), (90, 60, 40)).save(_b, "PNG"); FOTO = _b.getvalue()
def poe(m): m["hd"] = HD % m["id"]; m["fx"] = 17
RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "data")
def dados(nome):
    d = json.load(open(os.path.join(RAIZ, nome), encoding="utf-8"))
    for m in (list(d.values()) if nome == "destaques.json" else [d["destaque"]] + d["filas"][0]["metas"][:6]): poe(m)
    return json.dumps(d)
def serve(corpo): return lambda r: r.fulfill(status=200, content_type="application/json", body=corpo)
V = "s=>{const i=[...document.querySelectorAll(s)].filter(x=>!x.closest('.is-next')&&!x.classList.contains('is-velha'))[0];return i&&[i.getAttribute('src'),getComputedStyle(i).objectPosition,i.complete&&i.naturalWidth>0]}"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch(**(dict(executable_path=EXE, args=["--no-sandbox"]) if EXE else {}))
    for prof, falha in (("phone", False), ("phone", True), ("mac", False)):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH)
        for f in ("destaques.json", "disney-filas.json"): ctx.route("**/data/" + f + "*", serve(dados(f)))
        ctx.route("**/image.tmdb.org/**", (lambda r: r.abort()) if falha else (lambda r: r.fulfill(status=200, content_type="image/png", body=FOTO)))
        pg = ctx.new_page(); t = prof + (", foto nova em falta" if falha else ""); novo = prof == "phone" and not falha
        for onde, url, sel in (("serviço", "#/servico/disney", ".fp-hero-bg"),):   # a Início usa o cartaz (sugestoes_inicio.py)
            pg.goto(BASE + "/ui/index.html" + url); pg.wait_for_selector(sel, timeout=30000); pg.wait_for_timeout(3500); v = pg.evaluate(V, sel) or ["", "", False]
            check(f"{t}, {onde}: " + ("a foto nítida com a cara no sítio" if novo else "a foto e o enquadramento de sempre"), v[2] and (("image.tmdb.org" in v[0]) == novo) and (v[1].startswith("17%") == novo), v)
        ctx.close()
    b.close()
print("FALHAS:", len(bad)); sys.exit(1 if bad else 0)
