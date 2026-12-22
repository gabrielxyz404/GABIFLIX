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

def fechar_avisos():
    """o lançador do emulador às vezes «não responde» logo ao ligar: o aviso tapa a app e apanha o «voltar»"""
    adb("shell", "am", "broadcast", "-a", "android.intent.action.CLOSE_SYSTEM_DIALOGS")
    time.sleep(1)

def shot(name):
    fechar_avisos()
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

time.sleep(45)   # o emulador acabado de ligar ainda recria as apps (lançador a «não responder»)
adb("install", "-r", APK, check=True)
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")   # o lançador do emulador às vezes «não responde» e tapa a app
launch()
# as capturas saem em português: a app segue a língua do emulador (inglês) até se escolher outra
if wait("!!(window.FP&&FP.setLang&&document.querySelector('.fp-d-play'))", 120): js("localStorage.setItem('fp.lang','pt');location.reload()")
time.sleep(3)
check("ficha com «Transferir»", wait("!!document.querySelector('[data-fp=dl-btn]')", 120))
if fails:   # sem a ficha não há prova: guarda o que o sistema diz
    open(OUT + "/arranque.log", "w").write("\n".join(l for l in adb("logcat", "-b", "all", "-d").splitlines() if re.search(r"GF|gabiflix|AndroidRuntime|Fatal|DEBUG +:|libc +:|lowmemory|lmkd|Killing|am_kill|am_proc_died|am_crash|tombstone|signal [0-9]", l))[-150000:])
    open(OUT + "/saida.txt", "w").write(adb("shell", "dumpsys", "activity", "exit-info", PKG))   # porque é que o processo saiu, segundo o Android
time.sleep(3); shot("1-ficha")
js("document.querySelector('[data-fp=dl-btn]').click()")
check("folha com a qualidade", wait("!!document.querySelector('[data-fp=dl-q-normal]')", 40))
time.sleep(3); shot("2-folha")
js("document.querySelector('[data-fp=dl-go]').click()")
check("botão a transferir", wait("/A transferir · [1-9]/.test(document.querySelector('[data-fp=dl-btn]').innerText)", 60), js("document.body.innerText"))
shot("3-botao")
js("location.hash='#/transferencias'")
check("página: a transferir", wait("/[0-9] [MG]B de [0-9]/.test(%s)" % TEXT, 30), js(TEXT))
time.sleep(2)
shot("4-a-transferir")

airplane(True)
adb("shell", "am", "force-stop", PKG)
launch()
check("modo de avião: a app abre nas transferências", wait("%s.indexOf('Sem internet')>=0" % TEXT, 40), js("document.body.innerText"))
check("modo de avião: a transferência está lá, à espera", wait("/Filme de Teste/.test(%s) && /rede/.test(%s)" % (TEXT, TEXT), 30), js(TEXT))
shot("5-aviao-a-meio")

airplane(False)
check("a rede voltou: a app volta ao normal sozinha", wait("location.search.indexOf('gfoff')<0", 90))
time.sleep(5); js("location.hash='#/transferencias'")
check("acaba a transferência", wait("!!document.querySelector('.fp-dl-row[data-state=concluido]')", 260), js(TEXT))
starts = [int(x) for x in re.findall(r"VIDEO from (\d+)", server())]
check("continuou de onde estava (Range), não recomeçou", any(s > 0 for s in starts), starts)
time.sleep(2); shot("6-transferido")
js("location.hash='#/detail/movie/tt0000001'")
check("ficha: «Transferido»", wait("!!document.querySelector('[data-fp=dl-btn][data-state=concluido]')", 40), js("(document.querySelector('[data-fp=dl-btn]')||{}).innerText||''"))
time.sleep(3); shot("6b-ficha-transferido")
js("location.hash='#/transferencias'")

# os ficheiros não saem da app: sem root o adb não lista a pasta, a app não é depurável e nada aparece no armazenamento partilhado
DIR = "/data/data/%s/no_backup/transferencias" % PKG
def sh(c): return subprocess.run(["adb", "shell", c], capture_output=True, text=True).stdout.strip()
check("adb shell sem root", "uid=2000" in sh("id"), sh("id"))
r = sh("ls %s/v 2>&1" % DIR)
check("adb shell não lista a pasta", "Permission denied" in r, r)
r = sh("run-as %s ls 2>&1" % PKG)
check("a app não é depurável (run-as recusado)", "not debuggable" in r, r)
r = sh("content query --uri content://media/external/file --projection _data")
check("nada no MediaStore", ("Row:" in r or "No result" in r) and "transferencias" not in r, r[-500:])
r = sh("find /sdcard/ -path '*transferencias*' 2>/dev/null")
check("nada no armazenamento partilhado (o que o USB vê)", not r, r)

airplane(True)
adb("shell", "am", "force-stop", PKG)
launch()
check("sem rede: transferido à vista", wait("!!document.querySelector('.fp-dl-row[data-state=concluido]') && %s.indexOf('Sem internet')>=0" % TEXT, 40), js("document.body.innerText"))
time.sleep(2); shot("7-aviao-transferido")
def resumed(): return "PlayerActivity" in "".join(l for l in adb("shell", "dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in l)

def watch(secs, name):
    adb("logcat", "-c")
    js("document.querySelector('.fp-dl-row[data-state=concluido] .fp-dl-main').click()")
    time.sleep(secs)
    check(name + ": o leitor abre o ficheiro", resumed())
    shot(name)
    log = adb("logcat", "-d")
    open(OUT + "/" + name + ".log", "w").write("\n".join(l for l in log.splitlines() if re.search(r"GF|GabiFlix|PlayerActivity|VLC|vlc|legenda|transferid", l))[-60000:])
    for _ in range(6):
        if not resumed(): break
        fechar_avisos()
        adb("shell", "input", "keyevent", "4"); time.sleep(3)
    return log

def saved(more_than):
    """a posição guardada sem rede (ms), quando passar de more_than"""
    return wait("(function(){var p=JSON.parse(localStorage.getItem('fp.lib.pend.perfil-teste')||'{}').tt0000001;var t=p&&p.state.timeOffset;return t>%d?t:0})()" % more_than, 25) or 0

log = watch(35, "8-leitor-sem-rede")
check("legenda local carregada", "legendas transferidas: PT=1" in log, [l for l in log.splitlines() if "legenda" in l.lower()][-8:])
check("há inglês de reserva (o caso que caía ao retomar)", re.search(r"legendas transferidas: PT=1 DE=0 EN=[1-9]", log), [l for l in log.splitlines() if "legendas transferidas" in l])
check("o libVLC não carrega as legendas sozinho", "[sub0]" not in log, [l for l in log.splitlines() if "[sub0]" in l][:2])
check("legenda portuguesa válida e em uso", re.search(r"legendas PT v.lidas: 1 de 1", log), [l for l in log.splitlines() if "legenda" in l.lower()][-8:])
first = saved(15000)
check("ao sair, o progresso fica guardado sem rede", first, first)
adb("shell", "am", "force-stop", PKG)
launch()
check("reabrir sem rede: a transferência está lá", wait("!!document.querySelector('.fp-dl-row[data-state=concluido]')", 40))
watch(15, "8b-leitor-retomado")
second = saved(first + 3000)
check("retomou de onde estava (não do início)", second > first, (first, second))
airplane(False)
end = time.time() + 90
while time.time() < end and "PUT tt0000001" not in server(): time.sleep(3)
check("com rede o progresso é enviado", "PUT tt0000001" in server(), server()[-600:])
check("o vídeo sem extensão tocou mesmo (posição enviada > 5 s)", any(int(float(x)) > 5000 for x in re.findall(r"PUT tt0000001 ([0-9.]+)", server())), server()[-600:])
check("de volta ao site, a mesma página (um só «#»)", wait("location.search.indexOf('gfoff')<0 && location.href.split('#').length===2", 60), js("location.hash"))
time.sleep(3); shot("9-rede-voltou")
crash = adb("logcat", "-d", "-b", "crash")
check("sem crashes", PKG not in crash, crash[-1500:])
# só agora, com root: ver os nomes e tentar como outra app
adb("root"); time.sleep(5); adb("wait-for-device")
names = sh("ls %s/v %s/v/l" % (DIR, DIR)).split()
open(OUT + "/pasta.txt", "w").write(sh("ls -lR %s; ls -ld %s/v %s /data/data/%s/no_backup" % (DIR, DIR, DIR, PKG)))
check("um vídeo com nome ao acaso, sem extensão", any(re.fullmatch(r"[0-9a-f]{24}", n) for n in names), names)
check("nenhum nome com título ou extensão de vídeo", names and not [n for n in names if re.search(r"(?i)filme|teste|\.(mp4|mkv|avi|webm|ts)$", n)], names)
check("a legenda foi guardada", any(n.endswith(".srt") for n in names), names)
r = sh("su 10999 ls %s/v 2>&1" % DIR)
check("outra app (outro uid) não lista a pasta", "Permission denied" in r, r)
print("FALHAS:", fails)
sys.exit(1 if fails else 0)
