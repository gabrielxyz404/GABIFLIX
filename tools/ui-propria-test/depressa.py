"""Páginas dos serviços usadas depressa (telemóvel, tablet, Mac/PC): separadores trocados sem esperar, duplo toque numa capa, abrir e voltar seguidos, rolagem a fundo, destaque a deslizar sem parar.
Uso: ENGINE=chromium|webkit BASE=http://localhost:8099 python3 depressa.py"""
import os
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE, PROFILES
ENGINE = os.environ.get("ENGINE", "chromium"); res = []
def check(n, ok, info=""): res.append(bool(ok)); print("OK   " if ok else "FALHA", n, str(info)[:420], flush=True)
ENTRADA = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
PROFILES['tablet'] = dict(PROFILES['phone'], viewport={'width': 1280, 'height': 800})
VISIVEIS = "[].filter.call(document.querySelectorAll('.fp-poster'),function(p){var r=p.getBoundingClientRect();return r.width&&r.bottom>0&&r.top<innerHeight&&r.right>0&&r.left<innerWidth})"
def run(p, prof):
    b = getattr(p, ENGINE).launch(); ctx, st = new_ctx(b, prof); ctx.add_init_script(ENTRADA); pg = ctx.new_page(); errs = []; collect_errors(pg, errs); toque = prof != "mac"
    def abre(h): pg.goto("about:blank"); pg.goto(BASE + "/ui/index.html" + h); pg.wait_for_selector(".fp-poster.is-filled", timeout=30000); pg.wait_for_timeout(1500)
    J = pg.evaluate
    # 1) separadores trocados sem esperar
    abre("#/servico/disney")
    J("(async()=>{var n=[].map.call(document.querySelectorAll('.fp-ctab'),b=>b.getAttribute('data-tab'));for(var k=0;k<3;k++)for(var t of n){[].filter.call(document.querySelectorAll('.fp-ctab'),b=>b.getAttribute('data-tab')===t)[0].click();await new Promise(r=>setTimeout(r,25))}[].filter.call(document.querySelectorAll('.fp-ctab'),b=>b.getAttribute('data-tab')==='Pixar')[0].click()})()"); pg.wait_for_timeout(3000)
    r = J("({a:document.querySelector('.fp-ctab.is-active').getAttribute('data-tab'),c:document.querySelectorAll('.fp-ctab-body').length,g:document.querySelectorAll('.fp-poster-grid').length,ids:[].map.call(document.querySelectorAll('.fp-poster-grid .fp-poster[data-id]'),e=>e.getAttribute('data-id')).slice(0,30)})")
    pix = J("fetch('../data/disney-pixar.json').then(r=>r.json()).then(d=>d.metas.map(m=>m.id))"); check(prof + ": separadores depressa: fica o último, uma só grelha, só com títulos dele", r["a"] == "Pixar" and r["c"] == 1 and r["g"] == 1 and r["ids"] and all(i in pix for i in r["ids"]), r)
    J("(async()=>{for(var k=0;k<9;k++){var s=document.querySelectorAll('[data-fp=sub]');s[k%2?0:1].click();await new Promise(r=>setTimeout(r,20))}})()"); pg.wait_for_timeout(1800)
    r = J("({n:document.querySelector('[data-fp=sub].is-active').dataset.n,g:document.querySelectorAll('.fp-poster-grid').length,t:[...new Set([].map.call(document.querySelectorAll('.fp-poster-grid .fp-poster[data-type]'),e=>e.getAttribute('data-type')))]})"); check(prof + ": Filmes | Séries depressa", r["g"] == 1 and r["t"] == (["series"] if r["n"] == "Séries" else ["movie"]), r)
    # 2) duplo toque numa capa: uma só ficha, nada carregado por baixo do dedo, e um só Voltar
    for alvo in (0, 3):
        abre("#/servico/netflix"); antes = J("history.length"); q = pg.locator(".fp-row .fp-poster.is-filled").nth(alvo); q.scroll_into_view_if_needed(); pg.wait_for_timeout(500); bx = q.bounding_box(); x, y = bx["x"] + bx["width"] / 2, bx["y"] + bx["height"] / 2; idn = q.get_attribute("data-id"); sy = J("scrollY")
        for k in range(3 if alvo else 2):
            (pg.touchscreen.tap if toque else pg.mouse.click)(x, y); pg.wait_for_timeout(90)
        pg.wait_for_timeout(2500); h = J("location.hash"); extra = J("document.querySelectorAll('.fp-fs,.fp-trailer,[role=dialog]').length"); check(f"{prof}: toques seguidos na capa {alvo}: só a ficha dela", idn in h and extra == 0 and J("history.length") == antes + 1, [h, extra, J("history.length") - antes, len(st.puts)])
        pg.go_back(); pg.wait_for_timeout(1800); check(f"{prof}: um Voltar chega ao serviço, no mesmo sítio (capa {alvo})", J("location.hash") == "#/servico/netflix" and abs(J("scrollY") - sy) < 6, [J("location.hash"), J("scrollY"), sy])
    # 3) duas capas quase ao mesmo tempo
    abre("#/servico/netflix"); antes = J("history.length"); J("(()=>{var c=document.querySelectorAll('.fp-row .fp-poster.is-filled');c[0].click();c[1].click()})()"); pg.wait_for_timeout(2000); check(prof + ": duas capas ao mesmo tempo abrem uma ficha", J("history.length") == antes + 1, J("history.length") - antes)
    # 4) abrir e voltar seguidos, a meio de uma grelha comprida
    abre("#/servico/netflix"); J("[].filter.call(document.querySelectorAll('.fp-ctab'),b=>b.getAttribute('data-tab')==='Filmes')[0].click()"); pg.wait_for_timeout(1500)
    for _ in range(12): J("scrollBy(0,700)"); pg.wait_for_timeout(60)
    pg.wait_for_timeout(500); sy = J("scrollY")
    for ms in (30, 30, 200, 60, 400):
        J(f"{VISIVEIS}[4].click()"); pg.wait_for_timeout(ms); J("history.back()"); pg.wait_for_timeout(ms + 60)
    pg.wait_for_timeout(2000); r = [J("location.hash"), J("scrollY"), sy, J("(document.querySelector('.fp-ctab.is-active')||{getAttribute(){return ''}}).getAttribute('data-tab')")]; check(prof + ": abrir e voltar depressa volta sempre ao mesmo sítio", r[0] == "#/servico/netflix" and abs(r[1] - sy) < 30 and r[3] == "Filmes", r)
    # 5) rolar a fundo sem parar: chega ao fim, sem repetidos, e as capas aparecem
    n = 0; igual = 0; ant = -1
    while n < 260 and igual < 12:
        J("scrollBy(0, innerHeight*2.5)"); pg.wait_for_timeout(16); y = J("scrollY"); igual = igual + 1 if y == ant else 0; ant = y; n += 1
    pg.wait_for_timeout(1500); r = J("(()=>{var i=[].map.call(document.querySelectorAll('.fp-poster-grid .fp-poster[data-id]'),e=>e.getAttribute('data-id'));return [i.length,new Set(i).size,%s.filter(e=>!e.classList.contains('img-ready')&&!e.classList.contains('no-img')).length,document.querySelectorAll('.fp-grid-more').length]})()" % VISIVEIS)
    tot = J("fetch('../data/netflix-movie.json').then(r=>r.json()).then(d=>d.metas.length)"); check(prof + ": rolar a fundo: todos os títulos, sem repetidos nem capas vazias", r[0] >= tot and r[0] == r[1] and r[2] == 0 and r[3] == 0, [r, tot])
    # 6) a rolar depressa, trocar de separador e voltar
    J("[].filter.call(document.querySelectorAll('.fp-ctab'),b=>b.getAttribute('data-tab')==='Séries')[0].click()"); pg.wait_for_timeout(700); r = J("[scrollY, document.documentElement.scrollHeight-innerHeight, %s.length]" % VISIVEIS); check(prof + ": trocar de separador no fundo da página não deixa o ecrã vazio", r[2] > 0 and r[0] <= r[1] + 2, r)
    # 7) o destaque a deslizar sem parar
    if prof == "phone":
        abre("#/servico/netflix")
        J("""(async()=>{var h=document.querySelector('.fp-hero');function t(n,x){var o=new Event(n,{bubbles:true}),p={clientX:x,clientY:200};o.touches=n==='touchend'?[]:[p];o.changedTouches=[p];h.dispatchEvent(o)}
          for(var k=0;k<14;k++){var d=k%5===4?1:-1;t('touchstart',200);for(var s=1;s<5;s++){t('touchmove',200+d*s*35);await new Promise(r=>setTimeout(r,8))}t('touchend',200+d*150);await new Promise(r=>setTimeout(r,k%3*40))}})()"""); pg.wait_for_timeout(1500)
        r = J("({b:document.querySelectorAll('.fp-hero-bg').length,i:document.querySelectorAll('.fp-hero-inner').length,x:[].map.call(document.querySelectorAll('.fp-hero-bg,.fp-hero-inner'),e=>Math.round(e.getBoundingClientRect().left))})"); check("telemóvel: destaque deslizado sem parar: fica uma foto e um nome, no sítio", r["b"] == 1 and r["i"] == 1 and all(-40 < v < 60 for v in r["x"]), r)
    # 8) entrar e sair de serviços seguidos
    J("(async()=>{for(var s of ['netflix','disney','prime','hbo','netflix','cinemateca','disney','paramount']){location.hash='#/servico/'+s;await new Promise(r=>setTimeout(r,40))}})()"); pg.wait_for_timeout(3000); r = J("[document.querySelectorAll('.fp-svc').length,document.documentElement.getAttribute('data-fp-svc'),document.querySelectorAll('.fp-poster.is-filled').length,getComputedStyle(document.querySelector('.fp-hero')||document.body).display]"); check(prof + ": trocar de serviço depressa: fica o último, completo", r[0] == 1 and r[1] == "paramount" and r[2] > 8, r)
    es = [e for e in errs if "ERR_" not in str(e) and "Failed to load" not in str(e)]; check(prof + ": sem erros de JavaScript", not es, es[:3]); b.close()
with sync_playwright() as p:
    for a in (os.environ.get("PERFIS") or "phone tablet mac").split(): run(p, a)
bad = res.count(False); print("FALHAS:", bad); raise SystemExit(1 if bad else 0)
