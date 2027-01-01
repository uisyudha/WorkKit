# WorkKit / WorkBench (Native Android)

WorkKit (ditampilkan sebagai **WorkBench** di antarmuka aplikasi) adalah suite utilitas Android multi-modul berbasis **Kotlin + Jetpack Compose + Material 3**, terdiri dari 1 host app (`:app`) dan 4 plugin APK terpisah yang dipasang on-demand melalui GitHub Releases.

> **Untuk AI Agent / Kontributor baru:** Baca [AGENTS.md](./AGENTS.md) terlebih dahulu untuk peta modul, batasan toolchain CI/CD, invarian GeckoView/VNC, dan nama komponen UI eksak. Spesifikasi visual tersedia di [DESIGN.md](./DESIGN.md).

## Arsitektur 5 Modul

| Modul | Package / `applicationId` | Fitur Utama |
|---|---|---|
| **`:app`** | `com.workkit.workbench` | **Shell Utama** (`Browser`, `Tools`, `Queue`, `Logs`), **Smart Browser** (GeckoView `134`, multi-tab, DuckDuckGo Privacy Mode, Desktop Mode, WebExtension `workbench-shield` + AdBlock atomik 5 daftar filter, DoH, media sniffer, media background service & kontrol Dynamic Island), **Image Converter** (batch `JPG`/`PNG`/`WEBP`/`HEIC`/`PDF`), **Download Manager** (HTTP Range multi-thread via `WorkManager`, parser `magnet:?` & `.torrent`), **Plugin Manager & Updater**, **Settings**, Room & DataStore. |
| **`:plugin-videograb`** | `com.workkit.workbench.plugin.videograb` | **Video Grab** — inspeksi & unduh video/audio on-device menggunakan **Chaquopy Python 3.11 + `yt-dlp`**, muxing/ekstraksi audio, simpan publik ke `MediaStore`. |
| **`:plugin-media`** | `com.workkit.workbench.plugin.media` | **Media Studio** — **Video Compressor** (`H.264`/`H.265`, preset ukuran/resolusi) & **Video Editor** multi-klip (trim/split/merge/speed/undo-redo) berbasis **Media3 Transformer & ExoPlayer**. |
| **`:plugin-health`** | `com.workkit.workbench.plugin.health` | **SATUSEHAT & BPJS VClaim Explorer** — 193 operasi FHIR R4 & 87 endpoint BPJS VClaim, auto-refresh OAuth2, HMAC-SHA256 signing, dekripsi AES-256-CBC + LZ-String, JSON viewer, ekspor `.json` & share via `FileProvider`. |
| **`:plugin-netvnc`** | `com.workkit.workbench.plugin.netvnc` | **Network VNC Manager** — scanner LAN ketat berbasis banner **RFB** (default `Hanya Server VNC` agar bebas false positive), pelacakan IP DHCP (MAC/hostname), kredensial terenkripsi Android Keystore (`AES-256-GCM`), dan klien remote desktop VNC. |

## Build Android APK (CI/CD & Lokal)

Seluruh build & rilis dijalankan di **GitHub Actions** dengan **Java 17**, **Android SDK 35**, **Gradle 8.10.2**, **AGP 8.7.3**, **Kotlin 2.0.21**, **Chaquopy 16.1.0 (Python 3.11)**, dan ABI `arm64-v8a`:

- **Workflow utama:** `.github/workflows/build-native-compose.yml` — menjalankan unit test & merakit APK debug/release untuk kelima modul, lalu menerbitkan APK beserta manifest `plugins.json` ke **GitHub Releases**.
- **Workflow per plugin:** `.github/workflows/build-plugin-{videograb,media,health,netvnc}.yml`.
- **Signing:** `.github/signing/debug.keystore` atau secret `ANDROID_KEYSTORE_BASE64`.

Build lokal (memerlukan JDK 17, Android SDK 35, Gradle 8.10.2, Python 3.11):
```bash
gradle :app:testDebugUnitTest :plugin-videograb:testDebugUnitTest :plugin-health:testDebugUnitTest :plugin-media:testDebugUnitTest :plugin-netvnc:testDebugUnitTest --no-daemon
gradle :app:assembleDebug :plugin-videograb:assembleDebug :plugin-health:assembleDebug :plugin-media:assembleDebug :plugin-netvnc:assembleDebug --no-daemon
```

## Struktur Proyek

```text
├── app/                     # Host app (Smart Browser, Image Converter, Downloads, Plugins, Settings, Queue, Logs)
│   ├── src/main/assets/     # extensions/workbench-shield/, katalog API
│   └── src/test/            # 9 suite unit test JVM
├── plugin-videograb/        # Plugin APK Video Grab (Chaquopy Python 3.11 + yt-dlp)
├── plugin-media/            # Plugin APK Media Studio (Media3 Compressor & Editor)
├── plugin-health/           # Plugin APK SATUSEHAT FHIR R4 & BPJS VClaim Explorer
├── plugin-netvnc/           # Plugin APK Network VNC Manager (RFB scanner + VNC client)
├── gradle/libs.versions.toml
├── build.gradle.kts / settings.gradle.kts / gradle.properties
├── .github/workflows/       # CI/CD build-native-compose.yml + 4 build-plugin-*.yml
├── AGENTS.md                # Panduan arsitektur & invarian teknis untuk AI agent
├── DESIGN.md                # Design system Compose Material 3 (token warna, tipografi, input, AppBar)
├── NATIVE_MIGRATION_AUDIT.md
└── PRD.md / CHANGELOG.md
```