#!/usr/bin/env python3
"""Capturas e medidas da ficha do Mac na app a sério (FramePlay.app), com dados reais do Cinemeta.
Usa os comandos de teste da app (--gf-test-web): "resize L A" e "js <código>" por /tmp/gf-web; as fotos são da janela da app (screencapture -l).
Uso: python3 capturas.py <pasta de saída> <sem-logo: código IMDb real ou ttFAKE0001>"""
import json, os, subprocess, sys, time

OUT = sys.argv[1]; SEMLOGO = sys.argv[2] if len(sys.argv) > 2 else "ttFAKE0001"
os.makedirs(OUT, exist_ok=True)
HERE = os.path.dirname(os.path.abspath(__file__))
CASES = [("narnia", "movie", "tt0363771"), ("fantastic-four", "movie", "tt10676052"), ("the-batman", "movie", "tt1877830"),
         ("sem-logotipo", "movie", SEMLOGO), ("serie", "series", "tt0903747")]
SIZES = [(1280, 800), (1440, 900), (1024, 700)]
fails = []; log = open(os.path.join(OUT, "medidas.log"), "w")

def say(*a):
    s = " ".join(str(x) for x in a); print(s, flush=True); log.write(s + "\n"); log.flush()

def check(name, ok, info=""):
    say(("OK    " if ok else "FALHA ") + name, str(info)[:200])
    if not ok: fails.append(name)

def W(cmd, wait=1.0, out=False):
    for _ in range(30):   # a app lê /tmp/gf-web de 0,5 em 0,5 s: não escrever por cima de um comando que ainda não foi lido
        if not os.path.exists("/tmp/gf-web"): break
        time.sleep(0.1)
    if out:
        try: os.remove("/tmp/gf-web.out")
        except FileNotFoundError: pass
    with open("/tmp/gf-web", "w") as f: f.write(cmd + "\n")
    if out:
        for _ in range(40):
            time.sleep(0.25)
            if os.path.exists("/tmp/gf-web.out"):
                time.sleep(0.1); return open("/tmp/gf-web.out").read().strip()
        return ""
    time.sleep(wait); return ""

def J(code):
    r = W("js " + code.replace("\n", " "), out=True)
    try: return json.loads(r[:r.rindex("}") + 1] if r.startswith("{") else r)
    except Exception: return r

WID = ""
def winid():
    global WID
    try: WID = subprocess.run(["swift", os.path.join(HERE, "winid.swift")], capture_output=True, text=True, timeout=120).stdout.strip()
    except Exception as e: say("winid falhou", e)
    say("janela da app:", WID or "(nenhuma: captura do ecrã todo)")

def shot(name):
    p = os.path.join(OUT, name + ".png")
    cmd = ["screencapture", "-x", "-o", "-l", WID, p] if WID else ["screencapture", "-x", p]
    r = subprocess.run(cmd, capture_output=True)
    if r.returncode != 0 or not os.path.exists(p): subprocess.run(["screencapture", "-x", p])

MEASURE = """(function(){var q=function(s){var e=document.querySelector(s);if(!e)return null;var r=e.getBoundingClientRect();return [r.x,r.y,r.width,r.height]};
var b=document.querySelector('.fp-dm-tbox'),h=document.querySelector('.fp-dm-title'),l=document.querySelector('.fp-dm-logo'),de=document.scrollingElement,dd=document.documentElement;
return JSON.stringify({app:document.documentElement.getAttribute('data-fp-app'),iw:innerWidth,cw:dd.clientWidth,ih:innerHeight,sw:de.scrollWidth,sy:Math.round(scrollY),cls:b?b.className:null,box:q('.fp-dm-tbox'),title:q('.fp-dm-title'),fs:h?h.style.fontSize:null,
logo:l&&l.parentNode?[l.naturalWidth,l.naturalHeight,l.complete]:null,pres:q('.fp-dm-presents'),meta:q('.fp-dm-meta'),acts:q('.fp-dm-actions'),cue:q('.fp-dm-cue'),rail:q('.fp-dm-rail'),cast:q('.fp-dm-rail.is-cast'),
sim:q('.fp-dm-rail.is-simrail'),eps:q('.fp-dm-rail.is-eps'),img:q('.fp-dm-img'),imgok:!!(document.querySelector('.fp-dm-img.is-ready')),labels:Array.prototype.map.call(document.querySelectorAll('.fp-dm-cue-t'),function(e){return e.textContent}),
btns:Array.prototype.map.call(document.querySelectorAll('.fp-dm-actions .fp-d-action'),function(e){return e.textContent.trim()}),play:(document.querySelector('.fp-dm-play')||{}).textContent,
logoreq:performance.getEntriesByType('resource').filter(function(e){return /\\/logo\\//.test(e.name)}).map(function(e){return e.name.replace(/^https:\\/\\//,'')})})})()"""

def layout(tag, m, top=True):
    if not isinstance(m, dict): check(tag + ": medidas", False, m); return
    iw, ih = m["cw"], m["ih"]
    check(tag + ": é a ficha do Mac (data-fp-app=mac)", m["app"] == "mac", m["app"])
    if not m["box"]: check(tag + ": caixa do título existe", False, m["cls"]); return
    check(tag + ": sem rolagem lateral", m["sw"] <= m["iw"], f"sw={m['sw']} iw={m['iw']}")
    if top:
        bx = m["box"]
        check(tag + ": caixa do título centrada e abaixo dos botões do topo", bx and abs(bx[0] + bx[2] / 2 - iw / 2) < 4 and bx[1] >= 84, bx)
        if m["pres"]: check(tag + ": «APRESENTA» não toca na caixa do título", m["pres"][1] + m["pres"][3] <= bx[1] + 1, [m["pres"], bx])
        check(tag + ": a caixa do título não toca na linha de informação", bx[1] + bx[3] <= m["meta"][1] + 1, [bx, m["meta"]])
        check(tag + ": botões dentro do ecrã", m["acts"][1] + m["acts"][3] <= ih, [m["acts"], ih])
        if m["rail"]: check(tag + ": primeiro ecrã sem o início das filas", m["rail"][1] >= ih - 1, m["rail"])
        if m["cls"] and "is-text" in m["cls"]:
            t = m["title"]; check(tag + f": título em texto cabe na caixa sem cortar ({m['fs']})", t[1] >= bx[1] - 1 and t[1] + t[3] <= bx[1] + bx[3] + 1 and t[0] >= bx[0] - 1 and t[0] + t[2] <= bx[0] + bx[2] + 1, [t, bx])
        if m["cls"] and "is-logo" in m["cls"]:
            check(tag + ": logótipo carregado", m["logo"] and m["logo"][0] > 16 and m["logo"][2], m["logo"])

def abrir(tag, kind, id_):
    W("js location.hash='#/'; 'x'", 1.2)
    t0 = time.time(); W(f"js location.hash='#/detail/{kind}/{id_}'; 'x'", 0.8)
    estado = None; ponto = None; vistos = []
    while time.time() - t0 < 14:
        c = J("(function(){var b=document.querySelector('.fp-dm-tbox');return b?b.className:'-'})()")
        c = c if isinstance(c, str) else str(c)
        if ("is-logo" in c or "is-text" in c) and ponto is None: ponto = round(time.time() - t0, 1); estado = "logótipo" if "is-logo" in c else "texto"
        if ponto is not None and time.time() - t0 > ponto + 0.6:
            if J("!!document.querySelector('.fp-dm-img.is-ready')") in (True, "1", "true", 1): break
        time.sleep(0.2)
    if ponto is None: say("   diagnóstico:", J("location.hash + ' | erros: ' + (window.__errs||[]).join(' ; ') + ' | ' + document.body.innerText.slice(0,160).replace(/\\n/g,' / ')"))
    say(f"[{tag}] primeiro estado estável do título: {estado} aos {ponto} s (inclui a latência de 0,5 s dos comandos de teste)")
    time.sleep(2.2)   # as filas (Elenco, Semelhantes) e as fotos chegam
    return estado

def caso(name, kind, id_):
    estado = abrir(name, kind, id_)
    for (Wd, H) in SIZES:
        tag = f"{name} {Wd}x{H}"
        W(f"resize {Wd} {H}", 1.8)
        J("window.scrollTo(0,0); 'x'"); time.sleep(0.6)
        m = J(MEASURE); layout(tag + " (topo)", m, True); say("   ", json.dumps(m)[:420] if isinstance(m, dict) else m)
        shot(f"{name}-{Wd}x{H}")
        J("window.scrollTo(0, document.scrollingElement.scrollHeight); 'x'"); time.sleep(1.4)
        m2 = J(MEASURE); layout(tag + " (baixo)", m2, False)
        if isinstance(m2, dict):
            check(tag + " (baixo): " + ("Episódios, Elenco e Semelhantes" if name == "serie" else "Elenco e Semelhantes") + " presentes", bool(m2["cast"]) and bool(m2["sim"]) and (name != "serie" or bool(m2["eps"])), [bool(m2["cast"]), bool(m2["sim"]), bool(m2["eps"])])
        shot(f"{name}-{Wd}x{H}-baixo")
        J("window.scrollTo(0,0); 'x'")
    return estado

def main():
    winid()
    info = J("document.documentElement.getAttribute('data-fp-app') + ' | ' + navigator.userAgent.slice(-30) + ' | ecrã ' + screen.width + 'x' + screen.height + ' | janela ' + outerWidth + 'x' + outerHeight + ' | dpr ' + devicePixelRatio"); say("app:", info)
    for (name, kind, id_) in CASES:
        try:
            caso(name, kind, id_)
            if name == "narnia":
                # a mesma ficha outra vez: logótipo da cache do navegador (à vista logo)
                W("resize 1280 800", 1.5); e2 = abrir("narnia (2.ª vez, cache)", kind, id_)
                check("narnia 2.ª vez: logótipo à vista", e2 == "logótipo", e2)
        except Exception as e:
            check(f"{name}: prova inteira", False, repr(e)[:200])
    m = J(MEASURE)
    if isinstance(m, dict): say("pedidos de logótipo da sessão (um por título, mais a repetição de cache):", m["logoreq"])
    say("falhas:", len(fails)); [say("  -", f) for f in fails]
    sys.exit(1 if fails else 0)

main()
