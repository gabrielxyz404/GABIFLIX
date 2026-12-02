#!/bin/bash
mkdir -p out
python3 novo/tools/tv-modelo4-teste/percurso.py apks/novo.apk out 2>&1 | tee out/log.txt
