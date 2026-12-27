package com.smartgallery.ui.viewer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage

@Composable
fun ExternalMediaViewerScreen(
    uri: Uri,
    mimeType: String?,
    onBack: () -> Unit,
    onOpenGallery: () -> Unit
) {
    BackHandler(onBack = onBack)
    val isVideo = mimeType?.startsWith("video/", ignoreCase = true) == true
    val isAnimated = mimeType?.contains("gif", ignoreCase = true) == true ||
        mimeType?.contains("webp", ignoreCase = true) == true ||
        mimeType?.contains("avif", ignoreCase = true) == true

    var chromeVisible by remember { mutableStateOf(true) }
    var videoState by remember { mutableStateOf<VideoPlaybackUiState?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("external_media_viewer")
    ) {
        when {
            isVideo -> ExoPlayerSurface(
                uri = uri,
                isActive = true,
                onTapToggleChrome = { chromeVisible = !chromeVisible },
                onVideoStateChanged = { videoState = it }
            )
            isAnimated -> AsyncImage(
                model = uri,
                contentDescription = uri.lastPathSegment,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { chromeVisible = !chromeVisible })
                    }
            )
            else -> AndroidView(
                factory = { ctx ->
                    createPagerImageContainer(ctx, uri, uri.toString()) {
                        chromeVisible = !chromeVisible
                    }
                },
                update = { container ->
                    updatePagerImageContainer(container, uri, uri.toString()) {
                        chromeVisible = !chromeVisible
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close",
                        tint = Color.White
                    )
                }
                Text(
                    text = uri.lastPathSegment ?: "Media",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenGallery) {
                    Text("Gallery", color = Color.White)
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible && isVideo && videoState != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            videoState?.let { state ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(vertical = 8.dp)
                ) {
                    VideoControlBar(videoState = state)
                }
            }
        }
    }
}
