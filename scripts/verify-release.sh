#!/usr/bin/env bash
set -euo pipefail
apk=${1:?Pass the signed APK}
expected_code=${2:?Pass the Android version code}
expected_name=${3:?Pass the Android version name}
export PATH="${ANDROID_HOME:?}/build-tools/37.0.0:$PATH"
legacy=77373b710625afb5beb8b2eed409ebcbecab2b48311539874c5b5fe0d3b7ec79
production=c778578003430f547c54a099d777fb915166ea2b023c96147aa6d3bf7daab8e2
badging=$(aapt dump badging "$apk")
grep -Fq "package: name='com.groove.music' versionCode='$expected_code' versionName='$expected_name'" <<<"$badging"
if grep -q '^application-debuggable' <<<"$badging"; then echo "Debug APK refused"; exit 1; fi
zipalign -c -P 16 4 "$apk"
apksigner verify "$apk"
lineage=$(apksigner lineage --in "$apk" --print-certs -v)
grep -Fq "Signer #1 in lineage certificate SHA-256 digest: $legacy" <<<"$lineage"
grep -Fq "Signer #2 in lineage certificate SHA-256 digest: $production" <<<"$lineage"
[[ $(grep -c 'in lineage certificate SHA-256 digest:' <<<"$lineage") == 2 ]]
original=$(sed '/^Signer #2 /,$d' <<<"$lineage")
grep -Fqx 'Has installed data capability: true' <<<"$original"
grep -Fqx 'Has rollback capability      : false' <<<"$original"
for api in {26..37}; do
  result=$(apksigner verify --min-sdk-version "$api" --max-sdk-version "$api" --verbose --print-certs "$apk")
  grep -Fqx 'Number of signers: 1' <<<"$result"
  fingerprints=$(awk '/certificate SHA-256 digest:/{print $NF}' <<<"$result")
  if (( api >= 33 )); then
    # Build Tools 37 reports both the rotated signer and its v3 fallback.
    grep -Fqx "V3.1 Signer: (minSdkVersion=33, maxSdkVersion=2147483647) certificate SHA-256 digest: $production" <<<"$result"
    grep -Fqx "V3.0 Signer: (minSdkVersion=24, maxSdkVersion=32) certificate SHA-256 digest: $legacy" <<<"$result"
    [[ "$fingerprints" == "$production"$'\n'"$legacy" ]]
    echo "Verified API $api production"
  else
    [[ "$fingerprints" == "$legacy" ]]
    echo "Verified API $api legacy"
  fi
done
sha256sum "$apk"
