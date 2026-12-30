# Changelog

All notable changes to **WorkKit / WorkBench** are documented in this file.

## [2.0.0-native] - 2026-12-30

### Added & Ported (`native-android-compose/`)
- **Porting Native Android (Kotlin + Jetpack Compose + Material 3)**:
  - **Shell 4 Tab & Browser Home**: Navigasi `Browser | Tools | Queue | Logs`, tema Light/Dark, Akses Cepat default (`Google`, `YouTube`, `YouTube Music`, `Spotify`), dan `LegacyStorageMigrator`.
  - **Smart Browser (GeckoView)**: Multi-tab bergaya Chrome, Mode Privasi DuckDuckGo, Desktop Mode, DoH RFC 8484 (`GeckoDohConfigWriter` + diagnostik live), dan `AdBlockEngine` atomik + mutex.
  - **Video Grab**: Integrasi Chaquopy Python 3.11 + `yt-dlp`, pemilihan kualitas Video & Audio Only (M4A/WEBM berkualitas tinggi atau ekstraksi M4A via Media3), serta simpan ke `MediaStore` publik.
  - **Video Compressor & Video Editor**: UI Material 3 dengan Media3 Transformer, editor timeline multi-klip (`ExoPlayer` + `TextureView`, Split/Urutkan/Duplikat/Hapus, Undo/Redo), serta simpan publik & share.
  - **Image Converter**: Dukungan HEIC/HEIF/HEIFZ/AVIF, output `JPG`/`PNG`/`WEBP`/`PDF` (satuan & gabung), simpan langsung ke `MediaStore` publik (`Pictures/WorkKit`, `Documents/WorkKit`, `Download/WorkKit`), dan share via `FileProvider`.
  - **SATUSEHAT & BPJS VClaim Explorer**: 193 operasi SATUSEHAT & 8 modul / 87 endpoint BPJS VClaim, bottom sheet picker, form parameter pintar, **Form Cepat | JSON Body**, auto-refresh OAuth2 + **Pakai ID**, signing HMAC-SHA256 + dekripsi AES-256-CBC & LZ-String, serta viewer JSON dengan **syntax highlighting**, pencarian baris, toggle *word wrap*, ekspor `.json` (`Download/WorkKit/`), dan berbagi via `FileProvider`.
  - **Smart Browser Lanjutan**: Bundled GeckoView built-in WebExtension **WorkKit DOM Shield** (cosmetic ad-hiding & overlay cleanup dengan Turnstile safe mode dan allowlist), menu tekan-tahan tautan/media (`onContextMenu`), dialog **Diagnostik & Cookie** (TLS/DoH test/statistik AdBlock/pembersih storage), serta **YouTube/Media Mini Player** in-app.
  - **Download Manager Lanjutan**: Unduhan **multi-thread segmented HTTP Range** (1–6 koneksi paralel dengan fallback otomatis ke single-stream) serta pemilih berkas **`.torrent` & parser Bencode** (SHA-1 `infoHash`, daftar berkas, tracker, dan webSeed).

### Fixed
- Memperbaiki error kompilasi Kotlin pada pemanggilan `suspend fun AppLogger.log(...)` di `VideoCompressorScreen`, `VideoEditorScreen`, `ImageConverterScreen`, dan `VideoGrabExtractorEngine`.
- Menyelaraskan urutan parameter dan `LogLevel.WARNING` di `HealthApiScreen`, serta mengganti `Icons.Outlined.Monitoring` menjadi `Icons.Outlined.Analytics` di `HealthExplorerSheets`.

### Removed & Documentation
- Menghapus seluruh berkas legacy React/Vite/Capacitor (`src/`, `server.ts`, `public/`, `tests/`, `native-android/`, `index.html`, `package.json`, `bun.lock`, `tsconfig.json`, `vite.config.ts`, `capacitor.config.json`, `.github/scripts/*`) dan memindahkan proyek Android Compose (`native-android-compose/*`) ke root repository (`app/`, `gradle/`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`) agar siap diimpor langsung ke AI Studio (Android) maupun Android Studio.
- Memperbarui path Gradle (`app/build.gradle.kts`), `.github/workflows/build-native-compose.yml`, `.gitignore`, `README.md`, dan `NATIVE_MIGRATION_AUDIT.md` untuk struktur root-level Android.

## [1.3.1] - 2026-12-28

### Fixed
- **Perbaikan Freeze/Unresponsive Smart Browser Setelah Pembaruan Filter AdBlock Terputus (`filterListManager.ts`, `filterWorker.ts`, `WorkKitSmartBrowser.java`, `WorkKitNativePlugin.java`, `SmartBrowserView.tsx`)**:
  - **Atomic Write & Rollback**: Di sisi Web/IndexedDB, hasil unduhan filter ditulis terlebih dahulu ke kunci sementara `tmp_list_<id>`, diverifikasi tidak kosong, valid format filter, dan lolos uji parsing `FiltersEngine.parse(...)` sebelum dipindahkan secara atomik ke `list_<id>` dalam satu transaksi IndexedDB; bila proses terputus di tengah jalan, entri `.tmp` dibersihkan otomatis saat startup berikutnya dan daftar aktif lama tetap dipakai. Di sisi Android native, snapshot aturan disimpan ke `adblock/adblock_rules.json.tmp` dengan `fsync` lalu di-*rename* atomik ke `adblock_rules.json`.
  - **Background Thread & Non-Blocking Init**: Memindahkan validasi, *dry-parse*, dan ekstraksi paket aturan ke **Web Worker (`filterWorker.ts`)** serta membuat pemuatan/rebuild engine berjalan asinkron tanpa memblokir thread UI. Di sisi Android native, parsing JSON, I/O disk, dan pembentukan snapshot aturan berjalan di `ExecutorService` latar belakang (`WorkKit-AdBlockIO`), mengganti koleksi *mutable* (`clear()`/`add()`) dengan snapshot *immutable* `volatile NativeAdBlockSnapshot` bebas *race condition* pada `shouldInterceptRequest`.
  - **Concurrency Guard (Mutex/Lock)**: Menambahkan penguncian aktif (`isUpdatingFlag` / `activeUpdatePromise` di JS dan `AtomicBoolean adBlockSyncBusy` di Java) agar permintaan pembaruan tumpang-tindih mengembalikan `skippedBecauseBusy: true`, serta menjaga tombol **Perbarui Daftar Filter** tetap nonaktif dengan ikon *spinner*.
  - **Pemulihan Korupsi Otomatis**: Membungkus pemuatan startup dalam `try/catch`; bila cache/file filter rusak terdeteksi, file rusak dihapus otomatis, browser kembali memakai aturan bawaan yang aman, dan menampilkan toast non-intrusif (`consumeRecoveryNotice()` / event native `adblock_recovered`).

### Added
- **Auto DuckDuckGo di Mode Privasi (`adShield.ts`, `SmartBrowserView.tsx`, `App.tsx`)**:
  - Saat **Mode Privasi** aktif, kueri pencarian di address bar maupun tab baru otomatis diarahkan ke **DuckDuckGo** (`https://duckduckgo.com/?q=` / `https://duckduckgo.com`).
  - Saat **Mode Privasi** dimatikan, mesin pencari otomatis kembali ke pilihan normal pengguna (default: **Google**, dapat diubah ke **Google**, **DuckDuckGo**, **Brave Search**, atau **Bing** di tab *Proteksi Web* pada *Diagnostik & Pengaturan Browser*).
- **DNS over HTTPS (DoH) Bawaan + Proxy DoH Lokal WebView (`dohSettings.ts`, `WorkKitDohResolver.java`, `WorkKitLocalDohProxy.java`, `WorkKitNativePlugin.java`, `WorkKitSmartBrowser.java`, `patch-android-gradle.mjs`, `server.ts`, `nativeBridge.ts`, `SmartBrowserView.tsx`)**:
  - Aktif secara **default** dengan preset **Cloudflare** (`https://cloudflare-dns.com/dns-query`), dilengkapi pilihan **Google** (`https://dns.google/dns-query`), **AdGuard DNS** (`https://dns.adguard-dns.com/dns-query`), serta **URL DoH Kustom** dengan validasi ketat (hanya URL HTTPS publik, menolak HTTP, localhost, alamat IP privat/lokal, dan kredensial URL).
  - **Bootstrap IP & TLS SNI Strict (`WorkKitDohResolver.java`)**: Preset bawaan langsung terhubung ke IP bootstrap (`1.1.1.1`/`1.0.0.1`, `8.8.8.8`/`8.8.4.4`, `94.140.14.14`/`94.140.15.15`) memakai SNI dan verifikasi sertifikat hostname ketat (`Proxy.NO_PROXY`), preferensi IPv4 dengan fallback IPv6, serta backup otomatis lintas preset agar tetap jalan walau DNS ISP memblokir hostname DoH.
  - **Proxy DoH Lokal WebView Tanpa VPN / Private DNS (`WorkKitLocalDohProxy.java` + `androidx.webkit:webkit:1.12.1`)**: Menghubungkan trafik WebView langsung ke proxy HTTP/`CONNECT` loopback in-process (`127.0.0.1:<port>`) melalui `ProxyController.setProxyOverride` (tanpa VPN dan tanpa mengubah Private DNS Android), menjaga TLS end-to-end Chromium tetap utuh, memblokir akses ke alamat lokal/privat & port non-web, serta membedakan diagnostik kegagalan DNS vs blokir TCP/SNI ISP.
  - Menyediakan endpoint uji `/api/browser/doh-test` (dengan `redirect: 'error'`) untuk pratinjau Web, status tunnel DoH lokal langsung di tab *Proteksi Web*, dan tombol **Uji Koneksi DoH** (`ms` + daftar IP).
- **Pengujian Otomatis Tambahan (`tests/adblock-engine.test.ts`)**:
  - Menambahkan Skenario 17 (mutex pembaruan filter & pembersihan status `'updating'`), Skenario 18 (auto DuckDuckGo Mode Privasi & pemulihan mesin pencari normal), dan Skenario 19 (default DoH Cloudflare & validasi endpoint HTTPS kustom), sehingga total menjadi **19 skenario**.

## [1.3.0] - 2026-12-21

### Changed
- **Redesign Hybrid Browser-Centric + Tools Hub Workspace (`BrowserHomeView`, `DashboardGrid`, `SmartBrowserView`, `App`, `types`, `quickAccess`, `index.css`)**:
  - Menjadikan **`Browser`** (`BrowserHomeView`) sebagai layar utama (*landing screen*) baru dengan navigasi bawah Material 3 **4 tab**: **`Browser` | `Tools` | `Queue` | `Logs`** (ikon aktif berkapsul *primary-container*, badge tugas aktif pada `Queue`, dan indikator error pada `Logs`).
  - Memisahkan status **`Browser`** menjadi dua mode UI: **`BrowserHomeView`** (beranda peramban cepat bergaya Material 3) dan **`ActiveBrowser`** (`SmartBrowserView` layar penuh bertop-toolbar `[Back] [Address Bar] [Tabs] [Menu]`).
  - **Preservasi Sesi Smart Browser Lintas Tab**: `SmartBrowserView` tetap terpasang (*mounted*) setelah sesi dimulai (`hasBrowserSessionStarted`), dengan visibilitas dikendalikan melalui prop `isActive` dan `setEmbeddedBrowserVisible({ visible: false })` tanpa memanggil `closeEmbeddedBrowser()`. Tab, DOM, posisi gulir, cookie, riwayat tab, dan pemutaran media tetap aktif saat pengguna berpindah antara `BrowserHome`, `ActiveBrowser`, `Tools`, `Queue`, dan `Logs`, serta mendukung perintah jarak jauh (`pendingBrowserCommand`: `navigate` / `refresh`).
  - **Top App Bar dengan Status Live**: Menambahkan badge status hijau berbasis kesiapan aktual (`Siap` / `Aktif` / `Periksa` dari `workspaceHasIssue` & `workspaceRunning`), toggle mode Terang/Gelap (*Light Mode default*), dan tombol Settings.
  - **Pembersihan Token Desain**: Menyelaraskan `--color-light-outline-variant` ke `#DFE5EC` dan menggunakan *shadow* & border halus Material 3 tanpa mengubah fungsi backend/native atau 7 modul utama.

### Added
- **Komponen `BrowserHomeView` & Pengelola Pintasan `quickAccess.ts`**:
  - **Search / Address Bar**: Kolom omnibox berbentuk *pill* dengan ikon bola dunia, input `"Cari atau ketik URL..."`, toggle indikator **AdBlock** hidup yang terhubung langsung ke `adShieldEnabled`, serta tombol **Refresh** (aktif hanya bila sesi browser sudah berjalan). Tombol mikrofon sengaja ditiadakan karena tidak ada *handler* voice search.
  - **Akses Cepat + Modal `Kelola Akses Cepat`**: Baris horizontal berisi 4 pintasan lingkaran (`Google`, `YouTube`, `Wikipedia`, `Portal JKN` dengan SVG ikon tajam) plus tombol `Tambah (+)`, didukung CRUD penuh (**Tambah, Edit, Hapus, Urutkan Naik/Turun, Reset Default**) yang disimpan di `localStorage` (`workkit_quick_access_shortcuts_v1`).
  - **Alat Cepat**: Grid 4 kolom (`VideoGrab`, `Compressor`, `SATUSEHAT`, `Download`) dengan tautan `Lihat Semua (7)` menuju tab `Tools`.
  - **Ringkasan Workspace & Terakhir Dikunjungi**: Menampilkan data aktual `Antrean Aktif`, `Log Terbaru`, tautan `Lihat Semua Modul →`, status `Smart Browser · Aktif/Siap` lengkap dengan judul & domain tab terakhir, serta tombol `Buka Peramban`.

### Fixed
- **Hitungan Kategori Modul Dinamis (`DashboardGrid`)**: Memperbaiki label filter yang sebelumnya tertulis statis `'Media & Utilitas (4)'` menjadi perhitungan dinamis dari sumber tunggal `WORKBENCH_MODULES` (**Media & Utilitas: 5**, **API & Transfer: 2**, **Total: 7**).

## [1.2.3] - 2026-12-21

### Changed
- **Eliminasi Navigasi Bawah Ganda pada Smart Browser (`SmartBrowserView`, `WorkKitSmartBrowser`, `WorkKitNativePlugin`, `nativeBridge`, `DESIGN.md`, `PRD.md`)**:
  - Menghapus bilah navigasi bawah permanen browser (`Back, Forward, Video Sniffer, History, Home`) sehingga situs dengan navigasi bawah sendiri (seperti **YouTube Mobile**: *Home, Shorts, Subscriptions, You*) tampil penuh hingga tepi bawah tanpa bertumpuk, tanpa injeksi CSS/JS ke situs, dan tetap menghormati *safe-area* navigasi sistem Android (`h-dvh` + `pb-safe`).
  - Memindahkan seluruh kontrol utama ke **Top Browser Toolbar (`[Back] [Address Bar] [Tabs] [Menu]`)**: tombol Back browser (kembali ke WorkBench bila riwayat kosong), indikator keamanan HTTPS/HTTP/Privasi, tombol **Stop/Refresh** terhubung ke `WorkKitNativePlugin.embeddedBrowserStop` (`WebView.stopLoading()`), titik indikator media terdeteksi pada menu `⋮`, badge jumlah media pada aksi cepat **Video Sniffer/Unduh**, serta pintasan **Beranda WorkBench** di menu overflow.

### Fixed
- **Perbaikan Redirect Mesin Pencari (`WorkKitSmartBrowser`, `smartAdScoring`, `domShieldScriptBuilder`, `tests/adblock-engine.test.ts`)**: Mencegah `RedirectGuard` memblokir klik hasil pencarian Google (misalnya `google.com/url` -> `otakudesu.blog`) sebagai *auto-redirect* lintas domain beruntun, memisahkan hitungan redirect dari `onPageStarted`/subframe, dan mencegah `shouldInterceptRequest` mengembalikan respons `204` pada dokumen *main frame*.
- **Batas Ukuran Daftar Filter (`filterListManager`)**: Menaikkan batas validasi payload filter dari **10 MB** menjadi **32 MB** agar pembaruan **AdGuard Tracking Protection** (~18,2 MB / ~547 ribu aturan) berjalan tanpa gagal.

## [1.2.2] - 2026-12-18

### Added
- **Smart Ad Filtering Engine Multi-Layer (`filterListManager`, `builtinFilterRules`, `smartAdScoring`, `domShieldScriptBuilder`, `WorkKitSmartBrowser`, `WorkKitNativePlugin`, `SmartBrowserView`, `server.ts`, `tests/adblock-engine.test.ts`)**:
  - **Layer A (Network Filtering via `@ghostery/adblocker`)**: Mengintegrasikan `FiltersEngine` dengan 5 daftar filter standar industri (**EasyList**, **EasyPrivacy**, **AdGuard Base Filter**, **AdGuard Tracking Protection**, dan **Peter Lowe's Ad & Tracking Server List**), mendukung domain blocking, pola URL, deteksi *third-party*, tipe resource (`script`, `sub_frame`, `image`, `xhr`, `ping`, `media`), `@@` allowlisting, `$domain=`, `$important`, serta *strict tracking query parameter stripping* (`fbclid`, `gclid`, `mc_cid`, dll.).
  - **Manajer Daftar Filter & Pembaruan Aman (HTTPS + IndexedDB)**: Cache daftar filter di `IndexedDB` (`workkit_adblock_db_v1`), paket inti *offline-first* (`builtinFilterRules.ts`), pembaruan aman lewat `nativeHttpRequest` (Android) atau endpoint proxy SSRF-safe `GET /api/browser/filter-list` (Web), batas payload 32 MB, dan penolakan muatan HTML/script berbahaya sebelum aturan disinkronkan ke `shouldInterceptRequest` native via `WorkKitNativePlugin.syncAdBlockRules`.
  - **Layer B & C (Cosmetic Filtering & Dynamic DOM Shield)**: Generator skrip terpadu (`buildUnifiedDomShieldScript`) untuk CSS generik/spesifik domain dengan pengecualian `#@#`, pemindaian *open Shadow DOM*, `MutationObserver` ter-*debounce* (`120ms`) + `WeakSet` anti-loop yang berhenti otomatis pada `pagehide`, deteksi AdSpyglass & *click-trap* transparan, serta pencegahan prompt spam `Notification.requestPermission`.
  - **Layer D & E (Popup Guard & `RedirectGuard`)**: Evaluasi context redirect `{ previousUrl, destinationUrl, initiator, userGesture, redirectCount, timestamp }` dengan 3 tingkat (`off | balanced | strict`) di navigasi WebView (`shouldOverrideUrlLoading`), JS (`location.replace`, `<meta http-equiv="refresh">`), dan proxy Express, sembari melindungi alur **Login/OAuth**, **Payment Gateway**, dan **Cloudflare Turnstile**.
  - **Layer F (Smart Detection Scoring Engine)**: Pembobotan multi-sinyal (`+50` domain/filter iklan, `+40` tracker/pixel, `+30` perilaku pop-up, `+20` selektor iklan, `+15` iframe 3P, `+10` `fixed/sticky`, `+10` `z-index` tinggi, `-30` konten 1P) yang memastikan modal sah situs (`[role="dialog"]` atau elemen `fixed`+`z-index` tanpa sinyal iklan) dan kontrol pemutar YouTube/video tidak disembunyikan.
  - **Kontrol UI, Per-Site Allowlist & Diagnostik Terprivasi**: Shield Bottom Sheet menampilkan statistik 4 kategori (*Permintaan Diblokir [Iklan/Tracker]*, *Elemen Disembunyikan*, *Pop-up Dicegah*, *Redirect Dicegah*) serta tombol cepat *Nonaktifkan/Aktifkan Proteksi di situs ini*; tab **Filter & AdBlock** pada modal *Diagnostik & Pengaturan Browser* menyediakan toggle per lapisan, manajer 5 daftar filter, pengelola pengecualian situs, catatan batasan cakupan WebView, dialog konfirmasi reset, serta log diagnostik AdBlock opsional yang menyensor token dan URL Mode Privasi (`clearAdBlockRuntimeState` saat sesi privat berakhir).
  - **Pengujian Otomatis 15 Skenario**: Menambahkan `tests/adblock-engine.test.ts` yang memverifikasi seluruh 15 skenario penyaringan iklan, tracker, pop-up, redirect, overlay, OAuth/pembayaran, YouTube, allowlist, dan isolasi Mode Privasi.
- **Menu Konteks Tautan Tekan-Tahan Gaya Google Chrome (`WorkKitSmartBrowser`, `WorkKitNativePlugin`, `SmartBrowserView`, `nativeBridge`, `server.ts`)**:
  - Menambahkan deteksi tekan-tahan tautan (`HitTestResult` di WebView Android + event `contextmenu` di pratinjau web) dengan dialog aksi Chrome: **Buka di tab baru**, **Buka di tab baru (latar belakang)**, **Buka di tab privasi**, **Salin alamat link**, **Salin teks link**, **Unduh link** (ke Download Manager), dan **Bagikan link**.

### Fixed & Changed
- **Pemisahan Stack Navigasi Private Mode, Pintasan Cepat & Konsistensi Diagnostik (`WorkKitSmartBrowser`, `SmartBrowserView`, `websiteCompatibilityDiagnostics`)**:
  - Memisahkan **Navigation History** (stack *Back/Forward* sementara per tab yang tetap berfungsi penuh untuk navigasi, redirect, dan JS di Normal maupun Private Mode) dari **Browsing History** permanen (tetap tidak pernah ditulis di Private Mode).
  - Menjaga konsistensi `User-Agent` antar-tab dan navigasi untuk diagnostik kompatibilitas situs serta merapikan pintasan cepat Smart Browser menjadi Google, YouTube, dan YouTube Music.

## [1.2.1] - 2026-12-17

### Added
- **Image Converter (`ImageConverterView`, `imageConverter`, `DashboardGrid`, `App`, `types`, `patch-android-gradle.mjs`)**:
  - Menambahkan modul **Image Converter** (kategori **Media & Utilitas**) untuk konversi gambar 100% offline/client-side via HTML5 `<canvas>` (`JPG`, `PNG`, `WEBP`) serta ekspor dokumen **`PDF`** (`jsPDF`, mendukung satu PDF gabungan multi-halaman atau file PDF terpisah).
  - Dukungan penuh input multi-file melalui **File Manager sistem (`ACTION_OPEN_DOCUMENT`, tombol Berkas & Dropzone)** maupun **Galeri (`ACTION_GET_CONTENT`, tombol Galeri)** via `WorkKitNativePlugin` (`kind: 'image'`) dan *Drag-and-Drop* termasuk format **HEIC, HEIF, dan HEIFZ** (`heic-to` libheif + deteksi `ftyp` & pembuka kontainer `gzip`/ZIP `STORE`/`deflate-raw` via `DecompressionStream` dengan fallback browser native), lengkap dengan pratinjau dimensi (`W×H px`), ukuran asli, dan tipe berkas.
  - Pengaturan kompresi **Kualitas (`10%–100%` + preset cepat `Asli 100%`, `90%`, `80%`, `65%`)** dengan opsi *passthrough* tanpa kompresi pada `100%`, **Resize sederhana** (toggle aktif/nonaktif, kunci rasio aspek, preset lebar maks `1920/1280/1080/800 px` atau lebar×tinggi kustom), tombol **Convert** dengan progress bar real-time, serta perbandingan ukuran **Sebelum -> Sesudah (`% Hemat`)**.
  - Penyimpanan perangkat native Android melalui **`@capacitor/filesystem`** (opsi folder **`Documents`**, **`Pictures`**, **`Download`** dengan pemeriksaan permission penyimpanan + `READ_MEDIA_IMAGES` di `patch-android-gradle.mjs`), fitur **Share** native melalui **`@capacitor/share`**, serta fallback `<a download>` dan Web Share API di browser web disertai pembersihan `URL.revokeObjectURL` otomatis untuk mencegah kebocoran memori.
- **Smart Browser Progress Bar, Riwayat & Cookie Manager, & Mode Privasi (`SmartBrowserView`, `WorkKitSmartBrowser`, `WorkKitNativePlugin`, `nativeBridge`, `types`)**:
  - Menambahkan **bilah progres linear gaya Chrome (`0%–100%`)** di tepi bawah header alamat tanpa pergeseran tata letak WebView, digerakkan oleh `WebChromeClient.onProgressChanged` nyata pada APK Android dan progres teranimasi di pratinjau web.
  - Menambahkan lembar kelola **Riwayat, Cookie & Privasi** (pencarian riwayat, buka ulang tautan, hapus per entri/semua, ringkasan cookie per domain, hapus cookie per domain/semua, serta bersihkan cache & penyimpanan `WebStorage`).
  - Menambahkan **Mode Privasi** yang menonaktifkan pencatatan riwayat kunjungan dan penulisan `CookieManager` (serta `LOAD_NO_CACHE`, penonaktifan autocomplete form, dan pembersihan sesi privat saat dimatikan atau ditutup).

### Changed
- **Pembaruan UI Smart Browser Bergaya Google Chrome (`SmartBrowserView`)**:
  - Merancang ulang bilah atas menjadi Omnibox *pill* ala Google Chrome Android dengan tombol info situs/perisai terintegrasi, ikon penghitung tab kotak `[N]`, dan menu titik tiga (`⋮`) berbaris aksi cepat (*Maju, Pintasan, Unduh, Info, Muat Ulang*).
  - Mengubah halaman **Riwayat** dan **Hapus data penjelajahan** menjadi tampilan layar penuh bergaya Google Chrome Android dengan pencarian *inline*, tautan `Hapus data penjelajahan...`, daftar tanpa kotak bersekat tanggal (`Hari ini`, `Kemarin`), avatar domain melingkar (`DomainAvatar`), tombol hapus melingkar per entri, serta **Tab Grid Switcher** penuh untuk berpindah tab dan Mode Privasi.
- **Penyeragaman Slim App Bar 48px di Seluruh Menu (`TopBar`, `SmartBrowserView`, `DownloadManagerView`, `HealthApiView`, `VideoGrabView`, `CompressorView`, `EditorView`, `ImageConverterView`)**:
  - Menyelaraskan tinggi bilah atas (`h-12 px-4 sm:px-5`), ukuran tombol kontrol (`w-9 h-9 rounded-md`, ikon `18px`), tipografi judul (`font-headline text-headline-md`), serta lencana/aksi kanan (`rightSlot`) di seluruh layar alat agar identik dan rapi dengan App Bar beranda WorkBench.

### Fixed
- **Isolasi Sesi WebView Per Tab & Swipe-Back Tab Anak di Smart Browser (`WorkKitSmartBrowser`, `WorkKitNativePlugin`, `SmartBrowserView`, `nativeBridge`, `types`)**:
  - Memisahkan setiap tab Smart Browser ke dalam instansi `BackgroundAudioWebView` dan `TabSession` masing-masing di Android (dengan penanda `tabId` pada setiap event serta metode `switchEmbeddedTab` / `closeEmbeddedTab`), sehingga berpindah atau membuka tautan di tab baru tidak menumpuk riwayat tab sebelumnya ke dalam satu `WebView` yang sama.
  - Menambahkan pelacakan `openerTabId` agar gestur *swipe back* pada tab anak di halaman awalnya otomatis menutup tab tersebut dan kembali ke tab asal tanpa menduplikasi URL tab pertama.

## [1.2.0] - 2026-12-16

### Added
- **Smart Browser (`SmartBrowserView`, `YouTubeMiniPlayer`, `adShield`, `WorkKitSmartBrowser`, `MainActivity`, `WorkKitForegroundService`, `server.ts`)**:
  - Added the 5th **Utilities** module (**Smart Browser**, badge `Shield`) defaulting to Google Search (`https://www.google.com`) with address/search bar (`Go`), history Back/Forward/Refresh, Tab Manager, `Desktop` / `Mobile` mode toggle, and `AdShield Active` toggle (updating Utilities counter from `4 modules` to `6 modules`).
  - Wired real **Embedded Native Android Chromium WebView** (`BackgroundAudioWebView` subclass in `WorkKitSmartBrowser` + `WorkKitNativePlugin` bridge) on APK builds so web browsing & Google Search render natively inside the viewport (fixing Capacitor `localhost` self-proxy recursion), plus `<form>` GET submission interception in `server.ts` for Web Preview search.
  - Fixed Android background audio & **OS Dynamic Island** playback when minimizing the app while keeping **Mobile view** (`m.youtube.com`) as the default on YouTube (with manual Desktop toggle preserved): `BackgroundAudioWebView` overrides `onWindowVisibilityChanged` / `dispatchWindowVisibilityChanged` / `onVisibilityChanged`, `MainActivity` retains WebView timers cleanly across `onPause`/`onStop`, Page Visibility & `hasFocus()` patches prevent background auto-pause, and `WorkKitForegroundService` exposes a `CATEGORY_TRANSPORT` `MediaSession` + `Notification.MediaStyle` foreground service alongside optional Android System Picture-in-Picture (`PiP`).
  - Upgraded **AdShield** & **Same-Domain New-Tab Logic**: expanded network/path filters (recursive YouTube `adPlacements`/`playerAds`/`adSlots` JSON stripping, fast ad auto-skip/fast-forward, valid CORS JSON/JS responses on blocked ad requests, and transparent click-hijack overlay removal) without blocking `googlevideo.com` `ctier=L` streams, while allowing legitimate same-domain (`getRegistrableDomain`) `target="_blank"` / `window.open` links to open cleanly in new tabs and offering a `"Buka"` override toast for non-ad cross-domain popups.
  - Added **Video Sniffer** (`.mp4`, `.m3u8`, `.webm`, `<video>`, and YouTube links) with a floating **Unduh Video** picker (`MP4 1080p/720p/480p` / `MP3 192kbps`) dispatching directly into **Download Manager**.
- **Download Manager & Torrent Integration (`DownloadManagerView`, `downloadEngine`, `torrentParser`, `DashboardGrid`, `App`, `VideoGrabView`, `server.ts`)**:
  - Added the 6th **Utilities** module (**Download Manager**, badge `Active`) supporting **4 filter tabs** (`Semua`, `Berjalan`, `Selesai`, `Torrent`), direct URL probe (`/api/downloads/probe`), Magnet URI (`magnet:?xt=urn:btih:...`), and `.torrent` file Bencode parsing + SHA-1 InfoHash calculation with live HTTP BitTorrent tracker inspection (`Seeds` / `Peers`) and selective file checklists.
  - Built 3-thread bounded `512 KB` HTTP `Range` downloading (`/api/downloads/chunk`) with **IndexedDB** chunk persistence for genuine **Pause (Jeda)** / **Continue (Lanjutkan)** / **Cancel** / **Retry**, live EMA speed & ETA telemetry, configurable concurrent slot limit (`1–5`), Wi-Fi Only gating, and Android MediaStore folder saving (`targetDir`).
  - Unified Smart Browser sniffed downloads and **VideoGrab** jobs inside **Download Manager** and the **Queue** tab without duplicating queue entries.
- **BPJS Kesehatan VClaim (FKRTL) Full API Client (`BpjsVclaimExplorer`, `BpjsVclaimSheet`, `BpjsFriendlyViewer`, `bpjsVclaimCatalog`, `HealthApiView`, `SettingsModal`, `http_bridge.py`)**:
  - Added full **VClaim (FKRTL)** Trust Mark catalog covering **8 modules** (**Peserta [2]**, **SEP [23]**, **Rujukan [19]**, **Rencana Kontrol / SPRI [13]**, **Monitoring [4]**, **LPK [4]**, **PRB [6]**, **Referensi [16]**) with **87 endpoints**, searchable Module & Endpoint bottom sheets (including an cross-module "Semua (87)" search filter), dynamic `GET` parameter forms (`yyyy-MM-dd` date inputs & dropdown enums), live resolved URL preview + copy, and `POST`/`PUT`/`DELETE` JSON payload editor with `Format JSON`, `Reset Template`, and real-time syntax validation.
  - Implemented automatic Dev (`vclaim-rest-dev`) / Prod (`vclaim-rest`) Base URL toggling, configurable `cons_id`, `secret_key`, `user_key`, `kode_ppk`, and `user_ws` defaults in Settings, automatic UTC Unix `X-timestamp` & `HMAC-SHA256` Base64 `X-signature` generation, method-exact `Content-Type` headers (`application/json; charset=utf-8` for `GET`, `Application/x-www-form-urlencoded` raw JSON string body for `POST`/`PUT`/`DELETE`), and automatic **AES-256-CBC + `LZString.decompressFromEncodedURIComponent()`** decryption with **Friendly View / Decrypted JSON / Raw Response** tabs.
  - Added Python `http_bridge.py` (`urllib.request`) fallback inside `WorkKitNativePlugin.httpRequest` so Android APK builds execute VClaim `HTTP DELETE` requests carrying raw JSON bodies without hitting `HttpURLConnection`'s `ProtocolException`.
- **Redesigned Video Editor UI & Multi-Clip Filmstrip Timeline (`EditorView`, `App`, `DashboardGrid`)**:
  - Updated **Video Editor** layout to match the Stitch WorkBench design with a `16:9` preview player, unified **Transport & Global Timeline Seek Bar** (seamless sequential playback + scrubbing across trimmed clips), working **Undo / Redo** edit history stack, continuous horizontal **Multi-Clip Filmstrip** with `+ Add` tile, **Selected Clip** quick-action strip (**Split** at playhead, inline **Reorder** left/right, **Duplicate**, **Remove**), and a **Precision Frame Scrubber** (zoomable `1× / 10s / 3s` 12-frame filmstrip with live playhead needle, sub-frame precision slider, `-1f`/`+1f`/`-0.1s`/`+0.1s` steppers, `Set In`/`Set Out`, and `onSeeked` coalesced real-time frame seeking).
  - Lifted `EditorSessionState` into `App.tsx` with `syncEditorSnapshot`, Home card live `%` badge (`editorProgress`), and **Batalkan** support from both the editor view and the unified **Queue** tab.
- **Highest-Clip Original & Custom Resolution, Custom Bitrate, & Custom Target File Size (`EditorView`, `media.ts`, `WorkKitForegroundService`)**:
  - **`Original`** resolution now automatically inspects all loaded clips in the timeline and selects the **highest pixel resolution** across all clips (preventing higher-resolution clips from being downscaled to an earlier low-res clip), alongside `1080p`, `720p`, `480p`, `360p`, and **`Custom` (`Width × Height` px)** with orientation swap and aspect presets.
  - Added 3 **Bitrate & Target Size** modes: **`Auto`**, **`Target MB`** (duration-aware target MB size calculation), and **`Bitrate`** (`120–35000 kbps` numeric + slider control), plus `H.264` / `H.265 (HEVC)` encoder selection on Android APK and live estimated output size preview.
  - Extended **`WorkKitForegroundService`** FFmpeg pipeline (`runFfmpegTransformJob`) to support trimmed single clips (`-ss` / `-t`) AND multi-clip trim + aspect-safe scale/pad + `concat` (including mixed audio/silent-track normalization via `anullsrc`) so custom target sizes and bitrates are enforced strictly on Android APK (with `Media3 Transformer` fallback), and updated `mergeVideosInBrowser` / `transcodeVideoInBrowser` to honor custom `videoBitsPerSecond`, aspect letterboxing, and `AbortSignal`.

### Changed
- **Google Stitch "WorkKit Tactical Utility" UI/UX & Consistent Theme Toggle (`index.css`, `TopBar`, `App`, `DashboardGrid`, `SettingsModal`, All Tool Views)**:
  - **Design Tokens & Shared Top Bar (`index.css`, `TopBar`, `App`, `SettingsModal`)**: Aligned `--color-light-outline-variant` (`#E2E8F0`), added `text-headline-lg` and `no-scrollbar` utilities, upgraded `TopBar` into a sticky `56px` frosted header with `44×44px` Back and Light/Dark theme toggle buttons wired consistently across all 6 tool screens (`VideoGrabView`, `CompressorView`, `EditorView`, `HealthApiView`, `SmartBrowserView`, `DownloadManagerView`), and updated `SettingsModal` buttons to `44×44px` minimum touch targets.
  - **WorkBench Home (`DashboardGrid`)**: Slimmed the sticky Home Top App Bar (`h-12` + `pt-safe` with compact `32px` logo & `36px` theme/settings controls), organized modules into **Media & Utilitas** (4 modules) and **API & Transfer** (2 modules) with Workspace Summary, search, and category pills while preserving live task progress badges, Queue, Logs, and sticky 3-tab bottom navigation (`Tools | Queue | Logs`).
  - **Media & Download Views (`VideoGrabView`, `CompressorView`, `EditorView`, `DownloadManagerView`, `YouTubeMiniPlayer`)**: Standardized `rounded-md` cards/inputs, non-overlapping pill controls, sticky bottom primary CTAs (`48px`) on mobile, `44×44px` transport/undo/redo/filmstrip controls + mobile sticky `Add Clips | From Files | Export Video` bar in `EditorView`, and cleaner `Tambah`/`Tune`/modal actions in `DownloadManagerView`.
  - **Smart Browser Mobile Streamlining & AdShield Bottom Sheet (`SmartBrowserView`)**: Replaced stacked top toolbars with a single sleek `h-14` address bar (Back, pill URL input with SSL/YT indicator & integrated reload, compact AdShield counter badge, and 3-dot popover menu for Theme, Shortcuts, Desktop/Mobile mode, Tab Manager, PiP, and Shield stats), collapsible Quick-Access shortcuts panel, slim 5-button bottom bar (`Back`, `Forward`, `Video Sniffer`, `Tabs`, `Home`), and an interactive **AdShield Bottom Sheet** synced with `syncNativeViewport` (`!menuOpen`) so native Android WebView cleanly hides behind modals/sheets.
  - **Healthcare API Explorers 4-Tab Mobile Workspace (`HealthApiView`, `SatuSehatExplorer`, `BpjsVclaimExplorer`, `FhirResourceSheet`, `BpjsVclaimSheet`)**: Added a mobile (`< lg`) 4-tab segmented workspace (**`Params | Headers | Body | Response`**) with automatic switching to `Response` on Send/Token/Example selection and `48px` sticky bottom Send CTAs while preserving the desktop `lg:grid-cols-12` two-column split, plus `44×44px` touch targets and `rounded-md` cards in resource/module/endpoint bottom sheets.

### Fixed & Optimized
- **Smart Browser YouTube Mobile Default, Black Skeleton Player & Immediate Play-Pause Fixes (`WorkKitSmartBrowser`, `WorkKitForegroundService`, `adShield`, `SmartBrowserView`)**:
  - Removed forced Desktop Mode switching on YouTube hosts so Mobile view (`m.youtube.com`) remains the default while retaining full minimized/background playback support across `BackgroundAudioWebView`, `MainActivity`, and `WorkKitForegroundService`.
  - Fixed AdShield causing a black skeleton YouTube player by removing `ctier=l` and `googlevideo.com` stream blocking (which blocked real adaptive video chunks), fixing the `"ads.js"` substring match to `"/ads.js"`, returning valid CORS-enabled `{}` JSON / `/* blocked */` JS responses in `shouldInterceptRequest`, and deepening recursive `adPlacements`/`playerAds`/`adSlots` JSON stripping.
  - Fixed video immediately pausing right after pressing Play by removing competing `requestMediaAudioFocus()` / `abandonMediaAudioFocus()` calls in `WorkKitForegroundService` (letting Chromium WebView retain sole `AudioFocus` ownership without `AUDIOFOCUS_LOSS` ping-pong) and preventing initial buffering (`readyState < 2`) from resetting `embeddedWantedPlaying`.
- **Smart Browser Video Fullscreen Player & Back-Swipe History Navigation (`WorkKitSmartBrowser`, `WorkKitNativePlugin`, `MainActivity`, `nativeBridge`, `SmartBrowserView`, `App`)**:
  - Implemented `WebChromeClient.onShowCustomView` / `onHideCustomView` (with immersive status/navigation bars, sensor orientation restoration, `fullscreen_changed` sync, and z-order preservation in `applyEmbeddedLayout`) plus `allowFullScreen` on the web fallback `<iframe>` so web video fullscreen players function properly.
  - Routed Android system Back / edge-swipe gestures (`backButton` and touch edge-swipe) through `SmartBrowserView` priority navigation (**exit video fullscreen -> dismiss active sheet/menu -> WebView/tab `goBack()` previous page -> return to WorkBench Home**) instead of jumping straight back to the Home menu.
- **Video Compressor `Asset loader error` Fix & Compression Speed Optimization (`WorkKitForegroundService`, `WorkKitNativePlugin`, `CompressorView`, `nativeBridge`, `App`)**:
  - **Root Causes of Mid/Near-EOF `Asset loader error`**: (1) Intermediate staging files (`picked_media`, `export_staging`, `transform_staging`) resided inside `cacheDir` without stale-file cleanup, risking storage bloat or OS cache-quota eviction near the end of encoding; (2) FFmpeg 8 `-fpsmax` / missing `-fflags +genpts+discardcorrupt -err_detect ignore_err -max_muxing_queue_size 2048` could trip on malformed trailing frames and drop silently into Media3 `Transformer`, where retrying additional Media3 encoders repeated the same `AssetLoader` failure. Moved all temporary media workdirs to `getFilesDir()` (with `getNoBackupFilesDir()`/`cacheDir` fallbacks) and automatic 2-hour stale-file pruning + pre-flight free-space validation, replaced `-fpsmax` with `MediaExtractor` FPS probing + conditional `fps=` filter, wired Media3 `Transformer.cancel()` into `cancelTask`, and recovered directly to tolerant FFmpeg if Media3 HW fails.
  - **3×–10× Compression Speed Boost**: Added **Encoding Speed** modes (**`Auto HW`**, **`Fast CPU`**, **`Quality`**) with **`Auto HW`** + **`H.264`** as fast defaults: runs a 3.5-second Media3 Hardware micro-probe (`<= 1.18×` target bitrate check) to unlock full hardware encoding speed when supported, and falls back immediately to speed-tuned FFmpeg (`-threads 0` input decoding, `libx264 -preset superfast -tune fastdecode`, `libx265 -preset ultrafast ctu=32:no-sao=1:wpp=1`). Added native `pickFromGallery` (`ACTION_GET_CONTENT`) bypassing WebView Base64 transfers, bumped native I/O stream buffers from `16 KB` to `512 KB`, and increased JS staging chunks to `2 MB`.
- **Video Editor Trim & Merge Speed Optimizations (`WorkKitForegroundService`, `EditorView`, `media.ts`, `App`)**:
  - **Multi-Clip `Auto HW` & `Instant` Lossless Stream-Copy (`Kecepatan Export`)**: Added **`Auto HW`** (`fast`, default), **`Fast CPU`** (`balanced`), **`Quality`** (`quality`), and **`Instant`** (`copy`, enabled on `Original` + `Auto` bitrate) controls in `EditorView`. `Instant` executes lossless FFmpeg `-c copy` for single-clip trimming and `concat` demuxer stream-copy (trimming only modified parts) for compatible multi-clip merges in seconds, automatically falling back to `Auto HW` (`Media3 Transformer` GPU/MediaCodec hardware composition extended to multi-clip homogeneous-audio merges) and speed-tuned FFmpeg when streams differ.
  - **Eliminated Redundant Probing, Scaling & WebView Decoder Leaks**: Unified native clip metadata extraction into a single-pass `probeClipSpec` (avoiding duplicate `MediaMetadataRetriever`/`MediaExtractor` scans), skipped redundant FFmpeg `scale`/`pad`/`fps` filters on multi-clip clips that already match target dimensions & FPS, switched `EditorView`'s gallery pickers (`Add Clips`, timeline `+ Add`, empty state) to native `pickNativeGalleryMetadata` (bypassing Base64 IPC overhead), and released `<video>` decoders in `readVideoMetadataFromSource` + lowered frame-strip resolution (`160×90` / `96×54`, `preload='metadata'`).
- **Native Video Pick Metadata & `Could not read video metadata` Fix (`WorkKitNativePlugin`, `WorkKitForegroundService`, `nativeBridge`, `media.ts`, `CompressorView`, `EditorView`)**:
  - Switched primary staging root from `getNoBackupFilesDir()` to standard Capacitor `getFilesDir()` with lowercase extension normalization so `_capacitor_file_` requests always serve cleanly to WebView, ensured staged filenames retain valid video extensions (`ensureVideoExtension`), and added resilient `openInputStream` + `openAssetFileDescriptor` fallback + non-empty byte verification (`copyUriToFile`).
  - Implemented 3-tier native video metadata probing directly in Java (`MediaMetadataRetriever` with `FileDescriptor` fallback -> `MediaExtractor` dimensions/rotation/duration -> `FFprobeKit.getMediaInformation` for MKV/HEVC/VP9/AV1) plus explicit `@PluginMethod probeVideoMetadata` and upgraded `probeClipSpec` in `WorkKitForegroundService` (`TextUtils.join` for API 24 compatibility), so Compressor & Editor load videos immediately without blocking on HTML5 `<video>` decode.
  - Hardened `readVideoMetadataFromSource` fallback (binding event listeners before `video.src`/`load()`, `preload="metadata"`, `playsInline`, `12s` safety timeout, `mediaCode` + `probeError` diagnostics) and surfaced clip load errors inside `EditorView`.
- **VideoGrab Non-YouTube `yt-dlp` Filter Error (`acodec?!=none`), Stall & HLS MP4 Fix (`videograb_extractor.py`, `WorkKitForegroundService`)**:
  - Replaced invalid `?!=` format filter operators with valid `yt-dlp` `!=?` syntax (`[acodec!=?none][vcodec!=?none]`) plus HLS-safe format fallbacks, resolving `Invalid filter specification 'acodec?!=none'`.
  - Scoped `_YT_CLIENT_PROFILES` extraction loops strictly to YouTube URLs so non-YouTube pages (e.g., Pornhub, Vimeo, Instagram) execute a single pass instead of 28 redundant client scrapes during `"Menyiapkan stream..."`.
  - Enabled `hls_prefer_native` with post-download `FFmpegKit` MPEG-TS -> ISO-BMFF MP4 container remuxing (`ensurePlayableMp4Container`) and an `hls_ffmpeg` direct `FFmpegKit` HLS fallback downloader for `.m3u8` streams.
- **MissAV / Packed-JS HLS Extractor & Cloudflare WebView Solver (`WorkKitWebExtractor`, `videograb_extractor.py`, `WorkKitNativePlugin`, `WorkKitForegroundService`)**:
  - Added `WorkKitWebExtractor` using Android Chromium `WebView` + `CookieManager` (headlessly first with automatic interactive verification dialog fallback if Cloudflare Turnstile appears) to capture rendered HTML, `cf_clearance` cookies, `User-Agent`, `Referer`, and intercepted `.m3u8` URLs.
  - Added pure-Python Dean Edwards JS unpacker (`_unpack_dean_edwards`), `surrit.com` / `nineyu.com` `.m3u8` + UUID stream discovery, and master `.m3u8` resolution/duration parsing (with Android `HttpURLConnection` fallback via `JsEvalBridge.fetchText`) for `missav.ws` / `missav.com` / `missav.ai` / `123av.*` links.
  - Added a 4-thread native Java HLS segment downloader (`downloadHlsNative`) supporting `AES-128` decryption, `#EXT-X-MAP`, `#EXT-X-BYTERANGE`, disguised MPEG-TS segment header stripping (`0x47` sync alignment for `.jpeg`/image-extension segments), local `FFmpegKit` MP4 fast-start remuxing, and `.m4a`/`.mp3` audio extraction.
  - Fixed MissAV downloads falling back into `yt-dlp` (`ERROR: Unsupported URL`) when native/FFmpeg HLS candidates fail by surfacing the exact HLS/HTTP error directly, preserved post-redirect `finalUrl` + `GZIPInputStream` decompression + 403/400 foreign `Cookie`-stripping retries in `fetchBytesWithMetaInternal`, moved `videograb_dl` to persistent `getWorkSubdir()` with immediate per-part file deletion during concatenation, and added direct `hls_url::` synthesis in `_build_missav_native_candidates` when cached WebView context expires.
  - Fixed intermittent `Stream HLS (.m3u8) tidak ditemukan pada halaman ini` during MissAV inspection by preventing `WorkKitWebExtractor` from exiting early on `<head>` `surrit.com` preconnect hints before `document.readyState === 'complete'`, injecting `fetch`/`XHR`/ResourceTiming `.m3u8` sniffers + muted player autoplay trigger, moving the offscreen WebView to `360×480dp` (`alpha=0.01f`) with redirect allowlisting and localized Indonesian Cloudflare challenge detection, invalidating stale page caches on inspection failure, and hardening `_unpack_dean_edwards` / `\u002F` / protocol-relative URL extraction.

## [1.1.9] - 2026-12-13

### Fixed
- **Full-Speed VideoGrab Downloads via Native Android V8 JS Solver & Parallel Bounded HTTP Range Downloader (`WorkKitJsBridge`, `WorkKitForegroundService`, `videograb_extractor.py`, `patch-android-gradle.mjs`)**:
  - **Root Cause 1 (Unsolved YouTube `n`-Challenge Throttling ~30–50 KB/s):** Chaquopy Python lacked a JavaScript runtime required by `yt-dlp-ejs`, leaving `n`-challenge parameters unsolved on `tv` / `web` streams while `android_vr` / `android` / `ios` hit PO-Token/403 walls in `yt-dlp 2026.12.12`. Added **`WorkKitJsBridge`** (using headless **`androidx.javascriptengine:javascriptengine:1.0.0`** V8 isolate with `ParcelFileDescriptor` payload streaming and an isolated `WebView` Blob-Worker fallback) wired to a custom **`AndroidWebV8JCP(EJSBaseJCP)`** provider inside `videograb_extractor.py` + `yt-dlp-ejs`.
  - **Root Cause 2 (PO-Token-Gated Client Order & Single-Connection >10 MB CDN Throttle):** Reordered `_YT_CLIENT_PROFILES` to prioritize `tv_samsung`, `visionos`, `tv`, `tv_downgraded`, and `ios_producer` ahead of `android_vr`/`android`/`ios`. Added a direct-extraction fast path returning `n`/`sig`-decrypted URLs to Java **`WorkKitForegroundService`**, which downloads via **4 concurrent `HttpURLConnection` workers requesting bounded `2 MB` `Range` chunks** into `RandomAccessFile` (eliminating YouTube's >10 MB single-stream throttle cliff and Python GIL bottleneck), with `2 MB` `http_chunk_size` + `4` concurrent fragments on the `yt-dlp` fallback path.

## [1.1.8] - 2026-12-13

### Added
- **Konversi Audio ke MP3 (`VideoGrabView`, `WorkKitForegroundService`, `patch-android-gradle.mjs`)**:
  - Upgraded **FFmpegKit** dependency in `.github/scripts/patch-android-gradle.mjs` from `ffmpeg-kit-min-gpl:8.1.9` to `ffmpeg-kit-full-gpl:8.1.9` (`libmp3lame` included) and added a **Konversi ke MP3 (.mp3)** toggle in **VideoGrab** `Audio Only` mode (enabled by default on Android APK).
  - Transcodes downloaded `.m4a`/`.webm` audio into seekable `.mp3` (`libmp3lame`, `128–192 kbps`, `44.1 kHz`, ID3v2.3) during the `95%–99%` phase, saves directly to `Music/WorkKit` (`audio/mpeg`), and cleans up temporary audio files.
- **Task Cancellation Controls (`WorkKitNativePlugin`, `WorkKitForegroundService`, `videograb_extractor.py`, `App`, `DashboardGrid`, `VideoGrabView`)**:
  - Added `@PluginMethod cancelTask` (`ACTION_CANCEL_TASK`) to abort active **VideoGrab** downloads (closing active `HttpURLConnection` streams and checking `callback.isCancelled(task_id)` in `yt-dlp` progress hooks) as well as active **FFmpegKit** sessions for **Video Compressor** / **Video Editor**, paired with **Batalkan** buttons in `VideoGrabView` and the **Queue** tab.

### Fixed
- **VideoGrab Backward `4% -> 1%` Jump, Throttled `~60 KB/s` Stalls, & Queue Sync (`App`, `DashboardGrid`, `VideoGrabView`, `WorkKitForegroundService`, `videograb_extractor.py`)**:
  - Aligned initial download progress at `1%` across UI and native service and clamped progress updates monotonically (`Math.max`) so percentages never drop backward from `4%` to `1%`.
  - Prioritized unthrottled YouTube app clients (`android_vr`, `android`, `ios`, `mediaconnect`) ahead of `web_safari`/`web`, added `socket_timeout: 15`, `64 KB` stream buffers, and `256 KB` byte-progress callbacks so multi-hour audio files update smoothly instead of appearing stuck at `8.0 KB`.
  - Lifted `videograbProgress`, `appStateChange` resume recovery, and `750ms` `getDownloadTaskState` polling into `App.tsx` (matching **Video Compressor**) so leaving VideoGrab or minimizing the app keeps the **Queue** tab and Home badge synchronized with the foreground notification, and preserved active downloads when clearing finished queue items.

## [1.1.7] - 2026-12-13

### Fixed
- **FFmpeg (`libx265` / `libx264` + AAC) Engine for Video Compressor (`WorkKitForegroundService`, `patch-android-gradle.mjs`)**:
  - Replaced Media3 `DefaultEncoderFactory` as the primary compressor encoder with **FFmpegKit** (`dev.ffmpegkit-maintained:ffmpeg-kit-min-gpl:8.1.9`) so **Video Compressor** enforces exact user target bitrates/sizes (`-b:v`, `-maxrate`, `-bufsize`, `-x265-params vbv-maxrate/vbv-bufsize`, `-c:a aac`) without Android 12+ `VQApply` / `c2.android.avc.encoder` clamping 1080p streams up to `1344 kbps` / `240.5 MB`.
  - Wired `StatisticsCallback` (`statistics.getTime()`) to drive live `%` progress across the Foreground Service notification, `CompressorView`, and the **Queue** tab, with `-fpsmax` (`24`/`30`), `yuv420p` compatibility conversion, automatic `libx265 → libx264` retry, and transparent fallback to `Media3 Transformer` on non-`arm64-v8a` devices or edge inputs (while keeping `Media3 Transformer` for Video Editor trim & merge).
  - Configured AGP 9 `packaging.jniLibs.pickFirsts += ['**/libc++_shared.so']` in `patch-android-gradle.mjs` to avoid native library collisions with Chaquopy.

## [1.1.6] - 2026-12-13

### Fixed
- **Strict CBR Target Bitrate on Original 1080p & Software Fallback (`WorkKitForegroundService`)**:
  - Enabled `.setEnableFallback(true)` on `DefaultEncoderFactory.Builder` across both hardware probes and software encoder attempts, stopping Media3 from throwing an alignment/capability `ExportException` on `1920×1080` CBR (`c2.android.avc.encoder`) and silently dropping down to `BITRATE_MODE_VBR` (which previously triggered Android 12+ VMAF-70 quality floor inflation to `1344 kbps` / `240.5 MB` despite a `100 MB` target).
  - Added CBR-capable encoder prioritization (`supportsCbr` via `EncoderCapabilities.isBitrateModeSupported(BITRATE_MODE_CBR)`), extended the 6-second pre-flight probe (`probeEncoderAndStart`) with watchdog timeouts across `HW HEVC → HW H.264 → SW H.264 CBR → SW HEVC CBR`, capped aggressive low-bitrate (`< 750 kbps`) frame rates to `24 fps`, and surfaced explicit `[CBR]`/`[VBR]` mode tags inside `encoderInfo` logs.
- **Queue Tab Live Progress Sync (`App`, `EditorView`, `nativeBridge`, `WorkKitForegroundService`)**:
  - Assigned a single stable `taskId` up front instead of swapping `cmp_`/`tr_` queue IDs mid-flight, added chunked staging progress (`1%–8%`) when picking videos from Gallery, emitted pre-flight probe progress (`2%–8%`) from native service, and added 750ms `getDownloadTaskState` polling with monotonic progress updates so the **Queue** tab and Home badges never stay stuck at `0%`.

## [1.1.5] - 2026-12-13

### Added
- **Persistent Compressor Progress & Unified Queue Tab (`App`, `CompressorView`, `EditorView`, `DashboardGrid`)**:
  - Lifted Video Compressor state and background execution into `App.tsx` so selected video, configuration, live `%` progress, and completed output persist when returning to the Home dashboard or switching screens.
  - Added `mediaQueue` integration in the **Queue** tab (`DashboardGrid`) so **Video Compressor** and **Video Editor** exports appear alongside **VideoGrab** downloads with live progress bars, output paths, and one-tap navigation back into the active tool, plus live `%` indicator on the Home tool card and Queue badge.

### Fixed
- **Eliminated Full-Length Double Encoding & Heavy 1080p Software HEVC Stalls (`WorkKitForegroundService`)**:
  - Added a fast 6-second pre-flight bitrate probe (`probeHardwareBitrateAndStart`) before full compression so `WorkKitForegroundService` picks the fastest bitrate-compliant encoder up front (`HW HEVC` → `HW H.264` → lightweight `SW H.264 CBR`) in `< 1.5s` instead of running a complete 100% hardware encode and restarting from `0%`.
  - Replaced heavy `1920×1080` software HEVC (`c2.android.hevc.encoder`) fallback with lightweight **H.264 SW CBR** (`c2.android.avc.encoder`), preventing CPU/memory exhaustion and silent background process kills/notification loss, extended WakeLock limit to 3 hours, and added explicit error/notification cleanup in `onTimeout`.

## [1.1.4] - 2026-12-13

### Fixed
- **Genuine Software-Encoder Fallback (`WorkKitForegroundService` & `CompressorView`)**:
  - Replaced `EncoderSelector.DEFAULT.selectEncoderInfos(mimeType)` (which in Media3 excludes software codecs whenever hardware codecs exist) with `EncoderUtil.getSupportedEncoders(mimeType)` filtered by `!EncoderUtil.isHardwareAccelerated(...) || isSoftwareCodec(...)`, ensuring the software fallback (`c2.android.hevc.encoder` / `c2.android.avc.encoder`) genuinely runs instead of silently repeating the hardware encoder when 1080p hardware CBR clamps bitrate (e.g. `239 MB → 214 MB`).
  - Tightened post-export overshoot verification to `1.25×` target bitrate/size and added automatic fallback from software HEVC to strict **H.264 SW CBR** (`c2.android.avc.encoder`) if Android's software HEVC encoder still exceeds the target bitrate, plus MP4 container overhead allowance (`0.96×`) and `encoderInfo` diagnostic logging.

## [1.1.3] - 2026-12-12

### Fixed
- **Strict Target-Size Enforcement on `Original` 1080p & `H.265` Compression (`WorkKitForegroundService`, `WorkKitNativePlugin`, `CompressorView`)**:
  - Added `forceTranscode: true` from `CompressorView` through `nativeBridge.ts` and `WorkKitNativePlugin` into `WorkKitForegroundService`.
  - Applied `FrameDropEffect.createDefaultFrameDropEffect(30f)` and an imperceptible `Contrast(0.002f)` effect when `forceTranscode` is active so Media3 Transformer never treats `Original` resolution (`1920×1080`) or matching `H.265 → H.265` streams as a no-op video transmux.
  - Switched compression encoding to `BITRATE_MODE_CBR` and added post-export verification of `ExportResult.videoEncoderName`, `averageVideoBitrate`, and output file size (`outFile.length()`) with automatic precision software-encoder (`c2.android.hevc` / `c2.android.avc`) retry if a device hardware encoder ignores or clamps the requested bitrate (fixing cases like `239 MB → 223.35 MB` instead of the `100 MB` target).

## [1.1.2] - 2026-12-12

### Added
- **Video Compressor Resolution & Codec Controls (`CompressorView`)**:
  - Added explicit **Output Resolution** selector (`Original`, `720p`, `480p`, `360p`) with automatic aspect-ratio scaling based on the short edge (supporting both landscape and portrait videos without upscaling) and explicit dimension passing so `Original` forces re-encoding instead of transmuxing.
  - Added **Compression Target** presets calculated dynamically from actual source file size & duration: **Balanced (`~50%`)**, **Small (`~33%` — e.g. 300 MB → ~100 MB)** as default, **Max (`~20%`)**, and **Custom (`MB`)** to specify an exact target size.
  - Added **H.265 (HEVC)** vs **H.264** codec selector on Android APK builds (`WorkKitForegroundService` + `WorkKitNativePlugin`), plus `AudioEncoderSettings` AAC bitrate capping (`128k` / `96k` / `64k`) and automatic fallback to `H.264` if a device hardware encoder rejects HEVC.

### Fixed
- **Under-Compressed Large Videos (`300 MB → 200 MB`)**: Replaced the hardcoded `1.6 Mbps` / `850 kbps` bitrates and bypassed-audio encoding with duration-aware target bitrate calculation, `AudioEncoderSettings` bitrate caps, and `Presentation.createForWidthAndHeight` forced-transcode sizing so large or long videos reliably hit 67%–80% file size reductions.

## [1.1.1] - 2026-12-12

### Added
- **Native Android HTTP Bridge (`WorkKitNativePlugin.httpRequest` & `nativeHttpRequest`)**: Added a dedicated background-threaded `java.net.HttpURLConnection` Capacitor bridge for API Explorer requests on Android APK builds, bypassing WebView CORS and `Origin: https://localhost` restrictions without requiring an external proxy server.
- **OAuth2 401 Diagnostics & Tab Indicators**: Added structured diagnostic details in `HealthApiView` and `FhirFriendlyViewer` (showing active environment, normalized target URL, Client ID prefix/length, transport mode, and Kemkes cooldown/mismatch hints) plus checkmarks (`✓`) on `SettingsModal` environment tabs indicating where credentials are configured.

### Changed
- **SATUSEHAT & API Explorer Default Environment**: Changed the default environment from Staging/Sandbox to **Production** (`Prod`) across `HealthApiView` and `SettingsModal`, placed `Prod` first in the toggle, and synced `SettingsModal` to open on whichever environment tab is active in `SatuSehatExplorer`.

### Fixed
- **GitHub Actions APK Update & Keystore Persistence (`.github/workflows/build-apk.yml` & `.github/scripts/patch-android-gradle.mjs`)**:
  - Added `concurrency` serialization (`cancel-in-progress: false`), `actions/cache@v4` keystore backup (`workbench-debug-keystore-v1`), and a 3-attempt `git fetch` + `git rebase -X theirs` push-retry loop when committing `releases/WorkBench-debug.apk` and `.github/signing/debug.keystore` (replacing the silent `continue-on-error: true` push that previously discarded new keystores on race conditions and broke in-place APK updates).
  - Updated release publishing to force-move the `latest` Git tag (`git tag -f latest HEAD && git push -f origin latest`), enabled `overwrite_files: true`, printed `APK_CERT_SHA256` in release notes, and guarded Gradle `signingConfigs` injection against duplicate blocks.
- **SATUSEHAT Production Token Request & Response Display**:
  - Trimmed pasted credentials/URLs on save in `SettingsModal`, stripped trailing slashes and accidental `/accesstoken` suffixes from `authUrl`, encoded `client_id`/`client_secret` via `encodeURIComponent`, and normalized forwarded headers in `server.ts` `/api/health/proxy`.
  - Connected both the `Ambil Token` quick button and `O-Auth2 -> Generate Token` operation in `SatuSehatExplorer` directly to its Response Viewer so live `200` and `401` results always update immediately.

## [1.1.0] - 2026-12-12

### Added
- **SATUSEHAT FHIR R4 Postman API Explorer (`SatuSehatExplorer`)**:
  - Extracted the complete SATUSEHAT Postman Collection into `src/data/satusehatCatalog.json` (193 endpoints across 35 groups: `Patient`, `Practitioner`, `Organization`, `Location`, `Encounter`, `Condition`, `Observation - TTV`, `Composition`, `Procedure`, `Medication`, `MedicationRequest`, `MedicationDispense`, `DiagnosticReport`, `AllergyIntolerance`, `ClinicalImpression`, `Immunization`, `ServiceRequest`, `Specimen`, `RelatedPerson`, `CarePlan`, `EpisodeOfCare`, `ImagingStudy`, `QuestionnaireResponse`, `Coverage`, `CoverageEligibilityRequest`, `CoverageEligibilityResponse`, `Account`, `ChargeItem`, `Invoice`, `Claim`, `ClaimResponse`, `PaymentReconciliation`, `PaymentNotice`, `O-Auth2`, and `Error Response`) plus lazy-loaded official response examples in `public/data/satusehatExamples.json`.
  - **Quick Search & Resource Chips**: Instant keyword search across all 193 endpoints, horizontal FHIR R4 resource tabs, grouped operation dropdown (`optgroup`), and live URI preview with one-click copy.
  - **Simplified Parameter Inputs**: Automatic `system|value` prefix splitting for `identifier` parameters (with quick system selector for `NIK`, `NIK Ibu`, `Passport`, `IHS`), `Female | Male` segmented toggle for `gender`, dual text + native calendar picker for date fields (`birthdate`, `date`, `collected`), per-parameter enable/disable checkboxes, custom parameter rows, and persistent session context variables (`{{Org_id}}`, `{{Patient_id}}`, `{{Encounter_uuid}}`, `{{Practitioner_id}}`, `{{Location_id}}`, `{{Account_id}}`).
  - **Dual-Mode Request Body Editor**: `Form Cepat` (auto-extracted key clinical/demographic FHIR fields synced live with JSON) alongside `JSON Body` with one-click variable injection, JSON beautify, and template reset.
- **Friendly FHIR R4 Viewer (`FhirFriendlyViewer`)**:
  - Human-readable summary cards for `Bundle`, individual FHIR R4 resources, `OperationOutcome` errors, and OAuth2 token responses, complete with one-click **Pakai ID** buttons to capture returned resource IDs directly into session variables.
- **Syntax-Highlighted Pretty JSON Viewer (`JsonPrettyViewer`)**:
  - Tokenized syntax coloring for Light & Dark modes, tabular line numbers, live JSON line filtering with match count, word-wrap toggle, clipboard copy, and `.json` file export.

### Changed
- **API Explorer Layout & Default (`HealthApiView`)**: Set **SATUSEHAT** as the default active provider tab, added full `PUT`/`PATCH`/`DELETE` method and `application/json-patch+json` / `application/fhir+json` header support, and expanded the SATUSEHAT workspace responsively for 2-column desktop viewing while retaining the compact WorkBench mobile layout.
- **WorkBench Home Card (`DashboardGrid`)**: Updated the API module card label to **SATUSEHAT & BPJS** (`FHIR R4 Postman & VClaim API`).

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
