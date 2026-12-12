# Design System & UI/UX Specification
**Proyek:** WorkKit / WorkBench
**Filosofi Desain:** Utilitarian Precision (Clean, High-Contrast, Density-Focused)
**Terakhir Diperbarui:** 2026-12-12

---

## 1. Prinsip Desain
Aplikasi ini menggunakan sistem desain **WorkBench** yang memprioritaskan keterbacaan data teknis, kecepatan alur kerja, dan konsistensi antar modul baik di perangkat Android maupun layar desktop.
* **Fokus Fungsional:** Antarmuka bersih tanpa elemen dekoratif berlebihan; setiap kontrol memiliki aksi nyata.
* **Dual-Theme (Light Default + Dark Mode):** Mode Terang sebagai bawaan untuk keterbacaan maksimal di lingkungan kerja klinis/siang hari, serta Mode Gelap slate kontras tinggi yang dapat dialihkan instan dan tersimpan di `localStorage`.
* **Tipografi Teknis:** Memadukan `Inter` untuk label dan judul UI dengan `JetBrains Mono` (`tabular-nums`) untuk URL endpoint, kode status HTTP, NIK/IHS Number, stempel waktu, serta payload JSON.

---

## 2. Sistem Warna (Design Tokens di `src/index.css`)

### Light Mode (Default)
* **Surface Canvas:** `#F8FAFC` (`light-surface`)
* **Card / Elevated Container:** `#FFFFFF` (`light-surface-container-low`), `#F1F5F9` (`light-surface-container`)
* **Border:** `#CBD5E1` (`light-outline-variant`)
* **Primary Text / Secondary Text:** `#0F172A` (`light-on-surface`) / `#475569` (`light-on-surface-variant`)
* **Primary Accent:** `#0369A1` (`light-primary`) & `#E0F2FE` (`light-primary-container`)

### Dark Mode (`.dark`)
* **Surface Canvas:** `#0B0F17` (`dark-surface`)
* **Card / Elevated Container:** `#141B29` (`dark-surface-container-low`), `#1E293B` (`dark-surface-container`)
* **Border:** `#2A3649` (`dark-outline-variant`)
* **Primary Text / Secondary Text:** `#F8FAFC` (`dark-on-surface`) / `#94A3B8` (`dark-on-surface-variant`)
* **Primary Accent:** `#06B6D4` (`dark-primary`)

### Semantic Status
* **Success:** `#16A34A` (Light) / `#22C55E` (Dark) — HTTP 2xx, token aktif, tugas selesai
* **Warning:** `#D97706` (Light) / `#F59E0B` (Dark) — Environment Staging, proses berjalan
* **Error:** `#DC2626` (Light) / `#EF4444` (Dark) — HTTP 4xx/5xx, `OperationOutcome` error

---

## 3. Tipografi & Ikon
* **UI Font:** `Inter` (`text-headline-lg-mobile`, `text-headline-md`, `text-title-md`, `text-body-md`, `text-body-sm`, `text-label-lg`, `text-label-sm`).
* **Monospace Font:** `JetBrains Mono` (`text-mono-md`, `text-mono-sm`) dengan `tabular-nums` pada angka, kode HTTP, durasi respons (`ms`), dan nomor baris JSON.
* **Ikon:** `Material Symbols Outlined` untuk affordance aksi (`arrow_back`, `send`, `content_copy`, `search`, `download`, `key`, `tune`).

---

## 4. Tata Letak & Pola Layar

### A. WorkBench Home (`DashboardGrid`)
* Kontainer `max-w-[420px]` berpusat dengan header (logo + nama `WorkBench` + status + toggle tema + tombol Settings), grid 2 kolom untuk 4 modul utilitas, kartu status tugas terakhir, dan navigasi bawah 3 tab (`Tools`, `Queue`, `Logs`).

### B. Pola Layar SATUSEHAT API Explorer (`HealthApiView` + `SatuSehatExplorer`)
* **Responsif Mobile-to-Desktop:** Menggunakan lebar `max-w-[480px]` pada ponsel (tata letak vertikal 3 zona sesuai referensi UI WorkBench) dan meluas hingga `1180px` pada layar desktop (`lg:`) dengan tata letak 2 kolom (Panel Builder Request di kiri, Panel Response Viewer di kanan).
* **Top Bar:** Tombol kembali (`arrow_back`), judul `SATUSEHAT`, dan segmented toggle environment (`Prod` | `Staging`, dengan `Prod` sebagai bawaan).
* **Zone 1 (Resource & Operation Picker):** Bar pencarian endpoint, chip resource FHIR R4 horizontal yang dapat digulir, kartu pemilih operasi (badge metode HTTP + dropdown terkelompok + pratinjau URI `{{base_url}}/...`).
* **Zone 2 (Easy Parameter Input Card):** Kontrol parameter yang disesuaikan konteks (prefix badge `nik|`/`nik-ibu|`, toggle `Female`/`Male`, pemilih tanggal, checkbox parameter, variabel sesi, dan mode ganda `Form Cepat` / `JSON Body`), diikuti tombol penuh `Send FHIR Request` (`min-h-[48px]`) dan pemilih `Contoh Postman`.
* **Zone 3 (Dual-Mode Response Viewer):** Header status (`200 OK · 184ms` / `Contoh Koleksi`), jumlah entry, tombol `Copy JSON`, serta tab **`Friendly View`** (kartu ringkasan FHIR R4 dengan tombol `Pakai ID`, serta kartu diagnostik error OAuth2/HTTP) dan **`Pretty JSON`** (syntax highlighting, nomor baris, filter JSON, word-wrap, dan ekspor `.json`).