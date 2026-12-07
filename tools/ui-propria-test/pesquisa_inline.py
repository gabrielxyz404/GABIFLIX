"""Mac, cabeçalho do Início: «Pesquisar» nunca sublinhado; ao clicar o texto some e o cabeçalho passa a ser o campo (mesmo FP.searchInput e motor de v-search.js), sem saltos;
ao escrever aparecem os resultados da pesquisa normal com o texto e o foco mantidos; Esc (ou campo vazio a perder o foco) volta a «Pesquisar». Telemóvel e navegador comum não mudam.
Uso: ENGINE=chromium|webkit OUT=/tmp/out SHOTS=/tmp/shots BASE=http://localhost:8099 python3 pesquisa_inline.py   (só dados inventados)"""
import json, os, sys
import ficha_mac as fm
from ficha_mac import ctx_for, check, results
from playwright.sync_api import sync_playwright
import common
ENGINE, OUT, BASE = fm.ENGINE, fm.OUT, fm.BASE
SHOTS = os.environ.get("SHOTS", OUT); os.makedirs(SHOTS, exist_ok=True)
CLS = """(function(){window.__cls=0;window.__sh=[];try{new PerformanceObserver(function(l){l.getEntries().forEach(function(e){if(!e.hadRecentInput){window.__cls+=e.value;window.__sh.push([Math.round(e.startTime),+e.value.toFixed(4),(e.sources||[]).slice(0,2).map(function(x){var n=x.node;return (n&&(n.className||n.nodeName))+' '+Math.round(x.previousRect.x)+','+Math.round(x.previousRect.y)+'->'+Math.round(x.currentRect.x)+','+Math.round(x.currentRect.y)})])}})}).observe({type:'layout-shift',buffered:true})}catch(e){}})()"""
RECT = "(function(s){var e=document.querySelector(s);if(!e)return null;var r=e.getBoundingClientRect();return [Math.round(r.left*10)/10,Math.round(r.top*10)/10,Math.round(r.width*10)/10,Math.round(r.height*10)/10]})"
STATE = """()=>({hash:location.hash,inline:document.documentElement.getAttribute('data-fp-inline'),focus:document.activeElement&&document.activeElement.className,val:document.querySelector('.fp-search-input').value,
 title:(function(){var t=document.querySelector('.fp-logo-title');var c=getComputedStyle(t);return {txt:t.textContent,vis:c.visibility,disp:c.display,deco:c.textDecorationLine}})(),sel:document.querySelector('.fp-search-input').selectionStart})"""

def run():
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch()
        for prof in ("mac1280", "mac"):
            tag = f"{ENGINE} {'1280' if prof == 'mac1280' else '1440'}"
            ctx, st = ctx_for(b, prof); ctx.add_init_script(CLS); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
            pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-nv-svc", timeout=30000); pg.wait_for_timeout(1500)
            t0 = pg.evaluate(RECT + "('.fp-logo-title')")
            s0 = pg.evaluate(STATE)
            check(f"{tag}: o cabeçalho do Início diz «Pesquisar» e o campo não se vê", s0["title"]["txt"] == "Pesquisar" and s0["title"]["vis"] == "visible" and not s0["inline"] and pg.evaluate("getComputedStyle(document.querySelector('.fp-search-bar')).display") == "none", s0)
            pg.evaluate("window.__cls=0;window.__sh=[]")   # o CLS conta só a partir daqui (a Início já assentou): passar o rato, clicar, escrever, resultados, Esc
            pg.hover(".fp-logo.is-search"); pg.wait_for_timeout(250)
            check(f"{tag}: «Pesquisar» não fica sublinhado ao passar o rato", pg.evaluate(STATE)["title"]["deco"] == "none", pg.evaluate(STATE)["title"])
            pg.screenshot(path=f"{SHOTS}/inline-{ENGINE}-{prof}-1-repouso.png", clip={"x": 0, "y": 0, "width": 700, "height": 100})
            pg.mouse.down(); pg.wait_for_timeout(120)
            check(f"{tag}: nem durante o clique", pg.evaluate(STATE)["title"]["deco"] == "none")
            pg.mouse.up(); pg.wait_for_timeout(350)
            s1 = pg.evaluate(STATE); i1 = pg.evaluate(RECT + "('.fp-search-input')")
            check(f"{tag}: ao clicar o texto desaparece e o campo (vazio, com foco) ocupa o sítio dele, sem sair do Início", s1["title"]["vis"] == "hidden" and s1["inline"] == "1" and "fp-search-input" in s1["focus"] and s1["val"] == "" and s1["hash"] == "#/", s1)
            check(f"{tag}: o texto escrito começa onde começava «Pesquisar» (esquerda {t0[0]} px, topo e altura iguais)", abs(i1[0] - t0[0]) <= 1.5 and abs(i1[1] + i1[3] / 2 - (t0[1] + t0[3] / 2)) <= 1.5, (t0, i1))
            check(f"{tag}: o título invisível continua a ocupar o mesmo sítio (sem salto de layout)", pg.evaluate(RECT + "('.fp-logo-title')") == t0, pg.evaluate(RECT + "('.fp-logo-title')"))
            pg.screenshot(path=f"{SHOTS}/inline-{ENGINE}-{prof}-2-campo.png", clip={"x": 0, "y": 0, "width": 700, "height": 100})
            pg.keyboard.type("gigantes", delay=60)
            pg.wait_for_selector(".fp-s-item", timeout=15000); pg.wait_for_timeout(900)
            s2 = pg.evaluate(STATE); i2 = pg.evaluate(RECT + "('.fp-search-input')"); n = pg.evaluate("document.querySelectorAll('.fp-s-item').length")
            check(f"{tag}: ao escrever «gigantes» aparecem os resultados da pesquisa normal ({n}), com o texto e o foco no campo", s2["hash"] == "#/search?search=gigantes" and s2["val"] == "gigantes" and "fp-search-input" in s2["focus"] and n > 0 and s2["inline"] == "1", s2)
            check(f"{tag}: o campo não se mexeu ao passar para os resultados", i2 == i1, (i1, i2))
            check(f"{tag}: nos resultados «Pesquisar» continua invisível e sem sublinhado", s2["title"]["vis"] == "hidden" and s2["title"]["deco"] == "none", s2["title"])
            pg.screenshot(path=f"{SHOTS}/inline-{ENGINE}-{prof}-3-resultados.png")
            # editar a meio: o cursor fica onde estava (a pesquisa refaz-se por baixo, o campo não é reescrito)
            pg.keyboard.press("Home"); pg.keyboard.type("X", delay=40); pg.wait_for_timeout(700)
            s3 = pg.evaluate(STATE)
            check(f"{tag}: escrever no princípio mantém o cursor depois do que se escreveu", s3["val"] == "Xgigantes" and s3["sel"] == 1 and s3["hash"] == "#/search?search=Xgigantes" and "fp-search-input" in s3["focus"], s3)
            pg.keyboard.press("Backspace"); pg.wait_for_timeout(700)
            hist = pg.evaluate("history.length")
            pg.keyboard.press("Escape"); pg.wait_for_timeout(500)
            s4 = pg.evaluate(STATE)
            check(f"{tag}: Esc volta a mostrar «Pesquisar» e ao Início, com o campo vazio", s4["title"]["vis"] == "visible" and not s4["inline"] and s4["val"] == "" and s4["hash"] == "#/" and pg.evaluate("getComputedStyle(document.querySelector('.fp-search-bar')).display") == "none", s4)
            check(f"{tag}: o título voltou ao mesmo sítio", pg.evaluate(RECT + "('.fp-logo-title')") == t0)
            # campo vazio a perder o foco
            pg.click(".fp-logo.is-search"); pg.wait_for_timeout(250); pg.mouse.click(760, 40); pg.wait_for_timeout(400)
            s5 = pg.evaluate(STATE)
            check(f"{tag}: campo vazio a perder o foco volta a «Pesquisar»", s5["title"]["vis"] == "visible" and not s5["inline"], s5)
            # o Voltar da app (que dispara Esc) sai do campo e fica no Início
            pg.click(".fp-logo.is-search"); pg.keyboard.type("gig", delay=50); pg.wait_for_selector(".fp-s-item", timeout=15000)
            r = pg.evaluate("window.gfBack()"); pg.wait_for_timeout(500); s6 = pg.evaluate(STATE)
            check(f"{tag}: o Voltar da app (gfBack) sai do campo e fica no Início", r is True and not s6["inline"] and s6["hash"] == "#/" and s6["title"]["vis"] == "visible", (r, s6))
            # teclado: Enter no «Pesquisar» abre o campo
            pg.focus(".fp-logo.is-search"); pg.keyboard.press("Enter"); pg.wait_for_timeout(250)
            check(f"{tag}: Enter em «Pesquisar» (teclado) abre o campo", pg.evaluate(STATE)["inline"] == "1" and "fp-search-input" in pg.evaluate(STATE)["focus"])
            pg.keyboard.press("Escape"); pg.wait_for_timeout(300)
            cls = pg.evaluate("window.__cls")
            sh = pg.evaluate("window.__sh"); cab = [x for x in sh if any(k in str(x[2]) for k in ("fp-search", "fp-logo", "fp-top"))]
            check(f"{tag}: CLS 0 no cabeçalho em todo o percurso (clique, escrever, resultados, Esc, Voltar)", not cab, cab)
            # a troca de página (resultados <-> Início) pode mexer 14 px no contentor por causa da barra de rolagem do Chromium em Linux (macOS usa barras sobrepostas): fica registado
            check(f"{tag}: CLS total do percurso ({round(cls, 4)}) só da troca de página, nunca do campo", cls < 0.02 and all("DIV" in str(x[2]) or "fp-nv" in str(x[2]) for x in sh), sh)
            check(f"{tag}: sem erros na consola", not errs, errs[:3])
            ctx.close()
        # telemóvel e navegador comum: nada muda
        for prof, nome in (("phone", "telemóvel 412"), ("browser", "navegador 1280")):
            ctx, st = ctx_for(b, prof); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
            pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-nv-svc, .fp-card", timeout=30000); pg.wait_for_timeout(1200)
            info = pg.evaluate("[!!document.querySelector('.fp-logo.is-search'), document.documentElement.getAttribute('data-fp-inline'), getComputedStyle(document.querySelector('.fp-search-bar')).display]")
            check(f"{ENGINE} {nome}: sem «Pesquisar» no cabeçalho nem campo no Início (nada muda)", info[0] is False and info[1] is None and info[2] == "none" and not errs, (info, errs[:2]))
            ctx.close()
        b.close()
    json.dump(results, open(f"{OUT}/resultado-pesquisa-inline-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    falhas = [r for r in results if not r["ok"]]; print(f"\n{len(results) - len(falhas)}/{len(results)} OK"); sys.exit(1 if falhas else 0)

if __name__ == "__main__": run()
