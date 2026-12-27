package com.smartgallery.core.ai

import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Locale

/**
 * Pure Kotlin CLIP BPE tokenizer matching MobileCLIP2's HuggingFace `tokenizer.json`
 * (`vocab = 49408`, `BOS = 49406`, `EOS = 49407`, `PAD = 0`, `end_of_word_suffix = "</w>"`).
 *
 * Always produces an exact `[77]` `LongArray` safe for empty, normal, unicode, and >77-word queries.
 * Padding uses `0` rather than `49407` because OpenCLIP / MobileCLIP2 pools at `argmax(input_ids)`.
 */
class ClipBpeTokenizer private constructor(
    private val vocab: HashMap<String, Int>,
    private val bpeRanks: HashMap<Pair<String, String>, Int>,
    private val byteEncoder: Array<String>
) {
    private val wordCache = object : LinkedHashMap<String, List<Int>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Int>>?): Boolean {
            return size > 512
        }
    }

    fun tokenize(text: String): LongArray {
        val output = LongArray(SEQ_LEN) { PAD_TOKEN_ID.toLong() }
        output[0] = BOS_TOKEN_ID.toLong()

        val normalized = normalize(text)
        var pos = 1
        val maxContentEnd = SEQ_LEN - 1 // reserve slot 76 for EOS

        if (normalized.isNotEmpty()) {
            for (match in SPLIT_PATTERN.findAll(normalized)) {
                if (pos >= maxContentEnd) break
                val rawToken = match.value
                if (rawToken == BOS_TOKEN || rawToken == EOS_TOKEN) continue

                val encoded = byteEncode(rawToken)
                val ids = encodeBpeCached(encoded)
                for (id in ids) {
                    if (pos >= maxContentEnd) break
                    output[pos++] = id.toLong()
                }
            }
        }

        output[pos] = EOS_TOKEN_ID.toLong()
        return output
    }

    private fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        return WHITESPACE_PATTERN.replace(nfc, " ").trim().lowercase(Locale.ROOT)
    }

    private fun byteEncode(token: String): String {
        val bytes = token.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            sb.append(byteEncoder[b.toInt() and 0xFF])
        }
        return sb.toString()
    }

    @Synchronized
    private fun encodeBpeCached(token: String): List<Int> {
        wordCache[token]?.let { return it }
        val result = encodeBpe(token)
        wordCache[token] = result
        return result
    }

    private fun encodeBpe(token: String): List<Int> {
        if (token.isEmpty()) return emptyList()
        val symbols = ArrayList<String>(token.length)
        var i = 0
        while (i < token.length) {
            val cp = token.codePointAt(i)
            val charStr = String(Character.toChars(cp))
            i += Character.charCount(cp)
            symbols.add(if (i >= token.length) "$charStr$END_OF_WORD" else charStr)
        }

        if (symbols.size > 1) {
            while (true) {
                var bestRank = Int.MAX_VALUE
                var bestA = ""
                var bestB = ""
                for (idx in 0 until symbols.size - 1) {
                    val pair = symbols[idx] to symbols[idx + 1]
                    val rank = bpeRanks[pair] ?: continue
                    if (rank < bestRank) {
                        bestRank = rank
                        bestA = pair.first
                        bestB = pair.second
                    }
                }
                if (bestRank == Int.MAX_VALUE) break

                val merged = bestA + bestB
                var writeIdx = 0
                var readIdx = 0
                while (readIdx < symbols.size) {
                    if (readIdx + 1 < symbols.size &&
                        symbols[readIdx] == bestA &&
                        symbols[readIdx + 1] == bestB
                    ) {
                        symbols[writeIdx++] = merged
                        readIdx += 2
                    } else {
                        symbols[writeIdx++] = symbols[readIdx++]
                    }
                }
                while (symbols.size > writeIdx) {
                    symbols.removeAt(symbols.size - 1)
                }
                if (symbols.size == 1) break
            }
        }

        val ids = ArrayList<Int>(symbols.size)
        for (sym in symbols) {
            ids.add(vocab[sym] ?: UNK_TOKEN_ID)
        }
        return ids
    }

    fun vocabSize(): Int = vocab.size

    companion object {
        const val SEQ_LEN = 77
        const val BOS_TOKEN = "<|startoftext|>"
        const val EOS_TOKEN = "<|endoftext|>"
        const val BOS_TOKEN_ID = 49406
        const val EOS_TOKEN_ID = 49407
        // OpenCLIP / MobileCLIP2 pools at argmax(input_ids), so padding MUST be 0 (not 49407)
        // otherwise every query collapses to the final padding token at slot 76.
        const val PAD_TOKEN_ID = 0
        const val UNK_TOKEN_ID = 0
        private const val END_OF_WORD = "</w>"

        private val WHITESPACE_PATTERN = Regex("\\s+")
        private val SPLIT_PATTERN = Regex(
            "<\\|startoftext\\|>|<\\|endoftext\\|>|'s|'t|'re|'ve|'m|'ll|'d|[\\p{L}]+|[\\p{N}]|[^\\s\\p{L}\\p{N}]+"
        )

        fun loadFromFile(tokenizerJsonFile: File): ClipBpeTokenizer {
            val root = JSONObject(tokenizerJsonFile.readText(Charsets.UTF_8))
            val model = root.getJSONObject("model")
            val vocabObj = model.getJSONObject("vocab")
            val vocabMap = HashMap<String, Int>(vocabObj.length() * 2)
            val keys = vocabObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                vocabMap[k] = vocabObj.getInt(k)
            }

            val mergesArr = model.getJSONArray("merges")
            val ranks = HashMap<Pair<String, String>, Int>(mergesArr.length() * 2)
            for (i in 0 until mergesArr.length()) {
                val entry = mergesArr.get(i)
                if (entry is String) {
                    val splitIdx = entry.indexOf(' ')
                    if (splitIdx > 0 && splitIdx < entry.length - 1) {
                        ranks[entry.substring(0, splitIdx) to entry.substring(splitIdx + 1)] = i
                    }
                }
            }

            return ClipBpeTokenizer(
                vocab = vocabMap,
                bpeRanks = ranks,
                byteEncoder = buildByteToUnicodeTable()
            )
        }

        private fun buildByteToUnicodeTable(): Array<String> {
            val direct = LinkedHashSet<Int>()
            for (c in '!'.code..'~'.code) direct.add(c)
            for (c in '¡'.code..'¬'.code) direct.add(c)
            for (c in '®'.code..'ÿ'.code) direct.add(c)

            val table = Array(256) { "" }
            var extra = 0
            for (b in 0..255) {
                if (b in direct) {
                    table[b] = b.toChar().toString()
                } else {
                    table[b] = (256 + extra).toChar().toString()
                    extra++
                }
            }
            return table
        }
    }
}
