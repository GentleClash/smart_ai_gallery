package com.smartgallery.core.ai

import android.content.Context
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class PluginDownloadProgress(
    val modelId: String,
    val currentFileName: String,
    val fileIndex: Int,
    val fileCount: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val verifying: Boolean = false
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class FileIntegrityCheck(
    val relativePath: String,
    val localFileName: String,
    val expectedBytes: Long,
    val actualBytes: Long,
    val expectedSha256: String,
    val actualSha256: String?,
    val exists: Boolean
) {
    val passed: Boolean
        get() = exists && actualBytes == expectedBytes &&
            actualSha256.equals(expectedSha256, ignoreCase = true)
}

data class PluginIntegrityReport(
    val modelId: String,
    val checks: List<FileIntegrityCheck>,
    val strayTempFiles: List<String>
) {
    val allPassed: Boolean get() = checks.all { it.passed } && strayTempFiles.isEmpty()
}

/**
 * Manages optional AI plugin storage, atomic `.tmp` downloads with exact byte-size + SHA-256
 * verification, startup cleanup of partial `.tmp` files, and clean plugin uninstallation.
 */
class ModelPluginManager(context: Context) {

    private val appContext = context.applicationContext
    val pluginsRootDir: File = File(appContext.filesDir, PLUGINS_DIR_NAME)

    private val _downloadProgress = MutableStateFlow<PluginDownloadProgress?>(null)
    val downloadProgress: StateFlow<PluginDownloadProgress?> = _downloadProgress.asStateFlow()

    @Volatile
    private var cancelRequested = false

    init {
        pluginsRootDir.mkdirs()
        cleanupOrphanedTempFiles()
    }

    fun getVariantDir(variant: PluginVariant): File =
        File(File(pluginsRootDir, variant.pluginId), variant.modelId)

    fun getVariantFile(variant: PluginVariant, localFileName: String): File =
        File(getVariantDir(variant), localFileName)

    fun isVariantInstalledQuick(variant: PluginVariant): Boolean {
        val dir = getVariantDir(variant)
        if (!dir.exists()) return false
        return variant.files.all { spec ->
            val f = File(dir, spec.localFileName)
            f.exists() && f.isFile && f.length() == spec.exactBytes
        }
    }

    fun getInstalledVariantForPlugin(pluginId: String): PluginVariant? {
        val plugin = AiPluginRegistry.ALL_PLUGINS.firstOrNull { it.pluginId == pluginId } ?: return null
        return plugin.variants.firstOrNull { isVariantInstalledQuick(it) }
    }

    fun getVariantDiskBytes(variant: PluginVariant): Long {
        val dir = getVariantDir(variant)
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    /**
     * Removes any leftover partial `.tmp` files from interrupted downloads.
     */
    fun cleanupOrphanedTempFiles(): Int {
        if (!pluginsRootDir.exists()) return 0
        var removed = 0
        pluginsRootDir.walkTopDown().forEach { f ->
            if (f.isFile && f.name.endsWith(".tmp")) {
                if (runCatching { f.delete() }.getOrDefault(false)) removed++
            }
        }
        return removed
    }

    fun findTempFiles(): List<String> {
        if (!pluginsRootDir.exists()) return emptyList()
        val found = mutableListOf<String>()
        pluginsRootDir.walkTopDown().forEach { f ->
            if (f.isFile && f.name.endsWith(".tmp")) {
                found.add(f.relativeTo(pluginsRootDir).path)
            }
        }
        return found
    }

    /**
     * Used by Dev Verification to verify `.tmp` creation & cleanup without touching real model files.
     */
    fun simulateTempFileCleanupCheck(variant: PluginVariant): Pair<Boolean, String> {
        val dir = getVariantDir(variant).apply { mkdirs() }
        val fakeTmp = File(dir, "interrupted_test.onnx.tmp")
        return try {
            fakeTmp.writeBytes(ByteArray(4096) { 0x5A })
            val created = fakeTmp.exists()
            val cleanedCount = cleanupOrphanedTempFiles()
            val gone = !fakeTmp.exists()
            (created && cleanedCount >= 1 && gone) to
                "Created=${created}, Cleaned=$cleanedCount file(s), Remaining=${!gone}"
        } catch (t: Throwable) {
            false to (t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { if (fakeTmp.exists()) fakeTmp.delete() }
        }
    }

    fun requestCancelDownload() {
        cancelRequested = true
    }

    /**
     * Downloads all files for [variant] into `.tmp` files, verifies exact byte count AND SHA-256
     * digest, and atomically renames each file into place only after verification succeeds.
     * Enforces single-variant-per-plugin by removing any other installed variant of the same plugin
     * once the new variant is completely downloaded and verified.
     */
    suspend fun downloadVariant(variant: PluginVariant): Result<PluginVariant> =
        withContext(Dispatchers.IO) {
            cancelRequested = false
            cleanupOrphanedTempFiles()

            val targetDir = getVariantDir(variant).apply { mkdirs() }
            val totalBytes = variant.totalBytes
            var completedBytes = 0L

            try {
                variant.files.forEachIndexed { idx, spec ->
                    if (cancelRequested) {
                        throw CancellationException("Download cancelled")
                    }
                    val finalFile = File(targetDir, spec.localFileName)
                    if (finalFile.exists() && finalFile.length() == spec.exactBytes &&
                        computeSha256(finalFile).equals(spec.sha256, ignoreCase = true)
                    ) {
                        completedBytes += spec.exactBytes
                        _downloadProgress.value = PluginDownloadProgress(
                            modelId = variant.modelId,
                            currentFileName = spec.localFileName,
                            fileIndex = idx + 1,
                            fileCount = variant.files.size,
                            bytesDownloaded = completedBytes,
                            totalBytes = totalBytes
                        )
                        return@forEachIndexed
                    }

                    val tmpFile = File(targetDir, "${spec.localFileName}.tmp")
                    if (tmpFile.exists()) tmpFile.delete()

                    val fileBytes = downloadAndHashToTemp(
                        url = spec.url(variant.baseUrl),
                        tmpFile = tmpFile,
                        onBytes = { readSoFar ->
                            _downloadProgress.value = PluginDownloadProgress(
                                modelId = variant.modelId,
                                currentFileName = spec.localFileName,
                                fileIndex = idx + 1,
                                fileCount = variant.files.size,
                                bytesDownloaded = (completedBytes + readSoFar).coerceAtMost(totalBytes),
                                totalBytes = totalBytes
                            )
                        }
                    )

                    _downloadProgress.value = PluginDownloadProgress(
                        modelId = variant.modelId,
                        currentFileName = spec.localFileName,
                        fileIndex = idx + 1,
                        fileCount = variant.files.size,
                        bytesDownloaded = (completedBytes + fileBytes.first).coerceAtMost(totalBytes),
                        totalBytes = totalBytes,
                        verifying = true
                    )

                    if (fileBytes.first != spec.exactBytes) {
                        tmpFile.delete()
                        throw IllegalStateException(
                            "Size mismatch for ${spec.relativePath}: expected ${spec.exactBytes} B, got ${fileBytes.first} B"
                        )
                    }
                    if (!fileBytes.second.equals(spec.sha256, ignoreCase = true)) {
                        tmpFile.delete()
                        throw IllegalStateException(
                            "SHA-256 mismatch for ${spec.relativePath} (expected ${spec.sha256.take(12)}…, got ${fileBytes.second.take(12)}…)"
                        )
                    }

                    // Atomic rename into final path
                    if (finalFile.exists()) finalFile.delete()
                    val renamed = tmpFile.renameTo(finalFile)
                    if (!renamed) {
                        tmpFile.copyTo(finalFile, overwrite = true)
                        tmpFile.delete()
                    }
                    completedBytes += spec.exactBytes
                }

                // Remove any other variant of the same plugin so S0 and S2 are never mixed or double-stored
                val plugin = AiPluginRegistry.ALL_PLUGINS.firstOrNull { it.pluginId == variant.pluginId }
                plugin?.variants?.filter { it.modelId != variant.modelId }?.forEach { other ->
                    val otherDir = getVariantDir(other)
                    if (otherDir.exists()) otherDir.deleteRecursively()
                }

                Result.success(variant)
            } catch (ce: CancellationException) {
                cleanupOrphanedTempFiles()
                Result.failure(ce)
            } catch (t: Throwable) {
                cleanupOrphanedTempFiles()
                Result.failure(t)
            } finally {
                _downloadProgress.value = null
            }
        }

    private fun downloadAndHashToTemp(
        url: String,
        tmpFile: File,
        onBytes: (Long) -> Unit
    ): Pair<Long, String> {
        var currentUrl = url
        var redirects = 0
        var connection: HttpURLConnection? = null
        try {
            while (true) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "SmartAIGallery-Android")
                }
                val code = conn.responseCode
                if (code in 300..399 && redirects < 6) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) {
                        throw IllegalStateException("Redirect with empty Location header")
                    }
                    currentUrl = location
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP $code while downloading plugin file")
                }
                connection = conn
                break
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            var lastReportMs = 0L
            val buffer = ByteArray(64 * 1024)
            connection.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        if (cancelRequested) {
                            throw CancellationException("Download cancelled")
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 120L) {
                            lastReportMs = now
                            onBytes(written)
                        }
                    }
                    output.fd.sync()
                }
            }
            onBytes(written)
            return written to digest.digest().toHex()
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun verifyVariantIntegrity(variant: PluginVariant): PluginIntegrityReport =
        withContext(Dispatchers.IO) {
            val dir = getVariantDir(variant)
            val checks = variant.files.map { spec ->
                val f = File(dir, spec.localFileName)
                if (!f.exists() || !f.isFile) {
                    FileIntegrityCheck(
                        relativePath = spec.relativePath,
                        localFileName = spec.localFileName,
                        expectedBytes = spec.exactBytes,
                        actualBytes = 0L,
                        expectedSha256 = spec.sha256,
                        actualSha256 = null,
                        exists = false
                    )
                } else {
                    val actualBytes = f.length()
                    val sha = if (actualBytes == spec.exactBytes) computeSha256(f) else null
                    FileIntegrityCheck(
                        relativePath = spec.relativePath,
                        localFileName = spec.localFileName,
                        expectedBytes = spec.exactBytes,
                        actualBytes = actualBytes,
                        expectedSha256 = spec.sha256,
                        actualSha256 = sha,
                        exists = true
                    )
                }
            }
            PluginIntegrityReport(
                modelId = variant.modelId,
                checks = checks,
                strayTempFiles = findTempFiles()
            )
        }

    /**
     * Deletes [variant] files from disk and, for OCR plugins, removes `media_ocr` rows and resets
     * [variant.indexBitmaskFlag] (`index_status = index_status & ~16`) when [dao] is supplied so
     * reinstalling OCR does not skip previously indexed photos.
     */
    suspend fun uninstallVariant(variant: PluginVariant, dao: GalleryDao? = null): Long =
        withContext(Dispatchers.IO) {
            val freed = getVariantDiskBytes(variant)
            val dir = getVariantDir(variant)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
            if (dao != null && variant.config is OcrModelConfig) {
                dao.deleteOcrForModel(variant.modelId)
                dao.clearIndexStatusBit(variant.indexBitmaskFlag)
            }
            cleanupOrphanedTempFiles()
            freed
        }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
    }

    companion object {
        const val PLUGINS_DIR_NAME = "ai_plugins"
        private const val HEX = "0123456789abcdef"
    }
}
