"""Diagnóstico temporário: a Activity é recriada a meio do arranque (troca da barra de navegação); a página chega a abrir? APK antigo (sem a correção) e novo."""
import json, subprocess, sys, time, urllib.request
import websocket
NEW, OUT = sys.argv[1], sys.argv[3]
PKG = "io.github.gabrielxyz404.gabiflix"
WEB = "http://10.0.2.2:8099/ui/index.html?fpt=http://10.0.2.2:8099#/detail/movie/tt0000001"
def adb(*a): return subprocess.run(["adb"] + list(a), capture_output=True, text=True, errors="replace").stdout
def page_ok():
    pid = adb("shell", "pidof", PKG).split()
    if not pid: return False
    adb("forward", "tcp:9222", "localabstract:webview_devtools_remote_" + pid[0])
    try:
        for p in json.load(urllib.request.urlopen("http://127.0.0.1:9222/json", timeout=5)):
            if p.get("type") == "page" and "/ui/" in p.get("url", ""):
                ws = websocket.create_connection(p["webSocketDebuggerUrl"], timeout=8, suppress_origin=True)
                ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": "!!document.querySelector('.fp-d-play')", "returnByValue": True}}))
                while True:
                    r = json.loads(ws.recv())
                    if r.get("id") == 1: break
                ws.close()
                return bool(r["result"]["result"].get("value"))
    except Exception:
        return False
    return False
res, k = [], 0
for nome, apk in (("antigo", "/tmp/antigo.apk"), ("novo", NEW)):
    adb("uninstall", PKG); adb("install", apk)
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    for atraso in (0.6, 0.9, 1.2, 1.6, 2.0, 2.6):
        adb("shell", "am", "force-stop", PKG); adb("logcat", "-c")
        adb("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "gfTestWeb", "'%s'" % WEB)
        time.sleep(atraso)
        k += 1
        adb("shell", "cmd", "overlay", "enable-exclusive", "--category", "com.android.internal.systemui.navbar." + ("threebutton" if k % 2 else "gestural"))
        end, ok = time.time() + 30, False
        while time.time() < end and not ok:
            time.sleep(2); ok = page_ok()
        rec = "recriada=true" in adb("logcat", "-d", "-s", "GFUpdate:I")
        line = "%s atraso=%.1fs recriada=%s pagina=%s" % (nome, atraso, rec, "abriu" if ok else "NAO ABRIU")
        print(line, flush=True); res.append(line)
        if not ok:
            with open(OUT + "/%s-%.1f.png" % (nome, atraso), "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)
open(OUT + "/arranques.txt", "w").write("\n".join(res) + "\n")
