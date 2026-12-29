#!/usr/bin/env bash
# Rebuild arm64-v8a libvox_tinyasr.so from a pinned TinyASR commit.
#
# Prerequisites:
#   - rustup + toolchain from native/tinyasr/rust-toolchain.toml
#   - Android NDK (ANDROID_NDK_HOME or sdk.dir/ndk/<ver>)
#   - clang target aarch64-linux-android24
#
# Usage:
#   ./scripts/build-tinyasr-ndk.sh
#   TINYASR_COMMIT=<sha> ./scripts/build-tinyasr-ndk.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PIN_FILE="$ROOT/native/tinyasr/PINNED_COMMIT"
TOOLCHAIN_FILE="$ROOT/native/tinyasr/rust-toolchain.toml"
JNI_C="$ROOT/core-audio-stt/src/main/cpp/vox_tinyasr_jni.c"
INCLUDE_DST="$ROOT/core-audio-stt/src/main/cpp/include"
OUT_DIR="$ROOT/core-audio-stt/src/main/jniLibs/arm64-v8a"
OUT_SO="$OUT_DIR/libvox_tinyasr.so"

PINNED="${TINYASR_COMMIT:-}"
if [[ -z "$PINNED" && -f "$PIN_FILE" ]]; then
  PINNED="$(tr -d '[:space:]' < "$PIN_FILE")"
fi
if [[ -z "$PINNED" ]]; then
  echo "error: set TINYASR_COMMIT or create $PIN_FILE" >&2
  exit 1
fi

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -f "$ROOT/local.properties" ]]; then
    SDK_DIR="$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties" | tr -d '\r')"
    if [[ -n "$SDK_DIR" && -d "$SDK_DIR/ndk" ]]; then
      ANDROID_NDK_HOME="$(ls -d "$SDK_DIR"/ndk/* | sort -V | tail -1)"
    fi
  fi
fi
if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "error: ANDROID_NDK_HOME not set / NDK not found" >&2
  exit 1
fi

API="${ANDROID_API:-24}"
TARGET=aarch64-linux-android
TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64"
CLANG="$TOOLCHAIN/bin/${TARGET}${API}-clang"
AR="$TOOLCHAIN/bin/llvm-ar"
STRIP="$TOOLCHAIN/bin/llvm-strip"

if [[ ! -x "$CLANG" ]]; then
  echo "error: missing $CLANG" >&2
  exit 1
fi

WORK="${TINYASR_BUILD_DIR:-/tmp/vox-tinyasr-build}"
SRC="$WORK/tinyasr"
mkdir -p "$WORK"
if [[ ! -d "$SRC/.git" ]]; then
  rm -rf "$SRC"
  git clone https://github.com/dkaraush/tinyasr.git "$SRC"
fi
git -C "$SRC" fetch --depth 1 origin "$PINNED" || git -C "$SRC" fetch origin
git -C "$SRC" checkout --force "$PINNED"

cp "$TOOLCHAIN_FILE" "$SRC/rust-toolchain.toml"
rustup target add aarch64-linux-android

export CC_aarch64_linux_android="$CLANG"
export AR_aarch64_linux_android="$AR"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CLANG"

echo "Building TinyASR $PINNED for $TARGET…"
( cd "$SRC" && cargo build --release --features c-api --target aarch64-linux-android )

STATIC="$SRC/target/aarch64-linux-android/release/libtinyasr.a"
mkdir -p "$INCLUDE_DST" "$OUT_DIR"
cp "$SRC/include/tinyasr.h" "$INCLUDE_DST/tinyasr.h"
cp "$SRC/include/tinylid.h" "$INCLUDE_DST/tinylid.h" 2>/dev/null || true

MAP="$WORK/vox_tinyasr.map"
cat > "$MAP" <<'EOF'
VOX_TINYASR {
  global:
    Java_ru_vox_core_audio_tinyasr_*;
  local:
    *;
};
EOF

"$CLANG" -shared -fPIC -O2 \
  -I"$ROOT/core-audio-stt/src/main/cpp" \
  -o "$OUT_SO" \
  "$JNI_C" \
  -Wl,--whole-archive "$STATIC" -Wl,--no-whole-archive \
  -Wl,--version-script="$MAP" \
  -Wl,-soname,libvox_tinyasr.so \
  -llog -lm -ldl \
  -Wl,--gc-sections \
  -Wl,-z,max-page-size=16384

"$STRIP" -s "$OUT_SO"
echo "$PINNED" > "$PIN_FILE"
ls -lh "$OUT_SO"
echo "Wrote $OUT_SO (TinyASR $PINNED)"
