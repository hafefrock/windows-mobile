# Laporan build terakhir (otomatis)
- commit: 1d004cbf8ef521576880bcb4da3a07885f603c97
- status job sampai langkah ini: success

## libproot di dalam APK
    17928  1981-01-01 01:01   lib/arm64-v8a/libproot-loader.so
   363592  1981-01-01 01:01   lib/arm64-v8a/libproot.so
     5712  1981-01-01 01:01   lib/armeabi-v7a/libproot-loader.so
   303504  1981-01-01 01:01   lib/armeabi-v7a/libproot.so

## Alignment segmen LOAD arm64-v8a (kolom terakhir harus >= 0x4000)
### app/src/main/jniLibs/arm64-v8a/libproot-loader.so
  LOAD           0x000000 0x0000000000200000 0x0000000000200000 0x000120 0x000120 R   0x4000
  LOAD           0x004000 0x0000005400000000 0x0000005400000000 0x00041c 0x00041c R E 0x4000
### app/src/main/jniLibs/arm64-v8a/libproot.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x01a81c 0x01a81c R   0x4000
  LOAD           0x01a81c 0x000000000001e81c 0x000000000001e81c 0x034d94 0x034d94 R E 0x4000
  LOAD           0x04f5b0 0x00000000000575b0 0x00000000000575b0 0x001720 0x001a50 RW  0x4000
  LOAD           0x050cd0 0x000000000005ccd0 0x000000000005ccd0 0x007780 0x00bf20 RW  0x4000
### app/src/main/jniLibs/arm64-v8a/libqemu-img.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x1ec40c 0x1ec40c R   0x4000
  LOAD           0x1ec410 0x00000000001f0410 0x00000000001f0410 0x1c4be0 0x1c4be0 R E 0x4000
  LOAD           0x3b0ff0 0x00000000003b8ff0 0x00000000003b8ff0 0x007bc8 0x008010 RW  0x4000
  LOAD           0x3b8bb8 0x00000000003c4bb8 0x00000000003c4bb8 0x00e8cc 0x00ff00 RW  0x4000
### app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x9d8d1c 0x9d8d1c R   0x4000
  LOAD           0x9dc000 0x00000000009e0000 0x00000000009e0000 0xc2e830 0xc2e830 R E 0x4000
  LOAD           0x160a830 0x0000000001612830 0x0000000001612830 0xc5cd20 0xc5d7d0 RW  0x4000
  LOAD           0x2267550 0x0000000002273550 0x0000000002273550 0x14a9a8 0x170be8 RW  0x4000
### app/src/main/jniLibs/arm64-v8a/libwinmobile_daemon.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x0e9d5c 0x0e9d5c R   0x4000
  LOAD           0x0e9d80 0x00000000000edd80 0x00000000000edd80 0x1af200 0x1af200 R E 0x4000
  LOAD           0x298f80 0x00000000002a0f80 0x00000000002a0f80 0x00d6f8 0x00e080 RW  0x4000
  LOAD           0x2a6678 0x00000000002b2678 0x00000000002b2678 0x000f48 0x001880 RW  0x4000

## Peringatan/galat dari log Gradle (30 baris terakhir)
