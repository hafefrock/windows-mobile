#!/usr/bin/env bash
# Build compositor Wayland (Rust) untuk satu ABI Android → jniLibs/<abi>/libwinmobile_display.so
#
# Pemakaian:
#   ANDROID_NDK_HOME=/path/ndk bash display-server/build-deps.sh arm64-v8a   # sekali (libxkbcommon)
#   ANDROID_NDK_HOME=/path/ndk bash display-server/build.sh arm64-v8a
#
# Kebutuhan: rustup + cargo (target Android ditambah otomatis), NDK r27+, hasil build-deps.sh.
set -euo pipefail

ABI="${1:?Pemakaian: build.sh <arm64-v8a|armeabi-v7a>}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
CRATE_DIR="$ROOT_DIR/display-server"
SYSROOT="${SYSROOT_DEPS:-$CRATE_DIR/.sysroot/$ABI}"
OUT="$ROOT_DIR/app/src/main/jniLibs/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

case "$ABI" in
  arm64-v8a)   TARGET="aarch64-linux-android";   CLANG_TRIPLE="aarch64-linux-android";   PAGE="-C link-arg=-Wl,-z,max-page-size=16384" ;;
  armeabi-v7a) TARGET="armv7-linux-androideabi"; CLANG_TRIPLE="armv7a-linux-androideabi"; PAGE="" ;;
  *) echo "ABI tidak didukung: $ABI" >&2; exit 1 ;;
esac

CLANG="$TC/${CLANG_TRIPLE}${API}-clang"
[ -x "$CLANG" ] || { echo "clang NDK tidak ditemukan: $CLANG" >&2; exit 1; }
[ -f "$SYSROOT/lib/libxkbcommon.a" ] || { echo "libxkbcommon belum dibangun: jalankan build-deps.sh $ABI" >&2; exit 1; }

if command -v rustup >/dev/null 2>&1; then
  rustup target add "$TARGET"
fi

UP="$(echo "$TARGET" | tr 'a-z-' 'A-Z_')"
export "CARGO_TARGET_${UP}_LINKER=$CLANG"
export "CC_$(echo "$TARGET" | tr '-' '_')=$CLANG"
export "AR_$(echo "$TARGET" | tr '-' '_')=$TC/llvm-ar"
export RUSTFLAGS="-L native=$SYSROOT/lib $PAGE ${RUSTFLAGS:-}"

( cd "$CRATE_DIR" && cargo build --release --target "$TARGET" --features android-api )

mkdir -p "$OUT"
cp "$CRATE_DIR/target/$TARGET/release/libwinmobile_display.so" "$OUT/libwinmobile_display.so"
echo "OK: $OUT/libwinmobile_display.so"
