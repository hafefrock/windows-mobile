# native-pty

Modul C/C++ (NDK + CMake + JNI) untuk terminal interaktif sejati berbasis PTY.

- Status: **kerangka awal** (Phase 0). Implementasi `openpty()`/`forkpty()` ada di Phase 2.
- ABI target: `arm64-v8a` dan `armeabi-v7a`.
- Belum dihubungkan ke Gradle (`externalNativeBuild`), supaya build APK yang ada tidak terganggu.
