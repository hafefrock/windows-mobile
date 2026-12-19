# AI Roadmap Windows Mobile — Local / Offline AI (ARMv7 & ARM64)

Dokumen ini adalah panduan teknis dan peta jalan untuk menanamkan **AI Lokal 100% Offline** ke dalam **Windows Mobile** — lengkap dari perangkat **RAM terkecil (1–2 GB / `armeabi-v7a` 32-bit)** hingga **RAM terbesar (16–24 GB+ / `arm64-v8a` 64-bit)**, tanpa ketergantungan pada API cloud.

> Untuk peta jalan inti sistem operasi Linux/Ubuntu/AVF/Wayland/X11, lihat [`ROADMAP.md`](./ROADMAP.md).

---

## 1. Perbedaan Kritis Arsitektur: `armeabi-v7a` (ARMv7) vs `arm64-v8a` (ARMv8/v9)

Sebelum memilih model, pahami dulu batas keras hardware Android:

| Aspek | `armeabi-v7a` (32-bit / ARMv7) | `arm64-v8a` (64-bit / ARMv8 & v9) |
|---|---|---|
| **Batas Alamat Memori per Proses** | **~2 GB – 3 GB maksimal** (walaupun RAM HP 4 GB!) | Sangat besar (mengikuti RAM fisik & swap) |
| **Ukuran File `.gguf` Maks Aman** | **≤ 1.0 – 1.3 GB** (wajib sisakan ruang OS + KV cache) | **≤ 55–65% dari total RAM fisik** (atau cek `MemAvailable`) |
| **Instruksi SIMD CPU** | NEON dasar saja (tanpa `fp16` / `dotprod` / `i8mm`) | `NEON`, `FP16`, `dotprod` (ARMv8.2+), `i8mm` (ARMv8.6+) |
| **Akselerasi GPU** | Sangat terbatas / sering tidak stabil → **CPU-only** | **Vulkan** (umum), **OpenCL** (Adreno Snapdragon cepat) |
| **Rekomendasi Engine** | `llama.cpp` build 32-bit minimal (`-DGGML_OPENMP=OFF` jika perlu) | `llama.cpp` (`arm64-v8a` + Vulkan/OpenCL) atau `LiteRT-LM` |
| **Ekspektasi Kecepatan** | ~1–6 token/detik (hanya untuk model sangat kecil) | ~8–45+ token/detik tergantung SoC & ukuran model |
| **Model yang Realistis** | **135M – 1.1B** (maks **1.5B** `Q3`/`IQ3` jika RAM cukup & OS lega) | **0.5B – 14B** (hingga **24B–32B** pada tablet/flagship 24 GB+) |

### Rumus Aman Memilih Model di Android
Android, launcher **Windows Mobile**, serta sesi Linux (PRoot/Ubuntu) memakan RAM. Jangan pernah memuat model mendekati 100% total RAM:

```text
Budget_Model_Maks = min(
    (MemTotal * 0.55) - (Linux_RootFS_RAM_Jika_Aktif),
    MemAvailable_Saat_Ini - 600 MB   # cadangan agar tidak di-kill LMK Android
)
Total_RAM_Model ≈ Ukuran_File_GGUF + KV_Cache(context) + 250–450 MB overhead
```

*Untuk `armeabi-v7a` (32-bit), tambahkan batas keras tambahan:* **`Ukuran_File_GGUF + KV_Cache + Overhead <= 1.6 GB`** agar tidak *crash* karena batas ruang alamat 32-bit (`ENOMEM` saat `mmap`).

---

## 2. Tabel Model AI Lokal: Dari RAM Terkecil hingga Terbesar

### A. Tier Ultra-Mini — RAM 1–2 GB (`armeabi-v7a` & `arm64-v8a` lawas)
> **Tujuan:** Perintah sangat singkat, klasifikasi intent, pencarian teks lokal, dan suara offline. **Jangan** pakai model > 1B di sini.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **SmolLM2-135M-Instruct** | 135M | `Q4_K_M` / `Q8_0` | ~90–145 MB | 1024 | ✅ | ✅ | Paling ringan, sangat cepat, kualitas dasar |
| LLM Umum | **SmolLM2-360M-Instruct** | 360M | `Q4_K_M` | ~230 MB | 1024 | ✅ | ✅ | Cukup untuk ringkasan pendek & perintah sederhana |
| LLM Umum / Bash | **Qwen2.5-0.5B-Instruct** | 0.5B | `Q4_K_M` | ~380–400 MB | 1024–2048 | ✅ | ✅ | **Terbaik di kelas 2 GB**, Bahasa Indonesia & bash lumayan |
| Coding / Terminal | **Qwen2.5-Coder-0.5B-Instruct** | 0.5B | `Q4_K_M` | ~380–400 MB | 1024–2048 | ✅ | ✅ | Khusus generator perintah Linux/shell pendek |
| Embedding / RAG | **all-MiniLM-L6-v2** | 22M | `Q8_0` / `F16` | ~25–45 MB | 512 | ✅ | ✅ | Pencarian file lokal super ringan |
| Suara (STT) | **whisper.cpp `tiny` / `tiny.en`** | 39M | `Q5_1` | ~32–75 MB | — | ✅ | ✅ | Dikte perintah suara offline |
| Suara (TTS) | **Piper TTS (low/medium)** | kecil | ONNX | ~20–65 MB | — | ✅ | ✅ | Suara respon cepat offline |

---

### B. Tier Hemat — RAM 3 GB (`armeabi-v7a` maks & `arm64-v8a` entry-level)
> **Tujuan:** Asisten perintah Linux ringan, ringkas catatan/log pendek, terjemahan dasar.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **Llama-3.2-1B-Instruct** | 1B | `Q4_K_M` | ~780–820 MB | 1024–2048 | ✅* | ✅ | *Hanya `Q4_K_M`/`IQ4_XS` di ARMv7; tutup app berat dulu |
| LLM Umum | **Gemma-3-1B-IT** | 1B | `Q4_K_M` | ~700–800 MB | 2048 | ✅* | ✅ | Kualitas bahasa natural sangat baik di 1B |
| LLM Umum | **TinyLlama-1.1B-Chat** | 1.1B | `Q4_K_M` | ~670 MB | 1024–2048 | ✅* | ✅ | Stabil di CPU lama tanpa `dotprod` |
| LLM Umum | **Qwen2.5-1.5B-Instruct** | 1.5B | `IQ3_M` / `Q3_K_S` | ~750–850 MB | 1024 | ⚠️ | ✅ | ARMv7 disarankan tetap di ≤ 1.1B |
| Coding / Terminal | **Qwen2.5-Coder-1.5B-Instruct** | 1.5B | `Q4_K_M` | ~990 MB | 1024–2048 | ⚠️ | ✅ | Terbaik untuk `bash` / Python ringan di ARM64 |
| Suara (STT) | **whisper.cpp `base`** | 74M | `Q5_1` | ~60–145 MB | — | ✅ | ✅ | Akurasi lebih baik dari `tiny` |

---

### C. Tier Menengah Bawah — RAM 4 GB (mayoritas `arm64-v8a`, batas akhir `armeabi-v7a`)
> **Tujuan:** Copilot Terminal Ubuntu, ringkasan dokumen pendek, tool-calling lokal sederhana.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **Qwen2.5-1.5B-Instruct** | 1.5B | `Q4_K_M` | ~990 MB | 2048–4096 | ⚠️ | ✅ | **Pilihan paling seimbang** di RAM 4 GB |
| LLM Umum | **SmolLM2-1.7B-Instruct** | 1.7B | `Q4_K_M` | ~1.05 GB | 2048 | ❌ | ✅ | Responsif, instruksi rapi |
| LLM Umum | **Gemma-2-2B-IT** | 2B | `Q4_K_M` | ~1.6 GB | 2048 | ❌ | ✅ | Sangat bagus jika Android lega (> 2.2 GB bebas) |
| Reasoning Ringan | **DeepSeek-R1-Distill-Qwen-1.5B** | 1.5B | `Q4_K_M` | ~1.0–1.1 GB | 2048–4096 | ❌ | ✅ | Penalaran logis lumayan di ukuran kecil |
| Vision Ringan | **Moondream2** / **SmolVLM-500M** | 0.5–1.8B | `Q4_K_M` + mmproj | ~0.6–1.3 GB | 1024–2048 | ❌ | ✅ | Baca screenshot & teks dari gambar offline |
| Embedding / RAG | **bge-small-en / multilingual-e5-small** | 33–118M | `Q8_0` | ~45–130 MB | 512 | ✅ | ✅ | Bagus untuk pencarian semantik file lokal |

*(Keterangan: pada HP RAM 4 GB yang masih menjalankan OS Android **32-bit `armeabi-v7a`**, batas virtual address per proses tetap membatasi model di **≤ 1.1B `Q4_K_M`**.)*

---

### D. Tier Populer — RAM 6 GB (`arm64-v8a`)
> **Tujuan:** Pengalaman asisten desktop Windows Mobile yang sudah terasa pintar & cepat.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **Qwen2.5-3B-Instruct** | 3B | `Q4_K_M` | ~1.9–2.1 GB | 4096 | ❌ | ✅ | **Rekomendasi utama RAM 6 GB** (Indonesia + kode + JSON) |
| LLM Umum | **Llama-3.2-3B-Instruct** | 3B | `Q4_K_M` | ~2.0 GB | 4096 | ❌ | ✅ | Bagus untuk ringkasan & tool calling |
| LLM Umum | **Phi-3.5-mini-instruct** | 3.8B | `Q4_K_M` | ~2.2–2.4 GB | 2048–4096 | ❌ | ✅ | Kuat di penalaran & kode; perhatikan suhu HP |
| Coding / Terminal | **Qwen2.5-Coder-3B-Instruct** | 3B | `Q4_K_M` | ~1.9–2.1 GB | 4096 | ❌ | ✅ | Copilot bash/Python/Kotlin yang sangat mumpuni |
| Vision / OCR | **SmolVLM-2.2B** / **Qwen2-VL-2B** | 2B | `Q4_K_M` + mmproj | ~1.6–2.0 GB | 2048 | ❌ | ✅ | Analisis screenshot & error UI lokal |
| Suara (STT) | **whisper.cpp `small`** | 244M | `Q5_1` | ~190–250 MB | — | ❌ | ✅ | Akurasi tinggi Bahasa Indonesia & Inggris |

---

### E. Tier Nyaman — RAM 8 GB (`arm64-v8a` Modern)
> **Tujuan:** Multitasking lancar: Windows Mobile Landscape + Ubuntu PRoot + AI Lokal 3B–4B (atau 7B ringan saat Linux tidak berat).

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum (Harian) | **Gemma-3-4B-IT** | 4B | `Q4_K_M` | ~2.5–2.8 GB | 4096–8192 | ❌ | ✅ | **Sweet spot RAM 8 GB**, kualitas sangat tinggi + opsi vision |
| LLM Umum (Harian) | **Phi-4-mini-instruct** | 3.8B | `Q4_K_M` | ~2.4–2.5 GB | 4096–8192 | ❌ | ✅ | Sangat kuat di logika, matematika & coding |
| LLM Umum (Maksimal) | **Qwen2.5-7B-Instruct** | 7B | `IQ4_XS` / `Q4_K_M` | ~4.1–4.7 GB | 2048–4096 | ❌ | ✅ | Bisa jalan jika OS lega (> 5 GB bebas); tutup app besar |
| Coding / Terminal | **Qwen2.5-Coder-7B-Instruct** | 7B | `IQ4_XS` | ~4.0–4.3 GB | 2048–4096 | ❌ | ✅ | Kuat untuk skrip Linux, debugging & refactoring |
| Vision / Multimodal | **Qwen2.5-VL-3B-Instruct** | 3B | `Q4_K_M` + mmproj | ~2.4–2.9 GB | 2048–4096 | ❌ | ✅ | Baca screenshot terminal, PDF gambar, UI |
| Embedding / RAG | **nomic-embed-text-v1.5** | 137M | `Q8_0` | ~140 MB | 2048 | ❌ | ✅ | Indeks folder proyek & dokumen lokal |

---

### F. Tier Flagship — RAM 12 GB (`arm64-v8a` dengan Vulkan/OpenCL)
> **Tujuan:** Menjalankan model kelas **7B–9B** dengan nyaman berdampingan dengan Ubuntu/Debian & jendela desktop landscape.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **Qwen2.5-7B-Instruct** / **Llama-3.1-8B-Instruct** | 7B–8B | `Q4_K_M` / `Q5_K_M` | ~4.7–5.7 GB | 4096–8192 | ❌ | ✅ | **Standar emas RAM 12 GB** |
| LLM Umum | **Mistral-7B-Instruct-v0.3** | 7B | `Q4_K_M` | ~4.4 GB | 8192 | ❌ | ✅ | Cepat & stabil untuk penulisan panjang |
| LLM Umum | **Gemma-2-9B-IT** | 9B | `Q4_K_M` | ~5.4–5.8 GB | 4096 | ❌ | ✅ | Bahasa natural & penalaran sangat kuat |
| Coding / Agent | **Qwen2.5-Coder-7B-Instruct** | 7B | `Q5_K_M` | ~5.3–5.5 GB | 8192 | ❌ | ✅ | Sangat akurat untuk Bash, Kotlin, C++, Rust |
| Reasoning | **DeepSeek-R1-Distill-Llama-8B** | 8B | `Q4_K_M` | ~4.9 GB | 4096–8192 | ❌ | ✅ | Pemecahan masalah teknis bertahap |
| Vision / Multimodal | **Qwen2.5-VL-7B-Instruct** | 7B | `Q4_K_M` + mmproj | ~5.2–6.0 GB | 4096 | ❌ | ✅ | Bisa analisis tangkapan layar penuh dengan akurat |

---

### G. Tier Monster — RAM 16 GB (`arm64-v8a` Flagship / Gaming Phone / Tablet)
> **Tujuan:** Pengalaman AI lokal setara laptop *workstation* langsung dari saku.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **Gemma-3-12B-IT** | 12B | `Q4_K_M` | ~7.3–7.8 GB | 8192 | ❌ | ✅ | Kualitas flagship + dukungan gambar |
| LLM Umum | **Phi-4** | 14B | `Q4_K_M` | ~8.8–9.1 GB | 4096–8192 | ❌ | ✅ | Penalaran & logika kelas desktop tinggi |
| Coding / Terminal | **Qwen2.5-Coder-14B-Instruct** | 14B | `Q4_K_M` | ~8.8–9.0 GB | 8192 | ❌ | ✅ | Sangat layak jadi *daily coding agent* offline |
| Reasoning | **DeepSeek-R1-Distill-Qwen-14B** | 14B | `Q4_K_M` | ~8.8–9.0 GB | 4096–8192 | ❌ | ✅ | Debugging kompleks tanpa internet |
| Efisiensi Tinggi (MoE) | **Model MoE 16B–30B (active ~2–3B)** | 16–30B | `IQ3_M` / `Q4_K_M` | ~7–10 GB | 8192 | ❌ | ✅ | Jika memori cukup, kecepatan token/s sangat kencang karena hanya ~3B parameter aktif! |

---

### H. Tier Workstation / Tablet — RAM 24 GB+ (`arm64-v8a` Ultra / Handheld PC / Tablet Pro)
> **Tujuan:** Menjalankan model **24B–32B** lokal dengan tetap menyisakan RAM untuk Linux GUI (Wayland/X11) & IDE.

| Kategori | Model | Parameter | Quantisasi | Estimasi File | Context (`-c`) | ARMv7 | ARM64 | Catatan |
|---|---|---:|---|---:|---:|:-:|:-:|---|
| LLM Umum | **Mistral-Small-24B-Instruct** | 24B | `Q4_K_M` | ~14.3 GB | 8192–16384 | ❌ | ✅ | Kinerja penulisan & agen lokal mendekati cloud |
| Coding / Linux | **Qwen2.5-Coder-32B-Instruct** | 32B | `IQ3_XS` / `Q3_K_M` | ~13–15.5 GB | 4096–8192 | ❌ | ✅ | Membutuhkan **pendingin aktif** / charger agar tidak *throttle* |
| LLM Umum | **Gemma-3-27B-IT** | 27B | `IQ4_XS` / `Q4_K_M` | ~15–16.8 GB | 8192 | ❌ | ✅ | Hanya jika `MemAvailable` > 18 GB |

> **Catatan Model Terbaru:** Karena ekosistem LLM open-source berkembang cepat (mis. seri **Qwen 3**, **Gemma 3n**, **Llama 4**, **SmolLM3**, dan varian MoE kecil), gunakan tabel di atas sebagai **patokan jumlah parameter & RAM**, lalu di GitHub selalu arahkan katalog model ke file `.gguf` terverifikasi terbaru yang sesuai dengan kelas parameter masing-masing.

---

## 3. Panduan Quantisasi (`.gguf`) untuk Android

| Quant | Ukuran Relatif | Kualitas | Rekomendasi |
|---|---|---|---|
| **`Q2_K` / `IQ2_XXS`** | Sangat kecil | Turun signifikan | Darurat saja (mis. RAM 2 GB / `armeabi-v7a`) |
| **`IQ3_M` / `Q3_K_S`** | Kecil | Cukup baik | Bagus jika file `Q4_K_M` sedikit melewati budget RAM |
| **`IQ4_XS`** | Ringkas | Hampir setara `Q4_K_M` | Ideal untuk naik kelas parameter (mis. 7B di RAM 8 GB) |
| **`Q4_K_M`** | **Paling seimbang** | **Sangat baik** | **Default utama untuk semua tier Android** |
| **`Q5_K_M`** | Sedang-besar | Mendekati `FP16` | Hanya RAM 12 GB+ untuk akurasi kode maksimal |
| **`Q8_0`** | Besar (~2× `Q4`) | Sangat tajam | Dipakai khusus model kecil (< 1B), Embedding, & Whisper |

---

## 4. Deteksi Otomatis Hardware di Windows Mobile (Rencana Implementasi)

Saat pengguna membuka **AI Model Manager** di Windows Mobile, aplikasi otomatis mendeteksi profil perangkat sebelum menyarankan model:

1. **ABI / Arsitektur CPU** → `Build.SUPPORTED_ABIS.firstOrNull()` (`arm64-v8a` vs `armeabi-v7a`).
2. **RAM Total & Bebas** → baca `/proc/meminfo` (`MemTotal`, `MemAvailable`, `SwapFree`) — sudah didukung lewat `LinuxKernelBridge.kt`!
3. **Fitur Instruksi CPU** → baca baris `Features` di `/proc/cpuinfo`:
   - `asimd` / `neon` → NEON aktif
   - `fphp` / `asimdhp` → FP16 cepat
   - `asimddp` → dot product (`dotprod`) — lompatan besar kecepatan `Q4_K_M`
   - `i8mm` → matriks int8 (`ARMv8.6+`) — sangat cepat untuk LLM kuantisasi
4. **Dukungan GPU** → deteksi fitur **Vulkan 1.1+** (`PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL`) dan SoC Snapdragon Adreno untuk opsi backend OpenCL/Vulkan.
5. **Pengaman Memori & Suhu** → otomatis **unload model** saat:
   - Jendela AI ditutup / idle > 5 menit
   - Baterai < 15% (mode hemat) atau suhu baterai > 42°C (sudah terbaca di `SystemStatus.batteryTempC`!)
   - Android mengirim callback `onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL)`.

---

## 5. Peta Jalan Implementasi AI Lokal (Phase AI-0 – AI-5)

### Phase AI-0 — Katalog & Pengelola Model (Kotlin / UI)
- [ ] Tambahkan jendela **AI Model Manager** di desktop Windows Mobile (ikon 3D Fluent baru di desktop & menu Start).
- [ ] Rekomendasikan model otomatis berdasarkan deteksi ABI (`arm64-v8a` / `armeabi-v7a`) + `MemAvailable`.
- [ ] Unduh *resumable* file `.gguf` dari Hugging Face / mirror resmi + **verifikasi SHA-256**.
- [ ] Opsi impor file `.gguf` lokal lewat Android Storage / File Explorer (tanpa izin penyimpanan berlebih).
- [ ] Jangan pernah membundel file `.gguf` di dalam APK.

### Phase AI-1 — Engine Native `llama.cpp` Dual-ABI (`arm64-v8a` + `armeabi-v7a`)
- [ ] Tambahkan submodul `native-llm/` dengan CMake & Android NDK r27+.
- [ ] Build 2 varian library terpisah (atau gunakan APK splits per ABI agar ukuran APK tetap ramping!):
  - `arm64-v8a`: `-DGGML_NATIVE=OFF -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16` (+ varian Vulkan opsional).
  - `armeabi-v7a`: `-DGGML_NATIVE=OFF -DGGML_OPENMP=OFF` (fokus kompatibilitas & ukuran memori minimal).
- [ ] Sambungkan Kotlin ↔ C++ lewat JNI streaming token (`Flow<String>`) dengan tombol **Stop Generation** instan.
- [ ] Gunakan parameter KV cache terkompresi (`--cache-type-k q8_0 --cache-type-v q8_0` atau `q4_0` di HP kecil) untuk menghemat ratusan MB RAM saat context panjang.

### Phase AI-2 — Akselerasi GPU & Thermal Control
- [ ] Aktifkan backend **Vulkan** (`-DGGML_VULKAN=ON`) sebagai opsi eksperimental untuk HP `arm64-v8a` dengan GPU Adreno/Mali terbaru.
- [ ] Tambahkan toggle **Jumlah Thread CPU** (default: jumlah *performance cores* / `cpuCores / 2`, bukan semua core, agar tidak cepat *thermal throttle*).
- [ ] Tambahkan monitor *token/detik*, *RAM terpakai model*, dan *suhu baterai* langsung di UI.

### Phase AI-3 — Integrasi Mendalam ke Desktop Windows Mobile (Tool Calling Lokal)
- [ ] **Terminal Copilot (`TerminalWindow`)**: ubah kalimat biasa menjadi perintah `bash` / `apt` + jelaskan error output. **Wajib** minta konfirmasi pengguna sebelum mengeksekusi perintah yang berisiko (`rm`, `dd`, `chmod`, `kill`).
- [ ] **System Doctor (`TaskManagerWindow`)**: baca snapshot `/proc` & beri analisis penyebab RAM penuh / beban CPU tinggi secara offline.
- [ ] **Desktop Command Palette (`StartMenuFlyout`)**: aksi lokal terkontrol via JSON terstruktur (mis. *"buka Terminal dan File Explorer kiri-kanan"*, *"mode gelap"*, *"atur kecerahan 40%"*).

### Phase AI-4 — RAG File Lokal, Vision & Suara Offline
- [ ] Indeks teks/kode/catatan lokal menggunakan embedding mini (`all-MiniLM-L6-v2` / `nomic-embed-text`) + SQLite/vector lokal untuk pencarian semantik di `FileExplorerWindow`.
- [ ] Integrasi model Vision (`Moondream2` / `Qwen2.5-VL`) untuk membaca tangkapan layar & error UI secara offline.
- [ ] Integrasi `whisper.cpp` (dikte suara offline) + `Piper TTS` (respon suara offline).

### Phase AI-5 — Bridge Server Bersama dengan Ubuntu / Debian Linux
- [ ] Sediakan opsi **`llama-server` / `Ollama` lokal (`127.0.0.1:11434`, OpenAI-compatible API)** yang hanya mendengarkan `localhost`.
- [ ] Dengan 1 server lokal ini, aplikasi di dalam Ubuntu/AVF (VS Code/Neovim, skrip Python, CLI agent) **dan** UI desktop Windows Mobile dapat berbagi model AI yang sama tanpa memakan RAM dua kali!

---

## 6. Rekomendasi Pengemasan APK di GitHub

- Gunakan **ABI Splits** di Gradle (`splits { abi { enable true; include("arm64-v8a", "armeabi-v7a"); ... } }`) agar pengguna HP lama (`armeabi-v7a`) dan modern (`arm64-v8a`) mendapatkan APK ringan dengan binary native yang tepat.
- Di rilis GitHub, beri label jelas:
  - `windowsmobile-arm64-v8a.apk` — direkomendasikan untuk hampir semua HP modern (mendukung semua model & GPU/Vulkan).
  - `windowsmobile-armeabi-v7a.apk` — khusus HP lawas 32-bit (hanya model ultra-mini 135M–1.1B).
