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
 * System-Wide Intent & OneUI Permission Handler (FR-1.6 & Section 7.1).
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
     * grant-enabled FileProvider URI to the calling app (Discord, Telegram, Chrome, etc.).
     */
    fun finishPickerWithSelection(activity: Activity, media: MediaFileEntity) {
        val uri = resolveShareableUri(activity, media)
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
        val uri = resolveShareableUri(context, media)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = media.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share via"))
    }

    /**
     * FR-1.6 Outbound: Launch external editor via ACTION_EDIT.
     */
    fun editMedia(context: Context, media: MediaFileEntity) {
        val uri = resolveShareableUri(context, media)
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
        val uri = resolveShareableUri(context, media)
        val openIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, media.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(openIntent, "Open with"))
        }
    }

    /**
     * Section 7.1: Check & request MANAGE_EXTERNAL_STORAGE / ACTION_REQUEST_MANAGE_MEDIA
     * for silent instant Vault and Trash operations on Samsung OneUI.
     */
    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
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
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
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

    private fun resolveShareableUri(context: Context, media: MediaFileEntity): Uri {
        val file = File(media.filePath)
        if (file.exists()) {
            return runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            }.getOrElse { Uri.fromFile(file) }
        }
        return media.mediaStoreId?.let { id ->
            ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
        } ?: Uri.parse("file://${media.filePath}")
    }
}
