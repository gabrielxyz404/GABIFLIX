"""Ecrã de entrada (v-login.js, css/login.css): três separadores (Entrar, Criar conta, Código de convite) com teclado e leitor de ecrã, um botão principal por estado,
código em 3 grupos (colar, «Colar» com e sem permissão), mostrar palavra-passe, preenchimento automático, erros junto ao campo, teclado aberto, tamanhos do 360 ao 1440,
contraste do nome sobre uma imagem clara, sem rede e sem saltos, e as 5 línguas. Uso: ENGINE=chromium|webkit OUT=dir BASE=http://localhost:8099 python3 login_nova.py"""
import io, os, sys
from PIL import Image
from playwright.sync_api import sync_playwright
import common, mocks
from common import new_ctx, collect_errors, BASE, UA_AND, UA_MAC
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/login"); os.makedirs(OUT, exist_ok=True)
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
UA_WIN = UA_MAC.replace("GabiFlixApp/mac/1.0", "GabiFlixApp/mac/1.0 GabiFlixWin/1.0")
# nome: largura, altura, UA, toque, forma esperada
SIZES = {"tel360": (360, 740, UA_AND, True, "col"), "tel412": (412, 915, UA_AND, True, "col"), "tel-deitado": (915, 412, UA_AND, True, "split"),
         "tablet": (834, 1194, UA_AND, True, "tall"), "tablet-deitado": (1194, 834, UA_AND, True, "split"),
         "mac1280": (1280, 800, UA_MAC, False, "split"), "mac1440": (1440, 900, UA_MAC, False, "split"), "windows-min": (860, 560, UA_WIN, False, "split")}
BF = "(function(){var o=[];[].forEach.call(document.querySelectorAll('.lg, .lg *'),function(e){var s=getComputedStyle(e),v=s.backdropFilter||s.webkitBackdropFilter;if(v&&v!=='none')o.push(e.className)});return o})()"
def abrir(b, tag, init=None, route=None, lang=None):
    w, h, ua, touch, _ = SIZES[tag]
    common.PROFILES["ln"] = dict(viewport={"width": w, "height": h}, user_agent=ua, device_scale_factor=1, is_mobile=touch, has_touch=touch)
    ctx, st = new_ctx(b, "ln", native=False)
    if route: route(ctx)
    if lang: ctx.add_init_script(f"localStorage.setItem('fp.lang','{lang}')")
    if init: ctx.add_init_script(init)
    pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
    pg.goto(f"{BASE}/ui/index.html#/login"); pg.wait_for_selector(".lg [data-fp=login-email]", timeout=25000); pg.wait_for_timeout(700)
    return ctx, st, pg, errs
def vis_err(pg): return pg.evaluate("[].filter.call(document.querySelectorAll('.lg .lg-err'),function(e){return e.offsetParent&&!e.hidden}).map(function(e){return e.textContent})")
def selected(pg): return pg.evaluate("[].filter.call(document.querySelectorAll('.lg [role=tab]'),function(t){return t.getAttribute('aria-selected')==='true'}).map(function(t){return t.getAttribute('data-fp')})")
def grupos(pg): return pg.evaluate("[].map.call(document.querySelectorAll('.lg-gr'),function(g){return g.textContent})")
def valor(pg): return pg.input_value("[data-fp=login-code]")
def cola(pg, texto):
    pg.evaluate("""t=>{var i=document.querySelector('[data-fp=login-code]');i.focus();var d=new DataTransfer();d.setData('text/plain',t);
      var e=new ClipboardEvent('paste',{clipboardData:d,bubbles:true,cancelable:true});if(!e.clipboardData||!e.clipboardData.getData('text'))Object.defineProperty(e,'clipboardData',{value:d});i.dispatchEvent(e)}""", texto)
def limpa(pg): pg.fill("[data-fp=login-code]", "")
def inside(pg, sel):
    return pg.evaluate("s=>{var r=document.querySelector(s).getBoundingClientRect(),H=visualViewport.height;return r.top>=-0.5&&r.bottom<=H+0.5}", sel)
def lum(c):
    def f(v): v /= 255; return v / 12.92 if v <= .03928 else ((v + .055) / 1.055) ** 2.4
    return .2126 * f(c[0]) + .7152 * f(c[1]) + .0722 * f(c[2])
def contraste(a, b): x, y = sorted((lum(a), lum(b)), reverse=True); return (x + .05) / (y + .05)
def branco(ctx):
    buf = io.BytesIO(); Image.new("RGB", (64, 36), (255, 255, 255)).save(buf, "PNG")
    ctx.route("**/images.justwatch.com/**", lambda r: r.fulfill(status=200, content_type="image/png", body=buf.getvalue()))
def sem_rede(ctx):
    ctx.route("**/data/**", lambda r: r.abort()); ctx.route("**/images.justwatch.com/**", lambda r: r.abort())

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for t in ("tel412", "mac1440"):
        ctx, st, pg, errs = abrir(b, t)
        check(f"{t}: nome e linha de apresentação", pg.get_attribute(".fp-login-wm", "aria-label") == "FramePlay" and pg.inner_text(".fp-login-wm") == "FramePlay" and pg.inner_text(".lg-line") == "Os teus filmes e séries, num só sítio")
        tabs = pg.evaluate("[].map.call(document.querySelectorAll('.lg [role=tablist] [role=tab]'),function(e){var c=document.getElementById(e.getAttribute('aria-controls'));return [e.textContent,e.tabIndex,c&&c.getAttribute('role'),c&&c.getAttribute('aria-labelledby')===e.id]})")
        check(f"{t}: três separadores, só o escolhido no Tab, cada um com o seu painel", tabs == [["Entrar", 0, "tabpanel", True], ["Criar conta", -1, "tabpanel", True], ["Código de convite", -1, "tabpanel", True]], tabs)
        check(f"{t}: um botão principal à vista", pg.locator(".lg-go:visible").count() == 1 and pg.inner_text(".lg-go:visible") == "Entrar")
        check(f"{t}: só três caminhos (sem «Continuar sem conta» nem «Voltar»)", "sem conta" not in pg.inner_text(".lg") and pg.locator("[data-fp=login-back]").count() == 0)
        check(f"{t}: campos com etiqueta ligada", pg.evaluate("[].every.call(document.querySelectorAll('.lg-l'),function(l){return l.htmlFor&&document.getElementById(l.htmlFor)})"))
        auto = pg.evaluate("['login-email','login-pass','reg-email','reg-pass','reg-conf'].map(function(f){var i=document.querySelector('[data-fp='+f+']');return [i.type,i.getAttribute('autocomplete'),!!i.name,!!i.form]})")
        check(f"{t}: preenchimento automático (username, current-password, new-password) em formulários separados", auto == [["email", "username", True, True], ["password", "current-password", True, True], ["email", "username", True, True], ["password", "new-password", True, True], ["password", "new-password", True, True]] and pg.locator(".lg form").count() == 3, auto)
        check(f"{t}: sem foco automático", pg.evaluate("document.activeElement.tagName") != "INPUT")
        check(f"{t}: sem desfoque e sem rolagem lateral", pg.evaluate(BF) == [] and pg.evaluate("document.documentElement.scrollWidth-innerWidth") <= 0)
        pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(200)
        check(f"{t}: campos vazios dão erros junto a cada campo, foco no primeiro", len(vis_err(pg)) == 2 and pg.get_attribute("[data-fp=login-email]", "aria-invalid") == "true" and pg.evaluate("document.activeElement.getAttribute('data-fp')") == "login-email", vis_err(pg))
        pg.fill("[data-fp=login-email]", "a@b.pt"); pg.wait_for_timeout(100)
        check(f"{t}: o erro some ao escrever", len(vis_err(pg)) == 1)
        pg.fill("[data-fp=login-pass]", "errada")
        pg.click("[data-fp=login-eye]"); v1 = [pg.get_attribute("[data-fp=login-pass]", "type"), pg.get_attribute("[data-fp=login-eye]", "aria-label"), pg.get_attribute("[data-fp=login-eye]", "aria-pressed")]
        pg.click("[data-fp=login-eye]"); v2 = pg.get_attribute("[data-fp=login-pass]", "type")
        check(f"{t}: mostrar e esconder a palavra-passe", v1 == ["text", "Esconder palavra-passe", "true"] and v2 == "password", [v1, v2])
        pg.click("[data-fp=login-submit]"); pg.wait_for_selector("[data-fp=login-error]:not([hidden])", timeout=10000)
        check(f"{t}: erro de início de sessão em português por cima do botão", pg.inner_text("[data-fp=login-error]") == "E-mail ou palavra-passe errados." and pg.inner_text("[data-fp=login-submit]") == "Entrar")
        # teclado nos separadores
        pg.focus("[data-fp=tab-entrar]"); seq = []
        for k in ("ArrowRight", "ArrowRight", "ArrowRight", "ArrowLeft", "Home", "End"):
            pg.keyboard.press(k); seq.append(selected(pg)[0].replace("tab-", ""))
        check(f"{t}: setas, Home e End mudam de separador e levam o foco", seq == ["criar", "convite", "entrar", "convite", "entrar", "convite"] and pg.evaluate("document.activeElement.getAttribute('data-fp')") == "tab-convite", seq)
        pg.keyboard.press("Home"); pg.keyboard.press("Tab")
        check(f"{t}: Tab sai do separador para o primeiro campo", pg.evaluate("document.activeElement.getAttribute('data-fp')") == "login-email")
        # criar conta
        pg.click("[data-fp=tab-criar]")
        check(f"{t}: criar conta diz a regra e passa o e-mail já escrito", "e-mails autorizados" in pg.inner_text("#lg-pane-criar") and pg.input_value("[data-fp=reg-email]") == "a@b.pt" and pg.inner_text(".lg-go:visible") == "Criar conta")
        pg.fill("[data-fp=reg-pass]", "curta"); pg.click("[data-fp=reg-submit]")
        check(f"{t}: palavra-passe curta avisa junto ao campo", "Mínimo de 8" in pg.inner_text("#lg-reg-pass-err"))
        pg.fill("[data-fp=reg-pass]", "palavra-passe-1"); pg.fill("[data-fp=reg-conf]", "palavra-passe-2"); pg.click("[data-fp=reg-eye]")
        check(f"{t}: o olho mostra as duas palavras-passe", pg.get_attribute("[data-fp=reg-pass]", "type") == "text" and pg.get_attribute("[data-fp=reg-conf]", "type") == "text")
        pg.click("[data-fp=reg-submit]"); check(f"{t}: confirmação diferente avisa", "não são iguais" in pg.inner_text("#lg-reg-conf-err"))
        pg.click("[data-fp=reg-to-code]")
        check(f"{t}: de «Criar conta» vai-se para o código de convite", selected(pg) == ["tab-convite"] and pg.locator(".lg input:visible").count() == 1 and pg.inner_text(".lg-go:visible") == "Entrar com o código")

        # ---------- colar e escrever o código ----------
        for nome, texto in (("com hífenes", "DEMA-2345-ABCD"), ("sem hífenes, minúsculas e espaços", "  dema 2345abcd "), ("frase de partilha inteira", "O teu código do FramePlay: DEMA-2345-ABCD. Na app, escolhe «Código de convite»."), ("travessões", "DEMA–2345–ABCD")):
            limpa(pg); cola(pg, texto); pg.wait_for_timeout(80)
            check(f"{t} colar {nome}: reparte pelos 3 grupos", grupos(pg) == ["DEMA", "2345", "ABCD"] and valor(pg) == "DEMA2345ABCD", [grupos(pg), valor(pg)])
        limpa(pg); pg.focus("[data-fp=login-code]"); pg.keyboard.type("dema-23 45a", delay=5)
        check(f"{t} escrever: maiúsculas, hífenes e espaços ignorados, segue de grupo em grupo", grupos(pg) == ["DEMA", "2345", "A"] and pg.evaluate("document.querySelectorAll('.lg-gr')[2].classList.contains('is-on')"), grupos(pg))
        pg.keyboard.press("Backspace"); pg.keyboard.press("Backspace")
        check(f"{t} apagar volta ao grupo anterior", grupos(pg) == ["DEMA", "234", ""], grupos(pg))
        pg.evaluate("document.querySelector('[data-fp=login-code]').setSelectionRange(1,1)"); pg.keyboard.press("Delete"); pg.keyboard.type("x")
        check(f"{t} corrigir a meio sem o cursor saltar para o fim", valor(pg) == "DXMA234" and pg.evaluate("document.querySelector('[data-fp=login-code]').selectionStart") == 2, valor(pg))
        pg.keyboard.type("yyyyyyyyyyyy"); check(f"{t} nunca passa dos 12", len(valor(pg)) == 12, valor(pg))
        check(f"{t} o campo do código é um só, com nome e ajuda para o leitor de ecrã", pg.locator("#lg-pane-convite input").count() == 1 and pg.inner_text("label[for=lg-code]") == "O teu código" and "lg-code-help" in pg.get_attribute("[data-fp=login-code]", "aria-describedby"))
        # botão «Colar»: com permissão, recusado e sem a função
        limpa(pg); pg.evaluate("Object.defineProperty(Navigator.prototype,'clipboard',{configurable:true,get:function(){return {readText:function(){return Promise.resolve('dema-2345-abcd')}}}})")
        pg.click("[data-fp=code-paste]"); pg.wait_for_timeout(150)
        check(f"{t} «Colar» com permissão preenche os grupos", grupos(pg) == ["DEMA", "2345", "ABCD"], grupos(pg))
        for nome, js in (("recusado", "{get:function(){return {readText:function(){return Promise.reject(new Error('NotAllowed'))}}},configurable:true}"), ("sem a função", "{get:function(){return undefined},configurable:true}")):
            limpa(pg); pg.evaluate(f"Object.defineProperty(Navigator.prototype,'clipboard',{js})"); pg.click("[data-fp=code-paste]"); pg.wait_for_timeout(150)
            hint = pg.inner_text("[data-fp=code-hint]")
            check(f"{t} «Colar» {nome}: o campo fica com o foco e diz como colar", pg.evaluate("document.activeElement.getAttribute('data-fp')") == "login-code" and "colar" in hint.lower() and (("dedo" in hint) == (t == "tel412")), hint)
            cola(pg, "DEMA2345ABCD"); check(f"{t} «Colar» {nome}: o colar normal funciona a seguir", grupos(pg) == ["DEMA", "2345", "ABCD"])
        pg.screenshot(path=f"{OUT}/{t}-codigo.png")
        check(f"{t}: 0 erros na consola", not errs, errs[:2]); ctx.close()

    # ---------- a enviar ----------
    ctx, st, pg, errs = abrir(b, "tel412")
    pg.evaluate("FP.api.login = function () { return new Promise(function () {}); }; 0")
    pg.fill("[data-fp=login-email]", "a@b.pt"); pg.fill("[data-fp=login-pass]", "errada"); pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(300)
    pg.click("[data-fp=tab-criar]")
    check("a entrar…: botão ocupado, campos só de leitura, separadores parados", pg.inner_text(".lg-go:visible") == "A entrar…" and pg.get_attribute("[data-fp=login-submit]", "aria-busy") == "true" and pg.evaluate("document.querySelector('[data-fp=login-email]').readOnly") and selected(pg) == ["tab-entrar"])
    ctx.close()

    # ---------- sem sessão: só há a Entrada ----------
    ESPIA = """(function(){window.__fora=[];new MutationObserver(function(){var v=document.getElementById('view');if(v)[].forEach.call(v.children,function(c){if(!c.classList.contains('lg'))window.__fora.push(c.className)});
      [].forEach.call(document.querySelectorAll('.fp-top,.fp-bnav'),function(n){if(!n.hidden&&n.getBoundingClientRect().height)window.__fora.push(n.className)})}).observe(document,{childList:true,subtree:true})})();"""
    ROTAS = ("#/", "#/settings", "#/library", "#/search?search=x", "#/servico/netflix", "#/detail/movie/tt0133093", "#/addons", "#/perfis", "#/transferencias", "#/trailers", "#/nao-existe")
    def nova(prof, auth=False, st=None, ini=None):
        ctx, st = new_ctx(b, prof, native=False, st=st)
        ctx.add_init_script(ESPIA)
        if auth: ctx.add_init_script("if(!localStorage.getItem('fp.t')){localStorage.setItem('fp.t','1');localStorage.setItem('fp.auth2',JSON.stringify({key:'fake-auth-key',email:'dono@exemplo.test'}))}")
        if ini: ctx.add_init_script(ini)
        pg = ctx.new_page(); errs = []; collect_errors(pg, errs); return ctx, st, pg, errs
    ev = lambda pg: pg.evaluate("[location.hash, !!document.querySelector('#view > .lg'), window.__fora.slice(0,3)]")
    for prof in ("phone", "mac"):
        for rota in ROTAS:
            ctx, st, pg, errs = nova(prof); pg.goto(f"{BASE}/ui/index.html{rota}"); pg.wait_for_selector("#view > .lg", timeout=25000); pg.wait_for_timeout(500)
            check(f"{prof} sem sessão {rota}: abre na Entrada, sem mostrar nada da app antes", ev(pg) == ["#/login", True, []] and not errs, [ev(pg), errs[:1]]); ctx.close()
        # ligação direta: entra e vai ter onde pediu
        ctx, st, pg, errs = nova(prof); pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=login-email]", timeout=25000)
        pg.fill("[data-fp=login-email]", "autorizado@exemplo.test"); pg.fill("[data-fp=login-pass]", "palavra-passe-1")
        pg.evaluate("FP.api.login = FP.api.register; 0"); pg.click("[data-fp=login-submit]"); pg.wait_for_selector("[data-fp=set-logout]", timeout=20000)
        check(f"{prof}: depois de entrar volta ao endereço pedido", pg.evaluate("location.hash") == "#/settings", pg.evaluate("location.hash"))
        # terminar sessão: fica na Entrada, o Voltar não sai dela e o próximo a entrar começa no Início
        pg.click("[data-fp=set-logout]"); pg.wait_for_selector("#view > .lg"); pg.fill("[data-fp=login-email]", "a@b.pt")
        pg.go_back(); pg.wait_for_timeout(600)
        check(f"{prof}: depois de sair, o Voltar não mostra a app e não apaga o que se escreveu", pg.evaluate("location.hash") == "#/login" and pg.locator("#view > .lg").count() == 1 and pg.input_value("[data-fp=login-email]") == "a@b.pt", pg.evaluate("location.hash"))
        check(f"{prof}: «Voltar» da app na Entrada ({'não faz nada' if prof == 'mac' else 'fecha a app, sem andar pelo histórico'})", pg.evaluate("window.gfBack()") == (True if prof == "mac" else False))
        pg.fill("[data-fp=login-email]", "autorizado@exemplo.test"); pg.fill("[data-fp=login-pass]", "palavra-passe-1"); pg.evaluate("FP.api.login = FP.api.register; 0"); pg.click("[data-fp=login-submit]"); pg.wait_for_timeout(2000)
        check(f"{prof}: depois de uma sessão terminada entra-se pelo princípio (perfis e Início), não pelo ecrã de antes", pg.evaluate("location.hash") in ("#/", "", "#/perfis") and pg.evaluate("FP.profiles.after") in ("", "#/", None) and pg.locator("#view > .lg").count() == 0, pg.evaluate("location.hash")); ctx.close()
        # com sessão: nunca passa pela Entrada, com ou sem rede
        for nome, url in (("ligação direta", "#/settings"), ("sem rede (cópia da app)", "?gfoff=1#/")):
            ctx, st, pg, errs = nova(prof, auth=True)
            if "gfoff" in url: ctx.route("https://**/*", lambda r: r.abort())
            pg.goto(f"{BASE}/ui/index.html{url}"); pg.wait_for_timeout(2500)
            h = pg.evaluate("location.hash")
            check(f"{prof} com sessão, {nome}: não vai à Entrada", pg.locator("#view > .lg").count() == 0 and h == ("#/transferencias" if "gfoff" in url else "#/settings"), h); ctx.close()
    ctx, st, pg, errs = nova("phone"); pg.goto(f"{BASE}/ui/index.html?gfoff=1#/"); pg.wait_for_selector("#view > .lg", timeout=25000)
    check("sem sessão e sem rede: Entrada", ev(pg)[0] == "#/login"); ctx.close()
    # sessão recusada pelo servidor (bloqueada pelo dono ou terminada noutro aparelho)
    ctx, st, pg, errs = nova("phone", auth=True)
    def recusa(route):
        if route.request.method == "OPTIONS": return route.fallback()
        route.fulfill(status=200, headers={**mocks.CORS, "content-type": "application/json"}, body='{"error":{"message":"sessão","code":1}}')
    ctx.route("**/api/datastore*", recusa); ctx.route("**/api/getUser*", recusa); ctx.route("**/api/profile*", recusa)
    pg.goto(f"{BASE}/ui/index.html#/"); pg.wait_for_selector("#view > .lg", timeout=25000); pg.wait_for_timeout(800)
    check("sessão recusada: vai para a Entrada e a sessão guardada é apagada", pg.evaluate("location.hash") == "#/login" and pg.evaluate("localStorage.getItem('fp.auth2')") is None); ctx.close()

    # ---------- tamanhos ----------
    for t, (w, h, ua, touch, forma) in SIZES.items():
        ctx, st, pg, errs = abrir(b, t)
        cls = pg.get_attribute("main.lg", "class")
        got = "split" if "is-split" in cls else "tall" if "is-tall" in cls else "col"
        check(f"{t}: forma «{forma}»", got == forma, cls)
        for tab in ("entrar", "criar", "convite"):
            pg.click(f"[data-fp=tab-{tab}]"); pg.wait_for_timeout(120)
            m = pg.evaluate("""()=>({sx:document.documentElement.scrollWidth-innerWidth,
              fora:[].filter.call(document.querySelectorAll('.lg-panel button, .lg-panel input, .lg-gr, .lg-tab'),function(e){var r=e.getBoundingClientRect();return r.width&&(r.left<-0.5||r.right>innerWidth+0.5)}).length,
              peq:[].filter.call(document.querySelectorAll('.lg input, .lg button'),function(e){var r=e.getBoundingClientRect();return r.width&&(r.height<43.5||r.width<43.5)}).map(function(e){return e.getAttribute('data-fp')})})""")
            check(f"{t} {tab}: sem rolagem lateral, nada cortado" + (", alvos >= 44" if touch else ""), m["sx"] <= 0 and not m["fora"] and (not touch or not m["peq"]), m)
            partidas = pg.evaluate("[].filter.call(document.querySelectorAll('.lg-tab'),function(e){var r=document.createRange(),n=e.firstChild,i=0,ruim=false;n.textContent.split(' ').forEach(function(w){r.setStart(n,i);r.setEnd(n,i+w.length);if(r.getClientRects().length>1)ruim=true;i+=w.length+1});return ruim}).map(function(e){return e.textContent})")
            check(f"{t} {tab}: nenhuma palavra dos separadores partida ao meio", not partidas, partidas)
            pg.screenshot(path=f"{OUT}/{t}-{tab}.png")
        check(f"{t}: 0 erros na consola", not errs, errs[:2]); ctx.close()

    # ---------- teclado aberto: a janela perde altura (app Android) ----------
    for t, h2 in (("tel360", 420), ("tel412", 540), ("tablet", 760), ("tel-deitado", 200)):
        ctx, st, pg, errs = abrir(b, t)
        w, h = SIZES[t][0], SIZES[t][1]; antes = pg.get_attribute("main.lg", "class")
        for tab, campo, go in (("entrar", "login-pass", "login-submit"), ("convite", "login-code", "code-submit"), ("criar", "reg-conf", "reg-submit")):
            pg.set_viewport_size({"width": w, "height": h}); pg.wait_for_timeout(150); pg.evaluate("document.activeElement.blur();scrollTo(0,0)")
            pg.click(f"[data-fp=tab-{tab}]"); pg.focus(f"[data-fp={campo}]"); pg.set_viewport_size({"width": w, "height": h2}); pg.wait_for_timeout(450)
            cls = pg.get_attribute("main.lg", "class")
            check(f"{t} teclado aberto, {tab}: o campo à vista" + ("" if t == "tel-deitado" else " e o botão principal também"), "is-kb" in cls and inside(pg, f"[data-fp={campo}]") and (t == "tel-deitado" or inside(pg, f"[data-fp={go}]")), [cls, pg.evaluate("s=>[document.querySelector(s).getBoundingClientRect().bottom,innerHeight]", f"[data-fp={go}]")])
            check(f"{t} teclado aberto, {tab}: a forma do ecrã não muda", ("is-split" in cls) == ("is-split" in antes) and ("is-tall" in cls) == ("is-tall" in antes), cls)
            pg.screenshot(path=f"{OUT}/{t}-teclado-{tab}.png")
        ctx.close()
    # teclado que tapa sem encolher a página (visualViewport)
    ctx, st, pg, errs = abrir(b, "tel412", init="(function(){var vv=window.visualViewport;window.__kb=0;Object.defineProperty(vv,'height',{configurable:true,get:function(){return innerHeight-window.__kb}})})()")
    pg.focus("[data-fp=login-pass]"); pg.evaluate("window.__kb=380;visualViewport.dispatchEvent(new Event('resize'))"); pg.wait_for_timeout(300)
    check("teclado por cima da página: campo e botão acima dele", inside(pg, "[data-fp=login-pass]") and inside(pg, "[data-fp=login-submit]"), pg.evaluate("[document.querySelector('[data-fp=login-submit]').getBoundingClientRect().bottom,visualViewport.height]"))
    ctx.close()

    # ---------- imagem clara: o nome continua legível ----------
    for t in ("tel360", "tel412", "tablet", "tel-deitado", "mac1280", "mac1440", "windows-min"):
        ctx, st, pg, errs = abrir(b, t, route=branco)
        pg.wait_for_selector(".lg-photo.is-ready", timeout=8000); pg.wait_for_timeout(600)
        boxes = pg.evaluate("['.lg .fp-ini-wm-a','.lg .fp-ini-wm-b','.lg-line'].map(function(s){var r=document.querySelector(s).getBoundingClientRect();return [r.left,r.top,r.width,r.height]})")
        pg.add_style_tag(content=".lg-brand{visibility:hidden}"); pg.wait_for_timeout(100)
        im = Image.open(io.BytesIO(pg.screenshot())).convert("RGB"); out = []
        for (x, y, bw, bh), cor, minimo in zip(boxes, ((255, 255, 255), (242, 67, 77), (222, 222, 224)), (3, 3, 4.5)):
            reg = im.crop((int(x), int(y), int(x + bw), int(y + bh)))
            pior = max((reg.getpixel((i, j)) for i in range(0, reg.width, 3) for j in range(0, reg.height, 3)), key=lum)
            out.append((round(contraste(cor, pior), 1), minimo))
        check(f"{t}: contraste sobre imagem branca (Frame, Play, linha)", all(c >= m for c, m in out), out)
        ctx.close()

    # ---------- sem rede e sem saltos ----------
    for t in ("tel412", "mac1440"):
        ctx, st, pg, errs = abrir(b, t, route=sem_rede); pg.wait_for_timeout(500)
        a = pg.evaluate("(()=>{var r=document.querySelector('.lg-own').getBoundingClientRect();return [r.width,r.height]})()")
        y0 = pg.evaluate("document.querySelector('.lg-tabs').getBoundingClientRect().top")
        check(f"{t} sem rede: ilustração própria no lugar da imagem", pg.locator(".lg-photo").count() == 0 and pg.evaluate("document.querySelector('.lg-own').naturalWidth") > 0 and a[0] > 200 and a[1] >= 250, a)
        pg.screenshot(path=f"{OUT}/{t}-sem-rede.png"); ctx.close()
        ctx, st, pg, errs = abrir(b, t, route=branco); pg.wait_for_selector(".lg-photo.is-ready", timeout=8000)
        y1 = pg.evaluate("document.querySelector('.lg-tabs').getBoundingClientRect().top")
        check(f"{t}: com e sem imagem os campos ficam no mesmo sítio", abs(y0 - y1) < 0.5, [y0, y1]); ctx.close()

    # ---------- 5 línguas, no telemóvel mais estreito ----------
    for lang, nomes in (("pt", "Entrar"), ("en", "Invite code"), ("es", "Código de invitación"), ("fr", "Code d’invitation"), ("de", "Einladungscode")):
        ctx, st, pg, errs = abrir(b, "tel360", lang=lang)
        txt = pg.inner_text(".lg-tabs")
        for tab in ("entrar", "criar", "convite"):
            pg.click(f"[data-fp=tab-{tab}]")
            m = pg.evaluate("()=>[document.documentElement.scrollWidth-innerWidth,[].filter.call(document.querySelectorAll('.lg-tab,.lg-go,.lg-link,.lg-paste'),function(e){var r=e.getBoundingClientRect();return r.width&&(r.right>innerWidth-8||e.scrollWidth>e.clientWidth+1)}).length]")
            check(f"{lang} {tab}: traduzido e sem transbordos a 360 px", nomes in txt and m == [0, 0] or (nomes in txt and m[0] <= 0 and not m[1]), [txt, m])
            partidas = pg.evaluate("[].filter.call(document.querySelectorAll('.lg-tab'),function(e){var r=document.createRange(),n=e.firstChild,i=0,ruim=false;n.textContent.split(' ').forEach(function(w){r.setStart(n,i);r.setEnd(n,i+w.length);if(r.getClientRects().length>1)ruim=true;i+=w.length+1});return ruim}).map(function(e){return e.textContent})")
            check(f"{lang} {tab}: palavras inteiras nos separadores", not partidas, partidas)
            pg.screenshot(path=f"{OUT}/{lang}-{tab}.png")
        ctx.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
