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

    val modelPluginManager: com.smartgallery.core.ai.ModelPluginManager by lazy {
        com.smartgallery.core.ai.ModelPluginManager(this)
    }

    val mobileClipRuntime: com.smartgallery.core.ai.MobileClipRuntime by lazy {
        com.smartgallery.core.ai.MobileClipRuntime(modelPluginManager)
    }

    val inferenceCrashGuard: com.smartgallery.core.ai.InferenceCrashGuard by lazy {
        com.smartgallery.core.ai.InferenceCrashGuard(this)
    }

    val semanticSearchEngine: com.smartgallery.core.ai.SemanticSearchEngine by lazy {
        com.smartgallery.core.ai.SemanticSearchEngine(
            runtime = mobileClipRuntime,
            dao = com.smartgallery.data.local.SmartGalleryDatabase.getInstance(this).galleryDao()
        )
    }

    val unifiedSearchCoordinator: com.smartgallery.core.ai.UnifiedSearchCoordinator by lazy {
        com.smartgallery.core.ai.UnifiedSearchCoordinator(
            dao = com.smartgallery.data.local.SmartGalleryDatabase.getInstance(this).galleryDao(),
            semanticSearchEngine = semanticSearchEngine,
            pluginManager = modelPluginManager
        )
    }

    override fun onCreate() {
        super.onCreate()
        TrashPurgeWorker.schedulePeriodicPurge(this)
        // Startup cleanup happens automatically in ModelPluginManager init if accessed
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        ) {
            mobileClipRuntime.unloadTextSession()
        }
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
}
