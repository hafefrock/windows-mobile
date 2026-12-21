#!/usr/bin/env bash
# Kerangka build lintas-kompilasi QEMU untuk Android NDK r27+ (Phase 5).
#
# Pemakaian:
#   ANDROID_NDK_HOME=/path/ndk ./native-qemu/build.sh <arm64-v8a|armeabi-v7a> [aarch64|x86_64|arm]
#
# Catatan:
# - QEMU memerlukan sysroot lintas-kompilasi dengan glib, pixman, zlib, libffi, dan libslirp.
#   Set SYSROOT_DEPS ke direktori prefix dependensi tersebut sebelum menjalankan skrip ini.
# - Tidak dihubungkan ke Gradle preBuild agar build APK harian tetap cepat.
set -euo pipefail

ABI="${1:?Pemakaian: build.sh <arm64-v8a|armeabi-v7a> [aarch64|x86_64|arm]}"
TARGET_ARCH="${2:-}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"
QEMU_VERSION="${QEMU_VERSION:-9.1.2}"
SYSROOT_DEPS="${SYSROOT_DEPS:-}"

if [ -z "$TARGET_ARCH" ]; then
  if [ "$ABI" = "arm64-v8a" ]; then
    TARGET_ARCH="aarch64"
  else
    TARGET_ARCH="arm"
  fi
fi

case "$ABI" in
  arm64-v8a)
    TRIPLE="aarch64-linux-android"
    CPU="aarch64"
    EXTRA_LDFLAGS="-Wl,-z,max-page-size=16384"
    ;;
  armeabi-v7a)
    TRIPLE="armv7a-linux-androideabi"
    CPU="arm"
    EXTRA_LDFLAGS=""
    ;;
  *)
    echo "ABI tidak didukung: $ABI (hanya arm64-v8a / armeabi-v7a)" >&2
    exit 1
    ;;
esac

case "$TARGET_ARCH" in
  aarch64|x86_64|arm) ;;
  *) echo "Target arsitektur tidak didukung: $TARGET_ARCH" >&2; exit 1 ;;
esac

for tool in curl tar python3 meson ninja pkg-config; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "Alat host tidak ditemukan: $tool" >&2
    exit 1
  fi
done

if [ -z "$SYSROOT_DEPS" ] || [ ! -d "$SYSROOT_DEPS/lib/pkgconfig" ]; then
  echo "ERROR: Set SYSROOT_DEPS ke prefix sysroot (glib-2.0, pixman-1, zlib, libffi, slirp)." >&2
  exit 1
fi

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT_DIR/native-qemu/.build/${ABI}-${TARGET_ARCH}"
OUT="$ROOT_DIR/app/src/main/jniLibs/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

mkdir -p "$WORK" "$OUT"
cd "$WORK"

if [ ! -d "qemu-${QEMU_VERSION}" ]; then
  for url in \
    "https://download.qemu.org/qemu-${QEMU_VERSION}.tar.xz" \
    "https://github.com/qemu/qemu/archive/refs/tags/v${QEMU_VERSION}.tar.gz"; do
    echo "== Mengunduh QEMU ${QEMU_VERSION} dari $url =="
    if curl -fL --retry 3 --retry-delay 2 -sS "$url" -o qemu.tar.archive; then
      mkdir -p "qemu-${QEMU_VERSION}"
      tar xf qemu.tar.archive --strip-components=1 -C "qemu-${QEMU_VERSION}"
      break
    fi
    echo "WARN: Gagal mengunduh dari $url, mencoba mirror berikutnya..." >&2
    rm -f qemu.tar.archive
  done
  if [ ! -d "qemu-${QEMU_VERSION}" ]; then
    echo "ERROR: Semua mirror gagal untuk QEMU ${QEMU_VERSION}" >&2
    exit 1
  fi
fi

# Bionic mendefinisikan st_atime_nsec dkk. sebagai makro, sehingga bentrok dengan
# nama field struct 9p (folder bersama). Ganti nama field-nya.
(
  cd "qemu-${QEMU_VERSION}"
  sed -i -E 's/\bst_([amc])time_nsec\b/p9_\1time_nsec/g' \
    fsdev/9p-marshal.h fsdev/9p-iov-marshal.c hw/9pfs/9p.c
)

# Bionic tidak punya shm_open/shm_unlink. hostmem-shm.c (backend memory-backend-shm)
# hanya mendaftarkan tipe objeknya sendiri dan tidak dipakai aplikasi, jadi dikeluarkan
# dari daftar build (tidak ada opsi configure untuk mematikannya di QEMU 9.1.2).
(
  cd "qemu-${QEMU_VERSION}"
  sed -i "/hostmem-shm\.c/d" backends/meson.build
)

cat > cross.txt <<EOF
[binaries]
c = '$TC/${TRIPLE}${API}-clang'
cpp = '$TC/${TRIPLE}${API}-clang++'
ar = '$TC/llvm-ar'
strip = '$TC/llvm-strip'
pkg-config = 'pkg-config'

[host_machine]
system = 'android'
cpu_family = '$CPU'
cpu = '$CPU'
endian = 'little'
EOF

mkdir -p build
cd build

export PKG_CONFIG_LIBDIR="$SYSROOT_DEPS/lib/pkgconfig"
export PKG_CONFIG_PATH="$PKG_CONFIG_LIBDIR"
export LDFLAGS="-L$SYSROOT_DEPS/lib $EXTRA_LDFLAGS"
export CFLAGS="-fPIC -O2 -I$SYSROOT_DEPS/include"

# NDK hanya menyediakan clang/llvm-*, bukan ${TRIPLE}-gcc dkk.
export CC="$TC/${TRIPLE}${API}-clang"
export CXX="$TC/${TRIPLE}${API}-clang++"
export AR="$TC/llvm-ar"
export NM="$TC/llvm-nm"
export RANLIB="$TC/llvm-ranlib"
export STRIP="$TC/llvm-strip"
export OBJCOPY="$TC/llvm-objcopy"

# glib dkk. statis: perlu --static agar -liconv dan pcre2 ikut di-link
printf '#!/bin/sh\nexec pkg-config --static "$@"\n' > "$WORK/pkg-config-static"
chmod +x "$WORK/pkg-config-static"
export PKG_CONFIG="$WORK/pkg-config-static"

# configure QEMU butuh modul distlib
python3 -c 'import distlib.version' 2>/dev/null || python3 -m pip install distlib

# vhost-user/VDUSE/D-Bus display dimatikan: tidak dipakai aplikasi dan gagal dibangun untuk Android
../qemu-"${QEMU_VERSION}"/configure \
  --cross-prefix="${TRIPLE}-" \
  --target-list="${TARGET_ARCH}-softmmu" \
  --disable-docs \
  --disable-gtk \
  --disable-sdl \
  --disable-spice \
  --disable-curses \
  --enable-tcg \
  --enable-slirp \
  --enable-tools \
  --disable-vhost-user \
  --disable-vhost-user-blk-server \
  --disable-libvduse \
  --disable-vduse-blk-export \
  --disable-dbus-display \
  --enable-virtfs

ninja -j"$(nproc)" "qemu-system-${TARGET_ARCH}" qemu-img

BIN="qemu-system-${TARGET_ARCH}"
cp "$BIN" "$OUT/lib${BIN}.so"
"$TC/llvm-strip" --strip-unneeded "$OUT/lib${BIN}.so"
if [ -f "qemu-img" ]; then
  cp "qemu-img" "$OUT/libqemu-img.so"
  "$TC/llvm-strip" --strip-unneeded "$OUT/libqemu-img.so"
fi

echo "== Alignment segmen LOAD ($ABI) =="
"$TC/llvm-readelf" -lW "$OUT/lib${BIN}.so" | grep ' LOAD ' || true
