#!/bin/sh
# ARM64 Linux hosts running the Android SDK's x86-64 build tools.
exec qemu-x86_64 -L /usr/x86_64-linux-gnu "${ANDROID_HOME:?}/build-tools/37.0.0/aapt2" "$@"
