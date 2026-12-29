# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed around smooth browsing, practical file management, privacy, and optional offline AI search.

## Status

**Current release:** [`v2.1.1`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Upgrades **Search** with full media & album glide selection, shared action bars, scroll-paginated Smart Search results, a higher-precision `0.20` default similarity threshold, and live pruning of trashed/vaulted/deleted items; adds **ONNX session mutual exclusion** with pause/auto-resume around Search and guarded indexing controls; and centralizes search defaults. Requires **Android 12+ (`minSdk 31`, `targetSdk 36`, `arm64-v8a`)**.

## Features

- **Offline text recognition / OCR (optional)** — Download the **English Fast (~16 MB FP32)** pack inside **Settings → AI models & plugins** to make screenshots, receipts, and documents searchable by text completely offline. Powered by `PP-OCRv6_tiny_det_onnx`, confidence-gated `PP-LCNet_x1_0_textline_ori_onnx` (handles rotated and upside-down lines), and `en_PP-OCRv5_mobile_rec_onnx` (English, digits, symbols, and accented Latin). Long scrolling screenshots are processed in overlapping vertical tiles with deduplication. Uninstalling the plugin removes extracted text data and resets its indexing state.
- **Offline semantic photo search (optional)** — Inside **Settings → AI models & plugins → Smart Search using AI**, download **MobileCLIP2 S0** (fast & light) or **S2** (higher accuracy). All model files are pinned with exact byte sizes and SHA-256 verification and run fully offline via ONNX Runtime.
- **Smart background & automatic indexing** — A unified indexing panel in **Settings → AI models & plugins** tracks progress for every installed AI plugin, shows **Stop indexing** while running and a clear **Scheduled** state when idle scheduling is enabled, and coordinates with Search so Vision/OCR and Text ONNX sessions never overlap in RAM (manual runs pause while searching and auto-resume when Search closes). Large backlogs run while charging, idle, and cool (pausing at 41°C and resuming below 38°C) or on demand, while small bursts of newly added photos (≤20 non-ignored images) trigger debounced exact-hash micro-batches automatically. Individual photos can also be indexed or re-indexed from the viewer's **More** menu.
- **Unified, privacy-safe scoped search** — Dedicated search screens cover **Photos** (merging filename/folder matches, extracted OCR text matches with subtle snippet pills, and paginated MobileCLIP2 semantic hits that load incrementally as you scroll, plus recent 5 search history), **Albums** (album names only), inside individual albums, **Favorites**, and **Settings** (with highlighted query matches). Supports long-press & glide range selection with full batch actions, live removal of trashed/vaulted/deleted items (restored immediately on **Undo**), and strict exclusion of Private Vault, Trash, and ignored folders.
- **Fast browsing & smooth navigation** — Multi-core device media indexing, date-grouped timeline, swipeable tabs, smooth transitions across screens and the viewer, pinch-to-zoom grid (2–6 columns), auto-hiding scrollbar with date indicator, and pull-to-refresh.
- **Photos & albums management** — Long-press and glide range selection on both Photos and Albums, **Copy**, **Move**, **Rename**, **Ignore** (hides albums without deleting files and skips them during AI indexing; restorable from **Settings → Ignored albums**), and **Delete** (to 30-day Trash) with inline **Undo** on floating status banners, searchable case-insensitive **Move To / Copy To** album sheets with quick album creation, anchored `Select all` on Photos (up to 100 items at a time), and automatic cleanup of missing items.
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
