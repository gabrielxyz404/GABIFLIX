"""«Continuar a ver» como na Netflix, na UI web (Mac 1440 e telemóvel 412; Chromium e WebKit). Só dados inventados (api.strem.io, Cinemeta e addon simulados).
Fluxo: ver E1 até ao fim -> o cartão diz «T1 E2 · Próximo episódio» -> clique -> o player abre no E2, do 0, com a mesma fonte.
Também: a meio de um episódio (minuto e fonte guardada), sem fonte igual (janela de fontes do episódio, não a ficha), último episódio, estados escritos por outras apps,
lista de episódios em falta, filmes (barra, «faltam X min», 93 %, genérico, presos na conta).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 [CHROME_EXE=/usr/bin/google-chrome] python3 continuar.py"""
import json, os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'ui-propria-test'))
from playwright.sync_api import sync_playwright
import ficha_mac as fm
from ficha_mac import ctx_for, go, check, mocks, SERIES, MOVIE, ENGINE, OUT, BASE, EXE, results
import common

M = 60000
E = lambda s, e: f"{SERIES}:{s}:{e}"
PROFS = {"mac1440": "mac", "phone412": "phone"}
D45 = 45 * M

def stream_of(url="https://cdn.test/a-1080.mkv"):
    # a fonte que o addon simulado «Torrentio» devolve (mesmo nome, descrição e tamanho), como a app a guarda ao tocar
    s = mocks.streams(mocks.STREAM_BASE, "x")[0]
    return {"url": url, "name": s["name"], "description": s["title"], "behaviorHints": s["behaviorHints"], "addon": {"name": "Torrentio", "base": mocks.STREAM_BASE}}

def item(id_, name, type_, vid, off, dur, day=3, watched=None, last=None):
    it = mocks.lib_item(id_, name, type_, day, off=off, dur=dur, vid=vid)
    it["state"]["video_id"] = vid; it["state"]["watched"] = watched
    if last: it["state"]["lastWatched"] = last
    return it

def watched_bits(*idx):
    """o texto «vistos» do Stremio para os 6 episódios do título simulado: <último id>:6:<zlib em base64> (bit i = episódio i já visto)"""
    import zlib, base64
    bits = bytearray(1)
    for i in idx: bits[i // 8] |= 1 << (i % 8)
    return f"{SERIES}:2:3:6:" + base64.b64encode(zlib.compress(bytes(bits))).decode()

def start(b, prof, lib, prep=None, strip=False):
    ctx, st = ctx_for(b, PROFS[prof], prep=prep, lib=lib)
    pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
    go(pg, BASE, "#/", ".fp-nv-svc", 1200)
    return ctx, st, pg, errs

def play_ep(pg, vid, strip=False, stream=None):
    pg.evaluate("""([vid,stream,strip,sid])=>{var m={id:sid,type:'series',name:'Série de Teste',poster:''};
      if(!strip){m.videos=[1,2].flatMap(s=>[1,2,3].map(e=>({id:sid+':'+s+':'+e,season:s,episode:e,released:'2024-0'+s+'-0'+e+'T00:00:00.000Z'})))}
      return FP.player.play(m,vid,stream)}""", [vid, stream or stream_of(), strip, SERIES])
    pg.wait_for_timeout(4200)   # o player ignora toques repetidos nos 4 s seguintes

def progress(pg, vid, t, l, ended=False, url="https://cdn.test/a-1080.mkv"):
    pg.evaluate("([t,l,e,u,v])=>window.gfNativeProgress(t,l,e,u,v)", [t, l, ended, url, vid]); pg.wait_for_timeout(1800)

def card(pg, id_=SERIES):
    return pg.evaluate("""(id)=>{var c=document.querySelector('.fp-nv-cw .fp-nv-wide[data-id="'+id+'"]');if(!c)return null;var q=function(s){var e=c.querySelector(s);return e&&!e.hidden?e.textContent:''};
      var bar=c.querySelector('.fp-nv-bar');return {name:q('.fp-nv-wide-name'),sub:q('.fp-nv-wide-sub'),badge:q('.fp-nv-wide-badge'),bar:!!bar&&!bar.hidden&&getComputedStyle(bar).display!=='none',w:bar&&bar.firstChild?bar.firstChild.style.width:''}}""", id_)

def native(pg):
    return pg.evaluate("window.__native||[]")

def click_card(pg, id_=SERIES):
    n0 = len(native(pg)); pg.click(f'.fp-nv-cw .fp-nv-wide[data-id="{id_}"]'); pg.wait_for_timeout(2500)
    return native(pg)[n0:], pg.evaluate("location.hash")

def state(st, id_=SERIES):
    it = [i for i in st.lib if i["_id"] == id_]
    return it[0]["state"] if it else None

def removed(st, id_=SERIES):
    it = [i for i in st.lib if i["_id"] == id_]
    return bool(it and it[0].get("removed"))

def only_4k(ctx, st):   # o addon só devolve 4K: não há fonte «igual» à de 1080p
    import re
    def h(r):
        if r.request.method == "OPTIONS": return r.fulfill(status=204, headers=mocks.CORS)
        r.fulfill(status=200, headers={**mocks.CORS, "content-type": "application/json"}, body=json.dumps({"streams": [mocks.streams(mocks.STREAM_BASE, "x")[1]]}))
    ctx.route("https://mock-streams.test/stream/**", h); ctx.route("https://mock-streams2.test/stream/**", h)

def run(b, prof):
    t = f"[{ENGINE} {prof}]"
    def sh(pg, n): pg.screenshot(path=f"{OUT}/{ENGINE}-{prof}-{n}.png", animations="disabled")

    # ---------- 1. fluxo principal ----------
    ctx, st, pg, errs = start(b, prof, [item(SERIES, "Série de Teste", "series", E(1, 1), 10 * M, D45)])
    play_ep(pg, E(1, 1))
    progress(pg, E(1, 1), int(D45 * 0.93), D45)   # E1 até 93 %
    s = state(st); c = card(pg)
    check(f"{t} E1 a 93 %: a conta passa ao E2 (1 ms) e o E1 fica visto", s and s["video_id"] == E(1, 2) and 0 < s["timeOffset"] < 5000 and s["watched"], s)
    check(f"{t} cartão: «T1 E2» com o nome e «Próximo episódio», sem barra", c and c["sub"].startswith("T1 E2") and "Episódio 1x2" in c["sub"] and c["badge"] == "Próximo episódio" and not c["bar"], c)
    sh(pg, "1-cartao-proximo")
    nat, h = click_card(pg)
    last = nat[-1] if nat else None
    check(f"{t} clique: o player abre (sem passar pela ficha)", bool(last) and "/detail/" not in h, (h, len(nat)))
    if last:
        a = last["a"]
        check(f"{t} clique: episódio 2 (T1 E2)", a[3] == E(1, 2), a[3])
        check(f"{t} clique: a partir do 0", a[4] == "0", a[4])
        check(f"{t} clique: com a mesma fonte (mesmo addon, qualidade e grupo)", a[0] == "https://cdn.test/a-1080.mkv" and json.loads(a[5]).get("srcAddon") == "Torrentio", (a[0], a[5][:80]))
    check(f"{t} fluxo: 0 erros na consola", not errs, errs[:2]); ctx.close()

    # ---------- 2. a meio de um episódio: minuto e fonte guardada ----------
    ctx, st, pg, errs = start(b, prof, [item(SERIES, "Série de Teste", "series", E(1, 2), 15 * M, D45)])
    play_ep(pg, E(1, 2)); progress(pg, E(1, 2), 15 * M, D45)
    c = card(pg); sh(pg, "2-cartao-a-meio")
    check(f"{t} a meio: «T1 E2 · nome» e barra a 33 %, sem «Próximo episódio»", c and c["sub"].startswith("T1 E2") and c["badge"] == "" and c["bar"] and abs(float(c["w"].rstrip('%')) - 33.3) < 1, c)
    nat, h = click_card(pg); a = nat[-1]["a"] if nat else None
    check(f"{t} a meio: abre o E2 no minuto 15 com a fonte guardada", a and a[3] == E(1, 2) and a[4] == str(15 * M) and a[0] == "https://cdn.test/a-1080.mkv", a and a[:5])
    ctx.close()

    # ---------- 3. sem fonte igual: a janela de fontes do episódio, não a ficha ----------
    ctx, st, pg, errs = start(b, prof, [item(SERIES, "Série de Teste", "series", E(1, 2), 1, 0)], prep=only_4k)
    pg.evaluate("(s)=>FP.store.rememberSource('%s',s)" % E(1, 1), stream_of())
    nat, h = click_card(pg)
    pg.wait_for_selector(".fp-fs-card, .fp-sheet-item, .fp-src-row", timeout=15000)
    check(f"{t} sem fonte igual: abre a janela de fontes do T1 E2 (não toca)", not nat and E(1, 2).replace(":", "%3A") in h, (h, len(nat)))
    sh(pg, "3-janela-de-fontes"); ctx.close()

    # ---------- 4. último episódio acabado: a série sai ----------
    ctx, st, pg, errs = start(b, prof, [item(SERIES, "Série de Teste", "series", E(2, 3), 10 * M, D45)])
    play_ep(pg, E(2, 3)); progress(pg, E(2, 3), D45, D45, True)
    check(f"{t} último episódio acabado: a série sai do Continuar a ver", card(pg) is None and state(st)["timeOffset"] == 0, state(st))
    check(f"{t} último episódio acabado: a série sai também do Mais Tarde (removed)", removed(st), state(st)); ctx.close()

    # ---------- 5. estados escritos por outras apps ----------
    casos = [("E1 acabado a 93 %, sem passar ao seguinte", item(SERIES, "Série de Teste", "series", E(1, 1), int(D45 * .93), D45), E(1, 2)),
             ("sem video_id", item(SERIES, "Série de Teste", "series", None, 10 * M, D45), E(1, 1)),
             ("sem video_id, E1 visto", item(SERIES, "Série de Teste", "series", None, 10 * M, D45, watched=watched_bits(0)), E(1, 2)),
             ("video_id já visto e sem tempo (E1 visto)", item(SERIES, "Série de Teste", "series", E(1, 1), 1, 0, watched=watched_bits(0)), E(1, 2)),
             ("video_id do seguinte com 1 ms", item(SERIES, "Série de Teste", "series", E(1, 2), 1, 0), E(1, 2)),
             ("E1 preso nos últimos 2 min de 22", item(SERIES, "Série de Teste", "series", E(1, 1), int(20.5 * M), 22 * M), E(1, 2))]
    for nome, it, esperado in casos:
        ctx, st, pg, errs = start(b, prof, [it])
        nat, h = click_card(pg)
        ok_ = esperado.replace(":", "%3A") in h or bool(nat and nat[-1]["a"][3] == esperado)
        check(f"{t} outra app: {nome} -> abre {esperado.split(':',1)[1]}", ok_, (h, [n['a'][3] for n in nat]))
        if nome.startswith("E1 acabado"):
            pg.wait_for_timeout(1500); s = state(st)
            check(f"{t} outra app: a conta é posta em dia (E2, E1 visto)", s["video_id"] == E(1, 2) and s["watched"], s)
        ctx.close()

    # ---------- 6. sem a lista de episódios ao guardar (Mac/telemóvel): acaba o E1 e continua no E2 ----------
    ctx, st, pg, errs = start(b, prof, [item(SERIES, "Série de Teste", "series", E(1, 1), 10 * M, D45)])
    play_ep(pg, E(1, 1), strip=True)
    progress(pg, E(1, 1), int(D45 * 0.93), D45)
    pg.wait_for_timeout(1500); s = state(st); c = card(pg)
    check(f"{t} sem lista ao guardar: acaba o E1 e o cartão mostra o E2", c and c["sub"].startswith("T1 E2") and c["badge"] == "Próximo episódio", (c, s and s["video_id"]))
    ctx.close()

    # ---------- 7. filmes ----------
    lib = [item(MOVIE, "Interstellar", "movie", MOVIE, 40 * M, 120 * M, day=1), item("tt0000301", "Filme Preso", "movie", "tt0000301", 114 * M, 120 * M, day=2),
           item("tt0000302", "Filme Quase", "movie", "tt0000302", 83 * M, 90 * M, day=3), item("tt0000303", "Filme Longo", "movie", "tt0000303", 109 * M, 120 * M, day=4)]
    ctx, st, pg, errs = start(b, prof, lib)
    c = card(pg, MOVIE); sh(pg, "7-filmes")
    check(f"{t} filme a meio: barra e «faltam 80 min»", c and c["bar"] and c["sub"] == "faltam 80 min" and c["badge"] == "" and abs(float(c["w"].rstrip('%')) - 33.3) < 1, c)
    check(f"{t} filme preso a 95 %: não aparece", card(pg, "tt0000301") is None)
    check(f"{t} filme com 7 min por ver (90 min, 92,2 %): não aparece", card(pg, "tt0000302") is None)
    check(f"{t} filme com o genérico de 12 min a correr (91 %): ainda aparece (só o player sabe)", card(pg, "tt0000303") is not None)
    pg.wait_for_timeout(1500)
    s1, s2 = state(st, "tt0000301"), state(st, "tt0000302")
    check(f"{t} filmes presos ficam vistos na conta, sem tempo", s1["flaggedWatched"] == 1 and s1["timeOffset"] == 0 and s2["flaggedWatched"] == 1 and s2["timeOffset"] == 0, (s1, s2))
    check(f"{t} filmes presos saem também do Mais Tarde (removed na conta)", removed(st, "tt0000301") and removed(st, "tt0000302"), (removed(st, "tt0000301"), removed(st, "tt0000302")))
    # genérico detetado pelo player: entrega «ended» aos 109 min
    pg.evaluate("FP.player.play({id:'tt0000303',type:'movie',name:'Filme Longo',poster:''},'tt0000303',%s)" % json.dumps(stream_of()))
    pg.wait_for_timeout(4200); progress(pg, "tt0000303", 109 * M, 120 * M, True)
    check(f"{t} filme fechado a meio do genérico (ended): sai e fica visto", card(pg, "tt0000303") is None and state(st, "tt0000303")["flaggedWatched"] == 1, state(st, "tt0000303"))
    check(f"{t} filme acabado pelo genérico: sai do Mais Tarde, o visto fica", removed(st, "tt0000303") and state(st, "tt0000303")["flaggedWatched"] == 1)
    check(f"{t} filmes: 0 erros na consola", not errs, errs[:2]); ctx.close()

def ficha_continuar(b, prof):
    """«Continuar» na ficha: toca já, na mesma fonte, no minuto onde parou, sem a janela; link velho: a mesma fonte pedida de novo ao addon; sem fonte igual: a janela"""
    t = f"[{ENGINE} {prof}]"
    def sh(pg, n): pg.screenshot(path=f"{OUT}/{ENGINE}-{prof}-{n}.png", animations="disabled")
    def abre(prep=None, antigo=None):
        ctx, st, pg, errs = start(b, prof, [item(MOVIE, "Interstellar", "movie", MOVIE, 10 * M, 169 * M)], prep=prep)
        pg.evaluate("(s)=>FP.store.rememberSource('%s',s)" % MOVIE, stream_of())   # a fonte escolhida da primeira vez
        if antigo:   # o link velho: tocado há 3 h e já expirado
            pg.evaluate("""([id,old])=>{var a=FP.ls.getJSON('fp.src',{});a[id].t=Date.now()-3*3600*1000;a[id].url=old;FP.ls.setJSON('fp.src',a)}""", [MOVIE, antigo])
        go(pg, BASE, f"#/detail/movie/{MOVIE}", ".fp-d-play", 1200)
        pg.wait_for_function("!document.querySelector('.fp-d-play').disabled && /Continuar/.test(document.querySelector('.fp-d-play').textContent)", timeout=15000)
        pg.evaluate("window.__native=[]")
        return ctx, st, pg, errs

    # 1. fonte guardada e fresca: toca já, na mesma fonte, no minuto 10 (600 000 ms), sem a janela de fontes
    ctx, st, pg, errs = abre(); sh(pg, "8-ficha-continuar")
    pg.click(".fp-d-play"); pg.wait_for_timeout(2500)
    n = native(pg); a = n[-1]["a"] if n else None
    check(f"{t} ficha «Continuar»: toca na mesma fonte, no minuto 10, sem janela", bool(a) and a[0] == "https://cdn.test/a-1080.mkv" and a[4] == str(10 * M) and pg.locator("#fp-sheet").count() == 0, a and a[:5])
    check(f"{t} ficha «Continuar»: há a ação de escolher outra fonte ({'Outra fonte' if prof == 'mac1440' else 'Fonte'})", pg.locator("text=Outra fonte" if prof == "mac1440" else "text=Fonte").count() >= 1, pg.locator("text=Outra fonte").count())
    ctx.close()

    # 2. link expirado (guardado há 3 h): a mesma fonte, pedida de novo ao mesmo addon, em silêncio; toca o link novo no minuto 10
    ctx, st, pg, errs = abre(antigo="https://cdn.test/EXPIRADO-a-1080.mkv")
    pg.click(".fp-d-play"); pg.wait_for_timeout(3500)
    n = native(pg); a = n[-1]["a"] if n else None
    check(f"{t} ficha «Continuar» com link expirado: re-resolve a mesma fonte (link novo) no minuto 10, sem janela", bool(a) and a[0] == "https://cdn.test/a-1080.mkv" and a[4] == str(10 * M) and pg.locator("#fp-sheet").count() == 0, a and a[:5])
    ctx.close()

    # 3. link expirado e o addon já não tem fonte igual: só então abre a janela de fontes
    ctx, st, pg, errs = abre(prep=only_4k, antigo="https://cdn.test/EXPIRADO-a-1080.mkv")
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=15000)
    check(f"{t} ficha «Continuar» sem fonte igual: abre a janela de fontes (não toca)", len(native(pg)) == 0 and pg.locator(".fp-fs-card").count() >= 1, (len(native(pg)), pg.locator(".fp-fs-card").count()))
    check(f"{t} ficha «Continuar»: 0 erros na consola", not errs, errs[:2]); ctx.close()


def main():
    with sync_playwright() as p:
        kw = {}
        if ENGINE == "chromium":
            kw = dict(executable_path=EXE or "/usr/bin/google-chrome", args=["--no-sandbox"]) if (EXE or os.path.exists("/usr/bin/google-chrome")) else dict(args=["--no-sandbox"])
        b = getattr(p, ENGINE).launch(**kw)
        for prof in PROFS: run(b, prof); ficha_continuar(b, prof)
        b.close()
    bad = [r for r in results if not r["ok"]]
    json.dump(results, open(f"{OUT}/resultados-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    print(f"{len(results) - len(bad)}/{len(results)} OK"); sys.exit(1 if bad else 0)

if __name__ == "__main__": main()
