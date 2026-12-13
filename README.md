# WorkKit / WorkBench

WorkKit (ditampilkan sebagai **WorkBench** di antarmuka aplikasi) adalah aplikasi utilitas modular berbasis **React + TypeScript + Vite + Express + Capacitor Android** yang menggabungkan pengolah media lokal dan klien API layanan kesehatan Indonesia.

## Modul Utama

1. **VideoGrab** — Inspeksi tautan media, pemilihan resolusi/format (MP4 / MP3), antrean unduhan, dan dukungan ekstraksi on-device (`yt-dlp` via Chaquopy pada Android APK).
2. **Video Compressor** — Kompresi video lokal dengan pilihan resolusi (`Original`, `720p`, `480p`, `360p`), preset target ukuran berbasis durasi (`Balanced ~50%`, `Small ~33%`, `Max ~20%`, `Custom MB`), pilihan codec `H.265 (HEVC)` / `H.264`, serta estimasi ukuran output.
3. **Video Editor** — Timeline terpadu untuk melakukan trim per klip, duplikasi segmen, pengurutan ulang, dan merge menjadi satu file MP4.
4. **SATUSEHAT & BPJS API Explorer** — Eksplorasi penuh **193 endpoint SATUSEHAT FHIR R4** (35 resource/grup) dari Postman Collection resmi serta endpoint **BPJS Kesehatan VClaim** dan **Custom Endpoint**.

## Fitur Unggulan SATUSEHAT API Explorer

- **Katalog Postman Lengkap**: Data diekstrak ke `src/data/satusehatCatalog.json` (~306 KB) dan contoh respon resmi ke `public/data/satusehatExamples.json` (dimuat secara *lazy*).
- **Input Parameter Dipermudah**: Pemisahan otomatis prefix sistem `identifier` (`NIK`, `NIK Ibu`, `Passport`, `IHS`), toggle `Female | Male` untuk `gender`, date picker untuk tanggal, checkbox aktif/nonaktif per query param, variabel sesi persisten (`{{Org_id}}`, `{{Patient_id}}`, `{{Encounter_uuid}}`, dll.), serta **Form Cepat** untuk payload `POST`/`PUT`/`PATCH`.
- **Dual-Mode Response Viewer**:
  - **Friendly View**: Ringkasan visual FHIR R4 (`Bundle`, Resource tunggal, `OperationOutcome`, `OAuth2 Token`) lengkap dengan tombol **Pakai ID** untuk chaining antar request.
  - **Pretty JSON**: Penampil JSON terformat dengan *syntax highlighting*, nomor baris, pencarian baris, *word wrap*, salin ke clipboard, dan unduh `.json`.
- **Production & Staging Terpisah (`Prod` Default)**: Konfigurasi `Base URL`, `Auth URL`, `Organization ID`, `Client ID`, `Client Secret`, dan auto-refresh OAuth2 Bearer token per environment dengan **Production** sebagai bawaan, pembersihan input otomatis saat simpan, diagnostik error `401`, serta eksekusi langsung bebas CORS di Android APK via native bridge `WorkKitNativePlugin.httpRequest`.

## Build Android APK (CI/CD)

Workflow `.github/workflows/build-apk.yml` membangun APK secara otomatis dengan:
- `versionCode` monotonik & `versionName` (`<package.json version>+<run_number>`) via `.github/scripts/patch-android-gradle.mjs`.
- Keystore penandatangan persisten (`.github/signing/debug.keystore` + fallback cache `actions/cache@v4` atau secret `ANDROID_KEYSTORE_BASE64`) serta *rebase retry* saat commit agar pembaruan APK di perangkat Android selalu berhasil tanpa konflik tanda tangan.
- Tag rilis `latest` yang selalu dipindahkan ke commit rilis terbaru.

## Struktur Proyek

```text
├── server.ts                          # Express server + Vite middleware + /api/videograb/* & /api/health/* proxy
├── src/
│   ├── App.tsx                        # Root state, navigasi history/back/swipe, manajemen tema & log
│   ├── types.ts & src/types/          # Definisi tipe WorkKit & katalog SATUSEHAT
│   ├── data/satusehatCatalog.json     # Katalog 193 operasi Postman SATUSEHAT FHIR R4
│   ├── utils/                         # Helper media, native bridge Capacitor, & localStorage
│   └── components/
│       ├── DashboardGrid.tsx          # Home WorkBench (Tools, Queue, Logs)
│       ├── HealthApiView.tsx          # Shell API Explorer (SATUSEHAT, BPJS, Custom) & eksekusi OAuth2/Proxy
│       ├── SatuSehatExplorer.tsx      # Explorer Postman SATUSEHAT + parameter helpers + body quick form
│       ├── FhirFriendlyViewer.tsx     # Parser ringkasan user-friendly FHIR R4
│       ├── JsonPrettyViewer.tsx       # Syntax-highlighted Pretty JSON viewer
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

### Build & Validasi

```bash
npm run lint     # Pemeriksaan tipe TypeScript (tsc --noEmit)
npm run build    # Build bundle produksi ke dist/
npm run start    # Menjalankan server produksi (NODE_ENV=production tsx server.ts)
```