#!/usr/bin/env bash
set -euo pipefail

# Standalone Android SDK build script (zero Maven/Gradle network downloads required)
ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
BUILD_TOOLS="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/35.0.0}"
PLATFORM="${PLATFORM:-$ANDROID_HOME/platforms/android-35/android.jar}"
OUT="app/build/direct_apk"
APK_DIR="app/build/outputs/apk/debug"
APK_OUT="$APK_DIR/app-debug.apk"
KS="${DEBUG_KEYSTORE:-$HOME/.android/debug.keystore}"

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
  --version-code 2 \
  --version-name 2.0.0 \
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

if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass android -alias androiddebugkey \
    -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US"
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KS" \
  --ks-pass pass:android \
  --ks-key-alias androiddebugkey \
  --key-pass pass:android \
  --out "$APK_OUT" \
  "$OUT/aligned.apk"

"$BUILD_TOOLS/apksigner" verify --verbose "$APK_OUT"
ls -lh "$APK_OUT"
