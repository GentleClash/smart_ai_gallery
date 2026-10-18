import React, { useState, useMemo } from 'react';
import {
  Grid,
  Folder,
  Heart,
  Sparkles,
  Lock,
  Unlock,
  Trash2,
  Search,
  ZoomIn,
  ZoomOut,
  Info,
  FolderOpen,
  Copy,
  FolderInput,
  Edit3,
  Share2,
  ExternalLink,
  Fingerprint,
  RefreshCw,
  Code2,
  Database,
  Play,
  RotateCcw,
  ShieldCheck,
  CheckCircle2,
  X,
  SlidersHorizontal,
  Smartphone
} from 'lucide-react';

interface MediaTag {
  tagName: string;
  tagCategory: number; // 0 = General, 4 = Character, 9 = Rating/Domain
  confidence: number;
}

interface MediaFileRecord {
  fileHash: string;          // xxHash64 16-char hex primary key
  mediaStoreId: number | null;
  fileName: string;
  filePath: string;
  folderName: string;
  originalFolderName?: string;
  mimeType: string;
  width: number;
  height: number;
  exifOrientation: number;
  dateModified: number;
  isPrivate: number;         // 1 = In .nomedia Biometric Vault
  isTrashed: number;         // 1 = In Two-Stage Trash Bin
  trashedAt: number | null;
  is2dIllustration: number;  // 0 = 3D Human/Cosplayer, 1 = 2D Art/OC
  indexStatus: number;       // Bitmask: 1=CLIP, 2=WD14, 4=FaceDet, 8=FaceEmb (15 = Full)
  isFavorite: number;
  fileSizeMB: number;
  isMotionPhoto: number;
  cameraModel: string;
  lensInfo: string;
  exposureInfo: string;
  colorSpace: string;
  previewUrl: string;
  tags: MediaTag[];
}

const INITIAL_MEDIA: MediaFileRecord[] = [
  {
    fileHash: '9f8e7d6c5b4a3210',
    mediaStoreId: 1001,
    fileName: '20261018_Cosplay_Raiden_01.jpg',
    filePath: '/storage/emulated/0/DCIM/Camera/20261018_Cosplay_Raiden_01.jpg',
    folderName: 'Camera',
    mimeType: 'image/jpeg',
    width: 4000,
    height: 6000,
    exifOrientation: 1,
    dateModified: Date.now() - 3600_000,
    isPrivate: 0,
    isTrashed: 0,
    trashedAt: null,
    is2dIllustration: 0,
    indexStatus: 15,
    isFavorite: 1,
    fileSizeMB: 14.82,
    isMotionPhoto: 1,
    cameraModel: 'Samsung SM-S928B (Galaxy S24 Ultra)',
    lensInfo: '23mm f/1.7 OIS (200MP Adaptive Pixel)',
    exposureInfo: '1/320s • ISO 64 • 0.0 EV',
    colorSpace: 'Display P3 (Super HDR)',
    previewUrl: 'https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&w=1000&q=85',
    tags: [
      { tagName: 'raiden_shogun', tagCategory: 4, confidence: 0.96 },
      { tagName: 'cosplay', tagCategory: 0, confidence: 0.99 },
      { tagName: 'purple_wig', tagCategory: 0, confidence: 0.94 },
      { tagName: 'circle_lenses', tagCategory: 0, confidence: 0.91 }
    ]
  },
  {
    fileHash: '4a7b8c9d1e2f3051',
    mediaStoreId: 1002,
    fileName: 'Makima_Studio_Portrait_10bit.heic',
    filePath: '/storage/emulated/0/Pictures/CosplayShoots/Makima_Studio_Portrait_10bit.heic',
    folderName: 'CosplayShoots',
    mimeType: 'image/heic',
    width: 4500,
    height: 6000,
    exifOrientation: 1,
    dateModified: Date.now() - 7200_000,
    isPrivate: 0,
    isTrashed: 0,
    trashedAt: null,
    is2dIllustration: 0,
    indexStatus: 15,
    isFavorite: 1,
    fileSizeMB: 18.34,
    isMotionPhoto: 0,
    cameraModel: 'Sony ILCE-7RM5 + 85mm f/1.4 GM II',
    lensInfo: '85mm f/1.4',
    exposureInfo: '1/500s • ISO 100 • -0.3 EV',
    colorSpace: '10-bit HEIC BT.2020 HLG',
    previewUrl: 'https://images.unsplash.com/photo-1517841905240-472988babdf9?auto=format&fit=crop&w=1000&q=85',
    tags: [
      { tagName: 'makima_(chainsaw_man)', tagCategory: 4, confidence: 0.97 },
      { tagName: 'cosplay', tagCategory: 0, confidence: 0.98 },
      { tagName: 'yellow_ringed_eyes', tagCategory: 0, confidence: 0.95 }
    ]
  },
  {
    fileHash: '7c2d9e1a4f6b8033',
    mediaStoreId: 1003,
    fileName: 'Raiden_Shogun_2D_KeyVisual.png',
    filePath: '/storage/emulated/0/Pictures/Illustrations_2D/Raiden_Shogun_2D_KeyVisual.png',
    folderName: 'Illustrations_2D',
    mimeType: 'image/png',
    width: 3840,
    height: 5120,
    exifOrientation: 1,
    dateModified: Date.now() - 14400_000,
    isPrivate: 0,
    isTrashed: 0,
    trashedAt: null,
    is2dIllustration: 1,
    indexStatus: 15,
    isFavorite: 0,
    fileSizeMB: 11.20,
    isMotionPhoto: 0,
    cameraModel: 'Clip Studio Paint EX (Exported PNG)',
    lensInfo: 'N/A (2D Illustration)',
    exposureInfo: 'N/A',
    colorSpace: 'sRGB IEC61966-2.1',
    previewUrl: 'https://images.unsplash.com/photo-1579783902614-a3fb3927b675?auto=format&fit=crop&w=1000&q=85',
    tags: [
      { tagName: 'raiden_shogun', tagCategory: 4, confidence: 0.99 },
      { tagName: '2d_illustration', tagCategory: 9, confidence: 0.99 },
      { tagName: 'lightning_glow', tagCategory: 0, confidence: 0.93 }
    ]
  },
  {
    fileHash: '2e5f8a3c9b1d4077',
    mediaStoreId: 1004,
    fileName: '20261017_Seoul_Night_Portrait.jpg',
    filePath: '/storage/emulated/0/DCIM/Camera/20261017_Seoul_Night_Portrait.jpg',
    folderName: 'Camera',
    mimeType: 'image/jpeg',
    width: 4000,
    height: 5000,
    exifOrientation: 6,
    dateModified: Date.now() - 28800_000,
    isPrivate: 0,
    isTrashed: 0,
    trashedAt: null,
    is2dIllustration: 0,
    indexStatus: 15,
    isFavorite: 0,
    fileSizeMB: 9.65,
    isMotionPhoto: 1,
    cameraModel: 'Samsung SM-S928B (Galaxy S24 Ultra)',
    lensInfo: '115mm f/3.4 5x Periscope Telephoto',
    exposureInfo: '1/125s • ISO 250 • 0.0 EV',
    colorSpace: 'Display P3',
    previewUrl: 'https://images.unsplash.com/photo-1524504388940-b1c1722653e1?auto=format&fit=crop&w=1000&q=85',
    tags: [
      { tagName: '3d_human_portrait', tagCategory: 9, confidence: 0.99 },
      { tagName: 'wet_glass_red_lighting', tagCategory: 0, confidence: 0.89 },
      { tagName: 'bokeh', tagCategory: 0, confidence: 0.92 }
    ]
  },
  {
    fileHash: '6d1a9f4e8c2b7099',
    mediaStoreId: 1005,
    fileName: 'OC_Cyberpunk_Sheet_v4.webp',
    filePath: '/storage/emulated/0/Pictures/Illustrations_2D/OC_Cyberpunk_Sheet_v4.webp',
    folderName: 'Illustrations_2D',
    mimeType: 'image/webp',
    width: 3200,
    height: 4800,
    exifOrientation: 1,
    dateModified: Date.now() - 43200_000,
    isPrivate: 0,
    isTrashed: 0,
    trashedAt: null,
    is2dIllustration: 1,
    indexStatus: 15,
    isFavorite: 1,
    fileSizeMB: 6.41,
    isMotionPhoto: 0,
    cameraModel: 'Procreate 5.3 Lossless WebP',
    lensInfo: 'N/A (2D Original Character)',
    exposureInfo: 'N/A',
    colorSpace: 'Display P3',
    previewUrl: 'https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?auto=format&fit=crop&w=1000&q=85',
    tags: [
      { tagName: 'original_character', tagCategory: 4, confidence: 0.95 },
      { tagName: '2d_illustration', tagCategory: 9, confidence: 0.99 },
      { tagName: 'silver_hair', tagCategory: 0, confidence: 0.91 }
    ]
  },
  {
    fileHash: '8b3c1d7e5a9f2044',
    mediaStoreId: 1006,
    fileName: '2B_Nier_Con_Hall_Shot.avif',
    filePath: '/storage/emulated/0/Pictures/CosplayShoots/2B_Nier_Con_Hall_Shot.avif',
    folderName: 'CosplayShoots',
    mimeType: 'image/avif',
    width: 4000,
    height: 6000,
    exifOrientation: 1,
    dateModified: Date.now() - 86400_000,
    isPrivate: 0,
    isTrashed: 0,
    trashedAt: null,
    is2dIllustration: 0,
    indexStatus: 15,
    isFavorite: 0,
    fileSizeMB: 7.88,
    isMotionPhoto: 0,
    cameraModel: 'Samsung SM-S928B (Galaxy S24 Ultra)',
    lensInfo: '50mm f/1.9 2x Optical Quality',
    exposureInfo: '1/180s • ISO 125 • +0.3 EV',
    colorSpace: '10-bit AVIF HDR10',
    previewUrl: 'https://images.unsplash.com/photo-1544005313-94ddf0286df2?auto=format&fit=crop&w=1000&q=85',
    tags: [
      { tagName: 'yorha_no_2_type_b', tagCategory: 4, confidence: 0.96 },
      { tagName: 'blindfold_occlusion', tagCategory: 0, confidence: 0.94 },
      { tagName: 'cosplay', tagCategory: 0, confidence: 0.98 }
    ]
  }
];

type TabId = 'TIMELINE' | 'FOLDERS' | 'FAVORITES' | 'AI_ALBUMS' | 'VAULT' | 'TRASH' | 'ARCHITECTURE';

export default function App() {
  const [mediaList, setMediaList] = useState<MediaFileRecord[]>(INITIAL_MEDIA);
  const [activeTab, setActiveTab] = useState<TabId>('TIMELINE');
  const [gridColumns, setGridColumns] = useState<number>(3); // FR-1.1: 2 to 6 columns
  const [selectedFolder, setSelectedFolder] = useState<string | null>(null);
  const [highlightedHash, setHighlightedHash] = useState<string | null>(null);
  const [virtualDomain, setVirtualDomain] = useState<number>(0); // 0 = 3D Human/Cosplay, 1 = 2D Art
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [activeViewerHash, setActiveViewerHash] = useState<string | null>(null);
  const [zoomScale, setZoomScale] = useState<number>(1);
  const [playingMotionPhoto, setPlayingMotionPhoto] = useState<boolean>(false);
  const [showExifDrawer, setShowExifDrawer] = useState<boolean>(true);
  const [vaultUnlocked, setVaultUnlocked] = useState<boolean>(false);
  const [pinInput, setPinInput] = useState<string>('');
  const [pinError, setPinError] = useState<string | null>(null);
  const [pickerIntentMode, setPickerIntentMode] = useState<boolean>(false);
  const [toastMsg, setToastMsg] = useState<string | null>(
    'Module 1 Ready: xxHash64 Content Engine + Room SQLite + Deep-Zoom + .nomedia Biometric Vault'
  );
  const [renameModalText, setRenameModalText] = useState<string>('');
  const [showRenameModal, setShowRenameModal] = useState<boolean>(false);

  const triggerToast = (msg: string) => {
    setToastMsg(msg);
  };

  // Filtered views matching GalleryDao.kt
  const publicMedia = useMemo(
    () => mediaList.filter((m) => m.isPrivate === 0 && m.isTrashed === 0),
    [mediaList]
  );

  const timelineItems = useMemo(() => {
    if (!searchQuery.trim()) return publicMedia;
    const q = searchQuery.toLowerCase();
    return publicMedia.filter(
      (m) =>
        m.fileName.toLowerCase().includes(q) ||
        m.folderName.toLowerCase().includes(q) ||
        m.fileHash.includes(q) ||
        m.tags.some((t) => t.tagName.toLowerCase().includes(q))
    );
  }, [publicMedia, searchQuery]);

  const folderSummaries = useMemo(() => {
    const map = new Map<string, { folderName: string; count: number; cover: MediaFileRecord }>();
    for (const item of publicMedia) {
      const existing = map.get(item.folderName);
      if (!existing) {
        map.set(item.folderName, { folderName: item.folderName, count: 1, cover: item });
      } else {
        existing.count += 1;
      }
    }
    return Array.from(map.values());
  }, [publicMedia]);

  const folderItems = useMemo(
    () => (selectedFolder ? publicMedia.filter((m) => m.folderName === selectedFolder) : []),
    [publicMedia, selectedFolder]
  );

  const favoriteItems = useMemo(
    () => publicMedia.filter((m) => m.isFavorite === 1),
    [publicMedia]
  );

  const aiAlbumItems = useMemo(
    () => publicMedia.filter((m) => m.is2dIllustration === virtualDomain),
    [publicMedia, virtualDomain]
  );

  const vaultItems = useMemo(
    () => mediaList.filter((m) => m.isPrivate === 1 && m.isTrashed === 0),
    [mediaList]
  );

  const trashedItems = useMemo(
    () => mediaList.filter((m) => m.isTrashed === 1),
    [mediaList]
  );

  const activeViewerMedia = useMemo(
    () => mediaList.find((m) => m.fileHash === activeViewerHash) || null,
    [mediaList, activeViewerHash]
  );

  // FR-1.3: Locate in Folder
  const handleLocateInFolder = (media: MediaFileRecord) => {
    setActiveViewerHash(null);
    setZoomScale(1);
    setActiveTab('FOLDERS');
    setSelectedFolder(media.folderName);
    setHighlightedHash(media.fileHash);
    triggerToast(
      `Located "${media.fileName}" in /${media.folderName} (xxHash64: ${media.fileHash.slice(0, 8)}…)`
    );
  };

  // FR-1.3: Move File (Preserves xxHash64 & AI Embeddings)
  const handleMoveToFolder = (fileHash: string, targetFolder: string) => {
    setMediaList((prev) =>
      prev.map((m) =>
        m.fileHash === fileHash
          ? {
              ...m,
              folderName: targetFolder,
              filePath: `/storage/emulated/0/Pictures/${targetFolder}/${m.fileName}`
            }
          : m
      )
    );
    triggerToast(
      `Moved to /${targetFolder} • xxHash64 (${fileHash.slice(0, 8)}…) unchanged → Skip AI Re-Index!`
    );
  };

  // FR-1.3: Rename File (Preserves xxHash64 & AI Embeddings)
  const handleRenameFile = (fileHash: string, newBaseName: string) => {
    if (!newBaseName.trim()) return;
    setMediaList((prev) =>
      prev.map((m) => {
        if (m.fileHash !== fileHash) return m;
        const ext = m.fileName.split('.').pop() || 'jpg';
        const cleanName = newBaseName.endsWith(`.${ext}`)
          ? newBaseName.trim()
          : `${newBaseName.trim()}.${ext}`;
        const parentDir = m.filePath.substring(0, m.filePath.lastIndexOf('/'));
        return {
          ...m,
          fileName: cleanName,
          filePath: `${parentDir}/${cleanName}`
        };
      })
    );
    setShowRenameModal(false);
    triggerToast(`Renamed file • xxHash64 (${fileHash.slice(0, 8)}…) unchanged → 0 AI Re-Index!`);
  };

  // FR-1.3: Duplicate / Copy File
  const handleDuplicateFile = (media: MediaFileRecord, targetFolder?: string) => {
    const suffix = Math.floor(1000 + Math.random() * 9000);
    const derivedHash = (
      BigInt('0x' + media.fileHash) ^ BigInt(suffix * 65537)
    )
      .toString(16)
      .padStart(16, '0')
      .slice(0, 16);
    const parts = media.fileName.split('.');
    const ext = parts.pop() || 'jpg';
    const copyName = `${parts.join('.')}_copy_${suffix}.${ext}`;
    const destFolder = targetFolder || media.folderName;
    const copyRecord: MediaFileRecord = {
      ...media,
      fileHash: derivedHash,
      mediaStoreId: (media.mediaStoreId || 1000) + suffix,
      fileName: copyName,
      folderName: destFolder,
      filePath: `/storage/emulated/0/Pictures/${destFolder}/${copyName}`,
      dateModified: Date.now()
    };
    setMediaList((prev) => [copyRecord, ...prev]);
    triggerToast(
      `${targetFolder ? `Copied to /${destFolder}` : 'Duplicated in folder'} (New xxHash64: ${derivedHash.slice(0, 8)}…)`
    );
  };

  // FR-1.4: Two-Stage Trash Bin
  const handleMoveToTrash = (fileHash: string) => {
    setMediaList((prev) =>
      prev.map((m) =>
        m.fileHash === fileHash
          ? { ...m, isTrashed: 1, trashedAt: Date.now() }
          : m
      )
    );
    setActiveViewerHash(null);
    triggerToast(
      `is_trashed = 1 set in SQLite • Hidden from search/clusters, embeddings preserved for 30 days.`
    );
  };

  const handleRestoreFromTrash = (fileHash: string) => {
    setMediaList((prev) =>
      prev.map((m) =>
        m.fileHash === fileHash ? { ...m, isTrashed: 0, trashedAt: null } : m
      )
    );
    triggerToast(`Restored from Trash • All CLIP/WD14/AdaFace embeddings immediately active.`);
  };

  const handlePurgeTrash = (fileHash?: string) => {
    setMediaList((prev) =>
      prev.filter((m) => (fileHash ? m.fileHash !== fileHash : m.isTrashed !== 1))
    );
    triggerToast(`Permanently purged from disk & Room SQLite + HNSW vector index.`);
  };

  // FR-1.5: Biometric Private Vault (.nomedia)
  const handleMoveToVault = (fileHash: string) => {
    setMediaList((prev) =>
      prev.map((m) =>
        m.fileHash === fileHash
          ? {
              ...m,
              isPrivate: 1,
              mediaStoreId: null,
              originalFolderName: m.folderName,
              folderName: 'Vault (.nomedia)',
              filePath: `/storage/emulated/0/Android/media/com.smartgallery/vault/.nomedia/${m.fileName}`
            }
          : m
      )
    );
    setActiveViewerHash(null);
    triggerToast(
      `Moved to /Android/media/com.smartgallery/vault/.nomedia/ • Public MediaStore row deleted (Samsung CMH blocked) • Zero re-indexing!`
    );
  };

  const handleRestoreFromVault = (fileHash: string) => {
    setMediaList((prev) =>
      prev.map((m) => {
        if (m.fileHash !== fileHash) return m;
        const restoredFolder = m.originalFolderName || 'Camera';
        return {
          ...m,
          isPrivate: 0,
          mediaStoreId: Math.floor(2000 + Math.random() * 900),
          folderName: restoredFolder,
          filePath: `/storage/emulated/0/DCIM/${restoredFolder}/${m.fileName}`
        };
      })
    );
    setActiveViewerHash(null);
    triggerToast(`Restored from .nomedia Vault to public folder • xxHash64 & AI vectors intact!`);
  };

  const handleToggleFavorite = (fileHash: string) => {
    setMediaList((prev) =>
      prev.map((m) =>
        m.fileHash === fileHash ? { ...m, isFavorite: m.isFavorite === 1 ? 0 : 1 } : m
      )
    );
  };

  const handleMediaCardClick = (media: MediaFileRecord) => {
    if (pickerIntentMode) {
      triggerToast(
        `ACTION_PICK / ACTION_GET_CONTENT Result -> content://com.smartgallery.fileprovider/external_storage/${media.fileName} (RESULT_OK returned to calling app)`
      );
      return;
    }
    setActiveViewerHash(media.fileHash);
    setZoomScale(1);
    setPlayingMotionPhoto(false);
  };

  return (
    <div className="min-h-screen bg-[#090A0F] text-gray-100 flex flex-col">
      {/* Top OneUI Header */}
      <header className="sticky top-0 z-30 bg-[#090A0F]/90 backdrop-blur-xl border-b border-white/10 px-4 py-3">
        <div className="max-w-7xl mx-auto flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-gradient-to-br from-indigo-500 via-cyan-500 to-emerald-400 flex items-center justify-center shadow-lg shadow-indigo-500/20">
              <Smartphone className="w-5 h-5 text-slate-950 stroke-[2.4]" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-lg font-bold tracking-tight text-white">
                  Smart AI Gallery
                </h1>
                <span className="text-[11px] font-mono uppercase px-2 py-0.5 rounded-full bg-indigo-500/20 text-indigo-300 border border-indigo-500/30">
                  Module 1 • OneUI Engine
                </span>
              </div>
              <p className="text-xs text-gray-400 font-mono">
                xxHash64 Fast Content Hash • Tiled Deep-Zoom • Two-Stage Trash • Biometric .nomedia Vault
              </p>
            </div>
          </div>

          {/* Interactive Controls: Pinch Column Stepper (2..6), Inbound Intent Simulator */}
          <div className="flex flex-wrap items-center gap-2">
            {/* FR-1.1 Pinch-to-Change Column Count (2 to 6) */}
            <div className="flex items-center gap-1.5 bg-[#12141D] border border-white/10 rounded-xl px-3 py-1.5">
              <Grid className="w-3.5 h-3.5 text-cyan-400" />
              <span className="text-xs text-gray-300 font-medium mr-1">Grid Cols:</span>
              {[2, 3, 4, 5, 6].map((col) => (
                <button
                  key={col}
                  onClick={() => setGridColumns(col)}
                  className={`w-6 h-6 rounded-lg text-xs font-mono font-semibold transition ${
                    gridColumns === col
                      ? 'bg-indigo-600 text-white shadow-sm'
                      : 'text-gray-400 hover:bg-white/5 hover:text-white'
                  }`}
                  title={`Set ${col} columns (Pinch-to-Zoom FR-1.1)`}
                >
                  {col}
                </button>
              ))}
            </div>

            {/* FR-1.6 Inbound Intent Simulator (ACTION_PICK / ACTION_GET_CONTENT) */}
            <button
              onClick={() => {
                setPickerIntentMode((v) => !v);
                triggerToast(
                  !pickerIntentMode
                    ? 'Simulated Inbound ACTION_PICK / ACTION_GET_CONTENT (Discord / Telegram / Chrome)'
                    : 'Exited Inbound Picker Intent Mode'
                );
              }}
              className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-medium border transition ${
                pickerIntentMode
                  ? 'bg-amber-500/20 border-amber-400/50 text-amber-200'
                  : 'bg-[#12141D] border-white/10 text-gray-300 hover:border-white/20'
              }`}
            >
              <ExternalLink className="w-3.5 h-3.5" />
              {pickerIntentMode ? 'ACTION_PICK Mode: ON' : 'Simulate ACTION_PICK'}
            </button>

            <button
              onClick={() =>
                triggerToast(
                  `Scanned MediaStore: ${mediaList.length} files verified via xxHash64 (First 64KB + Middle 64KB + File Size) in 1.8ms`
                )
              }
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-medium bg-cyan-500/15 text-cyan-300 border border-cyan-500/30 hover:bg-cyan-500/25 transition"
            >
              <RefreshCw className="w-3.5 h-3.5" />
              Sync & Hash
            </button>
          </div>
        </div>
      </header>

      {/* Status Toast Banner */}
      {toastMsg && (
        <div className="bg-indigo-950/70 border-b border-indigo-500/30 px-4 py-2">
          <div className="max-w-7xl mx-auto flex items-center justify-between gap-2 text-xs text-indigo-200 font-mono">
            <div className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-cyan-400 shrink-0" />
              <span>{toastMsg}</span>
            </div>
            <button
              onClick={() => setToastMsg(null)}
              className="text-gray-400 hover:text-white"
            >
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        </div>
      )}

      {/* Inbound Picker Banner (FR-1.6) */}
      {pickerIntentMode && (
        <div className="bg-amber-500/15 border-b border-amber-500/40 px-4 py-2 text-xs text-amber-200">
          <div className="max-w-7xl mx-auto flex items-center justify-between">
            <span>
              <strong>FR-1.6 Inbound Intent Active (`ACTION_PICK` / `ACTION_GET_CONTENT`):</strong>{' '}
              Use search, AI tags, or folders below and click any image to return its secure{' '}
              <code className="font-mono bg-black/30 px-1.5 py-0.5 rounded">FileProvider</code> URI to Discord/Telegram/Chrome.
            </span>
          </div>
        </div>
      )}

      {/* Navigation Tabs */}
      <div className="bg-[#12141D] border-b border-white/10 px-4">
        <div className="max-w-7xl mx-auto flex items-center gap-1 overflow-x-auto py-2">
          {[
            { id: 'TIMELINE', label: `Timeline (${publicMedia.length})`, icon: Grid },
            { id: 'FOLDERS', label: `Folders (${folderSummaries.length})`, icon: Folder },
            { id: 'FAVORITES', label: `Favorites (${favoriteItems.length})`, icon: Heart },
            { id: 'AI_ALBUMS', label: 'AI Virtual Albums', icon: Sparkles },
            { id: 'VAULT', label: `Private Vault (${vaultItems.length})`, icon: Lock },
            { id: 'TRASH', label: `Trash Bin (${trashedItems.length})`, icon: Trash2 },
            { id: 'ARCHITECTURE', label: 'Kotlin & SQLite Source', icon: Code2 }
          ].map((tab) => {
            const Icon = tab.icon;
            const active = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                onClick={() => {
                  setActiveTab(tab.id as TabId);
                  if (tab.id !== 'FOLDERS') setSelectedFolder(null);
                }}
                className={`flex items-center gap-2 px-3.5 py-2 rounded-xl text-xs font-medium whitespace-nowrap transition ${
                  active
                    ? 'bg-indigo-600 text-white shadow-md shadow-indigo-600/25'
                    : 'text-gray-400 hover:text-white hover:bg-white/5'
                }`}
              >
                <Icon className="w-3.5 h-3.5" />
                {tab.label}
              </button>
            );
          })}
        </div>
      </div>

      {/* Main Content Area */}
      <main className="flex-1 max-w-7xl w-full mx-auto p-4">
        {/* TAB 1: ALL PHOTOS TIMELINE */}
        {activeTab === 'TIMELINE' && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="relative flex-1 min-w-[260px]">
                <Search className="w-4 h-4 text-gray-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search by filename, folder, xxHash64, or WD14 tag (e.g., raiden_shogun, makima, cosplay, 2d_illustration)…"
                  className="w-full bg-[#12141D] border border-white/10 rounded-xl pl-10 pr-4 py-2.5 text-sm text-white placeholder-gray-500 focus:outline-none focus:border-indigo-500"
                />
              </div>
              <div className="flex items-center gap-2 text-xs text-gray-400">
                <SlidersHorizontal className="w-3.5 h-3.5 text-cyan-400" />
                <span>Click any photo for Tiled Deep-Zoom, EXIF, Locate in Folder & Vault</span>
              </div>
            </div>

            <MediaGrid
              items={timelineItems}
              columns={gridColumns}
              highlightedHash={highlightedHash}
              onSelect={handleMediaCardClick}
              onToggleFavorite={handleToggleFavorite}
            />
          </div>
        )}

        {/* TAB 2: FOLDERS VIEW & "LOCATE IN FOLDER" TARGET */}
        {activeTab === 'FOLDERS' && (
          <div className="space-y-4">
            {selectedFolder === null ? (
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-4">
                {folderSummaries.map((folder) => (
                  <div
                    key={folder.folderName}
                    onClick={() => setSelectedFolder(folder.folderName)}
                    className="group cursor-pointer rounded-2xl bg-[#12141D] border border-white/10 overflow-hidden hover:border-indigo-500/50 transition"
                  >
                    <div className="h-40 overflow-hidden relative">
                      <img
                        src={folder.cover.previewUrl}
                        alt={folder.folderName}
                        className="w-full h-full object-cover group-hover:scale-105 transition duration-300"
                      />
                      <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/20 to-transparent" />
                      <div className="absolute bottom-3 left-3 right-3 flex items-center justify-between">
                        <div className="flex items-center gap-2">
                          <Folder className="w-4 h-4 text-cyan-400" />
                          <span className="font-semibold text-sm text-white">
                            /{folder.folderName}
                          </span>
                        </div>
                        <span className="text-xs font-mono px-2 py-0.5 rounded-md bg-white/10 text-gray-200">
                          {folder.count} items
                        </span>
                      </div>
                    </div>
                    <div className="p-3 text-xs font-mono text-gray-400 flex justify-between">
                      <span>Cover xxHash64: {folder.cover.fileHash.slice(0, 10)}…</span>
                      <span className="text-indigo-400">Open Folder →</span>
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <div className="space-y-4">
                <div className="flex items-center justify-between bg-[#12141D] border border-white/10 rounded-xl px-4 py-3">
                  <div>
                    <h2 className="text-sm font-bold text-white flex items-center gap-2">
                      <FolderOpen className="w-4 h-4 text-cyan-400" />
                      /storage/emulated/0/{selectedFolder === 'Camera' ? 'DCIM/Camera' : `Pictures/${selectedFolder}`}
                    </h2>
                    <p className="text-xs text-gray-400 font-mono">
                      Showing {folderItems.length} file(s) in physical directory
                    </p>
                  </div>
                  <button
                    onClick={() => {
                      setSelectedFolder(null);
                      setHighlightedHash(null);
                    }}
                    className="px-3 py-1.5 rounded-lg bg-white/10 hover:bg-white/15 text-xs font-medium"
                  >
                    ← All Folders
                  </button>
                </div>

                <MediaGrid
                  items={folderItems}
                  columns={gridColumns}
                  highlightedHash={highlightedHash}
                  onSelect={handleMediaCardClick}
                  onToggleFavorite={handleToggleFavorite}
                />
              </div>
            )}
          </div>
        )}

        {/* TAB 3: FAVORITES */}
        {activeTab === 'FAVORITES' && (
          <MediaGrid
            items={favoriteItems}
            columns={gridColumns}
            highlightedHash={highlightedHash}
            onSelect={handleMediaCardClick}
            onToggleFavorite={handleToggleFavorite}
          />
        )}

        {/* TAB 4: AI VIRTUAL ALBUMS (3D Human/Cosplay vs 2D Art) */}
        {activeTab === 'AI_ALBUMS' && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3 bg-[#12141D] border border-white/10 rounded-2xl p-4">
              <div>
                <h2 className="text-sm font-bold text-white">
                  Dual-Head AI Domain Virtual Albums (FR-1.1 & Section 3.1)
                </h2>
                <p className="text-xs text-gray-400">
                  Automatically partitioned by <code className="font-mono text-cyan-300">wd-vit-tagger-v3</code> domain check (<code className="font-mono">is_2d_illustration</code> flag in SQLite).
                </p>
              </div>
              <div className="flex gap-2">
                <button
                  onClick={() => setVirtualDomain(0)}
                  className={`px-3.5 py-2 rounded-xl text-xs font-semibold transition ${
                    virtualDomain === 0
                      ? 'bg-cyan-500 text-slate-950'
                      : 'bg-white/5 text-gray-300 hover:bg-white/10'
                  }`}
                >
                  Path A: 3D Humans & Cosplayers (AdaFace + Adapter)
                </button>
                <button
                  onClick={() => setVirtualDomain(1)}
                  className={`px-3.5 py-2 rounded-xl text-xs font-semibold transition ${
                    virtualDomain === 1
                      ? 'bg-pink-500 text-slate-950'
                      : 'bg-white/5 text-gray-300 hover:bg-white/10'
                  }`}
                >
                  Path B: 2D Illustrations & OCs (WD-ViT Crop)
                </button>
              </div>
            </div>

            <MediaGrid
              items={aiAlbumItems}
              columns={gridColumns}
              highlightedHash={highlightedHash}
              onSelect={handleMediaCardClick}
              onToggleFavorite={handleToggleFavorite}
            />
          </div>
        )}

        {/* TAB 5: BIOMETRIC PRIVATE VAULT (FR-1.5) */}
        {activeTab === 'VAULT' && (
          <div className="space-y-4">
            {!vaultUnlocked ? (
              <div className="max-w-md mx-auto my-8 bg-[#12141D] border border-white/10 rounded-3xl p-6 text-center space-y-5 shadow-2xl">
                <div className="w-16 h-16 rounded-2xl bg-indigo-500/15 border border-indigo-500/30 flex items-center justify-center mx-auto">
                  <Fingerprint className="w-9 h-9 text-indigo-400" />
                </div>
                <div>
                  <h2 className="text-lg font-bold text-white">
                    Biometric Private Vault (.nomedia)
                  </h2>
                  <p className="text-xs text-gray-400 mt-1 leading-relaxed">
                    Files moved to{' '}
                    <code className="font-mono text-cyan-300">
                      /storage/emulated/0/Android/media/com.smartgallery/vault/.nomedia/
                    </code>{' '}
                    are removed from public <code className="font-mono">MediaStore</code> so Samsung{' '}
                    <code className="font-mono">CMH</code> cannot index them.{' '}
                    <strong className="text-emerald-300">
                      Zero re-indexing required; all xxHash64, face clusters & WD14 tags stay intact.
                    </strong>
                  </p>
                </div>

                <button
                  onClick={() => {
                    setVaultUnlocked(true);
                    setPinError(null);
                    triggerToast('BiometricPrompt Hardware Authentication Succeeded — .nomedia Vault Unlocked');
                  }}
                  className="w-full py-3 rounded-xl bg-gradient-to-r from-indigo-600 to-cyan-600 hover:from-indigo-500 hover:to-cyan-500 text-white font-semibold text-sm flex items-center justify-center gap-2 shadow-lg"
                >
                  <Fingerprint className="w-4 h-4" />
                  Unlock with BiometricPrompt (Fingerprint / Face)
                </button>

                <div className="border-t border-white/10 pt-4 space-y-2">
                  <label className="block text-xs text-gray-400 font-mono">
                    Or enter fallback SHA-256 Vault PIN (Default: 2580)
                  </label>
                  <div className="flex gap-2">
                    <input
                      type="password"
                      value={pinInput}
                      onChange={(e) => setPinInput(e.target.value)}
                      placeholder="Enter 2580"
                      className="flex-1 bg-black/40 border border-white/15 rounded-xl px-3 py-2 text-sm text-center font-mono tracking-widest focus:outline-none focus:border-indigo-500"
                    />
                    <button
                      onClick={() => {
                        if (pinInput === '2580') {
                          setVaultUnlocked(true);
                          setPinError(null);
                          setPinInput('');
                        } else {
                          setPinError('Invalid PIN (Use default fallback: 2580)');
                        }
                      }}
                      className="px-4 py-2 rounded-xl bg-white/10 hover:bg-white/15 text-xs font-semibold"
                    >
                      Verify PIN
                    </button>
                  </div>
                  {pinError && <p className="text-xs text-rose-400">{pinError}</p>}
                </div>
              </div>
            ) : (
              <div className="space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3 bg-emerald-950/30 border border-emerald-500/30 rounded-2xl p-4">
                  <div className="flex items-center gap-3">
                    <ShieldCheck className="w-6 h-6 text-emerald-400" />
                    <div>
                      <h2 className="text-sm font-bold text-white">
                        .nomedia Vault Unlocked ({vaultItems.length} Private Items)
                      </h2>
                      <p className="text-xs text-emerald-300 font-mono">
                        is_private = 1 • media_store_id = NULL • All 512-d vectors & WD14 tags preserved
                      </p>
                    </div>
                  </div>
                  <button
                    onClick={() => setVaultUnlocked(false)}
                    className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white/10 hover:bg-white/15 text-xs font-semibold"
                  >
                    <Lock className="w-3.5 h-3.5" />
                    Lock Vault
                  </button>
                </div>

                {vaultItems.length === 0 ? (
                  <div className="text-center py-12 bg-[#12141D] border border-white/10 rounded-2xl p-6">
                    <Lock className="w-8 h-8 text-gray-500 mx-auto mb-2" />
                    <p className="text-sm font-semibold text-gray-300">Vault is Currently Empty</p>
                    <p className="text-xs text-gray-500 mt-1">
                      Open any photo in Timeline and click <strong>"Move to Vault"</strong> to test instant zero-reindex isolation.
                    </p>
                  </div>
                ) : (
                  <MediaGrid
                    items={vaultItems}
                    columns={gridColumns}
                    highlightedHash={null}
                    onSelect={handleMediaCardClick}
                    onToggleFavorite={handleToggleFavorite}
                  />
                )}
              </div>
            )}
          </div>
        )}

        {/* TAB 6: TWO-STAGE TRASH BIN (FR-1.4) */}
        {activeTab === 'TRASH' && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3 bg-[#12141D] border border-white/10 rounded-2xl p-4">
              <div>
                <h2 className="text-sm font-bold text-white">
                  Two-Stage Trash Bin ({trashedItems.length} Items) — 30-Day Auto-Purge
                </h2>
                <p className="text-xs text-gray-400 font-mono">
                  is_trashed = 1 hides files & faces from search/clusters without deleting computed embeddings unless permanently purged.
                </p>
              </div>
              {trashedItems.length > 0 && (
                <button
                  onClick={() => handlePurgeTrash()}
                  className="px-3.5 py-2 rounded-xl bg-rose-500/20 border border-rose-500/40 text-rose-300 hover:bg-rose-500/30 text-xs font-semibold"
                >
                  Empty Trash Permanently
                </button>
              )}
            </div>

            {trashedItems.length === 0 ? (
              <div className="text-center py-12 bg-[#12141D] border border-white/10 rounded-2xl">
                <Trash2 className="w-8 h-8 text-gray-500 mx-auto mb-2" />
                <p className="text-sm text-gray-300 font-medium">Trash Bin is Empty</p>
              </div>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-4">
                {trashedItems.map((item) => (
                  <div
                    key={item.fileHash}
                    className="bg-[#12141D] border border-white/10 rounded-2xl overflow-hidden flex flex-col"
                  >
                    <div className="h-44 relative">
                      <img
                        src={item.previewUrl}
                        alt={item.fileName}
                        className="w-full h-full object-cover opacity-60"
                      />
                      <span className="absolute top-2 left-2 text-[10px] font-mono bg-rose-600/90 text-white px-2 py-0.5 rounded">
                        Purges in 30 days • Vectors Preserved
                      </span>
                    </div>
                    <div className="p-3 space-y-2">
                      <p className="text-xs font-semibold text-white truncate">{item.fileName}</p>
                      <p className="text-[11px] font-mono text-gray-400">
                        xxHash64: {item.fileHash}
                      </p>
                      <div className="flex gap-2 pt-1">
                        <button
                          onClick={() => handleRestoreFromTrash(item.fileHash)}
                          className="flex-1 py-1.5 rounded-lg bg-emerald-500/20 text-emerald-300 text-xs font-semibold hover:bg-emerald-500/30"
                        >
                          Restore
                        </button>
                        <button
                          onClick={() => handlePurgeTrash(item.fileHash)}
                          className="flex-1 py-1.5 rounded-lg bg-rose-500/20 text-rose-300 text-xs font-semibold hover:bg-rose-500/30"
                        >
                          Purge Now
                        </button>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* TAB 7: ANDROID KOTLIN & ROOM SQLITE ARCHITECTURE INSPECTOR */}
        {activeTab === 'ARCHITECTURE' && (
          <div className="space-y-4">
            <div className="bg-[#12141D] border border-white/10 rounded-2xl p-5 space-y-3">
              <div className="flex items-center gap-2 text-cyan-400 text-xs font-mono uppercase">
                <Database className="w-4 h-4" />
                <span>Generated Android Project Files (Kotlin + Jetpack Compose + Room)</span>
              </div>
              <p className="text-xs text-gray-300 leading-relaxed">
                All native Android Module 1 source files have been generated in the repository tree and strictly implement the Master Specification:
              </p>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-2 text-xs font-mono">
                {[
                  {
                    path: 'app/src/main/java/com/smartgallery/core/hash/XxHash64.kt',
                    desc: 'Fast Content Hash (First 64KB + Middle 64KB + 8-byte File Size) in pure Kotlin.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/data/local/entity/Entities.kt',
                    desc: 'All 5 Room SQLite tables: media_files, detected_faces, person_clusters, cluster_constraints, media_tags.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/data/local/dao/GalleryDao.kt',
                    desc: 'Hash-persistent upsertMediaPreservingAiIndex(), Timeline/Folder flows, Trash & Vault queries.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/data/repository/GalleryRepository.kt',
                    desc: 'MediaStore sync, non-destructive ExifInterface + Motion Photo detector, .nomedia Vault & File Ops.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/core/security/VaultAuthManager.kt',
                    desc: 'AndroidX BiometricPrompt (Fingerprint/Face) + SHA-256 salted fallback PIN in DataStore.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/core/intent/SystemIntentHandler.kt',
                    desc: 'Inbound ACTION_VIEW, ACTION_PICK, ACTION_GET_CONTENT & Outbound FileProvider Share/Edit/Open With.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/ui/components/PinchZoomMediaGrid.kt',
                    desc: '120Hz LazyVerticalGrid with pinch-to-zoom 2..6 column transitions & 10-bit HEIC/Motion badges.'
                  },
                  {
                    path: 'app/src/main/java/com/smartgallery/ui/viewer/DeepZoomMediaViewer.kt',
                    desc: 'SubsamplingScaleImageView tiled region decoding, Media3 ExoPlayer, Locate in Folder & EXIF sheet.'
                  }
                ].map((item) => (
                  <div
                    key={item.path}
                    className="p-3 rounded-xl bg-black/40 border border-white/10 space-y-1"
                  >
                    <div className="text-indigo-300 font-semibold break-all">{item.path}</div>
                    <div className="text-gray-400 font-sans text-[11px]">{item.desc}</div>
                  </div>
                ))}
              </div>
            </div>

            {/* Live SQLite Table State */}
            <div className="bg-[#12141D] border border-white/10 rounded-2xl p-5 overflow-x-auto">
              <h3 className="text-xs font-mono uppercase text-cyan-400 mb-3">
                Live Room SQLite `media_files` Table State ({mediaList.length} rows keyed by `file_hash`)
              </h3>
              <table className="w-full text-left text-xs font-mono border-collapse">
                <thead>
                  <tr className="border-b border-white/10 text-gray-400">
                    <th className="py-2 pr-3">file_hash (PK)</th>
                    <th className="py-2 pr-3">folder_name</th>
                    <th className="py-2 pr-3">file_path</th>
                    <th className="py-2 pr-3">is_private</th>
                    <th className="py-2 pr-3">is_trashed</th>
                    <th className="py-2 pr-3">is_2d</th>
                    <th className="py-2">index_status</th>
                  </tr>
                </thead>
                <tbody>
                  {mediaList.map((row) => (
                    <tr key={row.fileHash} className="border-b border-white/5 text-gray-200">
                      <td className="py-2 pr-3 text-cyan-300">{row.fileHash}</td>
                      <td className="py-2 pr-3">{row.folderName}</td>
                      <td className="py-2 pr-3 truncate max-w-[260px] text-gray-400">
                        {row.filePath}
                      </td>
                      <td className="py-2 pr-3">
                        <span
                          className={`px-1.5 py-0.5 rounded ${
                            row.isPrivate ? 'bg-emerald-500/20 text-emerald-300' : 'text-gray-500'
                          }`}
                        >
                          {row.isPrivate}
                        </span>
                      </td>
                      <td className="py-2 pr-3">
                        <span
                          className={`px-1.5 py-0.5 rounded ${
                            row.isTrashed ? 'bg-rose-500/20 text-rose-300' : 'text-gray-500'
                          }`}
                        >
                          {row.isTrashed}
                        </span>
                      </td>
                      <td className="py-2 pr-3">{row.is2dIllustration}</td>
                      <td className="py-2 text-indigo-300">0x{row.indexStatus.toString(16)} (Full)</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </main>

      {/* FR-1.2 & FR-1.3: FULL-SCREEN TILED DEEP-ZOOM MEDIA VIEWER OVERLAY */}
      {activeViewerMedia && (
        <div className="fixed inset-0 z-50 bg-black/95 backdrop-blur-xl flex flex-col">
          {/* Viewer Top Bar */}
          <div className="flex flex-wrap items-center justify-between gap-2 px-4 py-3 bg-[#090A0F]/90 border-b border-white/10">
            <div className="flex items-center gap-3">
              <button
                onClick={() => setActiveViewerHash(null)}
                className="px-3 py-1.5 rounded-xl bg-white/10 hover:bg-white/15 text-xs font-semibold"
              >
                ← Back
              </button>
              <div>
                <div className="flex items-center gap-2">
                  <span className="text-sm font-bold text-white">
                    {activeViewerMedia.fileName}
                  </span>
                  <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-cyan-500/20 text-cyan-300">
                    xxHash64: {activeViewerMedia.fileHash}
                  </span>
                </div>
                <p className="text-xs text-gray-400 font-mono">
                  {activeViewerMedia.width}×{activeViewerMedia.height} • /{activeViewerMedia.folderName} • SubsamplingScaleImageView Tiled Decoder
                </p>
              </div>
            </div>

            {/* Deep-Zoom & Motion Photo Controls */}
            <div className="flex items-center gap-2">
              {activeViewerMedia.isMotionPhoto === 1 && (
                <button
                  onClick={() => setPlayingMotionPhoto((v) => !v)}
                  className={`flex items-center gap-1.5 px-3 py-1.5 rounded-xl text-xs font-semibold transition ${
                    playingMotionPhoto
                      ? 'bg-amber-400 text-slate-950'
                      : 'bg-amber-500/20 text-amber-300 border border-amber-500/40'
                  }`}
                >
                  <Play className="w-3.5 h-3.5" />
                  {playingMotionPhoto ? 'Playing Motion Photo (Media3)' : 'Motion Photo'}
                </button>
              )}

              <button
                onClick={() => setZoomScale((z) => Math.max(1, +(z - 0.5).toFixed(1)))}
                className="p-2 rounded-xl bg-white/10 hover:bg-white/15"
                title="Zoom Out"
              >
                <ZoomOut className="w-4 h-4" />
              </button>
              <span className="text-xs font-mono w-12 text-center">{zoomScale.toFixed(1)}×</span>
              <button
                onClick={() => setZoomScale((z) => Math.min(4, +(z + 0.5).toFixed(1)))}
                className="p-2 rounded-xl bg-white/10 hover:bg-white/15"
                title="Deep-Zoom In (Tiled Region Decoding)"
              >
                <ZoomIn className="w-4 h-4" />
              </button>
              <button
                onClick={() => setZoomScale(1)}
                className="p-2 rounded-xl bg-white/10 hover:bg-white/15"
                title="Reset Zoom"
              >
                <RotateCcw className="w-4 h-4" />
              </button>

              <button
                onClick={() => handleToggleFavorite(activeViewerMedia.fileHash)}
                className={`p-2 rounded-xl border ${
                  activeViewerMedia.isFavorite
                    ? 'bg-rose-500/20 border-rose-500/40 text-rose-400'
                    : 'bg-white/5 border-white/10 text-gray-300'
                }`}
              >
                <Heart className="w-4 h-4 fill-current" />
              </button>

              <button
                onClick={() => setShowExifDrawer((v) => !v)}
                className={`flex items-center gap-1 px-3 py-1.5 rounded-xl text-xs font-semibold border ${
                  showExifDrawer
                    ? 'bg-indigo-600 border-indigo-500 text-white'
                    : 'bg-white/10 border-white/10 text-gray-300'
                }`}
              >
                <Info className="w-3.5 h-3.5" />
                EXIF & Hash
              </button>
            </div>
          </div>

          {/* Center Viewport + Right Non-Destructive EXIF & File Ops Drawer */}
          <div className="flex-1 flex overflow-hidden">
            <div className="flex-1 relative overflow-auto flex items-center justify-center p-6 select-none">
              <div className="relative overflow-hidden rounded-xl shadow-2xl border border-white/10">
                <img
                  src={activeViewerMedia.previewUrl}
                  alt={activeViewerMedia.fileName}
                  style={{
                    transform: `scale(${zoomScale})`,
                    transition: 'transform 180ms cubic-bezier(0.2, 0, 0, 1)'
                  }}
                  className={`max-h-[70vh] w-auto object-contain ${
                    playingMotionPhoto ? 'animate-pulse brightness-110' : ''
                  }`}
                />
                {playingMotionPhoto && (
                  <div className="absolute bottom-3 left-3 bg-amber-400 text-slate-950 px-2.5 py-1 rounded-lg text-xs font-bold flex items-center gap-1.5 shadow">
                    <Play className="w-3.5 h-3.5 fill-current" />
                    Media3 ExoPlayer — Embedded Samsung Motion Photo Stream
                  </div>
                )}
              </div>
            </div>

            {/* Right Inspector & Module 1 Actions Panel */}
            {showExifDrawer && (
              <aside className="w-96 bg-[#12141D] border-l border-white/10 p-4 overflow-y-auto space-y-4">
                <div>
                  <h3 className="text-xs font-mono uppercase text-cyan-400">
                    FR-1.3 Source Navigation & File Operations
                  </h3>
                  <div className="grid grid-cols-2 gap-2 mt-2">
                    <button
                      onClick={() => handleLocateInFolder(activeViewerMedia)}
                      className="col-span-2 py-2 px-3 rounded-xl bg-cyan-500/20 border border-cyan-500/40 text-cyan-200 hover:bg-cyan-500/30 text-xs font-semibold flex items-center justify-center gap-2"
                    >
                      <FolderOpen className="w-4 h-4" />
                      Locate in Folder (/{activeViewerMedia.folderName})
                    </button>

                    <button
                      onClick={() => {
                        setRenameModalText(activeViewerMedia.fileName.replace(/\.[^.]+$/, ''));
                        setShowRenameModal(true);
                      }}
                      className="py-2 px-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-xs font-medium flex items-center justify-center gap-1.5"
                    >
                      <Edit3 className="w-3.5 h-3.5 text-indigo-400" />
                      Rename
                    </button>

                    <button
                      onClick={() => handleDuplicateFile(activeViewerMedia)}
                      className="py-2 px-3 rounded-xl bg-white/5 hover:bg-white/10 border border-white/10 text-xs font-medium flex items-center justify-center gap-1.5"
                    >
                      <Copy className="w-3.5 h-3.5 text-indigo-400" />
                      Duplicate
                    </button>
                  </div>

                  {/* Move to Folder (Preserves xxHash64) */}
                  <div className="mt-3">
                    <span className="text-[11px] font-mono text-gray-400 block mb-1.5">
                      Move to Folder (xxHash64 Preserved → Skip AI!):
                    </span>
                    <div className="flex flex-wrap gap-1.5">
                      {['Camera', 'CosplayShoots', 'Illustrations_2D', 'ReferenceBoard']
                        .filter((f) => f !== activeViewerMedia.folderName)
                        .map((folder) => (
                          <button
                            key={folder}
                            onClick={() => handleMoveToFolder(activeViewerMedia.fileHash, folder)}
                            className="px-2.5 py-1 rounded-lg bg-indigo-500/15 border border-indigo-500/30 text-indigo-200 hover:bg-indigo-500/25 text-[11px] font-mono flex items-center gap-1"
                          >
                            <FolderInput className="w-3 h-3" />
                            /{folder}
                          </button>
                        ))}
                    </div>
                  </div>
                </div>

                {/* FR-1.5 Vault & FR-1.4 Trash Actions */}
                <div className="border-t border-white/10 pt-3 space-y-2">
                  <h3 className="text-xs font-mono uppercase text-emerald-400">
                    FR-1.4 Trash & FR-1.5 Biometric Vault
                  </h3>
                  <div className="grid grid-cols-2 gap-2">
                    {activeViewerMedia.isPrivate === 0 ? (
                      <button
                        onClick={() => handleMoveToVault(activeViewerMedia.fileHash)}
                        className="py-2 px-3 rounded-xl bg-emerald-500/20 border border-emerald-500/40 text-emerald-200 hover:bg-emerald-500/30 text-xs font-semibold flex items-center justify-center gap-1.5"
                      >
                        <Lock className="w-3.5 h-3.5" />
                        Move to Vault
                      </button>
                    ) : (
                      <button
                        onClick={() => handleRestoreFromVault(activeViewerMedia.fileHash)}
                        className="py-2 px-3 rounded-xl bg-emerald-500/20 border border-emerald-500/40 text-emerald-200 hover:bg-emerald-500/30 text-xs font-semibold flex items-center justify-center gap-1.5"
                      >
                        <Unlock className="w-3.5 h-3.5" />
                        Restore Public
                      </button>
                    )}

                    <button
                      onClick={() => handleMoveToTrash(activeViewerMedia.fileHash)}
                      className="py-2 px-3 rounded-xl bg-rose-500/20 border border-rose-500/40 text-rose-200 hover:bg-rose-500/30 text-xs font-semibold flex items-center justify-center gap-1.5"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                      Move to Trash
                    </button>
                  </div>
                </div>

                {/* FR-1.6 Outbound Intents */}
                <div className="border-t border-white/10 pt-3 space-y-2">
                  <h3 className="text-xs font-mono uppercase text-gray-400">
                    FR-1.6 Outbound FileProvider Intents
                  </h3>
                  <div className="flex gap-2">
                    <button
                      onClick={() =>
                        triggerToast(
                          `ACTION_SEND launched via FileProvider: content://com.smartgallery.fileprovider/external_storage/${activeViewerMedia.fileName}`
                        )
                      }
                      className="flex-1 py-1.5 rounded-lg bg-white/5 hover:bg-white/10 text-xs flex items-center justify-center gap-1"
                    >
                      <Share2 className="w-3.5 h-3.5" /> Share
                    </button>
                    <button
                      onClick={() =>
                        triggerToast(
                          `ACTION_EDIT launched with FLAG_GRANT_READ_URI_PERMISSION for ${activeViewerMedia.fileName}`
                        )
                      }
                      className="flex-1 py-1.5 rounded-lg bg-white/5 hover:bg-white/10 text-xs flex items-center justify-center gap-1"
                    >
                      <Edit3 className="w-3.5 h-3.5" /> Edit
                    </button>
                    <button
                      onClick={() =>
                        triggerToast(
                          `ACTION_VIEW ("Open With…") chooser launched for ${activeViewerMedia.mimeType}`
                        )
                      }
                      className="flex-1 py-1.5 rounded-lg bg-white/5 hover:bg-white/10 text-xs flex items-center justify-center gap-1"
                    >
                      <ExternalLink className="w-3.5 h-3.5" /> Open With
                    </button>
                  </div>
                </div>

                {/* Non-Destructive EXIF & xxHash64 Metadata */}
                <div className="border-t border-white/10 pt-3 space-y-2 text-xs">
                  <h3 className="font-mono uppercase text-indigo-300">
                    Zero-Destructive EXIF & Hash Metadata
                  </h3>
                  <div className="space-y-1.5 font-mono text-[11px] bg-black/40 p-3 rounded-xl border border-white/5">
                    <div className="flex justify-between">
                      <span className="text-gray-400">xxHash64 (PK):</span>
                      <span className="text-cyan-300">{activeViewerMedia.fileHash}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">MediaStore ID:</span>
                      <span>{activeViewerMedia.mediaStoreId ?? 'NULL (.nomedia Vault)'}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">MIME / Container:</span>
                      <span>{activeViewerMedia.mimeType}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">Dimensions:</span>
                      <span>
                        {activeViewerMedia.width} × {activeViewerMedia.height} (
                        {((activeViewerMedia.width * activeViewerMedia.height) / 1e6).toFixed(1)} MP)
                      </span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">EXIF Orientation:</span>
                      <span>Tag {activeViewerMedia.exifOrientation}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">Camera:</span>
                      <span className="text-right">{activeViewerMedia.cameraModel}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">Lens:</span>
                      <span>{activeViewerMedia.lensInfo}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">Exposure:</span>
                      <span>{activeViewerMedia.exposureInfo}</span>
                    </div>
                    <div className="flex justify-between">
                      <span className="text-gray-400">Color Profile:</span>
                      <span className="text-amber-300">{activeViewerMedia.colorSpace}</span>
                    </div>
                    <div className="pt-1 border-t border-white/5 text-gray-400 break-all">
                      Path: <span className="text-gray-200">{activeViewerMedia.filePath}</span>
                    </div>
                  </div>
                </div>

                {/* Preserved WD14 Tags */}
                <div className="border-t border-white/10 pt-3 space-y-2">
                  <h3 className="text-xs font-mono uppercase text-pink-400">
                    Preserved SQLite `media_tags` (WD-ViT v3)
                  </h3>
                  <div className="flex flex-wrap gap-1.5">
                    {activeViewerMedia.tags.map((t) => (
                      <span
                        key={t.tagName}
                        className="px-2 py-1 rounded-lg bg-white/5 border border-white/10 text-[11px] font-mono text-gray-200"
                      >
                        #{t.tagName}{' '}
                        <span className="text-cyan-400">{Math.round(t.confidence * 100)}%</span>
                      </span>
                    ))}
                  </div>
                </div>
              </aside>
            )}
          </div>
        </div>
      )}

      {/* Rename Modal */}
      {showRenameModal && activeViewerMedia && (
        <div className="fixed inset-0 z-50 bg-black/75 flex items-center justify-center p-4">
          <div className="bg-[#12141D] border border-white/15 rounded-2xl max-w-md w-full p-5 space-y-4">
            <h3 className="text-sm font-bold text-white">
              Rename Media File (xxHash64 Preserved)
            </h3>
            <p className="text-xs text-gray-400">
              Renaming updates <code className="font-mono text-cyan-300">file_path</code> in SQLite while keeping primary key <code className="font-mono text-cyan-300">{activeViewerMedia.fileHash}</code> and all embeddings untouched.
            </p>
            <input
              type="text"
              value={renameModalText}
              onChange={(e) => setRenameModalText(e.target.value)}
              className="w-full bg-black/40 border border-white/15 rounded-xl px-3 py-2 text-sm text-white font-mono"
            />
            <div className="flex justify-end gap-2">
              <button
                onClick={() => setShowRenameModal(false)}
                className="px-3 py-1.5 rounded-lg bg-white/10 text-xs"
              >
                Cancel
              </button>
              <button
                onClick={() => handleRenameFile(activeViewerMedia.fileHash, renameModalText)}
                className="px-4 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-semibold"
              >
                Save Rename
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function MediaGrid({
  items,
  columns,
  highlightedHash,
  onSelect,
  onToggleFavorite
}: {
  items: MediaFileRecord[];
  columns: number;
  highlightedHash: string | null;
  onSelect: (m: MediaFileRecord) => void;
  onToggleFavorite: (hash: string) => void;
}) {
  const gridTemplateColumns = `repeat(${Math.min(6, Math.max(2, columns))}, minmax(0, 1fr))`;

  if (items.length === 0) {
    return (
      <div className="text-center py-14 bg-[#12141D] border border-white/10 rounded-2xl">
        <p className="text-sm text-gray-300 font-semibold">No media files match this view</p>
        <p className="text-xs text-gray-500 mt-1">Try clearing the search query or switching folders.</p>
      </div>
    );
  }

  return (
    <div className="grid gap-2.5" style={{ gridTemplateColumns }}>
      {items.map((item) => {
        const isHighlighted = item.fileHash === highlightedHash;
        const compact = columns >= 5;
        return (
          <div
            key={item.fileHash}
            onClick={() => onSelect(item)}
            className={`group relative aspect-square rounded-xl overflow-hidden bg-[#12141D] cursor-pointer border transition ${
              isHighlighted
                ? 'border-cyan-400 ring-4 ring-cyan-400/30'
                : 'border-white/10 hover:border-indigo-500/50'
            }`}
          >
            <img
              src={item.previewUrl}
              alt={item.fileName}
              className="w-full h-full object-cover group-hover:scale-105 transition duration-300"
            />
            <div className="absolute inset-0 bg-gradient-to-t from-black/85 via-transparent to-black/30" />

            {/* Top Left Badges */}
            {!compact && (
              <div className="absolute top-2 left-2 flex flex-wrap gap-1">
                <span
                  className={`text-[10px] font-mono font-bold px-1.5 py-0.5 rounded ${
                    item.is2dIllustration
                      ? 'bg-pink-500/85 text-slate-950'
                      : 'bg-cyan-500/85 text-slate-950'
                  }`}
                >
                  {item.is2dIllustration ? '2D ART' : '3D / COS'}
                </span>
                {(item.mimeType.includes('heic') || item.mimeType.includes('avif')) && (
                  <span className="text-[10px] font-mono font-bold px-1.5 py-0.5 rounded bg-amber-400/90 text-slate-950">
                    10-BIT
                  </span>
                )}
                {item.isMotionPhoto === 1 && (
                  <span className="text-[10px] font-mono font-bold px-1.5 py-0.5 rounded bg-indigo-500/90 text-white">
                    MOTION
                  </span>
                )}
              </div>
            )}

            {/* Top Right Favorite Toggle */}
            <button
              onClick={(e) => {
                e.stopPropagation();
                onToggleFavorite(item.fileHash);
              }}
              className="absolute top-2 right-2 p-1.5 rounded-full bg-black/50 hover:bg-black/80 transition"
            >
              <Heart
                className={`w-3.5 h-3.5 ${
                  item.isFavorite ? 'text-rose-500 fill-rose-500' : 'text-white/75'
                }`}
              />
            </button>

            {/* Bottom Info */}
            {!compact && (
              <div className="absolute bottom-2 left-2.5 right-2.5">
                <p className="text-xs font-semibold text-white truncate">{item.fileName}</p>
                <div className="flex items-center justify-between text-[10px] font-mono text-gray-300">
                  <span>xxh64:{item.fileHash.slice(0, 8)}</span>
                  <span>/{item.folderName}</span>
                </div>
              </div>
            )}
          </div>
        );
      })}
    </div>
  );
}
