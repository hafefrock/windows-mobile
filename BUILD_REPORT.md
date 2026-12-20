# Laporan build terakhir (otomatis)
- commit: e7508848685917072968586463c8f7ca2115c852
- status job sampai langkah ini: cancelled

## libproot di dalam APK
APK tidak terbentuk

## Alignment segmen LOAD arm64-v8a (kolom terakhir harus >= 0x4000)
### app/src/main/jniLibs/arm64-v8a/libproot-loader.so
  LOAD           0x000000 0x0000000000200000 0x0000000000200000 0x000120 0x000120 R   0x4000
  LOAD           0x004000 0x0000005400000000 0x0000005400000000 0x000400 0x000400 R E 0x4000
### app/src/main/jniLibs/arm64-v8a/libproot.so
  LOAD           0x000000 0x0000000000000000 0x0000000000000000 0x0194c4 0x0194c4 R   0x4000
  LOAD           0x0194c4 0x000000000001d4c4 0x000000000001d4c4 0x0306bc 0x0306bc R E 0x4000
  LOAD           0x049b80 0x0000000000051b80 0x0000000000051b80 0x0016e0 0x002480 RW  0x4000
  LOAD           0x04b260 0x0000000000057260 0x0000000000057260 0x0076ac 0x00bdf8 RW  0x4000

## Peringatan/galat dari log Gradle (30 baris terakhir)
