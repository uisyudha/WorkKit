# AGENTS.md — System Guide for AI Agents & Contributors

Panduan ringkas namun lengkap bagi AI agent (AI Studio, Gemini, Codex, Claude, Copilot) maupun kontributor manusia agar memahami arsitektur, batasan toolchain, konvensi UI, dan invarian teknis repo **WorkKit / WorkBench (Native Android)** tanpa perlu menebak.

---

## 1. Gambaran Repo & Peta 5 Modul

WorkKit (ditampilkan sebagai **WorkBench** di UI) adalah aplikasi Android multi-modul berbasis **Kotlin + Jetpack Compose + Material 3**. Empat plugin dibangun sebagai **APK terpisah on-demand** yang diunduh & dipasang melalui `PluginManagerRepository` dari GitHub Releases (`plugins.json`).

| Modul Gradle | `applicationId` | Tanggung Jawab Utama | Unit Test |
|---|---|---|---|
| `:app` | `com.workkit.workbench` | Host utama: Shell (`Browser`, `Tools`, `Queue`, `Logs`), Smart Browser (GeckoView + WebExtension Shield + AdBlock + DoH + Media PiP/Service), Image Converter, Download Manager (`WorkManager` segmented Range + Torrent/Magnet), Plugin Manager & Updater, Settings, Room & DataStore. | `app/src/test` (9 suite) |
| `:plugin-videograb` | `com.workkit.workbench.plugin.videograb` | Inspeksi & unduh video/audio via **Chaquopy Python 3.11 + `yt-dlp`**, muxing/ekstraksi audio, simpan ke `MediaStore`. | `plugin-videograb/src/test` (1 suite) |
| `:plugin-media` | `com.workkit.workbench.plugin.media` | Media Studio: **Video Compressor** (H.264/HEVC) & **Video Editor** (trim/split/merge/speed) berbasis **Media3 Transformer & ExoPlayer**. | `plugin-media/src/test` (2 suite) |
| `:plugin-health` | `com.workkit.workbench.plugin.health` | Explorer API **SATUSEHAT FHIR R4** (193 op) & **BPJS VClaim** (87 endpoint), OAuth2 auto-refresh, HMAC-SHA256 signing, dekripsi AES-256-CBC + LZ-String, `FileProvider` share JSON. | `plugin-health/src/test` (4 suite) |
| `:plugin-netvnc` | `com.workkit.workbench.plugin.netvnc` | Network VNC Manager: LAN scanner (strict RFB banner), pelacakan perubahan IP DHCP (MAC/hostname), kredensial terenkripsi Android Keystore (`EncryptedSharedPreferences`), dan klien remote desktop VNC. | `plugin-netvnc/src/test` (1 suite) |

> Catatan: Folder `src/` atau `public/` di root (jika masih ada) adalah artefak historis non-Android — seluruh kode aktif aplikasi berada di `:app` dan `:plugin-*`.

---

## 2. Toolchain & Batasan CI/CD (WAJIB DIPATUHI)

Jangan mengubah versi Gradle/plugin/SDK kecuali diminta eksplisit oleh pengguna:

- **AGP:** `8.7.3` | **Kotlin:** `2.0.21` | **KSP:** `2.0.21-1.0.28`
- **SDK:** `compileSdk = 35`, `targetSdk = 35`, `minSdk = 24`
- **JDK:** Java `17` | **Gradle (CI):** `8.10.2`
- **ABI:** `arm64-v8a`
- **Dependensi kunci:** Compose BOM `2024.12.01`, Navigation Compose `2.8.5`, Hilt `2.52`, Room `2.6.1`, DataStore `1.1.1`, Security Crypto `1.1.0-alpha06`, OkHttp `4.12.0`, Retrofit `2.11.0`, Media3 `1.5.1`, WorkManager `2.10.0`, GeckoView `134.0.20250113121357`, Chaquopy `16.1.0` (Python `3.11`).
- **Signing:** `.github/signing/debug.keystore` atau secret CI `ANDROID_KEYSTORE_BASE64` (`USE_CUSTOM_KEYSTORE=true`). **Jangan** mengubah blok `signingConfigs` atau file `.github/workflows/*.yml` tanpa alasan eksplisit.
- **Perhatian container AI Studio:** Environment cloud AI Studio mungkin memakai JDK 21 / Gradle 9 / SDK 36+ tanpa `android-35`. **Jangan** menaikkan `compileSdk`/AGP/Kotlin hanya agar build lokal di container lolos jika target rilis tetap GitHub Actions. Verifikasi perubahan secara statis (lihat Bagian 6) dan biarkan GitHub Actions menjadi sumber kebenaran build APK.

### Workflow GitHub Actions
- `.github/workflows/build-native-compose.yml` — Test + build debug & release untuk **kelima modul**, lalu mempublikasikan APK + `plugins.json` ke GitHub Releases.
- `.github/workflows/build-plugin-{videograb,media,health,netvnc}.yml` — Build plugin per modul.

---

## 3. Struktur Direktori Penting (`:app`)

```text
app/src/main/
├── assets/
│   ├── extensions/workbench-shield/   # WebExtension (content.js, dll.) untuk cosmetic/DOM shield
│   ├── satusehatCatalog.json          # Referensi katalog (jika dibundel)
│   └── bpjsVclaimCatalog.json
├── java/com/workkit/workbench/
│   ├── core/
│   │   ├── common/                    # Logger (AppLogger — suspend!), utilitas file/media
│   │   ├── database/                  # Room database & DAO
│   │   ├── datastore/                 # UserPreferences DataStore
│   │   ├── designsystem/
│   │   │   ├── component/             # CompactTopAppBar.kt, WorkBenchInputs.kt
│   │   │   └── theme/                 # Color.kt, Type.kt, Theme.kt
│   │   ├── di/                        # Hilt modules
│   │   ├── navigation/                # WorkBenchAppRoot.kt (NavHost)
│   │   └── network/                   # OkHttp / Retrofit / DoH
│   └── feature/
│       ├── browser/                   # SmartBrowserScreen, BrowserTabManager, AdBlockEngine, GeckoRuntimeHolder, BrowserMediaPlaybackService
│       ├── browserhome/               # BrowserHomeScreen (beranda hybrid + shortcut)
│       ├── downloads/                 # Segmented HTTP Range downloader, Torrent/Magnet parser
│       ├── imageconverter/            # Konversi batch JPG/PNG/WEBP/HEIC/PDF
│       ├── logs/                      # LogsScreen
│       ├── main/                      # Shell 4 tab & ViewModel utama
│       ├── plugins/                   # PluginManagerRepository & PluginManagerScreen (on-demand APK updater)
│       ├── queue/                     # QueueScreen
│       ├── settings/                  # SettingsScreen
│       └── tools/                     # ToolsHubScreen
└── res/                               # Strings, drawables, XML FileProvider
```

---

## 4. Invarian Teknis Kritis (Jangan Dilanggar!)

Pelanggaran pada poin berikut pernah menyebabkan regresi berat di perangkat nyata:

1. **Smart Browser / GeckoView (`SmartBrowserScreen.kt`, `WorkBenchAppRoot.kt`, `content.js`):**
   - Gunakan composable terisolasi `GeckoViewport` dengan **`GeckoView.BACKEND_TEXTURE_VIEW`** — hindari `BACKEND_SURFACE_VIEW` dengan latar `Color.TRANSPARENT` di dalam Compose `Scaffold`/`NavHost` karena memicu layar **hitam kosong** di perangkat nyata (khususnya Xiaomi/MIUI/HyperOS). Set `view.setBackgroundColor(surfaceBgColor)` dan `coverUntilFirstPaint(surfaceBgColor)` mengikuti `MaterialTheme.colorScheme.background` (atau `BLACK` saat fullscreen video).
   - Periksa sesi secara referensial (`view.session !== activeSession`) dan panggil `activeSession.setActive(true)` baik di `factory`, di dalam cabang pergantian sesi pada `update`, maupun saat `ON_RESUME`.
   - Rute `SmartBrowser` di `NavHost` (`WorkBenchAppRoot.kt`) **wajib** memakai `EnterTransition.None` / `ExitTransition.None` agar layer animasi fade tidak merusak surface `GeckoView`.
   - Di `assets/extensions/workbench-shield/content.js`, `MutationObserver` **wajib** hanya mengamati `document.body` untuk penambahan node `DIV`/`ASIDE`/`SECTION`, mengabaikan iframe kecil, memoize elemen dengan `WeakSet`, dijeda saat scroll aktif (`passive` listener), dan di-schedule lewat `requestIdleCallback` (throttle `1200ms`) agar scroll dan video tidak patah-patah. `syncShield()` juga harus lewat `scheduleOverlayScan()` (jangan memanggil `getBoundingClientRect()` sinkron saat scroll).
   - `BrowserTabManager` hanya boleh memanggil `runtimeHolder.pushShieldConfig(...)` saat pasangan `(adShieldEnabled, adBlockExceptions)` benar-benar berubah (jangan saat counter `blockedAds`/`blockedPopups` di DataStore bertambah), dan `background.js` harus mendeduplikasi `SHIELD_CONFIG` sebelum `broadcastConfig()`.
   - `updateTab()` dan `syncMediaPlaybackState()` di `BrowserTabManager` harus short-circuit bila state UI tidak berubah agar tidak memicu emisi `StateFlow` berlebih selama scroll/video.
   - Mapping list Room di `MainViewModel.uiState` wajib berjalan per-flow dengan `distinctUntilChanged().map { ... }.flowOn(Dispatchers.Default)` agar update log/download tidak merealokasi `List` `bookmarks`/`history` di main thread atau memicu recomposition `SmartBrowserScreen`.
   - `GeckoRuntimeHolder.getOrCreateRuntime()` memprioritaskan cache `@Volatile` (`updateCachedConfig`) dan `MainViewModel.updateDohConfig()` menulis YAML di `Dispatchers.IO` agar tidak memblokir main thread.
2. **Coroutine Logging (`AppLogger`):**
   - `appLogger.log(...)` adalah **`suspend fun`**. Jangan panggil langsung dari callback non-suspend; bungkus dengan `scope.launch { ... }`.
3. **Network VNC Scanner (`:plugin-netvnc/NetworkScannerEngine.kt`):**
   - `probeVncBanner()` **hanya** mengembalikan `true` bila koneksi TCP terbuka **dan** respons diawali `"RFB "` (`soTimeout = maxOf(timeoutMs, 800)`).
   - `ScanSettings.vncOnlyScan` default **`true`**: saat aktif, jangan fallback ke port umum (`80, 443, 22, 445, 8080`) atau `InetAddress.isReachable()` agar HP Android dan router tanpa VNC tidak dilaporkan sebagai false positive.
   - Jika mode non-VNC dipilih (`vncOnlyScan = false`), host tanpa banner RFB disimpan dengan `vncPort = 0` dan ditampilkan jujur sebagai `Non-VNC`.
4. **Plugin Kredensial & `FileProvider`:**
   - Sandi VNC dan secret API kesehatan disimpan di `EncryptedSharedPreferences` (Android Keystore AES-256-GCM) — **jangan** menyimpan kredensial plaintext di Room.
   - Fitur share JSON di `:plugin-health` bergantung pada `<provider>` `FileProvider` + `res/xml/file_paths.xml`.
5. **Kejujuran Nama & Import Antar-Modul:**
   - Modul `:plugin-*` adalah APK independen (tidak saling bergantung ke `:app` secara langsung). Setiap plugin memiliki file tema dan komponen input sendiri yang **seragam secara visual**.

---

## 5. Daftar Nama Komponen UI Bersama (Gunakan Nama Eksak!)

Jangan mengarang nama komponen (seperti `WorkBenchInlineInputRow`). Berikut daftar fungsi aktual di tiap modul:

| Modul | File | Komponen Eksak |
|---|---|---|
| `:app` | `core/designsystem/component/CompactTopAppBar.kt` | `CompactTopAppBar` |
| `:app` | `core/designsystem/component/WorkBenchInputs.kt` | `SettingsInlineInputRow`, `WorkBenchCompactTextField`, `WorkBenchSearchField` |
| `:plugin-netvnc` | `NetworkVncTheme.kt` | `WorkBenchModuleTopBar` (sudah diseragamkan ke bar kompak `48.dp`) |
| `:plugin-netvnc` | `NetVncComponents.kt` | `NetVncInlineInputRow`, `NetVncCompactTextField`, `NetVncSearchField` |
| `:plugin-videograb` | `VideoGrabInputs.kt` | `VideoGrabCompactTextField` |
| `:plugin-media` | `MediaInputs.kt` | `MediaCompactTextField` |
| `:plugin-health` | `HealthInputs.kt` | `HealthCompactTextField`, `HealthSearchField` |

Lihat spesifikasi warna, tipografi, ukuran input, dan aturan anti-slop lengkap di [DESIGN.md](./DESIGN.md).

---

## 6. Standar Verifikasi

### A. Verifikasi di GitHub Actions / Lokal (JDK 17 + Android SDK 35 + Python 3.11)
```bash
gradle :app:testDebugUnitTest :plugin-videograb:testDebugUnitTest :plugin-health:testDebugUnitTest :plugin-media:testDebugUnitTest :plugin-netvnc:testDebugUnitTest --no-daemon
gradle :app:assembleDebug :app:assembleRelease :plugin-videograb:assembleDebug :plugin-videograb:assembleRelease :plugin-health:assembleDebug :plugin-health:assembleRelease :plugin-media:assembleDebug :plugin-media:assembleRelease :plugin-netvnc:assembleDebug :plugin-netvnc:assembleRelease --no-daemon
```

### B. Checklist Verifikasi Statis (bila tidak ada SDK 35 di container)
- Pastikan **0 penggunaan kode `OutlinedTextField`** di `:app` dan semua `:plugin-*`:
  `grep -rn "OutlinedTextField" app/src/main plugin-netvnc/src/main plugin-videograb/src/main plugin-media/src/main plugin-health/src/main`
- Pastikan tidak ada `IconButton` yang di-override `.size(< 48.dp)` (ukuran kecil hanya pada `Icon` di dalamnya).
- Pastikan tidak ada badge/teks hardcoded `< 11.sp` (`10.sp` / `9.sp`) di layar yang disentuh.
- Periksa sintaks ekstensi JS jika diubah: `node --check app/src/main/assets/extensions/workbench-shield/content.js`.
- Pastikan keseimbangan kurung/delimiter Kotlin (`{}`, `()`, `[]`) pada semua file yang diedit dan semua simbol import benar-benar ada (mis. `FontFamily`, `SettingsInlineInputRow`).
