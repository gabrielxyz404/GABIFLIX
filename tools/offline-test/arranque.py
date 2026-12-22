"""Diagnóstico temporário: arranques a frio repetidos (instalação limpa); em cada falha guarda a razão da saída e o registo completo."""
import json, re, subprocess, sys, time, urllib.request
import websocket
APK, OUT = sys.argv[1], sys.argv[3]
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
res = []
for i in range(14):
    adb("uninstall", PKG); adb("install", APK)
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    adb("logcat", "-b", "all", "-c")
    adb("shell", "am", "start", "-n", PKG + "/.MainActivity", "--es", "gfTestWeb", "'%s'" % WEB)
    end, ok, first_pid, died = time.time() + 45, False, "", False
    while time.time() < end:
        time.sleep(2)
        pid = adb("shell", "pidof", PKG).strip()
        if pid and not first_pid: first_pid = pid
        if first_pid and pid != first_pid: died = True; break
        if page_ok(): ok = True; break
    if ok:
        time.sleep(8)
        if adb("shell", "pidof", PKG).strip() != first_pid: ok, died = False, True
    focus = " ".join(l.strip() for l in adb("shell", "dumpsys", "window").splitlines() if "mCurrentFocus" in l)
    line = "arranque %d: %s%s foco=%s" % (i, "ok" if ok else "FALHA", " (o processo saiu)" if died else "", focus)
    print(line, flush=True); res.append(line)
    if not ok:
        open(OUT + "/falha%d-saida.txt" % i, "w").write(adb("shell", "dumpsys", "activity", "exit-info", PKG))
        log = adb("logcat", "-b", "all", "-d")
        open(OUT + "/falha%d.log" % i, "w").write("\n".join(l for l in log.splitlines() if not re.search(r"SearchTargetUtil|bitmap_url", l))[-600000:])
        with open(OUT + "/falha%d.png" % i, "wb") as f: subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f)
open(OUT + "/arranques.txt", "w").write("\n".join(res) + "\n")
