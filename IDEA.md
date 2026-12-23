# Smart AI Gallery — Idea & Functional Specification

## 1. Vision
A high-performance, local-first Android gallery application (Android 12–16+) combining responsive media management with a pluggable, multi-domain on-device AI vision pipeline.

Unlike stock OEM galleries that rely on rigid, low-resolution face detectors and opaque background constraints, this app is designed to handle **normal humans**, **heavily styled cosplayers** (wigs, circle lenses, occlusions, color casts), and **2D illustrations / OCs** using dual-head identity routing, content-hash identity tracking (`xxHash64`), and human-in-the-loop cluster controls.

---

## 2. Target Platform & Tech Stack

| Layer | Technology Choice | Purpose & Rationale |
| :--- | :--- | :--- |
| **UI & Presentation** | **Kotlin + Jetpack Compose** (Material 3) | Smooth lazy grids, pinch-to-zoom column transitions, and modern adaptive UI. |
| **Image Loading & Zoom** | **Coil 3** + **`SubsamplingScaleImageView`** (`BitmapRegionDecoder`) | Fast thumbnail caching + tiled deep-zoom for high-res images, GIF, WebP, AVIF, and 10-bit HEIC. |
| **Video Playback** | **AndroidX Media3 (ExoPlayer)** | Hardware-accelerated playback inside the media viewer and embedded Motion Photo support. |
| **Relational Database** | **Room (SQLite)** + **SQLCipher** (for Vault metadata) | Stores file hashes, EXIF metadata, face bounding boxes, cluster graphs, and `MUST_LINK` / `CANNOT_LINK` rules. |
| **Vector Index** | **USearch (JNI/NDK)** or **`sqlite-vec`** | Embedded HNSW vector index for sub-10ms cosine similarity search across 50,000+ vectors. |
| **On-Device ML Runtime** | **ONNX Runtime Mobile (ORT)** (`1.19+`) | Prioritized Execution Providers: **QNN** (Snapdragon NPU) -> **XNNPACK** (ARM FP16/NEON SIMD) -> **NNAPI** (fallback). |
| **Background Scheduling** | **WorkManager** + **Foreground Service** (`mediaProcessing`) | Reliable manual and scheduled indexing across Android background restrictions. |
| **Offline Training Stack** | **Python 3.11 + PyTorch + Ultralytics + ONNX** | PC/GPU scripts for dataset prep, Contrastive Cosplay Adapter training, quantization, and threshold sweeping. |

---

## 3. End-to-End Multi-Domain AI Pipeline Architecture

```text
[Media File Ingested]
   │
   ├─► 1. Fast Content Hash (xxHash64: First 64KB + Middle 64KB + File Size)
   │      └─► Hash exists in DB? ──► YES: Update file_path / is_private flag only (Skip AI!)
   │
   ├─► 2. Decode & Normalize Bitmap (Apply ExifInterface Rotation Matrix)
   │
   ├─► 3. Global Image Analysis (Runs on ALL New Images)
   │      ├─► [MobileCLIP-S2 Vision Encoder (INT8/FP16)] ──► 512-d Semantic Vector (Text-to-Image Search)
   │      └─► [wd-vit-tagger-v3 (INT8/FP16)] ──────────────► Character, Costume & General Tags
   │                                                         + Domain Classification (3D Human/Cosplay vs. 2D Art)
   │
   └─► 4. Universal Head & Face Detection
          ├─► Pass 1: [YOLOv11n-Universal-Face/Head] + [SCRFD-10G_kps] (Default det_thresh = 0.32)
          ├─► Pass 2 (Fallback): If 0 faces on portrait human/cosplay, crop top-center head region at native res & re-run
          │
          └─► 5. Dual-Head Identity Routing (Per Detected Face/Head Box)
                 │
                 ├──► PATH A: 3D Real Human or Cosplayer (is_2d_illustration == false)
                 │       ├─► 5-Point Keypoint Similarity Transform (112x112 RGB)
                 │       │   *(Fallback to padded center crop if landmark score < 0.40)*
                 │       ├─► [AdaFace (IR50) + Contrastive Cosplay Adapter (FP16)]
                 │       └─► 512-d Biometric Vector ──► HNSW Index A (Physical Person / Cosplayer Clusters)
                 │
                 └──► PATH B: 2D Illustration / Anime / OC (is_2d_illustration == true)
                         ├─► Padded Head + Hair Crop (224x224 RGB — preserves bangs, hair & eye silhouette)
                         ├─► [WD-ViT Penultimate Feature Layer / MobileCLIP Crop Embedder]
                         └─► 512-d Visual Character Vector ──► HNSW Index B (2D Character & OC Clusters)
```

---

## 4. Model Specifications & Offline Preparation Blueprint

### 4.1 Model Registry

| Slot ID | Model Name | Input Shape | Output | Quantization | Role |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `det_universal` | `YOLOv11n-FaceHead` (Fine-tuned) | `[1, 3, 640, 640]` | Boxes (`face`, `head`) + Conf | FP16 / INT8 | Catches occluded, tilted, hazy cosplay & 2D anime faces. |
| `det_landmarks` | `SCRFD-10G_kps.onnx` | `[1, 3, 640, 640]` | Box + 5 Keypoints | FP16 | Precise 5-point facial landmark alignment for 3D faces. |
| `emb_biometric` | `AdaFace-IR50` + **Cosplay Adapter** | `[1, 3, 112, 112]` | `[1, 512]` (L2-norm) | **FP16 Only** | Quality-adaptive biometric identity; invariant to wigs/lenses. |
| `tag_character` | `wd-vit-tagger-v3.onnx` | `[1, 3, 448, 448]` | Tag Probs + `[1, 512]` Feat | INT8 (Static QDQ) | Extracts franchise/character names, aesthetics, and 2D features. |
| `emb_semantic` | `MobileCLIP-S2` (Vision + Text) | `[1, 3, 256, 256]` | `[1, 512]` (L2-norm) | INT8 / FP16 | Natural language semantic search across the entire gallery. |

### 4.2 Offline GPU Preparation Tasks
1. **Cosplay Dataset Scrape (~300–600 images):**
   - Collect images across 25–30 cosplayer accounts grouped by `person_id`.
   - Run `wd-vit-tagger-v3` on PC to filter out non-cosplay/2D images and assign `character_id`.
2. **Contrastive Cosplay Adapter Training:**
   - Freeze `AdaFace-IR50` and extract 512-d embeddings `x`.
   - Train a 2-layer Residual MLP Adapter: `z = Normalize(x + W2 * GELU(LayerNorm(W1 * x)))`.
   - Optimize with **Supervised Contrastive Loss (`SupConLoss`)**:
     - *Anchor:* Cosplayer A as Character 1.
     - *Hard Positive:* Cosplayer A as Character 2 (different wig/contacts).
     - *Hard Negative:* Cosplayer B as Character 1 (same wig/character, different person).
   - Fuse the adapter weights directly onto the output node of `AdaFace.onnx` (FP16).
3. **Universal Detector Fine-Tune (~1,500–2,500 images):**
   - Merge subsets of `WiderFace`, `iCartoonFace`, and cosplay images (2 classes: `face`, `head`).
   - Fine-tune `YOLOv11n` with strong rotation (`degrees=60`), erasing/cutout (`erasing=0.4`), and HSV color jitter augmentations.
4. **Calibration & Threshold Sweep:**
   - Quantize `wd-vit-tagger-v3` and `MobileCLIP-S2` to Static INT8 QDQ using a ~150-image calibration set (with FP16 fallback if retrieval overlap drops below 95%).
   - Sweep cosine similarity thresholds `tau` in `[0.30, 0.80]` on a holdout set to output defaults into `model_config.json`.

---

## 5. Modules & Functional Requirements

### Module 1: Core Gallery & File Management
* **FR-1.1 (Multi-Layout Grid & Folders):** All Photos timeline (grouped by date), Folder view, Favorites, and AI Virtual Albums with pinch-to-change column counts (2 to 6 columns). Pause/clear thumbnail cache hook for reclaiming RAM before ML inference.
* **FR-1.2 (Deep-Zoom Media Viewer):** `HorizontalPager` viewer with tiled region decoding (`SubsamplingScaleImageView`), EXIF orientation preservation, animated GIF/WebP/AVIF loops, video playback (`ExoPlayer`), and embedded Android Motion Photos (XMP `MotionPhoto` / `MicroVideoOffset` + OEM trailer MP4 extraction).
* **FR-1.3 (Source Navigation & File Ops):** Copy, Move, Rename, Duplicate, non-destructive EXIF Inspector, and **"Locate in Folder"** (jumps directly to the physical folder and scrolls to the exact item from any search or cluster view).
* **FR-1.4 (Two-Stage Trash Bin):**
  * Moves trashed items to an app-managed `.trash/.nomedia` directory with a configurable 30-day auto-purge `WorkManager` job.
  * Sets `is_trashed = 1` in SQLite—hiding files and their faces from public views/search/clusters without deleting computed embeddings unless permanently purged.
* **FR-1.5 (Biometric Private Vault):**
  * Lock/unlock private albums via `BiometricPrompt` (Fingerprint/Face) + fallback PIN.
  * Moves files to `/storage/emulated/0/Android/media/<pkg>/vault/.nomedia/<file_hash>.<ext>`, deletes the public `MediaStore` row so system/OEM indexers ignore them, and flips `is_private = 1` in SQLite. **Zero re-indexing required; all face/CLIP/WD14 tags stay intact inside Private mode.**
* **FR-1.6 (System-Wide Intent Integration):**
  * **Inbound:** Register `ACTION_VIEW` (external viewer), `ACTION_PICK`, and `ACTION_GET_CONTENT` (use this gallery to pick media in other apps like Discord, Telegram, or Chrome).
  * **Outbound:** Support `ACTION_SEND` (Share), `ACTION_EDIT`, and **"Open With..."** via secure `FileProvider` URIs.

### Module 2: Indexing Engine, Batching & Execution Controls
* **FR-2.1 (Hash-Persistent Identity):** Compute `xxHash64` on file ingestion. File moves, renames, timestamp edits, or Vault transfers never invalidate existing embeddings or manual cluster assignments.
* **FR-2.2 (Tri-Mode Execution Trigger):**
  1. **Manual Foreground Run:** *"Index Unprocessed Now"*, *"Scan Specific Folder"*, and *"Force Re-Index Selection"* via a `mediaProcessing` Foreground Service regardless of charging/battery state.
  2. **Scheduled Background Worker:** User-configurable `WorkManager` job with independent toggles for *Require Charging*, *Require Screen Off*, and *Minimum Battery %*.
  3. **Live MediaStore Observer:** Background `ContentObserver` that queues newly saved or downloaded images automatically.
* **FR-2.3 (Batch Control & Thermal Guard):**
  * Configurable batch sizes (`15`, `50`, `100`, `All`) with a persistent progress notification showing speed (`img/s`), current stage, and Pause/Cancel actions.
  * Automatic thermal throttling: pauses execution above `41.0°C` and resumes at `38.0°C`.
  * Sequential multi-pass runner with bounded producer-consumer queues (`B = 1`) and buffer reuse to stay safe on 8GB RAM devices.

### Module 3: Dual-Head Face Clustering & Human-in-the-Loop UI
* **FR-3.1 (Separated 3D & 2D Identity Tabs):**
  * **People & Cosplayers Tab:** 3D biometric clusters powered by `AdaFace` + Cosplay Adapter (`domain_type = 0`).
  * **Characters & 2D Art Tab:** Character/costume clusters powered by `wd-vit-tagger-v3` tags and 2D head embeddings (`domain_type = 1`).
  * **Cross-Link Badge:** Cosplayer profiles show filter chips for every character they have cosplayed; Character profiles show both 2D illustrations and real-life cosplayers tagged as that character.
* **FR-3.2 (Constrained Incremental Clustering):**
  * Assign new faces to existing cluster centroids when cosine similarity >= `tau_assign`; run constrained clustering (Union-Find / HDBSCAN-style) on ungrouped pools.
  * Live **Clustering Sensitivity Slider** in Settings per domain (`3D` and `2D` independently), with a fast *"Re-run Clustering Only"* action without model re-inference.
* **FR-3.3 (Manual Cluster Governance):**
  * **Merge Clusters:** Multi-select or drag-and-drop two clusters to merge into one identity.
  * **Split / Move Faces:** Select misgrouped photos inside a cluster and move them to another cluster or create a new one.
  * **Persistent Constraint Graph:** Manual merges write `MUST_LINK` edges and manual splits write `CANNOT_LINK` edges in SQLite (with `is_cluster_locked = 1`), guaranteeing future re-indexing never undoes manual fixes.
* **FR-3.4 (Manual Face Box Override):**
  * Draw a manual normalized `[0..1]` bounding box inside the photo viewer over an undetected or heavily occluded face to trigger single-crop embedding extraction and cluster assignment.

### Module 4: Semantic Search & Pluggable Model Manager
* **FR-4.1 (Hybrid Search Bar):** Combine natural language `MobileCLIP-S2` queries (e.g., *"wet glass red lighting"*), `WD14` tag autocomplete (e.g., `raiden_shogun`, `purple_hair`), and Person/Character Cluster filters in one debounced search bar (respecting `is_trashed = 0` and Vault lock state).
* **FR-4.2 (Custom `.onnx` Model Manager — Optional / Power User):**
  * Load custom `.onnx` files from device storage via SAF into any pipeline slot (`det_universal`, `det_landmarks`, `emb_biometric`, `tag_character`, `emb_semantic`), configure input shape (`[1, 3, H, W]`), RGB/BGR order, and mean/std normalization, and trigger a targeted per-slot re-index via bitmask clearing.
* **FR-4.3 (Index Backup & Restore — Optional):**
  * Export/import a `.sgbackup` ZIP archive containing a WAL-checkpointed copy of the Room SQLite DB, USearch `.usearch` HNSW index files, and `model_config.json`, relinking files by `xxHash64` on restore.

---

## 6. Database Schema (`Room` + Vector Store)

```sql
-- 1. Core Media Table (Keyed by xxHash64 so moves/renames never break links)
CREATE TABLE media_files (
    file_hash TEXT PRIMARY KEY NOT NULL,       -- xxHash64 hex string
    media_store_id INTEGER,                    -- Nullable (null when inside Private Vault / Trash)
    file_path TEXT NOT NULL,
    folder_name TEXT NOT NULL,
    mime_type TEXT NOT NULL,
    width INTEGER NOT NULL,
    height INTEGER NOT NULL,
    exif_orientation INTEGER DEFAULT 1,
    date_modified INTEGER NOT NULL,
    is_private INTEGER DEFAULT 0,              -- 1 = In Vault
    is_trashed INTEGER DEFAULT 0,              -- 1 = In Trash Bin
    trashed_at INTEGER,
    is_2d_illustration INTEGER DEFAULT 0,      -- Set by WD14 domain check
    index_status INTEGER DEFAULT 0             -- Bitmask: 1=CLIP, 2=WD14, 4=FaceDet, 8=FaceEmb
);

-- 2. Detected Faces / Heads Table
CREATE TABLE detected_faces (
    face_id INTEGER PRIMARY KEY AUTOINCREMENT,
    file_hash TEXT NOT NULL REFERENCES media_files(file_hash) ON DELETE CASCADE,
    bbox_x1 REAL NOT NULL,                     -- Normalized [0.0 - 1.0] coordinates
    bbox_y1 REAL NOT NULL,
    bbox_x2 REAL NOT NULL,
    bbox_y2 REAL NOT NULL,
    landmarks_json TEXT,                       -- 5-point [x,y] array (nullable for manual/head fallback)
    det_score REAL NOT NULL,
    is_manual_box INTEGER DEFAULT 0,           -- 1 = Drawn by user
    domain_type INTEGER NOT NULL,              -- 0 = 3D Biometric, 1 = 2D Illustration
    cluster_id INTEGER REFERENCES person_clusters(cluster_id) ON DELETE SET NULL,
    is_cluster_locked INTEGER DEFAULT 0        -- 1 = User manually assigned/verified this face
);

-- 3. Person & Character Clusters Table
CREATE TABLE person_clusters (
    cluster_id INTEGER PRIMARY KEY AUTOINCREMENT,
    cluster_name TEXT,                         -- User label (e.g., "Cosplayer A" or "Makima")
    domain_type INTEGER NOT NULL,              -- 0 = 3D Person/Cosplayer, 1 = 2D Character/OC
    cover_face_id INTEGER,
    centroid_blob BLOB NOT NULL,               -- 512-d float32 L2-normalized centroid vector
    face_count INTEGER DEFAULT 0,
    updated_at INTEGER NOT NULL
);

-- 4. Human-in-the-Loop Constraint Graph (Survives Re-Indexing)
CREATE TABLE cluster_constraints (
    constraint_id INTEGER PRIMARY KEY AUTOINCREMENT,
    face_id_a INTEGER NOT NULL REFERENCES detected_faces(face_id) ON DELETE CASCADE,
    face_id_b INTEGER NOT NULL REFERENCES detected_faces(face_id) ON DELETE CASCADE,
    constraint_type INTEGER NOT NULL           -- 1 = MUST_LINK, -1 = CANNOT_LINK
);

-- 5. Character & Aesthetic Tags (From wd-vit-tagger-v3)
CREATE TABLE media_tags (
    file_hash TEXT NOT NULL REFERENCES media_files(file_hash) ON DELETE CASCADE,
    tag_name TEXT NOT NULL,                    -- e.g., "raiden_shogun", "red_eyes", "cosplay"
    tag_category INTEGER NOT NULL,             -- 0 = General, 4 = Character, 9 = Rating/Domain
    confidence REAL NOT NULL,
    PRIMARY KEY (file_hash, tag_name)
);
```

*(512-d `AdaFace`, `2D-Face`, and `MobileCLIP` vectors are stored in memory-mapped HNSW index files via `USearch` — `clip_512.usearch`, `face_3d_512.usearch`, `face_2d_512.usearch` — keyed by `face_id` and deterministic `file_hash` <-> `Long` mapping for fast nearest-neighbor queries.)*

---

## 7. General Android Compatibility Checklist

1. **Permissions Manifest (`AndroidManifest.xml`):**
   - `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` (Android 13+).
   - `MANAGE_EXTERNAL_STORAGE` + `ACTION_REQUEST_MANAGE_MEDIA` (enables silent instant move to Vault/Trash without system confirmation popups).
   - `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PROCESSING` (Android 14/15+ requirement for on-demand AI indexing).
   - `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (reduces aggressive OEM background kills during indexing).
2. **Runtime Execution Provider Auto-Tuner:**
   - On first launch, run a 3-iteration warm-up inference on a dummy tensor across `QNN` -> `XNNPACK (4 threads, FP16)` -> `NNAPI (CPU_DISABLED)` and persist the fastest non-erroring provider in `DataStore`.
3. **Zero-Destructive File Handling:**
   - Never rewrite image headers for tagging; keep all metadata in SQLite so Motion Photos and 10-bit HEIC/AVIF containers remain bit-for-bit untouched.

---

## 8. Phased Implementation Roadmap

1. **Phase 1 — Base Gallery, Hash Sync & Vault:**
   Kotlin + Compose scaffold, storage permissions, `xxHash64` scanner, Room DB, Folder/Timeline grid, Deep-Zoom viewer, Two-Stage Trash Bin, and `.nomedia` Biometric Private Vault.
2. **Phase 2 — Offline Model Prep & Contrastive Adapter (parallel on PC):**
   Collect cosplay dataset, auto-label via `wd-vit-tagger-v3`, train the 2-layer Contrastive Cosplay Adapter on frozen `AdaFace`, quantize models, and export `.onnx` files + `model_config.json`.
3. **Phase 3 — On-Device ONNX Runtime & Foreground Worker:**
   Integrate `onnxruntime-android` and `USearch`, build the sequential batch worker with notification progress + thermal guard, and wire up two-stage face detection and dual-head embeddings.
4. **Phase 4 — Clustering UI, Manual Overrides & Hybrid Search:**
   Build People & Characters tabs, Merge/Split cluster actions (`MUST_LINK` / `CANNOT_LINK`), manual face bounding-box overlay in the viewer, and the unified `MobileCLIP` + `WD14` search bar.
