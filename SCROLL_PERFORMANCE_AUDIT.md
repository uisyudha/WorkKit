# SCROLL_PERFORMANCE_AUDIT.md — Smart Browser (GeckoView + Compose)

Laporan audit dan optimasi performa scrolling berbasis temuan kode aktual pada modul `:app` (**WorkKit / WorkBench**), dengan mempertahankan **GeckoView (`BACKEND_TEXTURE_VIEW`)**, Kotlin, Jetpack Compose, AdShield, popup protection, DoH, dan background media playback.

> **Catatan Kejujuran Verifikasi:** Container AI Studio ini tidak memiliki Android SDK 35, emulator, ADB, Perfetto, maupun Android Performance Profiler. Oleh karena itu, **tidak ada klaim angka FPS/frame time hasil pengukuran perangkat nyata**. Optimasi di bawah difokuskan pada akar masalah nyata yang ditemukan lewat audit statis kode sumber dan perlu diverifikasi di perangkat nyata setelah build APK lewat GitHub Actions.

---

## 1. Penyebab Utama Stuttering / Jank yang Ditemukan

1. **Badai IPC `SHIELD_CONFIG` + Forced Reflow JS saat scroll (Kritis)**
   - Saat pengguna menggulir halaman yang memuat iklan/tracker lazy-load, `onLoadRequest` memanggil `preferencesDataStore.incrementBlockedAds()`.
   - Perubahan counter tersebut membuat `preferencesDataStore.preferences` memancarkan `UserPreferences` baru.
   - Collector di `BrowserTabManager` sebelumnya selalu memanggil `runtimeHolder.pushShieldConfig(...)` tanpa memeriksa apakah `(adShieldEnabled, adBlockExceptions)` berubah.
   - `background.js` langsung memanggil `browser.tabs.query({})` dan mem-broadcast `SHIELD_CONFIG` ke semua tab terbuka.
   - `content.js` di setiap tab menjalankan `syncShield()` → `hideAggressiveOverlays()` (`querySelectorAll` + `getBoundingClientRect()` forced reflow) secara sinkron di tengah scroll.

2. **Re-mapping & alokasi `List` di main thread pada `MainViewModel.uiState` (Tinggi)**
   - `combine` 11 `Flow` sebelumnya menjalankan `.map { ... }` untuk seluruh 7 tabel Room (termasuk 250 log dan 100 riwayat) pada `Dispatchers.Main` setiap kali **satu** tabel berubah (misalnya `appLogger.log` saat memblokir iklan atau update progres download).
   - Alokasi `ArrayList` baru untuk `bookmarks` dan `history` membuat referensi tidak stabil sehingga Compose Strong Skipping gagal melewati recomposition `SmartBrowserScreen` saat scroll.

3. **Emisi `StateFlow` berlebih di `BrowserTabManager` (Sedang–Tinggi)**
   - `updateTab()` selalu membuat salinan `tabs.map { ... }` dan memancarkan `BrowserTabsSnapshot` baru walau tidak ada field yang berubah (`canGoBack`, `canGoForward`, `url`, `title`).
   - `syncMediaPlaybackState()` selalu memanggil `_state.update` tiap ~1–1,5 detik selama video diputar meski `isMediaPlaying` dan `miniPlayer.isPlaying` sudah sama.
   - `onLocationChange()` memicu penulisan Room riwayat berulang untuk URL yang sama pada tab yang sama.

4. **I/O & `runBlocking` pada main thread saat inisialisasi/ubah DoH (Sedang)**
   - `GeckoRuntimeHolder.getOrCreateRuntime()` selalu memanggil `runBlocking { preferencesDataStore.preferences.first() }` di dalam `synchronized(this)`.
   - `MainViewModel.updateDohConfig()` memanggil `persistDohConfigForNextRuntime()` (penulisan file YAML sinkron + rename) di `viewModelScope` (`Dispatchers.Main.immediate`).

5. **Pencarian list berulang saat recomposition `SmartBrowserScreen` (Rendah–Sedang)**
   - `isSiteWhitelisted` dan `isBookmarked` dievaluasi ulang pada setiap recomposition tanpa `remember(...)`.
   - `content.js` memanggil `document.querySelector(".html5-video-player, #movie_player")` setiap 400ms pada situs YouTube tanpa caching referensi elemen.

---

## 2. File yang Diubah & Alasan Perubahan

| File | Perubahan | Alasan Teknis |
|---|---|---|
| `app/src/main/java/com/workkit/workbench/feature/browser/BrowserTabManager.kt` | Guard `lastPushedShieldConfig` & `domShieldInstalled`; deduplikasi `lastRecordedHistoryUrlByTab` (+ cleanup di `closeTab`); short-circuit `updateTab()`, `onCanGoBack`, `onCanGoForward`, `onLocationChange`, `onTitleChange`, dan `syncMediaPlaybackState()`. | Memutus feedback loop IPC `blockedAds → DataStore → WebExtension → DOM reflow`, mengurangi emisi `StateFlow` & penulisan Room tak perlu saat scroll dan playback video. |
| `app/src/main/java/com/workkit/workbench/feature/main/MainViewModel.kt` | Mapping per-flow dengan `distinctUntilChanged().map { ... }.flowOn(Dispatchers.Default)` dan pindah `persistDohConfigForNextRuntime()` ke `Dispatchers.IO`. | Menghilangkan kerja CPU & alokasi list di UI thread serta menjaga stabilitas referensi `bookmarks`/`history` bagi Compose. |
| `app/src/main/java/com/workkit/workbench/feature/browser/GeckoRuntimeHolder.kt` | Cache `@Volatile` lewat `updateCachedConfig(...)` agar `getOrCreateRuntime()` tidak memblokir main thread dengan `runBlocking` bila config sudah tersedia. | Mengurangi stall UI thread saat membuka tab pertama. |
| `app/src/main/java/com/workkit/workbench/feature/browser/SmartBrowserScreen.kt` | Bungkus `isSiteWhitelisted` dan `isBookmarked` dengan `remember(...)`. `GeckoViewport` tetap memakai `BACKEND_TEXTURE_VIEW` terisolasi tanpa diubah ke `BACKEND_SURFACE_VIEW`. | Mengurangi scan list saat toolbar/progress berubah sambil menjaga stabilitas rendering MIUI/HyperOS. |
| `app/src/main/assets/extensions/workbench-shield/background.js` | Deduplikasi `SHIELD_CONFIG` sebelum `broadcastConfig()`. | Mencegah broadcast pesan WebExtension berulang ke seluruh tab saat konfigurasi tidak berubah. |
| `app/src/main/assets/extensions/workbench-shield/content.js` | Ubah `syncShield()` agar selalu memakai `scheduleOverlayScan()` (idle + scroll pause) dan cache `cachedYtPlayer` untuk guard iklan YouTube. | Menghilangkan forced reflow sinkron saat scroll aktif dan memangkas query DOM berulang di YouTube/YouTube Music. |
| `AGENTS.md` | Tambahkan invarian performa scrolling & IPC di Bagian 4. | Mencegah regresi oleh kontributor/agent berikutnya. |

---

## 3. Audit Aspek Arsitektur yang Dipertahankan

- **Backend GeckoView:** Tetap `GeckoView.BACKEND_TEXTURE_VIEW` (tidak dikembalikan ke `BACKEND_SURFACE_VIEW` agar tidak memicu layar hitam pada perangkat MIUI/HyperOS).
- **Integrasi Compose:** `GeckoViewport` terisolasi dalam `AndroidView` tanpa modifier `clickable`/`pointerInput`/`verticalScroll`/`nestedScroll`/`graphicsLayer` di atas viewport, sehingga input touch & momentum APZ (Async Pan/Zoom) diteruskan langsung ke GeckoView.
- **Transisi Navigasi:** Rute `SmartBrowser` tetap memakai `EnterTransition.None` / `ExitTransition.None`.
- **Dependency & Toolchain:** Tidak ada dependency baru dan tidak ada perubahan versi AGP/Kotlin/SDK/signing.
- **Refresh Rate (60/90/120 Hz):** Tidak dilakukan pemaksaan `preferredDisplayModeId` yang berisiko merusak adaptive refresh rate / baterai; kelancaran 90/120 Hz mengandalkan pengurangan beban frame main thread dan WebExtension.

---

## 4. Status Pengujian & Verifikasi

### Sudah Dilakukan (Statis di Container AI Studio)
- Validasi sintaks JavaScript: `node --check` pada `background.js` dan `content.js`.
- Validasi keseimbangan delimiter Kotlin (`{}`, `()`, `[]`) pada semua file `.kt` yang diubah.
- Validasi invarian kode: `BACKEND_TEXTURE_VIEW` tetap aktif, 0 `OutlinedTextField`, tidak ada `BACKEND_SURFACE_VIEW` yang kembali muncul.

### Belum Dapat Dilakukan di Container (Perlu Uji Perangkat Nyata setelah Build CI)
Karena tidak ada SDK 35, emulator, ADB, atau Profiler/Perfetto di container, 7 skenario berikut **belum terukur** secara runtime:
1. Scroll halaman web sederhana.
2. Scroll halaman panjang dengan banyak gambar.
3. Scroll halaman berat dengan JavaScript.
4. Scroll saat video sedang diputar (termasuk `music.youtube.com` / `youtube.com`).
5. Scroll ketika address bar berubah posisi / omnibox dibuka-tutup.
6. Scroll ketika berpindah tab.
7. Scroll pada halaman dengan nested scrolling (`overflow: auto` / iframe).

**Rekomendasi verifikasi lanjutan di perangkat nyata:**
- Build release/debug APK via GitHub Actions.
- Rekam trace dengan **Perfetto** atau **FrameMetrics** / **Android Studio Profiler** saat melakukan 7 skenario di atas, pantau *missed frames / janky frames*, durasi `Choreographer#doFrame`, alokasi GC, dan bandingkan `BACKEND_TEXTURE_VIEW` pada perangkat target (termasuk 90/120 Hz).

---

## 5. Perbaikan Concurrency, Sinkronisasi State & Lifecycle (P0–P2)

Tindak lanjut dari code review akhir atas 5 isu terkonfirmasi (tanpa mengubah `BACKEND_TEXTURE_VIEW`, signing, atau dependensi):

| Prioritas | Isu yang Diperbaiki | File | Implementasi Teknis |
|---|---|---|---|
| **P0 #1** | Race / torn snapshot konfigurasi di `GeckoRuntimeHolder` | `app/src/main/java/com/workkit/workbench/feature/browser/GeckoRuntimeHolder.kt` | Mengganti 3 field `@Volatile` terpisah menjadi satu `data class CachedRuntimeConfig` immutable di bawah satu `@Volatile` + `configLock` khusus. `getOrCreateRuntime()` melakukan fallback `runBlocking` di luar `configLock` lalu memeriksa ulang cache sebelum menerapkan hasil agar nilai baru tidak pernah tertimpa data lama. `updateCachedDohConfig()` hanya memperbarui snapshot jika cache penuh sudah ada. |
| **P0 #2** | Penulisan paralel file sementara DoH YAML & risiko korup/out-of-order | `GeckoDohConfigWriter.kt`, `GeckoRuntimeHolder.kt`, `MainViewModel.kt` | Menambahkan `writeLock` pada `GeckoDohConfigWriter.writeRuntimeConfig()`, memakai file sementara unik (`File.createTempFile(..., context.filesDir)`), `flush()` + `fd.sync()`, rename atomik tanpa fallback `file.writeText(...)` yang tidak aman, dan cleanup di `finally`. `MainViewModel.updateDohConfig()` menserialisasi pembaruan via `Mutex` (`dohPersistMutex`) dengan loop coalescing ke `pendingDohConfig` terbaru dan `withContext(NonCancellable)` saat menulis DataStore + YAML di `Dispatchers.IO`. `persistDohConfigForNextRuntime()` kini mengembalikan `Boolean`. |
| **P1 #3** | `lastPushedShieldConfig` diperbarui sebelum pesan benar-benar dikirim & lag `domShieldInstalled` | `GeckoRuntimeHolder.kt`, `BrowserTabManager.kt` | `pushShieldConfig()` mengembalikan `Boolean` (`true` hanya bila `port.postMessage(...)` selesai tanpa melempar exception — **bukan** konfirmasi pemrosesan async WebExtension). `lastPushedShieldConfig` dijadikan `@Volatile`, hanya diperbarui setelah pengiriman sukses, dan di-reset ke `null` saat `handleRuntimeShutdown()`. Callback `onShieldConfigSubmitted` & `onDomShieldStatusChanged` menyinkronkan status saat `onConnect`/`READY`/`ensureBuiltIn()` selesai atau runtime berhenti. |
| **P1 #4** | Cache DOM `cachedYtPlayer` stale pada YouTube SPA & tidak dibersihkan saat stop | `app/src/main/assets/extensions/workbench-shield/content.js` | `stopYouTubeAdGuard()` mereset `cachedYtPlayer = null`. `resolveActiveYouTubePlayer()` memvalidasi `isConnected`, `hidden`/`aria-hidden`, dan keberadaan `<video>` tanpa memanggil properti pemicu reflow (`offsetParent`). Listener SPA pasif (`yt-navigate-finish`, `yt-page-data-updated`, `popstate`) mengosongkan cache saat transisi. `ytSavedMuted` asli tetap dipertahankan saat elemen `<video>` diganti di tengah iklan, dan query tombol skip diprioritaskan di dalam `player`. |
| **P2 #5** | Pembersihan map per-tab belum menyeluruh | `BrowserTabManager.kt` | `closeTab()` ikut menghapus `autoRecoverTimestamps`. `closeAllPrivateTabs()` menghapus `popupOpenerUrls`, `autoRecoverTimestamps`, dan `lastRecordedHistoryUrlByTab` hanya untuk `privateIds`. `handleRuntimeShutdown()` membersihkan `popupOpenerUrls`, `lastRecordedHistoryUrlByTab`, `autoRecoverTimestamps`, `lastPushedShieldConfig`, dan mereset `domShieldInstalled = false`. `handleSessionTerminated()` tetap mempertahankan `autoRecoverTimestamps` untuk proteksi crash-loop. |

### Keterbatasan Tersisa
- `port.postMessage(...)` di `GeckoRuntimeHolder` hanya mengonfirmasi pengiriman ke antrean native port, bukan ACK pemrosesan asinkron di WebExtension.
- Jika `renameTo()` gagal di sistem file perangkat tertentu, konfigurasi YAML lama tetap dipertahankan aman dan kegagalan dicatat sebagai warning log (tidak dipaksa timpa in-place).
- Pemicu coroutine per-iklan yang diblokir (`incrementBlockedAds` + `appLogger.log`) pada `BrowserTabManager` bersifat pra-ada dan tidak diubah pada patch minimal ini.
- Tidak ada pengujian runtime di perangkat Android fisik maupun pengukuran Perfetto/FPS pada container ini.

