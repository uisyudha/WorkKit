# Product Requirements Document (PRD)
**Nama Proyek:** WorkKit / WorkBench (Modular Personal Utility Suite)
**Platform:** Web SPA (React + TypeScript + Vite + Express) & Android APK (Capacitor + Native Android)
**Target Pengguna:** Internal / Personal Work Tool & Integrator Kesehatan
**Versi Dokumen:** 1.2.0
**Terakhir Diperbarui:** 2026-12-14

---

## 1. Latar Belakang & Tujuan Produk
Aplikasi ini dibangun sebagai wadah terpusat (*all-in-one workbench*) untuk alat bantu kerja harian di perangkat Android maupun desktop browser: pengunduhan dan pengolahan media lokal serta pengujian API layanan kesehatan Indonesia (**SATUSEHAT FHIR R4** dan **BPJS Kesehatan**). Daripada berpindah-pindah antar aplikasi terpisah, WorkBench menyediakan antarmuka terpadu yang cepat, bebas iklan, dan modular.

### Prinsip Pengembangan:
* **Zero Bloat:** Langsung masuk ke dashboard modul utilitas tanpa layar login atau onboarding berlebih.
* **Local-First Processing:** Pemrosesan media (kompresi dan editing) berjalan lokal di perangkat/browser; pada Android menggunakan akselerasi perangkat keras (`Media3 Transformer`) dan layanan latar belakang (`WorkKitForegroundService`).
* **User-Friendly API Testing:** Pengujian API kesehatan yang kompleks (seperti FHIR R4 dan BPJS terenkripsi) disederhanakan melalui form parameter pintar, pengisian variabel otomatis, dan tampilan respon yang mudah dibaca manusia maupun JSON rapi.
* **Extensible Architecture:** Setiap alat berdiri sebagai modul independen dengan log eksekusi dan pengaturan terpusat.

---

## 2. Arsitektur & Stack Teknologi
* **Frontend:** React 19, TypeScript, Vite 6, Tailwind CSS v4 (desain sistem Google Stitch WorkBench dengan mode Terang & Gelap).
* **Backend Proxy (Web/Dev):** Express (`server.ts`) pada port 3000 untuk media inspect/stream proxy (`/api/videograb/*`) serta CORS-safe API proxy dan dekripsi BPJS (`/api/health/proxy`, `/api/health/decrypt-bpjs`).
* **Mobile Runtime (Android APK):** Capacitor v9 dengan bridge native (`WorkKitNativePlugin` termasuk `httpRequest` via `HttpURLConnection` agar API Explorer bebas kendala CORS WebView dan `cancelTask` untuk pembatalan tugas), `WorkKitForegroundService` (lengkap dengan pengunduh HTTP Range paralel 4-koneksi), **`WorkKitJsBridge`** (`androidx.javascriptengine` V8 isolate / `WebView` Worker fallback untuk menyelesaikan tantangan JS `n`/`sig` YouTube), **FFmpegKit `full-gpl` (`libx265` / `libx264` + AAC + `libmp3lame`)** sebagai mesin utama **Video Compressor**, **Video Editor** (trim tunggal maupun multi-klip `concat`), dan konversi **MP3** di **VideoGrab** dengan fallback `Media3 Transformer`, Android `MediaStore`, dan Chaquopy Python 3.11 + `yt-dlp` + `yt-dlp-ejs` untuk ekstraksi media langsung di perangkat.
* **Penyimpanan Lokal & CI Versioning:** `localStorage` untuk preferensi tema, pengaturan kredensial BPJS/SATUSEHAT per environment, dan variabel sesi Postman (`Org_id`, `Patient_id`, `Encounter_uuid`, dll.). Build Android APK dikelola otomatis oleh GitHub Actions dengan `versionCode` monotonik, sinkronisasi `latest` release tag, dan penandatanganan keystore persisten (`.github/signing/debug.keystore` + Actions cache).

---

## 3. Spesifikasi Fungsional

### Modul 1: VideoGrab (Media Downloader & Audio Extractor) *(Diperbarui di v1.1.9)*
Alat untuk memeriksa dan mengunduh media dari tautan web ke penyimpanan perangkat (`Movies/WorkKit` atau `Music/WorkKit`).
* **Input:** Kolom URL dengan tombol *Paste* (via `@capacitor/clipboard` / browser clipboard) dan *Clear*.
* **Inspect-First & Native JS Solver:** Memeriksa metadata dan daftar resolusi video (`1080p`, `720p`, `480p`, `360p`) atau format audio (`M4A`/`WEBM`) beserta estimasi ukuran menggunakan profil client `tv_samsung`/`visionos`/`tv` serta **`AndroidWebV8JCP`** (`androidx.javascriptengine` V8) agar tantangan `n`/`sig` YouTube terdekripsi tanpa throttling CDN.
* **Parallel Bounded HTTP Range Engine:** Unduhan stream langsung diekstrak ke **`WorkKitForegroundService`** menggunakan **4 worker paralel bersegmen `2 MB` `Range`** (`RandomAccessFile`) serta fallback `yt-dlp` chunked (`2 MB` + `4` fragmen paralel) untuk menghindari pembatasan kecepatan ~30–50 KB/s.
* **Konversi ke MP3 (`.mp3`):** Opsi toggle pada mode *Audio Only* untuk mengonversi unduhan audio secara otomatis ke format **MP3 (`libmp3lame` `128–192 kbps`, ID3v2.3)** via **FFmpegKit** sebelum disimpan ke `Music/WorkKit`.
* **Eksekusi Latar Belakang, Sync Queue & Pembatalan:** Berjalan di `WorkKitForegroundService` dengan sinkronisasi progres global (event + polling `750ms` + resume recovery) antara notifikasi, tab **Queue**, dan kartu beranda, serta tombol **Batalkan** untuk menghentikan semua soket/proses aktif secara langsung.

### Modul 2: Video Compressor *(Diperbarui di v1.2.0)*
Alat untuk memperkecil ukuran file video secara signifikan (mis. 239–300 MB menjadi ~100 MB atau lebih kecil) dengan kontrol resolusi, bitrate, dan kecepatan kompresi yang presisi.
* **Input & Staging Non-Cache:** Pemilih galeri native (`ACTION_GET_CONTENT`) maupun File Manager (`ACTION_OPEN_DOCUMENT`) menyalin file ber-buffer `512 KB` ke direktori kerja aman (`getNoBackupFilesDir()`) dengan pembersihan otomatis file sementara usang serta pemeriksaan ruang kosong pra-eksekusi.
* **Kontrol Resolusi Output:** Memilih antara **Original** (tetap di resolusi asli sambil menekan bitrate) atau menurunkan ke **720p**, **480p**, atau **360p** sesuai rasio aspek (mendukung orientasi landscape maupun portrait tanpa *upscaling*).
* **Target Kompresi, Codec & Encoding Speed (`Auto HW` / `Fast CPU` / `Quality`):** Preset dinamis (`Balanced ~50%`, `Small ~33%` sebagai *default*, `Max ~20%`, dan `Custom MB`), pilihan codec **H.264** (*default* cepat) atau **H.265 (HEVC)**, serta pemilih **Encoding Speed** (`Auto HW` menguji akselerasi hardware dalam 3,5 detik dan langsung memakainya bila bitrate patuh `<= 1.18×`, lalu beralih mulus ke **FFmpegKit** multi-thread yang dioptimasi `libx264 superfast` / `libx265 ultrafast ctu=32` dengan flag toleran frame akhir korup `+genpts+discardcorrupt`).
* **Persistensi & Queue Real-Time:** Progres (%) tersimpan di state aplikasi serta disinkronkan real-time (event + polling) ke notifikasi background, tab **Queue**, dan kartu modul lengkap dengan dukungan **Batalkan**.
* **Output:** Menghasilkan MP4 standar (`+faststart`) yang dapat di-seek penuh lengkap dengan log encoder terukur.

### Modul 3: Video Editor (Unified Trim, Split & Merge) *(Diperbarui di v1.2.0)*
Alat penyuntingan video lengkap dengan timeline horizontal multi-klip serta kontrol resolusi, bitrate, dan ukuran output presisi.
* **Preview & Timeline Terpadu:** Player `16:9` dengan *Transport & Seek Bar* global lintas klip, **Undo / Redo** riwayat suntingan, filmstrip horizontal berkesinambungan (`+ Add` lewat pemilih galeri/file native tanpa transfer Base64 WebView), serta panel **Selected Clip** untuk aksi **Split**, **Reorder** kiri/kanan, **Duplicate**, **Remove**, trim presisi (*handle* visual + `-0.5s`/`+0.5s`), dan **Precision Frame Scrubber** (zoom strip 12 frame `1×` / `10s` / `3s` yang bisa digeser, jarum playhead langsung, slider sub-detik, stepper `-1f` / `+1f` & `-0.1s` / `+0.1s`, serta `Set In` / `Set Out` pada posisi frame).
* **Kontrol Resolusi Output (`Original` Tertinggi & `Custom`):** Pilihan **`Original`** secara otomatis membaca **resolusi tertinggi di antara seluruh klip** yang masuk di timeline, di samping preset **`1080p`**, **`720p`**, **`480p`**, **`360p`**, dan mode **`Custom` (`Width × Height` px)** lengkap dengan tukar orientasi.
* **Kontrol Bitrate, Target Ukuran & Kecepatan Export (`Auto HW` / `Fast CPU` / `Quality` / `Instant`):** Mode **`Auto`**, **`Target MB`** (penghitungan bitrate otomatis berbasis durasi output total), dan **`Bitrate`** (`kbps`/slider) dengan pilihan codec **`H.264`** / **`H.265 (HEVC)`** serta pemilih **Kecepatan Export** (`Instant` memakai *stream-copy* tanpa re-encode pada `Original` + `Auto` untuk trim/merge hitungan detik, `Auto HW` menguji akselerasi hardware untuk trim maupun merge multi-klip homogen, lalu `Fast CPU` / `Quality` FFmpeg).
* **Eksekusi Latar Belakang & Optimasi Filter:** Berjalan persisten di `WorkKitForegroundService` dengan probing satu-pass (`probeClipSpec`), melewati filter `scale`/`pad`/`fps` berlebih pada klip yang sudah sesuai, serta fallback otomatis FFmpeg ↔ `Media3 Transformer`, sinkronisasi progres ke Home & tab **Queue**, serta tombol **Batalkan**.

### Modul 4: SATUSEHAT & BPJS API Explorer *(Diperbarui di v1.1.0)*
Modul terpadu untuk pengujian dan eksplorasi API **SATUSEHAT FHIR R4** (berbasis Postman Collection resmi Kemenkes) dan **BPJS Kesehatan**.

#### A. SATUSEHAT FHIR R4 Postman Explorer
* **Katalog Lengkap Postman Collection:** Mencakup **193 endpoint** dalam **35 kategori/resource** (`Patient`, `Practitioner`, `Organization`, `Location`, `Encounter`, `Condition`, `Observation - TTV`, `Composition`, `Procedure`, `Medication`, `MedicationRequest`, `MedicationDispense`, `DiagnosticReport`, `AllergyIntolerance`, `ClinicalImpression`, `Immunization`, `ServiceRequest`, `Specimen`, `RelatedPerson`, `CarePlan`, `EpisodeOfCare`, `ImagingStudy`, `QuestionnaireResponse`, `Coverage`, `CoverageEligibilityRequest/Response`, `Account`, `ChargeItem`, `Invoice`, `Claim`, `ClaimResponse`, `PaymentReconciliation`, `PaymentNotice`, `O-Auth2`, `Error Response`).
* **Navigasi & Pencarian:** Chip resource horizontal, dropdown operasi terkelompok (`subGroup`), pencarian kata kunci instan di seluruh 193 endpoint, serta toggle environment **Prod** (*default*) dan **Staging**.
* **Kemudahan Input Parameter:**
  * Pemisahan otomatis prefix sistem identifier (mis. `https://fhir.kemkes.go.id/id/nik|`, `nik-ibu|`, `passport|`, `ihs-number|`) agar pengguna cukup mengetik nomor NIK/ID.
  * Kontrol khusus sesuai tipe parameter: toggle tombol `Female` / `Male` untuk `gender`, input teks + date picker kalender untuk `birthdate`/`date`/`collected`, dan checkbox aktif/nonaktif pada tiap query parameter serta tombol `+ Tambah Parameter`.
  * **Variabel Sesi Otomatis:** Mengelola placeholder seperti `{{Org_id}}`, `{{Patient_id}}`, `{{Encounter_uuid}}`, `{{Practitioner_id}}`, `{{Location_id}}`, `{{Account_id}}` secara persisten dan otomatis menyinkronkan `Org_id` dari Settings.
  * **Body Editor Ganda (`POST`/`PUT`/`PATCH`):** Mode **Form Cepat** (mengekstrak field penting seperti `status`, `subject.reference`, `name`, `birthDate`, `gender`, `code`, `period`, dll.) dan mode **JSON Body** dengan tombol `Isi Variabel`, `Rapikan JSON`, dan `Reset`.
* **OAuth2 Otomatis & Diagnostik:** Manajemen kredensial `Production` (*default*) & `Staging` terpisah dengan sinkronisasi tab Settings, tombol `Ambil/Refresh Token` yang menampilkan hasil langsung di Response Viewer, auto-refresh token sebelum request dikirim, serta diagnostik `401`/error yang jelas.
* **Dual-Mode Response Viewer & Contoh Postman:**
  * **Friendly View:** Mengubah respon FHIR `Bundle`, resource tunggal, `OperationOutcome`, dan token OAuth2 menjadi kartu informasi ringkas yang mudah dibaca, dilengkapi tombol **Pakai ID** untuk langsung menyimpan IHS Number/UUID ke variabel sesi.
  * **Pretty JSON:** Penampil JSON terformat dengan pewarnaan sintaks (*syntax highlighting*) Light/Dark mode, nomor baris, filter pencarian baris JSON, toggle *Word Wrap*, tombol *Copy JSON*, dan ekspor file `.json`.
  * **Contoh Koleksi Postman:** Memuat contoh respon resmi dari Postman Collection secara *lazy* (`public/data/satusehatExamples.json`) agar struktur request dan response dapat dipelajari bahkan sebelum terhubung ke server live.

#### B. BPJS Kesehatan & Custom Endpoint
* **Auto-Signature & Decryption:** Otomatis menghasilkan `X-timestamp` (UTC), `X-signature` (HMAC-SHA256), serta mendekripsi payload respon terenkripsi (AES-256-CBC + LZ-String) baik lewat backend proxy maupun Web Crypto di browser.
* **Custom Endpoint:** Pengujian endpoint HTTP bebas (`GET`/`POST`) dengan penampil **Pretty JSON**.

---

## 4. Non-Functional Requirements
* **Responsif Multi-Layar:** Tata letak mobile-first (`<= 480px`) yang selaras dengan layar Android APK, sekaligus meluas menjadi workspace 2 kolom pada layar desktop (`md:` / `lg:`) untuk modul SATUSEHAT API Explorer.
* **Dual-Theme & Kontras Tinggi:** Mendukung mode Terang (*default*) dan Gelap dengan kepatuhan kontras WCAG AA, angka tabular (`tabular-nums`), dan target sentuh minimal `36px–48px`.
* **Penyimpanan & Privasi Lokal:** Kredensial API disimpan secara lokal di perangkat pengguna (`localStorage`) dan diteruskan hanya ke proxy/endpoint tujuan saat pengguna menjalankan permintaan.