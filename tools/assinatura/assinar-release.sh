#!/bin/bash
# Assina o APK de release com a chave NOVA e a linhagem (rotação v3), e confere o resultado.
# Sem v1 (JAR): o apksig só deixa assinar v1 com linhagem se a chave ANTIGA também assinar, e queremos que ela nunca mais assine. O minSdk é 24, que já lê v2.
# uso: assinar-release.sh <apk sem assinatura> <keystore novo> <linhagem> <saida.apk>   (senha em GABIFLIX_KEYSTORE_PASSWORD)
# Falha se o APK sair com outro certificado que não o NOVO fixado em impressoes.env, ou sem a chave antiga na linhagem.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
IN="$1"; KS="$2"; LIN="$3"; OUT="$4"
: "${GABIFLIX_KEYSTORE_PASSWORD:?falta a senha do keystore (segredo GABIFLIX_KEYSTORE_PASSWORD)}"
# impressões esperadas: as fixadas no repositório, ou (só nos testes) as passadas por ambiente
source "$HERE/impressoes.env"
NOVO="${GF_ESPERADO_NOVO:-$FRAMEPLAY_CERT_NOVO_SHA256}"
ANTIGO="${GF_ESPERADO_ANTIGO:-$FRAMEPLAY_CERT_ANTIGO_SHA256}"
"$HERE/apksigner.sh" sign --ks "$KS" --ks-key-alias gabiflix --ks-pass env:GABIFLIX_KEYSTORE_PASSWORD --key-pass env:GABIFLIX_KEYSTORE_PASSWORD \
  --lineage "$LIN" --min-sdk-version 28 --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --out "$OUT" "$IN"
V=$("$HERE/apksigner.sh" verify --verbose --print-certs "$OUT")
echo "$V" | grep -E "Verifies|Verified using|certificate SHA-256|rotation" || true
echo "$V" | grep -q "^Verifies" || { echo "::error::o APK assinado não verifica"; exit 1; }
echo "$V" | grep -q "v3 scheme (APK Signature Scheme v3): true" || { echo "::error::falta a assinatura v3"; exit 1; }
SIG=$(echo "$V" | grep -i "certificate SHA-256 digest" | head -1 | sed 's/.*: //' | tr -d ' :' | tr 'A-F' 'a-f')
[ "$SIG" = "$NOVO" ] || { echo "::error::o APK saiu com o certificado $SIG, não com o novo ($NOVO)"; exit 1; }
L=$("$HERE/apksigner.sh" lineage --in "$LIN" --print-certs | tr -d ' :' | tr 'A-F' 'a-f')
echo "$L" | grep -q "$ANTIGO" && echo "$L" | grep -q "$NOVO" || { echo "::error::a linhagem não liga o certificado antigo ao novo"; exit 1; }
echo "OK: assinado com o certificado novo $NOVO, linhagem com o antigo $ANTIGO"
