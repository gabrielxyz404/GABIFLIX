"""Contas por código de convite: o separador «Código de convite» no ecrã de entrada, Definições do convidado («O meu código») e a lista «Convites» do dono. Telemóvel 360 e 412, tablet 820x1180 e Mac 1280.
Servidor de contas de mentira (só dados inventados; o verdadeiro prova-se em cloudflare/contas/test.mjs). Confere: um só campo e um botão, colar com ou sem hífenes, erros junto ao campo,
o e-mail como antes; o nome em vez do e-mail, ver e copiar o código (só o deste aparelho), código desatualizado esquecido; lista com os 5 estados, criar, mudar o nome, cancelar,
novo código (manter ou terminar sessões), bloquear, sempre com confirmação; limite de 20; sem rolagem lateral; alvos >= 44 px no toque. Grava capturas.
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 convites.py"""
import json, os, sys
from playwright.sync_api import sync_playwright
import common, mocks
from common import new_ctx, collect_errors, BASE, UA_AND, UA_MAC
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/convites"); os.makedirs(OUT, exist_ok=True)
CODE = "DEMA-2345-ABCD"
AUTH = "if(!localStorage.getItem('fp.t')){localStorage.setItem('fp.t','1');localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'dono@exemplo.test'}))}"
SIZES = {"tel360": (360, 740, UA_AND, True), "tel412": (412, 915, UA_AND, True), "tablet": (820, 1180, UA_AND, True), "mac1280": (1280, 800, UA_MAC, False)}
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
def day(d): return "2026-12-%02dT10:00:00.000Z" % d
def rows():
    base = {"created": day(1), "expires": day(31), "used": None, "cancelled": None, "blocked": None}
    return [dict(base, id="a1", hint="DA", note="Para a Rita", state="active"), dict(base, id="a2", hint="DB", note="Vizinho do 3.º andar, o do cão grande", state="inuse", used=day(5)),
            dict(base, id="a5", hint="DE", note="Primo", state="blocked", used=day(2), blocked=day(9)), dict(base, id="a3", hint="DC", note="", state="expired", expires=day(2)),
            dict(base, id="a4", hint="DD", note="Engano", state="cancelled", cancelled=day(3))]
def server(ctx, st):
    """por cima do servidor de contas do mocks.py: contas por código, convites e a marca de dono"""
    st.owner = True; st.guest = None; st.invites = rows(); st.invite_calls = []; st.code_bodies = []; st.limit = False
    def api(route):
        req = route.request
        name = req.url.split("/api/")[1].split("?")[0]
        if req.method == "OPTIONS" or not (name.startswith("invite") or name in ("codeLogin", "getUser")): return route.fallback()
        body = json.loads(req.post_data or "{}")
        def out(obj): route.fulfill(status=200, headers={**mocks.CORS, "content-type": "application/json"}, body=json.dumps(obj))
        def err(code): out({"error": {"message": "erro", "code": code}})
        guest = lambda: dict(mocks.USER, _id="g1", email="", guest=True, name=st.guest[0], codeVer=st.guest[1])
        if name == "getUser": return out({"result": guest() if st.guest else dict(mocks.USER, admin=True) if st.owner else mocks.USER})
        if name == "codeLogin":
            st.code_bodies.append(body)
            if body.get("code") != CODE.replace("-", ""): return err(13)
            st.guest = st.guest or ("Rita", 1)
            return out({"result": {"authKey": "fake-auth-key", "user": guest()}})
        st.invite_calls.append((name, body))
        if not st.owner: return err(403)
        one = next((i for i in st.invites if i["id"] == body.get("id")), None)
        if name == "inviteList": return out({"result": {"invites": st.invites, "max": 20}})
        if name == "inviteCreate":
            if st.limit: return err(15)
            st.invites.insert(0, {"id": "n%d" % len(st.invites), "hint": CODE[:2], "note": body.get("note", ""), "state": "active", "created": day(20), "expires": day(31), "used": None, "cancelled": None, "blocked": None})
            return out({"result": {"id": st.invites[0]["id"], "code": CODE, "note": body.get("note", ""), "expires": day(31)}})
        if name == "inviteCancel": one.update(state="cancelled", cancelled=day(20))
        if name == "inviteBlock": one.update(state="blocked", blocked=day(20))
        if name == "inviteRename": one.update(note=body.get("note", ""))
        if name == "inviteRenew": one.update(state="inuse", blocked=None, hint=CODE[:2]); return out({"result": {"id": one["id"], "code": CODE}})
        out({"result": {"success": True}})
    ctx.route("https://frameplay-contas.frameplay-casa.workers.dev/api/**", api)
def ctx_for(b, tag, signed, share=False):
    w, h, ua, touch = SIZES[tag]
    common.PROFILES["cv"] = dict(viewport={"width": w, "height": h}, user_agent=ua, device_scale_factor=2 if tag.startswith("tel") else 1, is_mobile=touch, has_touch=touch)
    ctx, st = new_ctx(b, "cv", native=False); server(ctx, st)
    if signed: ctx.add_init_script(AUTH)
    ctx.add_init_script("navigator.share=function(){return Promise.resolve()}" if share else "try{Object.defineProperty(Navigator.prototype,'share',{value:undefined,configurable:true})}catch(e){}")
    ctx.add_init_script("window.__copied=[];try{Object.defineProperty(Navigator.prototype,'clipboard',{get:function(){return {writeText:function(t){window.__copied.push(t);return Promise.resolve()}}},configurable:true})}catch(e){}")
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs); return ctx, st, pg, errs
def layout(pg, tag, nome, sel):
    sx = pg.evaluate("document.documentElement.scrollWidth-innerWidth")
    check(f"{tag} {nome}: sem rolagem lateral", sx <= 0, sx)
    if SIZES[tag][3]:
        small = pg.evaluate("s=>[].filter.call(document.querySelectorAll(s),function(e){var r=e.getBoundingClientRect();return r.width&&(r.height<43.5||r.width<43.5)}).map(function(e){var r=e.getBoundingClientRect();return (e.getAttribute('data-fp')||e.className)+' '+Math.round(r.width)+'x'+Math.round(r.height)})", sel)
        check(f"{tag} {nome}: alvos de toque >= 44 px", not small, small)
def shot(pg, tag, nome): pg.screenshot(path=f"{OUT}/{tag}-{nome}.png")
def err_text(pg, sel): return pg.inner_text(sel).strip() if pg.is_visible(sel) else ""
def calls(st, n): return [c[1] for c in st.invite_calls if c[0] == n]
def state(pg, i, s): pg.wait_for_selector(f"[data-fp=convite-{i}][data-state={s}]", timeout=8000)
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for tag in SIZES:
        mac = tag == "mac1280"
        # ---------- entrar com código ----------
        ctx, st, pg, errs = ctx_for(b, tag, False)
        pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_selector("[data-fp=login-email]", timeout=25000); pg.wait_for_timeout(800)
        check(f"{tag} entrar: e-mail e palavra-passe como antes, «Código de convite» à vista", pg.is_visible("[data-fp=login-pass]") and pg.is_hidden("[data-fp=login-code]") and pg.inner_text("[data-fp=tab-convite]") == "Código de convite")
        shot(pg, tag, "entrada")
        pg.click("[data-fp=tab-criar]"); check(f"{tag} criar conta: sem campo de código", pg.is_hidden("[data-fp=login-code]") and pg.is_visible("[data-fp=reg-conf]")); pg.click("[data-fp=tab-entrar]")
        pg.click("[data-fp=tab-convite]"); pg.wait_for_timeout(300)
        check(f"{tag} código: um só campo e um só botão", pg.locator(".lg input:visible").count() == 1 and pg.locator(".lg-go:visible").count() == 1 and pg.inner_text("[data-fp=code-submit]").strip() == "Entrar com o código")
        shot(pg, tag, "entrada-codigo")
        pg.click("[data-fp=code-submit]"); check(f"{tag} código: vazio avisa junto ao campo", "Escreve o teu código" in err_text(pg, "#lg-code-err"))
        pg.fill("[data-fp=login-code]", "ABC"); pg.click("[data-fp=code-submit]")
        check(f"{tag} código: curto não envia", not st.code_bodies and "12 letras" in err_text(pg, "#lg-code-err"))
        pg.fill("[data-fp=login-code]", "ZZZZ-ZZZZ-ZZZZ"); pg.click("[data-fp=code-submit]"); pg.wait_for_selector("#lg-code-err:not([hidden])", timeout=8000)
        check(f"{tag} código: o que não serve avisa junto ao campo", "não serve" in err_text(pg, "#lg-code-err") and pg.is_hidden("[data-fp=code-error]"))
        layout(pg, tag, "entrada com código", ".lg input, .lg button"); shot(pg, tag, "entrada-codigo-erro")
        pg.click("[data-fp=tab-entrar]"); check(f"{tag} código: o separador «Entrar» volta", pg.is_visible("[data-fp=login-email]") and pg.is_hidden("[data-fp=login-code]")); pg.click("[data-fp=tab-convite]")
        pg.fill("[data-fp=login-code]", " dema 2345 abcd "); pg.press("[data-fp=login-code]", "Enter"); pg.wait_for_timeout(1500)
        check(f"{tag} código: colado sem hífenes e em minúsculas entra", pg.evaluate("!!localStorage.getItem('fp.auth2')") and "#/login" not in pg.evaluate("location.hash") and st.code_bodies[-1]["code"] == "DEMA2345ABCD")

        # ---------- o convidado nas Definições ----------
        pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=meu-codigo]", timeout=25000); pg.wait_for_timeout(800)
        acc = pg.inner_text(".fp-set-account")
        check(f"{tag} convidado: o nome em vez do e-mail", "Rita" in acc and "@" not in acc and "convite:" not in pg.inner_text("body"), acc)
        check(f"{tag} convidado: sem «Convites»; o código só aparece a pedido", pg.locator("[data-fp=set-convites]").count() == 0 and CODE not in pg.inner_text("body"))
        shot(pg, tag, "convidado-definicoes")
        pg.click("[data-fp=meu-codigo-ver]"); check(f"{tag} «O meu código»: mostra-o", pg.inner_text("[data-fp=convite-codigo]") == CODE)
        pg.click("[data-fp=convite-copiar]"); pg.wait_for_timeout(300)
        check(f"{tag} «O meu código»: copia", pg.evaluate("window.__copied") == [CODE])
        layout(pg, tag, "o meu código", "[data-fp=meu-codigo] button"); shot(pg, tag, "convidado-codigo")
        st.guest = ("Rita Nova", 2); pg.reload(); pg.wait_for_selector("[data-fp=meu-codigo]", timeout=25000); pg.wait_for_timeout(1500)
        check(f"{tag} código trocado pelo dono: o antigo é esquecido e diz para pedir", "Pede um novo" in pg.inner_text("[data-fp=meu-codigo]") and pg.locator("[data-fp=meu-codigo-ver]").count() == 0 and "Rita Nova" in pg.inner_text(".fp-set-account"))
        pg.click("[data-fp=set-logout]"); pg.wait_for_selector("[data-fp=login-email]")
        check(f"{tag} convidado: ao sair, o código sai com a sessão", pg.evaluate("Object.keys(localStorage).every(function(k){return (localStorage.getItem(k)||'').indexOf('DEMO')<0})"))
        check(f"{tag} convidado: 0 erros na consola", not errs, errs[:2]); ctx.close()

        # ---------- conta por e-mail que não é o dono ----------
        ctx, st, pg, errs = ctx_for(b, tag, True); st.owner = False
        pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=set-logout]", timeout=25000); pg.wait_for_timeout(1500)
        check(f"{tag} conta normal: sem «Convites», sem «O meu código», nenhum pedido de convites", pg.locator("[data-fp=set-convites],[data-fp=meu-codigo]").count() == 0 and not st.invite_calls)
        ctx.close()

        # ---------- o dono ----------
        ctx, st, pg, errs = ctx_for(b, tag, True, share=mac)
        pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=set-convites]", timeout=25000); pg.wait_for_timeout(1000)
        layout(pg, tag, "definições", "[data-fp=set-convites]"); shot(pg, tag, "definicoes")
        pg.click("[data-fp=set-convites]"); pg.wait_for_selector("[data-fp=convite-a1]", timeout=8000)
        states = pg.evaluate("[].map.call(document.querySelectorAll('.fp-inv-row'),function(r){return r.querySelector('.fp-pfs-r span+span').textContent.split(' ')[0]+':'+[].map.call(r.querySelectorAll('button'),function(b){return b.textContent}).join(',')})")
        check(f"{tag} lista: os estados e as ações de cada um", states == ["Por:Mudar nome,Cancelar", "Em:Mudar nome,Novo código,Bloquear", "Bloqueado:Mudar nome,Novo código", "Expirou:", "Cancelado:"], states)
        layout(pg, tag, "lista", "[data-fp=convites] button, [data-fp=convites] input"); pg.screenshot(path=f"{OUT}/{tag}-lista.png", full_page=True)
        pg.fill("[data-fp=convite-nota]", "João"); pg.click("[data-fp=convite-criar]"); pg.wait_for_selector("[data-fp=convite-codigo]", timeout=8000); pg.wait_for_timeout(400)
        check(f"{tag} criar: mostra o código e envia o nome", pg.inner_text("[data-fp=convite-codigo]") == CODE and calls(st, "inviteCreate")[-1].get("note") == "João")
        check(f"{tag} criar: o código cabe numa linha", pg.evaluate("(function(e){return e.scrollWidth<=e.clientWidth+1&&e.getBoundingClientRect().height<60})(document.querySelector('.fp-inv-code'))"))
        check(f"{tag} partilhar só com navigator.share", pg.locator("[data-fp=convite-partilhar]").count() == (1 if mac else 0))
        pg.evaluate("window.scrollTo(0,0)"); shot(pg, tag, "codigo-criado")
        pg.click("[data-fp=convite-nomear-a2]"); pg.fill("[data-fp=convite-nome]", "Avó"); layout(pg, tag, "mudar nome", "[data-fp=convite-a2] button, [data-fp=convite-a2] input"); pg.click("[data-fp=convite-guardar]"); pg.wait_for_timeout(600)
        check(f"{tag} mudar o nome", calls(st, "inviteRename") == [{"authKey": "fake-auth-key", "type": "InviteRename", "id": "a2", "note": "Avó"}] and "Avó" in pg.inner_text("[data-fp=convite-a2]"))
        for n, i in (("cancelar", "a1"), ("bloquear", "a2"), ("novo", "a2")):
            pg.click(f"[data-fp=convite-{n}-{i}]"); pg.wait_for_selector("[data-fp=convite-confirmar]", timeout=5000)
            if n == "novo": layout(pg, tag, "confirmar novo código", "[data-fp=convite-confirmar] button"); shot(pg, tag, "confirmar-novo-codigo")
            pg.click("[data-fp=confirm-cancel]"); pg.wait_for_timeout(200)
        check(f"{tag} confirmações: desistir não mexe em nada", not calls(st, "inviteCancel") and not calls(st, "inviteBlock") and not calls(st, "inviteRenew"))
        pg.click("[data-fp=convite-cancelar-a1]"); pg.click("[data-fp=confirm-ok]"); state(pg, "a1", "cancelled")
        check(f"{tag} cancelar", [c["id"] for c in calls(st, "inviteCancel")] == ["a1"])
        pg.click("[data-fp=convite-bloquear-a2]"); pg.click("[data-fp=confirm-ok]"); state(pg, "a2", "blocked")
        check(f"{tag} bloquear", [c["id"] for c in calls(st, "inviteBlock")] == ["a2"])
        pg.click("[data-fp=convite-novo-a2]"); pg.click("[data-fp=confirm-ok]"); state(pg, "a2", "inuse")
        check(f"{tag} novo código numa conta bloqueada: devolve o acesso e mostra o código", calls(st, "inviteRenew")[-1]["endSessions"] is False and pg.inner_text("[data-fp=convite-codigo]") == CODE)
        pg.click("[data-fp=convite-novo-a2]"); pg.click("[data-fp=confirm-other]"); pg.wait_for_timeout(600)
        check(f"{tag} novo código mantendo as sessões", calls(st, "inviteRenew")[-1]["endSessions"] is False)
        pg.click("[data-fp=convite-novo-a2]"); pg.click("[data-fp=confirm-ok]"); pg.wait_for_timeout(600)
        check(f"{tag} novo código terminando as sessões", calls(st, "inviteRenew")[-1]["endSessions"] is True)
        st.limit = True; pg.click("[data-fp=convite-criar]"); pg.wait_for_selector(".fp-pfs-ed .fp-pf-err:not([hidden])", timeout=8000)
        check(f"{tag} limite de 20: mensagem clara", "20 códigos" in pg.inner_text(".fp-pfs-ed .fp-pf-err"))
        pg.click("[data-fp=convites-voltar]" if pg.locator("[data-fp=convites-voltar]").count() else ".fp-top-back"); pg.wait_for_selector("[data-fp=set-logout]"); pg.click("[data-fp=set-convites]"); pg.wait_for_selector(".fp-inv-row")
        check(f"{tag} voltar a abrir: o código já não aparece", pg.locator("[data-fp=convite-codigo]").count() == 0 and CODE not in pg.inner_text("body"))
        check(f"{tag} dono: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # alemão (o mais comprido), no telemóvel mais estreito
    ctx, st, pg, errs = ctx_for(b, "tel360", False); ctx.add_init_script("localStorage.setItem('fp.lang','de')"); pg = ctx.new_page(); collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_selector("[data-fp=tab-convite]", timeout=25000); pg.click("[data-fp=tab-convite]"); pg.wait_for_timeout(300)
    txt = pg.inner_text(".lg")
    check("de: entrada com código traduzida", "Mit Code anmelden" in txt and "Dein Code" in txt and "Entrar" not in txt, txt[:160])
    layout(pg, "tel360", "de entrada", ".lg input, .lg button"); shot(pg, "tel360", "de-entrada"); ctx.close()
    ctx, st, pg, errs = ctx_for(b, "tel360", True); ctx.add_init_script("localStorage.setItem('fp.lang','de')"); pg = ctx.new_page(); collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=set-convites]", timeout=25000); pg.click("[data-fp=set-convites]"); pg.wait_for_selector(".fp-inv-row")
    txt = pg.inner_text("[data-fp=convites]")
    check("de: lista traduzida", "Sperren" in txt and "In Benutzung" in txt and "Convites" not in txt, txt[:160])
    layout(pg, "tel360", "de convites", "[data-fp=convites] button, [data-fp=convites] input"); shot(pg, "tel360", "de-convites")
    pg.click("[data-fp=convite-novo-a2]"); pg.wait_for_selector("[data-fp=convite-confirmar]"); layout(pg, "tel360", "de confirmação", "[data-fp=convite-confirmar] button"); shot(pg, "tel360", "de-confirmar")
    ctx.close(); b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
