#!/usr/bin/env bash
# Build libproot.so, libproot-loader.so, libtalloc.so untuk satu ABI Android.
#
# Pemakaian:  ANDROID_NDK_HOME=/path/ndk ./native-proot/build.sh arm64-v8a
#             ANDROID_NDK_HOME=/path/ndk ./native-proot/build.sh armeabi-v7a
#
# Hasil: app/src/main/jniLibs/<abi>/{libproot.so,libproot-loader.so,libtalloc.so}
# Kebutuhan host (Linux x86_64): bash, curl, git, make, python3 (<= 3.11), patchelf, sha256sum.
#
# STATUS: belum pernah dijalankan end-to-end. Jalankan sekali lalu perbaiki bila perlu.
set -euo pipefail

ABI="${1:?Pemakaian: build.sh <arm64-v8a|armeabi-v7a>}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"
TALLOC_VERSION="2.1.11"
TALLOC_SHA256="639eb35556a0af999123c4d883e79be05ff9f00ab4f9e4ac2e5775f9c5eeeed3"
# Fork Termux dari PRoot (patch Android/Bionic). Sematkan ke commit tertentu bila sudah stabil.
PROOT_REPO="${PROOT_REPO:-https://github.com/termux/proot.git}"
PROOT_REF="${PROOT_REF:-master}"

case "$ABI" in
  arm64-v8a)   TRIPLE="aarch64-linux-android";   EXTRA_LDFLAGS="-Wl,-z,max-page-size=16384" ;;
  armeabi-v7a) TRIPLE="armv7a-linux-androideabi"; EXTRA_LDFLAGS="" ;;
  *) echo "ABI tidak didukung: $ABI (hanya arm64-v8a / armeabi-v7a)" >&2; exit 1 ;;
esac

# waf bawaan talloc 2.1.11 memakai modul `imp`, yang dihapus di Python 3.12.
if ! python3 -c 'import imp' 2>/dev/null; then
  echo "Python 3 di PATH tidak punya modul 'imp' (Python >= 3.12)." >&2
  echo "waf talloc ${TALLOC_VERSION} butuh Python <= 3.11. Pakai actions/setup-python dengan python-version 3.11." >&2
  exit 1
fi

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT_DIR/native-proot/.build/$ABI"
PREFIX="$WORK/prefix"
OUT="$ROOT_DIR/app/src/main/jniLibs/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

export CC="$TC/${TRIPLE}${API}-clang"
export AR="$TC/llvm-ar"
export STRIP="$TC/llvm-strip"
export CFLAGS="-fPIC -O2"
export LDFLAGS="$EXTRA_LDFLAGS"

rm -rf "$WORK"
mkdir -p "$WORK" "$PREFIX" "$OUT"

# ---------- 1. libtalloc ----------
cd "$WORK"
curl -fsSL "https://www.samba.org/ftp/talloc/talloc-${TALLOC_VERSION}.tar.gz" -o talloc.tar.gz
echo "${TALLOC_SHA256}  talloc.tar.gz" | sha256sum -c -
tar xzf talloc.tar.gz
cd "talloc-${TALLOC_VERSION}"

# Jawaban cross-compile (sama dengan resep libtalloc di termux-packages).
cat > cross-answers.txt <<'EOF'
Checking uname sysname type: "Linux"
Checking uname machine type: "dontcare"
Checking uname release type: "dontcare"
Checking uname version type: "dontcare"
Checking simple C program: OK
building library support: OK
Checking for large file support: OK
Checking for -D_FILE_OFFSET_BITS=64: OK
Checking for WORDS_BIGENDIAN: OK
Checking for C99 vsnprintf: OK
Checking for HAVE_SECURE_MKSTEMP: OK
rpath library support: OK
-Wl,--version-script support: OK
Checking correct behavior of strtoll: OK
Checking correct behavior of strptime: OK
Checking for HAVE_IFACE_GETIFADDRS: OK
Checking for HAVE_IFACE_IFCONF: OK
Checking for HAVE_IFACE_IFREQ: OK
Checking getconf LFS_CFLAGS: OK
Checking for large file support without additional flags: OK
Checking for working strptime: OK
Checking for HAVE_SHARED_MMAP: OK
Checking for HAVE_MREMAP: OK
Checking for HAVE_INCOHERENT_MMAP: OK
Checking getconf large file support flags work: OK
EOF

./configure --prefix="$PREFIX" --disable-rpath --disable-python \
  --cross-compile --cross-answers=cross-answers.txt
make -j"$(nproc)"
make install

# Android hanya memaketkan lib*.so di jniLibs, jadi SONAME harus "libtalloc.so" (bukan .so.2).
TALLOC_SO="$(ls "$PREFIX"/lib/libtalloc.so.*.* | head -n1)"
cp "$TALLOC_SO" "$WORK/libtalloc.so"
patchelf --set-soname libtalloc.so "$WORK/libtalloc.so"

# ---------- 2. PRoot + loader ----------
cd "$WORK"
git clone --depth 1 --branch "$PROOT_REF" "$PROOT_REPO" proot
cd proot/src
make -j"$(nproc)" \
  CPPFLAGS="-I$PREFIX/include -D_FILE_OFFSET_BITS=64 -DARG_MAX=131072" \
  LDFLAGS="-L$WORK $EXTRA_LDFLAGS" \
  LDLIBS="-l:libtalloc.so" \
  proot loader/loader

# proot mencari libtalloc.so.2 saat runtime -> arahkan ke nama yang ikut di-paket APK.
patchelf --replace-needed libtalloc.so.2 libtalloc.so proot || true

# ---------- 3. Pasang ke jniLibs ----------
cp proot "$OUT/libproot.so"
cp loader/loader "$OUT/libproot-loader.so"
cp "$WORK/libtalloc.so" "$OUT/libtalloc.so"
"$STRIP" --strip-unneeded "$OUT/libproot.so" "$OUT/libproot-loader.so" "$OUT/libtalloc.so"

echo "Selesai: $OUT"
ls -l "$OUT"
