#!/usr/bin/env python3
"""python3 tools/publicar/test_novidades.py"""
import novidades

assert novidades.bloco("# nota\npt: Um.\nen: One.\nxx: não\npt:\npt: Fecha --> já") == "<!-- novidades\npt: Um.\nen: One.\n-->"
assert novidades.bloco("pt: 1\npt: 2\npt: 3\npt: 4").count("pt:") == 3
assert novidades.bloco("# só notas\n") == ""
print("ok")
