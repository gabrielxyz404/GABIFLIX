#!/bin/bash
# As releases de mentira (test-release: o layout novo; test-release-antiga: só os dois universais, como as de hoje) e o site da raiz leve.
set -euo pipefail
R=test-release; A=test-release-antiga
mkdir -p $R $A
cp apks/alvo-universal.apk $R/FramePlay.apk; cp apks/alvo-universal.apk $R/GabiFlix.apk
cp apks/alvo-x86_64.apk $R/FramePlay-x86_64.apk; cp apks/alvo-x86.apk $R/FramePlay-x86.apk
# processadores que este aparelho NÃO tem: se o app os descarregasse, a instalação falharia (o conteúdo é lixo de propósito)
for f in FramePlay-arm64-v8a.apk FramePlay-armeabi-v7a.apk; do printf 'NAO-ERA-PARA-ESTE-PROCESSADOR' > $R/$f; done
cp apks/alvo-universal.apk $A/FramePlay.apk; cp apks/alvo-universal.apk $A/GabiFlix.apk
python3 tools/atualizar-abi-test/release.py $R android "FramePlay para Android" FramePlay.apk GabiFlix.apk FramePlay-arm64-v8a.apk FramePlay-armeabi-v7a.apk FramePlay-x86_64.apk FramePlay-x86.apk
python3 tools/atualizar-abi-test/release.py $R tv "FramePlay para TV" FramePlay.apk GabiFlix.apk FramePlay-armeabi-v7a.apk FramePlay-arm64-v8a.apk FramePlay-x86_64.apk FramePlay-x86.apk
python3 tools/atualizar-abi-test/release.py $A android "FramePlay para Android" FramePlay.apk GabiFlix.apk
python3 tools/atualizar-abi-test/release.py $A tv "FramePlay para TV" FramePlay.apk GabiFlix.apk
# o site com a raiz só um desvio (como vai ficar depois de a app antiga sair): só o que a UI própria usa
rm -rf site-leve; mkdir -p site-leve
for d in ui fonts favicons data images; do [ -e $d ] && cp -r $d site-leve/; done
cp manifest.json site-leve/ 2>/dev/null || true
printf '<!doctype html><meta charset="utf-8"><script>location.replace("ui/"+location.search+location.hash)</script>' > site-leve/index.html
ls -la $R $A | head -30
