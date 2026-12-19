# Laporan build terakhir (otomatis)
- commit: f0980f2f8071f46fd1dc9fd08d6be2d805743f0e
- status job sampai langkah ini: failure

## libproot di dalam APK
     5608  1981-01-01 01:01   lib/arm64-v8a/libproot-loader.so
   327944  1981-01-01 01:01   lib/arm64-v8a/libproot.so
     5688  1981-01-01 01:01   lib/armeabi-v7a/libproot-loader.so
   285344  1981-01-01 01:01   lib/armeabi-v7a/libproot.so

## Alignment segmen LOAD arm64-v8a (kolom terakhir harus >= 0x4000)
### app/src/main/jniLibs/arm64-v8a/libproot-loader.so
  LOAD           0x000000 0x0000000000200000 0x0000000000200000 0x000120 0x000120 R   0x1000
  LOAD           0x001000 0x0000005400000000 0x0000005400000000 0x000400 0x000400 R E 0x1000
### app/src/main/jniLibs/arm64-v8a/libproot.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x0194c4 0x0194c4 R   0x4000
  LOAD           0x0194c4 0x000000000001d4c4 0x000000000001d4c4 0x0306bc 0x0306bc R E 0x4000
  LOAD           0x049b80 0x0000000000051b80 0x0000000000051b80 0x0016e0 0x002480 RW  0x4000
  LOAD           0x04b260 0x0000000000057260 0x0000000000057260 0x0046ac 0x008df8 RW  0x4000

## Peringatan/galat dari log Gradle (30 baris terakhir)
BUILD FAILED in 1m 11s
