#!/bin/bash
# Gera, assina e confere os APK de uma publicação do Android. Usado pelo android.yml (e pelo ensaio dele numa branch).
#   montar.sh construir <tv 0|1> <android 0|1>   gradle: universal + um leve por processador (só os que as releases pedidas levam) -> apks-sem-assinatura/
#   montar.sh assinar                             assina cada um com a chave nova + linhagem (segredos no ambiente) -> out/
#   montar.sh conferir <tv 0|1> <android 0|1>     confere nomes, processadores, tamanhos e versão de cada APK (falha se algo não bate)
#
# O que cada release leva:
#   FramePlay.apk              universal (arm64-v8a + armeabi-v7a): o que as apps já instaladas procuram e o das instalações à mão
#   GabiFlix.apk               cópia idêntica dele, para as apps ainda mais antigas (D8: sai quando as apps já procurarem outro nome)
#   FramePlay-arm64-v8a.apk    release "android": só as bibliotecas de 64 bits (o telemóvel, S26 Ultra)
#   FramePlay-armeabi-v7a.apk  release "tv": só as de 32 bits (Fire TV Stick 4K Max, 1.ª e 2.ª geração: a Amazon lista-os como 32 bits)
#   FramePlay-x86_64.apk       as duas releases: só x86_64 (boxes Intel, emuladores); as apps só o escolhem em aparelhos x86_64 (ApkChoice, Build.SUPPORTED_ABIS)
set -euo pipefail
cmd="${1:?uso: montar.sh construir|assinar|conferir}"
TV="${2:-1}"; ANDROID="${3:-1}"
UNIV_ABIS="arm64-v8a,armeabi-v7a"

construir() {
  mkdir -p apks-sem-assinatura
  build() {   # nome abis
    echo "::group::gradle assembleRelease ($1: $2)"
    FRAMEPLAY_ABIS="$2" gradle -p android assembleRelease --no-daemon 2>&1 | tee -a build.log
    cp android/app/build/outputs/apk/release/app-release-unsigned.apk "apks-sem-assinatura/$1.apk"
    echo "::endgroup::"
  }
  build FramePlay "$UNIV_ABIS"
  [ "$ANDROID" = 1 ] && build FramePlay-arm64-v8a arm64-v8a
  [ "$TV" = 1 ] && build FramePlay-armeabi-v7a armeabi-v7a
  build FramePlay-x86_64 x86_64
  ls -la apks-sem-assinatura
}

assinar() {
  : "${GABIFLIX_KEYSTORE_BASE64:?falta o keystore}"
  mkdir -p out
  P12="${RUNNER_TEMP:-/tmp}/frameplay.p12"
  printf '%s' "$GABIFLIX_KEYSTORE_BASE64" | base64 -d > "$P12"
  trap 'rm -f "$P12"' EXIT
  for f in apks-sem-assinatura/*.apk; do
    n="$(basename "$f")"
    tools/assinatura/assinar-release.sh "$f" "$P12" android/keystore/lineage.bin "out/$n"
  done
  # cópia idêntica com o nome antigo: os apps já instalados e os links antigos ainda apontam para GabiFlix.apk
  cp out/FramePlay.apk out/GabiFlix.apk
  cmp out/FramePlay.apk out/GabiFlix.apk
  ls -la out
}

abis_de() { unzip -Z1 "$1" | sed -n 's#^lib/\([^/]*\)/.*#\1#p' | sort -u | tr '\n' ' '; }

conferir() {
  fail=0
  check() { if [ "$2" = "$3" ]; then echo "ok: $1 = $3"; else echo "::error::$1: esperava '$3', deu '$2'"; fail=1; fi; }
  BT=$(ls -d "${ANDROID_HOME:-/usr/local/lib/android/sdk}"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
  U=out/FramePlay.apk
  check "processadores do universal" "$(abis_de $U)" "arm64-v8a armeabi-v7a "
  check "GabiFlix.apk igual ao universal" "$(cmp -s out/GabiFlix.apk $U && echo igual || echo diferente)" "igual"
  us=$(stat -c %s $U)
  if [ "$ANDROID" = 1 ]; then
    f=out/FramePlay-arm64-v8a.apk
    check "processadores do leve do telemóvel" "$(abis_de $f)" "arm64-v8a "
    check "leve do telemóvel menor que 70 % do universal" "$([ $(stat -c %s $f) -lt $((us*70/100)) ] && echo sim || echo nao)" "sim"
  fi
  if [ "$TV" = 1 ]; then
    f=out/FramePlay-armeabi-v7a.apk
    check "processadores do leve da TV" "$(abis_de $f)" "armeabi-v7a "
    check "leve da TV menor que 70 % do universal" "$([ $(stat -c %s $f) -lt $((us*70/100)) ] && echo sim || echo nao)" "sim"
  fi
  f=out/FramePlay-x86_64.apk
  check "processadores do leve x86_64" "$(abis_de $f)" "x86_64 "
  check "leve x86_64 menor que 70 % do universal" "$([ $(stat -c %s $f) -lt $((us*70/100)) ] && echo sim || echo nao)" "sim"
  # a mesma versão (versionCode) e o mesmo pacote em todos: só muda o processador
  if [ -n "$BT" ]; then
    ref=""
    for f in out/*.apk; do
      b=$("${BT}aapt2" dump badging "$f" | grep -E "^package:" | sed "s/ platformBuildVersion.*//")
      [ -z "$ref" ] && ref="$b"
      check "pacote e versionCode de $(basename $f)" "$b" "$ref"
    done
    echo "$ref"
  fi
  ls -la out
  [ "$fail" = 0 ] || exit 1
}

case "$cmd" in
  construir) construir ;;
  assinar) assinar ;;
  conferir) conferir ;;
  *) echo "uso: montar.sh construir|assinar|conferir" >&2; exit 2 ;;
esac
