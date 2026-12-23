"""Dentro da app (APK de teste): toca no botão da câmara da Pesquisa, a câmara lê o cartaz (extra gfFrame) e a ficha tem de abrir. Uso: caminho.py <pasta>"""
import json, subprocess, sys, time, urllib.request
import websocket

PKG = "io.github.gabrielxyz404.gabiflix"
OUT = sys.argv[1]

def adb(*a):
    return subprocess.run(["adb"] + list(a), capture_output=True, text=True).stdout

def shot(name):
    with open("%s/%s.png" % (OUT, name), "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)

def js(expr):
    pid = adb("shell", "pidof", PKG).split()
    if not pid: return None
    adb("forward", "tcp:9222", "localabstract:webview_devtools_remote_" + pid[0])
    try:
        pages = [p for p in json.load(urllib.request.urlopen("http://127.0.0.1:9222/json", timeout=5)) if p.get("type") == "page" and "/ui/" in p.get("url", "")]
        ws = websocket.create_connection(pages[0]["webSocketDebuggerUrl"], timeout=10, suppress_origin=True)
        ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": expr, "returnByValue": True}}))
        while True:
            r = json.loads(ws.recv())
            if r.get("id") == 1: break
        ws.close()
        return r["result"]["result"].get("value")
    except Exception:
        return None

def wait(expr, secs):
    end = time.time() + secs
    while time.time() < end:
        v = js(expr)
        if v: return v
        time.sleep(1)
    return None

def fim(ok, msg):
    print(("ok   " if ok else "FALHA") + " " + msg)
    if not ok: print(js("location.hash + ' | ' + document.body.innerText.slice(0,400)"))
    sys.exit(0 if ok else 1)

if not wait("!!document.querySelector('[data-fp=cover-open]')", 90): shot("caminho-sem-botao"); fim(False, "o botão da câmara não apareceu")
time.sleep(2); shot("caminho-1-pesquisa")
js("document.querySelector('[data-fp=cover-open]').click()")
end = time.time() + 20
while "CoverActivity" not in adb("shell", "dumpsys", "activity", "activities") and time.time() < end: time.sleep(0.5)
time.sleep(3); shot("caminho-2-camara")
h = wait("/^#\\/(detail|capa)/.test(location.hash) && !document.body.innerText.includes('A procurar') && location.hash", 120)
if not h: shot("caminho-falhou"); fim(False, "não saiu da pesquisa")
time.sleep(4); shot("caminho-3-resultado")
if h == "#/capa":
    print("na dúvida: " + str(js("document.querySelector('.fp-cv').innerText.replace(/\\n+/g,' / ')")))
    js("document.querySelector('[data-fp=cover-choice]').click()")
    h = wait("/^#\\/detail/.test(location.hash) && location.hash", 30)
    time.sleep(5); shot("caminho-4-ficha")
fim(bool(h) and "#/detail/" in h, "ficha aberta: " + str(h))
