package com.smartgallery.core.media

import androidx.exifinterface.media.ExifInterface
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.IndexStatusBitmask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Reads EXIF camera/exposure attributes and Room index/tag metadata for the viewer info sheet.
 */
object ExifMetadataReader {

    suspend fun inspect(dao: GalleryDao, fileHash: String): ExifMetadata? =
        withContext(Dispatchers.IO) {
            val media = dao.getMediaByHash(fileHash) ?: return@withContext null
            val file = File(media.filePath)
            val tags = dao.getTagsForFile(fileHash)
            val faces = dao.getFacesForFile(fileHash)

            var cameraMakeModel = ""
            var lensInfo = ""
            var exposureInfo = ""
            val colorSpace = when {
                media.mimeType.contains("heic", ignoreCase = true) ||
                    media.mimeType.contains("avif", ignoreCase = true) -> "Display P3 / HDR"
                media.mimeType.startsWith("video/", ignoreCase = true) -> "Video"
                else -> "sRGB"
            }

            if (file.exists()) {
                runCatching {
                    val exif = ExifInterface(file)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty().trim()
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty().trim()
                    if (make.isNotEmpty() || model.isNotEmpty()) {
                        cameraMakeModel = "$make $model".trim()
                    }
                    val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
                    val fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                    if (!focal.isNullOrEmpty() || !fNumber.isNullOrEmpty()) {
                        lensInfo = listOfNotNull(
                            focal?.let { "${it}mm" },
                            fNumber?.let { "f/$it" }
                        ).joinToString(" ")
                    }
                    val exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                    val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                    if (!exposure.isNullOrEmpty() || !iso.isNullOrEmpty()) {
                        exposureInfo = listOfNotNull(
                            exposure?.let { "${it}s" },
                            iso?.let { "ISO $it" }
                        ).joinToString(" • ")
                    }
                }
            }

            val orientationLabel = when (media.exifOrientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> "Rotated 90°"
                ExifInterface.ORIENTATION_ROTATE_180 -> "Rotated 180°"
                ExifInterface.ORIENTATION_ROTATE_270 -> "Rotated 270°"
                else -> "Normal"
            }

            val stages = buildList {
                if ((media.indexStatus and IndexStatusBitmask.CLIP_EMBEDDED) != 0) add("Visual search")
                if ((media.indexStatus and IndexStatusBitmask.WD14_TAGGED) != 0) add("Tags")
                if ((media.indexStatus and IndexStatusBitmask.FACE_DETECTED) != 0) add("Face detection")
                if ((media.indexStatus and IndexStatusBitmask.FACE_EMBEDDED) != 0) {
                    add(if (media.is2dIllustration == 1) "Illustration identity" else "Face identity")
                }
            }

            ExifMetadata(
                fileHash = media.contentHash.ifEmpty { media.fileHash },
                fileName = file.name,
                filePath = media.filePath,
                folderName = media.folderName,
                mimeType = media.mimeType,
                resolution = "${media.width} × ${media.height} (${String.format(Locale.US, "%.1f", (media.width * media.height) / 1_000_000f)} MP)",
                fileSizeFormatted = formatFileSize(media.fileSize),
                exifOrientationLabel = orientationLabel,
                cameraMakeModel = cameraMakeModel,
                lensAndFocalLength = lensInfo,
                exposureDetails = exposureInfo,
                colorSpace = colorSpace,
                isMotionPhoto = media.isMotionPhoto == 1,
                is10BitHeicOrAvif = media.mimeType.contains("heic", ignoreCase = true) ||
                    media.mimeType.contains("avif", ignoreCase = true),
                indexBitmaskSummary = if (stages.isEmpty()) "Not indexed yet" else stages.joinToString(" • "),
                tags = tags,
                faceCount = faces.size
            )
        }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        }
    }
}
