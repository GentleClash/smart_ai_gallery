# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed around smooth browsing, practical file management, and privacy.

## Status

**Current release:** [`v0.2.4`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Core Gallery & File Management with dedicated scoped search across Photos, Albums, Favorites, and Settings, whole-album selection with Copy/Move/Rename/Delete, privacy-gated storage overview, and customizable themes. Requires **Android 12+ (`minSdk 31`, `targetSdk 36`)**. On-device AI search and grouping features are planned next.

## Features

- **Fast browsing & scoped search** — Multi-core device media indexing, date-grouped timeline, pinch-to-zoom grid (2–6 columns), auto-hiding scrollbar with date indicator, and pull-to-refresh. Dedicated search screens cover **Photos** (with recent 5 search history and cached repeat queries), **Albums** (album names only), inside individual albums, **Favorites**, and **Settings** (with highlighted query matches).
- **Photos & albums management** — Long-press and glide range selection on both Photos and Albums, whole-album **Rename**, **Copy**, **Move**, and **Delete** (to 30-day Trash), anchored `Select all` on Photos (up to 100 items at a time), batched media scans, and automatic cleanup of missing items.
- **Full-screen viewer & media playback** — Swipeable viewer with deep zoom for high- and low-resolution images, Motion Photo detection and playback, hardware-decoded video playback with double-tap seek, and EXIF/file details.
- **Privacy & safety** — Biometric or PIN-protected Private Vault that auto-locks when leaving the app, 30-day Trash with restore, required storage permission setup on launch, and plain Material 3 menus and confirmation dialogs.
- **Themes & Liquid Glass** — Dedicated **Themes & customizations** screen with `System` / `Dark` / `Light` modes, **True dark (AMOLED)** pure black backgrounds with clear card contrast, velocity-gated auto-hiding bars, and an optional Liquid Glass style for floating bars and pills with a pinned live preview studio and centralized surface configuration.
- **Storage & backup** — Storage overview with **Motion photo clips**, **Image & app cache** (clears Coil memory/disk cache and temporary files), **Trash** (also cleans orphaned files when emptying), locked **Private Vault** entry (unlock to view size), and **Other** app data, plus **JSON export and import** (`YYYY-MM` dated filenames).

## Downloads

Prebuilt **`arm64-v8a`** release APKs for Android 12+ are available on the [**Releases**](https://github.com/GentleClash/smart_ai_gallery/releases) page.

- Tagged releases (`v*`) are built, signed, and published automatically by GitHub Actions ([`build-apk.yml`](.github/workflows/build-apk.yml)).
- Builds from `main` also upload the `smart-ai-gallery-arm64-apk` artifact in the **Actions** tab.

## Documentation

- [`IDEA.md`](IDEA.md) — Functional requirements, modules, and roadmap.
