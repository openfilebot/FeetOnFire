#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
dest="$PWD/app/src/main/jniLibs"
cd "${VETKEYS_DIR:?Set the path to googlebook-openfilebot/core-haven-aol/src/main/rust/haven_vetkeys}"
ndk="${ANDROID_NDK_HOME:?}/toolchains/llvm/prebuilt/linux-x86_64"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=clang CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER=clang
export TARGET_CC=clang TARGET_AR="$(command -v llvm-ar || command -v llvm-ar-14)"
for a in aarch64 x86_64; do
  abi=arm64-v8a
  if [ "$a" = x86_64 ]; then abi=x86_64; fi
  export TARGET_CFLAGS="--target=$a-linux-android33 --sysroot=$ndk/sysroot"
  export RUSTFLAGS="-C link-arg=--target=$a-linux-android33 -C link-arg=--sysroot=$ndk/sysroot -C link-arg=-resource-dir=$ndk/lib/clang/21 -C link-arg=-fuse-ld=lld -C link-arg=-Wl,-z,max-page-size=16384"
  cargo build --release --target "$a-linux-android" -j 3
  install -Dm755 "target/$a-linux-android/release/libhaven_vetkeys.so" "$dest/$abi/libhaven_vetkeys.so"
done
