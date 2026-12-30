package com.smartgallery.core.tags

import java.util.Locale

/**
 * Shared constants and normalization rules for manual gallery tags (`media_tags`).
 *
 * Manual tags use `tag_category = 1` (`confidence = 1.0f`) and are capped at
 * [MAX_MANUAL_TAGS_PER_IMAGE] per item so future AI/People categories (`tag_category = 2`, etc.)
 * are never blocked.
 */
object TagNormalizer {
    const val MANUAL_TAG_CATEGORY = 1
    const val PEOPLE_TAG_CATEGORY = 2
    const val MAX_MANUAL_TAGS_PER_IMAGE = 6
    const val MAX_FILTER_TAGS_PER_BUCKET = 6
    const val MAX_TAG_LENGTH = 24
    const val MAX_TAG_INPUT_LENGTH = 40
    const val MAX_EDITOR_SUGGESTIONS = 6
    const val MAX_FILTER_IDLE_SUGGESTIONS = 6
    const val MAX_FILTER_SEARCH_SUGGESTIONS = 8
    const val MAX_TAG_SEARCH_RESULTS = 300

    private val WHITESPACE_REGEX = Regex("\\s+")

    /**
     * Normalizes a user-entered tag:
     * trim → lowercase → strip leading `#` → collapse whitespace to `_` → strip `#` and `,`
     * → cap at [MAX_TAG_LENGTH] chars → reject blank (or underscore-only) strings.
     */
    fun normalize(raw: String): String? {
        val cleaned = raw
            .trim()
            .lowercase(Locale.ROOT)
            .trimStart('#')
            .trim()
            .replace(WHITESPACE_REGEX, "_")
            .replace("#", "")
            .replace(",", "")
            .take(MAX_TAG_LENGTH)
            .trim()
        if (cleaned.isEmpty() || cleaned.all { it == '_' }) return null
        return cleaned
    }

    /**
     * Normalizes a `#tag` search prefix while preserving partial typing.
     */
    fun normalizePrefix(raw: String): String? = normalize(raw)

    /**
     * Parses a hashtag-only search query such as `#goa` or `#goa #rec`.
     *
     * Returns `null` when the query is blank or contains any token that does not start with `#`.
     * Returns an empty list when the user has typed only `#` (so callers stay in `#tag` mode),
     * or up to [MAX_FILTER_TAGS_PER_BUCKET] normalized tokens in typing order.
     */
    fun parseHashtagQuery(raw: String): List<String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(WHITESPACE_REGEX)
        if (parts.any { !it.startsWith("#") }) return null
        return parts
            .mapNotNull { normalizePrefix(it) }
            .take(MAX_FILTER_TAGS_PER_BUCKET)
    }

    /**
     * Formats a compact pill label showing the first matched tag plus `+N` if more matched.
     */
    fun formatPillLabel(tags: List<String>): String? {
        if (tags.isEmpty()) return null
        val first = tags.first()
        return if (tags.size == 1) "#$first" else "#$first +${tags.size - 1}"
    }

    /**
     * Escapes SQL `LIKE` wildcards for `ESCAPE '\'` prefix queries.
     */
    fun escapeLikePrefix(raw: String): String =
        raw.replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
}

sealed class AddTagResult {
    data class Added(val tagName: String) : AddTagResult()
    data class AlreadyExists(val tagName: String) : AddTagResult()
    data object LimitReached : AddTagResult()
    data object Invalid : AddTagResult()
}
