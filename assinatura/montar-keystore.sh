#!/usr/bin/env bash
# Une a chave privada (segredos KEYSTORE_B64 e KEYSTORE_SENHA) ao certificado
# público e grava um keystore PKCS12 temporário. Alias: app.
# Uso: montar-keystore.sh <arquivo-de-saida>
set -euo pipefail
umask 077

saida="${1:?informe o arquivo de saída}"
: "${KEYSTORE_B64:?segredo ausente}" "${KEYSTORE_SENHA:?segredo ausente}"
export KEYSTORE_SENHA
certificado="$(dirname "$0")/certificado.pem"

temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT

printf '%s' "$KEYSTORE_B64" | base64 -d > "$temp/chave.p12"
openssl pkcs12 -in "$temp/chave.p12" -nocerts -passin env:KEYSTORE_SENHA \
  -passout env:KEYSTORE_SENHA -out "$temp/chave.pem"
openssl pkcs12 -export -name app -inkey "$temp/chave.pem" -in "$certificado" \
  -passin env:KEYSTORE_SENHA -passout env:KEYSTORE_SENHA -out "$saida"
