package com.smartgallery.ui.components

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import com.smartgallery.core.settings.LiquidGlassQuality

/**
 * Resolves the active optical rendering tier for Liquid Glass using `io.github.kyant0:backdrop`:
 * - Returns `null` when disabled or explicitly paused (e.g., during future heavy AI inference).
 * - Automatically steps down to [LiquidGlassQuality.REDUCED] (frosted RenderEffect + plain rim)
 *   on Android 12 (API 31–32, no AGSL RuntimeShader) or while system Power Saver is enabled.
 * - Uses genuine AGSL lens refraction + specular rim on Android 13+ (API 33+):
 *   - [LiquidGlassQuality.BALANCED]: single-tap curved lens refraction (optimal 90/120 Hz default).
 *   - [LiquidGlassQuality.HIGH]: full 7-tap spectral chromatic dispersion + depth lens effect.
 */
fun resolveEffectiveGlassQuality(
    context: Context,
    enabled: Boolean,
    requested: LiquidGlassQuality,
    isPaused: Boolean = false
): LiquidGlassQuality? {
    if (!enabled || isPaused) return null
    val hasRuntimeShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    if (!hasRuntimeShader) return LiquidGlassQuality.REDUCED

    val powerManager = context.getSystemService(PowerManager::class.java)
    if (powerManager?.isPowerSaveMode == true) return LiquidGlassQuality.REDUCED

    return requested
}

/**
 * Reusable floating Liquid Glass chrome modifier built directly on `Kyant0/AndroidLiquidGlass`
 * (`io.github.kyant0:backdrop:1.0.0`).
 *
 * Strictly reserved for floating chrome: bottom nav bar, floating top toolbar/search bar,
 * contextual menus, dialogs/bottom sheets, floating selection/filter controls, and toast pills.
 * NEVER apply this to thumbnails, grids, album covers, image cards, or the full-screen viewer.
 */
@Composable
fun Modifier.liquidGlassChrome(
    backdrop: Backdrop,
    shape: Shape,
    quality: LiquidGlassQuality,
    tintColor: Color = Color(0xFF141418).copy(alpha = 0.56f),
    blurRadius: Dp = 12.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 20.dp,
    shadowRadius: Dp = 16.dp
): Modifier {
    val shapeProvider = remember(shape) { { shape } }
    val effectsBlock: BackdropEffectScope.() -> Unit = remember(
        quality,
        blurRadius,
        refractionHeight,
        refractionAmount
    ) {
        {
            when (quality) {
                LiquidGlassQuality.REDUCED -> {
                    blur(blurRadius.coerceAtMost(10.dp).toPx())
                }
                LiquidGlassQuality.BALANCED -> {
                    vibrancy()
                    blur(blurRadius.toPx())
                    lens(
                        refractionHeight = refractionHeight.toPx(),
                        refractionAmount = refractionAmount.toPx(),
                        depthEffect = false,
                        chromaticAberration = false
                    )
                }
                LiquidGlassQuality.HIGH -> {
                    vibrancy()
                    blur(blurRadius.toPx())
                    lens(
                        refractionHeight = refractionHeight.toPx(),
                        refractionAmount = (refractionAmount * 1.15f).toPx(),
                        depthEffect = true,
                        chromaticAberration = true
                    )
                }
            }
        }
    }

    val highlightProvider = remember(quality) {
        when (quality) {
            LiquidGlassQuality.REDUCED -> {
                { Highlight(width = 0.6.dp, blurRadius = 0.dp, alpha = 0.5f, style = HighlightStyle.Plain) }
            }
            LiquidGlassQuality.BALANCED -> {
                {
                    Highlight(
                        width = 0.65.dp,
                        blurRadius = 0.45.dp,
                        alpha = 0.68f,
                        style = HighlightStyle.Default(intensity = 0.46f, angle = 45f, falloff = 1.1f)
                    )
                }
            }
            LiquidGlassQuality.HIGH -> {
                {
                    Highlight(
                        width = 0.75.dp,
                        blurRadius = 0.55.dp,
                        alpha = 0.85f,
                        style = HighlightStyle.Default(intensity = 0.62f, angle = 45f, falloff = 1.0f)
                    )
                }
            }
        }
    }

    val shadowProvider = remember(shadowRadius) {
        {
            Shadow(
                radius = shadowRadius,
                offset = DpOffset(0.dp, 4.dp),
                color = Color.Black.copy(alpha = 0.28f)
            )
        }
    }

    val surfaceBlock: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = remember(tintColor) {
        { drawRect(tintColor) }
    }

    return this.drawBackdrop(
        backdrop = backdrop,
        shape = shapeProvider,
        effects = effectsBlock,
        highlight = highlightProvider,
        shadow = shadowProvider,
        onDrawSurface = surfaceBlock
    )
}

/**
 * Convenience container that renders genuine Liquid Glass chrome when active,
 * or falls back cleanly to a plain clipped translucent/opaque container when disabled.
 */
@Composable
fun LiquidGlassContainer(
    shape: Shape,
    backdrop: Backdrop?,
    quality: LiquidGlassQuality?,
    modifier: Modifier = Modifier,
    tintColor: Color = Color(0xFF141418).copy(alpha = 0.56f),
    blurRadius: Dp = 12.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 20.dp,
    shadowRadius: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val surfaceModifier = if (backdrop != null && quality != null) {
        modifier.liquidGlassChrome(
            backdrop = backdrop,
            shape = shape,
            quality = quality,
            tintColor = tintColor,
            blurRadius = blurRadius,
            refractionHeight = refractionHeight,
            refractionAmount = refractionAmount,
            shadowRadius = shadowRadius
        )
    } else {
        modifier
            .shadow(shadowRadius / 2, shape)
            .clip(shape)
    }
    Box(modifier = surfaceModifier, content = content)
}
