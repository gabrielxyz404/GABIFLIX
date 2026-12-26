"""Telemóvel «ecrã todo»: a app Android desenha por trás da barra de estado e põe o inset real (px CSS) em --gf-inset-top, de onde vem --safe-area-inset-top
(base.css). Aqui simula-se 32 px (e 48 px de recorte) e confere-se, em cada rota com topo (Início, serviço, Pesquisa, Mais tarde, Definições, Addons, ficha, login,
fontes, trailer): (1) a variável chega ao CSS; (2) nada do topo (botões, texto, imagens, campos) fica na faixa da barra de estado; (3) o fundo chega ao cimo do ecrã
(o primeiro pixel não é o preto da faixa antiga); (4) sem rolagem lateral. Sem inset (navegador, Mac) a variável fica 0 e nada muda: o Mac nem recebe a variável.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 ecra_todo.py. Só dados inventados."""
import io, os, sys
from PIL import Image
from playwright.sync_api import sync_playwright
import ficha_mac as fm
from ficha_mac import check, ctx_for, MOVIE, ENGINE, OUT, BASE, results, meta_edit, add_trailer
import common
from trailer_tel import prep as trailer_prep
os.makedirs(OUT, exist_ok=True)
INJ = "(function(){function a(){var d=document.documentElement;if(!d)return false;d.style.setProperty('--gf-inset-top','%dpx');d.style.setProperty('--gf-inset-bottom','24px');return true}if(!a()){var o=new MutationObserver(function(){if(a())o.disconnect()});o.observe(document,{childList:true})}})();"
HEADS = ".fp-top, .fp-ini-top, .fp-vd-top, .fp-tr-head, .fp-fs-head, .lg .lg-brand"
PROBE = """(inset) => {
  var p = document.createElement('div'); p.style.cssText = 'position:absolute;visibility:hidden;height:var(--safe-area-inset-top,0px)'; document.body.appendChild(p);
  var h = p.getBoundingClientRect().height; p.remove();
  var bad = [];
  [].forEach.call(document.querySelectorAll(%r), function (hd) {
    var hr = hd.getBoundingClientRect(); if (!hr.width || !hr.height || hd.closest('[hidden]')) return;
    [].forEach.call(hd.querySelectorAll('button, a, input, img, svg, h1, h2, span'), function (e) {
      var s = getComputedStyle(e); if (s.visibility === 'hidden' || s.display === 'none' || +s.opacity === 0 || e.closest('[hidden]')) return;
      var r = e.getBoundingClientRect(); if (r.width < 2 || r.height < 2) return;
      if (r.top < inset - 0.6 && r.bottom > 0 && r.top > -200) bad.push((e.className && e.className.baseVal === undefined ? e.className : e.tagName) + '@' + Math.round(r.top));
    });
  });
  var q = document.createElement('div'); q.style.cssText = 'position:absolute;visibility:hidden;height:var(--safe-area-inset-bottom,0px)'; document.body.appendChild(q);
  var hb = q.getBoundingClientRect().height; q.remove();
  var nav = document.querySelector('.fp-bnav'), nb = null;
  if (nav && !nav.hidden && nav.getBoundingClientRect().height) nb = innerHeight - nav.getBoundingClientRect().bottom;
  return { h: h, hb: hb, nb: nb, bad: bad.slice(0, 5), sx: document.documentElement.scrollWidth - innerWidth };
}""" % HEADS
def pixel_ok(pg):
    im = Image.open(io.BytesIO(pg.screenshot(clip={"x": 0, "y": 0, "width": 390, "height": 6}))).convert("RGB")
    px = [im.getpixel((x, 2)) for x in (20, 195, 370)]
    return all(sum(p) > 6 for p in px), px
ROUTES = [("inicio", "#/", ".fp-ini-top", None), ("servico", "#/servico/netflix", ".fp-vd-top", None), ("pesquisa", "#/search", ".fp-s", None),
          ("maistarde", "#/library", ".fp-top", None), ("definicoes", "#/settings", ".fp-top", None), ("addons", "#/addons", ".fp-top", None),
          ("ficha", f"#/detail/movie/{MOVIE}", ".fp-dp-play", None), ("login", "#/login", "[data-fp=login-email]", "nologin"),
          ("fontes", f"#/detail/movie/{MOVIE}", ".fp-dp-play", "fontes"), ("trailer", f"#/detail/movie/{MOVIE}", "[data-fp=trailer]", "trailer")]
def run(b):
    for inset in (32, 48):
        for name, h, sel, mode in ROUTES:
            prep = trailer_prep("abc123XYZ") if mode == "trailer" else meta_edit(add_trailer)
            ctx, st = ctx_for(b, "phone", prep)
            if mode == "nologin": ctx.add_init_script("try{localStorage.removeItem('fp.auth2')}catch(e){}")
            ctx.add_init_script(INJ % inset); pg = ctx.new_page(); pg.set_viewport_size({"width": 390, "height": 844}); errs = []; common.collect_errors(pg, errs)
            pg.goto(f"{BASE}/ui/index.html{h}"); pg.wait_for_selector(sel, timeout=25000); pg.wait_for_timeout(900)
            if mode == "fontes": pg.click(".fp-dp-play"); pg.wait_for_selector(".fp-fs-card", timeout=20000); pg.wait_for_timeout(500)
            if mode == "trailer": pg.click("[data-fp=trailer]"); pg.wait_for_selector("[data-fp=trailer-view]", timeout=8000); pg.wait_for_timeout(500)
            m = pg.evaluate(PROBE, inset); t = f"{name} (inset {inset})"
            check(f"{t}: --safe-area-inset-top = {inset}px", abs(m["h"] - inset) < 0.5, m["h"])
            check(f"{t}: nada do topo na faixa da barra de estado", not m["bad"], m["bad"])
            ok, px = pixel_ok(pg) if mode != "trailer" else (True, "sobreposição toda preta por desenho")
            if name == "inicio": ok, px = pg.evaluate("(()=>{const h=document.querySelector('.fp-ini-hero').getBoundingClientRect();return [Math.round(h.top)===0&&h.height>=innerHeight-1,[h.top,h.height]]})()")   # a Início é preta por escolha do dono: mede-se o destaque
            if name == "fontes": ok, px = pg.evaluate("(()=>{const h=document.querySelector('.fp-fs-panel').getBoundingClientRect();return [h.top===0&&h.height>=innerHeight-1,[h.top,h.height]]})()")   # também é preta
            check(f"{t}: o fundo chega ao cimo (1.ª linha não é preto da faixa)", ok, px)
            check(f"{t}: --safe-area-inset-bottom = 24px", abs(m["hb"] - 24) < 0.5, m["hb"])
            if m["nb"] is not None: check(f"{t}: a pílula flutua acima da faixa de gestos (>= 24 + 12 px do fundo)", m["nb"] >= 35.5, m["nb"])
            check(f"{t}: sem rolagem lateral", m["sx"] <= 0, m["sx"])
            if inset == 32: pg.screenshot(path=f"{OUT}/{name}.png")
            check(f"{t}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # sem inset (navegador/Mac/app sem a variável): a variável vale 0 e o topo fica onde estava
    ctx, st = ctx_for(b, "phone", None); pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector(".fp-top", timeout=25000)
    m = pg.evaluate(PROBE, 0); check("sem --gf-inset-top: --safe-area-inset-top = 0", m["h"] == 0, m["h"]); check("sem --gf-inset-bottom: --safe-area-inset-bottom = 0", m["hb"] == 0, m["hb"]); ctx.close()
    ctx, st = ctx_for(b, "mac", None); ctx.add_init_script(INJ % 32); pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector(".fp-top", timeout=25000)
    check("Mac: o topo não se mexe (fp-top a 0, altura de sempre)", pg.evaluate("(()=>{var r=document.querySelector('.fp-top').getBoundingClientRect();return r.top===0&&r.height<=90})()") , pg.evaluate("document.querySelector('.fp-top').getBoundingClientRect().height")); ctx.close()
if __name__ == "__main__":
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch(); run(b); b.close()
    print("\nresultado:", sum(r["ok"] for r in results), "de", len(results)); sys.exit(0 if all(r["ok"] for r in results) else 1)
