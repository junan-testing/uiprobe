#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

if [ -n "${GRADLE:-}" ]; then
  GRADLE_BIN="$GRADLE"
elif [ -x /opt/gradle/gradle-8.7/bin/gradle ]; then
  GRADLE_BIN="/opt/gradle/gradle-8.7/bin/gradle"
elif [ -x ./gradlew ]; then
  GRADLE_BIN="./gradlew"
elif command -v gradle >/dev/null 2>&1; then
  GRADLE_BIN="gradle"
else
  echo "Gradle 8.7 not found. Install Gradle or use the project wrapper." >&2
  exit 1
fi

"$GRADLE_BIN" :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain
