#!/bin/bash
# Builds and signs a debug APK without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# There are no resource files; the UI is built in code, so aapt2 only links the manifest.
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/homebrew/share/android-commandlinetools}}"
BUILD_TOOLS="${BUILD_TOOLS_VERSION:-36.0.0}"
PLATFORM_API="${PLATFORM_API:-36}"
BT="$SDK/build-tools/$BUILD_TOOLS"
PLATFORM="$SDK/platforms/android-$PLATFORM_API/android.jar"
KEYSTORE="${DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"

cd "$(dirname "$0")"

for tool in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLATFORM"; do
    if [ ! -e "$tool" ]; then
        echo "Missing $tool. Set ANDROID_HOME, BUILD_TOOLS_VERSION or PLATFORM_API." >&2
        exit 1
    fi
done

rm -rf build
mkdir -p build/classes

"$BT/aapt2" link \
    -o build/app.unsigned.apk \
    -I "$PLATFORM" \
    --manifest AndroidManifest.xml \
    --min-sdk-version 21 \
    --target-sdk-version 29

javac -source 8 -target 8 -nowarn \
    -bootclasspath "$PLATFORM" \
    -classpath "$PLATFORM" \
    -d build/classes \
    $(find src -name '*.java')

"$BT/d8" --min-api 21 --output build --lib "$PLATFORM" \
    $(find build/classes -name '*.class')
(cd build && zip -q app.unsigned.apk classes.dex)

"$BT/zipalign" -f 4 build/app.unsigned.apk build/app.aligned.apk

# The standard Android debug key, made the same way Android Studio makes it if it is missing.
if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -v -keystore "$KEYSTORE" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US"
fi

"$BT/apksigner" sign \
    --ks "$KEYSTORE" \
    --ks-pass pass:android \
    --key-pass pass:android \
    --ks-key-alias androiddebugkey \
    --out build/app-debug.apk \
    build/app.aligned.apk

echo "Built: $(cd build && pwd)/app-debug.apk"
