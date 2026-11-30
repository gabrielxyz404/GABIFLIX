#!/usr/bin/env python3
"""Versão mostrada ao utilizador (celular, TV e Mac): lida do ficheiro VERSAO na raiz do repositório.

Uso: versao.py [CAMINHO_DO_VERSAO]   (por omissão, o VERSAO da raiz)
Imprime "X.Y" ou falha se o ficheiro não tiver exatamente esse formato.
A versão NÃO sobe sozinha: só muda quando alguém edita o VERSAO (por exemplo "2.6" -> "1.0").
O número do build (marcador escondido "<!-- build 1.0.N -->", o run do CI) continua a subir em cada publicação:
é ele que faz os apps detetarem a atualização, seja qual for a versão mostrada.
"""
import os
import re
import sys

PADRAO = re.compile(r"\d+\.\d+")


def ler(caminho=None):
    if caminho is None:
        caminho = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "VERSAO")
    with open(caminho, encoding="utf-8") as f:
        v = f.read().strip()
    if not PADRAO.fullmatch(v):
        raise ValueError("VERSAO inválido (esperava X.Y, por exemplo 2.6): %r" % v)
    return v


if __name__ == "__main__":
    try:
        print(ler(sys.argv[1] if len(sys.argv) > 1 else None))
    except (OSError, ValueError) as e:
        print("::error::%s" % e)
        sys.exit(1)
