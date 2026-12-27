package com.smartgallery.core.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val latestTag: String,
    val releaseName: String,
    val releaseNotes: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?
)

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateCheckResult
    data class UpToDate(val currentVersion: String) : AppUpdateCheckResult
    data class Error(val message: String) : AppUpdateCheckResult
}

/**
 * Lightweight GitHub Releases update checker using standard HttpURLConnection.
 * Never throws; automatic launch checks should ignore [AppUpdateCheckResult.Error].
 */
object AppUpdateChecker {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/GentleClash/smart_ai_gallery/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 8_000

    suspend fun checkLatestRelease(currentVersionName: String): AppUpdateCheckResult =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SmartAIGallery/$currentVersionName")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@withContext AppUpdateCheckResult.Error("HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) {
                    return@withContext AppUpdateCheckResult.UpToDate(currentVersionName)
                }
                val tag = json.optString("tag_name").trim()
                val htmlUrl = json.optString("html_url").trim()
                if (tag.isEmpty() || htmlUrl.isEmpty()) {
                    return@withContext AppUpdateCheckResult.UpToDate(currentVersionName)
                }
                if (!isNewerVersion(latestTag = tag, currentVersion = currentVersionName)) {
                    return@withContext AppUpdateCheckResult.UpToDate(currentVersionName)
                }
                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            val dl = asset.optString("browser_download_url").trim()
                            if (dl.isNotEmpty()) {
                                apkUrl = dl
                                break
                            }
                        }
                    }
                }
                val notes = json.optString("body").trim().take(1200)
                val title = json.optString("name").trim().ifEmpty { tag }
                AppUpdateCheckResult.UpdateAvailable(
                    AppUpdateInfo(
                        latestTag = tag,
                        releaseName = title,
                        releaseNotes = notes,
                        releaseUrl = htmlUrl,
                        apkDownloadUrl = apkUrl
                    )
                )
            } catch (t: Throwable) {
                AppUpdateCheckResult.Error(t.message ?: t.javaClass.simpleName)
            } finally {
                conn?.disconnect()
            }
        }

    internal fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        val latest = parseCoreVersion(latestTag) ?: return false
        val current = parseCoreVersion(currentVersion) ?: return false
        val maxLen = maxOf(latest.size, current.size)
        for (i in 0 until maxLen) {
            val l = latest.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    private fun parseCoreVersion(raw: String): List<Int>? {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split('.').map { it.toIntOrNull() ?: return null }
        return parts.ifEmpty { null }
    }
}
