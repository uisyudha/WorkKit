# WorkKit / WorkBench

WorkKit (ditampilkan sebagai **WorkBench** di antarmuka aplikasi) adalah suite utilitas Android modular yang kini memiliki aplikasi utama **Native Android (Kotlin + Jetpack Compose + Material 3 + GeckoView + Media3 + Chaquopy)** di `native-android-compose/`.

> **Catatan Repository**: Kode web React/Vite (`src/`, `server.ts`, `package.json`) dan referensi Java lama (`native-android/`) masih dipertahankan sementara untuk mendukung preview web AI Studio (port `3000`) serta sebagai acuan penyelesaian beberapa fitur parsial yang tercatat di [NATIVE_MIGRATION_AUDIT.md](./NATIVE_MIGRATION_AUDIT.md). Artefak build Capacitor lama (`capacitor.config.json`, `.github/scripts/*`, dan workflow `build-apk.yml`) sudah dihapus.

## Modul Utama (Native Compose)

1. **Smart Browser (GeckoView)** — Multi-tab dengan tab switcher bergaya Chrome, Mode Privasi otomatis **DuckDuckGo**, Desktop Mode, pembersihan cookie/cache/data situs, **DNS over HTTPS (DoH)** (`Cloudflare`, `Google`, `AdGuard`, `Custom` + uji koneksi RFC 8484), **AdBlockEngine** atomik dengan mutex (5 daftar filter remote + allowlist per-situs & Cloudflare Turnstile), serta media URL sniffer dasar.
2. **Video Grab** — Inspeksi tautan media via **Chaquopy Python 3.11 + `yt-dlp`**, pemilihan kualitas untuk **Video** maupun **Audio Only** (simpan langsung M4A/WEBM berkualitas tinggi atau ekstraksi trek audio ke M4A via Media3), penyimpanan publik ke `MediaStore` (`Movies/WorkKit`, `Music/WorkKit`), dan sinkronisasi antrean ke Room.
3. **Video Compressor** — Kompresi video lokal Material 3 dengan Media3 Transformer, pilihan resolusi (`Original`, `720p`, `480p`, `360p`), preset ukuran (`Balanced`, `Compact`, `Ultra`, `Custom MB`), codec `H.265 (HEVC)` / `H.264`, mode kecepatan (`Fast` / `Balanced` / `Quality`), simpan ke `MediaStore` publik & share.
4. **Video Editor** — Editor timeline multi-klip Material 3 (`ExoPlayer` + `TextureView`), trimmer zoomable, Split / Urutkan / Duplikat / Hapus, Undo/Redo, kontrol resolusi/bitrate/codec/speed (termasuk `Copy`), ekspor Media3 Transformer, simpan publik & share.
5. **Image Converter** — Konversi batch offline (`JPG`, `PNG`, `WEBP`, `PDF` satuan & gabung), dukungan **HEIC/HEIF/HEIFZ/AVIF**, kontrol kualitas `10%–100%`, resize dengan kunci rasio aspek, simpan ke `MediaStore` publik (`Pictures/WorkKit`, `Documents/WorkKit`, `Download/WorkKit`), dan share instan via `FileProvider`.
6. **SATUSEHAT & BPJS VClaim Explorer** — Katalog penuh **193 operasi SATUSEHAT FHIR R4** & **8 modul / 87 endpoint BPJS VClaim**, bottom sheet picker berfilter, form parameter pintar (prefix `NIK|`/`NIK Ibu|`/`Passport|`/`IHS|`, `Male`/`Female`, dropdown opsi BPJS, `DatePickerDialog`), **Form Cepat | JSON Body**, auto-refresh OAuth2 + **Pakai ID**, signing HMAC-SHA256 + dekripsi otomatis **AES-256-CBC + LZ-String**, dan Custom Endpoint.
7. **Download Manager** — Unduhan resumable HTTP Range via `WorkManager`, pause/resume/cancel/delete, kecepatan/ETA, opsi Wi-Fi-only, serta parser metadata URI `magnet:?`.
8. **Queue, Logs & Settings** — Shell 4 tab (`Browser | Tools | Queue | Logs`), tema Terang/Gelap, penyimpanan kredensial terenkripsi (`EncryptedSharedPreferences`), dan migrasi data lama (`LegacyStorageMigrator`).

Lihat daftar rinci fitur yang sudah lengkap vs yang masih parsial (seperti YouTube Mini Player, Cosmetic DOM Shield, `.torrent` file bencode parser, unduhan multi-thread segmented, dan `satusehatExamples.json`) pada **[NATIVE_MIGRATION_AUDIT.md](./NATIVE_MIGRATION_AUDIT.md)**.

## Build Android APK (CI/CD)

APK native dibangun otomatis melalui **`.github/workflows/build-native-compose.yml`**:
- Menjalankan unit test JVM (`gradle testDebugUnitTest`) dan kompilasi APK (`gradle assembleDebug`) menggunakan Java 17, Android SDK, Gradle 8.10.2, dan Python 3.11 (Chaquopy).
- Menggunakan penandatangan persisten (`.github/signing/debug.keystore` atau secret `ANDROID_KEYSTORE_BASE64`).
- Mempublikasikan APK langsung ke **GitHub Releases** (tag `latest` atau tag `v*`) tanpa mengunggah GitHub Actions Artifact.

## Preview Web & Verifikasi Lokal (AI Studio / Node.js)

Container AI Studio hanya menjalankan **preview web (port `3000`)** dan tidak memiliki JDK, Android SDK, Gradle, maupun emulator Android (`/dev/kvm`). Untuk menjalankan aplikasi native APK, gunakan HP Android fisik (dari **GitHub Releases**) atau buka `native-android-compose/` di **Android Studio** lokal.

```bash
npm install
npm run dev     # Menjalankan preview web & server Express di http://localhost:3000
npm run lint    # Pemeriksaan tipe TypeScript (tsc --noEmit)
npm run build   # Build bundle web produksi ke dist/
```

## Struktur Proyek

```text
├── native-android-compose/            # Aplikasi utama Native Android (Kotlin + Jetpack Compose + GeckoView + Chaquopy)
│   ├── app/src/main/java/             # Fitur: browser, browserhome, compressor, downloads, editor, health, imageconverter, logs, main, queue, settings, tools, videograb
│   ├── app/src/main/python/           # Ekstraktor yt-dlp on-device (Chaquopy Python 3.11)
│   ├── app/src/main/assets/           # satusehatCatalog.json (193 op) & bpjsVclaimCatalog.json (87 endpoint)
│   └── app/src/test/                  # 12 suite unit test JVM
├── .github/workflows/
│   └── build-native-compose.yml       # Pipeline CI/CD test, build APK, dan publikasi GitHub Releases
├── NATIVE_MIGRATION_AUDIT.md          # Audit paritas fitur React/Capacitor vs Kotlin Native
├── PRD.md / DESIGN.md / CHANGELOG.md  # Dokumentasi produk, desain, dan riwayat perubahan
├── src/ & server.ts & public/         # Preview web AI Studio & referensi implementasi fitur tersisa
├── native-android/                    # Referensi kode plugin Java Capacitor lama
└── tests/adblock-engine.test.ts       # Uji otomatis engine AdBlock versi web
```