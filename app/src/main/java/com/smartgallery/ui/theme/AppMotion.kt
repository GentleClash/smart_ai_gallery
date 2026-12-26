package com.smartgallery.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin

/**
 * Single source of truth for screen, overlay, bar, and viewer transitions.
 *
 * Uses short GPU-only transform/alpha animations (~160–220 ms) that consume zero CPU/GPU
 * when idle and dispose outgoing screens immediately once complete.
 */
object AppMotion {
    private const val SCREEN_ENTER_MS = 210
    private const val SCREEN_EXIT_MS = 170
    private const val BAR_MS = 190
    private const val OVERLAY_ENTER_MS = 200
    private const val OVERLAY_EXIT_MS = 160

    private val easing = FastOutSlowInEasing

    fun drillDownTransition(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return (fadeIn(tween(SCREEN_ENTER_MS, easing = easing)) +
            slideInHorizontally(tween(SCREEN_ENTER_MS, easing = easing)) { fullWidth ->
                dir * (fullWidth / 8)
            }) togetherWith (fadeOut(tween(SCREEN_EXIT_MS, easing = easing)) +
            slideOutHorizontally(tween(SCREEN_EXIT_MS, easing = easing)) { fullWidth ->
                -dir * (fullWidth / 10)
            })
    }

    val searchOverlayEnter: EnterTransition =
        fadeIn(tween(OVERLAY_ENTER_MS, easing = easing)) +
            slideInVertically(tween(OVERLAY_ENTER_MS, easing = easing)) { fullHeight ->
                fullHeight / 16
            }

    val searchOverlayExit: ExitTransition =
        fadeOut(tween(OVERLAY_EXIT_MS, easing = easing)) +
            slideOutVertically(tween(OVERLAY_EXIT_MS, easing = easing)) { fullHeight ->
                fullHeight / 18
            }

    val viewerEnter: EnterTransition =
        fadeIn(tween(OVERLAY_ENTER_MS, easing = easing)) +
            scaleIn(
                initialScale = 0.88f,
                animationSpec = tween(220, easing = easing),
                transformOrigin = TransformOrigin.Center
            )

    val viewerExit: ExitTransition =
        fadeOut(tween(OVERLAY_EXIT_MS, easing = easing)) +
            scaleOut(
                targetScale = 0.90f,
                animationSpec = tween(170, easing = easing),
                transformOrigin = TransformOrigin.Center
            )

    val barEnterTop: EnterTransition =
        slideInVertically(tween(BAR_MS, easing = easing)) { -it } + fadeIn(tween(BAR_MS))

    val barExitTop: ExitTransition =
        slideOutVertically(tween(BAR_MS, easing = easing)) { -it } + fadeOut(tween(150))

    val barEnterBottom: EnterTransition =
        slideInVertically(tween(BAR_MS, easing = easing)) { it } + fadeIn(tween(BAR_MS))

    val barExitBottom: ExitTransition =
        slideOutVertically(tween(BAR_MS, easing = easing)) { it } + fadeOut(tween(150))

    val toastEnter: EnterTransition =
        fadeIn(tween(180, easing = easing)) +
            slideInVertically(tween(220, easing = easing)) { it / 2 }

    val toastExit: ExitTransition =
        fadeOut(tween(200, easing = easing)) +
            slideOutVertically(tween(200, easing = easing)) { it / 2 }
}
