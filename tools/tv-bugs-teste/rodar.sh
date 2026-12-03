#!/bin/bash
# percurso antes/depois da TV (fotos, rastro do foco, quadros lentos); as provas de fluidez e de navegação estão em tools/tv-fluidez-teste/
mkdir -p out
python3 novo/tools/tv-bugs-teste/percurso.py apks/base.apk antes out 1 2>&1 | tee out/log-antes.txt
python3 novo/tools/tv-bugs-teste/percurso.py apks/novo.apk depois out 1 2>&1 | tee out/log-depois.txt
