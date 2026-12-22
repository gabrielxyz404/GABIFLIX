"""No emulador do telemóvel: transfere do servidor local, corta a rede em modo de avião, reabre a app, continua, vê sem rede e abre o filme.
Uso: python3 run.py <apk> <registo do servidor> <pasta das capturas>"""
import json, re, subprocess, sys, time, urllib.request
import websocket

APK, SERVER_LOG, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
PKG = "io.github.gabrielxyz404.gabiflix"
WEB = "http://10.0.2.2:8099/ui/index.html?fpt=http://10.0.2.2:8099#/detail/movie/tt0000001"
fails = []

def adb(*a, check=False):
    return subprocess.run(["adb"] + list(a), capture_output=True, text=True, check=check).stdout

def check(name, ok, extra=""):
    print(("ok   " if ok else "FALHA") + " " + name + ("" if ok else "  " + str(extra)[:500]), flush=True)
    if not ok: fails.append(name)

def shot(name):
    with open("%s/%s.png" % (OUT, name), "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)

def page():
    pid = adb("shell", "pidof", PKG).split()
    if not pid: return None
    adb("forward", "tcp:9222", "localabstract:webview_devtools_remote_" + pid[0])
    try:
        for p in json.load(urllib.request.urlopen("http://127.0.0.1:9222/json", timeout=5)):
            if p.get("type") == "page" and "/ui/" in p.get("url", ""): return p["webSocketDebuggerUrl"]
    except Exception:
        return None

def js(expr):
    url = page()
    if not url: return None
    try:
        ws = websocket.create_connection(url, timeout=10, suppress_origin=True)
        ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": expr, "returnByValue": True}}))
        while True:
            r = json.loads(ws.recv())
            if r.get("id") == 1: break
        ws.close()
        return r["result"]["result"].get("value")
    except Exception:
        return None

def wait(expr, secs=60):
    end = time.time() + secs
    while time.time() < end:
        v = js(expr)
        if v: return v
        time.sleep(1)
    return None

TEXT = "(document.querySelector('[data-fp=dl-page]')||{}).innerText||''"

def launch():
    adb("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "gfTestWeb", "'%s'" % WEB)

def airplane(on):
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if on else "disable")
    time.sleep(6)

def server():
    return open(SERVER_LOG).read()

adb("install", "-r", APK, check=True)
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
launch()
check("ficha com «Transferir»", wait("!!document.querySelector('[data-fp=dl-btn]')", 120))
time.sleep(3); shot("1-ficha")
js("document.querySelector('[data-fp=dl-btn]').click()")
check("folha com a qualidade", wait("!!document.querySelector('[data-fp=dl-q-normal]')", 40))
shot("2-folha")
js("document.querySelector('[data-fp=dl-go]').click()")
check("botão a transferir", wait("/A transferir · [1-9]/.test(document.querySelector('[data-fp=dl-btn]').innerText)", 60), js("document.body.innerText"))
shot("3-botao")
js("location.hash='#/transferencias'")
check("página: a transferir", wait("/ de /.test(%s)" % TEXT, 30), js(TEXT))
shot("4-a-transferir")

airplane(True)
adb("shell", "am", "force-stop", PKG)
launch()
check("modo de avião: a app abre nas transferências", wait("%s.indexOf('Sem internet')>=0" % TEXT, 40), js("document.body.innerText"))
check("modo de avião: a transferência está lá, à espera", wait("/Filme de Teste/.test(%s) && /rede/.test(%s)" % (TEXT, TEXT), 30), js(TEXT))
shot("5-aviao-a-meio")

airplane(False)
check("a rede voltou: a app volta ao normal sozinha", wait("location.search.indexOf('gfoff')<0", 90))
check("acaba a transferência", wait("!!document.querySelector('.fp-dl-row[data-state=concluido]')", 150), js(TEXT))
starts = [int(x) for x in re.findall(r"VIDEO from (\d+)", server())]
check("continuou de onde estava (Range), não recomeçou", any(s > 0 for s in starts), starts)
shot("6-transferido")

airplane(True)
adb("shell", "am", "force-stop", PKG)
launch()
check("sem rede: transferido à vista", wait("!!document.querySelector('.fp-dl-row[data-state=concluido]') && %s.indexOf('Sem internet')>=0" % TEXT, 40), js("document.body.innerText"))
time.sleep(2); shot("7-aviao-transferido")
adb("logcat", "-c")
js("document.querySelector('.fp-dl-row[data-state=concluido] .fp-dl-main').click()")
time.sleep(20)
top = adb("shell", "dumpsys", "activity", "activities")
check("abre o leitor com o ficheiro", "PlayerActivity" in "".join(l for l in top.splitlines() if "ResumedActivity" in l), top[:300])
shot("8-leitor-sem-rede")
log = adb("logcat", "-d")
open(OUT + "/leitor.log", "w").write("\n".join(l for l in log.splitlines() if re.search(r"GF|PlayerActivity|VLC|vlc", l))[-60000:])
time.sleep(8)
adb("shell", "input", "keyevent", "4"); time.sleep(2)
if "PlayerActivity" in "".join(l for l in adb("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in l):
    adb("shell", "input", "keyevent", "4"); time.sleep(3)
pend = wait("localStorage.getItem('fp.lib.pend.perfil-teste')||''", 20)
check("o progresso visto sem rede fica guardado", pend and "tt0000001" in pend, pend)
airplane(False)
end = time.time() + 90
while time.time() < end and "PUT tt0000001" not in server(): time.sleep(3)
check("com rede o progresso é enviado", "PUT tt0000001" in server(), server()[-600:])
shot("9-rede-voltou")
crash = adb("logcat", "-d", "-b", "crash")
check("sem crashes", PKG not in crash, crash[-1500:])
print("FALHAS:", fails)
sys.exit(1 if fails else 0)
