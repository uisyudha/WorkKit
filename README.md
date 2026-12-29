# WorkKit / WorkBench

WorkKit (ditampilkan sebagai **WorkBench** di antarmuka aplikasi) adalah aplikasi utilitas modular berbasis **React + TypeScript + Vite + Express + Capacitor Android** yang menggabungkan pengolah media lokal dan klien API layanan kesehatan Indonesia.

## Modul Utama

1. **VideoGrab** — Inspeksi tautan media, pemilihan resolusi/format (`MP4` / `MP3`), antrean unduhan paralel, dan dukungan ekstraksi on-device (`yt-dlp` via Chaquopy pada Android APK).
2. **Video Compressor** — Kompresi video lokal dengan pilihan resolusi (`Original`, `720p`, `480p`, `360p`), preset target ukuran berbasis durasi (`Balanced ~50%`, `Small ~33%`, `Max ~20%`, `Custom MB`), pilihan codec `H.265 (HEVC)` / `H.264`, serta estimasi ukuran output.
3. **Video Editor** — Timeline horizontal multi-klip terpadu untuk melakukan trim per klip (dengan *Precision Frame Scrubber*), duplikasi segmen, pengurutan ulang, kontrol resolusi (`Original` tertinggi / preset / `Custom`), target ukuran/bitrate, dan export MP4.
4. **Smart Browser** — Peramban pintar tersemat (`WorkKitSmartBrowser` WebView di Android) bergaya Google Chrome dengan **Multi-Layer AdShield** (`@ghostery/adblocker`, pembaruan filter atomik `.tmp` via Web Worker + *mutex lock* + pemulihan cache rusak otomatis, snapshot *immutable* di native Java, EasyList/EasyPrivacy/AdGuard/Peter Lowe, `RedirectGuard`, *Smart Scoring*, per-site allowlist, & *Cosmetic/MutationObserver Shield*), **DNS over HTTPS (DoH)** bawaan (default **Cloudflare**, IP bootstrap + tunnel proxy loopback lokal via `ProxyController` tanpa VPN / Private DNS, preset Google/AdGuard/URL Kustom, & uji koneksi live), **Mode Privasi** (otomatis memakai **DuckDuckGo** & menjaga Back/Forward tab tetap aktif), **Menu Tautan Tekan-Tahan**, pemutaran audio latar belakang & PiP, dan **Video Sniffer** yang terhubung ke Download Manager.
5. **Download Manager** — Manajer unduhan multi-thread HTTP Range (`IndexedDB` pause/resume), dukungan Magnet URI & file `.torrent`, serta antrean terpadu dengan VideoGrab dan Smart Browser.
6. **Image Converter** — Konversi & kompresi gambar batch 100% offline (`JPG`, `PNG`, `WEBP`, `PDF` multi-halaman via `jsPDF`) termasuk dukungan **HEIC/HEIF/HEIFZ** (`heic-to`), kontrol kualitas `10%–100%`, resize rasio aspek, dan penyimpanan native Android.
7. **SATUSEHAT & BPJS API Explorer** — Eksplorasi penuh **193 endpoint SATUSEHAT FHIR R4** (35 resource/grup) dari Postman Collection resmi, **87 endpoint BPJS Kesehatan VClaim (FKRTL)** dalam 8 modul dengan auto-signature `HMAC-SHA256` & dekripsi `AES-256-CBC + LZString`, serta **Custom Endpoint**.

## Antarmuka & Fitur Unggulan

- **Hybrid Browser-Centric + Tools Hub Workspace (v1.3.0)**: Mode Terang (*default*) dengan toggle Mode Gelap konsisten, **4 tab navigasi bawah (`Browser | Tools | Queue | Logs`)**, beranda **Smart Browser (`BrowserHomeView`)** lengkap dengan omnibox AdBlock, pengelola pintasan `Akses Cepat`, grid `Alat Cepat`, `Ringkasan Workspace`, serta preservasi sesi `SmartBrowserView` / WebView saat berpindah tab.
- **Katalog Postman SATUSEHAT & VClaim Lengkap**: Data diekstrak ke `src/data/satusehatCatalog.json` (~306 KB), `src/data/bpjsVclaimCatalog.ts` (8 modul / 87 endpoint), dan contoh respon resmi ke `public/data/satusehatExamples.json` (dimuat secara *lazy*).
- **Input Parameter & Workspace 4 Tab Mobile**: Pemisahan otomatis prefix sistem `identifier` (`NIK`, `NIK Ibu`, `Passport`, `IHS`), toggle `Female | Male` untuk `gender`, date picker untuk tanggal, variabel sesi persisten (`{{Org_id}}`, `{{Patient_id}}`, `{{Encounter_uuid}}`, dll.), **Form Cepat** untuk payload `POST`/`PUT`/`PATCH`, serta workspace 4 tab ponsel (`Params | Headers | Body | Response`).
- **Dual/Tri-Mode Response Viewer**:
  - **Friendly View**: Ringkasan visual FHIR R4 (`Bundle`, Resource tunggal, `OperationOutcome`, `OAuth2 Token`) lengkap dengan tombol **Pakai ID**, serta kartu ringkasan peserta/SEP/rujukan/list untuk BPJS VClaim.
  - **Decrypted / Pretty JSON / Raw Response**: Penampil JSON terformat dengan *syntax highlighting*, nomor baris, pencarian baris, *word wrap*, salin ke clipboard, dan unduh `.json`.
- **Production & Staging/Dev Terpisah (`Prod` Default)**: Konfigurasi `Base URL`, `Auth URL`, `Organization ID`, `Client ID`, `Client Secret`, serta kredensial VClaim per environment dengan **Production** sebagai bawaan dan eksekusi bebas CORS di Android APK via `WorkKitNativePlugin.httpRequest`.

## Build Android APK (CI/CD)

Workflow `.github/workflows/build-apk.yml` membangun APK secara otomatis dengan:
- `versionCode` monotonik & `versionName` (`<package.json version>+<run_number>`) via `.github/scripts/patch-android-gradle.mjs`.
- Keystore penandatangan persisten (disimpan/dipulihkan via `actions/cache@v4` atau secret `ANDROID_KEYSTORE_BASE64`) serta *rebase retry* saat commit agar pembaruan APK di perangkat Android selalu berhasil tanpa konflik tanda tangan.
- Tag rilis `latest` yang selalu dipindahkan ke commit rilis terbaru.
- Tanpa unggahan *GitHub Actions Artifact* agar tidak menghabiskan kuota penyimpanan *artifact* pada paket GitHub Free (APK diunduh langsung dari halaman **Releases**).

## Struktur Proyek

```text
├── server.ts                          # Express server + Vite middleware + /api/videograb/*, /api/downloads/*, /api/browser/* & /api/health/* proxy
├── PRD.md / DESIGN.md / CHANGELOG.md  # Dokumentasi produk, sistem desain Stitch, dan riwayat perubahan
├── tests/
│   └── adblock-engine.test.ts         # 19 skenario uji otomatis AdBlock, pembaruan atomik/mutex, DuckDuckGo Privasi, & validasi DoH
├── native-android/java/com/workkit/   # Native Android plugin, Chromium WebView AdShield, WorkKitDohResolver (RFC 8484) & ForegroundService
├── src/
│   ├── App.tsx                        # Root state, navigasi history/back/swipe, preservasi sesi Smart Browser, tema & log
│   ├── index.css                      # Token warna Light/Dark Material 3, tipografi, & utilitas no-scrollbar
│   ├── types.ts & src/types/          # Definisi tipe WorkKit, AdBlock, DoH, QuickAccess, katalog SATUSEHAT, & BPJS VClaim
│   ├── data/                          # Katalog Postman SATUSEHAT (193) & BPJS VClaim (87)
│   ├── utils/                         # quickAccess, FilterListManager, filterWorker, dohSettings, smartAdScoring, domShieldScriptBuilder, builtinFilterRules, adShield, popupClassifier, media, downloadEngine, torrentParser, imageConverter, nativeBridge, & storage
│   └── components/
│       ├── TopBar.tsx                 # Header sticky seragam dengan navigasi kembali & toggle tema Terang/Gelap
│       ├── BrowserHomeView.tsx        # Beranda Browser-Centric (omnibox, Akses Cepat + manager, Alat Cepat, Ringkasan Workspace, Terakhir Dikunjungi)
│       ├── DashboardGrid.tsx          # Shell 4-tab (Browser, Tools, Queue, Logs) & daftar modul dinamis WORKBENCH_MODULES
│       ├── HealthApiView.tsx          # Shell API Explorer (SATUSEHAT, BPJS, Custom) & eksekusi OAuth2/Proxy
│       ├── SatuSehatExplorer.tsx      # Explorer Postman SATUSEHAT + 4-tab mobile workspace + quick form
│       ├── FhirResourceSheet.tsx      # Bottom sheet pencari 35 resource FHIR R4
│       ├── FhirFriendlyViewer.tsx     # Parser ringkasan user-friendly FHIR R4
│       ├── BpjsVclaimExplorer.tsx     # Explorer BPJS VClaim FKRTL (8 modul, 87 endpoint, HMAC & AES+LZ)
│       ├── BpjsVclaimSheet.tsx        # Bottom sheet pencari modul & endpoint BPJS VClaim
│       ├── BpjsFriendlyViewer.tsx     # Parser ringkasan user-friendly response BPJS VClaim
│       ├── JsonPrettyViewer.tsx       # Syntax-highlighted Pretty JSON viewer
│       ├── SmartBrowserView.tsx       # Smart Browser bergaya Chrome, Top Toolbar full-screen, Multi-Layer AdShield & Video Sniffer
│       ├── YouTubeMiniPlayer.tsx      # Mini player PiP pemutar latar belakang
│       ├── DownloadManagerView.tsx    # Manajer unduhan HTTP multi-thread & Torrent
│       ├── ImageConverterView.tsx     # Modul konversi & kompresi gambar batch (+ HEIC/HEIFZ & PDF)
│       ├── SettingsModal.tsx          # Pengaturan direktori output & kredensial BPJS/SATUSEHAT
│       ├── VideoGrabView.tsx          # Modul VideoGrab
│       ├── CompressorView.tsx         # Modul Video Compressor
│       └── EditorView.tsx             # Modul Video Editor
└── public/
    └── data/satusehatExamples.json    # Contoh respon resmi dari Postman Collection
```

## Menjalankan Secara Lokal

```bash
npm install
npm run dev
```

Aplikasi berjalan di `http://localhost:3000`.

### Build, Pengujian & Validasi

```bash
npx tsx tests/adblock-engine.test.ts  # Uji 19 skenario AdBlock, mutex atomik, DuckDuckGo Privasi, & DoH
npm run lint                          # Pemeriksaan tipe TypeScript (tsc --noEmit)
npm run build                         # Build bundle produksi ke dist/
npm run start                         # Menjalankan server produksi (NODE_ENV=production tsx server.ts)
```