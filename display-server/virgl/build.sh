#!/usr/bin/env bash
# Bangun server VirGL (virgl_test_server) untuk Android → jniLibs/<abi>/libvirgl_server.so
#
# Pemakaian: ANDROID_NDK_HOME=/path/ndk bash display-server/virgl/build.sh <arm64-v8a|armeabi-v7a>
# Kebutuhan host: meson ninja pkg-config git curl python3-yaml libdrm-dev libgbm-dev
#
# Sumber: virglrenderer + libepoxy (MIT) dengan patch Android dari termux-packages
# (packages/virglrenderer), dikunci pada satu commit.
set -euo pipefail

ABI="${1:?Pemakaian: build.sh <arm64-v8a|armeabi-v7a>}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API=26

VIRGL_VER="1.3.0"
VIRGL_SHA="56170f8caa1bb642a2624b649e3bcca095ec2834814e5c308efc8a85a709e4ce"
EPOXY_VER="1.5.10"
EPOXY_SHA="a7ced37f4102b745ac86d6a70a9da399cc139ff168ba6b8002b4d8d43c900c15"
TERMUX_COMMIT="fad313df2fcff4338a98f7c8ce5860d62c86cd8e"
FAKE_PREFIX="/data/local/tmp/wm-virgl"

case "$ABI" in
  arm64-v8a)   TRIPLE="aarch64-linux-android";    CPU="aarch64"; PAGE=", '-Wl,-z,max-page-size=16384'" ;;
  armeabi-v7a) TRIPLE="armv7a-linux-androideabi"; CPU="arm";     PAGE="" ;;
  *) echo "ABI tidak didukung: $ABI" >&2; exit 1 ;;
esac

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
WORK="$ROOT_DIR/display-server/.build-deps/virgl-$ABI"
OUT="$ROOT_DIR/app/src/main/jniLibs/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

rm -rf "$WORK"
mkdir -p "$WORK/stub/include" "$WORK/stub/pkgconfig" "$OUT"
cd "$WORK"

fetch() { # url berkas sha256
  curl -fL --retry 3 --retry-delay 3 -sS "$1" -o "$2"
  echo "$3  $2" | sha256sum -c -
}
fetch "https://gitlab.freedesktop.org/virgl/virglrenderer/-/archive/virglrenderer-$VIRGL_VER/virglrenderer-virglrenderer-$VIRGL_VER.tar.gz" virgl.tar.gz "$VIRGL_SHA"
fetch "https://github.com/anholt/libepoxy/archive/refs/tags/$EPOXY_VER.tar.gz" epoxy.tar.gz "$EPOXY_SHA"

mkdir src && tar -xf virgl.tar.gz -C src --strip-components=1
mkdir -p src/subprojects/libepoxy && tar -xf epoxy.tar.gz -C src/subprojects/libepoxy --strip-components=1

git init -q termux
git -C termux fetch -q --depth 1 --filter=blob:none https://github.com/termux/termux-packages.git "$TERMUX_COMMIT"
git -C termux sparse-checkout set packages/virglrenderer
git -C termux checkout -q FETCH_HEAD

for p in termux/packages/virglrenderer/*.patch; do
  echo "== patch $(basename "$p")"
  sed "s%@TERMUX_PREFIX@%$FAKE_PREFIX%g" "$p" | patch -d src -p1 --silent
done

# Mode Android ditentukan dari nama program; di APK namanya harus libvirgl_server.so.
grep -rl '"virgl_test_server_android"' src/src src/vtest | while read -r f; do
  sed -i 's/"virgl_test_server_android"/"libvirgl_server.so"/g' "$f"
done
grep -rq '"libvirgl_server.so"' src/src src/vtest || { echo "ERROR: penanda mode Android tidak ditemukan" >&2; exit 1; }

# gbm dan libdrm hanya dibutuhkan headernya saat kompilasi.
cp /usr/include/gbm.h /usr/include/xf86drm.h /usr/include/xf86drmMode.h stub/include/
cp -r /usr/include/libdrm stub/include/libdrm
for pc in "gbm 23.0.0" "libdrm 2.4.120"; do
  set -- $pc
  printf 'Name: %s\nDescription: stub header\nVersion: %s\nCflags: -I%s/stub/include -I%s/stub/include/libdrm\n' \
    "$1" "$2" "$WORK" "$WORK" > "stub/pkgconfig/$1.pc"
done

cat > cross.ini <<CROSS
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

[built-in options]
c_args = ['-fPIC', '-O2', '-DTERMUX_PREFIX="$FAKE_PREFIX"', '-Wno-error=gnu-offsetof-extensions']
c_link_args = ['-llog', '-landroid'$PAGE]
CROSS

PKG_CONFIG_LIBDIR="$WORK/stub/pkgconfig" meson setup build src \
  --cross-file cross.ini \
  --buildtype release \
  --force-fallback-for=epoxy \
  -Ddefault_library=static \
  -Dplatforms=egl \
  -Dvenus=false \
  -Dlibepoxy:egl=yes \
  -Dlibepoxy:glx=no \
  -Dlibepoxy:x11=false \
  -Dlibepoxy:tests=false
ninja -C build vtest/virgl_test_server
"$TC/llvm-strip" -o "$OUT/libvirgl_server.so" build/vtest/virgl_test_server
echo "OK: $OUT/libvirgl_server.so"
