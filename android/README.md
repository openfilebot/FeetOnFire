# FeetOnFire for Android

Native Kotlin dance game for Android 13 or later. Uses the repository's public/demo assets, not the browser game. The core compiles separately from the Android UI.

## Play

Press Start or Enter at the title screen. Choose Arcade for a full song, Practice for sections, Explore for individual rows, or Free step for tempo tracking. Goin' Under is the only bundled song. Use Library to import a StepMania ZIP or folder or manage shared packs.

| Menu input | Action |
| --- | --- |
| Up / Down | Browse songs. Hold to scroll faster, or drag the wheel on screen. |
| Left / Right | Change chart difficulty or adjust options. |
| Start, Enter or Down + Up | Confirm. Hold for 600 ms on the wheel for song options. |
| Select, Escape or Left + Down | Go back. |
| Left + Right | Cycle sort modes. |
| Start during gameplay | Pause. Two-panel combinations count as jumps during gameplay. |

Press both panels together, then release. Remap keys and two-panel shortcuts in Settings. If your controller cannot send opposing directions, use adjacent panels for Confirm. Enable Hide pad for a physical pad or Mute menus to silence previews.

Follow the lane prompts during Pad check. To enter initials after a qualifying result, choose Save score, move between positions with Left/Right, change letters with Up/Down and confirm. Continue returns to the wheel. Library management and file pickers use standard Android screens.

CabinetTest renders PNGs in app/build. The example wheel includes six extra test titles that are not installed in the game.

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
