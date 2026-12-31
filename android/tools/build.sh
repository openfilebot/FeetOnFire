#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export ANDROID_HOME="${ANDROID_HOME:-/opt/sdk}"
foc="$(realpath "${FOC_DIR:-../../foc-local-first-android}")"
args=(--max-workers=3)
if [[ "$(uname -m)" == aarch64 ]]; then
  args+=("-Pandroid.aapt2FromMavenOverride=${AAPT2:-/usr/local/bin/aapt2}")
fi
(cd "$foc" && sh gradlew :foc-cache:assembleRelease "${args[@]}")
if [[ -n "${VETKEYS_DIR:-}" ]]; then
  bash tools/vetkeys.sh
fi
for abi in arm64-v8a x86_64; do
  test -s "app/src/main/jniLibs/$abi/libhaven_vetkeys.so" || {
    echo "Set VETKEYS_DIR and ANDROID_NDK_HOME for the first build." >&2
    exit 1
  }
done
sh gradlew check --max-workers=2
sh gradlew -p app "-PfocDir=$foc" "${args[@]}" testDebugUnitTest assembleDebug
apk=app/build/outputs/apk/debug/feetonfire-app-debug.apk
"$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --verbose "$apk"
install -Dm644 "$apk" build/FeetOnFire-debug.apk
sha256sum build/FeetOnFire-debug.apk
