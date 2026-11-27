#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 4 ]]; then
    echo "Uso: bash sign-apk.sh APK_SEM_ASSINATURA KEYSTORE ARQUIVO_DE_SENHA APK_DE_SAIDA" >&2
    exit 2
fi

source_apk=$1
keystore=$2
password_file=$3
output_apk=$4
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Defina ANDROID_HOME com o caminho do SDK Android}}
apksigner="$sdk/build-tools/36.0.0/apksigner"
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)

expected_fingerprint=$(python3 - "$root/public/.well-known/assetlinks.json" <<'PY'
import json
import sys

with open(sys.argv[1], encoding="utf-8") as file:
    statements = json.load(file)

target = next(item["target"] for item in statements if item["target"].get("package_name") == "br.com.curriculogamer.app")
print(target["sha256_cert_fingerprints"][0].replace(":", "").lower())
PY
)

"$apksigner" sign \
    --ks "$keystore" \
    --ks-key-alias curriculo-gamer \
    --ks-pass "file:$password_file" \
    --out "$output_apk" \
    "$source_apk"

certificate=$("$apksigner" verify --print-certs "$output_apk")
fingerprint=$(awk -F': ' '/^Signer #1 certificate SHA-256 digest: / { print tolower($2) }' <<< "$certificate")
if [[ "$fingerprint" != "$expected_fingerprint" ]]; then
    echo "O certificado do APK não corresponde ao Digital Asset Links do site." >&2
    exit 1
fi
