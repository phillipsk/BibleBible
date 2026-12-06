#!/usr/bin/env bash
set -euo pipefail

# Build, verify, and install the side-by-side BibleBible V3 variant
# (email.kevinphillips.biblebible.v3) without touching prod or .debug.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

detect_android_serial() {
  local connected
  connected="$(adb devices | awk '$2 == "device" {print $1}')"
  if [[ -z "$connected" ]]; then
    echo ""
    return
  fi
  for preferred in R5CN20PDLEX RFCX6079CEY; do
    if grep -qx "$preferred" <<< "$connected"; then
      echo "$preferred"
      return
    fi
  done
  awk 'NR==1{print}' <<< "$connected"
}

ANDROID_SERIAL="${ANDROID_SERIAL:-$(detect_android_serial)}"
IOS_DEST_UDID="${IOS_DEST_UDID:-00008110-000C45361E6A801E}"
IOS_COREDEVICE_ID="${IOS_COREDEVICE_ID:-95CDFEC8-C23D-5FB7-842F-D406A6630AA6}"
ASC_KEY_PATH="${ASC_KEY_PATH:-/Users/phillipsk7461/Desktop/BibleBible-Cloud-Signing/AuthKey_8WY897B3M2.p8}"
ASC_KEY_ID="${ASC_KEY_ID:-8WY897B3M2}"
ASC_ISSUER_ID="${ASC_ISSUER_ID:-73b0ed16-6145-4448-81fc-4123f13cf3de}"

MODE="${1:-all}"
cd "$REPO_ROOT"

install_android() {
  echo "==> Assembling Android v3Debug APK..."
  ./gradlew :androidApp:assembleV3Debug --console=plain
  local apk="androidApp/build/outputs/apk/v3Debug/androidApp-v3Debug.apk"
  local aapt2
  aapt2="$(ls -1 "$HOME"/Library/Android/sdk/build-tools/*/aapt2 | sort -V | tail -n 1)"
  local badging
  badging="$("$aapt2" dump badging "$apk")"
  grep -E "^(package:|application-label:|application-label-en)" <<< "$badging" || true
  if [[ -n "$ANDROID_SERIAL" ]] && adb devices | awk '{print $1}' | grep -qx "$ANDROID_SERIAL"; then
    echo "==> Installing $apk onto Samsung ($ANDROID_SERIAL)..."
    adb -s "$ANDROID_SERIAL" install -r --user 0 "$apk"
    adb -s "$ANDROID_SERIAL" shell am start --user 0 -n "email.kevinphillips.biblebible.v3/email.kevinphillips.biblebible.MainActivity"
  else
    echo "No connected Android device found; built $apk cleanly."
  fi
}

install_ios() {
  echo "==> Building iOS BibleBible V3 (email.kevinphillips.biblebible.v3)..."
  xcodebuild \
    -project iosApp/BibleBible.xcodeproj \
    -scheme iosApp \
    -configuration Debug \
    -destination "platform=iOS,id=${IOS_DEST_UDID}" \
    -derivedDataPath /tmp/BibleBibleV3DerivedData \
    -xcconfig iosApp/Configuration/V3Debug.xcconfig \
    -allowProvisioningUpdates \
    -authenticationKeyPath "$ASC_KEY_PATH" \
    -authenticationKeyID "$ASC_KEY_ID" \
    -authenticationKeyIssuerID "$ASC_ISSUER_ID" \
    build
  local app_path="/tmp/BibleBibleV3DerivedData/Build/Products/Debug-iphoneos/BibleBible V3.app"
  local bundle_id
  local app_name
  bundle_id="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app_path/Info.plist")"
  app_name="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleName' "$app_path/Info.plist")"
  echo "Verified iOS CFBundleIdentifier=$bundle_id CFBundleName=$app_name"
  if [[ "$bundle_id" != "email.kevinphillips.biblebible.v3" ]]; then
    echo "ERROR: Unexpected bundle ID $bundle_id"
    exit 1
  fi
  xcrun devicectl device install app --device "$IOS_COREDEVICE_ID" "$app_path"
  xcrun devicectl device process launch --device "$IOS_COREDEVICE_ID" email.kevinphillips.biblebible.v3 || true
}

case "$MODE" in
  android) install_android ;;
  ios) install_ios ;;
  all) install_android; install_ios ;;
  *) echo "Usage: $0 [all|android|ios]"; exit 1 ;;
esac
