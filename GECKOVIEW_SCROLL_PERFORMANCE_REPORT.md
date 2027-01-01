# GeckoView Native Scrolling Performance Report — WorkBench (`:app`)

**Tanggal Audit:** 2027-01-01  
**Cakupan:** Modul `:app` — Smart Browser (`GeckoView` + Jetpack Compose)  
**Status Modifikasi Kode pada Tahap Ini:** **Tidak ada perubahan kode spekulatif** (hanya laporan audit; optimasi IPC/Compose/WebExtension sebelumnya sudah diterapkan dan didokumentasikan di `SCROLL_PERFORMANCE_AUDIT.md`).

---

## 1. Ringkasan Eksekutif

Berdasarkan audit statis seluruh rantai input, layout, lifecycle sesi, dan konfigurasi `GeckoView` pada repo ini:

1. **Jalur pengiriman sentuh (`MotionEvent`) dan hierarki Compose bersih.** Tidak ada `pointerInput`, `detectDragGestures`, `nestedScroll`, `verticalScroll`, maupun override `onTouchEvent` di sekitar `GeckoViewport`. Toolbar atas juga bersifat statis (`48.dp`) tanpa animasi collapse/resize saat scroll.
2. **Alasan utama yang paling mungkin membuat scroll terasa kurang mulus/berbeda dibandingkan Google Chrome** bukanlah intersepsi touch Compose, melainkan kombinasi:
   - **`GeckoView.BACKEND_TEXTURE_VIEW`** (jalur `SurfaceTexture` dengan salinan frame ekstra ke compositor Compose/GPU) yang sengaja dipertahankan karena `BACKEND_SURFACE_VIEW` sebelumnya menyebabkan **layar hitam kosong** pada perangkat nyata MIUI/HyperOS (sesuai `AGENTS.md` §4).
   - **Karakteristik fisika APZ/fling bawaan GeckoView** (kurva deselerasi `apz.fling_friction` pada Gecko berbeda secara desain dari Chromium/Blink di Chrome Android), dan tidak ada API publik `PanZoomController` untuk menyalin kurva fling Chrome.
   - **Tab non-aktif non-media tetap `setActive(true)`** setelah `switchTab()`, yang dapat menambah beban CPU/memori/compositor saat banyak tab terbuka.
   - **Keterbatasan verifikasi container:** tidak tersedia Android SDK 35, ADB, emulator, perangkat fisik, Perfetto/FrameTimeline, maupun cache `.aar` GeckoView lokal di container, sehingga **tidak ada angka FPS/jank sebelum-sesudah yang dapat diklaim secara jujur**.

---

## 2. Versi Dependensi GeckoView & API yang Diverifikasi

### Versi Dependensi (`gradle/libs.versions.toml`)
- **Artefak:** `org.mozilla.geckoview:geckoview:134.0.20250113121357` (baris 22 & 75)
- **Toolchain terkait:** AGP `8.7.3`, Kotlin `2.0.21`, Compose BOM `2024.12.01`, Navigation Compose `2.8.5`, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 24`.
- **Catatan AAR lokal:** Pencarian `geckoview-*.aar` di cache Gradle container tidak menemukan file lokal (AAR belum terunduh di container), sehingga bytecode tidak didekompilasi langsung. API di bawah diverifikasi dari dokumentasi resmi Mozilla GeckoView 134 serta penggunaan aktual di source code repo.

### API Publik GeckoView yang Diverifikasi vs Pref Internal
| API / Pref | Kategori | Status di Repo | Catatan |
|---|---|---|---|
| `GeckoView.setViewBackend(int)` (`BACKEND_TEXTURE_VIEW` / `BACKEND_SURFACE_VIEW`) | API Publik (`GeckoView`) | **Dipakai:** `BACKEND_TEXTURE_VIEW` (`SmartBrowserScreen.kt:1548`) | `BACKEND_SURFACE_VIEW` adalah default HWC direct compositing, namun ditahan karena regresi black screen MIUI/HyperOS. |
| `GeckoView.setSession(GeckoSession)` / `releaseSession()` | API Publik (`GeckoView`) | **Dipakai** (`SmartBrowserScreen.kt:1552, 1563-1564, 1570`) | Dijaga pengecekan referensial `view.session !== activeSession`. |
| `GeckoView.coverUntilFirstPaint(int)` | API Publik (`GeckoView`) | **Dipakai** (`SmartBrowserScreen.kt:1551, 1562`) | Memakai warna latar tema aktif (atau hitam saat fullscreen). |
| `GeckoSession.setActive(boolean)` | API Publik (`GeckoSession`) | **Dipakai:** hanya `setActive(true)` | Dipanggil di `GeckoViewport` dan `BrowserTabManager.kt`. Belum pernah memanggil `setActive(false)` untuk tab non-media di background. |
| `GeckoView.PanZoomController` (`onTouchEvent`, `setScrollFactor`, `setIsLongpressEnabled`, `INPUT_RESULT_*`, `SCROLL_BEHAVIOR_*`) | API Publik (`PanZoomController`) | **0 penggunaan** | APZ aktif secara default di GeckoView. Tidak ada custom touch handler/scroll factor yang memotong event native. |
| `GeckoView.setDynamicToolbarMaxHeight(int)` / `setVerticalClipping(int)` | API Publik (`GeckoView`) | **0 penggunaan** | Tidak diperlukan selama toolbar atas statis `48.dp`. |
| `GeckoRuntimeSettings.Builder` (`javaScriptEnabled`, `consoleOutput`, `aboutConfigEnabled`, `contentBlocking`, `configFilePath`) | API Publik (`GeckoRuntimeSettings`) | **Dipakai** (`GeckoRuntimeHolder.kt:106-114`) | `configFilePath` hanya dipakai untuk konfigurasi DoH (`network.trr.*`). |
| `apz.fling_friction` (dan pref `apz.*` lain) | Pref internal Gecko (bukan API publik `PanZoomController`) | **Tidak diubah** | Hanya dapat disetel lewat YAML `configFilePath` pada startup runtime. Tidak boleh diubah spekulatif tanpa profiling Perfetto di perangkat fisik. |

---

## 3. Hasil Audit 9 Poin Implementasi Scrolling Saat Ini

| # | Aspek yang Diaudit | Temuan Aktual di Repo | Status |
|---|---|---|---|
| 1 | Versi Maven GeckoView | `org.mozilla.geckoview:geckoview:134.0.20250113121357` (`gradle/libs.versions.toml:22,75`). | Terverifikasi |
| 2 | API `GeckoView.PanZoomController` | Tidak dipanggil atau di-override di codebase; perilaku APZ menggunakan default bawaan GeckoView 134. | Bersih (Default APZ) |
| 3 | Pengiriman `MotionEvent` native ke `GeckoView` | `MainActivity` → `WorkBenchAppRoot` (`Scaffold` → `NavHost`) → `SmartBrowserScreen` (`Box` → `Column` → `GeckoViewport` `AndroidView`). Tidak ada interception layer. | Bersih |
| 4 | Wrapper Compose / `nestedScroll` / gesture detector | `pointerInput` hanya ada di teks URL bar idle (`SmartBrowserScreen.kt:486`) dan overlay omnibox fokus (`SmartBrowserScreen.kt:997`). `verticalScroll` hanya ada di sheet `BrowserExtraSheets.kt:249`. Nol di sekitar `GeckoViewport`. | Bersih |
| 5 | Keterikatan `GeckoView` pada View hierarchy saat scroll | `GeckoViewport` terisolasi (`SmartBrowserScreen.kt:1539-1573`), menerima hanya `(activeSession, surfaceBgColor, modifier)` dan memakai guard `view.session !== activeSession` agar tidak re-attach/recreate saat recomposition. | Bersih |
| 6 | Status aktif `GeckoSession` saat tampil | `activeSession.setActive(true)` dipanggil di `factory` (`:1553`), saat pergantian sesi di `update` (`:1565`), `onBrowserResumed()` (`BrowserTabManager.kt:277`), pembukaan/reload tab, dan playback media. **Catatan:** `switchTab()` (`BrowserTabManager.kt:497-503`) tidak memanggil `setActive(false)` pada tab lama yang tidak memutar media. | Perlu Catatan (lihat §4) |
| 7 | Lifecycle compositor & `Surface` | `onRelease` memanggil `view.releaseSession()` tanpa menutup sesi persisten (`:1568-1571`). Rute `SmartBrowser` memakai `EnterTransition.None`/`ExitTransition.None` (`WorkBenchAppRoot.kt:496-499`) dan tanpa `innerPadding` (`WorkBenchAppRoot.kt:426`). | Bersih untuk `TEXTURE_VIEW` (perlu prasyarat jika uji `SURFACE_VIEW`) |
| 8 | Resize layout / animasi toolbar saat scroll | Toolbar atas statis `48.dp` (`SmartBrowserScreen.kt:419`). `LinearProgressIndicator` (`3.dp`, baris `822-832`) di-overlay di `Box` header (`Alignment.BottomCenter`) sehingga tidak mengubah tinggi `GeckoViewport`. | Bersih |
| 9 | Konfigurasi APZ | Tidak ada custom pref APZ/fling/overscroll di YAML `GeckoDohConfigWriter` maupun `GeckoRuntimeHolder.kt`. | Default GeckoView 134 |

---

## 4. Pemisahan Akar Masalah (Root Cause Analysis)

| Sumber Potensial | Bukti / Penilaian | Tingkat Dampak |
|---|---|---|
| **1. Sinkronisasi Surface (`BACKEND_TEXTURE_VIEW` vs `BACKEND_SURFACE_VIEW`)** | `GeckoViewport` memakai `BACKEND_TEXTURE_VIEW` (`SmartBrowserScreen.kt:1548`). Setiap frame harus disalin ke `SurfaceTexture` lalu dikomposisikan bersama layer Compose/Android View, menambah latensi GPU & bandwidth dibandingkan jalur zero-copy Hardware Composer (`BACKEND_SURFACE_VIEW`) yang dipakai Chrome. | **Tinggi (kandidat utama)** |
| **2. Compositor Gecko / Fisika APZ bawaan** | Kurva momentum & gesekan fling Gecko (`apz.fling_friction`) memang terasa berbeda dibanding Chromium/Blink. Ini perbedaan engine bawaan, bukan bug Compose/touch. | **Sedang–Tinggi (persepsi "kurang seperti Chrome")** |
| **3. Tab non-media di background tetap `setActive(true)`** | `switchTab()` (`BrowserTabManager.kt:497-503`) tidak menurunkan `setActive(false)` untuk tab lama non-media. Jika beberapa tab JS berat terbuka, seluruh tab bisa terus bersaing memakai CPU/memori. *(Sengaja belum diubah otomatis agar playback latar YouTube Music tidak terganggu sebelum uji perangkat fisik.)* | **Sedang (saat banyak tab terbuka)** |
| **4. Halaman JS berat / DOM Shield WebExtension** | Sebelumnya berisiko tinggi (IPC storm `SHIELD_CONFIG` + forced reflow `content.js`). Sudah dimitigasi pada audit sebelumnya (`SCROLL_PERFORMANCE_AUDIT.md`), namun situs JS berat tetap bisa memicu jank main-thread halaman. | **Sedang (bergantung situs)** |
| **5. Android UI Thread & Compose Recomposition** | Sebelumnya berisiko akibat mapping Room di main thread, `runBlocking` di `GeckoRuntimeHolder`, dan callback `updateTab` tanpa short-circuit. Sudah dimitigasi di `SCROLL_PERFORMANCE_AUDIT.md`; `GeckoViewport` sudah terisolasi. | **Rendah (sudah dimitigasi)** |
| **6. Image decoding & tekanan memori** | Tidak terukur tanpa profil heap/Perfetto di perangkat fisik. Tab background yang tetap aktif juga memperbesar risiko memory pressure. | **Belum Terukur** |

---

## 5. Penjelasan Konflik Backend: `BACKEND_TEXTURE_VIEW` vs `BACKEND_SURFACE_VIEW`

Instruksi audit meminta tidak mengganti `BACKEND_SURFACE_VIEW` tanpa bukti dan pengujian, **sekaligus** mematuhi `AGENTS.md`. Faktanya pada repo saat ini:

- Kode aktif di `SmartBrowserScreen.kt:1548` **saat ini sudah menggunakan `BACKEND_TEXTURE_VIEW`** (bukan `BACKEND_SURFACE_VIEW`).
- Alasannya terdokumentasi: saat `BACKEND_SURFACE_VIEW` diuji sebelumnya bersama `Color.TRANSPARENT` di dalam Compose `Scaffold`/`NavHost`, terjadi **layar hitam kosong** pada perangkat nyata Xiaomi/MIUI/HyperOS.
- Selain itu, **prasyarat teknis belum terpenuhi** di kode saat ini jika kelak ingin menguji `BACKEND_SURFACE_VIEW` kembali:
  1. `Column` pembungkus `SmartBrowserScreen.kt:397-404` masih memakai background opak (`MaterialTheme.colorScheme.background` / `Color.Black`), yang pada `SurfaceView` dapat menutupi area lubang compositing jika digabung dengan layer lain.
  2. `GeckoViewport` (`SmartBrowserScreen.kt:1547`) belum menetapkan `layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)` secara eksplisit.
- Karena itu, **laporan ini tidak membalik backend ke `BACKEND_SURFACE_VIEW` secara spekulatif.** Perubahan backend hanya layak dilakukan lewat branch A/B yang diuji langsung di perangkat fisik target (termasuk MIUI/HyperOS).

---

## 6. Optimasi Sebelumnya yang Sudah Ada (Referensi)

Perbaikan aman berikut sudah diterapkan pada tahap audit sebelumnya (lihat `SCROLL_PERFORMANCE_AUDIT.md`) dan dipertahankan utuh:
- Menghentikan IPC storm `SHIELD_CONFIG` saat counter `blockedAds` berubah dan menduplikasi broadcast di `background.js`.
- Menunda pemindaian overlay `syncShield()` melalui `scheduleOverlayScan()` dan men-cache `cachedYtPlayer` di `content.js`.
- Memindahkan mapping Room entity→domain ke `distinctUntilChanged().map { ... }.flowOn(Dispatchers.Default)` dan penulisan YAML DoH ke `Dispatchers.IO` di `MainViewModel.kt`.
- Menambahkan cache `@Volatile` di `GeckoRuntimeHolder.kt` untuk menghindari `runBlocking` pada UI thread.
- Short-circuit `updateTab()`, `syncMediaPlaybackState()`, dan callback progress/location/title/canGoBack/canGoForward yang nilainya tidak berubah di `BrowserTabManager.kt`.
- Membungkus `isSiteWhitelisted` / `isBookmarked` dalam `remember()` di `SmartBrowserScreen.kt`.

---

## 7. Pengukuran Performa Sebelum / Sesudah

| Metrik | Sebelum (Baseline) | Sesudah | Alat |
|---|---|---|---|
| Frame time P50 / P90 / P95 / P99 | **Belum Diukur** | **Belum Diukur** | Perfetto FrameTimeline / `FrameMetrics` |
| Persentase janky frames | **Belum Diukur** | **Belum Diukur** | JankStats / `dumpsys gfxinfo` |
| Input dispatch → frame present latency | **Belum Diukur** | **Belum Diukur** | Perfetto `InputDispatcher` + `SurfaceFlinger` |
| Konsistensi momentum / fling | **Belum Diukur** | **Belum Diukur** | Rekaman layar 60/90/120 Hz + A/B vs Chrome |
| Memory (PSS / Graphic / Native) saat multi-tab | **Belum Diukur** | **Belum Diukur** | Android Studio Profiler / `dumpsys meminfo` |

**Alasan jujur:** Container AI Studio tidak memiliki Android SDK 35, ADB, emulator, perangkat fisik, maupun Perfetto/JankStats. Tidak ada angka performa yang disimulasikan atau dikarang.

---

## 8. Rencana Pengujian A/B pada Perangkat Fisik

Jalankan APK hasil build GitHub Actions (`build-native-compose.yml`) pada perangkat Android fisik yang sama, refresh rate terkunci (mis. 60 Hz dan 120 Hz), kondisi jaringan sama, dan bandingkan dengan Google Chrome versi terbaru.

### Skenario Uji (A–H)
- **A. Halaman teks panjang (statis/minim JS):** Wikipedia / dokumentasi HTML panjang — ukur jank & panjang fling.
- **B. Portal berita padat gambar & iklan:** Uji dengan Smart Shield ON vs OFF.
- **C. Feed scroll tak terbatas (JS berat):** X/Twitter, Reddit mobile, atau situs e-commerce.
- **D. YouTube / `music.youtube.com`:** Scroll daftar sambil video/audio diputar (cek frame drop & latar belakang).
- **E. Fling cepat berulang (atas–bawah 10×):** Bandingkan rasa deselerasi awal dan berhenti vs Chrome.
- **F. Multi-tab (5+ tab berat terbuka):** Bandingkan sebelum & sesudah menonaktifkan tab non-media background (`setActive(false)`).
- **G. Rotasi / split-screen / keluar–masuk fullscreen video:** Pastikan tidak ada layar hitam/putih atau freeze frame.
- **H. Navigasi balik dari tab lain (`BrowserHome` / `Tools` → `SmartBrowser`):** Verifikasi `onResume` & surface kembali aktif instan.

### Eksperimen Terisolasi yang Disarankan (Berurutan, Satu Variabel per Uji)
1. **Baseline (`BACKEND_TEXTURE_VIEW`, config saat ini):** Rekam Perfetto trace (`gfx`, `input`, `view`, `webview`, `freq`, `sched`) dan `adb shell dumpsys gfxinfo com.workkit.workbench framestats`.
2. **A/B 1 — `BACKEND_SURFACE_VIEW` (hanya setelah prasyarat terpenuhi):**
   - Set `layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)` pada `GeckoView`.
   - Hapus background opak pada `Column` di belakang `GeckoViewport` saat mode non-fullscreen, gunakan `Color.TRANSPARENT` pada `GeckoView` & `coverUntilFirstPaint`.
   - Uji ketat di perangkat MIUI/HyperOS + minimal 1 perangkat Android non-MIUI (Pixel/Samsung) untuk memastikan regresi black screen tidak kembali sebelum mempertimbangkan adopsi.
3. **A/B 2 — `setActive(false)` untuk tab non-media di background:**
   - Pada `switchTab()`, panggil `setActive(false)` pada sesi tab lama **kecuali** `tabId == activeMediaTabId`.
   - Uji bahwa audio/video latar YouTube Music tetap berjalan lancar sambil mengukur penurunan beban CPU/memori saat 5+ tab terbuka.
4. **A/B 3 — Tuning pref APZ internal (opsional, terakhir):**
   - Hanya jika baseline Perfetto menunjukkan jank rendah tetapi masalah murni pada *rasa* deselerasi fling, uji nilai `apz.fling_friction` secara terukur via YAML `configFilePath` (bukan nilai tebakan tanpa tes perangkat).

---

## 9. Status Verifikasi & Keterbatasan Tersisa

- **Verifikasi statis:** Selesai (`libs.versions.toml`, `SmartBrowserScreen.kt`, `WorkBenchAppRoot.kt`, `BrowserTabManager.kt`, `GeckoRuntimeHolder.kt`, `grep` seluruh handler input/scroll/backend).
- **Verifikasi build Gradle/SDK 35:** **Belum dilakukan di container** (memerlukan GitHub Actions CI dengan JDK 17 + Android SDK 35).
- **Verifikasi perangkat fisik Android:** **Belum dilakukan** (tidak ada perangkat fisik/ADB/Perfetto di container).
- **Keterbatasan tersisa:**
  1. AAR `geckoview:134.0.20250113121357` tidak tersedia lokal sehingga inspeksi bytecode internal tidak dilakukan.
  2. Selisih performa `BACKEND_TEXTURE_VIEW` vs `BACKEND_SURFACE_VIEW` belum terkuantifikasi di perangkat target.
  3. Tidak ada perubahan kode baru yang dapat dibuktikan meningkatkan FPS secara terukur tanpa pengujian perangkat fisik.
