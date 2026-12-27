package com.smartgallery.ui.viewer

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.util.Locale

internal data class VideoPlaybackUiState(
    val isPlaying: Boolean = true,
    val isMuted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val seekTo: (Long) -> Unit = {},
    val togglePlayPause: () -> Unit = {},
    val toggleMute: () -> Unit = {}
)

private const val SEEK_STEP_MS = 10_000L

@Composable
internal fun VideoControlBar(videoState: VideoPlaybackUiState) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val duration = videoState.durationMs.coerceAtLeast(1L)
    val liveFraction = (videoState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val sliderValue = if (isScrubbing) scrubFraction else liveFraction
    val displayPosMs = if (isScrubbing) (scrubFraction * duration).toLong() else videoState.positionMs

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = videoState.togglePlayPause, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (videoState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (videoState.isPlaying) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = formatDuration(displayPosMs),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
        Slider(
            value = sliderValue,
            onValueChange = { frac ->
                isScrubbing = true
                scrubFraction = frac
            },
            onValueChangeFinished = {
                videoState.seekTo((scrubFraction * duration).toLong())
                isScrubbing = false
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = formatDuration(videoState.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f)
        )
        IconButton(onClick = videoState.toggleMute, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (videoState.isMuted) Icons.AutoMirrored.Filled.VolumeOff
                else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (videoState.isMuted) "Unmute" else "Mute",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

@Composable
internal fun ExoPlayerSurface(
    uri: Uri,
    isActive: Boolean,
    onTapToggleChrome: () -> Unit,
    onVideoStateChanged: (VideoPlaybackUiState?) -> Unit
) {
    val context = LocalContext.current
    var seekBadgeDirection by remember { mutableIntStateOf(0) } // -1 = rewind, +1 = forward
    var seekBadgeSeq by remember { mutableIntStateOf(0) }

    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = isActive
        }
    }

    LaunchedEffect(isActive, exoPlayer) {
        exoPlayer.playWhenReady = isActive
        if (!isActive) exoPlayer.pause()
    }

    var isPlaying by remember(exoPlayer) { mutableStateOf(exoPlayer.isPlaying) }
    var isMuted by remember(exoPlayer) { mutableStateOf(exoPlayer.volume == 0f) }
    var positionMs by remember(exoPlayer) { mutableLongStateOf(0L) }
    var durationMs by remember(exoPlayer) { mutableLongStateOf(0L) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Poll playback position smoothly while visible and active
    LaunchedEffect(exoPlayer, isActive) {
        while (isActive) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            delay(250L)
        }
    }

    // Auto-hide double-tap seek indicator after 700ms
    LaunchedEffect(seekBadgeSeq) {
        if (seekBadgeDirection != 0) {
            delay(700L)
            seekBadgeDirection = 0
        }
    }

    LaunchedEffect(isActive, isPlaying, isMuted, positionMs, durationMs) {
        if (isActive) {
            onVideoStateChanged(
                VideoPlaybackUiState(
                    isPlaying = isPlaying,
                    isMuted = isMuted,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    seekTo = { target ->
                        val clamped = target.coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                        exoPlayer.seekTo(clamped)
                        positionMs = clamped
                    },
                    togglePlayPause = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        isPlaying = exoPlayer.isPlaying
                    },
                    toggleMute = {
                        val nextMuted = !isMuted
                        exoPlayer.volume = if (nextMuted) 0f else 1f
                        isMuted = nextMuted
                    }
                )
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture layer: single tap toggles chrome, double-tap left/right seeks ±10s, horizontal drag passes to pager
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(exoPlayer) {
                    detectTapGestures(
                        onTap = { onTapToggleChrome() },
                        onDoubleTap = { offset ->
                            val dur = exoPlayer.duration.coerceAtLeast(0L)
                            when {
                                offset.x < size.width * 0.35f -> {
                                    val target = (exoPlayer.currentPosition - SEEK_STEP_MS).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    positionMs = target
                                    seekBadgeDirection = -1
                                    seekBadgeSeq++
                                }
                                offset.x > size.width * 0.65f -> {
                                    val target = (exoPlayer.currentPosition + SEEK_STEP_MS).coerceAtMost(dur)
                                    exoPlayer.seekTo(target)
                                    positionMs = target
                                    seekBadgeDirection = 1
                                    seekBadgeSeq++
                                }
                                else -> {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    isPlaying = exoPlayer.isPlaying
                                }
                            }
                        }
                    )
                }
        )

        // Double-tap seek feedback pills
        AnimatedVisibility(
            visible = seekBadgeDirection == -1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 36.dp)
        ) {
            SeekFeedbackPill(icon = Icons.Default.FastRewind, label = "10s")
        }

        AnimatedVisibility(
            visible = seekBadgeDirection == 1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 36.dp)
        ) {
            SeekFeedbackPill(icon = Icons.Default.FastForward, label = "10s")
        }
    }
}

@Composable
private fun SeekFeedbackPill(
    icon: ImageVector,
    label: String
) {
    Column(
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.58f), CircleShape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
    }
}
