# WorkBench Native Android Migration Audit (`native-android-compose/`)

> **Status**: Sebagian besar fitur inti (7 modul + shell 4 tab + Settings) telah diporting ke **Kotlin + Jetpack Compose + Material 3** di `native-android-compose/`. Masih terdapat beberapa fitur lanjutan/sekunder yang bersifat **parsial atau belum diporting** (lihat Bagian 2 & 3).
> **Kebijakan Pembersihan**: Berkas build Capacitor yang sudah tidak dipakai (`capacitor.config.json`, `.github/scripts/patch-android-gradle.mjs`, `.github/scripts/compute-version.mjs`) telah dihapus. Berkas `src/`, `server.ts`, `package.json`, `vite.config.ts`, `index.html`, `public/`, `tests/`, dan `native-android/` **masih dipertahankan** karena (1) menjadi referensi fitur parsial/tersisa, dan (2) diperlukan agar preview web AI Studio (port `3000`), `compile_applet`, serta `lint_applet` tetap berjalan.

---

## 1. Arsitektur Saat Ini

| Lapisan | Teknologi | Lokasi | Status |
|---|---|---|---|
| Aplikasi Android Utama (Native) | Kotlin 2.0.21, Jetpack Compose, Material 3, Hilt, Room, DataStore, Security Crypto, Media3 1.5.1, OkHttp 4.12, WorkManager 2.10, GeckoView 134, Chaquopy 16.1 (Python 3.11 + `yt-dlp`) | `native-android-compose/` | **Aktif (Target Utama)** |
| CI/CD APK Native | GitHub Actions (`ubuntu-latest`), Java 17, Android SDK, Gradle 8.10.2, Python 3.11, `softprops/action-gh-release@v3` (tag `latest`, tanpa upload artifact) | `.github/workflows/build-native-compose.yml` | **Aktif** |
| Web Preview / Referensi Legacy | React 19, TypeScript 5.7, Vite 6, Tailwind CSS 4, Express 4 (`tsx server.ts`) | `src/`, `server.ts`, `public/`, `tests/` | **Dipertahankan (Preview AI Studio & Referensi)** |
| Referensi Native Lama (Capacitor) | Java WebView/FGS/DoH plugin & skrip Python lama | `native-android/` | **Dipertahankan sebagai Referensi** |
| Artefak Build Capacitor Lama | `capacitor.config.json`, `.github/scripts/*`, `build-apk.yml` | Root & `.github/` | **Sudah Dihapus** |

---

## 2. Matriks Audit Paritas Fitur (React/Capacitor → Kotlin Native)

| Modul | Status Paritas | Sudah Diporting di `native-android-compose/` | Belum / Parsial dibanding React/Capacitor |
|---|---|---|---|
| **Shell Utama (`Browser \| Tools \| Queue \| Logs`)** | **Lengkap ✅** | Navigasi bawah 4 tab, Material 3 Light/Dark theme, double-back exit, Room + DataStore + EncryptedSharedPreferences, `LegacyStorageMigrator`. | — |
| **Browser Home** | **Lengkap ✅** | Omnibox URL/pencarian *(tanpa ikon mikrofon)*, Akses Cepat default (`Google`, `YouTube`, `YouTube Music`, `Spotify` + CRUD & reset), Riwayat terbaru, ringkasan tugas aktif, kartu Alat Cepat. | — |
| **Smart Browser** | **Lengkap ✅** | GeckoView multi-tab, tab switcher bergaya Chrome, Mode Privasi (otomatis DuckDuckGo), Desktop Mode, **Cosmetic / DOM Shield WebExtension** (`workbench-shield` dengan safe-mode Turnstile & sync pengecualian per-situs), **menu tekan-tahan tautan/media** (`onContextMenu` → bottom sheet Material 3), **dialog Diagnostik & Cookie** (status TLS/Turnstile/DoH + uji live, statistik blokir, pembersih cookie/cache/site-data), **YouTube/Media Mini Player** in-app + antrean, `AdBlockEngine` (5 daftar filter remote, atomic `.tmp` + `fsync`, mutex, snapshot `@Volatile`), basic media URL sniffer, dan helper `enterPictureInPictureMode`. | • Layanan latar belakang pemutaran media penuh di luar tab aktif tidak dibundel agar konsumsi daya tetap minimal. |
| **Video Grab** | **Hampir Lengkap ✅** | Nama modul `Video Grab`, ekstraktor Python 3.11 + `yt-dlp` via Chaquopy, pemilihan kualitas Video **dan** Audio Only, penyimpanan langsung M4A/WEBM berkualitas tinggi atau ekstraksi trek audio ke M4A via Media3, simpan ke `MediaStore` publik (`Movies/WorkKit`, `Music/WorkKit`), sinkronisasi tugas ke Room. | • **FFmpegKit GPL** sengaja tidak dibundel di build native Compose sehingga transcode langsung ke **MP3 192/320 kbps** digantikan oleh M4A/WEBM asli berkualitas tinggi. |
| **Video Compressor** | **Lengkap ✅** | UI Material 3, picker galeri/file, pembacaan metadata, resolusi (`Original`, `720p`, `480p`, `360p`), preset ukuran (`Balanced`, `Compact`, `Ultra`, `Custom MB`), codec (`H.265 HEVC` / `H.264`), speed mode (`Fast` / `Balanced` / `Quality`), Media3 Transformer, batal, simpan ke `MediaStore` publik & share. | — |
| **Video Editor** | **Lengkap ✅** | UI Material 3 multi-klip (`ExoPlayer` + `TextureView`), trimmer zoomable, Split / Urutkan / Duplikat / Hapus, Undo/Redo, resolusi/bitrate/codec/speed mode (termasuk `Copy`), ekspor Media3 Transformer, simpan ke `MediaStore` publik & share. | — |
| **Image Converter** | **Lengkap ✅** | UI Material 3, picker Galeri/Files, dekode HEIC/HEIF/HEIFZ/AVIF, output `JPG` / `PNG` / `WEBP` / `PDF` (satuan & gabung), kualitas `10%–100%`, resize dengan kunci rasio aspek, simpan ke `MediaStore` publik (`Pictures/WorkKit`, `Documents/WorkKit`, `Download/WorkKit`), share instan via `FileProvider`. | — |
| **SATUSEHAT & BPJS VClaim** | **Hampir Lengkap ✅** | Katalog penuh **193 operasi SATUSEHAT FHIR R4** dan **8 modul / 87 endpoint BPJS VClaim**, bottom sheet picker berfilter, form parameter pintar (prefix `NIK\|`/`NIK Ibu\|`/`Passport\|`/`IHS\|`, `Male`/`Female`, dropdown opsi BPJS, `DatePickerDialog` native), **Form Cepat \| JSON Body** dengan validasi, auto-refresh OAuth2 token + tombol **Pakai ID**, signing HMAC-SHA256 + dekripsi otomatis AES-256-CBC & LZ-String, viewer respons 2/3 tab dengan **syntax highlighting**, **pencarian per baris**, toggle **word wrap**, **ekspor `.json` ke `Download/WorkKit/`**, & **bagikan via `FileProvider`**, Custom Endpoint. | • Contoh respons Postman resmi (`public/data/satusehatExamples.json`, ~2,3 MB) sengaja tidak dibundel agar APK tetap ramping. |
| **Download Manager** | **Lengkap ✅** | `WorkManager` **multi-thread segmented HTTP Range** (1–6 koneksi paralel via `DownloadSegmentPlanner` dengan fallback otomatis ke single-stream bila server tidak mendukung Range atau ukuran < 1 MB), pause/resume/cancel/delete, kalkulasi kecepatan & ETA, guard Wi-Fi-only, **parser metadata URI `magnet:?` dan berkas `.torrent` (Bencode + SHA-1 `infoHash`)** lengkap dengan dialog detail berkas/tracker/webSeed. | • Mesin peer-to-peer BitTorrent penuh tidak dibundel; berkas `.torrent` dan magnet diparse untuk inspeksi metadata. |
| **Queue, Logs & Settings** | **Lengkap ✅** | Antrean terpadu & log terstruktur Room (filter/clear), tema Terang/Gelap, folder output, kredensial BPJS/SATUSEHAT per environment (`EncryptedSharedPreferences`), search engine, DoH (`Cloudflare`/`Google`/`AdGuard`/`Custom` + uji koneksi), opsi unduhan. | — |

---

## 3. Unit Test JVM Tersedia (`native-android-compose/app/src/test/`)

1. `AdBlockDecisionTest.kt`
2. `BrowserTabStoreTest.kt`
3. `GeckoDohConfigWriterTest.kt`
4. `VideoCompressorPlannerTest.kt`
5. `DownloadFormattersTest.kt`
6. `TorrentParserTest.kt`
7. `VideoEditorPlannerTest.kt`
8. `BpjsCryptoTest.kt`
9. `HealthCatalogHelperTest.kt`
10. `HealthResponseParserTest.kt`
11. `ImageConverterPlannerTest.kt`
12. `VideoGrabParserTest.kt`
13. `DomShieldHelperTest.kt`
14. `DownloadSegmentPlannerTest.kt`
15. `JsonViewerHelperTest.kt`

---

## 4. Batasan Lingkungan AI Studio & Emulator Android

Container Linux AI Studio **tidak mendukung emulator Android secara langsung** karena tidak memiliki:
- JDK, Android SDK, Gradle, `adb`, `emulator`, maupun `qemu-system-x86_64`,
- perangkat akselerasi virtualisasi `/dev/kvm`,
- dan panel preview AI Studio khusus menampilkan aplikasi web HTTP di port `3000`.

**Alternatif Pengujian Native APK**:
- Unduh APK terbaru dari **GitHub Releases** (tag `latest`) yang dibangun oleh `.github/workflows/build-native-compose.yml` lalu pasang di HP Android fisik.
- Buka folder `native-android-compose/` di **Android Studio** lokal untuk menjalankan emulator dan debugging Compose.
