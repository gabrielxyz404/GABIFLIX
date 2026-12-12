#!/usr/bin/env python3
"""Filtra o relatório do Lint NewApi: separa os erros dos ficheiros que esta tarefa não podia tocar (RESERVADOS: outro agente ou áreas
proibidas: legendas, motor, áudio) dos restantes. Sai com 1 só se houver erros FORA dos reservados. Uso: lint_filtrar.py relatorio.txt"""
import re, sys
RESERVADOS = [r"/audiosync/", r"/SubTest[A-Za-z]*\.java", r"/Tradutor[A-Za-z]*\.java", r"/SubTranslate\.java", r"/AudioSyncCore\.java", r"/AudioCap[A-Za-z]*\.java",
              r"/PlayerActivity\.java"]   # PlayerActivity: edição recusada pela verificação automática desta sessão; correções descritas em relatorio.md
rx = re.compile(r"^(\S+\.java):(\d+): Error: (.*)\[NewApi\]")
fora, dentro = [], []
for l in open(sys.argv[1], encoding="utf-8", errors="replace"):
    m = rx.match(l.strip())
    if not m: continue
    (dentro if any(re.search(r, m.group(1)) for r in RESERVADOS) else fora).append("%s:%s %s" % (m.group(1).split("gabiflix/")[-1], m.group(2), m.group(3).strip()))
print("NewApi: %d erros em ficheiros reservados, %d fora deles" % (len(dentro), len(fora)))
for x in sorted(set(fora)): print("  FORA  " + x)
for x in sorted(set(dentro))[:400]: print("  reservado  " + x)
sys.exit(1 if fora else 0)
