#!/usr/bin/env bash
set -euo pipefail

# Standalone Android SDK build script (zero Maven/Gradle network downloads required)
ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}"
PLATFORM="${PLATFORM:-$ANDROID_HOME/platforms/android-35/android.jar}"
OUT="app/build/direct_apk"
VERSION_CODE=$(grep -E "versionCode[[:space:]]+[0-9]+" app/build.gradle | awk '{print $2}' | head -n1)
VERSION_NAME=$(grep -E "versionName[[:space:]]+'[^']+'" app/build.gradle | sed -E "s/.*'([^']+)'.*/\1/" | head -n1)

if [ -f "keystore.properties" ]; then
  STORE_FILE=$(grep '^storeFile=' keystore.properties | cut -d= -f2-)
  STORE_PASS=$(grep '^storePassword=' keystore.properties | cut -d= -f2-)
  KEY_ALIAS=$(grep '^keyAlias=' keystore.properties | cut -d= -f2-)
  KEY_PASS=$(grep '^keyPassword=' keystore.properties | cut -d= -f2-)
  APK_DIR="app/build/outputs/apk/release"
  APK_OUT="$APK_DIR/app-release.apk"
else
  STORE_FILE="${DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"
  STORE_PASS="android"
  KEY_ALIAS="androiddebugkey"
  KEY_PASS="android"
  APK_DIR="app/build/outputs/apk/debug"
  APK_OUT="$APK_DIR/app-debug.apk"
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$APK_DIR"

sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android">|<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.serdarerkol.guguksaat">|' \
  app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"

"$BUILD_TOOLS/aapt2" compile --dir app/src/main/res -o "$OUT/res_compiled.zip"

"$BUILD_TOOLS/aapt2" link \
  -I "$PLATFORM" \
  --manifest "$OUT/AndroidManifest.xml" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --java "$OUT/gen" \
  -o "$OUT/base.apk" \
  "$OUT/res_compiled.zip"

find app/src/main/java "$OUT/gen" -name "*.java" > "$OUT/sources.txt"
javac -encoding UTF-8 --release 17 -cp "$PLATFORM" -d "$OUT/classes" @"$OUT/sources.txt"

find "$OUT/classes" -name "*.class" > "$OUT/classes.txt"
"$BUILD_TOOLS/d8" --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" $(cat "$OUT/classes.txt")

python3 - "$OUT/base.apk" "$OUT/unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import shutil, sys, zipfile
shutil.copy(sys.argv[1], sys.argv[2])
with zipfile.ZipFile(sys.argv[2], "a", compression=zipfile.ZIP_DEFLATED) as zf:
    zf.write(sys.argv[3], "classes.dex")
PY

"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$STORE_FILE" ]; then
  mkdir -p "$(dirname "$STORE_FILE")"
  keytool -genkeypair -keystore "$STORE_FILE" -storepass "$STORE_PASS" -alias "$KEY_ALIAS" \
    -keypass "$KEY_PASS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$STORE_FILE" \
  --ks-pass "pass:$STORE_PASS" \
  --ks-key-alias "$KEY_ALIAS" \
  --key-pass "pass:$KEY_PASS" \
  --out "$APK_OUT" \
  "$OUT/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --verbose "$APK_OUT"
ls -lh "$APK_OUT"
