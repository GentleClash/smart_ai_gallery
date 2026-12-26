# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed around smooth browsing, practical file management, and privacy.

## Status

**Current release:** [`v0.2.3`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Core Gallery & File Management with customizable themes, optional Liquid Glass navigation chrome, whole-album management, and settings backup. Requires **Android 12+ (`minSdk 31`, `targetSdk 36`)**. On-device AI search and grouping features are planned next.

## Features

- **Fast browsing & search** — Multi-core device media indexing, date-grouped timeline, pinch-to-zoom grid (2–6 columns), auto-hiding scrollbar with date indicator, pull-to-refresh, recent search history (last 5 queries), and cached results for repeat searches.
- **Photos & albums management** — Long-press and glide range selection for photos and videos, whole-album selection (rename, move items to another album, or delete to Trash), anchored `Select all` on Photos (up to 100 items at a time), move/copy/duplicate/rename, and automatic cleanup of missing items.
- **Full-screen viewer & media playback** — Swipeable viewer with deep zoom for high- and low-resolution images, Motion Photo detection and playback, hardware-decoded video playback with double-tap seek, and EXIF/file details.
- **Privacy & safety** — Biometric or PIN-protected Private Vault that auto-locks when leaving the app, 30-day Trash with restore, and plain confirmation dialogs before moving items to Vault or Trash.
- **Themes & Liquid Glass** — Dedicated **Themes & customizations** screen with `System` / `Dark` / `Light` modes, **True dark (AMOLED)** pure black backgrounds, velocity-gated auto-hiding bars while scrolling, and an optional Liquid Glass style for floating bars and overflow menus with a pinned live preview studio, tint/opacity/blur/edge sliders, hold-and-drag tabs, optional detached search button, and optional glass viewer controls.
- **Storage & backup** — Simple storage overview showing temporary files, motion photo clips, Trash, and other app data with one-tap cleanup, plus **JSON export and import** for appearance and layout settings.

## Downloads

Prebuilt **`arm64-v8a`** release APKs for Android 12+ are available on the [**Releases**](https://github.com/GentleClash/smart_ai_gallery/releases) page.

- Tagged releases (`v*`) are built, signed, and published automatically by GitHub Actions ([`build-apk.yml`](.github/workflows/build-apk.yml)).
- Builds from `main` also upload the `smart-ai-gallery-arm64-apk` artifact in the **Actions** tab.

## Documentation

- [`IDEA.md`](IDEA.md) — Functional requirements, modules, and roadmap.
