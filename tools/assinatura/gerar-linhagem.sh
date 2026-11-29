#!/bin/bash
# Gera a linhagem de rotação de chave (APK Signature Scheme v3): chave ANTIGA -> chave NOVA.
# uso: gerar-linhagem.sh <antigo.jks> <senha-antigo> <novo.p12 | cert-novo.pem> <senha-novo|-> <saida lineage.bin>
# Se o 3.º argumento for um .pem (só o certificado público), usa um keystore descartável com esse certificado: a linhagem só precisa da
# assinatura da chave ANTIGA sobre o certificado NOVO. A linhagem não é segredo (só tem certificados e assinaturas).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OLD="$1"; OLDPW="$2"; NEW="$3"; NEWPW="$4"; OUT="$5"
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT
if [[ "$NEW" == *.pem ]]; then
  NEWPW=$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 20)
  java "$HERE/CertSoKeystore.java" "$NEW" "$TMP/so-cert.p12" "$NEWPW" 2>&1 | grep -v "^Picked up" || true
  NEW="$TMP/so-cert.p12"
fi
export GF_OLD_PW="$OLDPW" GF_NEW_PW="$NEWPW"
# o antigo mantém tudo o que tinha (dados instalados, uid, permissões) e NÃO tem a capacidade de reversão: um APK assinado só com a chave antiga
# (que é pública) não é aceite por cima de um app que já passou para a chave nova
"$HERE/apksigner.sh" rotate --out "$OUT" \
  --old-signer --ks "$OLD" --ks-key-alias gabiflix --ks-pass env:GF_OLD_PW --key-pass env:GF_OLD_PW --set-rollback false \
  --new-signer --ks "$NEW" --ks-key-alias gabiflix --ks-pass env:GF_NEW_PW --key-pass env:GF_NEW_PW
"$HERE/apksigner.sh" lineage --in "$OUT" --print-certs
