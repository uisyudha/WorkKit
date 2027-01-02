# Investigasi Rendering Pipeline & Frame Pacing Scrolling — Smart Browser WorkBench

**Tanggal:** 2027-01-01  
**Mode:** **Read-only audit** (tidak ada perubahan kode, tidak mengubah `BACKEND_TEXTURE_VIEW`, tidak mengubah `AGENTS.md`, signing, atau `debug.keystore`).  
**Versi GeckoView:** `org.mozilla.geckoview:geckoview:134.0.20250113121357` (`gradle/libs.versions.toml:22,75`)  
**Gejala Dilaporkan:**
- Pada perangkat Android yang sama: **30 Hz** (`33.33 ms`/frame) terasa relatif mirip dengan Google Chrome.
- Pada **60 Hz** (`16.67 ms`/frame): scrolling halaman web di GeckoView terasa jauh lebih patah-patah dibanding Google Chrome.
- Scrolling UI Jetpack Compose mulus (masalah hanya pada konten web di `GeckoView`).

> **Kejujuran Pengukuran:** Container ini tidak memiliki Android SDK 35, ADB, perangkat fisik, Perfetto, maupun Android GPU Inspector (AGI). **Tidak ada hasil benchmark atau klaim angka FPS yang dikarang.** Seluruh temuan berasal dari audit kode aktual dan teori VSync/frame-budget; konfirmasi final memerlukan capture Perfetto/GPU pada perangkat target.

---

## 1. Rendering Pipeline Saat Ini

Alur lengkap pada implementasi WorkBench saat ini:

```text
Android MotionEvent (Touchscreen)
  └─> MainActivity (tidak ada dispatchTouchEvent / onInterceptTouchEvent)
      └─> WorkBenchAppRoot (Scaffold → NavHost, EnterTransition.None / ExitTransition.None)
          └─> SmartBrowserScreen (Box → Column background opak → GeckoViewport)
              └─> AndroidView wrapping GeckoView (BACKEND_TEXTURE_VIEW)
                  └─> GeckoView native input dispatch → Gecko PanZoomController (APZ default)
                      └─> Gecko Compositor Thread (WebRender) → SurfaceTexture buffer
                          └─> Android RenderThread (menarik & menggambar TextureView quad ke layer Compose Window)
                              └─> SurfaceFlinger latch & composition
                                  └─> Display VSync (33.33 ms @ 30 Hz | 16.67 ms @ 60 Hz)
```

### Status Setiap Tahap Pipeline (Berdasarkan Kode)
| Tahap Pipeline | Status di Kode | Bukti |
|---|---|---|
| Input dispatch Android → `GeckoView` | **Bersih.** Tidak ada `pointerInput`, `nestedScroll`, `verticalScroll`, `onInterceptTouchEvent`, atau `dispatchTouchEvent` di sekitar `GeckoViewport`. | `MainActivity.kt:25-74`, `SmartBrowserScreen.kt:836-850, 1539-1573` |
| Gecko APZ (Async Pan/Zoom) | **Aktif default** (tidak ada override `PanZoomController`, `setScrollFactor`, atau YAML `apz.*`). Apakah scrolling halaman tertentu menunggu main thread Gecko (mis. *non-passive* wheel/touch listener situs) **tidak dapat dibuktikan tanpa Perfetto/Gecko Profiler**. | `grep` 0 penggunaan `PanZoomController`; `GeckoRuntimeHolder.kt` hanya menulis pref `network.trr.*` |
| Gecko Compositor / Frame drops | **Tidak terukur di container.** Memerlukan trace perangkat fisik (`webrender`/Perfetto `gfx`). | — |
| Frame pacing vs refresh rate | **Tidak ada custom `Choreographer`, `preferredDisplayModeId`, atau `setFrameRate`.** Sepenuhnya mengikuti VSync sistem dan GeckoView. | `grep` 0 penggunaan di `app/src/main/` |
| `TextureView` composition | **Menggunakan `BACKEND_TEXTURE_VIEW`.** Berbagi buffer dan `RenderThread` dengan layer Compose Window (berbeda dari `SurfaceView`/HWC direct plane). **Tidak diasumsikan pasti penyebab tunggal** sebelum trace Perfetto `RenderThread` vs `SurfaceFlinger`. | `SmartBrowserScreen.kt:1548` |
| Invalidation / Layout traversal Android | `GeckoViewport` terisolasi (`activeSession`, `surfaceBgColor`, `modifier`) dan guard `view.session !== activeSession` mencegah `setSession()`/`releaseSession()` berulang. Toolbar atas statis `48.dp`, tidak resize saat scroll. Namun, emisi `WorkBenchUiState`/`BrowserTabsSnapshot` dari blokir iklan/log saat scroll tetap merekomposisi parent Compose (`WorkBenchAppRoot`/`SmartBrowserScreen`). | `SmartBrowserScreen.kt:419, 822-832, 1539-1573`, `WorkBenchAppRoot.kt:101-102, 511-513` |

---

## 2. Temuan Berdasarkan File & Nomor Baris

### A. `SmartBrowserScreen.kt` & `WorkBenchAppRoot.kt` & `MainActivity.kt`
- `MainActivity.kt:25-74`: Tidak ada override input/touch/frame-rate. `enableEdgeToEdge()` aktif (`:37`).
- `WorkBenchAppRoot.kt:426`: `NavHost` tanpa `innerPadding` pada rute fullscreen browser.
- `WorkBenchAppRoot.kt:496-499`: `EnterTransition.None` / `ExitTransition.None` (tidak ada layer animasi transisi yang membebani GPU saat berada di browser).
- `WorkBenchAppRoot.kt:101-102, 511-513`: Mengumpulkan `viewModel.uiState` (`WorkBenchUiState`) dan `browserTabManager.state` (`BrowserTabsSnapshot`) pada level root. Setiap kali `blockedAds`/`blockedRedirects`/`blockedPopups` atau `app_logs` berubah saat scroll halaman beriklan, root `WorkBenchAppRoot` dan `SmartBrowserScreen` ikut menerima state baru (meski `GeckoViewport` sendiri tetap skipped selama parameter tidak berubah).
- `SmartBrowserScreen.kt:396-404`: `Box` → `Column` memakai background opak (`MaterialTheme.colorScheme.background` / `Color.Black`). Aman untuk `BACKEND_TEXTURE_VIEW`, namun bukan penyebab resize.
- `SmartBrowserScreen.kt:486, 997`: `pointerInput` **hanya** ada pada URL bar idle dan overlay omnibox saat fokus; tidak membungkus `GeckoViewport`.
- `SmartBrowserScreen.kt:1539-1573`: `GeckoViewport` memakai `setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)` (`:1548`), tanpa `requestLayout()`/`invalidate()` manual, tanpa `graphicsLayer`, tanpa `alpha`, tanpa `shadow`.

### B. `GeckoRuntimeHolder.kt`
- `GeckoRuntimeHolder.kt:116-126`: Tidak ada konfigurasi `glMsaaLevel`, `preferredDisplayMode`, atau pref `apz.*`. `configFilePath` hanya memuat YAML DoH (`network.trr.*`).
- `GeckoRuntimeHolder.kt:106-114`: `javaScriptEnabled(true)`, `consoleOutput(false)`, `aboutConfigEnabled(false)`, `contentBlocking(...)`.
- `GeckoRuntimeHolder.kt:185-209`: `pushShieldConfig` hanya dipanggil saat config benar-benar berubah (sudah dideduplikasi); **tidak ada IPC `SHIELD_CONFIG` saat scroll normal**.

### C. `BrowserTabManager.kt` & `AdBlockEngine.kt`
- `BrowserTabManager.kt:1088-1137` (`onLoadRequest`): Berjalan **sinkron di Main Thread** Android untuk setiap request navigasi/subframe. Memanggil `sniffMediaUrl` (`:1095`), `adBlockEngine.evaluateNavigation(...)` (`:1107-1114`).
- `AdBlockEngine.kt:315-359, 500-501`: `evaluateNavigation()` melakukan alokasi string `targetUrl.trim().lowercase()`, `URI(url)` (`:501`), serta pemindaian linear `BLOCKED_INTENT_SCHEMES` dan `SUSPICIOUS_PATH_KEYWORDS` di Main Thread setiap kali scroll memuat iframe/navigasi iklan baru.
- `BrowserTabManager.kt:1118-1120, 1126-1127, 1132-1133, 1143-1144`: Setiap satu iklan/popup/redirect yang diblokir memicu:
  1. `updateTab(tabId)` → emisi `BrowserTabsSnapshot` baru (recomposition `WorkBenchAppRoot` + `SmartBrowserScreen`).
  2. Coroutine `preferencesDataStore.incrementBlockedAds()` (atau `Popups`/`Redirects`) → tulis DataStore → emisi `UserPreferences` baru ke `MainViewModel.uiState` & `BrowserTabManager` collector.
  3. `recordShieldBlock(...)` → emisi `recentShieldLogs` baru + coroutine `appLogger.log(...)` → insert Room → emisi `logsFlow` baru ke `MainViewModel.uiState`.
  *(Pada halaman statis tanpa iklan baru saat scroll, jalur ini tidak aktif; pada halaman berat/lazy-load, jalur ini menghasilkan gelombang alokasi & I/O bersamaan saat scrolling.)*
- `BrowserTabManager.kt:497-503` (`switchTab`): Tidak memanggil `setActive(false)` pada tab non-media background. Jika banyak tab berat terbuka bersamaan, seluruh tab dapat terus memakai CPU/memori.

### D. Extension `workbench-shield` (`manifest.json`, `background.js`, `content.js`)
- `manifest.json:21-27`: `"run_at": "document_start"` dan **`"all_frames": true`**. Artinya `content.js` diinjeksi ke **seluruh iframe** (iklan, embed, tracker), bukan hanya dokumen utama.
- `manifest.json:9-10` & `background.js:131-144`: `webRequest.onBeforeRequest` dengan `["blocking"]` memblokir 24 pola URL iklan secara sinkron pada proses ekstensi (memerlukan hop IPC Gecko ↔ extension process untuk URL yang cocok).
- `content.js:29-49` (`COSMETIC_CSS`): Menggunakan **selektor substring atribut CSS** (`div[class*='ad-slot']`, `div[class*='ad-banner']`, `div[class*='ad-container']`, `div[class*='sponsored-post']`, `aside[class*='ad-']`). Pada halaman SPA/infinite-scroll dengan DOM besar, selektor `[class*='...']` meningkatkan biaya *style matching* Gecko saat node baru dimasukkan.
- `content.js:134-136`: Listener `window.addEventListener("scroll", ..., { passive: true, capture: true })`. Bersifat `passive` (tidak memblokir APZ secara langsung) dan hanya menulis `lastScrollAt = Date.now()`, namun tetap dipasang di **setiap iframe** karena `all_frames: true`.
- `content.js:152-179, 186-207`: `hideAggressiveOverlays()` memanggil `getBoundingClientRect()` (potensi forced reflow) — tetapi sudah dijaga *single-slot* (`overlayScanTimer` + `overlayIdleHandle`), di-throttle `1200 ms`, dijeda sampai `350 ms` setelah scroll terakhir, dan elemen dimemoize dengan `WeakSet`.
- `content.js:345`: `setInterval(checkYouTubeInPlayerAd, 400)` — timer tetap `400 ms` khusus host YouTube/YouTube Music. Saat **tidak** ada iklan dan cache valid, biaya per tick kecil (`isConnected`, `hidden`, `querySelector("video")`), tetapi tetap berjalan periodik di main thread konten.
- `content.js:371-377`: `MutationObserver` pada `document.body` (`childList: true, subtree: true`) — menyaring hanya penambahan node `DIV`/`ASIDE`/`SECTION` lalu memanggil `scheduleOverlayScan()` (tetap berjalan di setiap mutasi DOM pada frame besar).
- `content.js:406-418`: `GET_SHIELD_CONFIG` dikirim dari setiap frame (termasuk tiny subframe sebelum `syncShield()` return di `:364`).

### E. Build Type (`app/build.gradle.kts`)
- `app/build.gradle.kts:64-85`: `release` memakai `isMinifyEnabled = true` & `isShrinkResources = true`, sedangkan **`debug` memakai `isMinifyEnabled = false`**. Jika gejala 60 Hz diuji pada APK **debug** terhadap Google Chrome **release**, overhead ART/JIT/Compose debug akan memperbesar gap frame time secara signifikan.

---

## 3. Analisis Mengapa 30 Hz Relatif Mirip tetapi 60 Hz Jauh Lebih Patah-Patah

### Hasil Audit Kode Asumsi Refresh Rate
- **Tidak ada** asumsi refresh rate 30 Hz, **tidak ada** `preferredDisplayModeId`, **tidak ada** `Choreographer` manual, **tidak ada** animasi/fling buatan sendiri, dan **tidak ada** frame-rate limiter di kode WorkBench.
- Timer tetap yang ada (`400 ms` YouTube ad guard, `350/500/1200 ms` overlay scan) **tidak** membatasi FPS rendering; namun lonjakan kerja berkala bisa mengganggu frame budget yang sempit.

### Penjelasan Matematis Frame Budget (VSync Pacing)
| Parameter | 30 Hz | 60 Hz |
|---|---|---|
| Anggaran waktu total per frame | **33.33 ms** | **16.67 ms** |
| Jika total latency pipeline (mis. ilustratif 18–28 ms) | **Muat** → 30 fps konsisten | **Terlewat** → drop ke 30 fps / judder 60↔30 |
| Efek extra GPU copy (`TextureView` + `RenderThread`) | Mudah terserap dalam 33.33 ms | Memakan porsi besar dari 16.67 ms |
| Efek burst kerja Main Thread (`onLoadRequest` / Compose recomposition / `content.js`) | Lebih jarang melewati deadline | Langsung memicu jank beruntun |

**Interpretasi penting:**  
Gejala *"30 Hz mirip Chrome, 60 Hz jauh lebih patah-patah"* adalah ciri khas **latency per-frame atau sinkronisasi buffer handoff (`Gecko Compositor → TextureView SurfaceTexture → Android RenderThread → SurfaceFlinger`) yang berada di atas `16.67 ms` tetapi di bawah `33.33 ms`** (atau ketidakcocokan cadence triple-buffer/latching antara GeckoView `SurfaceTexture` dan `Choreographer` Android pada 60 Hz). **Bukan** bukti bahwa kode sengaja mengunci ke 30 Hz.

---

## 4. Klasifikasi Dugaan Penyebab (Berdasarkan Bukti & Tingkat Kepastian)

### 1. Confirmed Bottleneck (Terbukti secara statis di kode; dampak ms belum terukur)
- **Wave pekerjaan Main Thread saat scroll halaman beriklan** (`BrowserTabManager.kt:1088-1144`, `AdBlockEngine.kt:315-359`): `onLoadRequest` sinkron + alokasi `URI`/lowercase + 2 coroutine (`incrementBlockedAds` DataStore + `appLogger.log` Room) + emisi `BrowserTabsSnapshot` & `WorkBenchUiState` berulang selama lazy-load scroll.
- **`content.js` diinjeksi ke semua iframe (`manifest.json:26`, `all_frames: true`)** + **`COSMETIC_CSS` substring selector (`[class*='...']`, `content.js:35-39`)** yang menambah beban style-matching & listener/observer per frame pada halaman kompleks.
- **Potensi perbandingan Debug APK vs Release Chrome** (`app/build.gradle.kts:64-85`) jika uji lapangan tidak memakai build `release`.

### 2. Probable Bottleneck (Sangat masuk akal untuk gejala 30 Hz vs 60 Hz; WAJIB dibuktikan Perfetto)
- **`GeckoView.BACKEND_TEXTURE_VIEW` composition overhead & latching latency** (`SmartBrowserScreen.kt:1548`): Salinan frame ekstra melalui `SurfaceTexture` + `RenderThread` di dalam window Compose (berbeda dari `SurfaceView` direct HWC plane di Chrome). Kandidat terkuat untuk perbedaan tajam antara 33.33 ms (30 Hz) vs 16.67 ms (60 Hz).
- **Perbedaan default pipeline WebRender/APZ GeckoView 134 vs Chromium/Blink** pada perangkat/driver GPU tertentu (termasuk *fling curve* dan *compositor scheduling*).
- **Tab background non-media tetap `setActive(true)`** (`BrowserTabManager.kt:497-503`): Persaingan CPU/memori saat banyak tab JS terbuka.
- **Beban `webRequestBlocking` IPC (`background.js:131-144`)** pada halaman dengan banyak subresource iklan (menunda pemuatan aset/layout saat scroll, meski biasanya tidak langsung memblokir APZ).

### 3. Tidak Terbukti sebagai Penyebab
- **Touch event interception oleh Compose** — tidak ada `pointerInput`/`nestedScroll`/`verticalScroll` di sekitar `GeckoViewport`.
- **Re-creation atau re-attach `GeckoView` saat scroll** — `GeckoViewport` terisolasi dan memakai guard `view.session !== activeSession`.
- **Animasi toolbar / layout resize saat scroll** — toolbar statis `48.dp`; `LinearProgressIndicator` hanya overlay `3.dp`.
- **Artificial frame rate limiter / asumsi 30 Hz / custom fling / `Choreographer` salah** — tidak ada satu pun di codebase.
- **Badai IPC `SHIELD_CONFIG` saat scroll** — sudah dieliminasi oleh deduplikasi di `BrowserTabManager.kt:232` & `background.js:32-40`.
- **Backlog `scheduleOverlayScan()`** — sudah *single-slot* (`content.js:202`) dan dijeda saat scroll aktif (`:187`).

---

## 5. Rekomendasi Perbaikan (Dikelompokkan Risiko)

### Risiko Rendah (Aman diterapkan setelah baseline Perfetto dicatat)
1. **Batch/throttle update `blockedAds`/`appLogger.log` & `BrowserTabsSnapshot` saat scroll** (`BrowserTabManager.kt:1118-1144`) agar tidak memicu DataStore/Room write + recomposition root pada setiap satu request iklan yang diblokir.
2. **Optimasi ringan `AdBlockEngine.evaluateNavigation()`** (`AdBlockEngine.kt:315-359`): hindari alokasi `URI()` bila parsing host sederhana cukup, dan cache check berulang.
3. **Skip `GET_SHIELD_CONFIG` & listener `scroll` pada `isTinySubframe()`** (`content.js:134, 406`), serta evaluasi ulang apakah selektor `COSMETIC_CSS` substring `[class*='...']` (`content.js:35-39`) bisa diperketat ke selektor lebih spesifik untuk menekan *style recalc* Gecko.
4. **Pastikan pengujian selalu memakai APK `release`** (`isMinifyEnabled = true`, bukan `debug`).
5. **Uji `setActive(false)` untuk tab non-media background di `switchTab()`** (`BrowserTabManager.kt:497-503`), mengecualikan `activeMediaTabId` agar audio/video latar YouTube Music tetap berjalan.

### Risiko Tinggi (HANYA boleh diuji lewat branch A/B di perangkat fisik)
1. **Mengganti `BACKEND_TEXTURE_VIEW` → `BACKEND_SURFACE_VIEW`** (`SmartBrowserScreen.kt:1548`):
   - Berisiko tinggi mengembalikan **layar hitam kosong** pada Xiaomi/MIUI/HyperOS (`AGENTS.md` §4).
   - Prasyarat jika diuji A/B: `layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)`, hapus background opak `Column` (`SmartBrowserScreen.kt:397-404`) di belakang hole, gunakan `Color.TRANSPARENT` untuk `GeckoView` & `coverUntilFirstPaint`, dan wajib lolos uji di MIUI/HyperOS + minimal 1 OEM non-MIUI.
2. **Mengubah pref internal GeckoView (`apz.*`, `gfx.webrender.*`, dll.) via YAML `configFilePath`**:
   - Tidak ada API publik `PanZoomController` untuk mengganti kurva fling atau compositor pacing; mengubah pref internal tanpa trace Perfetto/Gecko Profiler berisiko memicu artifact rendering, konsumsi baterai tinggi, atau crash GPU driver.
3. **Mengubah `all_frames: true` menjadi `false` di `manifest.json:26`**:
   - Dapat mengurangi perlindungan kosmetik iklan di dalam iframe tertentu; wajib uji regresi AdShield terlebih dahulu.

---

## 6. Metodologi Pengujian Adil vs Chrome & Data yang Harus Dikumpulkan

### Protokol Perbandingan Adil (30 Hz vs 60 Hz)
1. **Build:** Gunakan WorkBench **`release` APK** (`assembleRelease` dari GitHub Actions) — **jangan** bandingkan APK `debug` dengan Chrome `release`.
2. **Perangkat & kondisi:** Satu perangkat fisik sama, suhu/baterai serupa, refresh rate terkunci masing-masing di **30 Hz** lalu **60 Hz**, jaringan Wi-Fi sama.
3. **Halaman uji sama (minimal 4 kategori):**
   - Statis teks panjang (mis. artikel Wikipedia panjang).
   - Berita padat gambar & iklan (uji 2 kondisi: AdShield ON dan AdShield OFF sementara *hanya* untuk isolasi variabel di benchmark).
   - Infinite scroll JS berat (mis. Reddit/X mobile).
   - `youtube.com` / `music.youtube.com` (saat video/audio aktif).
4. **Input konsisten:** Gesture fling kecepatan konsisten (atau `adb shell input swipe` untuk pengulangan terukur) sebanyak 10× per skenario.
5. **Catatan pipeline:** Chrome (Chromium/Blink + `SurfaceView`/Viz) dan WorkBench (GeckoView 134/WebRender + `TextureView`) **bukan** rendering pipeline yang sama — bandingkan metrik **end-to-end pengalaman frame** (frame timing, missed deadlines, input-to-frame latency), bukan asumsi internal yang sama.

### Data Wajib dari Alat Eksternal (Perangkat Fisik)
Karena container tidak memiliki Perfetto/AGI/ADB, kumpulkan data berikut di perangkat target:

1. **Perfetto Trace** (kategori: `gfx`, `input`, `view`, `webview`, `freq`, `sched`, **FrameTimeline**):
   - Durasi **Actual Frame Time** P50/P90/P95/P99 pada 30 Hz dan 60 Hz.
   - Persentase **Janky Frames** & klasifikasi sebab (`App Deadline Missed` vs `SurfaceFlinger Deadline Missed` vs `BufferStuffing`).
   - Waktu **`Choreographer#doFrame`**, **`RenderThread` (`DrawFrame` / `eglSwapBuffers`)**, dan **`queueBuffer` / `acquireBuffer`** pada `TextureView`.
   - Latency **`InputDispatcher` → frame tampil di layar**.
2. **`adb shell dumpsys gfxinfo com.workkit.workbench framestats`** (sebelum & sesudah setiap skenario scroll):
   - Total frames, janky frames (%), P50/P90/P95/P99 frame time, missed VSync count.
3. **Android GPU Inspector (AGI)** *(opsional jika GPU-bound)*:
   - Apakah bottleneck berada di GPU fragment/blitting cost saat menyalin `TextureView` quad atau di CPU thread scheduling.
4. **Uji Isolasi A/B (Sebelum vs Sesudah Perbaikan):**
   - **Run 0 (Baseline):** `release` APK saat ini, `BACKEND_TEXTURE_VIEW`, AdShield ON.
   - **Run 1 (Isolasi AdShield):** Sama dengan Run 0, AdShield OFF (mengukur kontribusi bersih `onLoadRequest` + `content.js` + `webRequestBlocking` pada 60 Hz).
   - **Run 2 (Risiko rendah):** Setelah batching `blockedAds`/`appLogger` + optimasi `content.js` + `setActive(false)` tab non-media.
   - **Run 3 (Hanya jika Run 1 & 2 masih jauh di belakang Chrome di 60 Hz):** Uji branch A/B `BACKEND_SURFACE_VIEW` dengan seluruh prasyarat `AGENTS.md` terpenuhi, ukur ulang Perfetto FrameTimeline yang sama persis.

---

## 7. Ringkasan Eksekutif

- **Tidak ada** bukti frame-rate limiter 30 Hz, custom fling, maupun touch interception Compose di WorkBench.
- Perbedaan tajam antara 30 Hz dan 60 Hz paling kuat mengarah ke **latency total pipeline melewati `16.67 ms` tetapi masih muat di `33.33 ms`**, dengan kandidat utama: (1) overhead/latching **`BACKEND_TEXTURE_VIEW`** di `RenderThread`, dan (2) burst kerja Main Thread + biaya style-matching/blocking **`AdShield`/`content.js`** saat scroll halaman dinamis (serta potensi pengujian pada APK `debug`).
- **Langkah selanjutnya sebelum mengubah backend:** rekam Perfetto FrameTimeline (30 Hz vs 60 Hz) pada APK **`release`** dengan isolasi AdShield ON vs OFF agar perbaikan berikutnya berbasis bukti terukur, bukan tebakan.
