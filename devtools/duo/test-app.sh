#!/bin/bash
# ScummVM Duo: runs the app's tests (test/duo-android: the lower screen drawn and tapped on
# the build machine, with Robolectric). No device, no native library, no configure. Needs
# Java 17 or newer, the Android SDK ($ANDROID_SDK_ROOT) and about 4 GB of RAM.
#
#   devtools/duo/test-app.sh [build folder]    default: build-app-tests in the current one
set -euo pipefail
SRC=$(cd "$(dirname "$0")/../.." && pwd)
DIST=$SRC/dists/android
OUT=${1:-build-app-tests}
[ -d "${ANDROID_SDK_ROOT:-}" ] || { echo "Set ANDROID_SDK_ROOT to the Android SDK." >&2; exit 2; }

# The Gradle project as android.mk lays it out, without the native library and the assets
mkdir -p "$OUT/mainAssets/src/main/assets"
cp -r "$DIST/gradle" "$OUT/"
cp "$DIST/gradlew" "$DIST/build.gradle" "$DIST/settings.gradle" "$DIST/gradle.properties" "$OUT/"
cp "$DIST/mainAssets.gradle" "$OUT/mainAssets/build.gradle"
echo "sdk.dir=$(realpath "$ANDROID_SDK_ROOT")" > "$OUT/local.properties"
echo "srcdir=$SRC" > "$OUT/src.properties"
chmod +x "$OUT/gradlew"
cd "$OUT"
./gradlew testDebugUnitTest
