# Smart AI Gallery

A fast, local-first Android gallery app built with Kotlin and Jetpack Compose, designed as the foundation for on-device AI indexing, semantic search, and privacy-focused media management.

## Status

**Current release:** [`v0.1.2`](https://github.com/GentleClash/smart_ai_gallery/releases/latest) — Module 1 (Core Gallery & File Management). On-device AI features are planned next.

## Highlights (`v0.1.2`)

- **Fast local gallery** — Multi-core `MediaStore` sync with keyset-paginated Room queries, date-grouped timeline, Albums, Favorites, and Library tabs, plus lazy cleanup of stale thumbnails when files are moved or deleted outside the app.
- **Smooth browsing** — Pinch-to-zoom grid (2–6 columns), auto-hiding fast scrollbar with date pill, tap-active-tab scroll-to-top, and scroll-position retention when closing the viewer.
- **Multi-select & file actions** — Long-press + glide range selection, anchored Home `Select all` (up to 100 items from selection) with deselect prompt, move/copy/rename/duplicate, and 30-day Trash with confirmation prompts.
- **Viewer & media formats** — Swipeable deep-zoom viewer (`SubsamplingScaleImageView`), dynamic zoom for small/low-res images, O(1) Motion Photo detection & playback (XMP v1/v2 + SEF `MotionPhoto_Data`), and hardware-decoded video playback with double-tap seek.
- **Privacy & storage** — Biometric/PIN Private Vault (`.nomedia`, auto-locks on minimize, `FLAG_SECURE`), storage profiler with one-tap cache clearing, and auto-dismissing bottom status toasts.

## Downloads

Prebuilt **`arm64-v8a`** release APKs are published on the [**Releases**](https://github.com/GentleClash/smart_ai_gallery/releases) page (R8 minified with shrunk resources, ~6.7 MB).

- Tagged releases (`v*`) are built, signed, and published automatically by GitHub Actions ([`build-apk.yml`](.github/workflows/build-apk.yml)).
- Commit builds on `main` also upload the `smart-ai-gallery-arm64-apk` artifact in the **Actions** tab.

## Docs

- [`IDEA.md`](IDEA.md) — Architecture, modules, functional requirements, database schema, and roadmap.
