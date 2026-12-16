---
name: "WorkKit Tactical Utility"
description: "Dual-theme (Light Mode default with Dark Mode toggle) tactical utility design system for WorkKit / WorkBench Android."
---

## Overview

**WorkBench** adalah rangkaian utilitas mobile personal untuk Android dengan pendekatan **Utilitas Taktis / Antarmuka Operasional Berkejelasan Tinggi**.
- **Tema Terang Default (Siang Cerah):** Permukaan `#F8FAFC` dan `#FFFFFF` yang bersih dengan batas tipis `#E2E8F0` dan tipografi slate berkontras tinggi untuk keterbacaan optimal di layar ponsel (360px–412px).
- **Toggle Tema Gelap Konsisten:** Tombol pengubah tema terang/gelap tersedia di Top App Bar seluruh halaman, beralih ke permukaan gelap `#0B0F17` / `#141B29` dengan rasio kontras minimal 4.5:1 pada seluruh badge status.
- **Berlapis Datar & Ergonomis:** Garis batas tipis 1px (`#E2E8F0` terang / `#2A3649` gelap) memisahkan kartu dan input tanpa bayangan berat. Seluruh target sentuh minimal 44x44px dengan aksi utama di area jangkauan ibu jari (sticky bottom bar).

## Colors

The dual-theme palette pairs crisp daylight slate neutrals with Sky/Cyan (`#0369A1`) in Light Mode and high-contrast Cyan (`#06B6D4`) in Dark Mode, plus shared semantic status hues for success, warning, and error states.

```yaml
colors:
  light:
    primary: "#0369A1"
    on-primary: "#FFFFFF"
    primary-container: "#E0F2FE"
    on-primary-container: "#082F49"
    secondary: "#386570"
    on-secondary: "#FFFFFF"
    secondary-container: "#E0F2FE"
    on-secondary-container: "#0C4A6E"
    surface: "#F8FAFC"
    on-surface: "#0F172A"
    surface-container-lowest: "#FFFFFF"
    surface-container-low: "#FFFFFF"
    surface-container: "#F1F5F9"
    surface-container-high: "#E2E8F0"
    surface-container-highest: "#CBD5E1"
    on-surface-variant: "#475569"
    outline: "#64748B"
    outline-variant: "#E2E8F0"
    success: "#16A34A"
    on-success: "#272727"
    success-container: "#DCFCE7"
    on-success-container: "#14532D"
    warning: "#D97706"
    on-warning: "#2A2A2A"
    warning-container: "#FEF3C7"
    on-warning-container: "#78350F"
    error: "#DC2626"
    on-error: "#FFFFFF"
    error-container: "#FEE2E2"
    on-error-container: "#7F1D1D"
  dark:
    primary: "#06B6D4"
    on-primary: "#082F49"
    primary-container: "#06B6D4"
    on-primary-container: "#082F49"
    secondary: "#94A3B8"
    on-secondary: "#0B0F17"
    secondary-container: "#1E293B"
    on-secondary-container: "#38BDF8"
    surface: "#0B0F17"
    on-surface: "#F8FAFC"
    surface-container-lowest: "#070A10"
    surface-container-low: "#141B29"
    surface-container: "#1E293B"
    surface-container-high: "#243044"
    surface-container-highest: "#2A3649"
    on-surface-variant: "#94A3B8"
    outline: "#64748B"
    outline-variant: "#2A3649"
    success: "#22C55E"
    on-success: "#052E16"
    success-container: "#064E3B"
    on-success-container: "#86EFAC"
    warning: "#F59E0B"
    on-warning: "#451A03"
    warning-container: "#451A03"
    on-warning-container: "#FCD34D"
    error: "#EF4444"
    on-error: "#3C0909"
    error-container: "#450A0A"
    on-error-container: "#FCA5A5"
```

## Typography

Sharp **Inter** UI typography paired with **JetBrains Mono** for file sizes (`148.5 MB`), durations (`01:42`), directory paths (`/Download/WorkBench/`), technical URLs, and JSON API payloads. Numeric values use `tabular-nums`.

```yaml
typography:
  headline-lg:
    fontFamily: "Inter"
    fontSize: 24px
    fontWeight: 600
    lineHeight: 32px
    letterSpacing: -0.02em
  headline-lg-mobile:
    fontFamily: "Inter"
    fontSize: 20px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: -0.015em
  headline-md:
    fontFamily: "Inter"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: -0.01em
  title-md:
    fontFamily: "Inter"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
  body-md:
    fontFamily: "Inter"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
  body-sm:
    fontFamily: "Inter"
    fontSize: 13px
    fontWeight: 400
    lineHeight: 18px
  label-lg:
    fontFamily: "Inter"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
  label-sm:
    fontFamily: "Inter"
    fontSize: 12px
    fontWeight: 700
    lineHeight: 16px
    letterSpacing: 0.06em
  mono-md:
    fontFamily: "JetBrains Mono"
    fontSize: 13px
    fontWeight: 500
    lineHeight: 20px
  mono-sm:
    fontFamily: "JetBrains Mono"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
```

## Layout & Spacing

Mobile-first `360px–412px` layout with `16px` page margins, `12px` card grid gaps, and `16px` internal card padding. Tool screens follow a consistent vertical structure with a `56px` Top App Bar, `44px` minimum touch targets, and a thumb-friendly sticky bottom action bar.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 24px
  section: 32px
  page-margin: 16px
```

## Elevation & Depth

Hierarchy uses tonal surface layering (`#F8FAFC` → `#FFFFFF` → `#F1F5F9` in Light Mode; `#0B0F17` → `#141B29` → `#1E293B` in Dark Mode) with crisp `1px` hairline borders (`#E2E8F0` / `#2A3649`) instead of heavy drop shadows.

## Shapes

`12px` (`md`) for tool cards, inputs, and preview containers, `8px` (`DEFAULT`) for compact inner controls, `4px` (`sm`) for compact badges and timeline handles, and `9999px` (`full`) for status pills and shortcut chips.

```yaml
rounded:
  sm: 4px
  DEFAULT: 8px
  md: 12px
  lg: 16px
  full: 9999px
```

## Motion & Micro-interaction

Theme transitions use a smooth `200ms` color transition (`animateColorAsState` / `duration-surface-enter`) so switching between Light Mode and Dark Mode feels effortless. Interactive taps respond within `100ms`.

```yaml
motion:
  state-change:
    duration: 100ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 200ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
```

## Voice & Content Strategy

Direct, concise operational copy: verb-first primary actions, sentence case descriptions, uppercase tracked section headers, and `JetBrains Mono` with `tabular-nums` for all technical metrics and JSON outputs.

## Components

-   **Button** (`components/button.html`): `button-primary`, `button-secondary`, `button-icon`, `button-with-icon`
-   **Card** (`components/card.html`): `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
-   **Input Field** (`components/input-field.html`): `input-field-text`, `input-field-icon`
-   **Badge** (`components/badge.html`): `badge-status`, `badge-success`, `badge-numeric`, `badge-dot`
-   **Tabs** (`components/tabs.html`): `tabs-horizontal`, `tabs-with-icon`
