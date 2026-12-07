"""Rede REAL (Cinemeta e Wikipédia, sem simulação) para Gigantes de Aço / Real Steel (tt0433035): quanto demora a ficha do telemóvel a mostrar Semelhantes e as fotos do Elenco.
Antes (BASE_OLD = main) x depois (BASE). Só a conta (api.strem.io) é simulada; Cinemeta, Wikipédia e imagens vão à internet de verdade. Nenhum addon, nenhuma chave.
Cenários: "-pronta" = toca quando a imagem principal acaba de chegar; "-lida" = 2,5 s depois (o tempo de olhar para a ficha); sem sufixo = toca logo que o separador existe.
Cenários (contexto novo = armazenamento vazio = arranque a frio):
  frio-inicio   : a app abre no Início (o 1.º início já está em memória), liga-se a 4G lento (CDP: 1,6 Mbit/s, 150 ms) e abre a ficha
  frio-direto   : a app abre numa vista sem inícios carregados (Addons), liga-se a 4G lento e abre a ficha (nada à mão)
  aquecido      : segunda abertura da mesma ficha na mesma sessão (4G lento)
Medidas (ms): tab = até o separador "Semelhantes" existir; sim_toque = do toque no separador até 6 cartazes com imagem; sim_total = da abertura até aí;
  elenco_1 = do toque em "Elenco" até a 1.ª foto; elenco_hugh = até a foto de Hugh Jackman; fotos = quantas fotos no fim.
WebKit não tem CDP: corre sem limitação de rede (mesmas medidas). Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=... BASE_OLD=... ROUNDS=3 python3 ficha_tel_rede.py"""
import json, os, re, statistics, sys
import ficha_mac as fm
from ficha_mac import ctx_for, check, results
from playwright.sync_api import sync_playwright
OUT, BASE, OLD, ENGINE, ROUNDS = fm.OUT, fm.BASE, os.environ.get("BASE_OLD", ""), fm.ENGINE, int(os.environ.get("ROUNDS", "3"))
ID = "tt0433035"
SLOW4G = {"offline": False, "latency": 150, "downloadThroughput": int(1.6 * 1024 * 1024 / 8), "uploadThroughput": int(750 * 1024 / 8)}
REAL = re.compile(r"^https://(v3-cinemeta\.strem\.io|en\.wikipedia\.org|thumb\.wikimedia\.org|upload\.wikimedia\.org|images\.metahub\.space|images\.justwatch\.com|live\.metahub\.space)/.*")

RUN = """([hash,ready])=>new Promise(res=>{var t0=performance.now(),o={hero:-1,tab:-1,sim_texto:-1,sim_toque:-1,sim_total:-1};location.hash=hash;
 (function h(){if(document.querySelector('.fp-dp-img.is-ready')){o.hero=Math.round(performance.now()-t0);return}if(performance.now()-t0<40000)requestAnimationFrame(h)})();
 function go(){var tab=document.querySelector('[data-fp=tab-sim]');o.tab=Math.round(performance.now()-t0);var t1=performance.now();tab.click();
  (function f(){var cs=document.querySelectorAll('.fp-dp-panel[data-fp=panel-sim]:not([hidden]) .fp-dp-sc'),txt=cs.length>=6&&!document.querySelector('.fp-dp-sim .fp-dp-sk'),ok=txt&&[].slice.call(cs,0,6).every(function(c){var i=c.querySelector('img');return i&&i.complete&&i.naturalWidth>0});
   if(txt&&o.sim_texto<0)o.sim_texto=Math.round(performance.now()-t1);
   if(ok){o.sim_toque=Math.round(performance.now()-t1);o.sim_total=Math.round(performance.now()-t0);res(o)}else if(performance.now()-t1>30000)res(o);else requestAnimationFrame(f)})()}
 var armed=false;(function w(){var tab=document.querySelector('[data-fp=tab-sim]'),hero=document.querySelector('.fp-dp-img.is-ready');if(!tab||(ready>=0&&!hero)){if(performance.now()-t0>40000){res(o);return}requestAnimationFrame(w);return}if(ready>0){if(!armed){armed=true;setTimeout(go,ready)}return}go()})()})"""
CAST = """()=>new Promise(res=>{var o={elenco_1:-1,elenco_hugh:-1,fotos:0},tab=document.querySelector('[data-fp=tab-cast]');if(!tab){res(o);return}var t1=performance.now();tab.click();
 (function f(){var im=[].slice.call(document.querySelectorAll('.fp-dp-av img')).filter(function(i){return i.complete&&i.naturalWidth>0}),h=document.querySelector('.fp-dp-av[data-pk="hugh jackman"] img');
  o.fotos=im.length;if(im.length&&o.elenco_1<0)o.elenco_1=Math.round(performance.now()-t1);if(h&&h.complete&&h.naturalWidth>0&&o.elenco_hugh<0){o.elenco_hugh=Math.round(performance.now()-t1)}
  if(o.elenco_hugh>=0||performance.now()-t1>15000){res(o);return}requestAnimationFrame(f)})()})"""

SCENS = ("frio-inicio", "frio-inicio-pronta", "frio-inicio-lida", "frio-direto", "frio-direto-lida", "aquecido")
def mkctx(b, prep_throttle=None):
    ctx, st = ctx_for(b, "phone")
    ctx.route(REAL, lambda r: r.continue_())   # depois do install(): estas rotas ganham, o resto continua simulado
    return ctx, st

def throttle(ctx, pg):
    if ENGINE != "chromium": return
    cdp = ctx.new_cdp_session(pg); cdp.send("Network.enable"); cdp.send("Network.emulateNetworkConditions", SLOW4G)

def one(b, base, scen):
    ctx, st = mkctx(b); pg = ctx.new_page(); out = {}
    pg.goto(base + "/ui/index.html#/" + ("addons" if scen.startswith("frio-direto") else ""))
    pg.wait_for_timeout(2500 if not scen.startswith("frio-direto") else 1500)
    throttle(ctx, pg)
    out.update(pg.evaluate(RUN, [f"#/detail/movie/{ID}", 0 if scen.endswith("pronta") else (2500 if scen.endswith("lida") else -1)]))
    out.update(pg.evaluate(CAST))
    if scen == "aquecido":
        pg.wait_for_timeout(9000); pg.evaluate("location.hash='#/'"); pg.wait_for_timeout(1500)   # app "aquecida": a ficha já esteve aberta o tempo de tudo (incluindo cartazes) chegar
        out = {}; out.update(pg.evaluate(RUN, [f"#/detail/movie/{ID}", 0])); out.update(pg.evaluate(CAST))
    out["_pg"] = pg; out["_ctx"] = ctx
    return out

def main():
    res = {}
    with sync_playwright() as p:
        kw = {"executable_path": fm.EXE, "args": ["--no-sandbox"]} if fm.EXE else ({"args": ["--no-sandbox"]} if ENGINE == "chromium" else {})
        b = getattr(p, ENGINE).launch(**kw)
        for scen in SCENS:
            for r in range(ROUNDS):
                for label, base in (("antes", OLD), ("depois", BASE)):
                    if not base: continue
                    try:
                        o = one(b, base, scen); pg, ctx = o.pop("_pg"), o.pop("_ctx")
                        if os.environ.get("DIAG") and r == 0 and scen != "aquecido":
                            print("DIAG", label, scen, json.dumps(pg.evaluate("[performance.getEntriesByType('mark').filter(m=>/fp-sim/.test(m.name)).map(m=>[m.name,Math.round(m.startTime)]),performance.getEntriesByType('resource').filter(r=>/cinemeta|wiki|justwatch|metahub|data\\//.test(r.name)).map(r=>[r.name.replace(/https:\\/\\/|\\?.*/g,'').slice(0,70),Math.round(r.startTime),Math.round(r.responseEnd),r.transferSize,r.initiatorType])]")), flush=True)
                        if label == "depois" and scen == "frio-inicio" and r == 0:
                            pg.click("[data-fp=tab-sim]"); pg.wait_for_timeout(1200); pg.screenshot(path=f"{OUT}/{ENGINE}-rede-semelhantes.png", animations="disabled")
                            pg.click("[data-fp=tab-cast]"); pg.wait_for_timeout(1500); pg.evaluate("document.querySelector('.fp-dp-people').scrollIntoView({block:'center'})"); pg.wait_for_timeout(600)
                            pg.screenshot(path=f"{OUT}/{ENGINE}-rede-elenco.png", animations="disabled")
                            av = pg.evaluate("[...document.querySelectorAll('.fp-dp-av')].map(a=>({k:a.getAttribute('data-pk'),img:!!(a.querySelector('img')&&a.querySelector('img').naturalWidth>0)}))")
                            hugh = [a for a in av if a["k"] == "hugh jackman"]
                            check(f"{ENGINE} rede real: foto de Hugh Jackman (Wikipédia) no Elenco de Gigantes de Aço", bool(hugh) and hugh[0]["img"], av)
                        ctx.close(); res.setdefault((scen, label), []).append(o); print("ronda", r + 1, scen, label, o, flush=True)
                    except Exception as e: print("ronda", r + 1, scen, label, "ERRO", repr(e)[:200], flush=True)
        b.close()
    keys = ["hero", "tab", "sim_texto", "sim_toque", "sim_total", "elenco_1", "elenco_hugh", "fotos"]
    md = ["| cenário (%s) | medida | antes (main) | depois |" % ("4G lento" if ENGINE == "chromium" else "sem limitação"), "|---|---|---|---|"]
    med = lambda rs, k: (statistics.median([r[k] for r in rs]) if rs else "-")
    for scen in SCENS:
        for k in keys: md.append(f"| {scen} | {k} | {med(res.get((scen, 'antes')), k)} | {med(res.get((scen, 'depois')), k)} |")
    open(f"{OUT}/medidas-rede-real-{ENGINE}.md", "w").write("\n".join(md) + "\n"); json.dump({f"{k[0]}-{k[1]}": v for k, v in res.items()}, open(f"{OUT}/medidas-rede-real-{ENGINE}.json", "w"), indent=1)
    print("\n".join(md))
    d = res.get(("frio-inicio", "depois"), []) + res.get(("frio-direto", "depois"), [])
    for scen in SCENS[:5]:
        v = [r["sim_texto"] for r in res.get((scen, "depois"), [])]
        check(f"{ENGINE} rede real, {scen}: cartões de Semelhantes (nomes) visíveis < 1500 ms depois do toque (mediana {statistics.median(v) if v else '-'} ms)", bool(v) and statistics.median(v) < 1500 and all(x >= 0 for x in v), v)
        if scen.endswith("lida"):
            v = [r["sim_toque"] for r in res.get((scen, "depois"), [])]
            check(f"{ENGINE} rede real, {scen}: 6 cartazes com imagem < 1500 ms depois do toque (mediana {statistics.median(v) if v else '-'} ms)", bool(v) and statistics.median(v) < 1500 and all(x >= 0 for x in v), v)
    # regressão a frio: tocar em Semelhantes no instante em que a imagem principal fica pronta não pode ser pior que a main (tolerância 5 % + 150 ms de ruído)
    for scen in ("frio-inicio-pronta",):
        a = [r["sim_total"] for r in res.get((scen, "antes"), [])]; d = [r["sim_total"] for r in res.get((scen, "depois"), [])]
        if a and d:
            ma, md_ = statistics.median(a), statistics.median(d)
            check(f"{ENGINE} rede real, {scen}: da abertura a 6 cartazes com imagem, depois ({md_} ms) <= main ({ma} ms)", all(x >= 0 for x in d) and md_ <= ma * 1.05 + 150, {"antes": a, "depois": d})
    v = [r["sim_toque"] for r in res.get(("aquecido", "depois"), [])]
    check(f"{ENGINE} rede real, aquecido: Semelhantes visíveis < 300 ms (mediana {statistics.median(v) if v else '-'} ms)", bool(v) and statistics.median(v) < 300 and all(x >= 0 for x in v), v)
    json.dump(results, open(f"{OUT}/resultado-ficha-tel-rede-{ENGINE}.json", "w"), ensure_ascii=False, indent=1)
    sys.exit(1 if any(not r["ok"] for r in results) else 0)

if __name__ == "__main__":
    import common; common.BASE = BASE
    main()
