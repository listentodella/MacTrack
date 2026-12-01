#!/usr/bin/env bash
set -euo pipefail

: "${DROIDPAD_KEYSTORE_BASE64:?Configure the APK signing secrets}"
: "${DROIDPAD_KEYSTORE_PASSWORD:?Configure the keystore password}"
: "${DROIDPAD_KEY_ALIAS:?Configure the signing key alias}"
: "${DROIDPAD_KEY_PASSWORD:?Configure the signing key password}"
: "${DROIDPAD_VERSION:?Set the APK version}"
: "${ANDROID_HOME:?Set the Android SDK location}"

if [[ ! "$DROIDPAD_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+([.-][A-Za-z0-9]+)*$ ]]; then
    echo 'Invalid APK version' >&2
    exit 1
fi

DROIDPAD_BUILD_TOOLS="${DROIDPAD_BUILD_TOOLS:-${ANDROID_HOME}/build-tools/36.0.0}"
DROIDPAD_UNSIGNED_APK="${DROIDPAD_UNSIGNED_APK:-app/build/outputs/apk/release/app-release-unsigned.apk}"
DROIDPAD_DIST_DIR="${DROIDPAD_DIST_DIR:-dist}"
umask 077
DROIDPAD_SIGN_DIR=$(mktemp -d "${RUNNER_TEMP:-${TMPDIR:-/tmp}}/droidpad-sign.XXXXXX")
trap 'rm -rf "$DROIDPAD_SIGN_DIR"' EXIT

printf '%s' "$DROIDPAD_KEYSTORE_BASE64" | base64 --decode > "$DROIDPAD_SIGN_DIR/signing.jks"
mkdir -p "$DROIDPAD_DIST_DIR"
DROIDPAD_SIGNED_APK="$DROIDPAD_DIST_DIR/DroidPad-${DROIDPAD_VERSION}.apk"
"$DROIDPAD_BUILD_TOOLS/zipalign" -f -P 16 4 "$DROIDPAD_UNSIGNED_APK" "$DROIDPAD_SIGN_DIR/aligned.apk"
"$DROIDPAD_BUILD_TOOLS/apksigner" sign \
    --ks "$DROIDPAD_SIGN_DIR/signing.jks" \
    --ks-key-alias "$DROIDPAD_KEY_ALIAS" \
    --ks-pass env:DROIDPAD_KEYSTORE_PASSWORD \
    --key-pass env:DROIDPAD_KEY_PASSWORD \
    --out "$DROIDPAD_SIGNED_APK" "$DROIDPAD_SIGN_DIR/aligned.apk"
"$DROIDPAD_BUILD_TOOLS/apksigner" verify --verbose --print-certs "$DROIDPAD_SIGNED_APK"
"$DROIDPAD_BUILD_TOOLS/zipalign" -c -P 16 4 "$DROIDPAD_SIGNED_APK"
(
    cd "$DROIDPAD_DIST_DIR"
    sha256sum "DroidPad-${DROIDPAD_VERSION}.apk" > "DroidPad-${DROIDPAD_VERSION}.apk.sha256"
)
