# FeetOnFire for Android

Native Kotlin dance game for Android 13 or later. Uses the repository's public/demo assets, not the browser game. The core compiles separately from the Android UI.

## Play

Open Goin' Under or import a StepMania ZIP or folder. Select a dance-single chart and try Arcade, Practice or Explore. Use the four touch controls, directional keys or a mapped pad. Check each direction in Pad check. Adjust timing and scroll options in Settings.

Shared packs use the Arkiv haven.file.full index and the local foc-cache library. Disconnecting removes the wallet's unlocked copies. Live pairing requires wallet.projectId in app/local.properties. This debug build has no project ID. Local play works without an account.

## Build inside feetonfire-dev

Use the container's Linux filesystem, not the Windows mount.

```bash
cd /work/FeetOnFire/android
source /root/.cargo/env
export ANDROID_HOME=/opt/sdk
export FOC_DIR=/tmp/ref/foc-local-first-android
export ANDROID_NDK_HOME=/tmp/android-ndk-r30
export VETKEYS_DIR=/tmp/ref/haven_vetkeys
bash tools/build.sh
```

The script uses the local foc-local-first-android checkout's Gradle wrapper to build foc-cache-release.aar. No foc-cache Maven artifact is required. VETKEYS_DIR points to a copy of googlebook-openfilebot/core-haven-aol/src/main/rust/haven_vetkeys. Omit this variable to reuse previously built JNI libraries.

A fresh container needs JDK 17, SDK platform 37.2, build tools 35/36/37, NDK r30, clang, lld, llvm-ar, Rust and the aarch64-linux-android and x86_64-linux-android Rust targets. On ARM64 Linux install qemu-user and the x86_64 cross libc and install tools/aapt2-arm-host.sh as executable /usr/local/bin/aapt2. Copy both source dependencies into Linux storage before building. Keep local.properties and signing keys private.

## Verification

The script runs core chart and timing checks, Android JVM tests and APK signature verification. Output: build/FeetOnFire-debug.apk. This is debug-signed, not a store release. JVM tests do not measure real audio latency, USB controller behavior or live wallet and provider interoperability. Custom models are static silhouettes, not animated 3D scenes.
