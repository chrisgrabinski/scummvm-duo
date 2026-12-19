# Building the Android app

## On GitHub Actions (the usual way)

`.github/workflows/duo-android.yml` builds the arm64 app on every push (except to `master`) and on
pull requests, in ScummVM's own Android toolchain image (`scummvm/dockerized-toolchains:android`, which
has the NDK and all libraries). Each run uploads an artifact with:

- `ScummVM-Duo-debug.apk` (installs as `app.scummvmduo.debug`),
- `ScummVM-Duo.apk`, signed with the release key, or `ScummVM-Duo-release-unsigned.apk` if the
  signing secrets (`DUO_KEYSTORE_BASE64`, `DUO_KEYSTORE_PASSWORD`, `DUO_KEY_ALIAS`) are not set,
- `configured-features.txt`, the libraries the build found.

A tag `v*` (for example `v0.1.0`) also publishes a GitHub Release with the signed APK. The Android build
needs more memory than a small machine has (Gradle runs out of memory with 4 GB).

To install a run's debug APK:

```bash
gh run download <run-id> -R chrisgrabinski/scummvm-duo
adb install -r scummvm-duo-*/out/ScummVM-Duo-debug.apk
```

## Checking C++ files before pushing

`devtools/duo/check-native.sh` compiles the C++ files changed since the last push (or the
files named) for Android, one object at a time: seconds, little memory, no APK. It needs
the NDK the CI image uses (r23c, 23.2.8568313) in `$ANDROID_NDK_ROOT` or
`~/.local/share/android-ndk-r23c`. Java and Kotlin are only checked by the full build.

## Branches and the build cache

GitHub gives a branch the caches of its own branch and of the default branch (`duo`). A
build on a branch with a cache takes about 6 minutes; on a new branch it starts from the
`duo` cache, which is warm as long as `duo` is built now and then.

## On your own machine

The Android port of ScummVM is built on Linux (or WSL on Windows). The scripts in
`tools/duo-android-build` set up what is needed under `~/android-toolchain` without root, and
were used to produce the debug APK. They assume Linux x86_64 and download a JDK (Temurin 21),
the Android command line tools, SDK platform 37.0, build-tools 37.0.0, NDK 23.2.8568313 and
CMake 3.22.1, and accept the Android SDK licenses for you; read them first.

```bash
tools/duo-android-build/setup-toolchain.sh     # JDK, SDK, NDK (accepts the SDK licenses)
cp tools/duo-android-build/env.sh ~/env.sh && source ~/env.sh
bash tools/duo-android-build/build-oboe.sh     # Oboe audio library, built from source
```

Configure and build (arm64, SCUMM only; run from an empty build directory):

```bash
mkdir ~/build-arm64 && cd ~/build-arm64
CXXFLAGS="-I$HOME/libs-arm64/include" LDFLAGS="-L$HOME/libs-arm64/lib/arm64-v8a" \
  /path/to/scummvm-duo/configure --host=android-arm64-v8a \
  --disable-all-engines --enable-engine=scumm,scumm-7-8 --disable-detection-full
make -j"$(nproc)" androidtest
```

`scumm-7-8` adds the SCUMM v7 and v8 games (Full Throttle, The Dig, The Curse of Monkey Island);
without it ScummVM says "SCUMM v7-8 support is not compiled in" for them. Humongous Entertainment
games need `he` as well. These games use the normal full-screen layout.

`androidtest` builds `ScummVM-debug.apk` and also installs it on a connected device through
Gradle. Use `make androidrelease` for an unsigned release APK.

Notes:

- If `./gradlew` is "not found", the file has Windows line endings: run
  `sed -i 's/\r$//' dists/android/gradlew`.
- Build from the Linux filesystem (for example `~/scummvm`), not from `/mnt/c`, which is slow.
- More Android build information is in the upstream documentation.
