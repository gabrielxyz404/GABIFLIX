#!/bin/bash
# Gera os APK de teste (debug-signed, como nos outros testes de emulador): o "antes" (main) e o "depois" (esta branch), e os alvos da atualização (versionCode 999).
# uso: construir.sh <pasta do novo> <pasta da base>
set -euo pipefail
NOVO=$1; BASE=$2
mkdir -p apks
b() {  # pasta nome abis versionCode
  GABIFLIX_ABIS="$3" GABIFLIX_VERSION_CODE="$4" gradle -p "$1/android" assembleRelease --no-daemon -q
  cp "$1/android/app/build/outputs/apk/release/app-release.apk" "apks/$2.apk"
  ls -la "apks/$2.apk"
}
b "$BASE" base x86,x86_64 3
b "$NOVO" novo x86,x86_64 3
b "$NOVO" alvo-universal x86,x86_64 999
b "$NOVO" alvo-x86_64 x86_64 999
b "$NOVO" alvo-x86 x86 999
