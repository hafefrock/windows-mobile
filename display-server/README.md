# display-server — Display server Wayland (Phase 6)

Compositor Wayland **perangkat lunak** untuk Windows Mobile, ditulis dengan Rust + [Smithay](https://github.com/Smithay/smithay)
(hanya sisi protokol; tanpa backend DRM/GBM/libinput/EGL). Aplikasi Linux di dalam distro (PRoot) terhubung lewat socket
Wayland, dan tiap `xdg_toplevel` menjadi jendela terpisah yang digambar ke `Surface` Android (`ANativeWindow`).

## Status (Tahap 1)

- Protokol: `wl_compositor` + `wl_subcompositor`, `wl_shm` (ARGB/XRGB/ABGR/XBGR 8888), `xdg_shell` (toplevel + popup),
  `xdg_decoration` (selalu *server-side*), `wl_seat` (pointer + keyboard), `wl_output` (skala bulat),
  `wl_data_device` (clipboard teks dua arah).
- Rendering: CPU (salin buffer `wl_shm` → kanvas ARGB → `ANativeWindow`). **Belum ada akselerasi GPU.**
- Skala keluaran bulat (mis. 2): aplikasi menggambar di ukuran logis, kanvas diperbesar ke piksel fisik.
- Belum ada: `wp_viewporter`, `linux-dmabuf`, XWayland, `wl_touch` (sentuhan diterjemahkan ke pointer di sisi Kotlin),
  grab popup, region input klien, layout non-US (teks non-ASCII dilewati).

## Struktur

| Berkas | Isi |
|---|---|
| `src/state.rs` | Keadaan compositor + semua handler protokol, komposisi, injeksi input |
| `src/server.rs` | Thread compositor (calloop), socket, antarmuka perintah (`DisplayServer`, `Command`) |
| `src/render.rs` | Blending/penskalaan piksel, konversi format shm |
| `src/input.rs` | Tombol Android → evdev, teks ASCII → tombol |
| `src/android.rs` | JNI `com.example.data.WaylandNative` + sink `ANativeWindow` (fitur `android-api`) |
| `tests/` | Tes ujung-ke-ujung dengan klien Wayland sungguhan (`wayland-client`) |
| `build-deps.sh` | Bangun `libxkbcommon` statis untuk Android (satu-satunya library C yang dibutuhkan) |
| `build.sh` | Build `libwinmobile_display.so` ke `app/src/main/jniLibs/<abi>/` |
| `make-xkb-assets.sh` | Salin data keymap XKB ke `app/src/main/assets/xkb` |

## Menjalankan tes di host

```bash
sudo apt-get install -y libxkbcommon-dev xkb-data pkg-config
cd display-server
cargo test                         # unit + e2e (klien Wayland sungguhan lewat socket)
cargo check --features android-api # periksa tipe jembatan JNI tanpa NDK
```

## Build Android

```bash
export ANDROID_NDK_HOME=/path/ndk
bash display-server/build-deps.sh arm64-v8a   # sekali per ABI
bash display-server/build.sh arm64-v8a
bash display-server/make-xkb-assets.sh        # butuh paket xkb-data
```

CI: `.github/workflows/native-display.yml` (dipanggil oleh `android-build.yml`).

## Cara kerja di perangkat

1. `WaylandSession.start(context, distro)` menyalin aset XKB, menulis skrip `wm-gui` ke rootfs distro, lalu memanggil
   `nativeStart` (thread compositor + socket `<rootfs>/tmp/wm-runtime/wayland-0`).
2. Di dalam PRoot socket itu terlihat sebagai `/tmp/wm-runtime/wayland-0`. Jalankan aplikasi dengan `wm-gui <perintah>`
   (menyetel `XDG_RUNTIME_DIR`, `WAYLAND_DISPLAY`, `GDK_BACKEND=wayland`, dst.).
3. `LinuxGuiActivity` memantau daftar jendela dan memasang `SurfaceView` tiap tab ke compositor.

## Catatan

- libxkbcommon bisa **crash** bila data XKB tidak ada; karena itu `DisplayServer::start` memeriksa
  `$XKB_CONFIG_ROOT/rules/evdev` lebih dulu dan mengembalikan galat biasa.
- Panjang path socket unix dibatasi 108 byte; `WaylandSession` menolak path yang terlalu panjang.
