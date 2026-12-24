"""Códigos de convite: «Criar conta» com o campo do código e Definições > Conta > «Convites» (só o dono). Telemóvel 360 e 412, tablet 820x1180 e Mac 1280.
Servidor de contas de mentira (só dados inventados; o verdadeiro prova-se em cloudflare/contas/test.mjs). Confere: erros junto ao campo, pedido de registo com e sem código,
a linha «Convites» escondida a quem não é o dono, criar, ver o código uma vez, copiar, partilhar (só com navigator.share), lista com os 4 estados, cancelar com confirmação,
limite de 20, sem rolagem lateral, alvos >= 44 px no toque. Grava capturas. Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 convites.py"""
import json, os, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import new_ctx, collect_errors, BASE, UA_AND, UA_MAC
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/convites"); os.makedirs(OUT, exist_ok=True)
CODE = "DEMO-2345-ABCD"
AUTH = "if(!localStorage.getItem('fp.t')){localStorage.setItem('fp.t','1');localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'dono@exemplo.test'}))}"
SIZES = {"tel360": (360, 740, UA_AND, True), "tel412": (412, 915, UA_AND, True), "tablet": (820, 1180, UA_AND, True), "mac1280": (1280, 800, UA_MAC, False)}
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def day(d): return "2026-12-%02dT10:00:00.000Z" % d
def rows():
    base = {"created": day(1), "expires": day(31), "used": None, "cancelled": None}
    return [dict(base, id="a1", hint="DEMA", note="Para a Rita", state="active"), dict(base, id="a2", hint="DEMB", note="Vizinho do 3.º andar, o do cão grande", state="used", used=day(5)),
            dict(base, id="a3", hint="DEMC", note="", state="expired", expires=day(2)), dict(base, id="a4", hint="DEMD", note="Engano", state="cancelled", cancelled=day(3))]
def server(ctx, st):
    """por cima do servidor de contas do mocks.py: convites e a marca de dono"""
    st.owner = True; st.invites = rows(); st.invite_calls = []; st.reg_bodies = []; st.limit = False
    def api(route):
        req = route.request
        name = req.url.split("/api/")[1].split("?")[0]
        if req.method == "OPTIONS" or not (name.startswith("invite") or name in ("register", "getUser")): return route.fallback()
        body = json.loads(req.post_data or "{}")
        def out(obj): route.fulfill(status=200, headers={**mocks.CORS, "content-type": "application/json"}, body=json.dumps(obj))
        def err(code): out({"error": {"message": "erro", "code": code}})
        if name == "getUser": return out({"result": dict(mocks.USER, admin=True) if st.owner else mocks.USER})
        if name == "register":
            st.reg_bodies.append(body)
            if body.get("email") == "autorizado@exemplo.test" or body.get("invite", "").replace("-", "").replace(" ", "").upper() == CODE.replace("-", ""): return out({"result": {"authKey": "fake-auth-key", "user": mocks.USER}})
            return err(13 if body.get("invite") else 3)
        st.invite_calls.append((name, body))
        if not st.owner: return err(403)
        if name == "inviteList": return out({"result": {"invites": st.invites, "max": 20}})
        if name == "inviteCreate":
            if st.limit: return err(15)
            st.invites.insert(0, {"id": "n%d" % len(st.invites), "hint": CODE[:4], "note": body.get("note", ""), "state": "active", "created": day(20), "expires": day(31), "used": None, "cancelled": None})
            return out({"result": {"id": st.invites[0]["id"], "code": CODE, "note": body.get("note", ""), "expires": day(31)}})
        for i in st.invites:
            if i["id"] == body.get("id"): i.update(state="cancelled", cancelled=day(20))
        out({"result": {"success": True}})
    ctx.route("https://frameplay-contas.frameplay-casa.workers.dev/api/**", api)
def ctx_for(b, tag, signed):
    w, h, ua, touch = SIZES[tag]
    common.PROFILES["cv"] = dict(viewport={"width": w, "height": h}, user_agent=ua, device_scale_factor=2 if tag.startswith("tel") else 1, is_mobile=touch, has_touch=touch)
    ctx, st = new_ctx(b, "cv", native=False); server(ctx, st)
    if signed: ctx.add_init_script(AUTH)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); return ctx, st, pg, errs
def layout(pg, tag, nome, sel):
    sx = pg.evaluate("document.documentElement.scrollWidth-innerWidth")
    check(f"{tag} {nome}: sem rolagem lateral", sx <= 0, sx)
    if SIZES[tag][3]:
        small = pg.evaluate("s=>[].filter.call(document.querySelectorAll(s),function(e){var r=e.getBoundingClientRect();return r.width&&(r.height<43.5||r.width<43.5)}).map(function(e){var r=e.getBoundingClientRect();return (e.getAttribute('data-fp')||e.className)+' '+Math.round(r.width)+'x'+Math.round(r.height)})", sel)
        check(f"{tag} {nome}: alvos de toque >= 44 px", not small, small)
def shot(pg, tag, nome): pg.screenshot(path=f"{OUT}/{tag}-{nome}.png")
def err_text(pg, sel): return pg.inner_text(sel).strip() if pg.is_visible(sel) else ""
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for tag in SIZES:
        # ---------- criar conta ----------
        ctx, st, pg, errs = ctx_for(b, tag, False)
        pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_selector("[data-fp=login-email]", timeout=25000); pg.wait_for_timeout(800)
        check(f"{tag} entrar: sem campo de código", pg.is_hidden("[data-fp=login-invite]"))
        pg.click("[data-fp=login-toggle]"); pg.wait_for_timeout(300)
        check(f"{tag} criar: campo «Código de convite» com a ajuda", pg.is_visible("[data-fp=login-invite]") and "não precisas de código" in pg.inner_text("#lg-invite-help"))
        check(f"{tag} criar: o campo tem etiqueta e ajuda ligadas", pg.evaluate("!!document.querySelector('label[for=lg-invite]') && document.querySelector('#lg-invite').getAttribute('aria-describedby')==='lg-invite-help'"))
        shot(pg, tag, "criar-conta")
        pg.fill("[data-fp=login-email]", "amigo@exemplo.test"); pg.fill("[data-fp=login-pass]", "palavra-passe-1"); pg.fill("[data-fp=login-conf]", "palavra-passe-1")
        pg.fill("[data-fp=login-invite]", "ABC"); pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(200)
        check(f"{tag} criar: código curto não envia e avisa junto ao campo", not st.reg_bodies and "12 letras" in err_text(pg, "#lg-invite-err"))
        pg.fill("[data-fp=login-invite]", ""); pg.click("[data-fp=login-submit]"); pg.wait_for_selector("#lg-invite-err:not([hidden])", timeout=8000)
        check(f"{tag} criar: e-mail não autorizado sem código pede o código junto ao campo", "não está autorizado" in err_text(pg, "#lg-invite-err") and "invite" not in st.reg_bodies[-1], st.reg_bodies[-1].keys())
        pg.fill("[data-fp=login-invite]", "ZZZZ-ZZZZ-ZZZZ"); pg.click("[data-fp=login-submit]"); pg.wait_for_selector("#lg-invite-err:not([hidden])", timeout=8000)
        check(f"{tag} criar: código que não serve avisa junto ao campo", "não serve" in err_text(pg, "#lg-invite-err") and pg.is_hidden("[data-fp=login-error]"), err_text(pg, "#lg-invite-err"))
        layout(pg, tag, "criar conta", ".lg input:not([type=hidden]), .lg button"); shot(pg, tag, "criar-conta-erro")
        pg.fill("[data-fp=login-invite]", "demo 2345 abcd"); pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(1500)
        check(f"{tag} criar: com o código cria a conta e entra", pg.evaluate("!!localStorage.getItem('fp.auth2')") and "#/login" not in pg.evaluate("location.hash"))
        check(f"{tag} criar: 0 erros na consola", not errs, errs[:2]); ctx.close()

        # ---------- quem não é o dono ----------
        ctx, st, pg, errs = ctx_for(b, tag, True); st.owner = False
        pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=set-logout]", timeout=25000); pg.wait_for_timeout(1500)
        check(f"{tag} conta normal: sem a linha «Convites» e nenhum pedido de convites", pg.locator("[data-fp=set-convites]").count() == 0 and not st.invite_calls)
        ctx.close()

        # ---------- o dono ----------
        ctx, st, pg, errs = ctx_for(b, tag, True)
        if tag == "mac1280": ctx.add_init_script("window.__shared=[];navigator.share=function(d){window.__shared.push(d);return Promise.resolve()}")
        else: ctx.add_init_script("try{Object.defineProperty(Navigator.prototype,'share',{value:undefined,configurable:true})}catch(e){}")
        ctx.add_init_script("window.__copied=[];try{Object.defineProperty(Navigator.prototype,'clipboard',{get:function(){return {writeText:function(t){window.__copied.push(t);return Promise.resolve()}}},configurable:true})}catch(e){}")
        pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=set-convites]", timeout=25000); pg.wait_for_timeout(1000)
        check(f"{tag} dono: linha «Convites» em Definições > Conta", pg.inner_text("[data-fp=set-convites]").startswith("Convites"))
        layout(pg, tag, "definições", "[data-fp=set-convites]"); shot(pg, tag, "definicoes")
        pg.click("[data-fp=set-convites]"); pg.wait_for_selector("[data-fp=convite-a1]", timeout=8000)
        states = pg.evaluate("[].map.call(document.querySelectorAll('.fp-inv-row'),function(r){return r.dataset.state+':'+r.querySelector('.fp-pfs-r span+span').textContent})")
        check(f"{tag} lista: por usar, usado, expirado e cancelado", [s.split(" ")[0] for s in states] == ["active:Por", "used:Usado", "expired:Expirou", "cancelled:Cancelado"], states)
        check(f"{tag} lista: só o convite por usar tem «Cancelar»; nenhum e-mail", pg.locator("[data-fp^=convite-cancelar-]").count() == 1 and "@" not in pg.inner_text("[data-fp=convites]"))
        pg.fill("[data-fp=convite-nota]", "Para o João"); pg.click("[data-fp=convite-criar]"); pg.wait_for_selector("[data-fp=convite-codigo]", timeout=8000); pg.wait_for_timeout(400)
        check(f"{tag} criar código: mostra o código e envia a nota", pg.inner_text("[data-fp=convite-codigo]") == CODE and st.invite_calls[-2][1].get("note") == "Para o João")
        check(f"{tag} criar código: cabe numa linha", pg.evaluate("(function(e){return e.scrollWidth<=e.clientWidth+1&&e.getBoundingClientRect().height<60})(document.querySelector('.fp-inv-code'))"))
        pg.click("[data-fp=convite-copiar]"); pg.wait_for_timeout(300)
        check(f"{tag} copiar: o código vai para a área de transferência", pg.evaluate("window.__copied") == [CODE] and pg.inner_text("[data-fp=convite-copiar]") == "Copiado", pg.evaluate("window.__copied"))
        if tag == "mac1280":
            pg.click("[data-fp=convite-partilhar]")
            check(f"{tag} partilhar: partilha do sistema com o código", CODE in pg.evaluate("window.__shared[0].text"))
        else: check(f"{tag} sem navigator.share não há «Partilhar»", pg.locator("[data-fp=convite-partilhar]").count() == 0)
        layout(pg, tag, "código criado", "[data-fp=convites] button, [data-fp=convites] input"); shot(pg, tag, "codigo-criado")
        pg.locator(".fp-inv-row").last.scroll_into_view_if_needed(); pg.wait_for_timeout(300); shot(pg, tag, "lista")
        pg.click("[data-fp=convite-cancelar-a1]"); pg.wait_for_selector("[data-fp=convite-confirmar]", timeout=5000)
        pg.click("[data-fp=confirm-cancel]"); pg.wait_for_timeout(200)
        check(f"{tag} cancelar: «Cancelar» na confirmação não mexe", not [c for c in st.invite_calls if c[0] == "inviteCancel"])
        pg.click("[data-fp=convite-cancelar-a1]"); pg.click("[data-fp=confirm-ok]"); pg.wait_for_selector("[data-fp=convite-a1][data-state=cancelled]", timeout=8000)
        check(f"{tag} cancelar: confirmado, fica «cancelado»", [c[1].get("id") for c in st.invite_calls if c[0] == "inviteCancel"] == ["a1"])
        st.limit = True; pg.click("[data-fp=convite-criar]"); pg.wait_for_selector(".fp-pfs-ed .fp-pf-err:not([hidden])", timeout=8000)
        check(f"{tag} limite de 20: mensagem clara", "20 códigos" in pg.inner_text(".fp-pfs-ed .fp-pf-err"))
        pg.click("[data-fp=convites-voltar]"); pg.wait_for_selector("[data-fp=set-logout]")
        pg.click("[data-fp=set-convites]"); pg.wait_for_selector(".fp-inv-row")
        check(f"{tag} voltar a abrir: o código já não aparece", pg.locator("[data-fp=convite-codigo]").count() == 0 and CODE not in pg.inner_text("body"))
        pg.click("[data-fp=convites-voltar]"); pg.click("[data-fp=set-logout]"); pg.wait_for_selector("[data-fp=login-email]")
        check(f"{tag} terminar sessão: a marca de dono sai com a sessão", pg.evaluate("localStorage.getItem('fp.auth2')") is None)
        check(f"{tag} dono: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # alemão (o mais comprido), no telemóvel mais estreito
    ctx, st, pg, errs = ctx_for(b, "tel360", True); ctx.add_init_script("localStorage.setItem('fp.lang','de')"); pg = ctx.new_page(); collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=set-convites]", timeout=25000); pg.click("[data-fp=set-convites]"); pg.wait_for_selector(".fp-inv-row")
    pg.click("[data-fp=convite-criar]"); pg.wait_for_selector("[data-fp=convite-codigo]"); pg.wait_for_timeout(400)
    txt = pg.inner_text("[data-fp=convites]")
    check("de: convites traduzidos", "Einladungen" in txt and "Benutzt am" in txt and "Convites" not in txt, txt[:120])
    layout(pg, "tel360", "de convites", "[data-fp=convites] button, [data-fp=convites] input"); shot(pg, "tel360", "de-convites")
    ctx.close(); b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
