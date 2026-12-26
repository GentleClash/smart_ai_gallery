# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed as the foundation for on-device AI indexing, semantic search, and privacy-focused media management.

## Status

**Current release:** [`v0.2.2`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Module 1 (Core Gallery & File Management) with modular Themes, AMOLED True Dark, and customizable Liquid Glass Studio. Requires **Android 12+ (`minSdk 31`, `targetSdk 36`)**. On-device AI features are planned next.

## Highlights (`v0.2.2`)

- **Themes & Liquid Glass Studio** — Segregated **`Themes & customizations`** screen in Settings with **`System` / `Dark` / `Light`** themes plus **`True dark (AMOLED)`** (`#000000`). Liquid Glass (`Kyant0/AndroidLiquidGlass` `backdrop:1.0.0`, genuine AGSL lens refraction + optional 7-tap chromatic dispersion) stays strictly on floating chrome, opens in a floating dialog with a **pinned live preview**, and includes tint swatches, opacity, blur, light edge, round pill ends, nav bar height/width/button spacing/bottom margin sliders, spring-damped **hold-and-drag lifted glass tabs**, optional **detached circular glass search pill**, and an opt-in toggle for the **viewer bottom action bar** (keeping the `More` sheet plain and readable).
- **Navigation & scroll polish** — Optional **hide bars while scrolling**, full-width clickable top bar search target on Photos, system Back returns cleanly from search results to Home, and pull-to-refresh circular progress arrow on Photos, Albums, and Favorites.
- **Search caching & fast local gallery** — Caches the last 5 search keywords in DataStore plus a bounded 5-query LRU result cache invalidated on any media/tag change or scan. Multi-core `MediaStore` sync with keyset-paginated Room queries, pinch-to-zoom grid (2–6 columns), auto-hiding fast scrollbar with date pill, scroll-position retention when closing the viewer, and lazy cleanup of stale thumbnails.
- **Multi-select & file actions** — Long-press + glide range selection, anchored Home `Select all` (up to 100 items from selection) with deselect prompt, move/copy/rename/duplicate, and 30-day Trash with confirmation prompts.
- **Viewer & media formats** — Swipeable deep-zoom viewer (`SubsamplingScaleImageView`), dynamic zoom for small/low-res images, O(1) Motion Photo detection & playback (XMP v1/v2 + SEF `MotionPhoto_Data`), and hardware-decoded video playback with double-tap seek.
- **Privacy & storage** — Biometric/PIN Private Vault (`.nomedia`, auto-locks on minimize, `FLAG_SECURE`), storage profiler with one-tap cache clearing (including read-only `App settings & jobs` accounting), and auto-dismissing bottom status toasts.

## Downloads

Prebuilt **`arm64-v8a`** release APKs (Android 12+) are published on the [**Releases**](https://github.com/GentleClash/smart_ai_gallery/releases) page (R8 minified with shrunk resources, ~9.1 MiB with uncompressed `classes.dex` and native libraries for direct memory-mapping on Android 12+).

- Tagged releases (`v*`) are built, signed, and published automatically by GitHub Actions ([`build-apk.yml`](.github/workflows/build-apk.yml)).
- Commit builds on `main` also upload the `smart-ai-gallery-arm64-apk` artifact in the **Actions** tab.

## Docs

- [`IDEA.md`](IDEA.md) — Architecture, modules, functional requirements, database schema, and roadmap.
