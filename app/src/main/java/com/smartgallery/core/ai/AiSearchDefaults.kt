package com.smartgallery.core.ai

/**
 * Single source of truth for search thresholds, pagination sizes, and OCR snippet limits.
 * Keeps `SemanticSearchEngine`, `UnifiedSearchCoordinator`, and `SmartGalleryOverlays` in sync.
 */
object AiSearchDefaults {
    const val MIN_SEMANTIC_SCORE = 0.24f
    const val SEMANTIC_RELATIVE_CUTOFF = 0.08f
    const val MAX_SEMANTIC_HITS = 300
    const val INITIAL_SEMANTIC_PAGE = 36
    const val SEMANTIC_PAGE_SIZE = 24
    const val MAX_OCR_RESULTS = 100
    const val SNIPPET_MAX_LEN = 48
    const val OCR_DEBOUNCE_MS = 120L
    const val SEMANTIC_DEBOUNCE_MS = 450L
}
