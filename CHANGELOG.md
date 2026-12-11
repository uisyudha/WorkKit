# Changelog

All notable changes to **WorkKit / WorkBench** are documented in this file.

## [1.0.1] - 2026-12-11

### Fixed
- **APK In-Place Update Conflict & Versioning Control**:
  - Added automatic monotonic Android `versionCode` (calculated from semantic version + GitHub Actions `run_number`) and `versionName` (`<version>+<run_number>`) patching on `android/app/build.gradle` during every CI build.
  - Added persistent APK signing across GitHub Actions runs (restoring/persisting `.github/signing/debug.keystore`, or using optional `ANDROID_KEYSTORE_BASE64` secret), eliminating signing certificate mismatches that previously forced uninstalling the previous APK before installing an update.
- **In-App Version Display**: Injected `VITE_APP_VERSION` and `VITE_APP_BUILD` at build time and surfaced the current version/build in the Settings modal.
- **Android Back Button & Edge-Swipe Navigation**: Integrated `@capacitor/app` `backButton` listener, set `android:enableOnBackInvokedCallback="false"` in `AndroidManifest.xml` for Android 14–16 compatibility, added browser `history.pushState`/`popstate` sync, and added an in-app left-edge swipe-back gesture (without triggering on cancelled touches) so swiping from left to right returns cleanly to the previous screen instead of exiting the app.
- **VideoGrab Clipboard & JSON Guard**: Removed the sample `flower.mp4` link from VideoGrab completely so only real clipboard content is pasted, and added strict HTML-vs-JSON response checking (`readJsonSafely`) across all endpoints.
- **VideoGrab Inspect-First Flow (Quality & File Size Picker)**: Updated `VideoGrabView` and Python `inspect_url` so pasting or checking a URL inspects available video resolutions (`1080p`, `720p`, `480p`, `360p`) and audio streams (`M4A`/`MP3`/`WEBM`) along with exact or estimated file sizes before the user picks which format to download.
- **True Background Download Execution & Resume Sync (`WorkKitForegroundService`)**: Moved Chaquopy `yt-dlp` download execution, `PowerManager.PARTIAL_WAKE_LOCK`, and `WifiManager.WifiLock` directly into `WorkKitForegroundService`, switched progress updates to direct `NotificationManager.notify(...)` calls (eliminating Android 12+ background `startForegroundService` stalls), added `WebView.setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false)`, and added `appStateChange` resume sync via `getDownloadTaskState`.
- **VideoGrab On-Device Chaquopy `yt-dlp` Extractor, YouTube MP4 403 Fix & Native `MediaMuxer`**: Embedded Python 3.11 + `yt-dlp` + `pycryptodomex` via Chaquopy 17.2.0 and a native Capacitor bridge (`WorkKitNativePlugin`) inside the Android APK. Isolated each YouTube player client (`web_safari`, `android_vr`, `tv_simply`, `web_embedded`, `mediaconnect`, `ios`, `tv`, `android`, `mweb`) without range chunking, added separate DASH `avc1` video + `m4a` audio extraction merged on-device via Android `MediaExtractor`/`MediaMuxer`, and added multi-candidate native `HttpURLConnection` probing so YouTube MP4 downloads recover automatically instead of aborting on the first 403 URL.
- **Background Foreground Service & Live Notification (`WorkKitForegroundService`)**: Added an Android `dataSync` Foreground Service with partial WakeLock, `POST_NOTIFICATIONS` permission handling on Android 13+, WebView timer retention when minimized, and background `setTimeout` frame scheduling in `media.ts` so both VideoGrab downloads and Video Compressor / Video Editor conversions keep running in the background with live progress and completion notifications.
- **Public Storage Output (`Movies/WorkKit` & `Music/WorkKit`) via Android MediaStore**: Added chunked native MediaStore writing (`beginSaveMedia`/`appendSaveMediaChunk`/`finishSaveMedia` and `saveToPublicMediaStore`) so VideoGrab, Video Compressor, and Video Editor automatically create and save files directly into the configured public Android folders (`Movies/WorkKit`, `Music/WorkKit`, or `Downloads/WorkKit`) visible in File Manager.
- **Native File Manager Picker (`ACTION_OPEN_DOCUMENT`)**: Separated **Pick from Files** from **Pick from Gallery** in Video Compressor and Video Editor, wiring **Pick from Files** to Android's native `Intent.ACTION_OPEN_DOCUMENT` File Manager instead of forcing Google Photos Picker.
- **Standard Seekable MP4 Output for Video Compressor & Video Editor (`Media3 Transformer`)**: Replaced unseekable browser WebM `MediaRecorder` encoding on Android with hardware-accelerated **AndroidX Media3 Transformer** (`H.264 + AAC` inside `.mp4`) running inside `WorkKitForegroundService`, preserving audio, proper duration metadata, and full minute/second seeking across Compressor, Trim, and Merge exports (while prioritizing `video/mp4` on web preview fallback).
- **Unified Video Editor (Simultaneous Trim + Merge)**: Removed the split `Trim` vs `Merge` tab limitation so every clip in the timeline sequence can be independently trimmed, reordered, duplicated (to cut multiple segments from the same video), previewed, and merged together in a single MP4 export.

## [1.0.0] - 2026-12-11

### Added
- **WorkBench Home & Navigation**: 2-column modular utility grid (`VideoGrab`, `Video Compressor`, `Video Editor`, `BPJS & SATUSEHAT`), compact recent task status card, and bottom navigation tabs (`Tools`, `Queue`, `Logs`).
- **VideoGrab**: URL media inspector and downloader with `Video (MP4)` / `Audio Only (MP3)` format selector, quality chips, download progress tracking, and server-side stream proxy (`/api/videograb/inspect`, `/api/videograb/proxy`).
- **Video Compressor**: Local browser-based video encoder using Canvas & `MediaRecorder` with thumbnail preview, `Quality-Preserving Optimization` toggle, and estimated output size reduction.
- **Video Editor**: `16:9` video preview player with `Trim` and `Merge Clips` modes, interactive timeline with draggable start/end handles, frame thumbnails, and multi-clip merge export.
- **API Explorer (BPJS & SATUSEHAT)**: `Sandbox` / `Production` environment switcher, provider tabs (`BPJS`, `SATUSEHAT`, `Custom Endpoint`), automatic UTC timestamp + HMAC-SHA256 signature generation, AES-256-CBC & LZ-String response decryption, and JSON viewer with one-tap copy.
- **Settings Modal**: Persistent `localStorage` configuration for output directory labels and BPJS / SatuSehat credentials.
- **Android APK CI Workflow**: Added `.github/workflows/build-apk.yml`, `capacitor.config.json`, and `.gitignore` to automatically build `dist/`, wrap it with Capacitor Android, compile `releases/WorkBench-debug.apk` via Gradle, upload it as an Actions artifact, commit the APK to `releases/WorkBench-debug.apk` (`[skip ci]`), and publish it directly to **GitHub Releases** (`latest` on branch push/manual run, or versioned release on `v*` tag push).

### Changed
- **Google Stitch Design System**: Migrated all 5 screens to the Google Stitch WorkBench layout, spacing tokens, `Inter` + `JetBrains Mono` typography, and `Material Symbols Outlined` icons.
- **Theme Default**: Set **Light Mode** as the default theme with persistent Light/Dark switching in `localStorage`.

### Fixed
- **VideoGrab Paste & Standalone APK Mode**: Added native `@capacitor/clipboard` integration for the Paste button, removed the fallback that overwrote failed clipboard reads with the sample `flower.mp4` URL, and added safe `content-type` checks plus client-side fallback inspection/downloading so `Download to Device` never throws `Unexpected token '<', "<!doctype "... is not valid JSON` inside standalone Capacitor APK builds.
- **API Explorer Standalone Decryption**: Added safe proxy fallback and browser Web Crypto AES-256-CBC decryption in `HealthApiView.tsx` plus an optional Backend Proxy URL setting.
- **GitHub Actions APK Pipeline**: Upgraded workflow actions to Node.js 24 native releases (`actions/checkout@v5`, `actions/setup-node@v5` with **Node 24** for Capacitor v9, `actions/setup-java@v5`, `android-actions/setup-android@v4`, `actions/upload-artifact@v6`, `softprops/action-gh-release@v3`), bumped JDK to **Java 21** for Capacitor Android compatibility, and added `--no-daemon` to Gradle to eliminate orphan background processes.
- **Vite HMR WebSocket Error**: Added a WebSocket-free `/@vite/client` development middleware shim and disabled HMR WebSocket connections (`hmr: false`) to prevent `@vite/client` connection errors in proxied preview environments.
- **TypeScript Strict Typing**: Fixed `Record<string, string>` return typing in `HealthApiView.tsx`.
