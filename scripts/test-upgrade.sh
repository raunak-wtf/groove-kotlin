#!/usr/bin/env bash
# One-time rotation test on a designated device populated with test data.
set -euo pipefail
[[ "${1:-}" == --test-device ]] || { echo "Usage: $0 --test-device SERIAL CANDIDATE.apk" >&2; exit 2; }
serial=${2:?Specify the test device serial}
apk=${3:?Specify the signed candidate APK}
pkg=com.groove.music
prior=19ecb672c7c3f5c8838f21e8745d474efde7f28f379609e3d93494065285dd6f
adb=("${ANDROID_HOME:?}/platform-tools/adb" -s "$serial")
base=$(cd "$(dirname "$0")/.." && pwd)
code=$(awk '/versionCode =/{print $3}' "$base/app/build.gradle.kts")
version=$(awk '/versionName =/{gsub(/"/,"",$3);print $3}' "$base/app/build.gradle.kts")
"$base/scripts/verify-release.sh" "$apk" "$code" "$version"

# Match a single installed, unsplit APK and capture the primary user's identity.
installed_hash() {
  local path
  path=$("${adb[@]}" shell pm path --user 0 "$pkg" | tr -d '\r')
  [[ "$path" =~ ^package:/data/app/[a-zA-Z0-9._~/+=-]+/base\.apk$ ]] || return 1
  "${adb[@]}" shell sha256sum "${path#package:}" | awk '{print $1}'
}
identity() {
  local uid first
  uid=$("${adb[@]}" shell pm list packages --user 0 -U "$pkg" | tr -d '\r' | awk -v pkg="package:$pkg" '$1==pkg{print $2}')
  first=$("${adb[@]}" shell dumpsys package "$pkg" | tr -d '\r' | sed -n 's/^ *firstInstallTime=//p' | sed -n '1p')
  [[ "$uid" =~ ^uid:[0-9]+$ && -n "$first" ]] || return 1
  echo "$uid $first"
}
[[ $("${adb[@]}" shell am get-current-user | tr -d '\r') == 0 ]]
[[ $(installed_hash) == "$prior" ]] || { echo "Expected the published v0.42.2 test installation" >&2; exit 1; }
before=$(identity)
"${adb[@]}" install -r "$apk"
after=$(identity)
[[ "$before" == "$after" && $(installed_hash) == "$(sha256sum "$apk" | awk '{print $1}')" ]]
echo "APK replaced in place. UID and first install time unchanged. Check account, downloads, messages and playback in Groove."
