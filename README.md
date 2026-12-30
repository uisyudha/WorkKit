# WorkKit / WorkBench (Native Android)

WorkKit (ditampilkan sebagai **WorkBench** di antarmuka aplikasi) adalah suite utilitas Android modular berbasis **Kotlin + Jetpack Compose + Material 3 + GeckoView + Media3 + Chaquopy (Python 3.11 + `yt-dlp`)**.

> Repository ini telah dibersihkan dari kode legacy React/Capacitor (tersimpan di branch cadangan GitHub) dan sekarang langsung menggunakan struktur **root-level Android Gradle Project** agar siap diimpor ke **AI Studio (Android)** maupun **Android Studio**.

## Modul Utama

1. **Smart Browser (GeckoView)** — Multi-tab dengan tab switcher bergaya Chrome, Mode Privasi otomatis **DuckDuckGo**, Desktop Mode, **Cosmetic / DOM Shield WebExtension** (`workbench-shield` dengan safe mode Cloudflare Turnstile & allowlist per situs), menu tekan-tahan tautan/media (`onContextMenu`), dialog **Diagnostik & Cookie** (TLS, statistik blokir, DoH live test, pembersih cookie/cache/site data), **DNS over HTTPS (DoH)**, **AdBlockEngine** atomik dengan mutex (5 daftar filter remote), media URL sniffer, **Mini Player Media/YouTube** in-app, serta helper Picture-in-Picture.
2. **Video Grab** — Inspeksi tautan media via **Chaquopy Python 3.11 + `yt-dlp`**, pemilihan kualitas untuk **Video** maupun **Audio Only** (simpan langsung M4A/WEBM berkualitas tinggi atau ekstraksi trek audio ke M4A via Media3), penyimpanan publik ke `MediaStore` (`Movies/WorkKit`, `Music/WorkKit`), dan sinkronisasi antrean ke Room.
3. **Video Compressor** — Kompresi video lokal Material 3 dengan Media3 Transformer, pilihan resolusi (`Original`, `720p`, `480p`, `360p`), preset ukuran (`Balanced`, `Compact`, `Ultra`, `Custom MB`), codec `H.265 (HEVC)` / `H.264`, mode kecepatan (`Fast` / `Balanced` / `Quality`), simpan ke `MediaStore` publik & share.
4. **Video Editor** — Editor timeline multi-klip Material 3 (`ExoPlayer` + `TextureView`), trimmer zoomable, Split / Urutkan / Duplikat / Hapus, Undo/Redo, kontrol resolusi/bitrate/codec/speed (termasuk `Copy`), ekspor Media3 Transformer, simpan publik & share.
5. **Image Converter** — Konversi batch offline (`JPG`, `PNG`, `WEBP`, `PDF` satuan & gabung), dukungan **HEIC/HEIF/HEIFZ/AVIF**, kontrol kualitas `10%–100%`, resize dengan kunci rasio aspek, simpan ke `MediaStore` publik (`Pictures/WorkKit`, `Documents/WorkKit`, `Download/WorkKit`), dan share instan via `FileProvider`.
6. **SATUSEHAT & BPJS VClaim Explorer** — Katalog penuh **193 operasi SATUSEHAT FHIR R4** & **8 modul / 87 endpoint BPJS VClaim**, bottom sheet picker berfilter, form parameter pintar, **Form Cepat | JSON Body**, auto-refresh OAuth2 + **Pakai ID**, signing HMAC-SHA256 + dekripsi otomatis **AES-256-CBC + LZ-String**, viewer JSON dengan *syntax highlighting*, pencarian per baris, toggle *word wrap*, ekspor `.json` ke `Download/WorkKit/`, share via `FileProvider`, dan Custom Endpoint.
7. **Download Manager** — Unduhan **multi-thread segmented HTTP Range** (1–6 koneksi paralel dengan fallback otomatis ke single-stream) via `WorkManager`, pause/resume/cancel/delete, kecepatan/ETA, opsi Wi-Fi-only, serta pemilih & parser metadata URI `magnet:?` dan berkas **`.torrent` (Bencode + SHA-1 `infoHash`)**.
8. **Queue, Logs & Settings** — Shell 4 tab (`Browser | Tools | Queue | Logs`), tema Terang/Gelap, penyimpanan kredensial terenkripsi (`EncryptedSharedPreferences`), dan migrasi data lama (`LegacyStorageMigrator`).

Lihat ringkasan audit lengkap di [NATIVE_MIGRATION_AUDIT.md](./NATIVE_MIGRATION_AUDIT.md).

## Build Android APK (CI/CD & Lokal)

APK dibangun otomatis melalui **`.github/workflows/build-native-compose.yml`**:
- Menjalankan unit test JVM (`gradle testDebugUnitTest`) dan kompilasi APK (`gradle assembleDebug`) dengan Java 17, Android SDK, Gradle 8.10.2, dan Python 3.11 (Chaquopy).
- Menggunakan penandatangan persisten (`.github/signing/debug.keystore` atau secret `ANDROID_KEYSTORE_BASE64`).
- Mempublikasikan APK langsung ke **GitHub Releases** (tag `latest` atau `v*`) tanpa mengunggah GitHub Actions Artifact.

Untuk build lokal (Android Studio atau CLI dengan JDK 17, Android SDK, Gradle 8.10.2, dan Python 3.11):
```bash
gradle testDebugUnitTest --no-daemon
gradle assembleDebug --no-daemon
```

## Struktur Proyek

```text
├── app/
│   ├── build.gradle.kts               # Konfigurasi app Android, Compose, Chaquopy, & signing
│   ├── src/main/java/                 # Fitur Kotlin/Compose: browser, browserhome, compressor, downloads, editor, health, imageconverter, logs, main, queue, settings, tools, videograb
│   ├── src/main/assets/               # satusehatCatalog.json, bpjsVclaimCatalog.json, & extensions/workbench-shield/
│   ├── src/main/python/               # Ekstraktor yt-dlp on-device (Chaquopy Python 3.11)
│   └── src/test/                      # 15 suite unit test JVM
├── gradle/libs.versions.toml          # Version catalog Gradle
├── build.gradle.kts / settings.gradle.kts / gradle.properties
├── .github/workflows/build-native-compose.yml
├── .github/signing/debug.keystore
├── releases/WorkBench-debug.apk
├── NATIVE_MIGRATION_AUDIT.md
└── PRD.md / DESIGN.md / CHANGELOG.md
```