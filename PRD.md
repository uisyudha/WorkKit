# Product Requirements Document (PRD)
**Nama Proyek:** WorkKit / WorkBench (Modular Personal Utility Suite)
**Platform:** Web SPA (React + TypeScript + Vite + Express) & Android APK (Capacitor + Native Android)
**Target Pengguna:** Internal / Personal Work Tool & Integrator Kesehatan
**Versi Dokumen:** 1.2.2
**Terakhir Diperbarui:** 2026-12-18

---

## 1. Latar Belakang & Tujuan Produk
Aplikasi ini dibangun sebagai wadah terpusat (*all-in-one workbench*) untuk alat bantu kerja harian di perangkat Android maupun desktop browser: pengunduhan dan pengolahan media lokal, peramban pintar anti-iklan (*Smart Browser*), manajer unduhan & torrent (*Download Manager*), serta pengujian API layanan kesehatan Indonesia (**SATUSEHAT FHIR R4** dan **BPJS Kesehatan VClaim**). Daripada berpindah-pindah antar aplikasi terpisah, WorkBench menyediakan antarmuka terpadu yang cepat, bebas iklan, dan modular.

### Prinsip Pengembangan:
* **Zero Bloat:** Langsung masuk ke dashboard modul utilitas (terkelompok menjadi **Media & Utilitas** dan **API & Transfer**) tanpa layar login atau onboarding berlebih.
* **Local-First Processing:** Pemrosesan media (kompresi dan editing) berjalan lokal di perangkat/browser; pada Android menggunakan akselerasi perangkat keras (`Media3 Transformer`) dan layanan latar belakang (`WorkKitForegroundService`).
* **User-Friendly API Testing:** Pengujian API kesehatan yang kompleks (seperti FHIR R4 dan BPJS VClaim terenkripsi) disederhanakan melalui form parameter pintar, pengisian variabel otomatis, workspace mobile 4 tab (`Params | Headers | Body | Response`), dan tampilan respon yang mudah dibaca manusia maupun JSON rapi.
* **Extensible Architecture:** Setiap alat berdiri sebagai modul independen dengan log eksekusi, kontrol tema konsisten, dan pengaturan terpusat.

---

## 2. Arsitektur & Stack Teknologi
* **Frontend:** React 19, TypeScript, Vite 6, Tailwind CSS v4 (sistem desain Google Stitch *WorkKit Tactical Utility* dengan mode Terang default + toggle Mode Gelap dan App Bar ramping `48px` seragam di seluruh halaman, `@ghostery/adblocker` untuk kompilasi rule EasyList/EasyPrivacy/AdGuard/Peter Lowe, serta `heic-to` & `jsPDF` untuk konversi gambar/HEIC offline).
* **Backend Proxy (Web/Dev):** Express (`server.ts`) pada port 3000 untuk media inspect/stream proxy (`/api/videograb/*`), chunk/probe unduhan (`/api/downloads/*`), web browser & SSRF-safe filter list updater proxy (`/api/browser/*`), serta CORS-safe API proxy dan dekripsi BPJS (`/api/health/proxy`, `/api/health/decrypt-bpjs`).
* **Mobile Runtime (Android APK):** Capacitor v9 (`@capacitor/filesystem`, `@capacitor/share`, `@capacitor/clipboard`, dan bridge native `WorkKitNativePlugin` termasuk `httpRequest` via `HttpURLConnection`/Python `http_bridge.py` agar API Explorer bebas kendala CORS WebView dan mendukung `DELETE` ber-body, `WorkKitSmartBrowser` WebView tersemat per tab dengan `syncNativeViewport`, `syncAdBlockRules` / `clearAdBlockRuntimeState`, serta `cancelTask`), `WorkKitForegroundService` (pengunduh HTTP Range paralel 4-koneksi, HLS 4-thread, `MediaSession` & notifikasi Dynamic Island), **`WorkKitJsBridge`** (`androidx.javascriptengine` V8 isolate / `WebView` Worker fallback), **FFmpegKit `full-gpl`** (`libx265` / `libx264` + AAC + `libmp3lame`) dengan fallback `Media3 Transformer`, Android `MediaStore`, dan Chaquopy Python 3.11 + `yt-dlp` + `yt-dlp-ejs`.
* **Penyimpanan Lokal & CI Versioning:** `localStorage` & `IndexedDB` (chunk Download Manager + cache daftar filter AdBlock `workkit_adblock_db_v1`) untuk preferensi tema, tab browser, pengaturan AdBlock & allowlist situs, kredensial BPJS/SATUSEHAT per environment, serta variabel sesi Postman (`Org_id`, `Patient_id`, `Encounter_uuid`, dll.). Build Android APK dikelola otomatis oleh GitHub Actions dengan `versionCode` monotonik, sinkronisasi `latest` release tag, dan penandatanganan keystore persisten (Actions cache / secret `ANDROID_KEYSTORE_BASE64`).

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

### Modul 4: SATUSEHAT & BPJS API Explorer *(Diperbarui di v1.2.0)*
Modul terpadu untuk pengujian dan eksplorasi API **SATUSEHAT FHIR R4** (berbasis Postman Collection resmi Kemenkes) dan **BPJS Kesehatan VClaim (FKRTL)**.

#### A. SATUSEHAT FHIR R4 Postman Explorer
* **Katalog Lengkap Postman Collection:** Mencakup **193 endpoint** dalam **35 kategori/resource** (`Patient`, `Practitioner`, `Organization`, `Location`, `Encounter`, `Condition`, `Observation - TTV`, `Composition`, `Procedure`, `Medication`, `MedicationRequest`, `MedicationDispense`, `DiagnosticReport`, `AllergyIntolerance`, `ClinicalImpression`, `Immunization`, `ServiceRequest`, `Specimen`, `RelatedPerson`, `CarePlan`, `EpisodeOfCare`, `ImagingStudy`, `QuestionnaireResponse`, `Coverage`, `CoverageEligibilityRequest/Response`, `Account`, `ChargeItem`, `Invoice`, `Claim`, `ClaimResponse`, `PaymentReconciliation`, `PaymentNotice`, `O-Auth2`, `Error Response`) lengkap dengan bottom sheet pencari (`FhirResourceSheet`).
* **Navigasi Responsif 4 Tab & Pencarian:** Pencarian kata kunci instan di seluruh 193 endpoint, dropdown operasi terkelompok (`subGroup`), toggle environment **Prod** (*default*) dan **Staging**, serta workspace ponsel 4 tab (`Params | Headers | Body | Response`) dengan tombol Send lengket (`48px`) yang meluas menjadi tata letak 2 kolom di desktop (`lg:`).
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

#### B. BPJS Kesehatan VClaim (FKRTL) & Custom Endpoint
* **Katalog 8 Modul / 87 Endpoint VClaim:** Mencakup modul `Peserta`, `SEP`, `Rujukan`, `Rencana Kontrol / SPRI`, `Monitoring`, `LPK`, `PRB`, dan `Referensi` lengkap dengan bottom sheet pencari modul & pencarian lintas modul (`Semua (87)`), workspace ponsel 4 tab (`Params | Headers | Body | Response`), serta CTA lengket di bagian bawah.
* **Auto-Signature & Decryption:** Otomatis menghasilkan `X-timestamp` (UTC), `X-signature` (HMAC-SHA256) dengan pratinjau live, `Content-Type` sesuai method (`application/json; charset=utf-8` untuk `GET`, `Application/x-www-form-urlencoded` untuk `POST`/`PUT`/`DELETE`), serta mendekripsi payload respon terenkripsi (`AES-256-CBC` + `LZString`) ke 3 tab viewer (**Friendly View**, **Decrypted JSON**, **Raw Response**).
* **Custom Endpoint:** Pengujian endpoint HTTP bebas (`GET`/`POST`) dengan penampil **Pretty JSON**.

### Modul 5: Smart Browser (AdShield Multi-Layer & Media Sniffer) *(Diperbarui di v1.2.3)*
Peramban web terintegrasi bergaya Google Chrome untuk penelusuran bebas iklan, pemutaran audio/video YouTube di latar belakang, pemutar video layar penuh, manajemen riwayat/cookie, Mode Privasi, dan deteksi tautan media.
* **Embedded WebView Per Tab, Top Toolbar Full-Screen & Navigasi Back/Swipe-Back:** Menggunakan instansi native Android Chromium terisolasi per tab (`BackgroundAudioWebView` + `TabSession`) dengan `onShowCustomView`/`onHideCustomView` untuk layar penuh imersif, `onProgressChanged` untuk **bilah progres linear gaya Chrome `0%–100%`**, serta *swipe-back* yang memprioritaskan keluar layar penuh -> tutup overlay -> WebView `goBack()` -> kembali ke tab induk (`openerTabId`) sebelum kembali ke beranda WorkBench. Antarmuka memakai arsitektur **Top Browser Toolbar (`[Back] [Address Bar] [Tabs] [Menu]`) + Konten Web Layar Penuh (`h-dvh`, `pb-safe`)** tanpa bilah navigasi bawah permanen (agar navigasi bawah situs seperti YouTube Mobile tampil utuh tanpa bertumpuk), lengkap dengan indikator HTTPS/HTTP, tombol **Stop/Refresh** (`embeddedBrowserStop`), menu overflow dengan *Forward*, *Video Sniffer*, *Pintasan*, *Riwayat*, *Beranda WorkBench*, Tab Grid Switcher, dan **Menu Konteks Tekan-Tahan Tautan**.
* **Riwayat, Cookie & Mode Privasi (Pemisahan Navigation vs Browsing History):** **Navigation History** (*Back/Forward*) tetap aktif di Mode Normal maupun Mode Privasi secara sementara di memori tab/WebView, sementara **Browsing History** permanen dan penulisan `CookieManager`/cache dimatikan total saat Mode Privasi aktif, dengan pembersihan otomatis sesi & status AdBlock runtime saat ditutup.
* **Smart Ad Filtering Engine Multi-Layer (`@ghostery/adblocker`, Layer A–F & Smart Scoring):**
  * **Layer A (Network):** Memblokir iklan banner, skrip iklan, iframe pihak ketiga, pixel & pelacak memakai **EasyList**, **EasyPrivacy**, **AdGuard Base Filter**, **AdGuard Tracking Protection**, dan **Peter Lowe's List** (`@@` allowlist, `$domain=`, `$important`, stripping parameter pelacak ketat, serta pembaruan HTTPS tervalidasi maks 32 MB ke `IndexedDB` yang disinkronkan ke `shouldInterceptRequest`).
  * **Layer B & C (Cosmetic & Dynamic DOM):** Aturan CSS generik/spesifik domain (menghormati `#@#`), pemindaian *open Shadow DOM*, `MutationObserver` ter-*debounce* (`120ms`) + `WeakSet` anti-loop (`pagehide` cleanup), deteksi AdSpyglass & *click-trap* transparan, serta guard `Notification.requestPermission`.
  * **Layer D & E (Popup & `RedirectGuard`):** Penangkapan `onCreateWindow`/`window.open` + `RedirectGuard` (`off | balanced | strict`) dengan pengecualian aman **Login/OAuth**, **Payment Gateway**, dan **Cloudflare Turnstile**.
  * **Layer F (Smart Scoring & Kontrol Transparan):** Pembobotan multi-sinyal mencegah modal sah situs (`[role="dialog"]` atau elemen hanya `fixed`+`z-index`) tersembunyi, menyediakan Shield Bottom Sheet dengan tombol pengecualian cepat per situs, tab **Filter & AdBlock** (toggle lapisan, pengelola 5 filter list, allowlist situs, log diagnostik AdBlock bersensor token/URL Mode Privasi, dan dialog konfirmasi reset), serta dokumentasi transparan batasan WebView (WebSocket, Service Worker background fetch, HTTP 3xx server redirect sebelum navigasi, dan stream respons mentah).
* **Background Audio (Default Mobile), OS Dynamic Island & Video Sniffer:** Menjaga YouTube tetap berjalan dalam mode **Mobile** secara bawaan serta mendukung pemutaran latar belakang saat aplikasi di-minimize melalui `BackgroundAudioWebView` (proteksi *visibility/focus*), `MediaSession` + `WorkKitForegroundService` (tanpa konflik perebutan `AudioFocus` terhadap WebView), `YouTubeMiniPlayer`, dan deteksi `.mp4`/`.m3u8`/`.webm`/YouTube tanpa memblokir segmen video sah untuk dikirim ke **Download Manager**.

### Modul 6: Download Manager & Torrent *(Baru di v1.2.0)*
Manajer unduhan terpusat yang menyatukan unduhan langsung HTTP, tautan dari **VideoGrab** & **Smart Browser**, serta file/magnet **Torrent**.
* **Multi-Thread HTTP Range & IndexedDB:** Mengunduh dalam 3 worker paralel bersegmen `512 KB` dengan dukungan **Pause**, **Continue**, **Cancel**, **Retry**, serta telemetri kecepatan & ETA langsung.
* **Dukungan Torrent & Filter Terpusat:** Parsing Magnet URI dan file `.torrent` (Bencode + SHA-1 InfoHash + inspeksi tracker HTTP) serta 4 tab filter (`Semua`, `Berjalan`, `Selesai`, `Torrent`) dan pengaturan batas unduhan paralel / mode *Wi-Fi Only*.

### Modul 7: Image Converter (Offline Media & HEIC/HEIFZ Converter) *(Baru di v1.2.1)*
Alat konversi dan kompresi gambar batch 100% client-side / offline untuk mempercepat olah foto di browser web maupun APK Android tanpa unggahan ke server.
* **Multi-File Picker & Dekoder HEIC/HEIF/HEIFZ:** Mendukung pemilihan banyak gambar sekaligus dari Galeri, Berkas, maupun *Drag-and-Drop* (`JPG`, `PNG`, `WEBP`, `AVIF`, `GIF`, `BMP`, `SVG`, serta **`HEIC`, `HEIF`, `HEIFZ`** melalui `heic-to` libheif & pembuka arsip `DecompressionStream`), lengkap dengan pratinjau dimensi piksel (`W×H`), tipe format asli, dan ukuran berkas.
* **Format Output, Kualitas & Resize:** Memilih keluaran **`JPG`**, **`PNG`**, **`WEBP`**, atau **`PDF`** (termasuk opsi penggabungan batch ke satu dokumen PDF via `jsPDF`), slider kualitas **`10%–100%`** untuk keluaran lossy/PDF, serta kontrol **Resize** dengan kunci rasio aspek dan batas lebar maksimal.
* **Save to Device, Share & Kebersihan Memori:** Menampilkan progress bar real-time dan perbandingan ukuran *Sebelum -> Sesudah* (`% Hemat`), menyimpan langsung ke folder **`Documents`**, **`Pictures`**, atau **`Download`** di Android via `@capacitor/filesystem` (atau unduhan `<a download>` di browser web), membagikan hasil via `@capacitor/share`, dan membersihkan `URL.createObjectURL` otomatis saat reset/unmount.

---

## 4. Non-Functional Requirements
* **Responsif Multi-Layar:** Tata letak mobile-first (`360px–480px`) yang nyaman di layar ponsel dengan bilah aksi lengket dan strip chip `no-scrollbar`, sekaligus meluas hingga `1180px` menjadi workspace 2 kolom pada layar desktop (`lg:`) untuk modul API Explorer & Video Editor.
* **Dual-Theme, Slim App Bar & Ergonomi Sentuh:** Mendukung mode Terang (*default*) dan Gelap konsisten di seluruh layar, App Bar ramping `48px` seragam dari beranda hingga seluruh modul tools, kepatuhan kontras WCAG AA, angka tabular (`tabular-nums`), dan sudut kartu `12px` (`rounded-md`).
* **Penyimpanan & Privasi Lokal:** Kredensial API, preferensi UI, dan progres antrean disimpan secara lokal di perangkat pengguna (`localStorage` / `IndexedDB`) dan hanya diteruskan ke proxy/endpoint tujuan saat pengguna menjalankan permintaan.