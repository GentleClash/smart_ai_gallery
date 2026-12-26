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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.LiquidGlassQuality

/**
 * Resolves the active optical rendering tier for Liquid Glass using `io.github.kyant0:backdrop`:
 * - Returns `null` when disabled or explicitly paused (e.g., during future heavy AI inference).
 * - Automatically steps down to [LiquidGlassQuality.REDUCED] on Android 12 (API 31–32, no AGSL
 *   RuntimeShader) or while system Power Saver is enabled (unless previewing inside Settings).
 * - On Android 13+ (API 33+):
 *   - [LiquidGlassQuality.REDUCED]: frosted blur + optional plain rim (no refraction shader).
 *   - [LiquidGlassQuality.BALANCED]: vivid crisp lens refraction + depth curve + specular rim.
 *   - [LiquidGlassQuality.HIGH]: stronger curved lens + 7-tap spectral chromatic dispersion.
 */
fun resolveEffectiveGlassQuality(
    context: Context,
    enabled: Boolean,
    requested: LiquidGlassQuality,
    isPaused: Boolean = false,
    ignorePowerSave: Boolean = false
): LiquidGlassQuality? {
    if (!enabled || isPaused) return null
    val hasRuntimeShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    if (!hasRuntimeShader) return LiquidGlassQuality.REDUCED

    if (!ignorePowerSave) {
        val powerManager = context.getSystemService(PowerManager::class.java)
        if (powerManager?.isPowerSaveMode == true) return LiquidGlassQuality.REDUCED
    }

    return requested
}

fun resolveGlassTint(config: LiquidGlassConfig, extraOpacity: Float = 0f): Color {
    val alpha = (config.tintOpacity + extraOpacity).coerceIn(0f, 0.78f)
    return Color(config.tintColorHex).copy(alpha = alpha)
}

fun isLightGlassSurface(config: LiquidGlassConfig, extraOpacity: Float = 0f, isLightBackdrop: Boolean = false): Boolean {
    val tintLum = Color(config.tintColorHex).luminance()
    val alpha = (config.tintOpacity + extraOpacity).coerceIn(0f, 0.78f)
    val baseLum = if (isLightBackdrop) 0.90f else 0.08f
    return (tintLum * alpha + baseLum * (1f - alpha)) > 0.52f
}

/**
 * Reusable floating Liquid Glass chrome modifier built directly on `Kyant0/AndroidLiquidGlass`
 * (`io.github.kyant0:backdrop:1.0.0`).
 *
 * Defaults keep blur low (0.5 dp) and tint subtle (14%) so the AGSL curved-lens refraction and
 * chromatic dispersion are unmistakably visible instead of appearing as flat blurred glass.
 *
 * Strictly reserved for floating chrome: bottom nav bar, floating top toolbar/search bar,
 * contextual menus, dialogs/bottom sheets, floating selection/filter controls, toast pills,
 * and the synthetic Settings preview.
 * NEVER apply this to gallery thumbnails, image grids, album covers, or the full-screen viewer.
 */
@Composable
fun Modifier.liquidGlassChrome(
    backdrop: Backdrop,
    shape: Shape,
    quality: LiquidGlassQuality,
    tintColor: Color,
    blurDp: Float = 0.5f,
    lightEdgeEnabled: Boolean = true,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 26.dp,
    shadowRadius: Dp = 16.dp
): Modifier {
    val shapeProvider = remember(shape) { { shape } }
    val clampedBlurDp = blurDp.coerceIn(0f, 12f)

    val effectsBlock: BackdropEffectScope.() -> Unit = remember(
        quality,
        clampedBlurDp,
        refractionHeight,
        refractionAmount
    ) {
        {
            when (quality) {
                LiquidGlassQuality.REDUCED -> {
                    val effectiveBlur = clampedBlurDp.coerceIn(2f, 10f)
                    colorControls(brightness = 0f, contrast = 1.02f, saturation = 1.15f)
                    blur(effectiveBlur.dp.toPx())
                }
                LiquidGlassQuality.BALANCED -> {
                    colorControls(brightness = 0.01f, contrast = 1.05f, saturation = 1.32f)
                    if (clampedBlurDp > 0.05f) {
                        blur(clampedBlurDp.dp.toPx())
                    }
                    lens(
                        refractionHeight = refractionHeight.toPx(),
                        refractionAmount = refractionAmount.toPx(),
                        depthEffect = true,
                        chromaticAberration = false
                    )
                }
                LiquidGlassQuality.HIGH -> {
                    colorControls(brightness = 0.02f, contrast = 1.07f, saturation = 1.44f)
                    val crispBlur = clampedBlurDp * 0.7f
                    if (crispBlur > 0.05f) {
                        blur(crispBlur.dp.toPx())
                    }
                    lens(
                        refractionHeight = (refractionHeight * 1.18f).toPx(),
                        refractionAmount = (refractionAmount * 1.30f).toPx(),
                        depthEffect = true,
                        chromaticAberration = true
                    )
                }
            }
        }
    }

    val highlightProvider: () -> Highlight? = remember(quality, lightEdgeEnabled) {
        if (!lightEdgeEnabled) {
            { null }
        } else {
            when (quality) {
                LiquidGlassQuality.REDUCED -> {
                    {
                        Highlight(
                            width = 0.75.dp,
                            blurRadius = 0.dp,
                            alpha = 0.48f,
                            style = HighlightStyle.Plain
                        )
                    }
                }
                LiquidGlassQuality.BALANCED -> {
                    {
                        Highlight(
                            width = 0.9.dp,
                            blurRadius = 0.45.dp,
                            alpha = 0.85f,
                            style = HighlightStyle.Default(
                                intensity = 0.72f,
                                angle = 45f,
                                falloff = 1.0f
                            )
                        )
                    }
                }
                LiquidGlassQuality.HIGH -> {
                    {
                        Highlight(
                            width = 1.05.dp,
                            blurRadius = 0.55.dp,
                            alpha = 0.95f,
                            style = HighlightStyle.Default(
                                intensity = 0.88f,
                                angle = 45f,
                                falloff = 0.92f
                            )
                        )
                    }
                }
            }
        }
    }

    val shadowProvider = remember(shadowRadius) {
        {
            Shadow(
                radius = shadowRadius,
                offset = DpOffset(0.dp, 5.dp),
                color = Color.Black.copy(alpha = 0.30f)
            )
        }
    }

    val surfaceBlock: DrawScope.() -> Unit = remember(tintColor) {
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
 * or falls back cleanly to a plain clipped container when disabled.
 */
@Composable
fun LiquidGlassContainer(
    shape: Shape,
    backdrop: Backdrop?,
    quality: LiquidGlassQuality?,
    config: LiquidGlassConfig = LiquidGlassConfig(),
    modifier: Modifier = Modifier,
    extraTintOpacity: Float = 0f,
    refractionHeight: Dp = 16.dp,
    refractionAmount: Dp = 26.dp,
    shadowRadius: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val tintColor = resolveGlassTint(config, extraOpacity = extraTintOpacity)
    val surfaceModifier = if (backdrop != null && quality != null) {
        modifier.liquidGlassChrome(
            backdrop = backdrop,
            shape = shape,
            quality = quality,
            tintColor = tintColor,
            blurDp = config.blurDp,
            lightEdgeEnabled = config.lightEdgeEnabled,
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
