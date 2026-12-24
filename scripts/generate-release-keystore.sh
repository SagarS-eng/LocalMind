#!/usr/bin/env bash
set -euo pipefail

KEYSTORE_PATH="${1:-release-key.jks}"
ALIAS="${2:-localmind-release}"

if [ -f "$KEYSTORE_PATH" ]; then
  echo "Keystore already exists at $KEYSTORE_PATH"
  exit 1
fi

keytool -genkeypair -v \
  -keystore "$KEYSTORE_PATH" \
  -alias "$ALIAS" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -dname "CN=LocalMind Department,O=Institution,C=IN"

echo "Generated $KEYSTORE_PATH. Copy keystore.properties.example to keystore.properties and fill in passwords."
