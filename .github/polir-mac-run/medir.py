#!/usr/bin/env python3
"""medir.py <FramePlay.app> <rótulo> <n> : tempo entre lançar o app e a tela de abertura sair (/tmp/fp-reveal, escrito pelo app instrumentado).
Cenários: atraso do HEAD do manifest de 0 e 1000 ms; arranque a frio (sem nada guardado) e a quente (segundo arranque, com o endereço guardado)."""
import json, os, statistics, subprocess, sys, time
app, label, n = sys.argv[1], sys.argv[2], int(sys.argv[3])
exe = os.path.join(app, "Contents/MacOS/FramePlay")
bid = subprocess.check_output(["/usr/libexec/PlistBuddy", "-c", "Print :CFBundleIdentifier", os.path.join(app, "Contents/Info.plist")], text=True).strip()
def reset():
    subprocess.run(["defaults", "delete", bid], stderr=subprocess.DEVNULL); subprocess.run(["defaults", "delete", "FramePlay"], stderr=subprocess.DEVNULL)
    subprocess.run(["killall", "cfprefsd"], stderr=subprocess.DEVNULL); time.sleep(1)
def once():
    try: os.remove("/tmp/fp-reveal")
    except FileNotFoundError: pass
    open("/tmp/site.log", "w").close()
    t0 = time.time(); p = subprocess.Popen([exe], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    r = None
    while time.time() - t0 < 40:
        if os.path.exists("/tmp/fp-reveal"):
            try: r = float(open("/tmp/fp-reveal").read()); break
            except ValueError: pass
        time.sleep(0.02)
    time.sleep(1.5)
    reqs = [l.split()[1:] for l in open("/tmp/site.log")]
    subprocess.run(["pkill", "-x", "FramePlay"]); p.wait(); time.sleep(1.5)
    return (None if r is None else round((r - t0) * 1000)), reqs
out = {"label": label, "bundle": bid, "cenarios": {}}
for delay in (0, 1000):
    open("/tmp/fp-delay", "w").write(str(delay))
    for mode in ("frio", "quente"):
        vals = []; last = []
        for i in range(n):
            if mode == "frio" or i == 0: reset(); 
            if mode == "quente" and i == 0:
                once()   # arranque que deixa o endereço guardado (não conta)
            ms, reqs = once(); vals.append(ms); last = reqs
        ok = [v for v in vals if v is not None]
        out["cenarios"]["head%dms-%s" % (delay, mode)] = {"ms": vals, "mediana": statistics.median(ok) if ok else None,
            "pedidos_raiz": sum(1 for r in last if r[1] == "/GABIFLIX/" or r[1] == "/GABIFLIX/index.html"), "pedidos_ui": sum(1 for r in last if r[1].startswith("/GABIFLIX/ui/")), "pedidos_total": len(last)}
        print(label, "head", delay, mode, vals, "mediana", out["cenarios"]["head%dms-%s" % (delay, mode)]["mediana"], flush=True)
json.dump(out, open("/tmp/medidas-%s.json" % label, "w"), indent=1)
