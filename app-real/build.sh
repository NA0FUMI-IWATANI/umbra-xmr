#!/usr/bin/env bash
# Umbra XMR (versão real) — build.
# Requer JDK 17, Android SDK (platform 36) e Gradle 8.x no PATH
# (ou ajuste GRADLE abaixo). As dependências vêm do Maven Central/Google;
# fetch-deps.py + local-maven/ são um caminho alternativo offline.
set -euo pipefail
cd "$(dirname "$0")"
GRADLE="${GRADLE:-gradle}"
"$GRADLE" :app:assembleDebug --console=plain
echo "APK: app/build/outputs/apk/debug/app-debug.apk"
