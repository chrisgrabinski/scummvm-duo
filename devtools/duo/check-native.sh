#!/bin/bash
# ScummVM Duo: compile changed C++ files for Android before pushing, one object at a time,
# so CI isn't the first to find a compile error. Light enough for a small machine (no
# link, no Gradle, no APK). Needs the NDK CI uses (r23c, 23.2.8568313).
#
#   devtools/duo/check-native.sh              files changed since the last push, and uncommitted ones
#   devtools/duo/check-native.sh FILE...      these files
#
# NDK: $ANDROID_NDK_ROOT, else ~/.local/share/android-ndk-r23c. The configured tree is kept
# in ~/.cache/scummvm-duo-check (configure runs again when it's missing).
set -euo pipefail
SRC=$(cd "$(dirname "$0")/../.." && pwd)
BUILD=${DUO_CHECK_DIR:-$HOME/.cache/scummvm-duo-check}
export ANDROID_NDK_ROOT=${ANDROID_NDK_ROOT:-$HOME/.local/share/android-ndk-r23c}
[ -d "$ANDROID_NDK_ROOT" ] || { echo "No NDK at $ANDROID_NDK_ROOT" >&2; exit 2; }

if [ $# -gt 0 ]; then
	FILES=("$@")
else
	cd "$SRC"
	BASE=$(git rev-parse -q --verify '@{u}' || git merge-base HEAD main)
	mapfile -t FILES < <({ git diff --name-only "$BASE"; git diff --name-only; git ls-files -o --exclude-standard; } | sort -u | grep -E '\.(cpp|c)$' || true)
fi
[ ${#FILES[@]} -gt 0 ] || { echo "No C++ files changed."; exit 0; }

mkdir -p "$BUILD"
cd "$BUILD"
if [ ! -f config.mk ]; then
	echo "Configuring for android-arm64-v8a in $BUILD"
	"$SRC/configure" --host=android-arm64-v8a --enable-release --enable-detection-full > configure.log 2>&1
fi

OBJS=()
for f in "${FILES[@]}"; do
	f=${f#"$SRC/"}
	[ -f "$SRC/$f" ] || continue
	OBJS+=("${f%.*}.o")
	rm -f "${f%.*}.o" # always compile it again
done
make -j2 "${OBJS[@]}"
echo "OK: ${#OBJS[@]} file(s) compile."
