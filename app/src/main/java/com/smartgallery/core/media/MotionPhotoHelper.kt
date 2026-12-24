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

    /**
     * Zero-I/O, allocation-free header check for bulk gallery scanning.
     * Inspects already-read initial header bytes for standard Android Motion Photo v1/v2 XMP markers.
     * Deep 16MB tail scans are intentionally avoided during bulk indexing.
     */
    fun isMotionPhotoHeaderBytes(headerBytes: ByteArray, length: Int, fileLength: Long): Boolean {
        if (fileLength < MIN_MOTION_FILE_BYTES || length <= 0) return false
        val safeLen = minOf(headerBytes.size, length)
        return indexOfBytes(headerBytes, safeLen, MOTION_PHOTO_HEADER_MARKER) >= 0 ||
            indexOfBytes(headerBytes, safeLen, MICRO_VIDEO_HEADER_MARKER) >= 0
    }

    fun isMotionPhoto(file: File): Boolean {
        if (!file.exists() || file.length() < MIN_MOTION_FILE_BYTES) return false
        return runCatching {
            val headerStr = readHeaderAsLatin1(file)
            headerStr.contains("MotionPhoto") ||
                headerStr.contains("MicroVideo") ||
                findOemTrailerVideoOffset(file) != null
        }.getOrDefault(false)
    }

    /**
     * Resolves the byte offset from the start of [file] where the embedded MP4 begins,
     * or null if no valid embedded video payload is detected.
     */
    fun findEmbeddedVideoStartOffset(file: File): Long? {
        if (!file.exists() || file.length() < MIN_MOTION_FILE_BYTES) return null
        val fileLength = file.length()
        val headerStr = runCatching { readHeaderAsLatin1(file) }.getOrNull() ?: return null

        // 1. Standard Android XMP Container:Directory (MotionPhoto v2)
        CONTAINER_MOTION_LENGTH_REGEX.find(headerStr)?.let { match ->
            val lenStr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val videoLength = lenStr.toLongOrNull()
            if (videoLength != null && videoLength in 1024L..MAX_TRAILER_BYTES && videoLength < fileLength) {
                val start = fileLength - videoLength
                if (looksLikeMp4At(file, start)) return start
            }
        }

        // 2. Standard Android XMP MicroVideoOffset (MotionPhoto v1)
        MICRO_VIDEO_OFFSET_REGEX.find(headerStr)?.let { match ->
            val offsetStr = match.groupValues[1].ifEmpty { match.groupValues[2] }
            val offsetFromEnd = offsetStr.toLongOrNull()
            if (offsetFromEnd != null && offsetFromEnd in 1024L..MAX_TRAILER_BYTES && offsetFromEnd < fileLength) {
                val start = fileLength - offsetFromEnd
                if (looksLikeMp4At(file, start)) return start
            }
        }

        // 3. Fallback OEM MotionPhoto_Data marker trailer
        return findOemTrailerVideoOffset(file)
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

        val startOffset = findEmbeddedVideoStartOffset(sourceFile) ?: return@withContext null
        val length = sourceFile.length() - startOffset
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

    private fun readHeaderAsLatin1(file: File): String {
        return RandomAccessFile(file, "r").use { raf ->
            val scanBytes = minOf(file.length(), HEADER_SCAN_BYTES.toLong()).toInt()
            val buf = ByteArray(scanBytes)
            raf.readFully(buf)
            String(buf, Charsets.ISO_8859_1)
        }
    }

    private fun looksLikeMp4At(file: File, offset: Long): Boolean {
        if (offset < 0L || offset + 12L > file.length()) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset + 4L)
                val sig = ByteArray(4)
                raf.readFully(sig)
                sig.contentEquals(MP4_FTYP_MARKER)
            }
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
