#!/usr/bin/env bash
# Build libproot.so dan libproot-loader.so untuk satu ABI Android.
# libtalloc di-link STATIS ke proot, jadi tidak ada libtalloc.so terpisah.
#
# Pemakaian:  ANDROID_NDK_HOME=/path/ndk ./native-proot/build.sh arm64-v8a
#             ANDROID_NDK_HOME=/path/ndk ./native-proot/build.sh armeabi-v7a
#
# Hasil: app/src/main/jniLibs/<abi>/{libproot.so,libproot-loader.so}
# Kebutuhan host (Linux x86_64): bash, curl, git, make, python3, sha256sum, binutils (ld host).
#
# STATUS: dijalankan otomatis oleh task Gradle `buildNativeProot` dan workflow native-proot.yml.
# Di akhir, skrip mencetak alignment segmen LOAD hasil build (peringatan `WARN:` bila arm64-v8a
# < 0x4000 = 16 KB) supaya terbaca di log CI dan BUILD_REPORT.md.
set -euo pipefail

ABI="${1:?Pemakaian: build.sh <arm64-v8a|armeabi-v7a>}"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME ke direktori NDK}"
API="${ANDROID_API:-24}"
# Versi & checksum sama dengan resep libtalloc di termux-packages (master).
TALLOC_VERSION="2.5.0"
TALLOC_SHA256="912afa237510ae542a7733998eb18a12bcda35ab6729c8e2ddb43e8d0ebab007"
# Fork Termux dari PRoot (patch Android/Bionic). Sematkan ke commit tertentu bila sudah stabil.
PROOT_REPO="${PROOT_REPO:-https://github.com/termux/proot.git}"
PROOT_REF="${PROOT_REF:-master}"

case "$ABI" in
  arm64-v8a)   TRIPLE="aarch64-linux-android";   EXTRA_LDFLAGS="-Wl,-z,max-page-size=16384"; LOADER_EXTRA_LDFLAGS="-Wl,-z,max-page-size=16384" ;;
  armeabi-v7a) TRIPLE="armv7a-linux-androideabi"; EXTRA_LDFLAGS=""; LOADER_EXTRA_LDFLAGS="" ;;
  *) echo "ABI tidak didukung: $ABI (hanya arm64-v8a / armeabi-v7a)" >&2; exit 1 ;;
esac

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$ROOT_DIR/native-proot/.build/$ABI"
PREFIX="$WORK/prefix"
OUT="$ROOT_DIR/app/src/main/jniLibs/$ABI"
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"

export CC="$TC/${TRIPLE}${API}-clang"
export AR="$TC/llvm-ar"
export NM="$TC/llvm-nm"
export STRIP="$TC/llvm-strip"
export CFLAGS="-fPIC -O2"
export LDFLAGS="$EXTRA_LDFLAGS"

rm -rf "$WORK"
mkdir -p "$WORK" "$PREFIX" "$OUT"

# ---------- 1. libtalloc (statis) ----------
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
-Wl,--version-script support: FAIL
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

# Buat libtalloc.a dari objek hasil build, lalu hapus varian .so agar linker proot memilih
# versi statis. Selain talloc*.o, arsip HARUS memuat objek libreplace (lib/replace) karena
# talloc 2.5.0 memanggil rep_memset_explicit dkk. Objek dipilih lewat simbol yang
# didefinisikannya (talloc*/rep_*), dan objek yang punya main() (program tes) dilewati.
OBJS=()
while IFS= read -r obj; do
  syms="$("$NM" --defined-only "$obj" 2>/dev/null || true)"
  if grep -qE ' [TDRBtdrb] (_?talloc|_?rep_)' <<<"$syms" && ! grep -qE ' T main$' <<<"$syms"; then
    OBJS+=("$obj")
  fi
done < <(find bin/default -name '*.o' | sort)
if [ "${#OBJS[@]}" -eq 0 ]; then
  echo "Tidak ada objek talloc/replace ditemukan di bin/default" >&2
  exit 1
fi
echo "libtalloc.a memuat ${#OBJS[@]} objek:"
printf '  %s\n' "${OBJS[@]}"
rm -f bin/default/libtalloc.a
"$AR" rcs bin/default/libtalloc.a "${OBJS[@]}"
install -Dm644 bin/default/libtalloc.a "$PREFIX/lib/libtalloc.a"
rm -f "$PREFIX"/lib/libtalloc.so*

# ---------- 2. PRoot + loader ----------
cd "$WORK"
git clone --depth 1 --branch "$PROOT_REF" "$PROOT_REPO" proot
cd proot/src

# Clang di NDK 27 menjadikan "implicit function declaration" sebagai galat, sedangkan
# extension/ashmem_memfd/ashmem_memfd.c memakai strcmp/memset tanpa #include <string.h>.
# Tambahkan include langsung ke berkas itu (JANGAN lewat -include di CFLAGS: flag itu ikut
# diterapkan ke loader/assembly.S dan merusak assembler).
sed -i '1i #include <string.h>' extension/ashmem_memfd/ashmem_memfd.c
export CFLAGS="$CFLAGS -Wno-implicit-function-declaration"
export CPPFLAGS="-I$PREFIX/include -D_FILE_OFFSET_BITS=64 -DARG_MAX=131072"
export LDFLAGS="-L$PREFIX/lib $EXTRA_LDFLAGS"

# Loader PRoot dilink terpisah (-static -nostdlib) memakai variabel LOADER_LDFLAGS milik
# GNUmakefile, yang memakai `+=`. Karena itu flag ini HARUS lewat environment (nilai awal yang
# lalu ditambah oleh makefile). JANGAN dioper sebagai argumen `make LOADER_LDFLAGS=...`:
# argumen command line menimpa isi variabel dan menghapus -static/-nostdlib/-Ttext.
export LOADER_LDFLAGS="$LOADER_EXTRA_LDFLAGS"

# CC/LD/STRIP/OBJCOPY/OBJDUMP di-override lewat command line karena GNUmakefile
# bawaan memakai $(CROSS_COMPILE)gcc, sedangkan NDK memakai clang berprefiks triple.
make -j"$(nproc)" GIT=false \
  CC="$CC" LD="$CC" STRIP="$STRIP" \
  OBJCOPY="$TC/llvm-objcopy" OBJDUMP="$TC/llvm-objdump"

# ---------- 3. Pasang ke jniLibs ----------
cp proot "$OUT/libproot.so"
cp loader/loader "$OUT/libproot-loader.so"
"$STRIP" --strip-unneeded "$OUT/libproot.so" "$OUT/libproot-loader.so"

echo "Selesai: $OUT"
ls -l "$OUT"

# ---------- 4. Verifikasi alignment segmen LOAD ----------
# arm64-v8a harus >= 0x4000 (16 KB) agar berjalan di perangkat Android 15+ berpage 16 KB.
echo "== Alignment segmen LOAD ($ABI) =="
for f in "$OUT/libproot.so" "$OUT/libproot-loader.so"; do
  echo "### $f"
  "$TC/llvm-readelf" -lW "$f" | grep ' LOAD ' || true
  if [ "$ABI" = "arm64-v8a" ]; then
    while read -r align; do
      if (( align < 16384 )); then
        echo "WARN: $(basename "$f") segmen LOAD align $align < 0x4000 (16 KB)"
      fi
    done < <("$TC/llvm-readelf" -lW "$f" | awk '/ LOAD /{print $NF}')
  fi
done
