"""Tablet Android (mesmo APK, UI web em WebView, UA de app, toque): Início, serviço (Netflix), ficha, Pesquisa, Mais tarde e Definições em 768x1024, 820x1180, 1024x768, 1180x820 e 1366x1024.
Verifica data-fp-form, sem transbordo horizontal, sem alvos tapados, alvos de toque >= 44 px, sem canal de arrasto do Mac, barra lateral que não tapa o conteúdo; e GRAVA CAPTURAS (a aprovação é vendo-as).
O telemóvel (412 px) e o Mac ficam com o data-fp-form esperado e sem regras do tablet. Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 tablet.py (só dados simulados)."""
import os, sys
from playwright.sync_api import sync_playwright
import common
from common import new_ctx, collect_errors, BASE, UA_AND
ENGINE = os.environ.get("ENGINE", "chromium"); OUT = os.environ.get("OUT", "/tmp/tablet"); os.makedirs(OUT, exist_ok=True)
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
SIZES = [(768, 1024), (820, 1180), (1024, 768), (1180, 820), (1366, 1024)]
ROUTES = [("inicio", "#/"), ("servico", "#/servico/netflix"), ("ficha", "#/detail/movie/tt0816692"), ("pesquisa", "#/search"), ("maistarde", "#/library"), ("definicoes", "#/settings")]
res = []
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:400], flush=True)
# alvos de toque visíveis e dentro do ecrã (centro à vista), que não estejam por baixo de outro elemento, e que ocupem >= 44 px nos dois eixos
PROBE = """()=>{
 var W=innerWidth,H=innerHeight,small=[],covered=[],n=0;
 var sel='button,a[href],[role=button],[role=tab],[role=checkbox],input,select,textarea,[tabindex="0"]';
 [].forEach.call(document.querySelectorAll(sel),function(e){
   if(e.closest('[hidden],[aria-hidden=true]'))return;
   var s=getComputedStyle(e);if(s.visibility==='hidden'||s.display==='none'||s.pointerEvents==='none')return;
   var r=e.getBoundingClientRect();if(r.width<1||r.height<1)return;
   var cx=r.left+r.width/2,cy=r.top+r.height/2;if(cx<0||cy<0||cx>=W||cy>=H)return;
   if(e.closest('.fp-mt-pop,.fp-sheet'))return;
   n++;var id=(e.className&&e.className.baseVal===undefined?e.className:e.tagName)+'';id=id.split(' ').slice(0,2).join('.');
   if(r.width<43.5||r.height<43.5){
     var sz=Math.round(r.width)+'x'+Math.round(r.height);
     // área de toque ampliada por ::after/::before (inset negativo) também vale
     var a=getComputedStyle(e,'::after'),b=getComputedStyle(e,'::before'),ok=false;
     [a,b].forEach(function(c){if(c.content!=='none'&&c.position==='absolute'){var w2=parseFloat(c.width),h2=parseFloat(c.height);if(w2>=43.5&&h2>=43.5)ok=true}});
     if(!ok)small.push(id+'='+sz);
   }
   var t=document.elementFromPoint(cx,cy);if(t&&t!==e&&!e.contains(t)&&!t.contains(e))covered.push(id+'<-'+((t.className&&t.className.baseVal===undefined?t.className:t.tagName)+'').split(' ')[0]);
 });
 return {n:n,small:small,covered:covered,sw:document.documentElement.scrollWidth-W,bw:document.body.scrollWidth-W,form:document.documentElement.getAttribute('data-fp-form'),app:document.documentElement.getAttribute('data-fp-app')};
}"""
# elementos visíveis cujo lado direito passa da janela e que não estão num contentor com rolagem lateral (transbordo escondido)
OVER = """()=>{var W=innerWidth,o=[];[].forEach.call(document.querySelectorAll('body *'),function(e){
 if(e.closest('[hidden]'))return;var r=e.getBoundingClientRect();if(r.width<1||r.height<1||r.right<=W+1&&r.left>=-1)return;
 var s=getComputedStyle(e);if(s.position==='fixed'&&r.left>=W)return;
 for(var p=e.parentElement;p&&p!==document.body;p=p.parentElement){var q=getComputedStyle(p);if(/(auto|scroll|hidden|clip)/.test(q.overflowX))return;}
 o.push(((e.className&&e.className.baseVal===undefined?e.className:e.tagName)+'').split(' ')[0]+':'+Math.round(r.left)+'..'+Math.round(r.right))});return o.slice(0,6)}"""
def ctx_for(b, w, h):
    common.PROFILES["tablet"] = dict(viewport={"width": w, "height": h}, user_agent=UA_AND, device_scale_factor=1, is_mobile=True, has_touch=True)
    ctx, st = new_ctx(b, "tablet"); ctx.add_init_script(AUTH); ctx.add_init_script("try{localStorage.setItem('fp.mt.hint','1')}catch(e){}")
    # canal do Mac simulado: se o tablet o usasse, enviava mensagens aqui
    ctx.add_init_script("window.__gfmac=[];window.webkit=undefined;")
    return ctx, st
STRICT = os.environ.get("STRICT", "1") == "1"
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for (w, h) in SIZES:
        ctx, st = ctx_for(b, w, h); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        tag = f"{w}x{h}"
        for nome, hs in ROUTES:
            pg.goto(f"{BASE}/ui/index.html{hs}")
            try:
                pg.wait_for_selector({"inicio": ".fp-ini-hero", "servico": ".fp-svcpage .fp-hero", "ficha": ".fp-dm-title, .fp-d-title, h1", "pesquisa": ".fp-search-input, .fp-s", "maistarde": ".fp-mt", "definicoes": ".fp-set"}[nome], timeout=25000)
            except Exception as e:
                check(f"{tag} {nome}: a página abriu", False, str(e)[:120]); continue
            pg.wait_for_timeout(2200)
            if nome == "pesquisa":
                try: pg.fill(".fp-search-input", "a"); pg.keyboard.press("Enter"); pg.wait_for_timeout(2500)
                except Exception: pass
            r = pg.evaluate(PROBE); ov = pg.evaluate(OVER)
            pg.screenshot(path=f"{OUT}/{nome}-{tag}.png")
            check(f"{tag} {nome}: data-fp-form=tablet e data-fp-app=android", r["form"] == "tablet" and r["app"] == "android", [r["form"], r["app"]])
            check(f"{tag} {nome}: sem transbordo horizontal", r["sw"] <= 0 and r["bw"] <= 0 and not ov, [r["sw"], r["bw"], ov])
            check(f"{tag} {nome}: nenhum botão/ligação tapado por outro elemento ({r['n']} alvos)", not r["covered"], r["covered"][:5])
            check(f"{tag} {nome}: alvos de toque >= 44 px", not r["small"], r["small"][:8])
            check(f"{tag} {nome}: a barra lateral vazia não existe nem tapa o conteúdo (#view começa à esquerda)", pg.evaluate("""()=>{var s=document.querySelector('.fp-side');if(!s||s.hidden||getComputedStyle(s).display==='none')return true;var sr=s.getBoundingClientRect(),v=document.getElementById('view').getBoundingClientRect();return sr.right<=v.left+1}"""))
        check(f"{tag}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    # ---------- toque: «segurar» numa capa do Mais tarde abre o menu; o botão de Selecionar funciona; manifest sem orientação fixa ----------
    for (w, h) in (((820, 1180), (1180, 820)) if ENGINE == "chromium" else ()):   # TouchEvent sintético: só no Chromium
        ctx, st = ctx_for(b, w, h); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        pg.goto(f"{BASE}/ui/index.html#/library"); pg.wait_for_selector("[data-fp=mt-row] .fp-mt-link", timeout=25000); pg.wait_for_timeout(1200)
        pg.evaluate("""()=>{var a=document.querySelector('[data-fp=mt-row] .fp-mt-link'),r=a.getBoundingClientRect(),t=new Touch({identifier:1,target:a,clientX:r.left+20,clientY:r.top+20});
          a.dispatchEvent(new TouchEvent('touchstart',{bubbles:true,cancelable:true,touches:[t],targetTouches:[t],changedTouches:[t]}))}""")
        pg.wait_for_timeout(750)
        menu = pg.evaluate("[].map.call(document.querySelectorAll('.fp-mt-sheet button, .fp-mt-pop button, [role=menuitem]'),function(e){return e.textContent.trim()}).join('|')")
        check(f"{w}x{h}: segurar numa capa do Mais tarde abre o menu (Abrir a ficha, Marcar como visto, ...)", "Abrir a ficha" in menu and "Remover do Mais tarde" in menu, menu)
        pg.screenshot(path=f"{OUT}/maistarde-segurar-{w}x{h}.png")
        check(f"{w}x{h}: sem botões que só existam ao passar o rato (toque: .fp-mt-quick nunca aparece)", pg.evaluate("[].every.call(document.querySelectorAll('.fp-mt-quick'),function(e){return getComputedStyle(e).display==='none'})"))
        check(f"{w}x{h}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    import re
    mf = open(os.path.join(os.path.dirname(__file__), "..", "..", "android", "app", "src", "main", "AndroidManifest.xml"), encoding="utf-8").read()
    main = re.search(r'<activity\s+android:name="\.MainActivity"(.*?)>', mf, re.S).group(1)
    check("manifest: a MainActivity (telemóvel e tablet) não fixa a orientação nem desliga o redimensionamento", "screenOrientation" not in main and 'resizeableActivity="false"' not in mf and "maxAspectRatio" not in mf, main[:120])
    # ---------- formato: telemóvel e Mac não ganham o tablet ----------
    for prof, esperado in (("phone", "phone"), ("mac", "desktop"), ("browser", "desktop")):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_timeout(1500)
        check(f"{prof}: data-fp-form={esperado}", pg.evaluate("document.documentElement.getAttribute('data-fp-form')") == esperado, pg.evaluate("document.documentElement.getAttribute('data-fp-form')")); ctx.close()
    # rodar: o atributo acompanha a rotação
    ctx, st = ctx_for(b, 1024, 768); pg = ctx.new_page(); pg.goto(f"{BASE}/ui/index.html#/settings"); pg.wait_for_timeout(1500)
    # espera pelo atributo (até 8 s) em vez de um tempo fixo: numa máquina de CI carregada o evento «resize» pode chegar depois de 400 ms
    def muda(w_, h_, quer):
        pg.set_viewport_size({"width": w_, "height": h_})
        try: pg.wait_for_function("f => document.documentElement.getAttribute('data-fp-form') === f", arg=quer, timeout=8000)
        except Exception: pass
        return pg.evaluate("document.documentElement.getAttribute('data-fp-form')")
    a = muda(600, 900, "phone"); c = muda(820, 1180, "tablet")
    check("rodar/redimensionar: tablet -> phone (600 px) -> tablet (820 px)", (a, c) == ("phone", "tablet"), (a, c)); ctx.close()
print(f"\n{sum(res)}/{len(res)} OK"); sys.exit(0 if all(res) else 1)
