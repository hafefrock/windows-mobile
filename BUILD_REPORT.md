# Laporan build terakhir (otomatis)
- commit: 73683b14dca83dae08a447e16cee550ba749a168
- status job sampai langkah ini: success

## libproot di dalam APK
    17896  1981-01-01 01:01   lib/arm64-v8a/libproot-loader.so
   340232  1981-01-01 01:01   lib/arm64-v8a/libproot.so
     5688  1981-01-01 01:01   lib/armeabi-v7a/libproot-loader.so
   285344  1981-01-01 01:01   lib/armeabi-v7a/libproot.so

## Alignment segmen LOAD arm64-v8a (kolom terakhir harus >= 0x4000)
### app/src/main/jniLibs/arm64-v8a/libproot-loader.so
  LOAD           0x000000 0x0000000000200000 0x0000000000200000 0x000120 0x000120 R   0x4000
  LOAD           0x004000 0x0000005400000000 0x0000005400000000 0x000400 0x000400 R E 0x4000
### app/src/main/jniLibs/arm64-v8a/libproot.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x0194c4 0x0194c4 R   0x4000
  LOAD           0x0194c4 0x000000000001d4c4 0x000000000001d4c4 0x0306bc 0x0306bc R E 0x4000
  LOAD           0x049b80 0x0000000000051b80 0x0000000000051b80 0x0016e0 0x002480 RW  0x4000
  LOAD           0x04b260 0x0000000000057260 0x0000000000057260 0x0076ac 0x00bdf8 RW  0x4000
### app/src/main/jniLibs/arm64-v8a/libwinmobile_daemon.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x0e9d54 0x0e9d54 R   0x4000
  LOAD           0x0e9d80 0x00000000000edd80 0x00000000000edd80 0x1aec80 0x1aec80 R E 0x4000
  LOAD           0x298a00 0x00000000002a0a00 0x00000000002a0a00 0x00d6d8 0x00e600 RW  0x4000
  LOAD           0x2a60d8 0x00000000002b20d8 0x00000000002b20d8 0x000f48 0x001880 RW  0x4000

## Peringatan/galat dari log Gradle (30 baris terakhir)
