#!/usr/bin/env bash
# Create a release keystore for Embersmith and print the signing variables to export.
# Usage: scripts/keystore.sh [path-to-jks] [alias]
# Passwords come from EMBERSMITH_KEYSTORE_PASSWORD / EMBERSMITH_KEY_PASSWORD or are prompted.
set -euo pipefail

cd "$(dirname "$0")/.."

KEYSTORE="${1:-release/embersmith-release.jks}"
ALIAS="${2:-${EMBERSMITH_KEY_ALIAS:-embersmith}}"
JAVA_HOME="${JAVA_HOME:-/home/unfayd/toolchains/jdk-21.0.13.1+2}"
KEYTOOL="${JAVA_HOME}/bin/keytool"
if [ ! -x "$KEYTOOL" ]; then
    KEYTOOL="$(command -v keytool || true)"
fi
if [ -z "$KEYTOOL" ]; then
    echo "keytool not found; set JAVA_HOME to a JDK 17+ install." >&2
    exit 1
fi

if [ -e "$KEYSTORE" ]; then
    echo "Refusing to overwrite existing keystore: $KEYSTORE" >&2
    exit 1
fi

if [ -z "${EMBERSMITH_KEYSTORE_PASSWORD:-}" ]; then
    read -rsp "Keystore password: " EMBERSMITH_KEYSTORE_PASSWORD
    echo
fi
if [ -z "${EMBERSMITH_KEY_PASSWORD:-}" ]; then
    EMBERSMITH_KEY_PASSWORD="$EMBERSMITH_KEYSTORE_PASSWORD"
fi
if [ "${#EMBERSMITH_KEYSTORE_PASSWORD}" -lt 6 ]; then
    echo "Keystore password must be at least 6 characters." >&2
    exit 1
fi

mkdir -p "$(dirname "$KEYSTORE")"
"$KEYTOOL" -genkeypair -v \
    -keystore "$KEYSTORE" \
    -alias "$ALIAS" \
    -keyalg RSA -keysize 4096 -validity 10000 \
    -storepass "$EMBERSMITH_KEYSTORE_PASSWORD" \
    -keypass "$EMBERSMITH_KEY_PASSWORD" \
    -dname "CN=Embersmith, OU=Mobile, O=Embersmith, C=US"

cat <<EOF

Keystore created: $(pwd)/$KEYSTORE
Back it up somewhere safe; losing it means you cannot update the installed release build.

Either export these before ./gradlew :app:assembleRelease:

  export EMBERSMITH_KEYSTORE_FILE=$(pwd)/$KEYSTORE
  export EMBERSMITH_KEYSTORE_PASSWORD='<keystore password>'
  export EMBERSMITH_KEY_ALIAS=$ALIAS
  export EMBERSMITH_KEY_PASSWORD='<key password>'

or create ./keystore.properties (git-ignored):

  storeFile=$KEYSTORE
  storePassword=<keystore password>
  keyAlias=$ALIAS
  keyPassword=<key password>
EOF
