#!/usr/bin/env bash
# Rebuild the committed arm64-v8a libvox_tinyasr.so from source.
#
# Inputs (native/tinyasr/):
#   PINNED_COMMIT, NDK_VERSION, rust-toolchain.toml, vox_tinyasr_jni.c
# Output:
#   core-audio-stt/src/main/jniLibs/arm64-v8a/libvox_tinyasr.so
#   native/tinyasr/libvox_tinyasr.so.sha256 (checked by CI)
#
# Prerequisites: git, rustup, Android NDK with the version in NDK_VERSION
#   (ANDROID_NDK_HOME, ANDROID_HOME, ANDROID_SDK_ROOT or sdk.dir in local.properties).
#
# Usage:
#   ./scripts/build-tinyasr-ndk.sh
#   TINYASR_COMMIT=<full sha> ./scripts/build-tinyasr-ndk.sh   # bump the pin
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
NATIVE="$ROOT/native/tinyasr"
OUT_DIR="$ROOT/core-audio-stt/src/main/jniLibs/arm64-v8a"
LIB_NAME=libvox_tinyasr.so
TARGET=aarch64-linux-android
API=31

COMMIT="${TINYASR_COMMIT:-$(tr -d '[:space:]' < "$NATIVE/PINNED_COMMIT")}"
NDK_VERSION="$(tr -d '[:space:]' < "$NATIVE/NDK_VERSION")"
RUST_CHANNEL="$(sed -n 's/^channel = "\(.*\)"$/\1/p' "$NATIVE/rust-toolchain.toml")"

find_ndk() {
  local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [[ -z "$sdk" && -f "$ROOT/local.properties" ]]; then
    sdk="$(sed -n 's/^sdk.dir=//p' "$ROOT/local.properties" | tr -d '\r')"
  fi
  if [[ -n "${ANDROID_NDK_HOME:-}" ]]; then
    echo "$ANDROID_NDK_HOME"
  elif [[ -n "$sdk" && -d "$sdk/ndk/$NDK_VERSION" ]]; then
    echo "$sdk/ndk/$NDK_VERSION"
  else
    echo "error: NDK $NDK_VERSION not found; install it with sdkmanager or set ANDROID_NDK_HOME" >&2
    return 1
  fi
}
NDK="$(find_ndk)"
NDK_BIN="$(echo "$NDK"/toolchains/llvm/prebuilt/*/bin)"
CLANG="$NDK_BIN/${TARGET}${API}-clang"
[[ -x "$CLANG" ]] || { echo "error: missing $CLANG" >&2; exit 1; }

WORK="${TINYASR_BUILD_DIR:-${TMPDIR:-/tmp}/vox-tinyasr-build}"
SRC="$WORK/tinyasr"
TARGET_DIR="$WORK/target"
mkdir -p "$WORK"
if [[ ! -d "$SRC/.git" ]]; then
  git init -q "$SRC"
  git -C "$SRC" remote add origin https://github.com/dkaraush/tinyasr.git
fi
if ! git -C "$SRC" cat-file -e "$COMMIT^{commit}" 2>/dev/null; then
  git -C "$SRC" fetch -q --depth 1 --filter=blob:none origin "$COMMIT"
fi
git -C "$SRC" sparse-checkout set --no-cone '/*' '!/models/' '!/web/'
git -C "$SRC" checkout -q --force --detach "$COMMIT"

rustup toolchain install "$RUST_CHANNEL" --profile minimal --target "$TARGET"
export RUSTUP_TOOLCHAIN="$RUST_CHANNEL"
SYSROOT="$(rustc --print sysroot)"

# Machine-independent paths inside the objects keep the output reproducible.
sep=$'\x1f'
export CARGO_ENCODED_RUSTFLAGS="--remap-path-prefix=$SRC=/tinyasr${sep}--remap-path-prefix=$TARGET_DIR=/target${sep}--remap-path-prefix=$SYSROOT=/rustc${sep}-Cdebuginfo=0"
export CARGO_TARGET_DIR="$TARGET_DIR"
export CARGO_INCREMENTAL=0
export LC_ALL=C TZ=UTC

echo "Building tinyasr $COMMIT (rust $RUST_CHANNEL, $TARGET)"
(cd "$SRC" && cargo rustc --release --offline --features c-api --target "$TARGET" --crate-type staticlib)

cat > "$WORK/exports.map" <<'MAP'
{
  global: Java_ru_vox_core_audio_tinyasr_*;
  local: *;
};
MAP

"$CLANG" -shared -fPIC -O2 -I"$SRC/include" \
  -o "$WORK/$LIB_NAME" "$NATIVE/vox_tinyasr_jni.c" \
  "$TARGET_DIR/$TARGET/release/libtinyasr.a" \
  -Wl,--version-script="$WORK/exports.map" \
  -Wl,-soname,"$LIB_NAME" \
  -Wl,--gc-sections -Wl,--build-id=none -Wl,-z,max-page-size=16384 \
  -lm -ldl
"$NDK_BIN/llvm-strip" --strip-all "$WORK/$LIB_NAME"

mkdir -p "$OUT_DIR" "$ROOT/third_party/tinyasr"
install -m 0644 "$WORK/$LIB_NAME" "$OUT_DIR/$LIB_NAME"
(cd "$OUT_DIR" && sha256sum "$LIB_NAME" 2>/dev/null || shasum -a 256 "$LIB_NAME") > "$NATIVE/$LIB_NAME.sha256"
echo "$COMMIT" > "$NATIVE/PINNED_COMMIT"
cp "$SRC/LICENSE" "$SRC/LICENSE-EXCEPTION.md" "$ROOT/third_party/tinyasr/"
# APK recipients get the license text too.
mkdir -p "$ROOT/core-audio-stt/src/main/assets/licenses/tinyasr"
{
  cat "$ROOT/NOTICE"
  printf '\nCorresponding source: https://github.com/dkaraush/tinyasr/tree/%s\n\n' "$COMMIT"
  cat "$SRC/LICENSE-EXCEPTION.md"
  echo
  cat "$SRC/LICENSE"
} > "$ROOT/core-audio-stt/src/main/assets/licenses/tinyasr/LICENSE.txt"
echo "Wrote $OUT_DIR/$LIB_NAME"
cat "$NATIVE/$LIB_NAME.sha256"
