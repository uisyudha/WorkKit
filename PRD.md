# Product Requirements Document (PRD)
**Nama Proyek:** WorkKit (Modular Personal Utility Suite)
**Platform:** Android (Native Kotlin / Jetpack Compose)
**Target Pengguna:** Internal / Personal Work Tool (Single User)
**Versi Dokumen:** 1.0.0

---

## 1. Latar Belakang & Tujuan Produk
Aplikasi ini dibangun sebagai wadah terpusat (*all-in-one container*) untuk berbagai alat bantu kerja harian di perangkat Android. Daripada menginstal banyak aplikasi terpisah yang penuh iklan atau memiliki alur kerja lambat, aplikasi ini menyediakan antarmuka langsung ke fungsi inti dengan arsitektur modular agar mudah ditambahkan fitur baru di masa mendatang.

### Prinsip Pengembangan:
* **Zero Bloat:** Tidak ada layar pembuka (*splash screen*) yang lama, tidak ada sistem login yang tidak perlu, dan langsung masuk ke daftar alat.
* **Local-First Processing:** Pemrosesan media (kompresi dan editing) berjalan secara lokal di perangkat menggunakan akselerasi perangkat keras (*hardware acceleration*).
* **Extensible Architecture:** Setiap alat berdiri sebagai modul independen sehingga penambahan integrasi API (seperti BPJS/SatuSehat) tidak merusak modul media yang sudah ada.

---

## 2. Arsitektur & Stack Teknologi
Mengingat pengembangan dilakukan dengan bantuan Google AI Studio untuk menghasilkan kode Android yang bersih dan modern:
* **Bahasa & UI:** Kotlin dengan Jetpack Compose (Material 3).
* **Arsitektur:** MVVM (Model-View-ViewModel) dengan *Single-Activity Architecture* dan *Navigation Compose*.
* **Media Engine:** `Media3 Transformer` (Native Android) atau `FFmpegKit` untuk manipulasi video/audio tanpa bergantung pada server eksternal.
* **Networking (Fase Berikutnya):** `Retrofit` + `OkHttp` + `Kotlinx Serialization` (mendukung interceptor untuk *custom headers* dan enkripsi khas API kesehatan).
* **Background Task:** `WorkManager` dengan *Foreground Service* (notifikasi progres) agar proses download dan render video tidak terhenti saat layar mati.

---

## 3. Spesifikasi Fungsional (MVP - Fase 1)

### Modul 1: VideoGrab (Media Downloader & Audio Extractor)
Alat untuk mengunduh media dari tautan web langsung ke penyimpanan lokal (`/Downloads/WorkKit/`).
* **Input:** Kolom teks URL dengan tombol *Paste* cepat dari clipboard dan tombol *Clear*.
* **Deteksi Otomatis:** Mengenali jenis tautan (YouTube, sosial media umum, atau *direct link* `.mp4`).
* **Opsi Format:**
  * Jika URL terdeteksi sebagai YouTube: Tampilkan opsi pilihan **Video (MP4 - Resolusi Terbaik)** atau **Audio Only (MP3 - 192kbps/320kbps)**.
  * Jika URL non-YouTube: Unduh video asli.
* **Manajemen Antrean:** Menampilkan daftar unduhan aktif beserta persentase progres, ukuran file, dan status (Berhasil/Gagal).

### Modul 2: Video Compressor (Visually Lossless)
Alat untuk memperkecil ukuran file video tanpa menurunkan ketajaman visual secara signifikan.
* **Input:** Pemilih file sistem Android (*Photo Picker* atau *Document Tree* untuk akses file manager).
* **Preset Kompresi:**
  * *Balanced (Rekomendasi):* Menggunakan codec H.265 (HEVC) dengan CRF (Constant Rate Factor) 23–24. Mengurangi ukuran hingga 50-70% dengan kualitas visual nyaris identik.
  * *High Fidelity:* Codec H.264/H.265 dengan CRF 18–20 untuk detail maksimal.
  * *Custom Bitrate:* Input manual target resolusi (misal: pertahankan resolusi asli) dan target bitrate.
* **Pratinjau Komparasi:** Menampilkan perbandingan ukuran file sebelum dan estimasi sesudah kompresi sebelum proses dimulai.

### Modul 3: Video Editor (Trim & Merge)
Alat penyuntingan cepat untuk memotong bagian yang tidak perlu atau menggabungkan beberapa klip.
* **Mode 1: Trim (Potong):**
  * Pemutar video mini dengan *range slider* (titik awal dan titik akhir).
  * Opsi *Fast Trim* (tanpa re-encoding jika memungkinkan) untuk pemrosesan instan.
* **Mode 2: Merge (Gabung):**
  * Memilih 2 atau lebih video dari penyimpanan.
  * Fitur *drag-and-drop* untuk mengatur urutan klip.
  * Penyesuaian otomatis aspek rasio/resolusi agar penggabungan tidak gagal jika spesifikasi klip berbeda.

---

## 4. Roadmap Pengembangan (Fase 2)

### Modul 4: Health API Client (BPJS & SatuSehat Explorer)
Modul khusus untuk pengujian dan pengambilan data dari layanan web kesehatan.
* **Manajemen Kredensial (Environment):** Penyimpanan terenkripsi (`EncryptedSharedPreferences`) untuk menyimpan `ConsID`, `SecretKey`, `UserKey` (BPJS), serta `ClientID` dan `ClientSecret` (SatuSehat OAuth2).
* **Katalog Endpoint:** Daftar *request* yang dikelompokkan berdasarkan layanan (misal: VClaim, Antrean, Patient, Encounter).
* **Auto-Signature & Decryption:**
  * Otomatis menghasilkan *timestamp* (UTC) dan *HMAC-SHA256 signature* untuk header BPJS.
  * Otomatis melakukan dekripsi *response* (LZ-String / AES-256-CBC) sehingga output langsung terbaca dalam format JSON yang rapi.
* **JSON Viewer & Export:** Menampilkan hasil respon dengan *syntax highlighting*, fitur pencarian *key/value*, dan tombol *Copy* atau *Save as .json*.

---

## 5. Non-Functional Requirements
* **Perizinan (Permissions):** Menggunakan *Scoped Storage* (Android 10+) sehingga tidak memerlukan izin akses seluruh penyimpanan yang rumit, cukup izin baca media dan notifikasi.
* **Penyimpanan Output:** Semua hasil proses disimpan dalam folder terstruktur (`Movies/WorkKit` untuk video, `Music/WorkKit` untuk MP3) dan otomatis terdaftar di *MediaStore* agar langsung muncul di galeri.
* **Penanganan Error:** Pesan error teknis yang jelas (misal: menampilkan kode HTTP atau log singkat kegagalan FFmpeg) untuk memudahkan *debugging* mandiri.