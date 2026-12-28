#!/usr/bin/env bash
set -euo pipefail
tag=${1:?Expected a version tag like v5.2.5}
if [[ ! "$tag" =~ ^v([1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$ ]]; then
  echo "Invalid version tag: $tag" >&2
  exit 1
fi
code=$(( BASH_REMATCH[1]*1000000 + BASH_REMATCH[2]*1000 + BASH_REMATCH[3] ))
if (( code > 2100000000 )); then
  echo "versionCode exceeds Android limit" >&2
  exit 1
fi
tools="${ANDROID_HOME:?}/build-tools/34.0.0"
if [[ ! -x "$tools/apksigner" || ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ]]; then
  sdkmanager "platforms;android-35" "build-tools;34.0.0"
fi
gradle -p android-companion :app:assembleRelease --no-daemon \
  -PnavVersionName="${tag#v}" -PnavVersionCode="$code"
apk=android-companion/app/build/outputs/apk/release/amazfit-balance2-nav.apk
cert=$("$tools/apksigner" verify --print-certs "$apk")
grep -Fx 'Signer #1 certificate SHA-256 digest: 7e85a88d2de3cd6aa37d88a5ea8a9083bb51876c4496ad02cfc934b61701bf7e' <<< "$cert"
info=$("$tools/aapt" dump badging "$apk")
grep -F "package: name='id.amazfit.navcompanion' versionCode='$code' versionName='${tag#v}'" <<< "$info"
mkdir -p dist
cp "$apk" dist/amazfit-balance2-nav.apk
(cd dist && sha256sum amazfit-balance2-nav.apk > amazfit-balance2-nav.apk.sha256)
