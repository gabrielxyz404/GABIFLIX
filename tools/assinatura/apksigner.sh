#!/bin/bash
# Localiza e corre o apksigner do Android SDK (build-tools mais recente). uso: apksigner.sh <argumentos do apksigner>
set -euo pipefail
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
BT=$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
[ -n "$BT" ] && [ -x "${BT}apksigner" ] || { echo "apksigner não encontrado (ANDROID_HOME=$SDK)" >&2; exit 2; }
exec "${BT}apksigner" "$@"
