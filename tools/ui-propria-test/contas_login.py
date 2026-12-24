"""Ecrã Entrar / Criar conta (conta própria FramePlay, sem Stremio): telemóvel 412 e Mac 1280. Servidor de contas simulado (mocks.py), sem contas reais.
Confere: só e-mail, palavra-passe, «Entrar» e «Criar conta»; nenhuma menção ao Stremio; sessão antiga (fp.auth) ignorada; criar exige confirmação igual e 8+ caracteres;
e-mail não autorizado mostra erro claro; e-mail autorizado entra. Uso: ENGINE=chromium|webkit SHOTS=dir BASE=http://localhost:8099 python3 contas_login.py"""
import os, sys
from playwright.sync_api import sync_playwright
import mocks
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", "/tmp/out/contas"); BASE = os.environ.get("BASE", "http://localhost:8099")
os.makedirs(SHOTS, exist_ok=True)
fails = []
def ok(c, m):
    print(("OK   " if c else "FALHA ") + m); 
    if not c: fails.append(m)
def novo(b, w, h, mobile):
    ctx = b.new_context(viewport={"width": w, "height": h}, locale="pt-PT", service_workers="block", is_mobile=mobile, has_touch=mobile, device_scale_factor=2 if mobile else 1)
    st = mocks.State(); mocks.install(ctx, st)
    ctx.add_init_script("localStorage.setItem('fp.auth', JSON.stringify({key:'chave-antiga-stremio',email:'x@x.pt'}))")   # sessão antiga: tem de ser ignorada
    return ctx, st
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for tag, w, h, mob in (("tel412", 412, 900, True), ("mac1280", 1280, 800, False)):
        ctx, st = novo(b, w, h, mob); pg = ctx.new_page()
        pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_timeout(1500)
        if "#/login" not in pg.evaluate("location.hash"): pg.goto(BASE + "/ui/index.html#/login"); pg.wait_for_timeout(800)
        pg.wait_for_selector("[data-fp=login-email]", timeout=20000); pg.wait_for_timeout(800)
        ok(pg.evaluate("localStorage.getItem('fp.auth')") is None, f"{tag}: a sessão antiga do Stremio foi apagada")
        ok(not pg.evaluate("/stremio/i.test(document.querySelector('main').innerText)"), f"{tag}: nenhuma menção ao Stremio no ecrã")
        ok(pg.is_hidden("[data-fp=login-conf]"), f"{tag}: sem campo de confirmação ao entrar")
        pg.screenshot(path=f"{SHOTS}/{tag}-entrar.png")
        pg.click("[data-fp=login-toggle]"); pg.wait_for_timeout(300)
        ok(pg.is_visible("[data-fp=login-conf]") and pg.inner_text("[data-fp=login-submit]").strip() == "Criar conta", f"{tag}: «Criar conta» mostra confirmar palavra-passe")
        pg.fill("[data-fp=login-email]", "autorizado@exemplo.test"); pg.fill("[data-fp=login-pass]", "palavra-passe-1"); pg.fill("[data-fp=login-conf]", "outra-coisa-xx")
        pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(300)
        ok(getattr(st, "registers", 0) == 0 and pg.is_visible("#lg-conf-err"), f"{tag}: confirmação diferente não envia")
        pg.screenshot(path=f"{SHOTS}/{tag}-criar-erro.png")
        pg.fill("[data-fp=login-conf]", "palavra-passe-1"); pg.fill("[data-fp=login-email]", "intruso@exemplo.test")
        pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(800)
        ok(pg.is_visible("#lg-invite-err") and "autorizado" in pg.inner_text("#lg-invite-err"), f"{tag}: e-mail não autorizado mostra erro claro (junto ao campo do código)")
        pg.screenshot(path=f"{SHOTS}/{tag}-criar.png")
        pg.fill("[data-fp=login-email]", "autorizado@exemplo.test"); pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(1500)
        ok(pg.evaluate("!!localStorage.getItem('fp.auth2')") and "#/login" not in pg.evaluate("location.hash"), f"{tag}: e-mail autorizado cria a conta e entra")
        ctx.close()
    b.close()
print("FALHAS:", len(fails)); sys.exit(1 if fails else 0)
