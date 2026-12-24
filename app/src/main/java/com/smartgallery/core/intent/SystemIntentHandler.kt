package com.smartgallery.core.intent

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import com.smartgallery.data.local.entity.MediaFileEntity
import java.io.File

/**
 * Represents how the gallery was launched (Normal Launcher vs. Inbound Intent FR-1.6).
 */
sealed class LaunchIntentMode {
    data object Normal : LaunchIntentMode()

    /**
     * Launched via ACTION_PICK or ACTION_GET_CONTENT from Discord, Telegram, Chrome, etc.
     * Lets the user filter by AI tags / folders and tap a photo to return its URI.
     */
    data class PickerMode(val mimeFilter: String = "*/*") : LaunchIntentMode()

    /**
     * Launched via ACTION_VIEW from an external file manager to deep-zoom an image.
     */
    data class ExternalViewMode(val targetUri: Uri, val mimeType: String?) : LaunchIntentMode()
}

/**
 * System-Wide Intent & Android Storage Permission Handler (FR-1.6 & Section 7.1).
 */
object SystemIntentHandler {

    fun parseInboundIntent(intent: Intent?): LaunchIntentMode {
        if (intent == null) return LaunchIntentMode.Normal
        return when (intent.action) {
            Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT -> {
                LaunchIntentMode.PickerMode(intent.type ?: "image/*")
            }
            Intent.ACTION_VIEW -> {
                val dataUri = intent.data
                if (dataUri != null) {
                    LaunchIntentMode.ExternalViewMode(dataUri, intent.type)
                } else {
                    LaunchIntentMode.Normal
                }
            }
            else -> LaunchIntentMode.Normal
        }
    }

    /**
     * Completes an inbound ACTION_PICK / ACTION_GET_CONTENT request by returning a
     * grant-enabled FileProvider (or MediaStore content) URI to the calling app.
     */
    fun finishPickerWithSelection(activity: Activity, media: MediaFileEntity) {
        val uri = resolveShareableUri(activity, media) ?: run {
            activity.setResult(Activity.RESULT_CANCELED)
            activity.finish()
            return
        }
        val resultIntent = Intent().apply {
            data = uri
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.setResult(Activity.RESULT_OK, resultIntent)
        activity.finish()
    }

    /**
     * FR-1.6 Outbound: Share media via ACTION_SEND with secure FileProvider URI.
     */
    fun shareMedia(context: Context, media: MediaFileEntity) {
        val uri = resolveShareableUri(context, media) ?: return
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = media.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share via"))
        }
    }

    /**
     * Multi-select share via ACTION_SEND_MULTIPLE.
     */
    fun shareMultipleMedia(context: Context, items: List<MediaFileEntity>) {
        if (items.isEmpty()) return
        if (items.size == 1) {
            shareMedia(context, items.first())
            return
        }
        val uris = ArrayList<Uri>(items.size)
        var hasImage = false
        var hasVideo = false
        for (item in items) {
            val uri = resolveShareableUri(context, item) ?: continue
            uris.add(uri)
            if (item.mimeType.startsWith("video/", ignoreCase = true)) hasVideo = true else hasImage = true
        }
        if (uris.isEmpty()) return
        val shareType = when {
            hasImage && hasVideo -> "*/*"
            hasVideo -> "video/*"
            else -> "image/*"
        }
        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = shareType
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, "Share ${uris.size} items"))
        }
    }

    /**
     * FR-1.6 Outbound: Launch external editor via ACTION_EDIT.
     */
    fun editMedia(context: Context, media: MediaFileEntity) {
        val uri = resolveShareableUri(context, media) ?: return
        val editIntent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(uri, media.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(editIntent, "Edit with"))
        }
    }

    /**
     * FR-1.6 Outbound: "Open With..." external viewer/app via ACTION_VIEW + FileProvider.
     */
    fun openWithExternalApp(context: Context, media: MediaFileEntity) {
        val uri = resolveShareableUri(context, media) ?: return
        val openIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, media.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(openIntent, "Open with"))
        }
    }

    /**
     * Returns the correct MediaStore content collection URI for images vs. videos.
     */
    fun mediaStoreCollectionUri(mimeType: String): Uri {
        return if (mimeType.startsWith("video/", ignoreCase = true)) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
    }

    /**
     * Check & request MANAGE_EXTERNAL_STORAGE / ACTION_REQUEST_MANAGE_MEDIA
     * for silent instant Vault and Trash operations across Android 11-16+.
     */
    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun canManageMedia(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaStore.canManageMedia(context)
        } else {
            true
        }
    }

    fun requestManageExternalStorage(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { context.startActivity(intent) }.onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        }
    }

    fun requestManageMediaPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_MANAGE_MEDIA,
                Uri.parse("package:${context.packageName}")
            )
            runCatching { context.startActivity(intent) }
        }
    }

    private fun resolveShareableUri(context: Context, media: MediaFileEntity): Uri? {
        val file = File(media.filePath)
        if (file.exists()) {
            val providerUri = runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            }.getOrNull()
            if (providerUri != null) return providerUri
        }
        return media.mediaStoreId?.let { id ->
            ContentUris.withAppendedId(mediaStoreCollectionUri(media.mimeType), id)
        }
    }
}
