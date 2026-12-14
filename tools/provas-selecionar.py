#!/usr/bin/env python3
"""Escolhe que provas do web-test.yml correr, pelos ficheiros que o ramo muda em relação à origin/main (tools/provas-mapa.json).
Uso: python3 tools/provas-selecionar.py [--tudo] [--ficheiros F1 F2 ...]   (sem --ficheiros: git diff --name-only origin/main...HEAD)
Escreve /tmp/provas-sel.txt (uma prova por linha, ou a palavra TUDO) e, se houver $GITHUB_OUTPUT, fluidez=sim|nao.
Qualquer falha ou ficheiro desconhecido -> TUDO (lado seguro). Nunca imprime nomes de ficheiros que não estejam no mapa."""
import re
import fnmatch, json, os, subprocess, sys

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SEL = os.environ.get("SEL_FILE", "/tmp/provas-sel.txt")

def sh(*a):
    return subprocess.run(a, cwd=RAIZ, capture_output=True, text=True)

def mudados():
    r = sh("git", "diff", "--name-only", "origin/main...HEAD")
    if r.returncode != 0:   # checkout raso: traz só um pouco de história (nunca --unshallow) e tenta de novo
        sh("git", "fetch", "--no-tags", "--depth=300", "origin", "main")
        r = sh("git", "diff", "--name-only", "origin/main...HEAD")
    alvo = ["origin/main...HEAD"]
    if r.returncode != 0:
        alvo = ["origin/main", "HEAD"]
        r = sh("git", "diff", "--name-only", "origin/main", "HEAD")   # sem base comum: diferença direta
    if r.returncode != 0:
        return None
    fs = [l.strip() for l in r.stdout.splitlines() if l.strip()]
    if "ui/index.html" in fs and so_versoes(sh("git", "diff", "-U0", *alvo, "--", "ui/index.html")):
        fs.remove("ui/index.html")   # o ui-versao.py só trocou ?v=: não é mudança partilhada
    return fs

def so_versoes(r):
    """True se a diferença do index.html só muda valores ?v= (feito pelo tools/ui-versao.py)."""
    if r.returncode != 0:
        return False
    tira = lambda l: re.sub(r"\?v=[^\"'&\s>]*", "?v=", l[1:])
    linhas = r.stdout.splitlines()
    menos = sorted(tira(l) for l in linhas if l.startswith("-") and not l.startswith("---"))
    mais = sorted(tira(l) for l in linhas if l.startswith("+") and not l.startswith("+++"))
    return bool(menos) and menos == mais

def casa(f, pads):
    return any(fnmatch.fnmatchcase(f, p) for p in pads)

def expandir(mapa, pads):
    out = []
    for p in pads:
        out += mapa["grupos"][p[1:]] if p.startswith("@") else [p]
    return out

def escolher(mapa, ficheiros):
    provas = {n: expandir(mapa, p) for n, p in mapa["provas"].items()}
    ligadas, fluidez, desconhecidos, ignorados = set(), False, 0, 0
    for f in ficheiros:
        if casa(f, mapa["tudo"]):
            return None, True, "tudo: %s toca em algo partilhado" % f
        achou = False
        for n, pads in provas.items():
            if casa(f, pads):
                ligadas.add(n); achou = True
        if casa(f, mapa["fluidez"]):
            fluidez = True; achou = True
        if achou:
            continue
        if casa(f, mapa["ignorar"]):
            ignorados += 1
        else:
            desconhecidos += 1
    if desconhecidos:
        return None, True, "tudo: %d ficheiro(s) fora do mapa" % desconhecidos
    return ligadas, fluidez, "%d ficheiro(s) sem efeito na web ignorados" % ignorados

def main():
    args = sys.argv[1:]
    mapa = json.load(open(os.path.join(RAIZ, "tools", "provas-mapa.json"), encoding="utf-8"))
    todas = list(mapa["provas"])
    if "--tudo" in args:
        ligadas, fluidez, motivo = None, True, "tudo: pedido (entrada manual)"
    else:
        try:
            fich = args[args.index("--ficheiros") + 1:] if "--ficheiros" in args else mudados()
            if fich is None:
                ligadas, fluidez, motivo = None, True, "tudo: não foi possível calcular a diferença para a origin/main"
            elif not fich:
                ligadas, fluidez, motivo = None, True, "tudo: nenhuma diferença para a origin/main"
            else:
                ligadas, fluidez, motivo = escolher(mapa, fich)
        except Exception as e:
            ligadas, fluidez, motivo = None, True, "tudo: erro no cálculo (%s)" % type(e).__name__
    if ligadas is None:
        ligadas = set(todas)
    print("selecao: %s" % motivo)
    print("provas ligadas (%d de %d): %s" % (len(ligadas), len(todas), " ".join(n for n in todas if n in ligadas) or "nenhuma"))
    print("passos de fluidez: %s" % ("sim" if fluidez else "nao"))
    with open(SEL, "w") as fh:
        fh.write("\n".join(n for n in todas if n in ligadas) + "\n")
    if os.environ.get("GITHUB_OUTPUT"):
        with open(os.environ["GITHUB_OUTPUT"], "a") as fh:
            fh.write("fluidez=%s\n" % ("sim" if fluidez else "nao"))

main()
