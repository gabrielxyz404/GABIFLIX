"""«Transferir» (só app Android do telemóvel, ponte 6): botão na ficha e nos episódios, folha de qualidade, página Transferências com os estados,
apagar com confirmação, sem rede (?gfoff=1) com a faixa e a lista, por perfil; ponte antiga, Mac e navegador sem nada disto. Ponte e servidores de mentira.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 offline_web.py"""
import json, os, re, sys
sys.path.insert(0, os.path.dirname(__file__))
import mocks, common
from playwright.sync_api import sync_playwright

OUT = os.environ.get("OUT", "/tmp/out"); ENGINE = os.environ.get("ENGINE", "chromium"); BASE = common.BASE
os.makedirs(OUT, exist_ok=True)
MOVIE, SERIES = "tt0816692", "tt0944947"
GB = 1 << 30
fails = []
def check(n, ok, x=""):
    print(("ok   " if ok else "FALHA") + " " + n + ("" if ok else "  " + str(x)[:300]))
    if not ok: fails.append(n)

FAKE = """window.__dl=[];window.__play=[];var F={playSession:function(){},playSessionX:function(){window.__play.push([].slice.call(arguments))},
 dl:function(j){window.__dl.push(JSON.parse(j))},version:function(){return %d},transferencias:function(){return %s}};window.FramePlayNative=window.GabiFlixNative=F;
localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));
localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'',subLang:'pt',appLang:'auto'}]));"""

def item(i, vid, name, state, **k):
    d = dict(id=i, profile="p1", type="movie", metaId=vid, videoId=vid, name=name, season=-1, episode=-1, state=state, reason="", done=0, total=int(2.8 * GB), size=int(2.8 * GB), created=int(i[-1]), quality="normal")
    d.update(k); d["poster"] = "https://images.metahub.space/poster/medium/%s/img" % d["metaId"]; return d

def state():
    return {"free": 184 * GB, "size": 256 * GB, "wifiOnly": False, "emUsoTitle": "", "items": [
        item("x1", MOVIE, "Interstellar", "a_baixar", done=int(1.2 * GB)),
        item("x2", SERIES + ":1:1", "Série de Teste", "concluido", type="series", metaId=SERIES, season=1, episode=1, total=GB, done=GB, url="file:///d/x2.mkv", subsLocais=[{"path": "/d/x2.sub0.srt", "lang": "por", "name": "OpenSubtitles"}]),
        item("x3", SERIES + ":1:2", "Série de Teste", "concluido", type="series", metaId=SERIES, season=1, episode=2, total=GB, done=GB, url="file:///d/x3.mkv"),
        item("x4", "tt0000101", "O Relojoeiro", "concluido", total=int(3.2 * GB), done=int(3.2 * GB), url="file:///d/x4.mkv"),
        item("x5", "tt0000102", "Sinal Perdido", "fila", size=int(1.1 * GB), total=0),
        item("x6", "tt0000103", "Maré Alta", "erro", reason="fonte"),
        item("x7", "tt0000104", "De outro perfil", "concluido", profile="p2", url="file:///d/x7.mkv")]}

def fonte(flags, gb, res="1080p", codec="x264", nome="Pelicula.2019", svc="TB"):
    f = "%s.%s.WEB.%s" % (nome, res, codec)
    return {"name": "Torrentio\n[%s+] %s" % (svc, res), "title": "%s %s\n💾 %s GB" % (f, flags, gb), "url": "https://cdn.test/%s-%s-%s.mkv" % (res, gb, len(flags)), "behaviorHints": {"videoSize": int(gb * GB)}}
EN_IT, EN_ES, EN, ES, IT = "🇬🇧 🇮🇹", "🇬🇧 🇪🇸", "🇬🇧", "🇪🇸", "🇮🇹"
ESPANHOL = [fonte(EN_IT, 2.9), fonte(EN_ES, 2.2), fonte(EN_ES, 6)]
# as fontes de mentira de sempre têm só 1080p pesadas: junta-se uma leve para haver «Normal»
_streams, _meta = mocks.streams, mocks.meta
mocks.streams = lambda base, i: _streams(base, i) + ([fonte("🇬🇧", 2.3, nome="Interstellar.2014")] if base == mocks.STREAM_BASE else [])

def folha(b, errs, nome, fontes, pais="Spain"):
    """a folha num filme com estas fontes, perfil com inglês preferido; grava a captura e devolve (texto, linhas das qualidades, pedido à app)"""
    antes = (mocks.streams, mocks.meta)
    mocks.streams = lambda base, i: fontes if base == mocks.STREAM_BASE else []
    mocks.meta = lambda t, i: dict(_meta(t, i), country=pais, runtime="120 min")
    ctx, st = ctx_for(b)
    st.profiles = [{"id": "p1", "name": "Teste", "avatar": "a1", "appLang": "auto", "audioLang": "en", "subLang": "pt", "created": "2026-12-01T00:00:00.000Z"}]; st.libs = {}; st.profile_calls = []
    ctx.add_init_script("localStorage.setItem('fp.perfis',JSON.stringify([{id:'p1',name:'Teste',avatar:'a1',audioLang:'en',subLang:'pt',appLang:'auto'}]))")
    pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
    pg.goto(BASE + "/ui/index.html#/detail/movie/" + MOVIE); pg.wait_for_selector("[data-fp=dl-btn]", timeout=20000); pg.wait_for_timeout(1500)
    push(pg, {"free": 184 * GB, "items": []}); pg.click("[data-fp=dl-btn]"); pg.wait_for_selector(".fp-dl-card"); pg.wait_for_timeout(3000)
    t = pg.inner_text(".fp-dl-card"); qs = pg.eval_on_selector_all(".fp-dl-opt", "l=>l.map(e=>e.innerText.replace(/\\n/g,' | '))")
    pg.screenshot(path=OUT + "/" + nome + ".png")
    add = []
    if pg.is_enabled("[data-fp=dl-go]"): pg.click("[data-fp=dl-go]"); add = [c for c in pg.evaluate("window.__dl") if c["op"] == "add"]
    info = dict(go=bool(add), audio=add[0]["item"]["audio"] if add else "", url=add[0]["secret"]["url"] if add else "")
    ctx.close(); mocks.streams, mocks.meta = antes
    return t, qs, info

def escolha(pg, fontes, serie=False, pref="en", orig="", minutos=None):
    return pg.evaluate("a=>{const o=FP.dl.options(a[0],a[1],a[2],{orig:a[3],minutes:a[4]});return{q:Object.fromEntries(o.map(x=>[x.q,x.it.langs.join('/')+' '+Math.round(x.bytes/1073741824*10)/10])),no1080:!!o.no1080}}",
                       [fontes, serie, pref, orig, minutos])

def push(pg, s): pg.evaluate("s=>window.gfDownloads(s)", s); pg.wait_for_timeout(250)

def ctx_for(b, version=6, prof="phone", native=True, perfil="p1", on=True):
    kw = dict(common.PROFILES[prof]); kw["locale"] = "pt-PT"; kw["service_workers"] = "block"
    if prof == "phone": kw["viewport"] = {"width": 412, "height": 892}
    ctx = b.new_context(**kw)
    if native: ctx.add_init_script(FAKE % (version, "true" if on else "false"))
    st = mocks.State(); mocks.install(ctx, st, perfil=perfil)
    return ctx, st

def run():
    with sync_playwright() as p:
        exe = os.environ.get("CHROME_EXE")
        b = getattr(p, ENGINE).launch(**({"executable_path": exe, "args": ["--no-sandbox"]} if exe else {}))
        errs = []
        ctx, st = ctx_for(b); pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
        pg.goto(BASE + "/ui/index.html#/detail/movie/" + MOVIE); pg.wait_for_selector("[data-fp=dl-btn]", timeout=20000); pg.wait_for_timeout(2500)
        check("ficha: botão «Transferir»", pg.inner_text("[data-fp=dl-btn]").strip() == "Transferir")
        pg.screenshot(path=OUT + "/ficha-depois.png")
        push(pg, {"free": 184 * GB, "items": []}); pg.click("[data-fp=dl-btn]"); pg.wait_for_selector("[data-fp=dl-q-normal]", timeout=15000); pg.wait_for_timeout(1500)
        qs = pg.eval_on_selector_all(".fp-dl-opt", "l=>l.map(e=>e.innerText.replace(/\\n/g,' | '))")
        check("folha: só as qualidades que existem, com tamanho e livre", len(qs) >= 2 and all("GB" in q for q in qs) and "184 GB" in pg.inner_text(".fp-dl-card"), qs)
        pg.screenshot(path=OUT + "/folha-qualidade.png")
        pg.click("[data-fp=dl-go]")
        add = [c for c in pg.evaluate("window.__dl") if c["op"] == "add"]
        check("pede à app: item sem endereços, segredo à parte", len(add) == 1 and add[0]["item"]["videoId"] == MOVIE and add[0]["item"]["profile"] == "p1" and add[0]["item"]["subLang"] == "pt" and "http" not in json.dumps({k: v for k, v in add[0]["item"].items() if k != "posterUrl"}) and add[0]["secret"]["url"].startswith("https://") and "Torr" in add[0]["secret"]["bases"], add)
        s = state(); s["items"] = [s["items"][0]]; push(pg, s)
        check("ficha: estado a transferir com percentagem", "42 %" in pg.inner_text("[data-fp=dl-btn]") and pg.locator(".fp-dl-fill").count() == 1, pg.inner_text("[data-fp=dl-btn]"))
        pg.screenshot(path=OUT + "/botao-a-transferir.png")
        for k, t in (("fila", "Em fila"), ("pausado", "Em pausa"), ("erro", "Tentar de novo"), ("concluido", "Transferido")):
            s["items"][0].update(state=k, url="file:///d/x1.mkv"); push(pg, s)
            check("ficha: estado " + k, t in pg.inner_text("[data-fp=dl-btn]"), pg.inner_text("[data-fp=dl-btn]"))
        pg.click(".fp-dp-play"); pg.wait_for_timeout(400)
        pl = pg.evaluate("window.__play")
        x = json.loads(pl[0][5]) if pl else {}
        check("«Ver» de um transferido toca o ficheiro, com offline e legendas locais, sem addons", pl and pl[0][0] == "file:///d/x1.mkv" and x.get("offline") == 1 and x.get("bases") == [] and "subsLocais" in x, pl)

        pg.goto(BASE + "/ui/index.html#/detail/series/" + SERIES); pg.wait_for_selector("[data-fp=dl-ep]", timeout=20000); pg.wait_for_timeout(1500)
        check("série: cada episódio tem o seu botão", pg.locator("[data-fp=dl-ep]").count() == pg.locator("[data-fp=episode]").count() > 0)
        pg.evaluate("document.querySelector('[data-fp=dl-ep]').scrollIntoView({block:'center'})"); pg.screenshot(path=OUT + "/episodios.png")

        pg.goto(BASE + "/ui/index.html#/transferencias"); pg.wait_for_selector("[data-fp=dl-page]"); push(pg, state())
        t = pg.inner_text("[data-fp=dl-page]")
        check("página: espaço usado e livre, a transferir, fila, erro, série agrupada", all(w in t for w in ("usados", "184 GB livres", "de 2,8 GB", "em fila", "já não está disponível", "Tentar de novo", "2 episódios", "Só por Wi-Fi", "Desligado")), t)
        nota = state(); [x.update(subsNone=True, subLang="pt") for x in nota["items"] if x["state"] == "concluido"]; push(pg, nota)
        check("aviso: sem legendas extra na língua do perfil", "sem legendas extra em português" in pg.inner_text("[data-fp=dl-page]")); pg.screenshot(path=OUT + "/sem-legendas.png")
        [x.update(traduz=True) for x in nota["items"] if x.get("subsNone")]; push(pg, nota)
        check("aviso: dá para traduzir do inglês", "dá para traduzir do inglês" in pg.inner_text("[data-fp=dl-page]")); pg.screenshot(path=OUT + "/sem-legendas-traduz.png")
        push(pg, state())
        check("cada perfil vê só as suas", "De outro perfil" not in t)
        check("barra de baixo: três separadores, sem o das transferências", pg.locator(".fp-bnav .fp-tab").count() == 3 and pg.locator("[data-fp=tab-download], .fp-tab.selected").count() == 0 and pg.is_visible(".fp-top-back"))
        of = pg.evaluate("[...document.querySelectorAll('.fp-tab-label')].filter(e=>e.scrollWidth>e.parentNode.clientWidth).length")
        check("os rótulos cabem", of == 0, of)
        pg.screenshot(path=OUT + "/transferencias.png")
        pg.set_viewport_size({"width": 360, "height": 780}); pg.wait_for_timeout(300)
        check("a 360 px nada transborda", pg.evaluate("document.documentElement.scrollWidth<=360")); pg.screenshot(path=OUT + "/transferencias-360.png"); pg.set_viewport_size({"width": 412, "height": 892})
        check("«Transferir o próximo episódio» vem desligado", pg.get_attribute("[data-fp=dl-next]", "aria-checked") == "false")
        pg.click("[data-fp=dl-next]"); check("«Transferir o próximo episódio» liga-se", pg.get_attribute("[data-fp=dl-next]", "aria-checked") == "true" and pg.evaluate("localStorage.getItem('fp.dl.next')") == "1")
        pg.click("[data-fp=dl-next]")
        pg.click("[data-fp=dl-wifi]"); check("«Só por Wi-Fi» vem desligado e liga", pg.evaluate("window.__dl").pop() == {"op": "wifi", "on": True})
        pg.click("[data-fp=dl-edit]"); pg.click("[data-id=x4] [data-fp=dl-trash]"); pg.wait_for_selector("[data-fp=dl-confirm]")
        check("apagar pede confirmação (nada apagado antes)", not [c for c in pg.evaluate("window.__dl") if c["op"] == "remove"])
        pg.screenshot(path=OUT + "/confirmar-apagar.png")
        pg.click("[data-fp=confirm-ok]"); check("confirmado: apaga", pg.evaluate("window.__dl").pop() == {"op": "remove", "id": "x4"})
        pg.click("[data-fp=dl-edit]"); pg.click("[data-fp=dl-open-group]"); pg.wait_for_timeout(400)
        check("série agrupada abre os episódios", pg.locator("[data-fp=dl-row]").count() == 2 and "T1 E2" in pg.inner_text("[data-fp=dl-page]"))
        ctx.close()

        ctx, st = ctx_for(b, perfil=None); pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
        # sem rede: nada da internet responde
        fora = re.compile(r"^https://"); ctx.route(fora, lambda r: r.abort())
        pg.goto(BASE + "/ui/index.html?gfoff=1"); pg.wait_for_selector(".fp-pf-card", timeout=8000)
        check("sem rede: «Quem está a ver?» com os perfis guardados", "Teste" in pg.inner_text(".fp-pf-grid")); pg.screenshot(path=OUT + "/sem-rede-perfis.png")
        pg.click(".fp-pf-card"); pg.wait_for_selector("[data-fp=dl-page]", timeout=8000)
        s = state(); s["items"] = [x for x in s["items"] if x["state"] == "concluido"]; push(pg, s)
        check("sem rede: faixa e transferências", "Sem internet. Podes ver o que transferiste." in pg.inner_text("[data-fp=dl-page]"))
        pg.screenshot(path=OUT + "/sem-rede.png")
        pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(500)
        check("sem rede: o Início leva às transferências", pg.evaluate("location.hash") == "#/transferencias")
        push(pg, s); pg.click("[data-id=x4] .fp-dl-main"); pg.wait_for_timeout(300)
        check("sem rede: tocar abre o ficheiro", pg.evaluate("window.__play")[-1][0] == "file:///d/x4.mkv")
        pg.evaluate("window.gfNativeProgress(600000, 6000000, false, 'file:///d/x4.mkv', 'tt0000101')"); pg.wait_for_timeout(1500)
        pend = pg.evaluate("localStorage.getItem('fp.lib.pend.p1')")
        check("progresso sem rede fica guardado no perfil", pend and "tt0000101" in pend and not st.puts, (pend, st.puts[:1], pg.evaluate("[localStorage.getItem('gf-vlc-session'), localStorage.getItem('fp.lib.p1')]")))
        check("a sessão continua", pg.evaluate("!!localStorage.getItem('fp.auth2') && !!localStorage.getItem('fp.perfis')"))
        # a rede volta: envia sem passar por cima de um mais recente
        ctx.unroute(fora); mocks.install(ctx, st, perfil=None)
        pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_timeout(2500)
        check("com rede o progresso segue para a conta", any(c["_id"] == "tt0000101" and c["state"]["timeOffset"] == 600000 for c in st.puts) and "tt0000101" not in (pg.evaluate("localStorage.getItem('fp.lib.pend.p1')") or ""), st.puts)
        ctx.close()

        for name, kw in (("app antiga (ponte 5)", dict(version=5)), ("Mac", dict(prof="mac")), ("interruptor desligado", dict(on=False)), ("navegador", dict(prof="browser", native=False))):
            ctx, st = ctx_for(b, **kw)
            if name == "navegador": ctx.add_init_script("localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'t@example.com'}))")
            pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
            pg.goto(BASE + "/ui/index.html#/detail/movie/" + MOVIE); pg.wait_for_selector(".fp-d-play", timeout=20000); pg.wait_for_timeout(2000)
            check(name + ": sem botão nem entrada", pg.locator("[data-fp=dl-btn]").count() == 0 and pg.locator("[data-fp=tab-download]").count() == 0)
            if name.startswith("app"):
                pg.screenshot(path=OUT + "/ficha-antes.png")
            ctx.close()
        # interruptor desligado: sem internet a app abre na mesma, só com o aviso
        ctx, st = ctx_for(b, on=False); pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
        ctx.route(re.compile(r"^https://"), lambda r: r.abort())
        pg.goto(BASE + "/ui/index.html?gfoff=1"); pg.wait_for_selector("[data-fp=dl-page]", timeout=8000)
        check("interruptor desligado, sem rede: abre com o aviso, sem separador nem pedidos à app", "quando houver rede" in pg.inner_text("[data-fp=dl-page]") and pg.locator("[data-fp=tab-download]").count() == 0 and not pg.evaluate("window.__dl"), pg.inner_text("[data-fp=dl-page]"))
        ctx.close()
        # ---------- que fonte se transfere ----------
        t, qs, info = folha(b, errs, "folha-espanhol", ESPANHOL)
        check("filme espanhol, preferida inglês: «Normal» é o EN/ES de 2,2 GB e «Alta» o de 6 GB", len(qs) == 2 and "Normal" in qs[0] and "2,2 GB" in qs[0] and "6 GB" in qs[1] and info["audio"] == "EN/ES", (qs, info))
        t, qs, info = folha(b, errs, "folha-so-720p", [fonte(EN_ES, 1.1, res="720p")])
        check("só 720p: diz que não há 1080p e o botão não está ativo", "Não há 1080p para transferir." in t and not qs and not info["go"] and "720p |" not in t, (t, qs, info))
        t, qs, info = folha(b, errs, "folha-4k-simples", [fonte(EN, 2.2), fonte(EN, 20, res="2160p", codec="x265.HDR"), fonte(EN, 25, res="2160p")])
        check("a «Máxima» diz só «4K»", len(qs) == 2 and "Máxima | 4K | 25 GB" in qs[1] and "HDR" not in t, qs)
        ctx, st = ctx_for(b); pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
        pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_function("window.FP && FP.dl && FP.fontes")
        r = escolha(pg, ESPANHOL, orig="es"); check("língua antes do tamanho: EN/ES", r["q"] == {"normal": "EN/ES 2.2", "alta": "EN/ES 6"}, r)
        dois = [fonte(EN_IT, 1.7), fonte(EN_ES, 2.2)]
        r = escolha(pg, dois, orig=""); check("sem original conhecida: só a preferida, o mais perto do tamanho", r["q"]["normal"] == "EN/IT 1.7", r)
        r = escolha(pg, dois, orig="es"); check("com original conhecida: a que tem as duas", r["q"]["normal"] == "EN/ES 2.2", r)
        r = escolha(pg, [fonte(ES, 1.7), fonte(EN, 2.2)], orig="es"); check("sem as duas: a preferida antes da original", r["q"]["normal"] == "EN 2.2", r)
        r = escolha(pg, [fonte(IT, 1.7), fonte(ES, 2.2)], orig="es"); check("sem a preferida: a original antes do resto", r["q"]["normal"] == "ES 2.2", r)
        r = escolha(pg, [fonte(EN, 1.7), fonte("Multi", 2.2)], orig="es"); check("«Multi» conta como tendo todas", r["q"]["normal"] == "Multi 2.2", r)
        r = escolha(pg, [fonte(EN, 1.7, svc="TB"), fonte(EN_ES, 2.2, svc="RD")], orig="es"); check("a língua vem antes de TorBox/Real-Debrid", r["q"]["normal"] == "EN/ES 2.2", r)
        r = escolha(pg, [fonte(EN_ES, 6), fonte(IT, 2)], orig="es"); check("acima do limite não passa a «Normal», mesmo com a língua certa", r["q"] == {"normal": "IT 2", "alta": "EN/ES 6"}, r)
        r = escolha(pg, [fonte(IT, 2), fonte(EN, 1.8)], orig="en"); check("original = preferida", r["q"]["normal"] == "EN 1.8", r)
        r = escolha(pg, [fonte(IT, 1.7), fonte(ES, 2.2)], pref="", orig="es"); check("sem preferida vale a original", r["q"]["normal"] == "ES 2.2", r)
        r = escolha(pg, [fonte(EN, 1.7), fonte(EN, 1.2, codec="x265")]); check("«Normal» prefere HEVC", r["q"]["normal"] == "EN 1.2", r)
        r = escolha(pg, [fonte(EN, 1.1), fonte(EN, 0.7, codec="x265")]); check("abaixo do mínimo não há «Normal»", "normal" not in r["q"] and not r["no1080"], r)
        r = escolha(pg, [fonte(EN, 1.7, codec="x264.HDTS"), fonte(EN, 1.8, codec="CAM")]); check("CAM e TS ficam de fora", r["q"] == {}, r)
        r = escolha(pg, [fonte(EN, 1.7, nome="Cam.2018")]); check("um filme chamado «Cam» não é uma filmagem", "normal" in r["q"], r)
        r = escolha(pg, [fonte(EN, 2.9)], minutos=180); check("filme de 3 h: o limite cresce com a duração", r["q"].get("normal") == "EN 2.9", r)
        r = escolha(pg, [fonte(EN, 0.7), fonte(EN, 2.2)], serie=True, minutos=45); check("série: a mesma proporção por minuto", r["q"] == {"normal": "EN 0.7", "alta": "EN 2.2"}, r)
        r = escolha(pg, [fonte(EN, 1.1, res="720p")]); check("só 720p: nada para transferir e marca no1080", r == {"q": {}, "no1080": True}, r)
        seis = fonte("🇬🇧 🇪🇸 🇫🇷 🇮🇹 🇩🇪 🇵🇱", 1.7, codec="x264.Multi.EAC3")
        r = escolha(pg, [seis, fonte(EN_ES, 2.2, codec="x264.TrueHD.7.1"), fonte(EN_ES, 2.3, codec="x264.EAC3")], orig="es"); check("«Normal»: EN/ES E-AC3 ganha a TrueHD e a seis línguas", r["q"]["normal"] == "EN/ES 2.3", r)
        for pesado in ("DTS-HD.MA", "DTS-X", "FLAC"):
            r = escolha(pg, [fonte(EN, 1.7, codec="x264." + pesado), fonte(EN, 2.2, codec="x264.AAC")]); check("«Normal»: áudio leve antes de " + pesado, r["q"]["normal"] == "EN 2.2", r)
        r = escolha(pg, [fonte("Multi", 1.7), fonte(EN_ES, 2.2)], orig="es"); check("«Multi» perde contra as duas línguas certas", r["q"]["normal"] == "EN/ES 2.2", r)
        r = escolha(pg, [fonte(EN, 2, res="2160p", codec="x265.HDR"), fonte(EN, 20, res="2160p", codec="x265.DV")])
        check("4K só em HDR/DV: sem «Máxima»", r["q"] == {} and r["no1080"], r)
        r = escolha(pg, [fonte(EN, 2)] + [fonte(EN, 20, res="2160p", codec="x265.HDR10"), fonte(EN, 30, res="2160p", codec="x265.SDR")]); check("4K SDR ao lado de HDR: escolhe o SDR", r["q"] == {"normal": "EN 2", "maxima": "EN 30"}, r)
        r = escolha(pg, [fonte(EN, 1.7, codec="x265.HDR10"), fonte(EN, 2.2)]); check("1080p HDR10 ao lado de 1080p simples: o simples", r["q"] == {"normal": "EN 2.2"}, r)
        for c in ("HDR10+.x265", "HLG.x265", "DoVi.x265", "BluRay.REMUX", "3D.HSBS", "x264.SBS"):
            r = escolha(pg, [fonte(EN, 2, codec=c), fonte(EN, 9, codec=c)]); check("fica de fora: " + c, r["q"] == {}, r)
        r = escolha(pg, [fonte(EN, 2, nome="Step.Up.3D.2010")]); check("«3D» no título não é um ficheiro 3D", "normal" in r["q"], r)
        ctx.close()
        for pais, esperado in (("Spain, United States", "EN/IT"), ("Mexico, Spain", "EN/ES")):
            t, qs, info = folha(b, errs, "folha-pais-" + esperado.replace("/", ""), dois, pais)
            check("país «%s»: %s" % (pais, esperado), info["audio"] == esperado, (qs, info))
        check("sem erros de JS", not errs, errs)
        b.close()
    print("FALHAS:", fails); sys.exit(1 if fails else 0)

run()
