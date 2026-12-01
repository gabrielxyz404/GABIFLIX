"""Compara, ecrã a ecrã, a app atual e a UI nova com os mesmos dados simulados (celular 412x915 e Mac 1440x900): % de píxeis diferentes e imagens lado a lado.
Uso: SHOTS=/tmp/out python3 paridade.py"""
import os, subprocess, sys, json
from imgdiff import compare
S = os.environ.get("SHOTS", "/tmp/claude-0/shots"); os.makedirs(S, exist_ok=True)
for t in ("try1.py", "try2.py", "try3.py"):
    subprocess.run([sys.executable, os.path.join(os.path.dirname(__file__), t)], check=True, env={**os.environ, "SHOTS": S})
res = {}
for prof in ("phone", "mac"):
    for ecr in ("home", "movie", "sheet", "series"):
        n = f"{prof}-{ecr}"; pct, sz = compare(f"{S}/old-{n}.png", f"{S}/new-{n}.png", f"{S}/lado-a-lado-{n}.png"); res[n] = round(pct, 2); print(f"{n}: {pct:.2f}%" + (" (tamanhos diferentes)" if sz else ""))
json.dump(res, open(f"{S}/paridade.json", "w"), indent=1)
sys.exit(0 if max(res.values()) < 1.5 else 1)
