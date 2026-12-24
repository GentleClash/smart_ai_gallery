package com.smartgallery.core.hash

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fast Content Hash Engine (Blueprint Section 3.1 & FR-2.1).
 *
 * Computes canonical 64-bit xxHash64 over:
 *   [First 64KB] + [Middle 64KB] + [8-byte Little-Endian File Size]
 *
 * Guarantees sub-millisecond content identity tracking so file moves, renames,
 * folder reorganizations, Trash staging, or Biometric Private Vault (.nomedia)
 * transfers NEVER invalidate existing embeddings, tags, or manual cluster links.
 */
object XxHash64 {

    private const val PRIME64_1 = -0x61c8864e7a143579L // 0x9E3779B185EBCA87UL
    private const val PRIME64_2 = -0x3d4d51c2d82b14b1L // 0xC2B2AE3D27D4EB4FUL
    private const val PRIME64_3 = 0x165667b19e3779f9L  // 0x165667B19E3779F9UL
    private const val PRIME64_4 = -0x7a1435883d4d519dL // 0x85EBCA77C2B2AE63UL
    private const val PRIME64_5 = 0x27d4eb2f165667c5L  // 0x27D4EB2F165667C5UL

    private const val CHUNK_SIZE_BYTES = 64 * 1024 // 64 KB

    /**
     * Computes the Blueprint-specified Fast Content Hash:
     * First 64KB + Middle 64KB + 8-byte File Size.
     *
     * @return 16-character lowercase hexadecimal xxHash64 string.
     */
    fun computeFastFileHash(file: File, seed: Long = 0L): String {
        return computeFastFileHashWithHeader(file, seed, scratchBuffer = null, onHeader = null)
    }

    /**
     * Computes the same canonical xxHash64 ([First 64KB] + [Middle 64KB] + [8-byte File Size])
     * while optionally reusing [scratchBuffer] (size >= 128KB + 8), passing the already-read
     * first 64KB header slice to [onHeader], and optionally letting [onOpenRaf] inspect the
     * already-open [RandomAccessFile] after hashing (avoiding a second FUSE open/close syscall).
     */
    fun computeFastFileHashWithHeader(
        file: File,
        seed: Long = 0L,
        scratchBuffer: ByteArray? = null,
        onHeader: ((header: ByteArray, length: Int) -> Unit)? = null,
        onOpenRaf: ((raf: RandomAccessFile, fileSize: Long, header: ByteArray, headerLength: Int) -> Unit)? = null
    ): String {
        val fileSize = file.length()
        if (!file.exists() || fileSize <= 0L) {
            return formatHex(hashBytes(file.absolutePath.encodeToByteArray(), seed))
        }

        return RandomAccessFile(file, "r").use { raf ->
            val firstReadSize = minOf(fileSize, CHUNK_SIZE_BYTES.toLong()).toInt()
            val middleOffset = if (fileSize > CHUNK_SIZE_BYTES * 2L) {
                (fileSize / 2L) - (CHUNK_SIZE_BYTES / 2L)
            } else if (fileSize > CHUNK_SIZE_BYTES) {
                CHUNK_SIZE_BYTES.toLong()
            } else {
                -1L
            }

            val middleReadSize = if (middleOffset > 0L) {
                minOf(fileSize - middleOffset, CHUNK_SIZE_BYTES.toLong()).toInt()
            } else {
                0
            }

            val totalBufferSize = firstReadSize + middleReadSize + Long.SIZE_BYTES
            val buffer = if (scratchBuffer != null && scratchBuffer.size >= totalBufferSize) {
                scratchBuffer
            } else {
                ByteArray(totalBufferSize)
            }

            // 1. Read First 64KB
            raf.seek(0L)
            raf.readFully(buffer, 0, firstReadSize)

            // Let caller inspect the first 64KB (e.g., XMP Motion Photo check) with zero extra I/O
            onHeader?.invoke(buffer, firstReadSize)

            // 2. Read Middle 64KB (if file > 64KB)
            if (middleReadSize > 0) {
                raf.seek(middleOffset)
                raf.readFully(buffer, firstReadSize, middleReadSize)
            }

            // 3. Append 8-byte File Size (Little Endian)
            val sizeOffset = firstReadSize + middleReadSize
            ByteBuffer.wrap(buffer, sizeOffset, Long.SIZE_BYTES)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putLong(fileSize)

            val rawHash = hashBytes(buffer, totalBufferSize, seed)
            // After rawHash is computed, buffer[0..firstReadSize) still holds the unmodified first 64KB header
            onOpenRaf?.invoke(raf, fileSize, buffer, firstReadSize)
            formatHex(rawHash)
        }
    }

    /**
     * Pure Kotlin canonical xxHash64 implementation over a ByteArray.
     */
    fun hashBytes(input: ByteArray, seed: Long = 0L): Long = hashBytes(input, input.size, seed)

    fun hashBytes(input: ByteArray, length: Int, seed: Long = 0L): Long {
        val buf = ByteBuffer.wrap(input, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 0
        var h64: Long

        if (length >= 32) {
            val limit = length - 32
            var v1 = seed + PRIME64_1 + PRIME64_2
            var v2 = seed + PRIME64_2
            var v3 = seed
            var v4 = seed - PRIME64_1

            do {
                v1 = round(v1, buf.getLong(offset))
                offset += 8
                v2 = round(v2, buf.getLong(offset))
                offset += 8
                v3 = round(v3, buf.getLong(offset))
                offset += 8
                v4 = round(v4, buf.getLong(offset))
                offset += 8
            } while (offset <= limit)

            h64 = java.lang.Long.rotateLeft(v1, 1) +
                java.lang.Long.rotateLeft(v2, 7) +
                java.lang.Long.rotateLeft(v3, 12) +
                java.lang.Long.rotateLeft(v4, 18)

            h64 = mergeRound(h64, v1)
            h64 = mergeRound(h64, v2)
            h64 = mergeRound(h64, v3)
            h64 = mergeRound(h64, v4)
        } else {
            h64 = seed + PRIME64_5
        }

        h64 += length.toLong()

        while (offset + 8 <= length) {
            val k1 = round(0L, buf.getLong(offset))
            h64 = h64 xor k1
            h64 = java.lang.Long.rotateLeft(h64, 27) * PRIME64_1 + PRIME64_4
            offset += 8
        }

        if (offset + 4 <= length) {
            val k1 = (buf.getInt(offset).toLong() and 0xFFFFFFFFL) * PRIME64_1
            h64 = h64 xor k1
            h64 = java.lang.Long.rotateLeft(h64, 23) * PRIME64_2 + PRIME64_3
            offset += 4
        }

        while (offset < length) {
            val k1 = (input[offset].toLong() and 0xFFL) * PRIME64_5
            h64 = h64 xor k1
            h64 = java.lang.Long.rotateLeft(h64, 11) * PRIME64_1
            offset++
        }

        return avalanche(h64)
    }

    private fun round(acc: Long, input: Long): Long {
        var result = acc + input * PRIME64_2
        result = java.lang.Long.rotateLeft(result, 31)
        result *= PRIME64_1
        return result
    }

    private fun mergeRound(acc: Long, value: Long): Long {
        val k1 = round(0L, value)
        var result = acc xor k1
        result = result * PRIME64_1 + PRIME64_4
        return result
    }

    private fun avalanche(h: Long): Long {
        var hash = h
        hash = hash xor (hash ushr 33)
        hash *= PRIME64_2
        hash = hash xor (hash ushr 29)
        hash *= PRIME64_3
        hash = hash xor (hash ushr 32)
        return hash
    }

    fun formatHex(hash: Long): String = java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0')
}
