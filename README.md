# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed as the foundation for on-device AI indexing, semantic search, and privacy-focused media management.

## Status

**Current release:** [`v0.2.1`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Module 1 (Core Gallery & File Management) with customizable Liquid Glass Studio chrome. Requires **Android 12+ (`minSdk 31`, `targetSdk 36`)**. On-device AI features are planned next.

## Highlights (`v0.2.1`)

- **Customizable Liquid Glass Studio** — Genuine AGSL curved-lens refraction, specular highlights, and optional 7-tap chromatic dispersion via [`Kyant0/AndroidLiquidGlass`](https://github.com/Kyant0/AndroidLiquidGlass) (`backdrop:1.0.0`) strictly on floating bars, menus, sheets, dialogs, and toast pills (never on thumbnails, grids, album covers, the full-screen viewer, or the Private Vault). Includes a live interactive preview in Settings with tint color swatches, opacity, blur, light edge, round pill ends, nav height/width/button spacing/bottom margin sliders, and spring-damped **hold-and-drag lifted glass tabs**.
- **Search UX & caching** — System Back returns cleanly from search results to Home, caches the last 5 search keywords (persisted in DataStore) plus a bounded in-memory 5-query result cache automatically invalidated on any media/tag change or scan.
- **Pull-to-refresh & smooth browsing** — Pull-down circular progress arrow gesture refreshes media on Photos, Albums, and Favorites. Includes pinch-to-zoom grid (2–6 columns), auto-hiding fast scrollbar with date pill, tap-active-tab scroll-to-top, and scroll-position retention when closing the viewer.
- **Fast local gallery** — Multi-core `MediaStore` sync with keyset-paginated Room queries, date-grouped timeline, Albums, Favorites, and Library tabs, plus lazy cleanup of stale thumbnails when files are moved or deleted outside the app.
- **Multi-select & file actions** — Long-press + glide range selection, anchored Home `Select all` (up to 100 items from selection) with deselect prompt, move/copy/rename/duplicate, and 30-day Trash with confirmation prompts.
- **Viewer & media formats** — Swipeable deep-zoom viewer (`SubsamplingScaleImageView`), dynamic zoom for small/low-res images, O(1) Motion Photo detection & playback (XMP v1/v2 + SEF `MotionPhoto_Data`), and hardware-decoded video playback with double-tap seek.
- **Privacy & storage** — Biometric/PIN Private Vault (`.nomedia`, auto-locks on minimize, `FLAG_SECURE`), storage profiler with one-tap cache clearing (including read-only `App settings & jobs` accounting), and auto-dismissing bottom status toasts.

## Downloads

Prebuilt **`arm64-v8a`** release APKs (Android 12+) are published on the [**Releases**](https://github.com/GentleClash/smart_ai_gallery/releases) page (R8 minified with shrunk resources, ~9.0 MB with uncompressed `classes.dex` and native libraries for direct memory-mapping on Android 12+).

- Tagged releases (`v*`) are built, signed, and published automatically by GitHub Actions ([`build-apk.yml`](.github/workflows/build-apk.yml)).
- Commit builds on `main` also upload the `smart-ai-gallery-arm64-apk` artifact in the **Actions** tab.

## Docs

- [`IDEA.md`](IDEA.md) — Architecture, modules, functional requirements, database schema, and roadmap.
