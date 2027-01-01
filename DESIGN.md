# Design System & UI/UX Specification (Native Android)

**Proyek:** WorkKit / WorkBench  
**Platform:** Android (Kotlin + Jetpack Compose + Material 3)  
**Filosofi:** WorkBench Tactical Utility — ringkas, kontras tinggi, tipografi teknis konsisten, tanpa elemen dekoratif berlebihan.  
**Terakhir Diperbarui:** 2026-12-31

> Panduan implementasi, nama komponen eksak, dan invarian teknis ada di [AGENTS.md](./AGENTS.md).

---

## 1. Sistem Warna (Sumber Kebenaran: `app/.../core/designsystem/theme/Color.kt`)

Gunakan token `MaterialTheme.colorScheme` dan `WorkBenchColors` (semantic colors) — **hindari hardcode hex string di Composable**.

| Token | Light Mode (Default) | Dark Mode |
|---|---|---|
| `primary` | `#1976B9` | `#83C5F4` |
| `primaryContainer` | `#E3F2FD` | `#1B3B5A` |
| `surface` (background) | `#F6F8FC` | `#101722` |
| `surfaceContainerLowest` | `#FFFFFF` | `#0B1018` |
| `surfaceContainerLow` | `#FFFFFF` | `#192433` |
| `surfaceContainer` | `#EEF2F7` | `#202D40` |
| `surfaceContainerHigh` | `#E4EAF3` | `#27364D` |
| `surfaceContainerHighest` | `#CFD9E6` | `#30425D` |
| `onSurface` | `#172033` | `#EDF3FA` |
| `onSurfaceVariant` | `#657184` | `#A8B5C5` |
| `outlineVariant` | `#DFE5EC` | `#2A394F` |
| `success` | `#239B62` | `#34B67A` |
| `warning` | `#E5A33B` | `#F0B44C` |
| `error` | `#D9534F` | `#EA6E6A` |

---

## 2. Tipografi & Skala Font (`app/.../core/designsystem/theme/Type.kt`)

Gunakan token `MaterialTheme.typography` dan **hindari ukuran `sp` acak** (khususnya `< 11.sp` seperti `9.sp` / `10.sp`):

| Peran UI | Token / Gaya |
|---|---|
| Judul AppBar (`48.dp`) | `titleMedium` (`17.sp`, `FontWeight.SemiBold`), maks 1 baris + `TextOverflow.Ellipsis` |
| Header Grup / Seksi | `labelSmall` huruf kapital (`uppercase()`), `FontWeight.Bold`, `letterSpacing = 0.6.sp`, warna `onSurfaceVariant` |
| Label Baris / Item | `bodyMedium` (`14.sp`, `FontWeight.Medium`) atau `titleSmall` (`14.sp`, `SemiBold`), warna `onSurface` |
| Deskripsi / Subtitle | `bodySmall` (`13.sp`), warna `onSurfaceVariant` |
| Nilai Teknis & Counter | Wajib `FontFamily.Monospace` untuk IP, CIDR/subnet, port, timeout, concurrency, MAC/hostname, versi, dan penghitung (`8 modul`, `3/4 plugin`) |
| Satuan / Suffix Input (`ms`, `dtk`, `thread`) | `labelSmall` (`11.sp`), warna `onSurfaceVariant`, rata kanan di dalam input box |

Tokens eksplisit di `WorkBenchTypography`: `headlineLarge` (`24.sp`), `headlineMedium` (`18.sp`), `titleMedium` (`16.sp`), `titleSmall` (`14.sp`), `bodyLarge` (`15.sp`), `bodyMedium` (`14.sp`), `bodySmall` (`13.sp`), `labelLarge` (`14.sp`), `labelMedium` (`12.sp`), `labelSmall` (`12.sp`).

---

## 3. Standar Top App Bar (Seragam di 5 Modul)

Seluruh layar modul (`:app`, `:plugin-videograb`, `:plugin-media`, `:plugin-health`, `:plugin-netvnc`) memakai pola bar kompak yang sama:
- **Tinggi:** `48.dp` (`Surface(color = surfaceContainerLow)` + `Row` + `HorizontalDivider(1.dp, outlineVariant)`).
- **Judul:** 1 baris (`titleMedium`, `17.sp`, `SemiBold`), **tanpa** subtitle tumpuk dan **tanpa** pill badge `"PLUGIN"` yang repetitif.
- **Tombol navigasi/aksi:** `IconButton` **tanpa** override `.size(< 48.dp)` (ukuran kecil `20.dp` hanya diletakkan pada `Icon` di dalamnya).

---

## 4. Standar Input Field (0 `OutlinedTextField` di Kode Produksi)

Seluruh input aplikasi memakai `BasicTextField` tonal bergaya modern:

1. **Inline Input (Settings / Konfigurasi Numerik & Teknis):**
   - Komponen: `SettingsInlineInputRow` (`:app`) / `NetVncInlineInputRow` (`:plugin-netvnc`).
   - Kelompokkan baris dalam satu `Surface(surfaceContainerLow, RoundedCornerShape(16.dp))` dipisah `HorizontalDivider(padding(start = 48.dp, end = 16.dp))`.
   - Tinggi minimal baris **`56.dp`**, seluruh baris `clickable { focusRequester.requestFocus() }`.
   - Tinggi visual kotak input **`32.dp`**, `RoundedCornerShape(8.dp)`, teks `Monospace` `12.5.sp` `TextAlign.End`.
   - Lebar proporsional (*hug content*): angka pendek/port **`68–72.dp`**, timeout + suffix (`ms`/`dtk`) **`72–76.dp`**, konkurensi (`thread`) **`88.dp`**, daftar port alternatif **`118.dp`**, subnet/CIDR **`132.dp`**.
   - Transisi fokus (`150ms`): idle `surfaceContainerHigh.copy(alpha = 0.7f)` → fokus `surfaceContainerLowest` + border `primary` `1.2.dp`.
   - **Hindari `Slider`** untuk parameter numerik presisi seperti timeout, konkurensi, atau maks. unduhan.
2. **Search Bar / Filter:**
   - Komponen: `WorkBenchSearchField` (`:app`), `NetVncSearchField` (`:plugin-netvnc`), `HealthSearchField` (`:plugin-health`).
   - Tinggi **`44.dp`**, `RoundedCornerShape(12.dp)`, single-line, ikon `Search` di kiri & tombol bersihkan di kanan.
3. **Compact Text Field (Dialog / Form Pendek):**
   - Komponen: `WorkBenchCompactTextField`, `NetVncCompactTextField`, `VideoGrabCompactTextField`, `MediaCompactTextField`, `HealthCompactTextField`.
   - Tinggi default **`42.dp`**, `RoundedCornerShape(10.dp)`, label `MaterialTheme.typography.labelSmall` (tanpa override `11.5.sp`).

---

## 5. Aksesibilitas, Bahasa & Anti-Slop

- **Touch Target:** Minimal `48.dp × 48.dp` pada semua elemen interaktif (`IconButton` tidak boleh diberi `.size(34.dp)` / `.size(36.dp)` / `.size(38.dp)`).
- **Anti-Slop Badge:** Jangan menaruh pill status repetitif seperti `"Siap"`, `"Lokal"`, atau `"Terpasang"` pada setiap baris daftar (mis. `ToolsHubScreen`). Tampilkan pill hanya untuk status yang **actionable** (`"Pasang"` untuk plugin belum terpasang, `"$n aktif"` untuk tugas berjalan).
- **Konsistensi Bahasa:** Seluruh label, tombol, tab, placeholder, dan pesan kosong menggunakan **Bahasa Indonesia** ringkas (*Beranda*, *Pindai*, *Perangkat*, *Setelan*, *Hubungkan*, *Hentikan*, *Uji Koneksi*, *Edit*, *Hapus*).
- **Edge-to-Edge:** Gunakan `statusBarsPadding()` dan `navigationBarsPadding()` / `WindowInsets` dengan rapi, terutama pada bar atas plugin dan layar penuh Smart Browser (`GeckoView` `BACKEND_TEXTURE_VIEW`).