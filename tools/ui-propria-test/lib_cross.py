"""Provas cruzadas de Pesquisar e Mais Tarde: a app atual e a UI nova com os mesmos dados simulados.
Ordem e tipos da lista, ações do menu de cada item (o que é gravado na conta e o que a outra app mostra a seguir), adicionar/remover do Mais Tarde,
fontes e ordem da pesquisa, histórico partilhado, abrir um resultado na ficha nova.
Uso: [ENGINE=chromium|webkit] [PROFS=browser,mac,phone] python3 lib_cross.py   (sai com 1 se alguma prova falhar)"""
import os, sys, json, re
from playwright.sync_api import sync_playwright
from common import *
import estados, mocks

PROFS = os.environ.get("PROFS", "browser,mac,phone").split(","); ENGINE = os.environ.get("ENGINE", "chromium")
fails = []; oks = 0
def ok(c, name, info=""):
    global oks
    if c: oks += 1; print("OK   ", name, info)
    else: fails.append(name); print("FALHA", name, info)

def mk(id_, name, typ, lw, times=0, off=0, removed=False, temp=False, dur=10140000):
    it = mocks.lib_item(id_, name, typ, 1, off=off, dur=dur)
    it["state"]["lastWatched"] = lw; it["state"]["timesWatched"] = times; it["removed"] = removed; it["temp"] = temp; it["_mtime"] = lw; it["_ctime"] = "2026-10-01T00:00:00.000Z"
    return it
# sem empates (a ordem dos empates na app atual depende do stremio-core): cada item tem data e contagem diferentes
LIBX = [mk("tt1", "banana", "movie", "2026-11-01T00:00:00.000Z", times=2), mk("tt2", "Árvore", "series", "2026-11-05T00:00:00.000Z", times=0, off=500000),
        mk("tt3", "cereja", "movie", "2026-11-03T00:00:00.000Z", times=4), mk("tt4", "Zebra", "series", "2026-11-08T00:00:00.000Z", times=5, off=900000),
        mk("tt5", "Oculto", "movie", "2026-11-09T00:00:00.000Z", removed=True), mk("tt6", "Temp", "movie", "2026-11-10T00:00:00.000Z", removed=True, temp=True, off=1000),
        mk("tt7", "Canal X", "channel", "2026-11-02T00:00:00.000Z", times=1), mk("tt8", "Aaa", "movie", "2026-11-04T00:00:00.000Z", times=3),
        mk("tt9", "Outro", "other", "2026-11-06T00:00:00.000Z", times=6), mk("tt10", "Anime Y", "anime", "2026-11-07T00:00:00.000Z", times=7)]
OLD_T = "Array.from(document.querySelectorAll('[class*=library-content] [class*=title-label]')).map(e=>e.textContent)"
NEW_T = "Array.from(document.querySelectorAll('.fp-lib-title')).map(e=>e.textContent)"

def old_page(ctx, st, hash_):
    pg = ctx.new_page(); estados.old_open(pg, st, hash_); return pg
def new_page(ctx, hash_):
    pg = ctx.new_page(); pg.goto(BASE + "/ui/index.html" + hash_); return pg
def settle(pg, ms=2500): pg.wait_for_timeout(ms)
def strip(c):
    c = json.loads(json.dumps(c)); c.pop("_mtime", None)
    if c.get("state"): c["state"].pop("lastWatched", None)
    c.pop("_ctime", None); c.pop("behaviorHints", None); c.pop("poster", None)
    return c
def near_now(v): return bool(v) and abs(__import__("datetime").datetime.now(__import__("datetime").timezone.utc).timestamp() - __import__("datetime").datetime.fromisoformat(v.replace("Z", "+00:00")).timestamp()) < 120

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in PROFS:
        native = prof != "browser"; print("===", ENGINE, prof)
        # ---------- 1. ordem, tipos e filtros da lista ----------
        ctx, st = new_ctx(b, prof, native=native); st.lib = [json.loads(json.dumps(i)) for i in LIBX]; ctx.add_init_script(estados.AUTH)
        old = old_page(ctx, st, "#/library"); old.wait_for_selector("[class*=library-content] [class*=chip-]", timeout=30000); settle(old, 2000)
        new = new_page(ctx, "#/library"); new.wait_for_selector(".fp-lib-bar", timeout=15000); settle(new, 1500)
        for h in ("#/library", "#/library?sort=name", "#/library?sort=namereverse", "#/library?sort=timeswatched", "#/library?sort=watched", "#/library?sort=notwatched",
                  "#/library/movie", "#/library/series?sort=name", "#/library/channel", "#/library/other", "#/library/anime?sort=timeswatched"):
            old.evaluate(f"location.hash='{h}'"); new.evaluate(f"location.hash='{h}'"); settle(old, 1300)
            a, c = old.evaluate(OLD_T), new.evaluate(NEW_T)
            ok(a == c and len(a) > 0, f"{prof} lista {h}: mesma ordem e mesmos títulos", f"atual={a} nova={c}" if a != c else f"({len(a)})")
        # opções do seletor de tipo
        old.evaluate("location.hash='#/library'"); new.evaluate("location.hash='#/library'"); settle(old, 1200)
        old.click("[class*=library-content] [class*=multiselect-menu] >> [class*=button-]"); new.click(".fp-lib-select-btn"); settle(old, 500)
        ao = old.evaluate("Array.from(document.querySelectorAll('[class*=multiselect-menu] [class*=option-]')).map(e=>e.textContent.trim())")
        no = new.evaluate("Array.from(document.querySelectorAll('.fp-lib-opt')).map(e=>e.textContent.trim())")
        ok(ao == no, f"{prof} tipos do seletor iguais", f"atual={ao} nova={no}")
        # Esc fecha o seletor; escolher um tipo muda o endereço como na app atual
        new.keyboard.press("Escape"); settle(new, 300); ok(new.evaluate("document.querySelector('.fp-lib-dd').hidden"), f"{prof} Esc fecha o seletor de tipo")
        new.click(".fp-lib-select-btn"); new.click(".fp-lib-opt >> nth=2"); settle(new, 600)
        old.click("[class*=library-content] [class*=multiselect-menu] [class*=option-] >> nth=2"); settle(old, 600)
        ok(new.evaluate("location.hash") == old.evaluate("location.hash"), f"{prof} escolher tipo: mesmo endereço", f"{old.evaluate('location.hash')} / {new.evaluate('location.hash')}")
        # chip de ordem
        new.click(".fp-lib-chip >> nth=1"); old.click("[class*=library-content] [class*=chip-] >> nth=1"); settle(old, 600)
        ok(new.evaluate("location.hash") == old.evaluate("location.hash"), f"{prof} escolher ordem: mesmo endereço", f"{old.evaluate('location.hash')} / {new.evaluate('location.hash')}")
        ctx.close()

        # ---------- 2. ações do menu de cada item: o que é gravado e o que a outra app mostra ----------
        def libst(): return [json.loads(json.dumps(i)) for i in mocks.library()]
        ACTIONS = [("Remover", 0, "remove"), ("Marcar como visto", 0, "watched"), ("Fechar", 0, "dismiss")]
        for label, idx, key in ACTIONS:
            puts = {}
            for who in ("old", "new"):
                ctx, st = new_ctx(b, prof, native=native); st.lib = libst(); ctx.add_init_script(estados.AUTH)
                if who == "old":
                    pg = old_page(ctx, st, "#/library"); pg.wait_for_selector("[class*=library-content] [class*=meta-item-container]", timeout=30000); settle(pg, 2000)
                    n0 = len(st.puts); pg.hover("[class*=library-content] [class*=meta-item-container] >> nth=%d" % idx); pg.click("[class*=library-content] [class*=menu-label-container] >> nth=%d" % idx); settle(pg, 400); pg.click(f"[class*=option-container] >> text={label}")
                else:
                    pg = new_page(ctx, "#/library"); pg.wait_for_selector(".fp-lib-item", timeout=15000); settle(pg, 2000)
                    n0 = len(st.puts); pg.hover(".fp-lib-item >> nth=%d" % idx); pg.click(".fp-lib-menu-btn >> nth=%d" % idx); settle(pg, 400); pg.click(f".fp-lib-ctx-opt >> text={label}")
                settle(pg, 2000)
                ch = st.puts[n0:]; puts[who] = ch
                ctx.close()
            po, pn = puts["old"], puts["new"]
            ok(len(po) == 1 and len(pn) == 1, f"{prof} {label}: uma gravação em cada app", f"atual={len(po)} nova={len(pn)}")
            if po and pn:
                ok(strip(po[0]) == strip(pn[0]), f"{prof} {label}: o mesmo item gravado", f"atual={strip(po[0])} nova={strip(pn[0])}" if strip(po[0]) != strip(pn[0]) else "")
                if key in ("watched",): ok(near_now(po[0]["state"]["lastWatched"]) and near_now(pn[0]["state"]["lastWatched"]), f"{prof} {label}: lastWatched passa a agora")
                else: ok(__import__("datetime").datetime.fromisoformat(po[0]["state"]["lastWatched"].replace("Z", "+00:00")) == __import__("datetime").datetime.fromisoformat(pn[0]["state"]["lastWatched"].replace("Z", "+00:00")), f"{prof} {label}: lastWatched não muda (mesmo instante)")
                ok(near_now(po[0]["_mtime"]) and near_now(pn[0]["_mtime"]), f"{prof} {label}: _mtime passa a agora")
            # a outra app mostra o resultado (a conta é a mesma)
            for first, second in (("new", "old"), ("old", "new")):
                ctx, st = new_ctx(b, prof, native=native); st.lib = libst(); ctx.add_init_script(estados.AUTH)
                st.lib = [json.loads(json.dumps(i)) for i in (pn if first == "new" else po)] + [i for i in st.lib if not (pn if first == "new" else po) or i["_id"] != (pn if first == "new" else po)[0]["_id"]]
                if second == "old": pg = old_page(ctx, st, "#/library"); pg.wait_for_selector("[class*=library-content] [class*=chip-]", timeout=30000); settle(pg, 2000); t = pg.evaluate(OLD_T)
                else: pg = new_page(ctx, "#/library"); pg.wait_for_selector(".fp-lib-bar", timeout=15000); settle(pg, 2000); t = pg.evaluate(NEW_T)
                if key == "remove": ok("Interstellar" not in t and "Série de Teste" in t, f"{prof} Remover feito na {first}: a {second} já não mostra o item", f"{t}")
                else: ok("Interstellar" in t, f"{prof} {label} feito na {first}: a {second} continua a mostrar o item", f"{t}")
                ctx.close()
        # Marcar como não visto (depois de visto) e opções do menu conforme o estado
        for who in ("old", "new"):
            ctx, st = new_ctx(b, prof, native=native); st.lib = libst(); st.lib[0]["state"]["timesWatched"] = 1; st.lib[0]["state"]["timeOffset"] = 0; ctx.add_init_script(estados.AUTH)
            if who == "old":
                pg = old_page(ctx, st, "#/library"); pg.wait_for_selector("[class*=library-content] [class*=meta-item-container]", timeout=30000); settle(pg, 2000)
                pg.hover("[class*=library-content] [class*=meta-item-container] >> nth=0"); pg.click("[class*=library-content] [class*=menu-label-container] >> nth=0"); settle(pg, 400)
                opts_old = pg.evaluate("Array.from(document.querySelectorAll('[class*=option-container]')).map(e=>e.textContent.trim())"); n0 = len(st.puts); pg.click("[class*=option-container] >> text=Marcar como não visto"); settle(pg, 1500); pu_old = st.puts[n0:]
            else:
                pg = new_page(ctx, "#/library"); pg.wait_for_selector(".fp-lib-item", timeout=15000); settle(pg, 2000)
                pg.hover(".fp-lib-item >> nth=0"); pg.click(".fp-lib-menu-btn >> nth=0"); settle(pg, 400)
                opts_new = pg.evaluate("Array.from(document.querySelectorAll('.fp-lib-ctx-opt')).map(e=>e.textContent.trim())"); n0 = len(st.puts); pg.click(".fp-lib-ctx-opt >> text=Marcar como não visto"); settle(pg, 1500); pu_new = st.puts[n0:]
            ctx.close()
        ok(opts_old == opts_new, f"{prof} opções do menu de um item visto iguais", f"atual={opts_old} nova={opts_new}")
        ok(len(pu_old) == 1 and len(pu_new) == 1 and strip(pu_old[0]) == strip(pu_new[0]), f"{prof} Marcar como não visto: a mesma gravação", f"atual={[strip(x) for x in pu_old]} nova={[strip(x) for x in pu_new]}")
        # opções do menu de um item sem progresso (sem "Fechar")
        for who in ("old", "new"):
            ctx, st = new_ctx(b, prof, native=native); st.lib = libst(); st.lib[0]["state"]["timeOffset"] = 0; ctx.add_init_script(estados.AUTH)
            if who == "old":
                pg = old_page(ctx, st, "#/library"); pg.wait_for_selector("[class*=library-content] [class*=meta-item-container]", timeout=30000); settle(pg, 2000)
                pg.hover("[class*=library-content] [class*=meta-item-container] >> nth=0"); pg.click("[class*=library-content] [class*=menu-label-container] >> nth=0"); settle(pg, 400)
                oo = pg.evaluate("Array.from(document.querySelectorAll('[class*=option-container]')).map(e=>e.textContent.trim())")
            else:
                pg = new_page(ctx, "#/library"); pg.wait_for_selector(".fp-lib-item", timeout=15000); settle(pg, 2000)
                pg.hover(".fp-lib-item >> nth=0"); pg.click(".fp-lib-menu-btn >> nth=0"); settle(pg, 400)
                on = pg.evaluate("Array.from(document.querySelectorAll('.fp-lib-ctx-opt')).map(e=>e.textContent.trim())")
            ctx.close()
        ok(oo == on, f"{prof} opções do menu de um item sem progresso iguais", f"atual={oo} nova={on}")
        # Detalhes abre a ficha nova; clicar no cartão também; Esc e clique fora fecham o menu
        ctx, st = new_ctx(b, prof, native=native); st.lib = libst(); ctx.add_init_script(estados.AUTH)
        pg = new_page(ctx, "#/library"); pg.wait_for_selector(".fp-lib-item", timeout=15000); settle(pg, 1500)
        pg.hover(".fp-lib-item >> nth=0"); pg.click(".fp-lib-menu-btn >> nth=0"); settle(pg, 300)
        pg.keyboard.press("Escape"); settle(pg, 300); ok(pg.evaluate("document.querySelector('.fp-lib-ctx').hidden"), f"{prof} Esc fecha o menu do item")
        pg.hover(".fp-lib-item >> nth=0"); pg.click(".fp-lib-menu-btn >> nth=0"); settle(pg, 300); pg.mouse.click(900 if prof != "phone" else 300, 700 if prof != "phone" else 650); settle(pg, 300)
        ok(pg.evaluate("document.querySelector('.fp-lib-ctx').hidden"), f"{prof} clique fora fecha o menu do item")
        pg.hover(".fp-lib-item >> nth=0"); pg.click(".fp-lib-menu-btn >> nth=0"); settle(pg, 300); pg.click(".fp-lib-ctx-opt >> text=Detalhes"); pg.wait_for_selector(".fp-d-play", timeout=15000)
        ok(re.match(r"#/detail/movie/tt0816692", pg.evaluate("location.hash")) is not None, f"{prof} Detalhes abre a ficha nova", pg.evaluate("location.hash"))
        pg.go_back(); pg.wait_for_selector(".fp-lib-item", timeout=15000); settle(pg, 800)
        pg.click(".fp-lib-link >> nth=1"); pg.wait_for_selector(".fp-d-ep, .fp-d-play", timeout=15000); ok("#/detail/series/tt0944947" in pg.evaluate("location.hash"), f"{prof} abrir um cartão leva à ficha nova", pg.evaluate("location.hash"))
        ctx.close()

        # ---------- 3. adicionar e remover do Mais Tarde (ficha) e o que a outra app mostra ----------
        for who in ("old", "new"):
            ctx, st = new_ctx(b, prof, native=native); st.lib = []; ctx.add_init_script(estados.AUTH)
            if who == "old":
                pg = old_page(ctx, st, "#/detail/movie/tt0816692"); pg.wait_for_selector(".gf-d-play", timeout=30000); settle(pg, 2000); pg.click(".gf-d-actions button >> nth=0")
            else:
                pg = new_page(ctx, "#/detail/movie/tt0816692"); pg.wait_for_selector(".fp-d-play", timeout=15000); settle(pg, 2000); pg.click("[data-fp=later]")
            settle(pg, 2000); added = list(st.puts)
            other = (new_page(ctx, "#/library") if who == "old" else old_page(ctx, st, "#/library"))
            if who == "old": other.wait_for_selector(".fp-lib-bar", timeout=15000)
            else: other.wait_for_selector("[class*=library-content] [class*=chip-]", timeout=30000)
            settle(other, 2000); t = other.evaluate(NEW_T if who == "old" else OLD_T)
            ok(len(added) == 1 and not added[0]["removed"] and "Interstellar" in t, f"{prof} Mais Tarde na ficha ({who}): grava e a outra app mostra", f"puts={len(added)} lista={t}")
            # e tirar do Mais Tarde na página Mais Tarde da outra app: volta a sumir
            other.hover(".fp-lib-item >> nth=0") if who == "old" else other.hover("[class*=library-content] [class*=meta-item-container] >> nth=0")
            other.click(".fp-lib-menu-btn >> nth=0") if who == "old" else other.click("[class*=library-content] [class*=menu-label-container] >> nth=0"); settle(other, 300)
            other.click(".fp-lib-ctx-opt >> text=Remover") if who == "old" else other.click("[class*=option-container] >> text=Remover"); settle(other, 1500)
            back = (new_page(ctx, "#/detail/movie/tt0816692") if who == "old" else old_page(ctx, st, "#/detail/movie/tt0816692"))
            back.wait_for_selector(".fp-d-play" if who == "old" else ".gf-d-play", timeout=30000); settle(back, 2500)
            lab = back.evaluate("Array.from(document.querySelectorAll('.fp-d-actions button, .gf-d-actions button')).map(b=>b.textContent.trim())[0]")
            ok(lab.lower() == "mais tarde", f"{prof} Remover na lista ({'nova' if who == 'old' else 'atual'}): a ficha ({who}) volta a mostrar Mais Tarde", str(lab))
            ctx.close()

        # ---------- 4. Pesquisar: fontes, ordem, histórico ----------
        QS = ["inter", "matrix", "zzzz", "Homem Aranha"]
        for q in QS:
            ctx, st = new_ctx(b, prof, native=native); ctx.add_init_script(estados.AUTH); reqs = {"old": [], "new": []}
            old = ctx.new_page(); old.on("request", lambda r: reqs["old"].append(r.url) if ("/catalog/" in r.url or "search-index" in r.url) else None)
            estados.old_open(old, st, "#/search?search=" + q.replace(" ", "+")); old.wait_for_selector("input[class*=search-input]", timeout=30000); settle(old, 4500)
            new = ctx.new_page(); new.on("request", lambda r: reqs["new"].append(r.url) if ("/catalog/" in r.url or "search-index" in r.url) else None)
            new.goto(BASE + "/ui/index.html#/search?search=" + q.replace(" ", "+")); new.wait_for_selector(".fp-search-input", timeout=15000); settle(new, 4500)
            a = old.evaluate("Array.from(document.querySelectorAll('.gf-s-item')).map(e=>e.querySelector('.gf-s-name').textContent+'|'+(e.getAttribute('href').split('/').pop()||''))")
            c = new.evaluate("Array.from(document.querySelectorAll('.fp-s-item')).map(e=>e.querySelector('.fp-s-name').textContent+'|'+(e.getAttribute('href').split('/').pop()||''))")
            ok(a == c, f"{prof} pesquisa '{q}': mesmos resultados e mesma ordem", f"({len(a)}) atual={a[:6]} nova={c[:6]}" if a != c else f"({len(a)})")
            norm = lambda L: sorted(re.sub(r"^https?://[^/]+", "", u).split("?")[0] for u in L if "/catalog/" in u)
            ok(norm(reqs["old"]) == norm(reqs["new"]), f"{prof} pesquisa '{q}': os mesmos pedidos aos addons", f"atual={norm(reqs['old'])} nova={norm(reqs['new'])}")
            ok(old.evaluate("document.querySelector('input[class*=search-input]').value") == new.evaluate("document.querySelector('.fp-search-input').value"), f"{prof} pesquisa '{q}': o campo mostra a consulta")
            ctx.close()
        # fontes: o catálogo que devolve erro deixa os outros e o índice local funcionar; sem catálogos de pesquisa
        # histórico: nova -> atual e atual -> nova (mesmo localStorage search_history)
        ctx, st = new_ctx(b, prof, native=native); ctx.add_init_script(estados.AUTH)
        new = ctx.new_page(); new.goto(BASE + "/ui/index.html#/search"); new.wait_for_selector(".fp-search-input", timeout=15000); settle(new, 800)
        for t in ("matrix", "Homem Aranha", "  espaços  "):
            new.fill(".fp-search-input", t); new.keyboard.press("Enter"); settle(new, 800)
        hist_new = new.evaluate("JSON.parse(localStorage.getItem('search_history')||'{}')")
        old = ctx.new_page(); estados.old_open(old, st, "#/search"); old.wait_for_selector("input[class*=search-input]", timeout=30000); settle(old, 2500)
        ok(set((hist_new.get("items") or {}).keys()) == {"matrix", "Homem Aranha", "  espaços  "}, f"{prof} histórico escrito pela nova: mesmas chaves", str(list((hist_new.get("items") or {}).keys())))
        ok(old.evaluate("Array.from(document.querySelectorAll('.gf-s-recent-item')).map(e=>e.textContent)") == new.evaluate("(function(){var h=JSON.parse(localStorage.getItem('search_history')||'{}').items||{};return Object.keys(h).sort(function(a,b){return Date.parse(h[b])-Date.parse(h[a])})})()"), f"{prof} histórico: a app atual mostra o que a nova gravou (ordem: o mais recente primeiro)")
        old.evaluate("location.hash='#/search?search=batman'"); settle(old, 2500)
        new.evaluate("location.hash='#/search'"); new.reload(); new.wait_for_selector(".fp-s-recent-item", timeout=15000); settle(new, 800)
        rn = new.evaluate("Array.from(document.querySelectorAll('.fp-s-recent-item')).map(e=>e.textContent)")
        ok(rn and rn[0] == "batman", f"{prof} histórico: a nova mostra a pesquisa feita na app atual (a mais recente primeiro)", str(rn))
        new.click(".fp-s-clear"); settle(new, 600)
        ok(new.evaluate("JSON.parse(localStorage.getItem('search_history')).items") == {} , f"{prof} Limpar na nova: histórico vazio como na app atual")
        old.evaluate("location.hash='#/search'"); old.reload(); old.wait_for_selector("input[class*=search-input]", timeout=30000); settle(old, 2500)
        ok(old.evaluate("document.querySelectorAll('.gf-s-recent-item').length") == 0, f"{prof} Limpar na nova: a app atual não mostra nada")
        ctx.close()
        # filtros, abrir um resultado, Enter vazio, Voltar
        ctx, st = new_ctx(b, prof, native=native); ctx.add_init_script(estados.AUTH)
        new = ctx.new_page(); new.goto(BASE + "/ui/index.html#/search?search=inter"); new.wait_for_selector(".fp-s-item", timeout=15000); settle(new, 3000)
        n_all = new.evaluate("document.querySelectorAll('.fp-s-item').length"); new.click(".fp-s-chip >> nth=0"); settle(new, 600)
        ok(new.evaluate("[...document.querySelectorAll('.fp-s-item')].length") < n_all and new.evaluate("document.querySelector('.fp-s-chip').classList.contains('is-active')"), f"{prof} filtro Filmes: só filmes e chip ativo")
        new.click(".fp-s-chip >> nth=0"); settle(new, 600); ok(new.evaluate("document.querySelectorAll('.fp-s-item').length") == n_all, f"{prof} tocar de novo no filtro volta a mostrar tudo")
        new.fill(".fp-search-input", ""); new.keyboard.press("Enter"); settle(new, 800); ok(new.evaluate("location.hash") == "#/search?search=", f"{prof} Enter com o campo vazio: #/search?search=", new.evaluate("location.hash"))
        new.fill(".fp-search-input", "inter"); new.keyboard.press("Enter"); new.wait_for_selector(".fp-s-item", timeout=15000); settle(new, 1500)
        first = new.evaluate("document.querySelector('.fp-s-item').getAttribute('href')")
        new.click(".fp-s-item >> nth=0"); new.wait_for_selector(".fp-d-play, .fp-d-ep", timeout=15000)
        ok(new.evaluate("location.hash") == first and "/detail/" in first, f"{prof} abrir um resultado leva à ficha nova", first)
        new.go_back(); new.wait_for_selector(".fp-s-item", timeout=15000); settle(new, 800)
        ok(new.evaluate("document.querySelector('.fp-search-input').value") == "inter" and new.evaluate("document.querySelectorAll('.fp-s-item').length") > 0, f"{prof} Voltar da ficha regressa aos resultados e ao campo")
        ctx.close()
    b.close()
print(f"\n{oks} OK, {len(fails)} FALHAS", fails)
sys.exit(1 if fails else 0)
