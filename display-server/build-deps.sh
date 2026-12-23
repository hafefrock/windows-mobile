#!/usr/bin/env bash
# Bangun libxkbcommon (statis) untuk Android — satu-satunya library C yang dibutuhkan compositor.
#
# Pemakaian: ANDROID_NDK_HOME=/path/ndk bash display-server/build-deps.sh <arm64-v8a|armeabi-v7a>
# Hasil: display-server/.sysroot/<abi>/{lib/libxkbcommon.a,include,lib/pkgconfig}
#
# Kebutuhan host: meson, ninja, bison, curl, pkg-config.
set -euo pipefail

ABI="${1:?Pemakaian: build-deps.sh <arm64-v8a|armeabi-v7a>}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"
XKB_VER="1.7.0"

case "$ABI" in
  arm64-v8a)   TRIPLE="aarch64-linux-android";   CPU_FAMILY="aarch64"; LDARGS="'-Wl,-z,max-page-size=16384'" ;;
  armeabi-v7a) TRIPLE="armv7a-linux-androideabi"; CPU_FAMILY="arm";     LDARGS="" ;;
  *) echo "ABI tidak didukung: $ABI" >&2; exit 1 ;;
esac

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT_DIR/display-server/.build-deps/$ABI"
PREFIX="$ROOT_DIR/display-server/.sysroot/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

if [ -f "$PREFIX/lib/libxkbcommon.a" ] && [ -f "$PREFIX/lib/pkgconfig/xkbcommon.pc" ]; then
  echo "libxkbcommon sudah ada di $PREFIX"
  exit 0
fi

mkdir -p "$WORK" "$PREFIX"
cd "$WORK"

TARBALL="libxkbcommon-$XKB_VER.tar.gz"
if [ ! -f "$TARBALL" ]; then
  for url in \
    "https://github.com/xkbcommon/libxkbcommon/archive/refs/tags/xkbcommon-$XKB_VER.tar.gz" \
    "https://xkbcommon.org/download/libxkbcommon-$XKB_VER.tar.xz"; do
    echo "== Mengunduh libxkbcommon dari $url =="
    if curl -fL --retry 3 --retry-delay 2 -sS "$url" -o "$TARBALL"; then break; fi
    rm -f "$TARBALL"
  done
  [ -f "$TARBALL" ] || { echo "ERROR: gagal mengunduh libxkbcommon" >&2; exit 1; }
fi

rm -rf src build
mkdir src
tar -xf "$TARBALL" -C src --strip-components=1

cat > cross.ini <<CROSS
[binaries]
c = '$TC/${TRIPLE}${API}-clang'
cpp = '$TC/${TRIPLE}${API}-clang++'
ar = '$TC/llvm-ar'
strip = '$TC/llvm-strip'
ranlib = '$TC/llvm-ranlib'
pkg-config = 'pkg-config'

[host_machine]
system = 'android'
cpu_family = '$CPU_FAMILY'
cpu = '$CPU_FAMILY'
endian = 'little'

[built-in options]
c_args = ['-fPIC', '-O2']
c_link_args = [$LDARGS]
CROSS

meson setup build src \
  --cross-file cross.ini \
  --prefix "$PREFIX" --libdir lib \
  --buildtype release \
  -Ddefault_library=static \
  -Db_staticpic=true \
  -Denable-tools=false \
  -Denable-x11=false \
  -Denable-wayland=false \
  -Denable-docs=false \
  -Denable-xkbregistry=false \
  -Denable-bash-completion=false
# Bangun HANYA library-nya. Target bawaan meson juga mengompilasi program tes yang memakai ICU
# (u_istitle, dst.) yang baru ada di Android 31, sehingga gagal untuk minSdk 24.
ninja -C build libxkbcommon.a
meson install -C build --no-rebuild
echo "libxkbcommon $XKB_VER ($ABI) terpasang di $PREFIX"
