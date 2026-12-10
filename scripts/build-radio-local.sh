#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
for tool in git java javac gradle python3; do
  command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }
done
java -version
gradle --version
echo "Local ARM64 debug test only. Requires JDK 17, Gradle 8.7, SDK 35, NDK 27.2.12479018 and CMake 3.22.1."
bash scripts/test-core.sh
bash scripts/fetch-radio-deps.sh
gradle --no-daemon -PenableRadioLab=true :app:assembleDebug :app:lintDebug
apk=app/build/outputs/apk/debug/app-debug.apk
python3 scripts/verify-apk.py radio "$apk"
mkdir -p app/build/local-radio
cp "$apk" app/build/local-radio/wifi-euy-radio-lab-arm64-debug.apk
echo "Local APK: app/build/local-radio/wifi-euy-radio-lab-arm64-debug.apk"
echo "Experimental; physical validation and distribution review remain required. Not uploaded or installed."
