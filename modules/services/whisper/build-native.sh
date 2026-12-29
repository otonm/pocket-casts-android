#!/usr/bin/env bash
# Builds the whisper JNI libraries for arm64-v8a (baseline + ARMv8.2 variant)
# and x86_64 from a pinned whisper.cpp tree.
#
# Usage: ./build-native.sh <ndk-dir> <whisper-src-dir> <output-jnilibs-dir>
#
# Example (inside the pc-build container):
#   /opt/android-sdk/ndk/28.2.13676358  /tmp/whisper.cpp  /stagea/modules/services/whisper/src/main/jniLibs
#
# Toolchain used for the committed binaries: NDK 28.2.13676358 (r28c),
# cmake 3.22.1 (with its bundled ninja), whisper.cpp v1.9.6.
set -euo pipefail

NDK_DIR="${1:?usage: build-native.sh <ndk-dir> <whisper-src-dir> <output-jnilibs-dir>}"
WHISPER_SRC="${2:?usage: build-native.sh <ndk-dir> <whisper-src-dir> <output-jnilibs-dir>}"
OUT_DIR="${3:?usage: build-native.sh <ndk-dir> <whisper-src-dir> <output-jnilibs-dir>}"

# NDK_DIR is <sdk>/ndk/<version>, so the SDK root is two levels up.
SDK_ROOT="$(cd "$NDK_DIR/../.." && pwd)"
CMAKE="${CMAKE:-$SDK_ROOT/cmake/3.22.1/bin/cmake}"
NINJA="${NINJA:-$SDK_ROOT/cmake/3.22.1/bin/ninja}"
[ -x "$CMAKE" ] || { echo "cmake not found at $CMAKE (set CMAKE=...)" >&2; exit 1; }

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JNI_DIR="$SCRIPT_DIR/src/main/jni"
STRIP="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"

# build_variant <abi> <output-lib-name> <build-dir-suffix> [extra cmake args...]
build_variant() {
    local abi="$1" lib_name="$2" dir_suffix="$3"
    shift 3
    local build_dir="$JNI_DIR/build/${abi}${dir_suffix:+_$dir_suffix}"
    echo "== building $abi ($lib_name) =="
    "$CMAKE" -S "$JNI_DIR" -B "$build_dir" -G Ninja \
        -DCMAKE_MAKE_PROGRAM="$NINJA" \
        -DCMAKE_TOOLCHAIN_FILE="$NDK_DIR/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" \
        -DANDROID_PLATFORM=android-24 \
        -DWHISPER_SRC="$WHISPER_SRC" \
        -DWHISPER_JNI_NAME="$lib_name" \
        "$@"
    "$CMAKE" --build "$build_dir" -j "$(nproc)"
    mkdir -p "$OUT_DIR/$abi"
    cp "$build_dir/lib${lib_name}.so" "$OUT_DIR/$abi/"
    "$STRIP" --strip-unneeded "$OUT_DIR/$abi/lib${lib_name}.so"
}

build_variant arm64-v8a whisper_jni ""
build_variant arm64-v8a whisper_jni_v8_2 v8_2 -DGGML_CPU_ARM_ARCH=armv8.2-a+fp16+dotprod
build_variant x86_64 whisper_jni ""

echo "done: $OUT_DIR"
