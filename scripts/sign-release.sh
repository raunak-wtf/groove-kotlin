#!/usr/bin/env bash
# Run on the signing workstation against a trusted, locally built unsigned APK.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
export PATH="${ANDROID_HOME:?}/build-tools/37.0.0:$PATH"
keys="${GROOVE_SIGNING_DIR:-$HOME/.config/groove-release}"
version=$(awk '/versionName =/{gsub(/"/,"",$3);print $3}' app/build.gradle.kts)
code=$(awk '/versionCode =/{print $3}' app/build.gradle.kts)
out="Groove-$version.apk"
[[ ! -e "$out" ]] || { echo "$out already exists"; exit 1; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
apksigner sign --out "$tmp/signed.apk" --v4-signing-enabled false \
  --lineage "$keys/rotation.bin" --rotation-min-sdk-version 33 \
  --ks "$keys/legacy.jks" --ks-key-alias androiddebugkey --ks-pass pass:android \
  --next-signer --ks "$keys/production.p12" --ks-key-alias groove --ks-pass "file:$keys/apk.pass" \
  app/build/outputs/apk/release/app-release-unsigned.apk
scripts/verify-release.sh "$tmp/signed.apk" "$code" "$version"
mv "$tmp/signed.apk" "$out"
