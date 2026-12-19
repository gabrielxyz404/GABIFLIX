"""Capturas do Mais Tarde (grelha de cartazes) com lista de desejos simulada (12 títulos mistos); nada de chaves nem de addons.
Os cartazes vêm de uma pasta local se existir (POSTERS=<pasta>, ficheiros <nome>.jpg); sem ela (CI, sem rede) usam-se cartazes gerados.
Uso: ENGINE=chromium|webkit OUT=/pasta WIDTHS=360,412,1280,1440 python3 maistarde_v2.py"""
import json, os, sys, re
from playwright.sync_api import sync_playwright
from common import *
import mocks

POSTERS = os.environ.get("POSTERS", "/tmp/posters"); OUT = os.environ.get("OUT", "/tmp/mt-out"); os.makedirs(OUT, exist_ok=True)
ENGINE = os.environ.get("ENGINE", "chromium"); WIDTHS = [int(x) for x in os.environ.get("WIDTHS", "360,412,1280,1440").split(",")]
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
# id, título, tipo, ano, ficheiro do cartaz, há quantos dias foi adicionado
ITEMS = [("tt9100001", "The Mosquito Coast", "series", "2021", "mosquitocoast", 0), ("tt9100002", "Jane", "series", "2023", "jane", 1),
         ("tt9100003", "Espécies Raras", "series", "2025", "especies", 2), ("tt9100004", "Planeta Pré-Histórico", "series", "2022", "planeta", 3),
         ("tt9100005", "Tenzing", "movie", "2026", "tenzing", 4), ("tt9100006", "The Mosquito Bowl", "movie", "2025", "mosquitobowl", 5),
         ("tt9100007", "Percy Jackson e os Olimpianos", "series", "2023", "percyjackson", 6), ("tt9100008", "Protegendo Estrelas", "movie", "2025", "protegendo", 8),
         ("tt9100009", "Os Jogos da Fome", "movie", "2012", "hunger", 9), ("tt9100010", "The Law of Beasts", "movie", "2026", "lawofbeasts", 11),
         ("tt9100011", "418", "movie", "2026", "418", 13), ("tt9100012", "The Altruists", "movie", "2025", "altruists", 15)]
FILES = {i[0]: i[4] for i in ITEMS}

def lib():
    out = []
    for id_, name, ty, y, f, d in ITEMS:
        t = f"2026-12-{8 - d:02d}T10:00:00.000Z" if d < 8 else f"2026-11-{38 - d:02d}T10:00:00.000Z"
        out.append({"_id": id_, "name": name, "type": ty, "poster": f"https://images.metahub.space/poster/small/{id_}/img", "posterShape": "poster", "removed": False, "temp": False, "_ctime": t, "_mtime": t,
                    "state": {"lastWatched": None, "timeWatched": 0, "timeOffset": 0, "overallTimeWatched": 0, "timesWatched": 0, "flaggedWatched": 0, "duration": 0, "video_id": "", "watched": None, "noNotif": False},
                    "behaviorHints": {"defaultVideoId": None, "featuredVideoId": None, "hasScheduledVideos": False}})
    return out

def setup(b, prof, width=None):
    ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); ctx.add_init_script("try{localStorage.setItem('fp.mt.hint','1')}catch(e){}"); st.lib = lib()
    def img(route):
        m = re.search(r"/poster/small/(tt\d+)/", route.request.url); f = FILES.get(m.group(1)) if m else None
        if not f: return route.fulfill(status=404)
        fp = f"{POSTERS}/{f}.jpg"; body = open(fp, "rb").read() if os.path.exists(fp) else mocks.image_bytes("https://x/poster/" + f)
        route.fulfill(status=200, headers={"access-control-allow-origin": "*", "content-type": "image/jpeg"}, body=body)
    ctx.route("https://images.metahub.space/**", img)
    def idx(route):
        r = route.fetch(); d = r.json(); d["t"] = [x for x in d["t"] if x[0] not in FILES] + [[i[0], "m" if i[2] == "movie" else "s", i[1], i[3], ""] for i in ITEMS]
        route.fulfill(status=200, headers={**r.headers, "content-type": "application/json"}, body=json.dumps(d))
    ctx.route("**/data/search-index.json*", idx)
    return ctx

def shot(width, name, scroll=0, route="#/library"):
    prof = "phone" if width < 700 else "mac"
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch(); ctx = setup(b, prof); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.set_viewport_size({"width": width, "height": 915 if prof == "phone" else 900})
        pg.goto(f"{BASE}/ui/index.html{route}"); pg.wait_for_selector("[data-fp=mt-row]", timeout=20000); pg.wait_for_timeout(1500)
        if scroll: pg.evaluate(f"window.scrollTo(0,{scroll})"); pg.wait_for_timeout(500)
        pg.screenshot(path=f"{OUT}/{ENGINE}-{name}.png"); print(name, "erros:", errs[:3]); b.close()
        return not errs

if __name__ == "__main__":
    bad = 0
    for w in WIDTHS:
        bad += not shot(w, f"{w}")
        if w < 700: bad += not shot(w, f"{w}-rolado", scroll=int(os.environ.get("SCROLL", "420")))
    sys.exit(1 if bad else 0)
