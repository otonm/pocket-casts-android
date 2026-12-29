#!/usr/bin/env bash
# Builds libwhisper_jni.so for arm64-v8a and x86_64 from a pinned whisper.cpp tree.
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
ABIS=(arm64-v8a x86_64)

for ABI in "${ABIS[@]}"; do
    BUILD_DIR="$JNI_DIR/build/$ABI"
    echo "== building $ABI =="
    "$CMAKE" -S "$JNI_DIR" -B "$BUILD_DIR" -G Ninja \
        -DCMAKE_MAKE_PROGRAM="$NINJA" \
        -DCMAKE_TOOLCHAIN_FILE="$NDK_DIR/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$ABI" \
        -DANDROID_PLATFORM=android-24 \
        -DWHISPER_SRC="$WHISPER_SRC"
    "$CMAKE" --build "$BUILD_DIR" -j "$(nproc)"
    mkdir -p "$OUT_DIR/$ABI"
    cp "$BUILD_DIR/libwhisper_jni.so" "$OUT_DIR/$ABI/"
    "$STRIP" --strip-unneeded "$OUT_DIR/$ABI/libwhisper_jni.so"
done

echo "done: $OUT_DIR"
