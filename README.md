# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed around smooth browsing, practical file management, and privacy.

## Status

**Current release:** [`v1.1.0`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Adds ignored albums (hidden from gallery and skipped by AI indexing), single-image manual Smart Search indexing in the viewer, optional automatic GitHub release update checks (stable releases only, silent offline), a collapsible AI plugin list, live **Smart search** entry on Library, and updated `schemaVersion 2` JSON settings backup. Requires **Android 12+ (`minSdk 31`, `targetSdk 36`)**.

## Features

- **Offline AI smart search (optional)** — Inside **Settings → AI models & plugins**, open **Smart Search using AI** to download **MobileCLIP2 S0** (fast & light) or **S2** (higher accuracy). Files are verified with exact byte sizes and SHA-256 checksums, run completely offline via ONNX Runtime, and index photos automatically while charging and idle (pausing at 41°C, resuming below 38°C) or on demand. Individual photos can also be indexed/re-indexed from the viewer's **More** menu.
- **Fast browsing & smooth navigation** — Multi-core device media indexing, date-grouped timeline, swipeable tabs, smooth transitions across Search, albums, Settings, Themes, Storage, Trash, Vault, and the viewer, pinch-to-zoom grid (2–6 columns), auto-hiding scrollbar with date indicator, and pull-to-refresh.
- **Scoped search** — Dedicated search screens cover **Photos** (combining filename/album matches with offline AI smart search when installed, plus recent 5 search history), **Albums** (album names only), inside individual albums, **Favorites**, and **Settings** (with highlighted query matches).
- **Photos & albums management** — Long-press and glide range selection on both Photos and Albums, **Copy**, **Move**, **Rename**, **Ignore** (hides albums without deleting files and skips them during AI indexing; restorable from **Settings → Ignored albums**), and **Delete** (to 30-day Trash) with inline **Undo** on floating status banners, searchable case-insensitive **Move To / Copy To** album sheets with quick album creation, anchored `Select all` on Photos (up to 100 items at a time), batched media scans, and automatic cleanup of missing items.
- **Full-screen viewer & media playback** — Smooth expanding swipeable viewer with deep zoom for high- and low-resolution images, Motion Photo detection and playback, hardware-decoded video playback with double-tap seek, manual **Index / Re-index for Smart Search** in **More**, and EXIF/file details.
- **Privacy & safety** — Biometric or PIN-protected Private Vault that auto-locks when leaving the app, 30-day Trash with restore, required storage permission setup on launch, and plain Material 3 menus and confirmation dialogs.
- **Themes & Liquid Glass** — Dedicated **Themes & customizations** screen with `System` / `Dark` / `Light` modes, **True dark (AMOLED)** pure black backgrounds with clear card contrast, velocity-gated auto-hiding bars, and an optional Liquid Glass style for floating bars and pills with shared action definitions and a pinned live preview studio (`Nav`, `Select`, and `Albums` bars).
- **Storage, backup & updates** — Storage overview with **AI models & plugins**, **Motion photo clips**, **Image & app cache**, **Trash**, locked **Private Vault** entry, and **Other** app data; **JSON export and import** (`YYYY-MM` dated filenames, includes ignored albums and update preferences); and optional **auto-check for updates** against stable GitHub releases (silent when offline).

## Downloads

Prebuilt **`arm64-v8a`** release APKs for Android 12+ are available on the [**Releases**](https://github.com/GentleClash/smart_ai_gallery/releases) page.

- Tagged releases (`v*`) are built, signed, and published automatically by GitHub Actions ([`build-apk.yml`](.github/workflows/build-apk.yml)).
- Builds from `main` also upload the `smart-ai-gallery-arm64-apk` artifact in the **Actions** tab.

## Documentation

- [`IDEA.md`](IDEA.md) — Functional requirements, modules, and roadmap.
