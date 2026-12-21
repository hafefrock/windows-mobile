#!/usr/bin/env bash
# Bangun dependensi sysroot lintas-kompilasi untuk native-qemu (zlib, libffi, pixman, glib, libslirp)
# memakai Android NDK r27+.
#
# Pemakaian:
#   ANDROID_NDK_HOME=/path/ndk ./native-qemu/build-deps.sh <arm64-v8a|armeabi-v7a> [prefix_dir]
#
# Hasil default: native-qemu/.sysroot/<abi>
set -euo pipefail

ABI="${1:?Pemakaian: build-deps.sh <arm64-v8a|armeabi-v7a> [prefix_dir]}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"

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

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT_DIR/native-qemu/.build-deps/$ABI"
PREFIX="${2:-$ROOT_DIR/native-qemu/.sysroot/$ABI}"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

CC="$TC/${TRIPLE}${API}-clang"
CXX="$TC/${TRIPLE}${API}-clang++"
AR="$TC/llvm-ar"
RANLIB="$TC/llvm-ranlib"
STRIP="$TC/llvm-strip"

ZLIB_VER="1.3.1"
FFI_VER="3.4.6"
PIXMAN_VER="0.43.4"
GLIB_VER="2.80.5"
SLIRP_VER="4.8.0"

mkdir -p "$WORK" "$PREFIX/lib/pkgconfig" "$PREFIX/include"

export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PKG_CONFIG_LIBDIR"
export CFLAGS="-fPIC -O2 -I$PREFIX/include"
export LDFLAGS="-L$PREFIX/lib $EXTRA_LDFLAGS"

CROSS_FILE="$WORK/meson-cross.txt"
cat > "$CROSS_FILE" <<EOF
[binaries]
c = '$CC'
cpp = '$CXX'
ar = '$AR'
strip = '$STRIP'
pkg-config = 'pkg-config'

[built-in options]
c_args = ['-fPIC', '-O2', '-I$PREFIX/include']
c_link_args = ['-L$PREFIX/lib'$( [ -n "$EXTRA_LDFLAGS" ] && echo ", '$EXTRA_LDFLAGS'" || echo "" )]

[host_machine]
system = 'android'
cpu_family = '$CPU'
cpu = '$CPU'
endian = 'little'
EOF

# 1. zlib
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/zlib.pc" ]; then
  curl -fsSL "https://zlib.net/zlib-${ZLIB_VER}.tar.gz" -o zlib.tar.gz
  rm -rf "zlib-${ZLIB_VER}" && tar xzf zlib.tar.gz
  cd "zlib-${ZLIB_VER}"
  CHOST="$TRIPLE" CC="$CC" AR="$AR" RANLIB="$RANLIB" CFLAGS="$CFLAGS" LDFLAGS="$LDFLAGS" \
    ./configure --prefix="$PREFIX" --static
  make -j"$(nproc)"
  make install
fi

# 2. libffi
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/libffi.pc" ]; then
  curl -fsSL "https://github.com/libffi/libffi/releases/download/v${FFI_VER}/libffi-${FFI_VER}.tar.gz" -o libffi.tar.gz
  rm -rf "libffi-${FFI_VER}" && tar xzf libffi.tar.gz
  cd "libffi-${FFI_VER}"
  CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" CFLAGS="$CFLAGS" LDFLAGS="$LDFLAGS" \
    ./configure --host="$TRIPLE" --prefix="$PREFIX" --enable-static --disable-shared --disable-docs
  make -j"$(nproc)"
  make install
fi

# 3. pixman
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/pixman-1.pc" ]; then
  curl -fsSL "https://cairographics.org/releases/pixman-${PIXMAN_VER}.tar.gz" -o pixman.tar.gz
  rm -rf "pixman-${PIXMAN_VER}" && tar xzf pixman.tar.gz
  cd "pixman-${PIXMAN_VER}"
  meson setup build --cross-file "$CROSS_FILE" --prefix="$PREFIX" \
    --default-library=static -Dtests=disabled -Ddemos=disabled -Dgtk=disabled
  ninja -C build -j"$(nproc)"
  ninja -C build install
fi

# 4. glib (minimal, menggunakan subproject pcre2 bila diperlukan)
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/glib-2.0.pc" ]; then
  GLIB_MINOR="${GLIB_VER%.*}"
  curl -fsSL "https://download.gnome.org/sources/glib/${GLIB_MINOR}/glib-${GLIB_VER}.tar.xz" -o glib.tar.xz
  rm -rf "glib-${GLIB_VER}" && tar xf glib.tar.xz
  cd "glib-${GLIB_VER}"
  meson setup build --cross-file "$CROSS_FILE" --prefix="$PREFIX" \
    --default-library=static -Dselinux=disabled -Dxattr=false -Dlibmount=disabled \
    -Dman-pages=disabled -Dtests=false -Dinstalled_tests=false -Dintrospection=disabled \
    -Ddocumentation=false -Dglib_assert=false -Dlibelf=disabled -Dnls=disabled
  ninja -C build -j"$(nproc)"
  ninja -C build install
fi

# 5. libslirp
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/slirp.pc" ]; then
  curl -fsSL "https://gitlab.freedesktop.org/slirp/libslirp/-/archive/v${SLIRP_VER}/libslirp-v${SLIRP_VER}.tar.gz" -o slirp.tar.gz
  rm -rf "libslirp-v${SLIRP_VER}" && tar xzf slirp.tar.gz
  cd "libslirp-v${SLIRP_VER}"
  meson setup build --cross-file "$CROSS_FILE" --prefix="$PREFIX" \
    --default-library=static
  ninja -C build -j"$(nproc)"
  ninja -C build install
fi

echo "Sysroot dependensi QEMU siap di: $PREFIX"
ls -la "$PREFIX/lib/pkgconfig"
