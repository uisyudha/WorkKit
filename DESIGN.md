# Design System & UI/UX Specification
**Proyek:** WorkKit / WorkBench
**Filosofi Desain:** WorkKit Tactical Utility (Clean, High-Contrast, Mobile-First Precision)
**Terakhir Diperbarui:** 2026-12-28

---

## 1. Prinsip Desain
Aplikasi ini menggunakan sistem desain **WorkBench** berbasis referensi Google Stitch yang memprioritaskan keterbacaan data teknis, ergonomi ponsel (`360px–430px`), dan konsistensi antar modul baik di perangkat Android maupun layar desktop.
* **Fokus Fungsional:** Antarmuka bersih tanpa elemen dekoratif berlebihan; setiap kontrol memiliki aksi nyata dan label ringkas satu baris.
* **Dual-Theme (Light Default + Dark Mode Konsisten):** Mode Terang sebagai bawaan untuk keterbacaan maksimal, serta Mode Gelap slate kontras tinggi yang dapat dialihkan langsung dari `TopBar` di Home maupun setiap halaman alat (`localStorage`).
* **Tipografi Teknis & Ergonomi Sentuh:** Memadukan `Inter` dan `JetBrains Mono` (`tabular-nums`) dengan target sentuh minimum `44×44px` (`w-11 h-11` / `min-h-[44px]`), sudut `rounded-md` (`12px`) untuk kartu/input utama, `rounded` (`8px`) untuk kontrol dalam, dan `rounded-full` untuk pil status & chip pintasan horizontal (`no-scrollbar`).

---

## 2. Sistem Warna (Design Tokens di `src/index.css`)

### Light Mode (Default)
* **Surface Canvas:** `#F6F8FC` (`light-surface`)
* **Card / Elevated Container:** `#FFFFFF` (`light-surface-container-low`), `#EEF2F7` (`light-surface-container`)
* **Border:** `#DFE5EC` (`light-outline-variant`), `#D5DDE7` (`light-surface-container-highest`)
* **Primary Text / Secondary Text:** `#172033` (`light-on-surface`) / `#657184` (`light-on-surface-variant`)
* **Primary Accent:** `#1976B9` (`light-primary`) & `#E3F2FD` (`light-primary-container`)

### Dark Mode (`.dark`)
* **Surface Canvas:** `#0B0F17` (`dark-surface`)
* **Card / Elevated Container:** `#141B29` (`dark-surface-container-low`), `#1E293B` (`dark-surface-container`)
* **Border:** `#2A3649` (`dark-outline-variant`)
* **Primary Text / Secondary Text:** `#F8FAFC` (`dark-on-surface`) / `#94A3B8` (`dark-on-surface-variant`)
* **Primary Accent:** `#06B6D4` (`dark-primary`)

### Semantic Status
* **Success:** `#16A34A` (Light) / `#22C55E` (Dark) — HTTP 2xx, token aktif, tugas selesai
* **Warning:** `#D97706` (Light) / `#F59E0B` (Dark) — Environment Staging/Dev, proses berjalan
* **Error:** `#DC2626` (Light) / `#EF4444` (Dark) — HTTP 4xx/5xx, `OperationOutcome` error

---

## 3. Tipografi, Utilitas & Ikon
* **UI Font:** `Inter` (`text-headline-lg`, `text-headline-lg-mobile`, `text-headline-md`, `text-title-md`, `text-body-md`, `text-body-sm`, `text-label-lg`, `text-label-sm`).
* **Monospace Font:** `JetBrains Mono` (`text-mono-md`, `text-mono-sm`) dengan `tabular-nums` pada angka, kode HTTP, durasi respons (`ms`), bitrate/ukuran file, dan nomor baris JSON.
* **Utilitas Tata Letak:** `no-scrollbar` untuk strip chip/filmstrip horizontal agar tetap bersih di layar sempit tanpa bilah gulir mengganggu; `TopBar` sticky `56px` (`h-14`) dengan efek *frosted backdrop*.
* **Ikon:** `Material Symbols Outlined` untuk affordance aksi (`arrow_back`, `dark_mode`/`light_mode`, `send`, `content_copy`, `search`, `download`, `shield`, `key`, `tune`).

---

## 4. Tata Letak & Pola Layar

### A. Hybrid Browser Home & Tools Hub (`BrowserHomeView`, `DashboardGrid`)
* **Top App Bar (`h-[58px]` + `pt-safe`):** Logo terminal + `WorkBench` di kiri; toggle tema Terang/Gelap (*Light Mode default*) dan tombol Settings di kanan.
* **Tab `Browser` (`BrowserHomeView`):** Omnibox *pill* (`Cari atau ketik URL...`, toggle indikator **AdBlock**, tombol **Refresh** aktif hanya saat sesi browser ada), **Akses Cepat** (4 pintasan lingkaran + `Tambah (+)` + modal `Kelola Akses Cepat`), **Alat Cepat** (4 kolom kartu `rounded-[18px]`: `VideoGrab`, `Compressor`, `SATUSEHAT`, `Download`), **Ringkasan Workspace** (counter aktual `Antrean Aktif` & `Log Terbaru` + `Lihat Semua Modul →`), dan **Terakhir Dikunjungi** (`Smart Browser · Aktif/Siap` + `Buka Peramban`).
* **Tab `Tools`, `Queue`, `Logs`:** `Tools` menampilkan **7 modul** dengan hitungan kategori dinamis dari `WORKBENCH_MODULES` (**Media & Utilitas (5)** & **API & Transfer (2)**), pencarian, dan filter. Navigasi bawah sticky **4 tab (`Browser | Tools | Queue | Logs`)** dengan kapsul ikon aktif `primary-container` bergaya Material 3.

### B. Modul Media & Transfer (`VideoGrabView`, `CompressorView`, `EditorView`, `DownloadManagerView`)
* Kartu input dan opsi `rounded-md` dengan kontrol satu baris (`MP4`/`Audio`, `H.265`/`H.264`, filter `Download Manager`) dan target sentuh `≥ 44px`.
* Tombol aksi utama (`48px`) disematkan lengket (`sticky bottom-0`) pada layar ponsel; **`EditorView`** menyediakan kontrol transport/undo/redo `44×44px`, filmstrip `no-scrollbar`, serta bilah bawah mobile (`Add Clips | From Files | Export Video`) sambil mempertahankan tata letak desktop penuh.

### C. Smart Browser, AdShield Sheet & Filter Manager (`SmartBrowserView`)
* **Omnibox Gaya Chrome & Progress Bar (Full-Screen Viewport):** Bilah atas ringkas (`h-[54px]`) berformat **`[Back] [Address Bar] [Tabs] [Menu]`**: tombol Back browser (kembali ke WorkBench bila riwayat tab kosong), Omnibox *pill* (`rounded-full`) berisi indikator keamanan HTTPS/HTTP/Privasi/Perisai (`#shield-sheet-btn` dengan badge total blokir), input URL/pencarian (`inputMode="url"`, `enterKeyHint="go"`) + overlay pintasan cepat (Google, YouTube, YouTube Music), tombol **Stop (`close`) / Muat Ulang (`refresh`)**, ikon penghitung tab kotak `[N]`, menu 3 titik (`⋮`, dengan titik indikator saat Video Sniffer mendeteksi stream) berisi baris aksi cepat (*Forward*, *Pintasan*, *Video Sniffer/Unduh* ber-badge, *Info Situs*, *Refresh/Stop*) serta item *Tab baru*, *Mode Privasi*, *Riwayat*, *Hapus data penjelajahan*, *Situs desktop*, *Perlindungan Perisai*, *Diagnostik & Pengaturan*, *PiP*, *Tema*, dan *Beranda WorkBench*, diikuti bilah progres linear `0%–100%` tanpa pergeseran layout.
* **Tanpa Bilah Bawah Permanen, Long-Press Menu & Bottom Sheets:** Bilah kontrol bawah browser telah dihapus sepenuhnya sehingga konten web (seperti navigasi bawah YouTube Mobile `Home/Shorts/Subscriptions/You`) mengisi penuh `h-dvh` hingga tepi aman `pb-safe` (`env(safe-area-inset-bottom)`), tanpa menyisakan ruang kosong atau memodifikasi DOM situs. **Tab Grid Switcher** layar penuh (termasuk toggle Mode Privasi beraksen gelap), **Menu Konteks Tekan-Tahan Tautan** bergaya Chrome, **AdShield Bottom Sheet** (4 kartu statistik + toggle cepat allowlist per situs), serta modal **Diagnostik & Pengaturan Browser** 3 tab (**`Proteksi Web | Filter & AdBlock | Diagnostik Situs`**) seluruhnya tersinkron dengan `syncNativeViewport`. Di dalam tab **`Proteksi Web`** tersedia kartu **Mesin Pencari Bawaan** (dengan badge indikator *DuckDuckGo Aktif* saat Mode Privasi menyala) serta kartu **DNS over HTTPS (DoH)** (toggle aktif default Cloudflare, pemilih provider Google/AdGuard/URL Kustom dengan validasi inline, tombol *Uji Koneksi DoH* berindikator hasil & latensi `ms`, serta status tunnel proxy DoH lokal tanpa VPN / Private DNS). Di tab **`Filter & AdBlock`**, tombol *Perbarui Daftar Filter* memakai status nonaktif + *spinner* selama proses pembaruan atomik berlangsung.

### D. Pola Layar Healthcare API Explorer (`HealthApiView`, `SatuSehatExplorer`, `BpjsVclaimExplorer`)
* **Responsif Mobile-to-Desktop:** Menggunakan lebar `max-w-[480px]` pada ponsel dengan kontrol segmen 4 tab (**`Params | Headers | Body | Response`**) dan tombol Send lengket (`48px`) di bawah, lalu meluas hingga `1180px` pada layar desktop (`lg:grid-cols-12`) dengan Panel Request di kiri dan Response Viewer di kanan.
* **Pemilih & Bottom Sheet (`FhirResourceSheet`, `BpjsVclaimSheet`):** Tombol pemilih resource/modul/endpoint, bilah pencarian, dan daftar opsi menggunakan minimal tinggi sentuh `44px` dan kartu `rounded-md`.
* **Response Viewer (`FhirFriendlyViewer`, `BpjsFriendlyViewer`, `JsonPrettyViewer`):** Header status tabular + `Copy JSON`, tab tampilan (`Friendly View` / `Decrypted JSON` / `Pretty JSON` / `Raw Response`), serta perpindahan otomatis ke tab `Response` pada ponsel saat permintaan selesai atau contoh dipilih.