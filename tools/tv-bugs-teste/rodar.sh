#!/bin/bash
# $1 = nome do branch (tv-bugs-run-...): "modelos" no nome corre só as fotos dos modelos; senão o percurso antes/depois
mkdir -p out
if [[ "$1" == *modelos* ]]; then
  export BOTOES=${BOTOES:-} MODELOS=${MODELOS:-3,4,5}
  python3 novo/tools/tv-bugs-teste/modelos.py apks/novo.apk out/modelos 2>&1 | tee out/log-modelos.txt
else
  python3 novo/tools/tv-bugs-teste/percurso.py apks/base.apk antes out 1 2>&1 | tee out/log-antes.txt
  python3 novo/tools/tv-bugs-teste/percurso.py apks/novo.apk depois out 1 2>&1 | tee out/log-depois.txt
fi
