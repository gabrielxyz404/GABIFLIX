"""Perfis (como a Netflix), telemóvel 412 e Mac 1280, servidor de contas simulado (mocks.py, só dados inventados).
Confere: «Quem está a ver?» sempre ao abrir (sem botão de adicionar), conta sem perfis -> «Criar o primeiro perfil»; escolher um perfil abre a Início com a biblioteca DELE
(listas isoladas, nunca a biblioteca antiga sem perfil) e a língua da app dele; ☰ com o avatar e o nome do perfil em uso, a fila dos outros e a troca na hora;
Definições > Perfis (N de 5): adicionar até 5, editar, apagar com confirmação (apagar o perfil em uso volta ao ecrã dos perfis); nada de erros na consola.
GRAVA CAPTURAS em SHOTS. Uso: ENGINE=chromium|webkit SHOTS=dir BASE=http://localhost:8099 python3 perfis.py"""
import os, sys
from playwright.sync_api import sync_playwright
import mocks
from common import collect_errors, PROFILES as DEV
ENGINE = os.environ.get("ENGINE", "chromium"); SHOTS = os.environ.get("SHOTS", "/tmp/out/perfis"); BASE = os.environ.get("BASE", "http://localhost:8099")
os.makedirs(SHOTS, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
fails = []
def ok(c, m):
    print(("OK   " if c else "FALHA ") + m, flush=True)
    if not c: fails.append(m)
def P(i, n, a, **k): return dict({"id": i, "name": n, "avatar": a, "appLang": "auto", "audioLang": "", "subLang": "pt", "created": "2026-12-01T00:00:00.000Z"}, **k)
def novo(b, dev, perfis, **kw):
    ctx = b.new_context(**dict(DEV[dev], locale="pt-PT", service_workers="block")); st = mocks.State(); st.profiles = perfis; st.libs = {}; st.profile_calls = []
    mocks.install(ctx, st, perfil=None, **kw); ctx.add_init_script(AUTH); return ctx, st
def hash_(pg): return pg.evaluate("location.hash")
def espera(pg, js, t=8000): pg.wait_for_function(js, timeout=t)

with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for dev, tag in (("phone", "tel412"), ("mac", "mac1280")):
        three = [P("p1", "Gabriel", "a1"), P("p2", "Namorada", "a2", appLang="en"), P("p3", "Convidado", "a3")]
        ctx, st = novo(b, dev, three); errs = []; pg = ctx.new_page(); collect_errors(pg, errs)
        st.libs["p2"] = []   # a Namorada começa do zero; o Gabriel (p1) tem a biblioteca de teste
        pg.goto(BASE + "/ui/index.html#/"); espera(pg, "document.querySelectorAll('.fp-pf-card').length===3")
        ok(hash_(pg) == "#/perfis", f"{tag}: abre em «Quem está a ver?» (com sessão e sem perfil escolhido)")
        ok(pg.inner_text(".fp-pf-h").strip() == "Quem está a ver?" and pg.locator(".fp-pf-card").count() == 3, f"{tag}: título e 3 perfis")
        ok(pg.locator(".fp-pf-card .fp-pf-name").all_inner_texts() == ["Gabriel", "Namorada", "Convidado"], f"{tag}: nomes certos")
        ok(not pg.evaluate("/adicionar|\\+/i.test(document.querySelector('.fp-pf-box').innerText)"), f"{tag}: sem botão «Adicionar» neste ecrã")
        ok(pg.is_hidden(".fp-top") and pg.is_hidden(".fp-bnav"), f"{tag}: sem barras de navegação por cima")
        pg.screenshot(path=f"{SHOTS}/{tag}-quem-esta-a-ver.png")
        pg.goto(BASE + "/ui/index.html#/settings"); espera(pg, "document.querySelectorAll('.fp-pf-card').length===3")
        ok(hash_(pg) == "#/perfis", f"{tag}: uma ligação direta (Definições) também passa primeiro pelos perfis")
        pg.click("[data-fp=pf-p1]"); espera(pg, "location.hash==='#/settings'")
        ok(hash_(pg) == "#/settings", f"{tag}: escolher o perfil leva ao sítio pedido")
        # Início do Gabriel: tem biblioteca; menu ☰
        pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector(".fp-top-menu:visible, .fp-ini-menubtn:visible", timeout=20000); pg.wait_for_timeout(1500)
        ok(hash_(pg) in ("#/", ""), f"{tag}: na mesma janela o perfil mantém-se ao recarregar")
        pg.click(".fp-top-menu:visible, .fp-ini-menubtn:visible"); pg.wait_for_selector("[data-fp=menu-profile]", timeout=5000); pg.wait_for_timeout(500)
        ok(pg.inner_text(".fp-mv-a-name").strip() == "Gabriel" and "tester@example.com" in pg.inner_text(".fp-mv-a-mail"), f"{tag}: ☰ mostra o nome do perfil e o e-mail pequeno por baixo")
        ok(pg.locator(".fp-menu-avatar.is-prof .fp-pf-av").count() == 1, f"{tag}: ☰ mostra o avatar do perfil")
        n1 = pg.inner_text(".fp-mv-chips")
        ok(pg.is_hidden("[data-fp=menu-others]"), f"{tag}: a fila dos outros perfis começa fechada")
        pg.screenshot(path=f"{SHOTS}/{tag}-menu.png")
        pg.click("[data-fp=menu-profile]"); pg.wait_for_timeout(300)
        ok(pg.locator("[data-fp=menu-others] .fp-mv-o").count() == 2 and pg.is_visible("[data-fp=menu-others]"), f"{tag}: tocar no avatar abre a fila com os outros 2 perfis")
        pg.screenshot(path=f"{SHOTS}/{tag}-menu-fila.png")
        pg.click("[data-fp=menu-o-p2]"); espera(pg, "document.documentElement.lang==='en-GB'", 8000); pg.wait_for_timeout(800)
        ok(pg.evaluate("document.documentElement.lang") == "en-GB", f"{tag}: trocar de perfil aplica logo a língua da app dele")
        pg.click(".fp-top-menu:visible, .fp-ini-menubtn:visible"); pg.wait_for_selector("[data-fp=menu-profile]"); pg.wait_for_timeout(400)
        ok(pg.inner_text(".fp-mv-a-name").strip() == "Namorada", f"{tag}: o menu passa a mostrar o perfil novo")
        n2 = pg.inner_text(".fp-mv-chips")
        ok(n1 != n2 and n2.replace("\n", " ").split()[0] == "0", f"{tag}: «a continuar»/«em Mais tarde» são do perfil (Gabriel {n1!r} x Namorada {n2!r})")
        ok(getattr(st, "legacy_hits", 0) == 0, f"{tag}: nunca se tocou na biblioteca antiga (sem perfil)")
        pg.keyboard.press("Escape")
        # Definições > Perfis
        pg.goto(BASE + "/ui/index.html#/settings"); pg.wait_for_selector("[data-fp=tab-perfis]", timeout=10000)
        ok("(3 of 5)" in pg.inner_text("[data-fp=tab-perfis]") or "3 of 5" in pg.inner_text("[data-fp=tab-perfis]"), f"{tag}: separador «Profiles (3 of 5)» (a app está em inglês neste perfil)")
        pg.click("[data-fp=pf-p1]") if False else None
        # voltar ao Gabriel (pt) para as Definições em português
        pg.evaluate("FP.profiles.select('p1')"); pg.wait_for_timeout(800)
        pg.goto(BASE + "/ui/index.html#/settings?sec=perfis"); pg.wait_for_selector("[data-fp=set-perfis] .fp-pfs-row", timeout=10000)
        ok("3 de 5" in pg.inner_text("[data-fp=tab-perfis]"), f"{tag}: «Perfis (3 de 5)»")
        ok("Em uso" in pg.inner_text("[data-fp=perfil-p1]"), f"{tag}: o perfil em uso diz «Em uso»")
        pg.screenshot(path=f"{SHOTS}/{tag}-definicoes-perfis.png")
        pg.click("[data-fp=perfil-novo]"); pg.wait_for_selector("[data-fp=pf-name]"); pg.fill("[data-fp=pf-name]", "Visita"); pg.click("[data-fp=pf-pick-avatar]"); pg.wait_for_selector("[data-fp=pf-avatars]")
        ok(pg.locator(".fp-pf-avbtn").count() == 12, f"{tag}: a folha tem 12 avatares")
        pg.screenshot(path=f"{SHOTS}/{tag}-avatares.png")
        pg.click("[data-fp=avatar-a9]"); pg.click("[data-fp=pf-save]"); pg.wait_for_selector("[data-fp=perfil-p5]" if False else "[data-fp=set-perfis] .fp-pfs-row:nth-child(4)", timeout=8000); pg.wait_for_timeout(300)
        ok(len(st.profiles) == 4 and st.profiles[3]["avatar"] == "a9" and st.profiles[3]["name"] == "Visita", f"{tag}: criou o 4.º perfil com o avatar escolhido")
        pg.click("[data-fp=perfil-novo]"); pg.fill("[data-fp=pf-name]", "Quinto"); pg.click("[data-fp=pf-save]"); pg.wait_for_timeout(800)
        ok(len(st.profiles) == 5 and pg.locator("[data-fp=perfil-novo]").count() == 0, f"{tag}: no 5.º perfil desaparece «Adicionar perfil»")
        ok("5 de 5" in pg.inner_text("[data-fp=tab-perfis]"), f"{tag}: «Perfis (5 de 5)»")
        # editar
        pg.click("[data-fp=perfil-p3]"); pg.wait_for_selector("[data-fp=pf-name]"); pg.fill("[data-fp=pf-name]", "Amigo"); pg.click("[data-fp=pf-app-de]"); pg.click("[data-fp=pf-audio-de]"); pg.click("[data-fp=pf-subs-none]")
        pg.screenshot(path=f"{SHOTS}/{tag}-editar-perfil.png")
        pg.click("[data-fp=pf-save]"); pg.wait_for_timeout(800)
        e = [x for x in st.profiles if x["id"] == "p3"][0]
        ok((e["name"], e["appLang"], e["audioLang"], e["subLang"]) == ("Amigo", "de", "de", ""), f"{tag}: editar guarda nome e línguas ({e['name']}, {e['appLang']}, {e['audioLang']!r}, {e['subLang']!r})")
        ok(pg.evaluate("document.documentElement.lang") == "pt-PT", f"{tag}: editar outro perfil não muda a língua do perfil em uso")
        # apagar com confirmação (Cancelar não apaga)
        pg.click("[data-fp=perfil-p3]"); pg.click("[data-fp=pf-delete]"); pg.wait_for_selector("[data-fp=pf-confirm-delete]")
        ok("Apagar o perfil Amigo? A lista e o histórico deste perfil perdem-se." in pg.inner_text("[data-fp=pf-confirm-delete]"), f"{tag}: pede confirmação com o texto certo")
        pg.screenshot(path=f"{SHOTS}/{tag}-confirmar-apagar.png")
        pg.click("[data-fp=confirm-cancel]"); pg.wait_for_timeout(300)
        ok(len(st.profiles) == 5, f"{tag}: Cancelar não apaga")
        pg.click("[data-fp=pf-delete]"); pg.click("[data-fp=confirm-ok]"); pg.wait_for_timeout(800)
        ok(len(st.profiles) == 4 and "p3" not in [x["id"] for x in st.profiles], f"{tag}: Apagar apaga o perfil")
        # apagar o perfil em uso volta ao ecrã dos perfis
        pg.click("[data-fp=perfil-p1]"); pg.click("[data-fp=pf-delete]"); pg.click("[data-fp=confirm-ok]"); espera(pg, "location.hash==='#/perfis'")
        ok(hash_(pg) == "#/perfis" and pg.locator(".fp-pf-card").count() == 3, f"{tag}: apagar o perfil em uso leva ao ecrã dos perfis")
        ok(not errs, f"{tag}: sem erros na consola {errs[:2]}")
        ctx.close()
        # Definições > «Língua do áudio preferida»: grava no perfil em uso (só o áudio), mostra o dele, e se falhar volta ao antigo com erro
        ctx, st = novo(b, dev, [P("p1", "Gabriel", "a1", audioLang="de", subLang="en")]); errs = []; pg = ctx.new_page(); collect_errors(pg, errs)
        pg.goto(BASE + "/ui/index.html#/"); pg.click("[data-fp=pf-p1]"); pg.wait_for_timeout(1000)
        pg.evaluate("FP.settings.set('audioLang','it')")   # valor velho neste aparelho: vale o do perfil
        pg.goto(BASE + "/ui/index.html#/settings?sec=interface"); pg.wait_for_selector("[data-fp=audio-de]", timeout=10000)
        marcado = "document.querySelector('[data-fp=set-audioLang] .is-on').dataset.v"
        ok(pg.evaluate(marcado) == "de", f"{tag}: a opção mostra a língua do perfil")
        pg.click("[data-fp=audio-fr]"); pg.wait_for_timeout(700)
        b0 = (getattr(st, "profile_bodies", None) or [{}])[-1]
        ok(st.profiles[0]["audioLang"] == "fr" and pg.evaluate("FP.profiles.current().audioLang") == "fr" and pg.evaluate(marcado) == "fr", f"{tag}: grava no perfil e vale logo")
        ok(sorted(k for k in b0 if k not in ("authKey", "type")) == ["audioLang", "id"] and (st.profiles[0]["name"], st.profiles[0]["subLang"]) == ("Gabriel", "en"), f"{tag}: só vai o áudio; o resto do perfil fica {sorted(b0)}")
        st.profile_down = True
        pg.click("[data-fp=audio-es]"); pg.wait_for_selector(".fp-toast.is-error", timeout=8000)
        ok(pg.evaluate("FP.profiles.current().audioLang") == "fr" and pg.evaluate(marcado) == "fr" and pg.evaluate("FP.settings.get('audioLang')") == "fr" and st.profiles[0]["audioLang"] == "fr", f"{tag}: falhou a gravar: erro e fica o valor antigo")
        ok(not [e for e in errs if "500" not in e], f"{tag}: sem erros na consola {errs[:2]}")
        ctx.close()
        # conta sem perfis: criar o primeiro
        ctx, st = novo(b, dev, []); errs = []; pg = ctx.new_page(); collect_errors(pg, errs)
        pg.goto(BASE + "/ui/index.html#/"); pg.wait_for_selector("[data-fp=pf-create]", timeout=15000)
        ok(pg.inner_text(".fp-pf-h").strip() == "Cria o primeiro perfil" and pg.locator(".fp-pf-card").count() == 0, f"{tag}: conta sem perfis mostra só «Criar o primeiro perfil»")
        pg.screenshot(path=f"{SHOTS}/{tag}-primeiro-perfil.png")
        pg.click("[data-fp=pf-create]"); pg.wait_for_timeout(300)
        ok(pg.is_visible(".fp-pf-err") and len(st.profiles) == 0, f"{tag}: sem nome não cria")
        pg.fill("[data-fp=pf-name]", "Gabriel"); pg.click("[data-fp=pf-pick-avatar]"); pg.click("[data-fp=avatar-a5]"); pg.click("[data-fp=pf-create]"); pg.wait_for_timeout(1500)
        ok(len(st.profiles) == 1 and st.profiles[0]["avatar"] == "a5" and hash_(pg) in ("#/", ""), f"{tag}: cria o primeiro perfil e entra na Início")
        ok(getattr(st, "legacy_hits", 0) == 0, f"{tag}: biblioteca sempre pedida com o perfil")
        ok(not errs, f"{tag}: sem erros na consola {errs[:2]}")
        ctx.close()
    b.close()
print("FALHAS:", len(fails)); sys.exit(1 if fails else 0)
