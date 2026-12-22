"""Provas do «em uso» (Real-Debrid 1 de cada vez, TorBox 5) na janela de fontes, telemóvel (412) e Mac (1280), com servidor e addons de mentira:
 - sem nada em uso: janela como sempre; com o RD em uso: aviso, cartões RD marcados «Em uso», TorBox primeiro, «Tocar a melhor» toca TorBox, escolher RD pede confirmação
 - TorBox só conta com 5 reproduções; servidor em baixo: sem aviso e toca na mesma; «Continuar» numa fonte em uso abre a janela
 - o Mac regista o início e o fim (window.gfPlayerState); o telemóvel entrega a identidade à app com o vídeo
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 emuso_web.py"""
import json, sys
import ficha_mac as fm
from ficha_mac import check, results
import fontes_mock as fmk
from fontes_web import open_detail, open_sheet, played
from playwright.sync_api import sync_playwright

OUT, ENGINE = fm.OUT, fm.ENGINE
fm.PROFILES["phone412"] = dict(fm.PROFILES["phone"], viewport={"width": 412, "height": 892})
RD = {"provider": "rd", "profileId": "p2", "profileName": "Namorada", "device": "mac", "title": "x"}
TB = {"provider": "tb", "profileId": "p2", "profileName": "Namorada", "device": "phone", "title": "x"}
CARDS = """() => [...document.querySelectorAll('.fp-fs-group')].filter(g => g.querySelector('.fp-fs-card')).map(g => [...g.querySelectorAll('.fp-fs-card')].map(c => ({
  svc: /TorBox/.test(c.querySelector('.fp-fs-meta').textContent) ? 'TB' : /Real-Debrid/.test(c.querySelector('.fp-fs-meta').textContent) ? 'RD' : '', used: c.classList.contains('is-inuse'), state: c.querySelector('.fp-fs-state').textContent })))"""

def run():
    mock = fmk.Mock()
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else {}
        b = getattr(p, ENGINE).launch(**kw)
        for tag, prof in (("tel412", "phone412"), ("mac1280", "mac1280")):
            t = f"{ENGINE} {tag}"; errs = []
            def page(playing, down=False):
                def prep(c, s):
                    fmk.install_addons(s); s.playing = playing; s.play_down = down
                ctx, st = fm.ctx_for(b, prof, prep, lib=[])
                ctx.add_init_script("window.__tshift=0;(function(){var d=Date.now.bind(Date);Date.now=function(){return d()+window.__tshift}})()")
                pg = ctx.new_page(); pg.on("pageerror", lambda e: errs.append(str(e)[:200]))
                open_detail(pg, hold=("Torrentio", "TorrentsDB", "Comet"), mock=mock); open_sheet(pg)
                pg.wait_for_function("document.querySelector('.fp-fs-loading')===null", timeout=15000); pg.wait_for_timeout(1500)
                return ctx, pg, st

            ctx, pg, st = page([])
            g = pg.evaluate(CARDS)
            check(f"{t}: sem nada em uso não há aviso nem marcas", pg.locator(".fp-fs-inuse:visible").count() == 0 and not any(c["used"] for s in g for c in s), g)
            lists = [bd for n, bd in st.play_calls if n == "playingList"]
            check(f"{t}: pergunta com o deviceId deste aparelho", lists and len(lists[0].get("deviceId", "")) >= 8, lists[:1])
            pg.screenshot(path=f"{OUT}/{tag}-fontes-normal.png")
            ctx.close()

            ctx, pg, st = page([RD])
            g = pg.evaluate(CARDS)
            check(f"{t}: aviso no topo com quem está a ver", pg.locator(".fp-fs-inuse").inner_text() == "O Real-Debrid está em uso (Namorada · Mac). Escolhe uma fonte TorBox.", pg.locator(".fp-fs-inuse").inner_text())
            check(f"{t}: todos os RD marcados «Em uso», os TorBox não", all(c["used"] == (c["svc"] == "RD") for s in g for c in s) and any(c["used"] and c["state"] == "Em uso" for s in g for c in s), g)
            order = [[c["svc"] for c in s] for s in g]
            check(f"{t}: TorBox no topo de cada secção, RD no fim e ainda à vista", all(s == sorted(s, key=lambda x: {"TB": 0, "": 1, "RD": 2}[x]) for s in order) and all(s[0] == "TB" for s in order if "TB" in s) and any("RD" in s for s in order), order)
            pg.screenshot(path=f"{OUT}/{tag}-fontes-rd-em-uso.png")
            cor = pg.evaluate("[...new Set([...document.querySelectorAll('.fp-fs-card.is-inuse .fp-fs-state')].map(e=>getComputedStyle(e).color))]")
            check(f"{t}: «Em uso» a amarelo (não no verde do «Imediato»)", cor == ["rgb(255, 212, 90)"], cor)
            if tag == "tel412":   # no telemóvel os RD ficam fora do ecrã: arrasta as filas para a captura os mostrar
                pg.evaluate("document.querySelectorAll('.fp-fs-row').forEach(r=>{var c=r.querySelector('.is-inuse');if(c)r.scrollLeft+=c.getBoundingClientRect().left-76})"); pg.wait_for_timeout(500)
                pg.screenshot(path=f"{OUT}/{tag}-fontes-rd-em-uso-arrastado.png")
            rd = pg.locator(".fp-fs-card.is-inuse").first
            rd.click(); pg.wait_for_selector(".fp-fs-confirm")
            check(f"{t}: escolher RD pede confirmação e ainda não toca", "O Real-Debrid já está em uso noutro aparelho e pode não funcionar. Continuar?" in pg.inner_text(".fp-fs-confirm") and played(pg) is None, pg.inner_text(".fp-fs-confirm"))
            pg.screenshot(path=f"{OUT}/{tag}-confirmacao.png")
            pg.click(".fp-fs-confirm-no"); pg.wait_for_timeout(200)
            check(f"{t}: «Cancelar» fecha e não toca; a janela fica", pg.locator(".fp-fs-confirm").count() == 0 and played(pg) is None and pg.locator(".fp-fs-card").count() > 0)
            rd.click(); pg.keyboard.press("Escape"); pg.wait_for_timeout(300)
            check(f"{t}: Esc fecha só a confirmação", pg.locator(".fp-fs-confirm").count() == 0 and pg.locator(".fp-fs-card").count() > 0)
            pg.click("[data-fp=best]"); pg.wait_for_timeout(600)
            calls = pg.evaluate("window.__native||[]"); x = json.loads(calls[-1]["a"][5]) if calls else {}
            check(f"{t}: «Tocar a melhor» toca TorBox sem perguntar", "TB" in x.get("srcName", ""), x.get("srcName"))
            if tag == "mac1280":
                starts = [bd for n, bd in st.play_calls if n == "playingStart"]
                check(f"{t}: o Mac regista o início (tb, mac)", starts and starts[-1]["provider"] == "tb" and starts[-1]["device"] == "mac", starts)
                pg.evaluate("window.gfPlayerState(true,'[RD+] X 1080p','')"); pg.wait_for_timeout(400)
                starts = [bd for n, bd in st.play_calls if n == "playingStart"]
                check(f"{t}: troca de fonte no leitor volta a registar com o serviço novo", starts[-1]["provider"] == "rd", starts[-1])
                pg.evaluate("window.__tshift=56000; window.gfPlayerState(true,'[RD+] X 1080p','')"); pg.wait_for_timeout(400)
                check(f"{t}: batida passados 55 s", st.play_calls[-1][0] == "playingBeat", st.play_calls[-1][0])
                pg.evaluate("window.gfPlayerState(false,'','')"); pg.wait_for_timeout(400)
                check(f"{t}: fechar o leitor regista o fim", st.play_calls[-1][0] == "playingStop", st.play_calls[-1][0])
            else:
                em = x.get("emUso") or {}
                check(f"{t}: o telemóvel entrega a identidade à app (que regista o início e o fim)", em.get("device") == "phone" and em.get("authKey") and em.get("deviceId"), sorted(em))
            ctx.close()

            ctx, pg, st = page([RD])
            pg.locator(".fp-fs-card.is-inuse").first.click(); pg.click(".fp-fs-confirm-yes"); pg.wait_for_timeout(600)
            check(f"{t}: «Continuar» na confirmação toca mesmo a fonte RD", played(pg) is not None and "RD" in json.loads(pg.evaluate("window.__native")[-1]["a"][5])["srcName"], played(pg))
            ctx.close()

            ctx, pg, st = page([TB] * 4)
            check(f"{t}: 4 reproduções TorBox: sem aviso", pg.locator(".fp-fs-inuse:visible").count() == 0 and pg.locator(".fp-fs-card.is-inuse").count() == 0); ctx.close()
            ctx, pg, st = page([TB] * 5)
            g = pg.evaluate(CARDS)
            check(f"{t}: 5 reproduções TorBox: aviso, TorBox marcado, RD primeiro", "TorBox está em uso" in pg.locator(".fp-fs-inuse").inner_text() and all(c["used"] == (c["svc"] == "TB") for s in g for c in s) and all(s[0]["svc"] == "RD" for s in g if any(c["svc"] == "RD" for c in s)), g); ctx.close()
            ctx, pg, st = page([RD], down=True)
            check(f"{t}: servidor em baixo: sem aviso", pg.locator(".fp-fs-inuse:visible").count() == 0)
            pg.click("[data-fp=best]"); pg.wait_for_timeout(600)
            check(f"{t}: servidor em baixo: toca na mesma", played(pg) is not None, played(pg))
            # «Continuar» (sem janela) numa fonte RD: livre toca; em uso vai para a janela
            st.play_down = False
            js = """() => new Promise(ok => { window.__native = []; var st = {url: 'https://cdn.test/r.mkv', name: '[RD+] X 1080p', addon: {name: 'X'}}; FP.ls.setJSON('fp.src', {tt9: Object.assign({t: Date.now()}, st)});
                var fell = false; FP.store.resumeDirect({id: 'tt9', type: 'movie', name: 'F'}, 'tt9', () => { fell = true; }); setTimeout(() => ok([fell, (window.__native || []).length]), 2500); })"""
            r = pg.evaluate(js); check(f"{t}: «Continuar» com RD em uso não toca: abre a janela", r == [True, 0], r)
            st.playing = []
            pg.wait_for_timeout(4200)
            r = pg.evaluate(js); check(f"{t}: «Continuar» com RD livre toca logo", r == [False, 1], r)
            ctx.close()
            check(f"{t}: sem erros de JS", not errs, errs)
        b.close()
    mock.close()
    falhas = [r for r in results if not r["ok"]]
    print(f"{len(results) - len(falhas)}/{len(results)} OK")
    sys.exit(1 if falhas else 0)

if __name__ == "__main__": run()
