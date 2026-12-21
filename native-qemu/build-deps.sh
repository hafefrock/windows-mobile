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
ICONV_VER="1.17"
GLIB_VER="2.80.5"
SLIRP_VER="4.8.0"

fetch() {
  local out="$1"
  shift
  for url in "$@"; do
    echo "== Mengunduh $out dari $url =="
    if curl -fL --retry 3 --retry-delay 2 -sS "$url" -o "$out"; then
      return 0
    fi
    echo "WARN: Gagal mengunduh dari $url, mencoba mirror berikutnya..." >&2
    rm -f "$out"
  done
  echo "ERROR: Semua mirror gagal untuk $out" >&2
  return 1
}

mkdir -p "$WORK" "$PREFIX/lib/pkgconfig" "$PREFIX/include"

export PKG_CONFIG_LIBDIR="$PREFIX/lib/pkgconfig"
export PKG_CONFIG_PATH="$PKG_CONFIG_LIBDIR"
export CFLAGS="-fPIC -O2 -I$PREFIX/include"
export LDFLAGS="-L$PREFIX/lib $EXTRA_LDFLAGS"

LINK_ARGS="'-L$PREFIX/lib'"
if [ -n "$EXTRA_LDFLAGS" ]; then
  LINK_ARGS="$LINK_ARGS, '$EXTRA_LDFLAGS'"
fi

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
cpp_args = ['-fPIC', '-O2', '-I$PREFIX/include']
c_link_args = [$LINK_ARGS]
cpp_link_args = [$LINK_ARGS]

[host_machine]
system = 'android'
cpu_family = '$CPU'
cpu = '$CPU'
endian = 'little'
EOF

# 1. zlib
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/zlib.pc" ]; then
  echo "== [1/5] Membangun zlib ${ZLIB_VER} =="
  fetch zlib.tar.gz \
    "https://github.com/madler/zlib/releases/download/v${ZLIB_VER}/zlib-${ZLIB_VER}.tar.gz" \
    "https://zlib.net/fossils/zlib-${ZLIB_VER}.tar.gz" \
    "https://zlib.net/zlib-${ZLIB_VER}.tar.gz"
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
  echo "== [2/5] Membangun libffi ${FFI_VER} =="
  fetch libffi.tar.gz \
    "https://github.com/libffi/libffi/releases/download/v${FFI_VER}/libffi-${FFI_VER}.tar.gz"
  rm -rf "libffi-${FFI_VER}" && tar xzf libffi.tar.gz
  cd "libffi-${FFI_VER}"
  CC="$CC" CXX="$CXX" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" CFLAGS="$CFLAGS" LDFLAGS="$LDFLAGS" \
    ./configure --host="$TRIPLE" --prefix="$PREFIX" --enable-static --disable-shared --disable-docs --disable-multi-os-directory
  make -j"$(nproc)"
  make install
fi

# 3. pixman
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/pixman-1.pc" ]; then
  echo "== [3/5] Membangun pixman ${PIXMAN_VER} =="
  fetch pixman.tar.gz \
    "https://www.cairographics.org/releases/pixman-${PIXMAN_VER}.tar.gz" \
    "https://gitlab.freedesktop.org/pixman/pixman/-/archive/pixman-${PIXMAN_VER}/pixman-pixman-${PIXMAN_VER}.tar.gz"
  rm -rf pixman-src && mkdir -p pixman-src && tar xzf pixman.tar.gz --strip-components=1 -C pixman-src
  cd pixman-src
  meson setup build --cross-file "$CROSS_FILE" --prefix="$PREFIX" \
    --default-library=static -Dtests=disabled -Ddemos=disabled -Dgtk=disabled \
    -Dcpu-features-path="$ANDROID_NDK_HOME/sources/android/cpufeatures"
  ninja -C build -j"$(nproc)"
  ninja -C build install
fi

# libiconv (bionic baru punya iconv sejak API 28, dibutuhkan glib)
cd "$WORK"
if [ ! -f "$PREFIX/lib/libiconv.a" ]; then
  echo "== Membangun libiconv ${ICONV_VER} =="
  fetch libiconv.tar.gz \
    "https://ftp.gnu.org/pub/gnu/libiconv/libiconv-${ICONV_VER}.tar.gz" \
    "https://ftpmirror.gnu.org/libiconv/libiconv-${ICONV_VER}.tar.gz"
  rm -rf "libiconv-${ICONV_VER}" && tar xzf libiconv.tar.gz
  cd "libiconv-${ICONV_VER}"
  CC="$CC" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" CFLAGS="$CFLAGS" LDFLAGS="$LDFLAGS" \
    ./configure --host="$TRIPLE" --prefix="$PREFIX" --enable-static --disable-shared
  make -j"$(nproc)"
  make install
fi

# 4. glib (minimal)
cd "$WORK"
if [ ! -f "$PREFIX/lib/pkgconfig/glib-2.0.pc" ]; then
  echo "== [4/5] Membangun glib ${GLIB_VER} =="
  GLIB_MINOR="${GLIB_VER%.*}"
  fetch glib.tar.archive \
    "https://download.gnome.org/sources/glib/${GLIB_MINOR}/glib-${GLIB_VER}.tar.xz" \
    "https://gitlab.gnome.org/GNOME/glib/-/archive/${GLIB_VER}/glib-${GLIB_VER}.tar.gz"
  rm -rf glib-src && mkdir -p glib-src && tar xf glib.tar.archive --strip-components=1 -C glib-src
  cd glib-src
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
  echo "== [5/5] Membangun libslirp ${SLIRP_VER} =="
  fetch slirp.tar.gz \
    "https://gitlab.freedesktop.org/slirp/libslirp/-/archive/v${SLIRP_VER}/libslirp-v${SLIRP_VER}.tar.gz"
  rm -rf slirp-src && mkdir -p slirp-src && tar xzf slirp.tar.gz --strip-components=1 -C slirp-src
  cd slirp-src
  meson setup build --cross-file "$CROSS_FILE" --prefix="$PREFIX" \
    --default-library=static
  ninja -C build -j"$(nproc)"
  ninja -C build install
fi

echo "Sysroot dependensi QEMU siap di: $PREFIX"
ls -la "$PREFIX/lib/pkgconfig"
