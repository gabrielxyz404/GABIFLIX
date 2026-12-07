"""Antes (main) x depois (ramo) da página de Addons, com a mesma conta de mentira: tempo até ao primeiro cartão, CLS, tarefas longas (CPU 4x),
cartões inteiros no primeiro ecrã, altura do cartão, menor botão, nós do DOM e erros na consola. Chromium.
Uso: OUT=/tmp/out BASE=<ramo> BASE_OLD=<main> [CHROME_EXE=...] python3 addons_painel_medir.py"""
import json, os, sys, time
from playwright.sync_api import sync_playwright
import addons_painel as A
from addons_painel import PROFILES, novo_ctx, common
OUT = os.environ.get("OUT", "/tmp/addons-painel-medir"); os.makedirs(OUT, exist_ok=True)
BASE_OLD = os.environ.get("BASE_OLD", "")
JS = """() => { var sel = window.__sel, cs = [].slice.call(document.querySelectorAll(sel)), h = innerHeight, inteiros = 0;
  cs.forEach(function (c) { var r = c.getBoundingClientRect(); if (r.top >= 0 && r.bottom <= h) inteiros++ });
  var bt = [].slice.call(document.querySelectorAll(window.__btn)).map(function (e) { var r = e.getBoundingClientRect(); return Math.min(r.width, r.height) }).filter(function (x) { return x > 0 });
  var r0 = cs[0] && cs[0].getBoundingClientRect(); return { cartoes: cs.length, inteiros: inteiros, altura: r0 ? Math.round(r0.height) : 0, menor_botao: bt.length ? Math.round(Math.min.apply(null, bt)) : 0, nos: document.getElementsByTagName('*').length, rolagem_lateral: document.documentElement.scrollWidth - innerWidth } }"""
def medir(b, base, novo, prof, rot, rounds=3):
    sel = ".fp-ap-ad" if novo else ".fp-ad-card"; btn = ".fp-ap-icb" if novo else ".fp-ad-uninst, .fp-ad-cfg, .fp-ad-share-btn"
    outs = []
    for i in range(rounds):
        ctx, st = novo_ctx(b, prof); pg = ctx.new_page(); errs = []; common.collect_errors(pg, errs)
        cdp = ctx.new_cdp_session(pg); cdp.send("Emulation.setCPUThrottlingRate", {"rate": 4})
        pg.add_init_script("window.__sel=%s;window.__btn=%s" % (json.dumps(sel), json.dumps(btn)))
        t0 = time.time(); pg.goto(base + "/ui/index.html#/addons"); pg.wait_for_selector(sel, timeout=20000); t1 = (time.time() - t0) * 1000
        pg.wait_for_timeout(1500); m = pg.evaluate(JS); m.update(primeiro_cartao_ms=round(t1), cls=round(pg.evaluate("window.__cls"), 5), tarefas_longas_ms=round(pg.evaluate("window.__lt")), erros=len(errs), fontes_cls=pg.evaluate('window.__sh') if pg.evaluate('window.__cls') else [])
        if i == 0: pg.screenshot(path=os.path.join(OUT, f"{'depois' if novo else 'antes'}-{rot}.png"))
        outs.append(m); ctx.close()
    med = {k: (sorted(o[k] for o in outs)[len(outs) // 2]) for k in outs[0] if k != 'fontes_cls'}
    med['fontes_cls'] = [x for o in outs for x in o['fontes_cls']]
    return med
def main():
    A.servidor(); res = {}
    with sync_playwright() as p:
        kw = {"args": ["--no-sandbox"]} if A.ENGINE == "chromium" else {}
        if A.EXE and A.ENGINE == "chromium": kw["executable_path"] = A.EXE
        b = getattr(p, A.ENGINE).launch(**kw)
        for prof, rot in (("phone3", "telemovel-412"), ("mac1280", "mac-1280"), ("mac", "mac-1440")):
            if BASE_OLD: res[rot + " antes"] = medir(b, BASE_OLD, False, prof, rot)
            res[rot + " depois"] = medir(b, A.BASE, True, prof, rot)
        b.close()
    for k, v in res.items(): print(k, json.dumps(v, ensure_ascii=False))
    json.dump(res, open(os.path.join(OUT, "medir.json"), "w"), ensure_ascii=False, indent=1)
if __name__ == "__main__": main()
