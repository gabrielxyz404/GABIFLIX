#!/usr/bin/env python3
"""Novidades que o aviso de versão nova mostra, lidas de novidades/<app>/<versão do VERSAO>.txt e postas (escondidas) no corpo da release.
Formato do ficheiro: uma linha por novidade, «língua: texto» (pt, en, es, fr, de), no máximo 3 por língua; linhas com # são notas.
Uso: novidades.py tv 2.6  (sem ficheiro ou sem linhas não escreve nada)"""
import os, sys

RAIZ = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
LINGUAS = ("pt", "en", "es", "fr", "de")


def bloco(texto):
    conta, linhas = {}, []
    for linha in texto.splitlines():
        linha = linha.strip()
        lingua, _, resto = linha.partition(":")
        resto = resto.strip()
        if lingua not in LINGUAS or not resto or "-->" in resto:
            continue
        conta[lingua] = conta.get(lingua, 0) + 1
        if conta[lingua] <= 3:
            linhas.append(f"{lingua}: {resto}")
    return "<!-- novidades\n" + "\n".join(linhas) + "\n-->" if linhas else ""


if __name__ == "__main__":
    f = os.path.join(RAIZ, "novidades", sys.argv[1], sys.argv[2] + ".txt")
    if os.path.isfile(f):
        with open(f, encoding="utf-8") as h:
            saida = bloco(h.read())
        if saida:
            print(saida)
