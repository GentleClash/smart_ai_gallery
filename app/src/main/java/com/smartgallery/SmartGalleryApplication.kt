package com.smartgallery

import android.app.Application
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import com.smartgallery.core.storage.TrashPurgeWorker

/**
 * Application entry point configuring Coil 3 (GIF/WebP/AVIF + Video frame decoders),
 * a memory-reclamation hook for AI indexing, and periodic 30-day Trash auto-purge.
 */
class SmartGalleryApplication : Application(), SingletonImageLoader.Factory {

    @Volatile
    private var imageLoaderRef: ImageLoader? = null

    @Volatile
    private var thumbnailsPaused: Boolean = false

    override fun onCreate() {
        super.onCreate()
        TrashPurgeWorker.schedulePeriodicPurge(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .build()
            .also { imageLoaderRef = it }
    }

    /**
     * Reclaims thumbnail memory before loading on-device ML models (FR-1.1 / Module 2).
     */
    fun pauseThumbnailsAndClearCache() {
        thumbnailsPaused = true
        imageLoaderRef?.memoryCache?.clear()
    }

    fun clearImageCaches() {
        imageLoaderRef?.memoryCache?.clear()
        runCatching { imageLoaderRef?.diskCache?.clear() }
    }

    fun resumeThumbnails() {
        thumbnailsPaused = false
    }

    fun areThumbnailsPaused(): Boolean = thumbnailsPaused
}
