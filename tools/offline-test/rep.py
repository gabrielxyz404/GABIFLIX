"""Diagnóstico temporário: a queda do libVLC pelo caminho real (app -> ponte -> leitor), uma variável de cada vez. Uso: rep.py <apk> <variante> <voltas>"""
import json, re, subprocess, sys, time, urllib.request
import websocket
APK, VAR, N = sys.argv[1], sys.argv[2], int(sys.argv[3]); OUT = "/tmp/out"
PKG = "io.github.gabrielxyz404.gabiflix"; BASE = "http://10.0.2.2:8099"
WEB = BASE + "/ui/index.html?fpt=" + BASE + "#/detail/movie/tt0000001"
def adb(*a): return subprocess.run(["adb"] + list(a), capture_output=True, text=True, errors="replace").stdout
def js(expr):
    pid = adb("shell", "pidof", PKG).split()
    if not pid: return None
    adb("forward", "tcp:9222", "localabstract:webview_devtools_remote_" + pid[0])
    try:
        url = next(p["webSocketDebuggerUrl"] for p in json.load(urllib.request.urlopen("http://127.0.0.1:9222/json", timeout=5)) if p.get("type") == "page" and "/ui/" in p.get("url", ""))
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
def resumed(): return "PlayerActivity" in "".join(l for l in adb("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in l)
def launch(): adb("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "gfTestWeb", "'%s'" % WEB)
def airplane(on): adb("shell", "cmd", "connectivity", "airplane-mode", "enable" if on else "disable"); time.sleep(6)
ROW = ".fp-dl-row[data-state=concluido]"
time.sleep(30); adb("install", "-r", APK); adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
launch()
assert wait("!!document.querySelector('[data-fp=dl-btn]')", 150), "sem ficha"
js("document.querySelector('[data-fp=dl-btn]').click()"); assert wait("!!document.querySelector('[data-fp=dl-q-normal]')", 40)
js("document.querySelector('[data-fp=dl-go]').click()"); time.sleep(3); js("location.hash='#/transferencias'")
assert wait("!!document.querySelector('%s')" % ROW, 400), "sem transferência"
if VAR == "semlegenda":
    adb("root"); time.sleep(5); adb("wait-for-device")
    adb("shell", "rm /data/data/%s/no_backup/transferencias/v/*.srt" % PKG); adb("unroot"); time.sleep(5); adb("wait-for-device")
http = VAR == "http"
if not http: airplane(True)
adb("shell", "am", "force-stop", PKG); launch()
def pronto(): return wait("!!(window.FP && FP.store && " + ("FP.profiles && FP.profiles.id()" if http else "document.querySelector('%s')" % ROW) + ")", 60)
assert pronto()
start = 0 if VAR == "inicio" else 36000
done = crashes = notopen = 0
seen = set()
for i in range(1, N + 1):
    if VAR != "vivo" and i > 1:
        adb("shell", "am", "force-stop", PKG); launch()
    if not pronto(): notopen += 1; adb("shell", "am", "force-stop", PKG); launch(); continue
    adb("logcat", "-b", "all", "-c")
    if http:
        time.sleep(1)
        x = {"bases": [], "subBases": [{"n": "t", "b": BASE + "/addon"}], "title": "Filme de Teste", "traducao": True, "subLang": "pt", "audioLang": "", "perfil": "perfil-teste"}
        js("FramePlayNative.playSessionX(%s,'[]','movie','tt0000001','%d',%s)" % (json.dumps(BASE + "/video.mp4"), start, json.dumps(json.dumps(x))))
    else:
        js("FP.store.resumeFor=function(){return %d};document.querySelector('%s .fp-dl-main').click()" % (start, ROW))
    time.sleep(12)
    crash = adb("logcat", "-b", "crash", "-d")
    done += 1
    seen.update(re.findall(r"legendas transferidas: (PT=\d+ DE=\d+ EN=\d+)", adb("logcat", "-d")))
    if "Fatal signal" in crash or "libvlc" in crash:
        crashes += 1
        print("QUEDA volta", i, re.findall(r"#0[01] pc \w+ .*?libvlc\.so(?: \(\w+\+\d+\))?", crash)[:2], flush=True)
        if crashes <= 3: open(OUT + "/queda-%s-%d.log" % (VAR, i), "w").write("\n".join(l for l in adb("logcat", "-b", "all", "-d").splitlines() if re.search(r"GF|GabiFlix|VLC|vlc|DEBUG|libc +:", l) and "s_glBind" not in l))
        adb("shell", "am", "force-stop", PKG); launch()
    elif not resumed(): notopen += 1
    for _ in range(5):
        if not resumed(): break
        adb("shell", "input", "keyevent", "4"); time.sleep(1.5)
    if resumed(): adb("shell", "am", "force-stop", PKG); launch()
line = "%s: %d quedas em %d aberturas (%d não abriram) %s" % (VAR, crashes, done, notopen, sorted(seen))
print(line); open(OUT + "/res.txt", "w").write(line + "\n")
