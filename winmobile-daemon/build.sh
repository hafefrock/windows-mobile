#!/usr/bin/env bash
# Build winmobile-daemon (Rust) untuk satu ABI Android, lalu salin ke jniLibs sebagai
# `libwinmobile_daemon.so` (executable PIE; dijalankan dari nativeLibraryDir oleh aplikasi,
# sama seperti libproot.so).
#
# Pemakaian:  ANDROID_NDK_HOME=/path/ndk ./winmobile-daemon/build.sh arm64-v8a
#             ANDROID_NDK_HOME=/path/ndk ./winmobile-daemon/build.sh armeabi-v7a
#
# Kebutuhan host (Linux x86_64): rustup + cargo, NDK r27+. Tidak butuh cargo-ndk: skrip ini
# memakai clang dari NDK langsung sebagai linker dan compiler C (untuk ring, liblzma, zstd).
# Hasil: app/src/main/jniLibs/<abi>/libwinmobile_daemon.so
set -euo pipefail

ABI="${1:?Pemakaian: build.sh <arm64-v8a|armeabi-v7a>}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
CRATE_DIR="$ROOT_DIR/winmobile-daemon"
OUT="$ROOT_DIR/app/src/main/jniLibs/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

case "$ABI" in
  arm64-v8a)
    TARGET="aarch64-linux-android"; CLANG_TRIPLE="aarch64-linux-android"
    EXTRA_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" ;;
  armeabi-v7a)
    TARGET="armv7-linux-androideabi"; CLANG_TRIPLE="armv7a-linux-androideabi"
    EXTRA_RUSTFLAGS="" ;;
  *) echo "ABI tidak didukung: $ABI (hanya arm64-v8a / armeabi-v7a)" >&2; exit 1 ;;
esac

CLANG="$TC/${CLANG_TRIPLE}${API}-clang"
[ -x "$CLANG" ] || { echo "clang NDK tidak ditemukan: $CLANG" >&2; exit 1; }

if command -v rustup >/dev/null 2>&1; then
  rustup target add "$TARGET"
fi

UP="$(echo "$TARGET" | tr 'a-z-' 'A-Z_')"   # aarch64-linux-android -> AARCH64_LINUX_ANDROID
LO="$(echo "$TARGET" | tr '-' '_')"          # aarch64-linux-android -> aarch64_linux_android
export "CARGO_TARGET_${UP}_LINKER=$CLANG"
export "CC_${LO}=$CLANG"
export "AR_${LO}=$TC/llvm-ar"
# Paksa target + API level untuk compiler C (cc-rs bisa menambah --target sendiri).
export "CFLAGS_${LO}=--target=${CLANG_TRIPLE}${API}"
if [ -n "$EXTRA_RUSTFLAGS" ]; then
  export "CARGO_TARGET_${UP}_RUSTFLAGS=$EXTRA_RUSTFLAGS"
fi

echo "== Build winmobile-daemon ($ABI / $TARGET) =="
cargo build --release --target "$TARGET" \
  --manifest-path "$CRATE_DIR/Cargo.toml" --bin winmobile-daemon

mkdir -p "$OUT"
cp "$CRATE_DIR/target/$TARGET/release/winmobile-daemon" "$OUT/libwinmobile_daemon.so"
echo "Hasil: $OUT/libwinmobile_daemon.so ($(stat -c %s "$OUT/libwinmobile_daemon.so") byte)"

echo "== Alignment segmen LOAD ($ABI) =="
"$TC/llvm-readelf" -lW "$OUT/libwinmobile_daemon.so" | grep ' LOAD ' || true
if [ "$ABI" = "arm64-v8a" ]; then
  while read -r align; do
    if [ "$((align))" -lt 16384 ]; then
      echo "WARN: libwinmobile_daemon.so segmen LOAD align $align < 0x4000 (16 KB)"
    fi
  done < <("$TC/llvm-readelf" -lW "$OUT/libwinmobile_daemon.so" | awk '/ LOAD /{print $NF}')
fi
