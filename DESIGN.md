# Design System & UI/UX Specification
**Proyek:** WorkKit Android App
**Filosofi Desain:** Utilitarian Precision (Tactile, High-Contrast, Density-Focused)

---

## 1. Prinsip Desain (Anti-Generic)
Desain aplikasi ini menolak pola estetika aplikasi konsumen pada umumnya (seperti gradien warna-warni, kartu dengan bayangan tebal yang memakan ruang, atau ilustrasi dekoratif yang tidak memiliki fungsi).
* **Fokus pada Keterbacaan & Kecepatan:** Setiap piksel digunakan untuk menampilkan status, parameter teknis, atau tombol aksi utama.
* **Kontras Tinggi (OLED Friendly):** Menggunakan skema warna gelap (*Dark Mode* sebagai default) dengan permukaan abu-abu arang (*charcoal*) untuk mengurangi kelelahan mata saat bekerja, serta aksen warna fungsional yang tegas.
* **Tipografi Teknis:** Memadukan huruf sans-serif bersih untuk label UI dan huruf monospace untuk URL, ukuran file, durasi video, serta respon JSON API.

---

## 2. Sistem Warna (Color Tokens)
Menggunakan palet netral dengan satu warna aksen utama untuk elemen interaktif.

* **Background Primary:** `#0F1115` (Hitam arang pekat untuk kanvas utama)
* **Surface / Card:** `#181B20` (Abu-abu gelap untuk kontainer alat dan input)
* **Surface Elevated:** `#22262E` (Untuk modal, dropdown, dan item yang sedang aktif)
* **Border / Divider:** `#2D323B` (Garis tipis 1dp sebagai pemisah struktur, menggantikan *drop shadow*)
* **Text Primary:** `#F3F4F6` (Putih lembut untuk teks utama)
* **Text Secondary:** `#9CA3AF` (Abu-abu sedang untuk label sekunder dan metadata)
* **Accent Primary:** `#3B82F6` (Biru elektrik untuk tombol eksekusi utama)
* **Semantic Status:**
  * *Success:* `#10B981` (Hijau untuk status selesai / HTTP 200)
  * *Warning:* `#F59E0B` (Kuning untuk proses berjalan / kompresi tinggi)
  * *Error:* `#EF4444` (Merah untuk tautan tidak valid / kegagalan API)

---

## 3. Tipografi
* **UI Font:** `Inter` atau `Roboto` (Default Android).
  * *Screen Title:* 20sp, SemiBold, Tracking -0.2sp.
  * *Section Header:* 12sp, Bold, Uppercase, Tracking +1.0sp (Warna: Text Secondary).
  * *Body / Button:* 14sp, Medium.
* **Data & Code Font:** `JetBrains Mono` atau `Roboto Mono`.
  * Digunakan khusus untuk: URL input, persentase progres, ukuran file (`142.5 MB -> 38.2 MB`), stempel waktu video (`00:01:24.05`), dan payload API.

---

## 4. Struktur Navigasi & Tata Letak

### A. Layar Utama (Dashboard Grid)
Tidak menggunakan *Bottom Navigation Bar* agar ruang vertikal maksimal dan memudahkan penambahan 10+ alat di masa depan.
* **Header:** Nama aplikasi di kiri, ikon *Settings* (untuk konfigurasi folder output & API Keys) di kanan.
* **Layout:** *2-Column Bento Grid* dengan jarak antar kartu `12dp` dan padding layar `16dp`.
* **Anatomi Kartu Alat:**
  * Border `1dp solid #2D323B`, sudut membulat `12dp`.
  * Ikon monokromatik `24dp` di pojok kiri atas.
  * Judul alat (maksimal 2 kata) dan deskripsi fungsi (1 baris singkat, misal: *"URL to MP4 / MP3"*).
  * Indikator titik hijau kecil di pojok kanan atas jika ada proses latar belakang (*background task*) yang sedang berjalan di modul tersebut.

### B. Pola Layar Alat (Tool Workspace Pattern)
Semua halaman alat (VideoGrab, Compressor, Editor, API Client) mengikuti struktur vertikal yang konsisten agar mudah diprediksi:
1. **Top App Bar:** Tombol kembali (`<-`), Judul Alat, dan tombol reset/riwayat di sisi kanan.
2. **Zone 1: Input Area (Atas):** Tempat memasukkan URL, memilih file dari galeri, atau memilih endpoint API.
3. **Zone 2: Configuration & Preview (Tengah):** Pengaturan parameter (pilihan format MP3/MP4, preset kompresi, timeline potong video, atau parameter header API).
4. **Zone 3: Primary Action & Output Log (Bawah):**
   * Tombol aksi penuh (*Full-width button*, tinggi `48dp`, sudut `8dp`) di bagian bawah layar agar mudah dijangkau ibu jari (*thumb-friendly*).
   * Area status/log di bawahnya yang menampilkan progres secara *real-time* beserta tombol cepat untuk membuka hasil file.

---

## 5. Spesifikasi Komponen Kunci

### 1. Komponen Komparasi Kompresi (Video Compressor)
Menampilkan dua kotak metrik berdampingan sebelum tombol kompresi ditekan:
* **Kiri (Original):** Resolusi (misal `1080x1920`), Codec (`H.264`), Ukuran (`240 MB`).
* **Kanan (Target):** Resolusi (`1080x1920`), Codec (`HEVC`), Estimasi Ukuran (`~75 MB`).

### 2. Komponen Timeline Pemotong (Video Editor)
* Menggunakan *waveform* atau deretan *thumbnail frame* horizontal setinggi `56dp`.
* Pegangan (*handle*) kiri dan kanan berwarna putih tegas dengan lebar `12dp` agar mudah digeser tanpa salah sentuh.
* Menampilkan durasi hasil potongan secara langsung di atas timeline dengan font monospace.

### 3. Komponen API Inspector (Fase 2 - BPJS/SatuSehat)
* Menggunakan tab horizontal ringkas untuk berpindah antara `Params`, `Headers (Auto)`, dan `Response`.
* Pada tab `Response`, tersedia tombol mengambang (*floating icon button*) di pojok kanan atas blok kode untuk menyalin seluruh JSON ke clipboard dalam satu ketukan.