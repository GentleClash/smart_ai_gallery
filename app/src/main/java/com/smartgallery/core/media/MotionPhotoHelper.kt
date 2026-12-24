package com.smartgallery.core.media

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/**
 * Standard Android Motion Photo detector and trailing MP4 extractor (FR-1.2).
 *
 * Supports:
 * - Google/Android XMP Motion Photo v1 (`GCamera:MicroVideoOffset`)
 * - Google/Android XMP Motion Photo v2 (`Container:Directory` `Item:Semantic="MotionPhoto"` `Item:Length`)
 * - OEM trailer marker (`MotionPhoto_Data`)
 *
 * Non-destructive: never modifies the original photo bytes; extracts the video
 * payload on demand to `cacheDir/motion_photos/`.
 */
object MotionPhotoHelper {

    private const val HEADER_SCAN_BYTES = 128 * 1024
    private const val MIN_MOTION_FILE_BYTES = 4096L
    private const val MAX_TRAILER_BYTES = 64L * 1024L * 1024L

    private val MICRO_VIDEO_OFFSET_REGEX = Regex(
        """(?:GCamera:)?MicroVideoOffset\s*=\s*"(\d+)"|<[^>]*MicroVideoOffset>(\d+)</[^>]*>"""
    )
    private val CONTAINER_MOTION_LENGTH_REGEX = Regex(
        """Item:Semantic\s*=\s*"MotionPhoto"[^>]*Item:Length\s*=\s*"(\d+)"|Item:Length\s*=\s*"(\d+)"[^>]*Item:Semantic\s*=\s*"MotionPhoto"""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )
    private val MP4_FTYP_MARKER = byteArrayOf(
        'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte()
    )
    private val OEM_TRAILER_MARKER = "MotionPhoto_Data".toByteArray(Charsets.ISO_8859_1)
    private val MOTION_PHOTO_HEADER_MARKER = "MotionPhoto".toByteArray(Charsets.ISO_8859_1)
    private val MICRO_VIDEO_HEADER_MARKER = "MicroVideo".toByteArray(Charsets.ISO_8859_1)
    private val SEFT_FOOTER_MARKER = "SEFT".toByteArray(Charsets.ISO_8859_1)
    private val SEFH_HEADER_MARKER = "SEFH".toByteArray(Charsets.ISO_8859_1)
    private const val SEF_MARKER_MOTION_PHOTO_DATA = 0x0A30
    private const val EXTRA_HEADER_OVERLAP_BYTES = 32
    private const val TAIL_XMP_SCAN_BYTES = 64 * 1024
    private const val MAX_SEF_DIR_BYTES = 64 * 1024
    private const val MAX_SEF_ENTRIES = 256

    /**
     * Zero-I/O, allocation-free header check for bulk gallery scanning.
     */
    fun isMotionPhotoHeaderBytes(headerBytes: ByteArray, length: Int, fileLength: Long): Boolean {
        if (fileLength < MIN_MOTION_FILE_BYTES || length <= 0) return false
        val safeLen = minOf(headerBytes.size, length)
        return indexOfBytes(headerBytes, safeLen, MOTION_PHOTO_HEADER_MARKER) >= 0 ||
            indexOfBytes(headerBytes, safeLen, MICRO_VIDEO_HEADER_MARKER) >= 0
    }

    /**
     * Fast O(1) Motion Photo detector over an already-open [RandomAccessFile] (zero 16MB tail scans):
     * 1. Checks already-read first 64KB header bytes for standard Android XMP markers (`MotionPhoto`/`MicroVideo`).
     * 2. Checks the last 12 bytes for an SEF (`SEFH`/`SEFT`) directory containing marker `0x0A30` (`MotionPhoto_Data`).
     * 3. For JPEGs whose primary `FF DA` (SOS) marker hasn't appeared in the first 64KB (large EXIF/GainMap/MakerNote),
     *    reads up to the next 64KB (total 128KB, matching full XMP coverage) with overlap.
     * 4. For HEIC/HEIF containers, checks the last 64KB where ISOBMFF `meta`/`xml ` XMP boxes can reside.
     */
    fun isMotionPhotoFast(
        raf: RandomAccessFile,
        fileLength: Long,
        headerBytes: ByteArray,
        headerLength: Int,
        isHeicOrHeif: Boolean,
        extraScratch: ByteArray? = null
    ): Boolean {
        if (fileLength < MIN_MOTION_FILE_BYTES || headerLength <= 0) return false
        val safeHeaderLen = minOf(headerBytes.size, headerLength)

        // 1. Standard XMP Motion Photo v1/v2 within first 64KB (zero extra I/O)
        if (isMotionPhotoHeaderBytes(headerBytes, safeHeaderLen, fileLength)) return true

        // 2. O(1) SEF trailer directory check (12-byte tail seek + tiny directory read)
        if (findSefMotionPhotoRange(raf, fileLength) != null) return true

        val scratch = if (extraScratch != null && extraScratch.size >= TAIL_XMP_SCAN_BYTES) {
            extraScratch
        } else {
            ByteArray(TAIL_XMP_SCAN_BYTES)
        }

        // 3. Large-header JPEG: only read bytes [64KB..128KB) if primary SOS hasn't started yet
        if (!isHeicOrHeif && fileLength > safeHeaderLen && jpegHeaderMayExtendPast(headerBytes, safeHeaderLen)) {
            val readStart = (safeHeaderLen - EXTRA_HEADER_OVERLAP_BYTES).coerceAtLeast(0).toLong()
            val toRead = minOf(fileLength - readStart, scratch.size.toLong()).toInt()
            if (toRead > 0 && readRangeSafe(raf, readStart, scratch, toRead)) {
                if (containsXmpMotionMarker(scratch, toRead)) return true
            }
        }

        // 4. HEIC/HEIF: XMP boxes can sit after `mdat` near EOF
        if (isHeicOrHeif && fileLength > safeHeaderLen) {
            val tailSize = minOf(fileLength - safeHeaderLen, TAIL_XMP_SCAN_BYTES.toLong()).toInt()
            val readStart = fileLength - tailSize
            if (tailSize > 0 && readRangeSafe(raf, readStart, scratch, tailSize)) {
                if (containsXmpMotionMarker(scratch, tailSize)) return true
            }
        }

        return false
    }

    /**
     * Convenience wrapper for one-time backfills over existing DB rows.
     */
    fun isMotionPhotoFast(
        file: File,
        isHeicOrHeif: Boolean,
        headerScratch: ByteArray? = null,
        extraScratch: ByteArray? = null
    ): Boolean {
        if (!file.exists()) return false
        val fileLength = file.length()
        if (fileLength < MIN_MOTION_FILE_BYTES) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val headLen = minOf(fileLength, (64 * 1024).toLong()).toInt()
                val headBuf = if (headerScratch != null && headerScratch.size >= headLen) {
                    headerScratch
                } else {
                    ByteArray(headLen)
                }
                raf.seek(0L)
                raf.readFully(headBuf, 0, headLen)
                isMotionPhotoFast(raf, fileLength, headBuf, headLen, isHeicOrHeif, extraScratch)
            }
        }.getOrDefault(false)
    }

    fun isMotionPhoto(file: File): Boolean {
        if (!file.exists() || file.length() < MIN_MOTION_FILE_BYTES) return false
        val ext = file.extension.lowercase()
        val isHeic = ext == "heic" || ext == "heif"
        return isMotionPhotoFast(file, isHeic) || runCatching {
            findOemTrailerVideoOffset(file) != null
        }.getOrDefault(false)
    }

    /**
     * Resolves the byte offset from the start of [file] where the embedded MP4 begins,
     * or null if no valid embedded video payload is detected.
     */
    fun findEmbeddedVideoStartOffset(file: File): Long? {
        return findEmbeddedVideoRange(file)?.first
    }

    /**
     * Resolves the exact `[startOffset, endOffset)` byte range of the embedded MP4 payload.
     */
    fun findEmbeddedVideoRange(file: File): LongRange? {
        if (!file.exists() || file.length() < MIN_MOTION_FILE_BYTES) return null
        val fileLength = file.length()
        val headerStr = runCatching { readHeaderAsLatin1(file) }.getOrNull() ?: return null

        // 1. Standard Android XMP Container:Directory (MotionPhoto v2)
        CONTAINER_MOTION_LENGTH_REGEX.find(headerStr)?.let { match ->
            val lenStr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val videoLength = lenStr.toLongOrNull()
            if (videoLength != null && videoLength in 1024L..MAX_TRAILER_BYTES && videoLength < fileLength) {
                val start = fileLength - videoLength
                if (looksLikeMp4At(file, start)) return start until fileLength
            }
        }

        // 2. Standard Android XMP MicroVideoOffset (MotionPhoto v1)
        MICRO_VIDEO_OFFSET_REGEX.find(headerStr)?.let { match ->
            val offsetStr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val offsetFromEnd = offsetStr.toLongOrNull()
            if (offsetFromEnd != null && offsetFromEnd in 1024L..MAX_TRAILER_BYTES && offsetFromEnd < fileLength) {
                val start = fileLength - offsetFromEnd
                if (looksLikeMp4At(file, start)) return start until fileLength
            }
        }

        // 3. O(1) SEF trailer directory (`SEFH` / `SEFT` marker 0x0A30 `MotionPhoto_Data`)
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                findSefMotionPhotoRange(raf, fileLength)
            }
        }.getOrNull()?.let { return it }

        // 4. Last-resort fallback linear scan for `MotionPhoto_Data` marker
        return findOemTrailerVideoOffset(file)?.let { it until fileLength }
    }

    /**
     * Extracts the embedded MP4 payload into a cached temp file for ExoPlayer playback.
     */
    suspend fun extractMotionPhotoVideo(
        context: Context,
        sourceFile: File,
        fileHash: String
    ): File? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) return@withContext null
        val cacheDir = File(context.cacheDir, "motion_photos").apply { mkdirs() }
        val outFile = File(cacheDir, "$fileHash.mp4")
        if (outFile.exists() && outFile.length() > 1024L) return@withContext outFile

        val range = findEmbeddedVideoRange(sourceFile) ?: return@withContext null
        val startOffset = range.first
        val endExclusive = (range.last + 1L).coerceAtMost(sourceFile.length())
        val length = endExclusive - startOffset
        if (length <= 1024L || length > MAX_TRAILER_BYTES) return@withContext null

        runCatching {
            RandomAccessFile(sourceFile, "r").use { raf ->
                raf.seek(startOffset)
                outFile.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var remaining = length
                    while (remaining > 0L) {
                        val read = raf.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        remaining -= read
                    }
                }
            }
            if (outFile.exists() && outFile.length() > 1024L) outFile else null
        }.getOrNull()
    }

    /**
     * Parses an SEF (`SEFH` ... `SEFT`) trailer directory in O(1) time to locate `MotionPhoto_Data` (0x0A30).
     */
    private fun findSefMotionPhotoRange(raf: RandomAccessFile, fileLength: Long): LongRange? {
        if (fileLength < 32L) return null
        return runCatching {
            val tail = ByteArray(12)
            raf.seek(fileLength - 12L)
            raf.readFully(tail)
            if (tail[8] != SEFT_FOOTER_MARKER[0] ||
                tail[9] != SEFT_FOOTER_MARKER[1] ||
                tail[10] != SEFT_FOOTER_MARKER[2] ||
                tail[11] != SEFT_FOOTER_MARKER[3]
            ) {
                return@runCatching null
            }

            val sefSize = readUInt32Le(tail, 4)
            if (sefSize < 12L || sefSize > MAX_SEF_DIR_BYTES.toLong()) return@runCatching null

            // Check both standard (`fileLength - 8 - sefSize`) and alt (`fileLength - 12 - sefSize`) offsets
            val candidatePositions = longArrayOf(
                fileLength - 8L - sefSize,
                fileLength - 12L - sefSize
            )
            var sefhPos = -1L
            val magic = ByteArray(4)
            for (pos in candidatePositions) {
                if (pos < 0L || pos + 16L > fileLength) continue
                raf.seek(pos)
                raf.readFully(magic)
                if (magic.contentEquals(SEFH_HEADER_MARKER)) {
                    sefhPos = pos
                    break
                }
            }
            if (sefhPos < 0L) return@runCatching null

            val dirBytes = (fileLength - 4L - sefhPos).toInt().coerceIn(12, MAX_SEF_DIR_BYTES)
            val dir = ByteArray(dirBytes)
            raf.seek(sefhPos)
            raf.readFully(dir)

            val fieldCount = readUInt32Le(dir, 8)
            if (fieldCount <= 0L || fieldCount > MAX_SEF_ENTRIES.toLong()) return@runCatching null

            val header = ByteArray(8)
            for (i in 0 until fieldCount.toInt()) {
                val entryOffset = 12 + i * 12
                if (entryOffset + 12 > dir.size) break
                val marker = readUInt16Le(dir, entryOffset + 2)
                if (marker != SEF_MARKER_MOTION_PHOTO_DATA) continue

                val offsetFromSefh = readUInt32Le(dir, entryOffset + 4)
                val fieldSize = readUInt32Le(dir, entryOffset + 8)
                val dataBlockStart = sefhPos - offsetFromSefh
                if (dataBlockStart < 0L || fieldSize < 16L || dataBlockStart + 8L >= sefhPos) continue

                raf.seek(dataBlockStart)
                raf.readFully(header)
                val nameLen = readUInt32Le(header, 4)
                if (nameLen !in 1L..64L) continue

                val videoStart = dataBlockStart + 8L + nameLen
                if (videoStart + 16L > sefhPos) continue
                if (!looksLikeMp4At(raf, fileLength, videoStart)) continue

                // Prefer exact entry end; handle variants where fieldSize excludes the 8+nameLen header
                val endWithHeader = dataBlockStart + fieldSize
                val endPayloadOnly = videoStart + fieldSize
                val videoEnd = when {
                    endPayloadOnly == sefhPos -> sefhPos
                    endWithHeader in (videoStart + 1024L)..sefhPos -> endWithHeader
                    else -> sefhPos
                }
                if (videoEnd - videoStart > 1024L) {
                    return@runCatching videoStart until videoEnd
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Walks top-level JPEG markers to check whether metadata segments continue past [length].
     * Properly skips embedded EXIF thumbnails (never fooled by a thumbnail's `FF DA`).
     */
    private fun jpegHeaderMayExtendPast(header: ByteArray, length: Int): Boolean {
        if (length < 4 || header[0] != 0xFF.toByte() || header[1] != 0xD8.toByte()) return false
        var pos = 2
        while (pos + 1 < length) {
            if (header[pos] != 0xFF.toByte()) return false
            while (pos < length && header[pos] == 0xFF.toByte()) pos++
            if (pos >= length) return true
            val marker = header[pos].toInt() and 0xFF
            pos++
            if (marker == 0xDA || marker == 0xD9) return false // Primary SOS or EOI reached inside buffer
            if (marker == 0x00 || marker == 0x01 || marker in 0xD0..0xD8) continue
            if (pos + 1 >= length) return true
            val segLen = ((header[pos].toInt() and 0xFF) shl 8) or (header[pos + 1].toInt() and 0xFF)
            if (segLen < 2) return false
            pos += segLen
        }
        return true
    }

    private fun containsXmpMotionMarker(bytes: ByteArray, length: Int): Boolean {
        return indexOfBytes(bytes, length, MOTION_PHOTO_HEADER_MARKER) >= 0 ||
            indexOfBytes(bytes, length, MICRO_VIDEO_HEADER_MARKER) >= 0
    }

    private fun readRangeSafe(raf: RandomAccessFile, offset: Long, dst: ByteArray, length: Int): Boolean {
        return runCatching {
            raf.seek(offset)
            raf.readFully(dst, 0, length)
            true
        }.getOrDefault(false)
    }

    private fun readUInt16Le(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun readUInt32Le(buf: ByteArray, offset: Int): Long {
        return (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)
    }

    private fun readHeaderAsLatin1(file: File): String {
        return RandomAccessFile(file, "r").use { raf ->
            val scanBytes = minOf(file.length(), HEADER_SCAN_BYTES.toLong()).toInt()
            val buf = ByteArray(scanBytes)
            raf.readFully(buf)
            String(buf, Charsets.ISO_8859_1)
        }
    }

    private fun looksLikeMp4At(file: File, offset: Long): Boolean {
        val fileLength = file.length()
        if (offset < 0L || offset + 12L > fileLength) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                looksLikeMp4At(raf, fileLength, offset)
            }
        }.getOrDefault(false)
    }

    private fun looksLikeMp4At(raf: RandomAccessFile, fileLength: Long, offset: Long): Boolean {
        if (offset < 0L || offset + 12L > fileLength) return false
        return runCatching {
            raf.seek(offset + 4L)
            val sig = ByteArray(4)
            raf.readFully(sig)
            sig.contentEquals(MP4_FTYP_MARKER)
        }.getOrDefault(false)
    }

    private fun findOemTrailerVideoOffset(file: File): Long? {
        val fileLength = file.length()
        val scanTail = minOf(fileLength, 16L * 1024L * 1024L).toInt()
        val start = fileLength - scanTail
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val chunkSize = 128 * 1024
                val overlap = OEM_TRAILER_MARKER.size
                val buffer = ByteArray(chunkSize + overlap)
                var pos = start
                var carried = 0
                while (pos < fileLength) {
                    val toRead = minOf(chunkSize.toLong(), fileLength - pos).toInt()
                    val read = raf.read(buffer, carried, toRead)
                    if (read <= 0) break
                    val total = carried + read
                    val idx = indexOfBytes(buffer, total, OEM_TRAILER_MARKER)
                    if (idx >= 0) {
                        val candidate = (pos - carried) + idx + OEM_TRAILER_MARKER.size
                        if (looksLikeMp4At(file, candidate)) return@use candidate
                    }
                    pos += read
                    carried = minOf(overlap, total)
                    System.arraycopy(buffer, total - carried, buffer, 0, carried)
                }
                null
            }
        }.getOrNull()
    }

    private fun indexOfBytes(haystack: ByteArray, length: Int, needle: ByteArray): Int {
        val needleLen = needle.size
        if (needleLen == 0 || length < needleLen) return -1
        val first = needle[0]
        val limit = length - needleLen
        var i = 0
        while (i <= limit) {
            if (haystack[i] == first) {
                var matched = true
                for (j in 1 until needleLen) {
                    if (haystack[i + j] != needle[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) return i
            }
            i++
        }
        return -1
    }
}
