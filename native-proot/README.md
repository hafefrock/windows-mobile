# native-proot

Skrip build biner PRoot untuk Android tanpa root.

Biner yang dihasilkan:
- `libproot.so`
- `libproot-loader.so`
- `libtalloc.so`

- Status: **kerangka awal** (Phase 0). Build sebenarnya dikerjakan di Phase 1.
- ABI target: `arm64-v8a` dan `armeabi-v7a`.
- Hasil build ditempatkan di `app/src/main/jniLibs/<abi>/`.
- Catatan: biner `arm64-v8a` perlu selaras halaman 16 KB (`-Wl,-z,max-page-size=16384`).
- Setiap biner dari sumber luar harus menyertakan pemberitahuan lisensinya.
