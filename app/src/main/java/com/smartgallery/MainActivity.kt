package com.smartgallery

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.repository.GalleryRepository
import com.smartgallery.ui.GalleryViewModel
import com.smartgallery.ui.SmartGalleryApp
import com.smartgallery.ui.theme.SmartAIGalleryTheme

/**
 * Thin Android entry point that wires dependencies and mounts [SmartGalleryApp].
 */
class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val database = SmartGalleryDatabase.getInstance(applicationContext)
        val trashManager = TrashManager(applicationContext, database.galleryDao())
        val appPreferences = AppPreferences(applicationContext)
        val repository = GalleryRepository(applicationContext, database, database.galleryDao(), trashManager, appPreferences)
        val vaultAuthManager = VaultAuthManager(applicationContext)
        val app = application as? SmartGalleryApplication
        val storageProfiler = StorageProfiler(
            context = applicationContext,
            trashManager = trashManager,
            clearImageCachesCallback = { app?.clearImageCaches() }
        )
        val launchMode = SystemIntentHandler.parseInboundIntent(intent)

        setContent {
            val galleryViewModel: GalleryViewModel = viewModel(
                factory = GalleryViewModel.Factory(
                    repository = repository,
                    vaultAuthManager = vaultAuthManager,
                    appPreferences = appPreferences,
                    storageProfiler = storageProfiler
                )
            )
            val rootUiState by galleryViewModel.uiState.collectAsStateWithLifecycle()

            SmartAIGalleryTheme(
                themeMode = rootUiState.themeMode,
                trueDarkAmoled = rootUiState.trueDarkAmoled
            ) {
                SmartGalleryApp(
                    activity = this,
                    viewModel = galleryViewModel,
                    vaultAuthManager = vaultAuthManager,
                    launchMode = launchMode
                )
            }
        }
    }
}
