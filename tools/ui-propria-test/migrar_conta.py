"""Passar a conta do Stremio para o FramePlay (v-migrar.js, api.js): sessão antiga → ecrã «Passar a tua conta» → palavra-passe nova → addons e biblioteca copiados → entra;
erros (palavra-passe curta, diferentes, code 3 não autorizada, code 2, 429, sessão Stremio expirada), repetir é seguro (code 5), «Entrar com o Stremio» sem sessão guardada,
«Copiar de novo do Stremio» nas Definições, e nada escreve no Stremio. Só dados inventados. Capturas: SHOTS/migrar-*.png (telemóvel 412 e Mac 1440).
Uso: [ENGINE=chromium|webkit] [SHOTS=dir] [BASE=http://localhost:8099] python3 migrar_conta.py"""
import os, sys, json
from playwright.sync_api import sync_playwright
from common import *
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", "/tmp/out/migrar"); os.makedirs(SHOTS, exist_ok=True)
fails = []; oks = 0
def ok(c, name):
    global oks
    if c: oks += 1; print("OK   ", name)
    else: fails.append(name); print("FALHA", name)
OLD = "localStorage.setItem('fp.auth', JSON.stringify({key:'sx-key',email:'pais@example.com'}))"
def ls(pg, k): return pg.evaluate(f"localStorage.getItem({json.dumps(k)})")
def open_(b, prof, old=True, st=None):
    ctx, st = new_ctx(b, prof, native=False, st=st)
    if old: ctx.add_init_script(OLD)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(BASE + "/ui/index.html"); return ctx, pg, errs, st
def fill_mig(pg, a, b2):
    pg.fill("[data-fp=mig-pass]", a); pg.fill("[data-fp=mig-pass2]", b2); pg.click("[data-fp=mig-submit]")
def writes(st): return [n for n in st.sx_calls if n not in ("login", "getUser", "addonCollectionGet", "datastoreGet", "datastoreMeta")]

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof, tag in (("phone", "telemovel-412"), ("mac", "mac-1440")):
        print("===", ENGINE, tag)
        # ---- 1. sessão antiga → ecrã de migração ----
        ctx, pg, errs, st = open_(b, prof)
        pg.wait_for_selector("[data-fp=mig-email]", timeout=25000); pg.wait_for_function("document.querySelector('[data-fp=mig-email]').value !== ''", timeout=8000); pg.wait_for_timeout(700)
        ok(pg.evaluate("location.hash") == "#/migrar" and pg.inner_text(".lg-line").startswith("Passar a tua conta para o FramePlay"), f"{tag}: sessão Stremio sem sessão nova abre «Passar a tua conta para o FramePlay»")
        ok(pg.input_value("[data-fp=mig-email]") == "pais@example.com", f"{tag}: mostra o e-mail da conta Stremio (de getUser)")
        pg.screenshot(path=f"{SHOTS}/migrar-{tag}.png")
        # erros de validação
        fill_mig(pg, "curta", "curta"); pg.wait_for_timeout(150)
        ok("pelo menos 8" in pg.inner_text("[data-fp=mig-error]") and not st.registers, f"{tag}: palavra-passe curta → erro, nada enviado")
        fill_mig(pg, "palavra-nova-1", "palavra-nova-2"); pg.wait_for_timeout(150)
        ok("não são iguais" in pg.inner_text("[data-fp=mig-error]") and not st.registers, f"{tag}: palavras-passe diferentes → erro")
        pg.screenshot(path=f"{SHOTS}/migrar-erro-{tag}.png")
        # code 3
        st.allowed = ["outro@example.com"]; fill_mig(pg, "palavra-nova-1", "palavra-nova-1"); pg.wait_for_selector("[data-fp=mig-error]:not([hidden])", timeout=8000); pg.wait_for_timeout(150)
        ok(pg.inner_text("[data-fp=mig-error]") == "Esta conta não está autorizada no FramePlay." and ls(pg, "fp.auth2") is None and ls(pg, "fp.auth") is not None, f"{tag}: code 3 → «Esta conta não está autorizada no FramePlay», sessão antiga intacta")
        ok(pg.inner_text(".fp-intro-btn-label") == "Tentar outra vez", f"{tag}: em erro dá para repetir")
        # sucesso
        st.allowed = ["pais@example.com"]; pg.screenshot(path=f"{SHOTS}/migrar-nao-autorizada-{tag}.png")
        fill_mig(pg, "palavra-nova-1", "palavra-nova-1"); pg.wait_for_function("location.hash === '#/'", timeout=15000); pg.wait_for_timeout(1500)
        a2 = json.loads(ls(pg, "fp.auth2") or "{}")
        ok(a2.get("key") == "fake-auth-key" and a2.get("email") == "pais@example.com" and a2.get("base", "").endswith("/api/"), f"{tag}: sessão nova guardada em fp.auth2 com e-mail e base")
        ok(ls(pg, "fp.auth") is None and json.loads(ls(pg, "fp.authSx") or "{}").get("key") == "sx-key", f"{tag}: sessão Stremio passa a chave de reserva (fp.authSx)")
        ok(st.registers[-1:] == ["pais@example.com"] and st.accounts.get("pais@example.com") == "palavra-nova-1", f"{tag}: registou o MESMO e-mail com a palavra-passe nova")
        ok(len(st.addon_sets) == 1 and len(st.addon_sets[0]) == len(st.sx_addons), f"{tag}: addons copiados ({len(st.addon_sets[0]) if st.addon_sets else 0})")
        ok(len(st.lib) == len(st.sx_lib) and all(any(x["_id"] == i["_id"] and x["_mtime"] == i["_mtime"] for x in st.lib) for i in st.sx_lib), f"{tag}: biblioteca copiada com os mesmos _mtime ({len(st.lib)} itens)")
        ok("datastoreMeta" in st.new_calls, f"{tag}: conferiu a contagem com datastoreMeta")
        ok(writes(st) == [], f"{tag}: nada escreveu no Stremio (só leituras: {sorted(set(st.sx_calls))})")
        ok(pg.locator("#view").count() == 1 and pg.evaluate("location.hash") == "#/" and not errs, f"{tag}: entra na app, 0 erros na consola {errs[:2]}")
        # ---- Definições: Copiar de novo ----
        pg.evaluate("location.hash='#/settings'"); pg.wait_for_selector("[data-fp=set-recopy]", timeout=8000)
        ok(True, f"{tag}: Definições › Conta mostra «Copiar de novo do Stremio»")
        st.sx_lib = st.sx_lib + [dict(st.sx_lib[0], _id="tt9999999", name="Novo")]; n0 = len(st.addon_sets)
        pg.click("[data-fp=set-recopy]"); pg.wait_for_function("document.querySelector('[data-fp=set-recopy-st]').textContent.indexOf('Copiado') === 0", timeout=10000)
        ok(len(st.addon_sets) == n0 + 1 and any(x["_id"] == "tt9999999" for x in st.lib) and writes(st) == [], f"{tag}: «Copiar de novo» repete a cópia por cima, sem escrever no Stremio")
        pg.screenshot(path=f"{SHOTS}/migrar-definicoes-{tag}.png")
        ctx.close()

        # ---- 2. repetir é seguro: a conta nova já existe (code 5 → login) ----
        st2 = None
        import mocks; st2 = mocks.State(); st2.accounts["pais@example.com"] = "palavra-nova-1"
        ctx, pg, errs, st2 = open_(b, prof, st=st2); pg.wait_for_selector("[data-fp=mig-email]"); pg.wait_for_function("document.querySelector('[data-fp=mig-email]').value !== ''")
        fill_mig(pg, "palavra-nova-1", "palavra-nova-1"); pg.wait_for_function("location.hash === '#/'", timeout=15000)
        ok(ls(pg, "fp.auth2") is not None and len(st2.lib) == len(st2.sx_lib), f"{tag}: conta já existente (code 5) → entra com essa palavra-passe e copia")
        ctx.close()
        stw = mocks.State(); stw.accounts["pais@example.com"] = "outra-palavra"
        ctx, pg, errs, stw = open_(b, prof, st=stw); pg.wait_for_function("document.querySelector('[data-fp=mig-email]')&&document.querySelector('[data-fp=mig-email]').value!==''")
        fill_mig(pg, "palavra-nova-1", "palavra-nova-1"); pg.wait_for_selector("[data-fp=mig-error]:not([hidden])", timeout=8000); pg.wait_for_timeout(150)
        ok(pg.inner_text("[data-fp=mig-error]") == "E-mail ou palavra-passe errados." and ls(pg, "fp.auth2") is None, f"{tag}: code 2 → «E-mail ou palavra-passe errados»")
        ctx.close()
        # sessão do Stremio expirada
        stx = mocks.State(); stx.sx_expired = True
        ctx, pg, errs, stx = open_(b, prof, st=stx); pg.wait_for_selector("[data-fp=mig-error]:not([hidden])", timeout=8000)
        ok("já não é válida" in pg.inner_text("[data-fp=mig-error]"), f"{tag}: sessão do Stremio expirada → mensagem clara")
        ctx.close()

        # ---- 3. sem sessão guardada: Entrar normal + «Entrar com o Stremio» ----
        ctx, pg, errs, st = open_(b, prof, old=False); pg.evaluate("location.hash='#/login'"); pg.wait_for_selector("[data-fp=login-stremio]", timeout=25000); pg.wait_for_timeout(800)
        ok(pg.inner_text("[data-fp=login-stremio]") == "Ainda não passaste a conta? Entrar com o Stremio" and pg.is_visible("[data-fp=login-stremio]"), f"{tag}: ecrã de entrar tem sempre «Ainda não passaste a conta? Entrar com o Stremio»")
        pg.screenshot(path=f"{SHOTS}/migrar-entrar-{tag}.png")
        st.too_many = True; pg.fill("[data-fp=login-email]", "pais@example.com"); pg.fill("[data-fp=login-pass]", "qualquer123"); pg.click("[data-fp=login-submit]"); pg.wait_for_selector("[data-fp=login-error]:not([hidden])")
        ok(pg.inner_text("[data-fp=login-error]") == "Demasiadas tentativas. Tenta daqui a 15 minutos.", f"{tag}: 429 → «Demasiadas tentativas. Tenta daqui a 15 minutos»")
        st.too_many = False
        pg.click("[data-fp=login-stremio]"); pg.wait_for_selector("[data-fp=mig-email]"); pg.wait_for_timeout(900)   # a página entra com fade: no WebKit a captura imediata apanhava-a ainda a 0 (preta)
        pg.screenshot(path=f"{SHOTS}/migrar-stremio-{tag}.png")
        pg.fill("[data-fp=mig-email]", "pais@example.com"); pg.fill("[data-fp=mig-pass]", "errada-no-stremio"); pg.click("[data-fp=mig-submit]"); pg.wait_for_selector("[data-fp=mig-error]:not([hidden])")
        ok("Stremio errados" in pg.inner_text("[data-fp=mig-error]"), f"{tag}: palavra-passe do Stremio errada → erro")
        pg.fill("[data-fp=mig-pass]", "stremio-pw"); pg.click("[data-fp=mig-submit]"); pg.wait_for_selector("[data-fp=mig-pass2]", timeout=10000)
        pg.wait_for_function("document.querySelector('[data-fp=mig-email]').value === 'pais@example.com'"); 
        ok(pg.evaluate("location.hash") == "#/migrar" and "stremio-pw" not in json.dumps(dict(pg.evaluate("Object.assign({}, localStorage)"))), f"{tag}: segue para o ecrã de migração; a palavra-passe do Stremio não fica guardada")
        fill_mig(pg, "palavra-nova-1", "palavra-nova-1"); pg.wait_for_function("location.hash === '#/'", timeout=15000)
        ok(ls(pg, "fp.auth2") is not None and len(st.lib) == len(st.sx_lib) and ls(pg, "fp.auth") is None and json.loads(ls(pg, "fp.authSx")).get("key") == "sx-key" and writes(st) == [], f"{tag}: copia tudo, entra e guarda reserva; nada escrito no Stremio")
        ok("stremio-pw" not in json.dumps(dict(pg.evaluate("Object.assign({}, localStorage)"))), f"{tag}: a palavra-passe do Stremio nunca ficou no armazenamento")
        ctx.close()
    b.close()
print(f"\nresultado: {oks} OK, {len(fails)} falhas"); [print(" -", f) for f in fails]; sys.exit(1 if fails else 0)
