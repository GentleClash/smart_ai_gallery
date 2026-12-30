package com.smartgallery.core.ai

import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.dao.OcrSearchMatchRow
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class UnifiedSearchResult(
    val ocrExactMatches: List<MediaFileEntity> = emptyList(),
    val ocrPrefixMatches: List<MediaFileEntity> = emptyList(),
    val semanticHits: List<SemanticSearchHit> = emptyList(),
    val textMatchSnippets: Map<String, String> = emptyMap(),
    val ocrError: String? = null,
    val semanticError: String? = null
) {
    /**
     * Merges filename/folder/tag hits, exact OCR hits, prefix OCR hits, and fuzzy CLIP semantic
     * hits — strictly deduplicated by `fileHash` in priority rank order.
     */
    fun mergeWithLexical(lexicalHits: List<MediaFileEntity>): List<MediaFileEntity> {
        if (ocrExactMatches.isEmpty() && ocrPrefixMatches.isEmpty() && semanticHits.isEmpty()) {
            return lexicalHits
        }
        val seen = HashSet<String>(
            lexicalHits.size + ocrExactMatches.size + ocrPrefixMatches.size + semanticHits.size
        )
        return buildList {
            for (m in lexicalHits) if (seen.add(m.fileHash)) add(m)
            for (m in ocrExactMatches) if (seen.add(m.fileHash)) add(m)
            for (m in ocrPrefixMatches) if (seen.add(m.fileHash)) add(m)
            for (hit in semanticHits) if (seen.add(hit.media.fileHash)) add(hit.media)
        }
    }

    val totalOcrCount: Int get() = ocrExactMatches.size + ocrPrefixMatches.size
}

/**
 * Coordinates offline OCR full-text/CJK search and MobileCLIP2 semantic search with strict
 * privacy & trash filtering (`is_private = 0 AND is_trashed = 0` + ignored folders).
 */
class UnifiedSearchCoordinator(
    private val dao: GalleryDao,
    private val semanticSearchEngine: SemanticSearchEngine,
    private val pluginManager: ModelPluginManager
) {
    companion object {
        private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun containsCjk(text: String): Boolean {
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val script = Character.UnicodeScript.of(cp)
                if (script == Character.UnicodeScript.HAN ||
                    script == Character.UnicodeScript.HIRAGANA ||
                    script == Character.UnicodeScript.KATAKANA ||
                    script == Character.UnicodeScript.BOPOMOFO
                ) {
                    return true
                }
                i += Character.charCount(cp)
            }
            return false
        }

        /**
         * Builds a safe unquoted FTS4 prefix query (`tok1* tok2*`), lowercased so uppercase
         * FTS4 operators (`AND`, `OR`, `NOT`, `NEAR`) are treated strictly as text tokens.
         */
        fun buildFtsPrefixQuery(rawQuery: String): String? {
            val tokens = TOKEN_REGEX.findAll(rawQuery)
                .map { it.value.lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(8)
                .toList()
            if (tokens.isEmpty()) return null
            return tokens.joinToString(" ") { "$it*" }
        }

        fun escapeLikePattern(raw: String): String =
            raw.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")

        fun extractSnippet(fullText: String, query: String): String {
            val flat = fullText.replace(WHITESPACE_REGEX, " ").trim()
            if (flat.isEmpty()) return ""
            val lowerFlat = flat.lowercase(Locale.ROOT)
            val lowerQ = query.trim().lowercase(Locale.ROOT)
            var idx = if (lowerQ.isNotEmpty()) lowerFlat.indexOf(lowerQ) else -1
            if (idx < 0) {
                val firstTok = TOKEN_REGEX.find(lowerQ)?.value
                if (!firstTok.isNullOrEmpty()) {
                    idx = lowerFlat.indexOf(firstTok)
                }
            }
            val maxLen = AiSearchDefaults.SNIPPET_MAX_LEN
            if (idx < 0 || flat.length <= maxLen) {
                return if (flat.length <= maxLen) flat
                else flat.take(maxLen - 1).trimEnd() + "…"
            }
            val start = (idx - 14).coerceAtLeast(0)
            val end = (start + maxLen).coerceAtMost(flat.length)
            val adjustedStart = (end - maxLen).coerceAtLeast(0)
            val slice = flat.substring(adjustedStart, end).trim()
            val prefix = if (adjustedStart > 0) "…" else ""
            val suffix = if (end < flat.length) "…" else ""
            return "$prefix$slice$suffix"
        }

        private fun isExactMatch(fullText: String, trimmedQuery: String, tokens: List<String>): Boolean {
            val lowerText = fullText.lowercase(Locale.ROOT)
            val lowerQ = trimmedQuery.lowercase(Locale.ROOT)
            if (lowerText.contains(lowerQ)) return true
            if (tokens.isEmpty()) return false
            val textTokens = TOKEN_REGEX.findAll(lowerText).map { it.value }.toSet()
            return tokens.all { it in textTokens }
        }
    }

    suspend fun searchAiAndOcr(
        query: String,
        clipVariant: PluginVariant?,
        clipBackend: OrtBackend?,
        clipOptProfile: OrtOptProfile?,
        folderName: String? = null,
        ignoredFolders: Set<String> = emptySet(),
        allowedHashes: Set<String>? = null,
        runSemantic: Boolean = true,
        semanticTopK: Int = AiSearchDefaults.SEMANTIC_PAGE_SIZE,
        semanticMinScore: Float = AiSearchDefaults.MIN_SEMANTIC_SCORE
    ): UnifiedSearchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext UnifiedSearchResult()
        if (!folderName.isNullOrBlank() && folderName in ignoredFolders) {
            return@withContext UnifiedSearchResult()
        }

        val ignoredList = ignoredFolders.toList()
        val isCjk = containsCjk(trimmed)
        val tokens = TOKEN_REGEX.findAll(trimmed)
            .map { it.value.lowercase(Locale.ROOT) }
            .distinct()
            .toList()

        // 1. OCR search (FTS4 MATCH for Latin/English, LIKE fallback for Chinese/Japanese)
        var ocrError: String? = null
        val ocrRows: List<OcrSearchMatchRow> = runCatching {
            val maxOcr = AiSearchDefaults.MAX_OCR_RESULTS
            if (isCjk) {
                val escaped = escapeLikePattern(trimmed)
                when {
                    !folderName.isNullOrBlank() -> dao.searchOcrLikeInFolder(escaped, maxOcr, folderName)
                    ignoredList.isNotEmpty() -> dao.searchOcrLikeExcluding(escaped, maxOcr, ignoredList)
                    else -> dao.searchOcrLike(escaped, maxOcr)
                }
            } else {
                val ftsQuery = buildFtsPrefixQuery(trimmed) ?: return@runCatching emptyList()
                when {
                    !folderName.isNullOrBlank() -> dao.searchOcrFtsInFolder(ftsQuery, maxOcr, folderName)
                    ignoredList.isNotEmpty() -> dao.searchOcrFtsExcluding(ftsQuery, maxOcr, ignoredList)
                    else -> dao.searchOcrFts(ftsQuery, maxOcr)
                }
            }
        }.getOrElse { err ->
            ocrError = err.message ?: err.javaClass.simpleName
            emptyList()
        }

        val exactOcr = ArrayList<MediaFileEntity>()
        val prefixOcr = ArrayList<MediaFileEntity>()
        val snippets = LinkedHashMap<String, String>()
        for (row in ocrRows) {
            if (allowedHashes != null && row.media.fileHash !in allowedHashes) continue
            snippets[row.media.fileHash] = extractSnippet(row.ocrText, trimmed)
            if (isCjk || isExactMatch(row.ocrText, trimmed, tokens)) {
                exactOcr.add(row.media)
            } else {
                prefixOcr.add(row.media)
            }
        }

        // 2. Semantic CLIP search (optional, only when installed and enabled for this search surface)
        var semanticError: String? = null
        val semanticHits: List<SemanticSearchHit> = if (
            runSemantic &&
            trimmed.length >= 2 &&
            clipVariant != null &&
            clipBackend != null &&
            clipOptProfile != null &&
            pluginManager.isVariantInstalledQuick(clipVariant)
        ) {
            runCatching {
                semanticSearchEngine.search(
                    variant = clipVariant,
                    query = trimmed,
                    backend = clipBackend,
                    optProfile = clipOptProfile,
                    topK = semanticTopK,
                    minScore = semanticMinScore,
                    folderName = folderName,
                    ignoredFolders = ignoredFolders
                ).let { list ->
                    if (allowedHashes != null) list.filter { it.media.fileHash in allowedHashes } else list
                }
            }.getOrElse { err ->
                semanticError = err.message ?: err.javaClass.simpleName
                emptyList()
            }
        } else {
            emptyList()
        }

        UnifiedSearchResult(
            ocrExactMatches = exactOcr,
            ocrPrefixMatches = prefixOcr,
            semanticHits = semanticHits,
            textMatchSnippets = snippets,
            ocrError = ocrError,
            semanticError = semanticError
        )
    }

    /**
     * Runs semantic CLIP scoring once and returns up to [maxHits] ranked `(fileHash, score)` pairs
     * so callers can paginate `MediaFileEntity` hydration on scroll without re-running the text
     * encoder or re-scanning embeddings.
     */
    suspend fun searchSemanticRanked(
        query: String,
        clipVariant: PluginVariant,
        clipBackend: OrtBackend,
        clipOptProfile: OrtOptProfile,
        folderName: String? = null,
        ignoredFolders: Set<String> = emptySet(),
        maxHits: Int = AiSearchDefaults.MAX_SEMANTIC_HITS,
        minScore: Float = AiSearchDefaults.MIN_SEMANTIC_SCORE,
        relativeCutoff: Float = AiSearchDefaults.SEMANTIC_RELATIVE_CUTOFF
    ): Pair<List<RankedSemanticHit>, String?> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2 || !pluginManager.isVariantInstalledQuick(clipVariant)) {
            return@withContext emptyList<RankedSemanticHit>() to null
        }
        if (!folderName.isNullOrBlank() && folderName in ignoredFolders) {
            return@withContext emptyList<RankedSemanticHit>() to null
        }
        runCatching {
            semanticSearchEngine.searchRankedHashes(
                variant = clipVariant,
                query = trimmed,
                backend = clipBackend,
                optProfile = clipOptProfile,
                maxHits = maxHits,
                minScore = minScore,
                relativeCutoff = relativeCutoff,
                folderName = folderName,
                ignoredFolders = ignoredFolders
            ) to null
        }.getOrElse { err ->
            emptyList<RankedSemanticHit>() to (err.message ?: err.javaClass.simpleName)
        }
    }

    /**
     * Hydrates a single page of ranked semantic hits into live non-trashed, non-private media rows.
     */
    suspend fun hydrateSemanticPage(
        rankedSlice: List<RankedSemanticHit>,
        allowedHashes: Set<String>? = null
    ): List<SemanticSearchHit> = semanticSearchEngine.hydrateHits(rankedSlice).let { list ->
        if (allowedHashes != null) list.filter { it.media.fileHash in allowedHashes } else list
    }
}
