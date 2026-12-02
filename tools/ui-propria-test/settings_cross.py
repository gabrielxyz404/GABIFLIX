"""Provas cruzadas das Definições: cada opção escrita na UI nova é lida pela app atual e vice-versa (mesmo localStorage profile.settings que o stremio-core usa).
Uso: [ENGINE=chromium|webkit] [PROFS=browser,mac,phone] python3 settings_cross.py   (sai com 1 se alguma opção falhar)"""
import os, sys, json
from playwright.sync_api import sync_playwright
from common import *
import estados

PROFS = os.environ.get("PROFS", "browser,mac,phone").split(","); ENGINE = os.environ.get("ENGINE", "chromium")
OUT = os.environ.get("SHOTS", "/tmp/claude-0/cross"); os.makedirs(OUT, exist_ok=True)
fails = []; oks = 0
def ok(c, name, info=""):
    global oks
    if c: oks += 1; print("OK   ", name, info)
    else: fails.append(name); print("FALHA", name, info)

# ----- ajudantes da app atual (Stremio Web): procura o controlo pelo texto da etiqueta -----
OLD_JS = """
window.__row = function (label) {
  var els = [].slice.call(document.querySelectorAll('*')).filter(function (e) { return e.children.length == 0 && e.textContent.trim() === label; });
  for (var i = 0; i < els.length; i++) { var c = els[i]; for (var j = 0; j < 6 && c; j++) { c = c.parentElement; if (!c) break; var k = c.querySelector('[class*=toggle-container],.multiselect,.color-input'); if (k) return k; } }
  return null; };
window.__read = function (label) { var k = window.__row(label); if (!k) return null;
  if (/toggle-container/.test(k.className)) return k.classList.contains('checked'); return k.innerText.trim(); };
window.__tog = function (label) { var k = window.__row(label); k.click(); };
window.__opts = function (label) { [].slice.call(document.querySelectorAll('[data-xrow]')).forEach(function (e) { e.removeAttribute('data-xrow'); }); var k = window.__row(label); k.setAttribute('data-xrow', '1'); return null; };
window.__menuopts = function () { return [].slice.call(document.querySelectorAll('[class*=multiselect-menu] [class*=option]')).map(function (e) { return e.innerText.trim(); }); };
window.__pick = function (opt) { var e = [].slice.call(document.querySelectorAll('[class*=multiselect-menu] [class*=option]')).filter(function (x) { return x.innerText.trim() === opt; })[0]; if (!e) return false; e.click(); return true; };
"""
def settings(pg): return pg.evaluate("(JSON.parse(localStorage.getItem('profile')||'{}').settings)||{}")
def old_page(ctx, st):
    pg = ctx.new_page(); pg.goto(BASE + "/index.html?ui=off#/settings"); pg.wait_for_selector("[class*=toggle-container]", timeout=30000); pg.wait_for_timeout(2500); pg.evaluate(OLD_JS); return pg
def new_page(ctx, sec):
    pg = ctx.new_page(); pg.goto(BASE + "/ui/index.html#/settings"); pg.wait_for_selector(".fp-sa-tab", timeout=20000); pg.wait_for_timeout(800); pg.click(f"[data-fp=tab-{sec}]"); pg.wait_for_timeout(300); return pg
def new_opts(pg, k): return pg.evaluate("k=>[...document.querySelector('[data-fp=set-'+k+'] ').options].map(o=>o.textContent)", k)

# (chave, rótulo, tipo, valor escrito na UI nova, texto que a app atual mostra) — escritos na UI nova
def cases(prof):
    ext = {"mac": ("iina", "IINA"), "phone": ("mxplayer", "MX Player"), "browser": (None, None)}[prof]
    return [
        ("interfaceScale", "Zoom da interface", "seg", 125, None), ("hideSpoilers", "Desfocar a imagem de episódios não vistos", "toggle", True, True),
        ("gamepadSupport", "Ativar suporte para comandos de jogo", "toggle", True, True),
        ("subtitlesLanguage", "Idioma predefinido das legendas", "select", "fre", "Français"), ("subtitlesSize", "Tamanho predefinido das legendas", "select", 150, "150%"),
        ("assSubtitlesStyling", "Legendas ASS", "toggle", True, True), ("audioLanguage", "Faixa de áudio predefinida", "select", "spa", "Español"),
        ("surroundSound", "Som surround", "toggle", True, True),
        ("seekTimeDuration", "As teclas de seta avançam/retrocedem no tempo", "select", 20000, "20 segundos"),
        ("seekShortTimeDuration", "As teclas de seta avançam/retrocedem no tempo quando a tecla Shift é premida", "select", 5000, "5 segundos"),
        ("bingeWatching", "Reproduzir o próximo episódio automaticamente", "toggle", False, False),
        ("nextVideoNotificationDuration", "Duração do pop-up do próximo vídeo", "select", 60000, "60 segundos")] + ([("playerType", "Reproduzir num leitor externo", "select", ext[0], ext[1])] if ext[0] else [])
def new_set(pg, k, kind, v):
    sel = f"[data-fp=set-{k}]"
    if kind == "toggle":
        if (pg.get_attribute(sel, "aria-checked") == "true") != v: pg.click(sel)
    elif kind == "seg": pg.click(f"{sel} [data-v='{v}']")
    else: pg.select_option(sel, "" if v is None else str(v))
def section_of(k): return "interface" if k in ("interfaceLanguage", "interfaceScale", "hideSpoilers", "gamepadSupport") else "leitor"

def run(prof):
    print(f"=== {ENGINE} / {prof}")
    with sync_playwright() as p:
        b = getattr(p, ENGINE).launch(); ctx, st = new_ctx(b, prof, native=(prof != "browser")); ctx.add_init_script(estados.AUTH)
        estados.old_login(ctx.new_page(), st)
        cs = cases(prof)
        # ---- 1) UI nova escreve -> lê-se em profile.settings e a app atual mostra o mesmo ----
        for sec in ("interface", "leitor"):
            pg = new_page(ctx, sec)
            for k, label, kind, v, shown in cs:
                if section_of(k) == sec:
                    if sec == "leitor": pg.click("[data-fp=tab-leitor]")
                    new_set(pg, k, kind, v)
            if sec == "leitor":   # cores: uma predefinida e uma personalizada
                pg.click("[data-fp=set-subtitlesBackgroundColor] [data-v='#000000FF']")
                pg.click("[data-fp=set-subtitlesOutlineColor] [data-v='#FF0000']")
                pg.click("[data-fp=set-subtitlesTextColor-custom]"); pg.fill("[data-fp=set-subtitlesTextColor-pick]", "#ff00ff"); pg.fill("[data-fp=set-subtitlesTextColor-alpha]", "128")
            pg.wait_for_timeout(300)
            if sec == "leitor": pg.screenshot(path=f"{OUT}/{ENGINE}-{prof}-nova-leitor.png")
            pg.close()
        pg = new_page(ctx, "conta"); s = settings(pg); pg.close()
        for k, label, kind, v, shown in cs: ok(s.get(k) == v, f"nova->gravado {k}", f"= {s.get(k)!r}")
        ok(s.get("subtitlesBackgroundColor") == "#000000FF", "nova->gravado subtitlesBackgroundColor", s.get("subtitlesBackgroundColor"))
        ok(s.get("subtitlesOutlineColor") == "#FF0000", "nova->gravado subtitlesOutlineColor", s.get("subtitlesOutlineColor"))
        ok(s.get("subtitlesTextColor") == "#ff00ff80", "nova->gravado subtitlesTextColor (personalizada)", s.get("subtitlesTextColor"))
        op = old_page(ctx, st)
        for k, label, kind, v, shown in cs:
            if k == "interfaceScale": continue
            got = op.evaluate("l=>window.__read(l)", label); ok(got == shown, f"atual mostra {k}", f"{got!r} (esperado {shown!r})")
        z = op.evaluate("getComputedStyle(document.documentElement).getPropertyValue('--interface-scale')"); ok(z.strip() == "1.25", "atual aplica o zoom da nova (--interface-scale)", z)
        s2 = settings(op); ok(all(s2.get(k) == s.get(k) for k in s if k not in ("interfaceLanguage",)), "a app atual não alterou nenhum valor ao abrir", json.dumps({k: s2.get(k) for k in s if s2.get(k) != s.get(k)}))
        # listas iguais: etiquetas das opções de cada seletor (app atual x UI nova)
        for k, label, kind, v, shown in cs + [("interfaceLanguage", "Idioma", "select", None, None)]:
            if kind != "select": continue
            op.close(); op = old_page(ctx, st)
            op.evaluate("l=>window.__opts(l)", label); op.click("[data-xrow]"); op.wait_for_timeout(500); old = op.evaluate("window.__menuopts()")
            np_ = new_page(ctx, section_of(k)); new = new_opts(np_, k); np_.close()
            if k == "playerType": old = [x for x in old]
            ok(old == new, f"lista de opções igual {k}", f"{len(old)} / {len(new)}" + ("" if old == new else f" dif: {[x for x in old if x not in new][:3]} {[x for x in new if x not in old][:3]}"))
        op.close()
        # ---- 2) a app atual escreve -> a UI nova mostra o mesmo ----
        op = old_page(ctx, st)
        op.evaluate("l=>window.__tog(l)", "Desfocar a imagem de episódios não vistos"); op.wait_for_timeout(500)
        op.evaluate("l=>window.__tog(l)", "Reproduzir o próximo episódio automaticamente"); op.wait_for_timeout(500)
        for label, optlab in [("Idioma predefinido das legendas", "Deutsch"), ("Tamanho predefinido das legendas", "200%"), ("Faixa de áudio predefinida", "Italiano"),
                              ("As teclas de seta avançam/retrocedem no tempo", "30 segundos"), ("Duração do pop-up do próximo vídeo", "Desativado")]:
            op.evaluate("l=>window.__opts(l)", label); op.click("[data-xrow]"); op.wait_for_timeout(500); r = op.evaluate("o=>window.__pick(o)", optlab); ok(r, f"atual escolhe {label}", optlab); op.wait_for_timeout(500)
        # cor: clica no seletor de cor da app atual (área de saturação) e confirma
        op.evaluate("[...document.querySelectorAll('.color-input')][0].click()"); op.wait_for_timeout(700)
        box = op.locator(".react-colorful__saturation").bounding_box(); op.mouse.click(box["x"] + box["width"] * 0.4, box["y"] + box["height"] * 0.3); op.wait_for_timeout(200)
        op.get_by_text("Selecionar").click(); op.wait_for_timeout(800)
        so = settings(op); print("   perfil após a app atual:", json.dumps({k: so[k] for k in ("hideSpoilers", "bingeWatching", "subtitlesLanguage", "subtitlesSize", "audioLanguage", "seekTimeDuration", "nextVideoNotificationDuration", "subtitlesTextColor")}))
        op.close()
        n1 = new_page(ctx, "interface"); n1.screenshot(path=f"{OUT}/{ENGINE}-{prof}-nova-le-atual-interface.png")
        ok(n1.get_attribute("[data-fp=set-hideSpoilers]", "aria-checked") == ("true" if so["hideSpoilers"] else "false"), "nova mostra hideSpoilers escrito pela atual", str(so["hideSpoilers"]))
        n1.close(); n2 = new_page(ctx, "leitor")
        ok(n2.get_attribute("[data-fp=set-bingeWatching]", "aria-checked") == ("true" if so["bingeWatching"] else "false"), "nova mostra bingeWatching escrito pela atual", str(so["bingeWatching"]))
        for k, key in (("subtitlesLanguage", None), ("subtitlesSize", None), ("audioLanguage", None), ("seekTimeDuration", None), ("nextVideoNotificationDuration", None)):
            val = n2.eval_on_selector(f"[data-fp=set-{k}]", "e=>e.value"); ok(val == str(so[k]), f"nova mostra {k} escrito pela atual", f"{val} == {so[k]}")
        c = so["subtitlesTextColor"].upper(); on = n2.eval_on_selector("[data-fp=set-subtitlesTextColor-custom]", "e=>[e.getAttribute('aria-checked'), e.dataset.v]")
        ok(on[1] == (c if len(c) == 9 else c + "FF"), "nova mostra a cor escolhida na atual", f"{on} {c}")
        n2.screenshot(path=f"{OUT}/{ENGINE}-{prof}-nova-le-atual-leitor.png"); n2.close()
        # ---- 3) opção desativada igual nas duas ----
        op = old_page(ctx, st); dis_old = op.evaluate("(function(){var k=window.__row('Reproduzir em segundo plano');return k.getAttribute('disabled')!==null||/disabled/.test(k.className)||getComputedStyle(k).pointerEvents==='none'})()"); op.close()
        n3 = new_page(ctx, "leitor"); dis_new = n3.is_disabled("[data-fp=set-playInBackground]"); n3.close()
        ok(dis_new == dis_old, "Reproduzir em segundo plano", f"atual desativado={dis_old} nova desativado={dis_new}")
        # ---- 4) Exportar dados e Subscrever calendário: mesmo pedido, mesmo endereço aberto e mesmo aviso nas duas apps ----
        def watch(pg):
            pg.evaluate("window.__open=[];window.open=function(u){if(u)window.__open.push(String(u));return null}"); pg.__reqs = []
            pg.on("request", lambda r: pg.__reqs.append((r.method, r.url, r.post_data or "")) if "dataExport" in r.url else None)
        op = old_page(ctx, st); watch(op)
        op.get_by_text("Exportar dados").click(); op.wait_for_timeout(1500); old_exp = (op.evaluate("window.__open"), [x for x in op.__reqs])
        op.get_by_text("Subscrever calendário").click(); op.wait_for_timeout(1200); old_cal = op.evaluate("window.__open"); old_toast = op.evaluate("document.body.innerText").count("O ficheiro do calendário foi transferido")
        op.close()
        n = new_page(ctx, "conta"); watch(n)
        n.click("[data-fp=set-export]"); n.wait_for_timeout(1500); new_exp = (n.evaluate("window.__open"), [x for x in n.__reqs])
        n.click("[data-fp=set-calendar]"); n.wait_for_timeout(1200); new_cal = n.evaluate("window.__open"); new_toast = n.evaluate("document.body.innerText").count("O ficheiro do calendário foi transferido")
        ok(old_exp[0] == new_exp[0] and old_exp[0] and "export.json" in old_exp[0][0], "Exportar dados abre o mesmo endereço", f"{old_exp[0]} / {new_exp[0]}")
        ok([json.loads(x[2]) for x in old_exp[1]] == [json.loads(x[2]) for x in new_exp[1]], "Exportar dados faz o mesmo pedido à conta", str([x[2] for x in new_exp[1]]))
        ok(old_cal == new_cal and old_cal and old_cal[-1].endswith(".ics"), "Subscrever calendário abre o mesmo endereço", f"{old_cal} / {new_cal}")
        ok(old_toast >= 1 and new_toast >= 1, "Subscrever calendário mostra o mesmo aviso", f"{old_toast}/{new_toast}")
        n.close()
        b.close()

for pr in PROFS: run(pr)
print(f"\n{oks} OK, {len(fails)} FALHAS", fails)
sys.exit(1 if fails else 0)
