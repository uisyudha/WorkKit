# WorkBench Native Android Migration — Phase 1 Source Code Audit

> **Status**: Phase 1 Audit Complete & Phase 2 Foundation Scaffolded (`native-android-compose/`).
> **Preservation Policy**: The existing React 19 + Capacitor 9 + Java/Chaquopy codebase (`src/`, `native-android/`, `server.ts`) is **100% intact** and has NOT been deleted or modified.

---

## 1. Existing Project Architecture

| Layer | Technology | Location | Lines of Code |
|---|---|---|---|
| Web UI & State | React 19, TypeScript 5.7, Vite 6, Tailwind CSS 4 | `src/App.tsx`, `src/components/*` | ~22,800 |
| Utilities & Engines | `@ghostery/adblocker`, `heic-to`, `jspdf`, `lz-string`, Web Workers | `src/utils/*`, `src/data/*` | ~7,900 |
| Dev/Preview Backend | Express 4 (`tsx server.ts`), RFC 8484 DoH test, BPJS decrypt, proxies | `server.ts` | 1,491 |
| Native Android Bridge | Capacitor 9 Java plugin, WebView Smart Browser, DoH resolver/proxy, FGS, Media3 + FFmpegKit | `native-android/java/com/workkit/workbench/*` | ~13,901 |
| Native Python Engine | Chaquopy Python 3.11 + `yt-dlp` / `yt-dlp-ejs` | `native-android/python/*` | ~1,718 |
| CI/CD APK Build | GitHub Actions (`ubuntu-latest`), Java 21, Node 24, Python 3.11, Gradle patcher | `.github/workflows/build-apk.yml`, `.github/scripts/*` | — |

**Key Environment Constraint**: The AI Studio preview container has Node.js/TypeScript/Vite only (no JDK, Android SDK, or Gradle). Native Android APK compilation and unit/instrumentation tests must run on a local Android Studio machine or via GitHub Actions.

---

## 2. Complete Feature Inventory (7 Tools + Core Shell)

| Module (`ToolId`) | Existing Implementation | Key Capabilities to Preserve |
|---|---|---|
| **Browser Home** (`homeTab = 'browser'`) | `BrowserHomeView.tsx`, `DashboardGrid.tsx`, `quickAccess.ts` | Search/URL bar *(NO voice/mic button in native rewrite)*, Quick Access shortcuts (`Google`, `YouTube`, `Wikipedia`, `Portal JKN`, custom), Recent history, Active tasks/downloads summary, Quick tool cards |
| **Smart Browser** (`smart-browser`) | `SmartBrowserView.tsx`, `WorkKitSmartBrowser.java`, `adShield.ts`, `filterListManager.ts`, `filterWorker.ts`, `popupClassifier.ts`, `smartAdScoring.ts`, `domShieldScriptBuilder.ts`, `websiteCompatibilityDiagnostics.ts` | Multi-tab, private/incognito mode (auto DuckDuckGo search), bookmarks/history, ad blocking (5 filter lists: EasyList, EasyPrivacy, AdGuard Base, AdGuard Tracking, Peter Lowe), atomic `.tmp` filter updates, background parsing, popup/redirect protection, duplicate-tab protection, Cloudflare Turnstile compatibility diagnostics, video sniffer, desktop mode, cookie manager, YouTube inline & PiP playback, browser-scoped DoH |
| **VideoGrab** (`videograb`) | `VideoGrabView.tsx`, `native-android/python/videograb_extractor.py`, `WorkKitWebExtractor.java` | URL input/validation, YouTube/social/direct media inspection, format selection (`mp4`, `mp3-192`, `mp3-320`, `original`), quality selection, Chaquopy `yt-dlp` extraction, progress/history, integration with Download Manager & Queue |
| **Video Compressor** (`compressor`) | `CompressorView.tsx`, `media.ts`, Media3 Transformer, FFmpegKit GPL | File picker (gallery/files), metadata preview, resolution (`original`/`720`/`480`/`360`), preset (`balanced`/`compact`/`ultra`/`custom`), custom target MB, codec (`hevc`/`h264`), speed mode (`fast`/`balanced`/`quality`), background progress, cancel, gallery save |
| **Video Editor** (`editor`) | `EditorView.tsx`, `media.ts`, Media3 Transformer, FFmpegKit GPL | Multi-clip timeline, trim start/end, frame thumbnails, merge, resolution (`original`/`1080`/`720`/`480`/`360`/`custom`), bitrate mode (`auto`/`target-size`/`custom-bitrate`), codec (`hevc`/`h264`), speed mode (`fast`/`balanced`/`quality`/`copy`), export progress, cancel |
| **Image Converter** (`image-converter`) *(discovered in source)* | `ImageConverterView.tsx`, `imageConverter.ts`, `heic-to`, `jspdf` | Batch image conversion, HEIC/HEIF decode, PDF export, output format/quality controls, native file/gallery pick & save |
| **Health API Client** (`health-api`) | `HealthApiView.tsx`, `SatuSehatExplorer.tsx`, `BpjsVclaimExplorer.tsx`, `FhirFriendlyViewer.tsx`, `BpjsFriendlyViewer.tsx`, `JsonPrettyViewer.tsx`, `FhirResourceSheet.tsx`, `BpjsVclaimSheet.tsx` | **SATUSEHAT FHIR R4**: 193 operations across 35 resources (`staging` & `production`), OAuth2 token handling, session template variables, friendly FHIR viewer. **BPJS VClaim**: 87 endpoints across 8 modules (`peserta`, `sep`, `rujukan`, `rencana-kontrol`, `monitoring`, `lpk`, `prb`, `referensi`), `dev` & `production`, HMAC signature + AES-256-CBC decryption |
| **Download Manager** (`download-manager`) | `DownloadManagerView.tsx`, `downloadEngine.ts`, `torrentParser.ts`, `WorkKitForegroundService.java` | Multi-thread/concurrent downloads (1–6), pause/resume, HTTP Range support, Wi-Fi-only guard, destination directory selection, notifications, download history, **Torrent/Magnet metadata inspection** (`bencode` parser, file list, trackers, webSeeds) |
| **YouTube Mini Player** | `YouTubeMiniPlayer.tsx`, `WorkKitForegroundService.java`, `MainActivity.java` | Inline / PiP / island playback state, playlist queue, current position, MediaPlayback foreground service |
| **Queue & Logs** (`homeTab = 'queue' | 'logs'`) | `App.tsx`, `DashboardGrid.tsx` | Unified active downloads + media tasks queue, structured logs with timestamp/module/level/message, filtering & clearing |
| **Settings** | `SettingsModal.tsx`, `storage.ts`, `dohSettings.ts` | Light/Dark theme, output dirs, gallery auto-register, BPJS dev/prod credentials, SATUSEHAT staging/prod credentials, Search engine, DoH provider (`cloudflare`/`google`/`adguard`/`custom`), Download settings |

---

## 3. Dependency Inventory (Current vs Target Native)

### Current JS/Node (`package.json`)
- `@capacitor/core` `^9.1.1`, `@capacitor/app` `^9`, `@capacitor/clipboard` `^9.0.2`, `@capacitor/filesystem` `^9.0.0`, `@capacitor/share` `^9.0.2`
- `@ghostery/adblocker` `^2.20.3`
- `express` `^4.21.2`
- `heic-to` `^1.6.7`
- `jspdf` `^4.2.1`
- `lucide-react` `^0.475.0`
- `lz-string` `^1.5.0`
- `react` `^19.0.0`, `react-dom` `^19.0.0`

### Current Android Gradle (`patch-android-gradle.mjs`)
- `androidx.media3:media3-transformer:1.5.1`
- `androidx.media3:media3-effect:1.5.1`
- `androidx.media3:media3-common:1.5.1`
- `dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.9`
- `androidx.javascriptengine:javascriptengine:1.0.0`
- `androidx.webkit:webkit:1.12.1` *(replaced by GeckoView in native rewrite)*
- `com.chaquo.python:gradle:17.2.0` (`python 3.11`: `certifi`, `requests`, `urllib3`, `websockets`, `pycryptodomex`, `yt-dlp`, `yt-dlp-ejs`)

### Target Native Stack (`native-android-compose/gradle/libs.versions.toml`)
- Kotlin `2.0.21`, AGP `8.7.3`, KSP `2.0.21-1.0.28`
- Compose BOM `2024.12.01`, Material 3, Activity Compose `1.9.3`, Lifecycle `2.8.7`, Navigation Compose `2.8.5`
- Hilt `2.52`, Hilt Navigation Compose `1.2.0`
- Room `2.6.1`, DataStore Preferences `1.1.1`, Security Crypto `1.1.0-alpha06`
- OkHttp `4.12.0`, Retrofit `2.11.0`, Kotlinx Serialization `1.7.3`, Coroutines `1.9.0`
- Media3 `1.5.1` (`exoplayer`, `session`, `transformer`, `effect`, `common`)
- WorkManager `2.10.0`
- Mozilla GeckoView (`org.mozilla.geckoview:geckoview:134.0.20250113121357` — verify latest stable on Mozilla Maven during CI)
- Testing: JUnit `4.13.2`, MockK `1.13.13`, Coroutines Test `1.9.0`, Compose UI Test

---

## 4. API Endpoint Inventory

### Internal Express Preview Endpoints (`server.ts`)
- `POST /api/videograb/inspect`
- `GET /api/videograb/proxy`
- `POST /api/health/proxy`
- `POST /api/health/decrypt-bpjs` (AES-256-CBC using SHA-256 key seed `${consId}${secretKey}${timestamp}`, IV = first 16 bytes)
- `GET /api/browser/filter-list`
- `POST /api/browser/doh-test` (RFC 8484 wire query)
- `GET /api/browser/fetch`
- `GET /api/browser/asset`
- `POST /api/browser/youtube-info`
- `POST /api/downloads/probe`
- `GET /api/downloads/chunk`
- `POST /api/downloads/torrent/inspect`

### External Health APIs (Called directly from device via OkHttp/Retrofit in native app)
- **BPJS VClaim Dev**: `https://apijkn-dev.bpjs-kesehatan.go.id/vclaim-rest-dev`
- **BPJS VClaim Prod**: `https://apijkn.bpjs-kesehatan.go.id/vclaim-rest`
- **BPJS Modules (87 endpoints total)**: `peserta`, `sep`, `rujukan`, `rencana-kontrol`, `monitoring`, `lpk`, `prb`, `referensi`
- **SATUSEHAT Staging**: `https://api-satusehat-stg.dto.kemkes.go.id/fhir-r4/v1` (Auth: `/oauth2/v1`)
- **SATUSEHAT Prod**: `https://api-satusehat.kemkes.go.id/fhir-r4/v1` (Auth: `/oauth2/v1`)
- **SATUSEHAT Catalog**: 193 operations across 35 FHIR R4 resources (`src/data/satusehatCatalog.json`)

### AdBlock Filter List Sources (`builtinFilterRules.ts`)
- EasyList: `https://easylist.to/easylist/easylist.txt`
- EasyPrivacy: `https://easylist.to/easylist/easyprivacy.txt`
- AdGuard Base: `https://filters.adtidy.org/extension/ublock/filters/2.txt`
- AdGuard Tracking: `https://filters.adtidy.org/extension/ublock/filters/3.txt`
- Peter Lowe: *(see `src/utils/builtinFilterRules.ts`)*

### DoH Resolver Presets (`dohSettings.ts`)
- Cloudflare: `https://cloudflare-dns.com/dns-query` (`1.1.1.1`, `1.0.0.1`)
- Google: `https://dns.google/dns-query` (`8.8.8.8`, `8.8.4.4`)
- AdGuard DNS: `https://dns.adguard-dns.com/dns-query` (`94.140.14.14`, `94.140.15.15`)
- Custom HTTPS URL (validated strictly as public `https://` with no credentials)

---

## 5. State & Data Inventory (Migration Map)

| Legacy `localStorage` Key | Contents | Native Target |
|---|---|---|
| `workkit_theme` | `'light' | 'dark'` | DataStore `dark_theme` |
| `workkit_settings_v1` | Output dirs, gallery flag, BPJS & SATUSEHAT env configs | DataStore (non-secret) + EncryptedSharedPreferences (secrets/tokens) |
| `workkit_dl_settings_v1` | `maxConcurrent`, `wifiOnly`, `targetDir` | DataStore |
| `workkit_dl_queue_v1` | Up to 60 `DownloadManagerItem` records | Room `downloads` table |
| `workkit_quick_access_shortcuts_v1` | User shortcuts | Room `quick_access` table |
| `workkit_smart_browser_history_v1` | Browser history entries | Room `browser_history` table |
| `workkit_smart_browser_privacy_v1` | Privacy mode (`'1' | '0'`) | DataStore `privacy_mode` |
| `workkit_smart_browser_search_engine_v1` | `google | duckduckgo | bing | brave` | DataStore `search_engine` |
| `workkit_smart_browser_doh_v1` | `enabled`, `provider`, `customUrl` | DataStore `doh_*` |
| `workkit_smart_browser_protection_v1` | Popup/duplicate/Cloudflare/privacy cleanup settings | DataStore |
| `workkit_adblock_settings_v1` | AdBlock engine flags + `perSiteExceptions` | DataStore + Room |
| `workkit_adblock_filter_meta_v1` | Metadata for 5 filter lists + IndexedDB rule cache | DataStore + Atomic file store (`filesDir/adblock/*.tmp`) |
| `workkit_satusehat_vars_v1` | FHIR session template variables | DataStore / Room |

---

## 6. Native Bridge Inventory (`WorkKitNativePlugin.java`)

- **VideoGrab / Extraction**: `hasNativeExtractor`, `inspectMedia`, `downloadMedia`, `cancelTask`, `getDownloadTaskState`
- **Background & Media**: `startBackgroundTask`, `updateBackgroundTask`, `finishBackgroundTask`, `beginSaveMedia`, `appendSaveMediaChunk`, `finishSaveMedia`, `finishStageMedia`, `transformMedia`, `pickFromFiles`, `pickFromGallery`, `probeVideoMetadata`
- **Smart Browser**: `openSmartBrowser`, `openEmbeddedBrowser`, `switchEmbeddedTab`, `closeEmbeddedTab`, `closePrivateSession`, `navigateEmbeddedBrowser`, `exitEmbeddedFullscreen`, `embeddedBrowserBack`, `embeddedBrowserForward`, `embeddedBrowserReload`, `setEmbeddedBrowserVisible`, `setEmbeddedBrowserAdShield`, `setEmbeddedDesktopMode`, `setEmbeddedPrivacyMode`, `setEmbeddedBrowserConfig`, `syncAdBlockRules`, `clearAdBlockRuntimeState`, `getBrowserDiagnostics`, `getBrowserCookies`, `clearBrowserCookies`, `clearBrowserSiteData`, `closeEmbeddedBrowser`
- **Media Playback / PiP**: `enterPictureInPicture`, `setMediaPlaybackState`, `stopMediaPlaybackService`
- **DoH**: `setDohConfig`, `getDohStatus`, `resolveDoh`, `testDohConnection`
- **HTTP Bypass**: `httpRequest` (direct native OkHttp/HttpURLConnection without CORS)

---

## 7. Feature Dependency Map

```text
WorkBenchApp (Hilt + Room + DataStore + AppLogger)
 ├── MainActivity (Edge-to-edge, PiP, Double-back exit, Theme)
 ├── WorkBenchNavHost (Bottom Nav: Browser | Tools | Queue | Logs)
 │    ├── BrowserHome  ──► QuickAccessDao, BrowserHistoryDao, DownloadDao, MediaTaskDao
 │    ├── ToolsHub     ──► Dynamic module availability & counts
 │    ├── Queue        ──► DownloadDao + MediaTaskDao (WorkManager observers)
 │    ├── Logs         ──► LogEntryDao (filter/clear)
 │    ├── Settings     ──► UserPreferencesDataStore + EncryptedPreferences
 │    ├── SmartBrowser ──► GeckoRuntime/GeckoSession + AdBlockEngine + DohResolver (Phase 4 & 6)
 │    ├── VideoGrab    ──► Chaquopy yt-dlp / Native extractor + DownloadRepository (Phase 5)
 │    ├── Compressor   ──► Media3 Transformer / FFmpegKit + WorkManager (Phase 5)
 │    ├── Editor       ──► Media3 Transformer / FFmpegKit + WorkManager (Phase 5)
 │    ├── ImageConv    ──► Android Bitmap/ImageDecoder/Heif + PdfDocument (Phase 5)
 │    ├── HealthApi    ──► OkHttp/Retrofit + SATUSEHAT/BPJS catalogs + AES-256-CBC (Phase 5)
 │    └── Downloads    ──► WorkManager + OkHttp Range streaming + ForegroundService (Phase 5)
```

---

## 8. Migration Risk Assessment

| Risk | Severity | Mitigation |
|---|---|---|
| **GeckoView + Browser-Scoped DoH** | High | Unlike Chromium WebView (`ProxyController`), GeckoView uses Gecko/Necko networking. Investigate `GeckoRuntimeSettings` / built-in WebExtension / `network.trr.*` prefs (`trr.mode = 2` fallback / `3` strict, `trr.uri`, `trr.bootstrapAddr`) in Phase 6 and test DNS leak prevention on a physical device. Also note DoH alone cannot bypass Layer-2 ISP TLS SNI/DPI packet drops. |
| **APK Size & Build Time (GeckoView + Chaquopy + FFmpegKit)** | High | Split ABIs (`arm64-v8a` / `armeabi-v7a`) and verify ProGuard/packaging `libc++_shared.so` pickFirsts. |
| **AdBlock Filter Performance (`@ghostery/adblocker` replacement)** | Medium | Replace JS `@ghostery/adblocker` with native Kotlin domain/rule matcher using immutable snapshot swap + atomic `.tmp` write on `Dispatchers.IO` (no UI thread stalls) + optional GeckoView WebExtension request interception. |
| **Legacy Data Migration** | Medium | App ID `com.workkit.workbench` must stay identical and signing keystore must match for in-place upgrade; `LegacyWebStorageMigrator` imports old Capacitor SharedPreferences/WebView data once. |
| **Android Build Verification Gap** | Medium | Preview environment lacks Android SDK/Gradle; every phase compiles via GitHub Actions workflow. |
| **BPJS AES-256-CBC + LZ-String Decompression** | Low | Pure Kotlin implementation using `javax.crypto.Cipher` + native LZString decoder port (must match `server.ts` `/api/health/decrypt-bpjs`). |
