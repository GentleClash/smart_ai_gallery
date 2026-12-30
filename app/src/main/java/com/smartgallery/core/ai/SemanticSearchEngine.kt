package com.smartgallery.core.ai

import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SemanticSearchHit(
    val media: MediaFileEntity,
    val score: Float
)

data class RankedSemanticHit(
    val fileHash: String,
    val score: Float
)

/**
 * Production offline semantic search engine over cached MobileCLIP2 image embeddings.
 * Uses keyset pagination so memory stays bounded regardless of library size.
 */
class SemanticSearchEngine(
    private val runtime: MobileClipRuntime,
    private val dao: GalleryDao
) {
    /**
     * Waits for any active [AiIndexingWorker] session to close, encodes [query], scans cached
     * embeddings for [variant.modelId] (optionally scoped to [folderName] and excluding
     * [ignoredFolders]), and returns up to [maxHits] ranked `(fileHash, score)` hits with
     * `score >= minScore` without fetching `MediaFileEntity` rows yet.
     */
    suspend fun searchRankedHashes(
        variant: PluginVariant,
        query: String,
        backend: OrtBackend,
        optProfile: OrtOptProfile,
        maxHits: Int = AiSearchDefaults.MAX_SEMANTIC_HITS,
        minScore: Float = 0.0f,
        relativeCutoff: Float = AiSearchDefaults.SEMANTIC_RELATIVE_CUTOFF,
        folderName: String? = null,
        ignoredFolders: Set<String> = emptySet()
    ): List<RankedSemanticHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        if (!folderName.isNullOrBlank() && folderName in ignoredFolders) return@withContext emptyList()
        val ignoredList = ignoredFolders.toList()
        // Deterministically wait for any active Vision/OCR session to close before loading Text encoder
        AiIndexingWorker.awaitWorkerIdle()
        val textEmb = runtime.embedText(variant, query, backend, optProfile).normalized
        val scored = ArrayList<RankedSemanticHit>()
        var lastHash = ""
        val pageSize = 250
        while (true) {
            val page = when {
                !folderName.isNullOrBlank() -> {
                    dao.getPublicEmbeddingsInFolderAfter(variant.modelId, folderName, lastHash, pageSize)
                }
                ignoredList.isNotEmpty() -> {
                    dao.getPublicEmbeddingsAfterExcluding(variant.modelId, lastHash, pageSize, ignoredList)
                }
                else -> {
                    dao.getPublicEmbeddingsAfter(variant.modelId, lastHash, pageSize)
                }
            }
            if (page.isEmpty()) break
            lastHash = page.last().fileHash
            for (row in page) {
                val vec = MobileClipRuntime.blobToFloatArray(row.embeddingBlob)
                val sim = MobileClipRuntime.cosineSimilarity(textEmb, vec)
                if (sim >= minScore) {
                    scored.add(RankedSemanticHit(row.fileHash, sim))
                }
            }
            if (page.size < pageSize) break
        }
        if (scored.isEmpty()) return@withContext emptyList()
        scored.sortByDescending { it.score }
        val effectiveMin = if (relativeCutoff > 0f) {
            maxOf(minScore, scored[0].score - relativeCutoff)
        } else {
            minScore
        }
        scored
            .filter { it.score >= effectiveMin }
            .take(maxHits.coerceAtLeast(1))
    }

    /**
     * Fetches live public, non-trashed [MediaFileEntity] rows for a page of [rankedSlice],
     * preserving score order and skipping any item that was trashed, vaulted, or deleted.
     */
    suspend fun hydrateHits(rankedSlice: List<RankedSemanticHit>): List<SemanticSearchHit> =
        withContext(Dispatchers.IO) {
            if (rankedSlice.isEmpty()) return@withContext emptyList()
            val mediaByHash = dao.getPublicMediaByHashes(rankedSlice.map { it.fileHash })
                .associateBy { it.fileHash }
            rankedSlice.mapNotNull { hit ->
                mediaByHash[hit.fileHash]?.let { SemanticSearchHit(it, hit.score) }
            }
        }

    /**
     * Scans cached embeddings for [variant.modelId] (optionally scoped to [folderName]
     * and excluding [ignoredFolders]) and returns the top-[topK] matches with score >= [minScore].
     */
    suspend fun search(
        variant: PluginVariant,
        query: String,
        backend: OrtBackend,
        optProfile: OrtOptProfile,
        topK: Int = 5,
        minScore: Float = 0.0f,
        folderName: String? = null,
        ignoredFolders: Set<String> = emptySet()
    ): List<SemanticSearchHit> {
        val ranked = searchRankedHashes(
            variant = variant,
            query = query,
            backend = backend,
            optProfile = optProfile,
            maxHits = topK,
            minScore = minScore,
            folderName = folderName,
            ignoredFolders = ignoredFolders
        )
        return hydrateHits(ranked)
    }
}
