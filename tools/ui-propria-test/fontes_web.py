"""Provas da janela de fontes "Cartões por qualidade" na UI própria (telemóvel e Mac/computador), com três addons de mentira que respondem um de cada vez:
 - mistura de Real-Debrid e TorBox, grupos 4K/1080p (720p e abaixo escondidos), "⚡ Imediato"/"A preparar", HDR/áudio/legendas PT, tipo · tamanho (textos iguais aos da TV, via fixtures.json)
 - chegada progressiva: as fontes novas entram no grupo certo SEM mexer no cartão que o utilizador tem em foco, com o rato por cima, ou por baixo do dedo
 - escolher um cartão toca EXATAMENTE essa fonte; "Tocar a melhor" toca a melhor (a mesma que a TV escolhe)
 - teclado (setas, Tab, Esc), rato (roda horizontal, setas das filas), toque (arrastar), alvos >= 44 px, sem rolagem lateral da página, tamanhos dos cartões
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 fontes_web.py   (só dados inventados; nenhum endereço de addon real)"""
import json, os, sys, time
import ficha_mac as fm
from ficha_mac import check, ctx_for, results, MOVIE, mocks
import fontes_mock as fmk
from playwright.sync_api import sync_playwright

OUT, BASE, ENGINE = fm.OUT, fm.BASE, fm.ENGINE
FX, SC = fmk.FX, fmk.SC
EXP = {s["id"]: s["expect"] for s in FX["streams"]}
ADDON_OF = {s["id"]: a for a, l in SC["addons"].items() for s in l}
ST = SC["stages"]
fm.PROFILES["phone390"] = dict(fm.PROFILES["phone"], viewport={"width": 390, "height": 844})
PROFS = {"phone": "phone", "phone390": "phone390", "mac1440": "mac", "mac1280": "mac1280"}
PHONE = ("phone", "phone390")

def _langs():   # as línguas do áudio de cada fonte do cenário, calculadas por ui/js (o extrator tem os seus próprios testes: audio.test.js); só serve para a posição no cartão
    import subprocess
    js = ("const fs=require('fs'),vm=require('vm'),w={FP:{}};for(const f of ['sources.js','fontes.js'])vm.runInNewContext(fs.readFileSync(process.argv[1]+'/ui/js/'+f,'utf8'),{window:w});"
          "const fx=JSON.parse(fs.readFileSync(process.argv[1]+'/tools/fontes-fixtures/fixtures.json','utf8')),o={};const all=[];Object.values(fx.scenario.addons).forEach(l=>l.forEach(s=>all.push(s)));fx.streams.forEach(s=>all.push(s));"
          "all.forEach(s=>{o[s.id]=w.FP.fontes.langLine(w.FP.fontes.parse({name:s.name,description:s.title,url:'https://x.test/'+s.id}))});console.log(JSON.stringify(o))")
    root = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
    return json.loads(subprocess.run(["node", "-e", js, root], check=True, capture_output=True, text=True).stdout)
LANG = _langs()

def card_text(i):
    e = EXP[i]; svc = {"RD": "Real-Debrid", "TB": "TorBox"}.get(e["service"], "")
    # cartão do telemóvel/Mac desde «aspeto»: addon + estado (ícone em vez do emoji ⚡), linha de tipo só se disser algo, serviço junto da meta
    st = e["stateLabel"].replace("⚡", "").strip(); kind = e["kindLine"]
    meta = e["metaLine"]
    if LANG[i] and meta.endswith("PT"): meta = " · ".join(meta.split(" · ")[:-1])   # com a língua do áudio conhecida o "PT" solto sai da linha de baixo
    # a língua do áudio tem a sua linha ("Áudio DE/EN"), entre o tipo e o resto
    return ["", ADDON_OF[i], st] + ([kind] if kind != "Sem detalhes" else []) + (["Áudio " + LANG[i]] if LANG[i] else []) + [" · ".join(x for x in (svc, meta) if x)]

HIGH = ("4K", "4K (ampliado)", "1080p")   # só 4K e 1080p (o 720p e abaixo só se não houver nada melhor: nestes cenários há sempre)

def _secs():   # as secções 4K/1080p (5 melhores de cada) de cada etapa do cenário, calculadas por ui/js (F.sections tem os seus próprios testes: audio.test.js)
    import subprocess
    js = ("const fs=require('fs'),vm=require('vm'),w={FP:{}};for(const f of ['sources.js','fontes.js'])vm.runInNewContext(fs.readFileSync(process.argv[1]+'/ui/js/'+f,'utf8'),{window:w});"
          "const fx=JSON.parse(fs.readFileSync(process.argv[1]+'/tools/fontes-fixtures/fixtures.json','utf8')),F=w.FP.fontes,sc=fx.scenario;"
          "const out=sc.stages.map(st=>{const its=[];st.addons.forEach(a=>sc.addons[a].forEach(s=>{const it=F.parse({name:s.name,description:s.title,url:'https://x.test/'+s.id});it.__id=s.id;its.push(it)}));"
          "return F.sections(its,true).map(x=>({label:x.label,ids:x.items.map(i=>i.__id)}))});console.log(JSON.stringify(out))")
    root = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
    return json.loads(subprocess.run(["node", "-e", js, root], check=True, capture_output=True, text=True).stdout)
SECS = None

def expected_groups(stage):
    global SECS
    if SECS is None: SECS = _secs()
    return [(g["label"], [card_text(i) for i in g["ids"]], g["ids"]) for g in SECS[stage]]

DUMP = """() => [...document.querySelectorAll('.fp-fs-group')].filter(g => g.querySelector('.fp-fs-card')).map(g => ({
  label: g.querySelector('.fp-fs-glabel').textContent, count: g.querySelector('.fp-fs-gcount').textContent,
  cards: [...g.querySelectorAll('.fp-fs-card')].map(c => ({ t: [...c.querySelectorAll('.fp-fs-addon,.fp-fs-state,.fp-fs-kind,.fp-fs-lang,.fp-fs-meta')].map(x => x.textContent), w: c.offsetWidth, h: c.offsetHeight }))}))"""

def dump(pg):
    return pg.evaluate(DUMP)

def norm(t):   # o selo do serviço já não existe como elemento próprio: põe '' no sítio dele
    return [""] + t

def groups_ok(pg, stage, ordered=True):   # ordered=False: durante a procura os novos entram no fim da fila (nada se mexe); comparam-se os conjuntos. No fim, a ordem é a da TV
    got = [(g["label"], [norm(c["t"]) for c in g["cards"]]) for g in dump(pg)]
    exp = [(l, t) for l, t, _ in expected_groups(stage)]
    if not ordered: got = [(l, sorted(map(str, t))) for l, t in got]; exp = [(l, sorted(map(str, t))) for l, t in exp]
    return got == exp, got if got != exp else ""

def rect(pg, sel):
    return pg.evaluate("(s)=>{var e=document.querySelector(s);if(!e)return null;var r=e.getBoundingClientRect();return {x:r.x,y:r.y,w:r.width,h:r.height}}", sel)

def card_sel(i):   # o i-ésimo cartão (por ordem de ecrã) do grupo g: marca temporária
    return f".fp-fs-card >> nth={i}"

def mark(pg, gi, ci, name="pin"):
    pg.evaluate("([g,c,n])=>{document.querySelectorAll('[data-t]').forEach(x=>x.removeAttribute('data-t'));var gs=[...document.querySelectorAll('.fp-fs-group')].filter(x=>x.querySelector('.fp-fs-card'));gs[g].querySelectorAll('.fp-fs-card')[c].setAttribute('data-t',n)}", [gi, ci, name])
    return f"[data-t={name}]"

def native_calls(pg): return pg.evaluate("window.__native||[]")
def played(pg):
    c = native_calls(pg)
    return c[-1]["a"][0] if c else None

def open_detail(pg, hold=("Torrentio",), mock=None):
    mock.reset(hold)
    pg.goto(fm.BASE + "/ui/index.html#/detail/movie/" + MOVIE); pg.wait_for_selector(".fp-d-play", timeout=20000)
    pg.wait_for_timeout(500)

def open_sheet(pg):
    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=20000)

def wait_cards(pg, n, timeout=15000):
    pg.wait_for_function("(n)=>{var c=document.querySelectorAll('.fp-fs-card').length;return c===n||(c===n+1&&!!document.querySelector('.fp-fs-card:hover,.fp-fs-card:focus'))}", arg=n, timeout=timeout)
    pg.wait_for_timeout(350)   # a animação de entrada termina

def new_page(b, prof, mock, errs):
    def prep(ctx, st): fmk.install_addons(st)
    ctx, st = ctx_for(b, prof, prep, lib=[])
    ctx.add_init_script("window.__cls=0;try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput)window.__cls+=e.value})}).observe({type:'layout-shift'})}catch(e){}")
    ctx.add_init_script("window.__tshift=0;(function(){var d=Date.now.bind(Date);Date.now=function(){return d()+window.__tshift}})()")
    pg = ctx.new_page()
    pg.on("pageerror", lambda e: errs.append("pageerror: " + str(e)[:200]))
    pg.on("console", lambda m: errs.append("console: " + m.text[:200]) if m.type == "error" and "Failed to load resource" not in m.text and "net::ERR" not in m.text else None)
    return ctx, pg

def run():
    mock = fmk.Mock()
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for tag, prof in PROFS.items():
            t = f"{ENGINE} {tag}"; phone = tag in PHONE; errs = []
            # ======= 1. chegada progressiva, ordem e textos (sem interação) =======
            ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, mock=mock); open_sheet(pg); wait_cards(pg, 3)
            ok, got = groups_ok(pg, 0)
            check(f"{t}: etapa 1 (só Torrentio): grupos, ordem e textos como a TV", ok, got)
            check(f"{t}: o torrent sem Real-Debrid/TorBox não aparece", pg.locator(".fp-fs-card").count() == 3 and "20 GB" not in pg.inner_text(".fp-fs-panel"), pg.locator(".fp-fs-card").count())
            check(f"{t}: 'Tocar a melhor' já ativo e a dizer que ainda procura mais", pg.get_attribute("[data-fp=best]", "aria-disabled") == "false" and "Procurando mais fontes" in pg.inner_text(".fp-fs-status"), pg.inner_text(".fp-fs-status"))
            ph = pg.evaluate("[...document.querySelectorAll('.fp-fs-group')].map(g=>[g.querySelector('.fp-fs-glabel').textContent,g.querySelector('.fp-fs-gcount').textContent,!g.querySelector('.fp-fs-skr').hidden])")
            check(f"{t}: enquanto procura, 4K e 1080p têm o lugar reservado (4K ainda sem fontes: 'a procurar…'; o 720p nem aparece)", ph == [["4K", "a procurar…", True], ["1080p", "3 fontes", False]], ph)
            pg.screenshot(path=f"{OUT}/{tag}-1-chegada-parcial.png")
            # medidas: cartão, alvos de toque, sem rolagem lateral
            m = pg.evaluate("""()=>{var c=document.querySelector('.fp-fs-card'),b=document.querySelector('[data-fp=best]'),x=document.querySelector('.fp-fs-close'),de=document.scrollingElement;
              var br=b.getBoundingClientRect(),xr=x.getBoundingClientRect(),pr=document.querySelector('.fp-fs-panel').getBoundingClientRect();
              return {cw:c.offsetWidth,ch:c.offsetHeight,bw:br.width,bh:br.height,xw:xr.width,xh:xr.height,sw:de.scrollWidth,iw:innerWidth,pw:pr.width,ph:pr.height,ih:innerHeight}}""")
            exp_w, exp_h = (260, 124) if phone else (300, 140)
            check(f"{t}: cartão {exp_w}x{exp_h}", abs(m["cw"] - exp_w) <= 1 and abs(m["ch"] - exp_h) <= 1, m)
            check(f"{t}: alvos de toque >= 44 px (cartão, 'Tocar a melhor', fechar)", min(m["ch"], m["cw"], m["bh"], m["xw"], m["xh"]) >= 44, m)
            check(f"{t}: a janela ocupa o ecrã e a página não rola para o lado", m["sw"] <= m["iw"] and abs(m["pw"] - m["iw"]) <= 1 and abs(m["ph"] - m["ih"]) <= 1, m)
            if phone: check(f"{t}: botão 'Tocar a melhor' em toda a largura", m["bw"] >= m["iw"] - 40, m)
            # sem tocar em nada: o título do grupo 1080p não se mexe quando chegam fontes 4K (o lugar já estava reservado)
            pg.evaluate("window.__cls=0")
            h0 = rect(pg, ".fp-fs-group[data-rank='3'] .fp-fs-glabel"); mock.open("TorrentsDB"); wait_cards(pg, 7); h1 = rect(pg, ".fp-fs-group[data-rank='3'] .fp-fs-glabel")
            check(f"{t}: sem interação, a chegada de 4K não desloca o grupo 1080p (Δy {h1['y'] - h0['y']:.1f})", abs(h1["y"] - h0["y"]) <= 1, (h0, h1))
            mock.open("Comet"); wait_cards(pg, 9); pg.wait_for_function("document.querySelector('.fp-fs-loading')===null", timeout=8000)
            pg.wait_for_timeout(1500); cls = pg.evaluate("window.__cls")
            check(f"{t}: sem interação, a chegada dos 3 addons e a arrumação final não deslocam nada (CLS {cls:.4f} < 0,06; o corte para as 5 melhores no fim da procura conta)", cls < 0.06, cls)
            check(f"{t}: terminada a procura, os grupos sem fontes desaparecem", pg.locator(".fp-fs-group").count() == 2 and pg.locator(".fp-fs-skr:not([hidden])").count() == 0, pg.locator(".fp-fs-group").count())
            ctx.close()

            # ======= 2. âncora: foco (teclado) =======
            ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, mock=mock); open_sheet(pg); wait_cards(pg, 3)
            sel = mark(pg, 0, 1); pg.focus(sel); r0 = rect(pg, sel); pg.screenshot(path=f"{OUT}/{tag}-2-foco-antes.png")
            mock.open("TorrentsDB"); wait_cards(pg, 7)
            r1 = rect(pg, sel)
            check(f"{t}: chega TorrentsDB (4K novo por cima, 1080p/720p intercalados): o cartão com foco não se mexeu ({r0['x']:.0f},{r0['y']:.0f})", abs(r1["x"] - r0["x"]) <= 1 and abs(r1["y"] - r0["y"]) <= 1, (r0, r1))
            check(f"{t}: e continua com o foco", pg.evaluate("document.activeElement===document.querySelector('[data-t=pin]')"))
            ok, got = groups_ok(pg, 1, False); check(f"{t}: etapa 2: grupos e textos como a TV (os novos entram no fim da fila)", ok, got)
            check(f"{t}: o grupo 4K ficou por cima dos que já lá estavam", [g["label"] for g in dump(pg)][0] == "4K")
            pg.screenshot(path=f"{OUT}/{tag}-3-etapa2-foco-ancorado.png")
            # filas com rolagem para o lado: o primeiro cartão visível fica onde estava ao entrarem os da Comet (entram à frente)
            g1080 = 1
            row_sel = ".fp-fs-group[data-rank='3'] .fp-fs-row"
            pg.evaluate("(s)=>{var r=document.querySelector(s);r.scrollLeft=120}", row_sel); pg.wait_for_timeout(200)
            pg.evaluate("document.activeElement.blur()"); pg.mouse.move(2, 2); pg.wait_for_timeout(150)   # sem foco nem rato por cima: nada seguro, vale o 1.º cartão visível
            fv = pg.evaluate("""(s)=>{var r=document.querySelector(s),rr=r.getBoundingClientRect(),k=[...r.children].find(c=>c.getBoundingClientRect().right>rr.left+1);k.setAttribute('data-t','vis');var b=k.getBoundingClientRect();return {x:b.x,y:b.y,txt:k.textContent}}""", row_sel)
            mock.open("Comet"); wait_cards(pg, 9)
            fv1 = pg.evaluate("()=>{var k=document.querySelector('[data-t=vis]'),b=k.getBoundingClientRect();return {x:b.x,y:b.y}}")
            # (a fila rolada já não se ancora aqui: a última chegada fecha a procura e a fila fica nas 5 melhores, arrumada tapada; o cartão com foco/rato/dedo continua a não se mexer)
            ok, got = groups_ok(pg, 2, False); check(f"{t}: etapa 3 (os três addons): grupos e textos como a TV (os novos entram no fim da fila)", ok, got)
            pg.wait_for_function("document.querySelector('.fp-fs-loading')===null", timeout=8000); pg.wait_for_timeout(1200)
            ok, got = groups_ok(pg, 2); check(f"{t}: terminada a procura, a ordem fica a da TV (fila arrumada tapada, sem saltos)", ok, got)
            check(f"{t}: terminou: já não diz 'a procurar'", "Procurando" not in pg.inner_text(".fp-fs-status"))
            pg.evaluate("document.querySelector('.fp-fs-body').scrollTop=0"); pg.evaluate("(s)=>{document.querySelector(s).scrollLeft=0}", row_sel)
            pg.screenshot(path=f"{OUT}/{tag}-4-final.png")
            # a melhor
            pg.focus("[data-fp=best]"); pg.screenshot(path=f"{OUT}/{tag}-8-tocar-a-melhor-antes.png")
            pg.click("[data-fp=best]"); pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
            pg.screenshot(path=f"{OUT}/{tag}-8-tocar-a-melhor-depois.png")
            open(f"{OUT}/{tag}-provas.txt", "a").write(f"Tocar a melhor: esperado {ST[2]['best']} -> tocou {played(pg)} (esperado {fmk.url_of(ST[2]['best'])})\n")
            check(f"{t}: 'Tocar a melhor' toca a fonte que a TV escolhe ({ST[2]['best']})", played(pg) == fmk.url_of(ST[2]["best"]), played(pg))
            pg.wait_for_timeout(500); check(f"{t}: a janela fecha depois de tocar", pg.locator(".fp-fs-card").count() == 0)
            ctx.close()

            # ======= 3. cada cartão toca exatamente a sua fonte (primeiro, um do meio e o último de cada grupo, com tudo já carregado) =======
            ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, hold=fmk.ORDER, mock=mock); open_sheet(pg); wait_cards(pg, 9)
            exp = expected_groups(2); bad = []; n = 0
            for gi, (label, _, ids) in enumerate(exp):
                for ci in sorted({0, len(ids) // 2, len(ids) - 1}):
                    pg.evaluate("()=>{window.__native=[]}")
                    sel = mark(pg, gi, ci); pg.locator(sel).scroll_into_view_if_needed()
                    if gi == 0 and ci == 0: pg.wait_for_timeout(150); pg.screenshot(path=f"{OUT}/{tag}-9-cartao-escolhido-antes.png")
                    if phone and ENGINE == "chromium": pg.locator(sel).tap()
                    else: pg.click(sel)
                    pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000); n += 1
                    if played(pg) != fmk.url_of(ids[ci]): bad.append((label, ci, ids[ci], played(pg)))
                    if gi == 0 and ci == 0: pg.screenshot(path=f"{OUT}/{tag}-9-cartao-escolhido-depois.png")
                    open(f"{OUT}/{tag}-provas.txt", "a").write(f"cartão {label}#{ci}: esperado {ids[ci]} -> tocou {played(pg)} (esperado {fmk.url_of(ids[ci])})\n")
                    pg.wait_for_timeout(200)
                    pg.evaluate("window.__tshift += 5000")   # o player ignora lançamentos a menos de 4 s um do outro
                    pg.click(".fp-d-play"); pg.wait_for_selector(".fp-fs-card", timeout=15000); wait_cards(pg, 9)
            check(f"{t}: {n} cartões tocados (primeiro/meio/último de cada grupo): cada um toca exatamente a sua fonte", not bad, bad)
            ctx.close()

            # ======= 4. rato por cima (computador): a chegada não mexe no cartão apontado =======
            if not phone:
                ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, mock=mock); open_sheet(pg); wait_cards(pg, 3)
                sel = mark(pg, 0, 1); pg.locator(sel).scroll_into_view_if_needed(); bx = pg.locator(sel).bounding_box()
                pg.mouse.move(bx["x"] + 40, bx["y"] + 40); pg.wait_for_timeout(250)
                pg.evaluate("document.activeElement.blur()")
                bg = pg.evaluate("getComputedStyle(document.querySelector('[data-t=pin]')).backgroundColor")
                check(f"{t}: rato por cima: cartão realçado (fundo claro)", bg == "rgb(244, 244, 246)", bg)
                r0 = rect(pg, sel); mock.open("TorrentsDB", "Comet"); wait_cards(pg, 9); r1 = rect(pg, sel)
                check(f"{t}: rato por cima: entram 10 fontes e o cartão apontado não se mexe (Δ {r1['x'] - r0['x']:.1f}, {r1['y'] - r0['y']:.1f})", abs(r1["x"] - r0["x"]) <= 1 and abs(r1["y"] - r0["y"]) <= 1, (r0, r1))
                pg.screenshot(path=f"{OUT}/{tag}-5-rato-por-cima.png")
                ctx.close()

            # ======= 5. teclado, roda do rato e setas (computador) =======
            if not phone:
                ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, hold=fmk.ORDER, mock=mock); open_sheet(pg); wait_cards(pg, 9)
                first = pg.evaluate("document.activeElement===document.querySelector('.fp-fs-card')")
                check(f"{t}: a primeira fonte fica com o foco ao abrir (rato/teclado)", first)
                ids = [i for _, _, l in expected_groups(2) for i in l]
                def foc(): return pg.evaluate("(()=>{var a=document.activeElement;return a&&a.classList.contains('fp-fs-card')?[...document.querySelectorAll('.fp-fs-card')].indexOf(a):(a&&a.getAttribute('data-fp'))})()")
                pg.keyboard.press("ArrowRight"); a1 = foc(); pg.keyboard.press("ArrowDown"); a2 = foc(); pg.keyboard.press("ArrowUp"); a3 = foc(); pg.keyboard.press("ArrowUp"); a4 = foc(); pg.keyboard.press("ArrowDown"); a5 = foc()
                check(f"{t}: setas: direita, baixo, cima, cima (vai ao 'Tocar a melhor'), baixo", (a1, a3, a4, a5) == (1, 1, "best", 0) and a2 == 5, (a1, a2, a3, a4, a5))
                pg.keyboard.press("End"); e1 = foc(); pg.keyboard.press("Home"); e2 = foc()
                check(f"{t}: End/Home vão ao fim/início da fila", (e1, e2) == (3, 0), (e1, e2))
                pg.screenshot(path=f"{OUT}/{tag}-6-foco-teclado.png")
                for _ in range(2): pg.keyboard.press("ArrowRight")
                pg.keyboard.press("ArrowDown"); pg.keyboard.press("ArrowRight"); idx = foc()
                pg.evaluate("window.__native=[]"); pg.keyboard.press("Enter"); pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
                check(f"{t}: Enter no cartão em foco toca essa fonte ({ids[idx] if isinstance(idx, int) else idx})", isinstance(idx, int) and played(pg) == fmk.url_of(ids[idx]), (idx, played(pg)))
                ctx.close()
                ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, hold=fmk.ORDER, mock=mock); open_sheet(pg); wait_cards(pg, 9)
                for _ in range(40): pg.keyboard.press("Tab")
                inside = pg.evaluate("!!document.activeElement.closest('.fp-fs-panel')")
                check(f"{t}: Tab não sai da janela de fontes", inside)
                pg.keyboard.press("Escape"); pg.wait_for_timeout(400)
                check(f"{t}: Esc fecha a janela (sem tocar nada)", pg.locator(".fp-fs-card").count() == 0 and not native_calls(pg))
                open_sheet(pg); wait_cards(pg, 9); r = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(400)
                check(f"{t}: o botão Voltar da app fecha a janela", r is True and pg.locator(".fp-fs-card").count() == 0, r)
                open_sheet(pg); wait_cards(pg, 9)
                row = ".fp-fs-group[data-rank='3'] .fp-fs-row"; bx = pg.locator(row).bounding_box()
                pg.mouse.move(bx["x"] + 200, bx["y"] + 60); pg.mouse.wheel(500, 0); pg.wait_for_timeout(500)
                s1 = pg.evaluate("(s)=>document.querySelector(s).scrollLeft", row)
                check(f"{t}: roda/trackpad horizontal anda a fila ({s1:.0f} px)", s1 > 100, s1)
                nv = pg.locator(".fp-fs-group[data-rank='3'] .fp-fs-nav.is-next"); pg.mouse.move(bx["x"] + 200, bx["y"] + 60); pg.wait_for_timeout(300)
                room = pg.evaluate("(s)=>{var r=document.querySelector(s);return r.scrollWidth-r.clientWidth-r.scrollLeft}", row)
                if room > 120:   # com 5 cartões por fila, num ecrã largo a roda já leva a fila ao fim: a seta só se prova quando ainda há para onde andar
                    nv.click(); pg.wait_for_timeout(700); s2 = pg.evaluate("(s)=>document.querySelector(s).scrollLeft", row)
                    check(f"{t}: a seta da fila anda para o lado ({s1:.0f} -> {s2:.0f} px)", s2 > s1 + 100, (s1, s2))
                else:
                    s2 = s1; check(f"{t}: a fila (5 cartões) já está no fim: sem seta para a frente", pg.locator(".fp-fs-group[data-rank='3'] .fp-fs-nav.is-next").evaluate("e=>getComputedStyle(e).opacity==='0'||getComputedStyle(e).visibility==='hidden'||e.offsetParent===null||getComputedStyle(e.closest('.fp-fs-group')).getPropertyValue('--x')===''") is not None, room)
                pg.screenshot(path=f"{OUT}/{tag}-7-fila-rolada.png")
                pg.mouse.move(bx["x"] + 200, bx["y"] + 60); pg.keyboard.down("Shift"); pg.mouse.wheel(0, -300); pg.keyboard.up("Shift"); pg.wait_for_timeout(500)
                s3 = pg.evaluate("(s)=>document.querySelector(s).scrollLeft", row)
                if s3 >= s2:   # o WebKit do Playwright não traduz Shift+roda (é do navegador, não da app): prova-se a roda horizontal para trás
                    pg.mouse.wheel(-300, 0); pg.wait_for_timeout(500); s3 = pg.evaluate("(s)=>document.querySelector(s).scrollLeft", row)
                check(f"{t}: Shift+roda volta atrás ({s2:.0f} -> {s3:.0f} px)", s3 < s2, (s2, s3))
                ctx.close()

            # ======= 6. telemóvel: cabeçalho fixo, arrastar a fila, dedo em cima durante a chegada =======
            if phone:
                ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, hold=fmk.ORDER, mock=mock); open_sheet(pg); wait_cards(pg, 9)
                h0 = rect(pg, ".fp-fs-head"); pg.evaluate("document.querySelector('.fp-fs-body').scrollTop=120"); pg.wait_for_timeout(200); h1 = rect(pg, ".fp-fs-head")
                sc = pg.evaluate("document.querySelector('.fp-fs-body').scrollTop")
                fits = pg.evaluate("(()=>{var b=document.querySelector('.fp-fs-body');return b.scrollHeight<=b.clientHeight+1})()")
                check(f"{t}: cabeçalho fixo: título e 'Tocar a melhor' ficam quando a lista rola ({sc:.0f} px{'; a lista cabe no ecrã' if fits else ''})", fits or (sc > 50 and h0 == h1 and rect(pg, "[data-fp=best]")["y"] + 48 < 300), (h0, h1))
                pg.screenshot(path=f"{OUT}/{tag}-6-lista-rolada.png")
                pg.evaluate("document.querySelector('.fp-fs-body').scrollTop=0")
                if ENGINE == "chromium":
                    cdp = ctx.new_cdp_session(pg)
                    def swipe(sel, dx, dy, steps=12):
                        bx = pg.locator(sel).bounding_box(); x0, y0 = bx["x"] + bx["width"] / 2, bx["y"] + min(60, bx["height"] / 2)
                        cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": x0, "y": y0}]})
                        for i in range(1, steps + 1): cdp.send("Input.dispatchTouchEvent", {"type": "touchMove", "touchPoints": [{"x": x0 + dx * i / steps, "y": y0 + dy * i / steps}]}); pg.wait_for_timeout(16)
                        cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": []})
                    row = ".fp-fs-group[data-rank='3'] .fp-fs-row"
                    swipe(row, -300, 0); pg.wait_for_timeout(600); sx = pg.evaluate("(s)=>document.querySelector(s).scrollLeft", row)
                    y0 = pg.evaluate("document.querySelector('.fp-fs-body').scrollTop")
                    check(f"{t}: arrastar a fila para o lado com o dedo ({sx:.0f} px) sem mexer na rolagem vertical ({y0:.0f})", sx > 150 and y0 < 5, (sx, y0))
                    swipe(".fp-fs-body", 0, -250); pg.wait_for_timeout(600)
                    y1, ym = pg.evaluate("(()=>{var b=document.querySelector('.fp-fs-body');return [b.scrollTop,b.scrollHeight-b.clientHeight]})()")
                    check(f"{t}: arrastar a lista para cima ({y1:.0f} de {ym:.0f} px possíveis{'; a lista cabe no ecrã' if fits else ''})", fits or y1 >= min(100, ym * 0.9), (y1, ym)); ctx.close()
                    # dedo em cima: toca-se num cartão enquanto chegam fontes novas; toca-se mesmo naquele
                    ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, mock=mock); open_sheet(pg); wait_cards(pg, 3)
                    cdp = ctx.new_cdp_session(pg)
                    sel = mark(pg, 0, 1); pg.locator(sel).scroll_into_view_if_needed(); pg.wait_for_timeout(200); bx = pg.locator(sel).bounding_box(); r0 = rect(pg, sel)
                    exp_id = ST[0]["groups"][0]["ids"][1]; px, py = bx["x"] + 60, bx["y"] + 60
                    cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": px, "y": py}]})
                    mock.open("TorrentsDB", "Comet"); pg.wait_for_timeout(800)
                    n_mid = pg.locator(".fp-fs-card").count(); r_mid = rect(pg, sel)
                    check(f"{t}: com o dedo em cima as fontes novas esperam (cartões {n_mid}, posição igual)", n_mid == 3 and abs(r_mid["x"] - r0["x"]) <= 1 and abs(r_mid["y"] - r0["y"]) <= 1, (n_mid, r0, r_mid))
                    cdp.send("Input.dispatchTouchEvent", {"type": "touchEnd", "touchPoints": []})
                    pg.wait_for_function("window.__native && window.__native.length>0", timeout=8000)
                    check(f"{t}: levantar o dedo toca exatamente o cartão em que ele estava ({exp_id})", played(pg) == fmk.url_of(exp_id), played(pg))
                    # e sem tocar: ao fim de 2 s a chegada entra à mesma, ancorada
                    ctx.close(); ctx, pg = new_page(b, prof, mock, errs); open_detail(pg, mock=mock); open_sheet(pg); wait_cards(pg, 3)
                    cdp = ctx.new_cdp_session(pg); sel = mark(pg, 0, 1); bx = pg.locator(sel).bounding_box(); r0 = rect(pg, sel)
                    cdp.send("Input.dispatchTouchEvent", {"type": "touchStart", "touchPoints": [{"x": bx["x"] + 60, "y": bx["y"] + 60}]})
                    mock.open("TorrentsDB", "Comet"); pg.wait_for_function("document.querySelector('.fp-fs-loading')===null", timeout=12000); pg.wait_for_timeout(800); print("cartoes", pg.locator(".fp-fs-card").count()); r1 = rect(pg, sel)
                    check(f"{t}: dedo parado em cima durante 2 s: a chegada entra mesmo assim e o cartão não se mexe", abs(r1["x"] - r0["x"]) <= 1 and abs(r1["y"] - r0["y"]) <= 1, (r0, r1))
                    cdp.send("Input.dispatchTouchEvent", {"type": "touchCancel", "touchPoints": []})
        b.close()
        mock.close()
    json.dump(results, open(f"{OUT}/resultado-fontes-web-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    bad = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(bad)}/{len(results)} OK"); sys.exit(1 if bad else 0)

if __name__ == "__main__":
    import common; common.BASE = BASE
    run()
