package com.smartgallery.core.ai

import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SemanticSearchHit(
    val media: MediaFileEntity,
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
     * Scans cached embeddings for [variant.modelId] (optionally scoped to [folderName]
     * and excluding [ignoredFolders]) and returns the top-[topK] matches with score >= [minScore].
     */
    suspend fun search(
        variant: AiModelVariant,
        query: String,
        backend: OrtBackend,
        optProfile: OrtOptProfile,
        topK: Int = 5,
        minScore: Float = 0.0f,
        folderName: String? = null,
        ignoredFolders: Set<String> = emptySet()
    ): List<SemanticSearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        if (!folderName.isNullOrBlank() && folderName in ignoredFolders) return@withContext emptyList()
        val ignoredList = ignoredFolders.toList()
        val textEmb = runtime.embedText(variant, query, backend, optProfile).normalized
        val scored = ArrayList<Pair<String, Float>>()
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
                    scored.add(row.fileHash to sim)
                }
            }
            if (page.size < pageSize) break
        }
        if (scored.isEmpty()) return@withContext emptyList()
        scored.sortByDescending { it.second }
        val top = scored.take(topK)
        val mediaByHash = dao.getPublicMediaByHashes(top.map { it.first }).associateBy { it.fileHash }
        top.mapNotNull { (hash, score) ->
            mediaByHash[hash]?.let { SemanticSearchHit(it, score) }
        }
    }
}
