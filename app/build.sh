#!/usr/bin/env bash
# Umbra XMR Fase 1 — build sem Gradle/Maven: javac + d8 + aapt2 + zipalign + apksigner
set -euo pipefail
source "$HOME/workspace/cherry-native/toolchain/env.sh"
APP="$HOME/workspace/goals/banco-xmr-monero-para-celular/app"
OUT="$HOME/workspace/your_files/UmbraXMR-prototipo.apk"
BT="$ANDROID_HOME/build-tools/36.0.0"
AJAR="$ANDROID_HOME/platforms/android-36/android.jar"
WORK="$APP/build"
rm -rf "$WORK"; mkdir -p "$WORK/classes" "$WORK/dex" "$(dirname "$OUT")"

# 1) Compila recursos + manifesto
"$BT/aapt2" compile --dir "$APP/res" -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/unsigned.apk" -I "$AJAR" \
  --manifest "$APP/AndroidManifest.xml" "$WORK/res.zip" \
  --min-sdk-version 26 --target-sdk-version 35

# 2) Compila Java e gera dex
find "$APP/src" -name '*.java' > "$WORK/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -cp "$AJAR" -d "$WORK/classes" @"$WORK/sources.txt"
"$BT/d8" --lib "$AJAR" --min-api 26 --output "$WORK/dex" \
  $(find "$WORK/classes" -name '*.class')

# 3) Insere classes.dex, alinha e assina (debug)
cd "$WORK/dex" && zip -q "$WORK/unsigned.apk" classes.dex
"$BT/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
KS="$APP/debug.keystore"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Umbra XMR Prototipo,O=Umbra,C=BR" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$WORK/aligned.apk"
echo "APK: $OUT"
