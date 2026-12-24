#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
RUST_DIR="$PROJECT_ROOT/rust-core"
JNILIBS_DIR="$PROJECT_ROOT/app/src/main/jniLibs"

ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-${ANDROID_NDK_ROOT:-$(ls -d "$ANDROID_SDK"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)}}}"

if [ -z "$NDK_DIR" ] || [ ! -d "$NDK_DIR" ]; then
    echo "ERROR: Android NDK not found (checked ANDROID_NDK_HOME, ANDROID_NDK_LATEST_HOME, and $ANDROID_SDK/ndk)" >&2
    exit 1
fi

HOST_OS="linux-x86_64"
if [ "$(uname -s)" = "Darwin" ]; then
    HOST_OS="darwin-x86_64"
fi

TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/$HOST_OS/bin"
API_LEVEL=28

echo "Using Android NDK: $NDK_DIR"
mkdir -p "$JNILIBS_DIR/arm64-v8a" "$JNILIBS_DIR/armeabi-v7a" "$JNILIBS_DIR/x86_64"

build_target() {
    local rust_target="$1"
    local abi="$2"
    local clang_prefix="$3"

    echo ">>> Building Rust DSP core for $abi ($rust_target)..."
    local linker="$TOOLCHAIN/${clang_prefix}${API_LEVEL}-clang"
    local ar="$TOOLCHAIN/llvm-ar"
    local upper_target
    upper_target="$(echo "$rust_target" | tr '[:lower:]-' '[:upper:]_')"

    (
        cd "$RUST_DIR"
        env \
            "CARGO_TARGET_${upper_target}_LINKER=$linker" \
            "CARGO_TARGET_${upper_target}_AR=$ar" \
            "CC_${rust_target//-/_}=$linker" \
            "AR_${rust_target//-/_}=$ar" \
            cargo build --release --target "$rust_target"
    )

    cp "$RUST_DIR/target/$rust_target/release/libaether_dsp.so" "$JNILIBS_DIR/$abi/libaether_dsp.so"
    ls -lh "$JNILIBS_DIR/$abi/libaether_dsp.so"
}

build_target "aarch64-linux-android" "arm64-v8a" "aarch64-linux-android"
build_target "armv7-linux-androideabi" "armeabi-v7a" "armv7a-linux-androideabi"
build_target "x86_64-linux-android" "x86_64" "x86_64-linux-android"

echo "All native Rust DSP libraries compiled into $JNILIBS_DIR"
