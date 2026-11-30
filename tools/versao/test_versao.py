#!/usr/bin/env python3
import os
import subprocess
import sys
import tempfile

aqui = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, aqui)
from versao import ler

raiz = os.path.join(aqui, "..", "..", "VERSAO")
fails = 0


def check(nome, got, want):
    global fails
    ok = got == want
    print(("ok    " if ok else "FALHA ") + nome + ": " + repr(got) + ("" if ok else " (esperado " + repr(want) + ")"))
    fails += not ok


def com(texto):
    with tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False, encoding="utf-8") as f:
        f.write(texto)
    try:
        return ler(f.name)
    except ValueError:
        return "ERRO"
    finally:
        os.unlink(f.name)


check("VERSAO do repositório é X.Y", bool(ler(raiz)) and ler(raiz).count("."), 1)
check("2.6", com("2.6\n"), "2.6")
check("1.0 (futuro)", com("1.0"), "1.0")
check("espaços e fim de linha", com("  2.6 \r\n"), "2.6")
check("formato antigo 1.0.110 recusado", com("1.0.110"), "ERRO")
check("vazio recusado", com(""), "ERRO")
check("texto recusado", com("Versão 2.6"), "ERRO")
check("2.10 aceite como texto X.Y", com("2.10"), "2.10")
out = subprocess.run([sys.executable, os.path.join(aqui, "versao.py")], capture_output=True, text=True)
check("CLI imprime a versão do VERSAO", out.stdout.strip(), ler(raiz))
sys.exit(1 if fails else 0)
