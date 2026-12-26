package com.smartgallery.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.LiquidGlassQuality
import com.smartgallery.ui.GalleryTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private data class GlassNavTabSpec(
    val tab: GalleryTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val GLASS_NAV_TABS = listOf(
    GlassNavTabSpec(GalleryTab.TIMELINE, "Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary, "nav_tab_timeline"),
    GlassNavTabSpec(GalleryTab.FOLDERS, "Albums", Icons.Filled.Folder, Icons.Outlined.Folder, "nav_tab_folders"),
    GlassNavTabSpec(GalleryTab.FAVORITES, "Favorites", Icons.Filled.Favorite, Icons.Outlined.FavoriteBorder, "nav_tab_favorites"),
    GlassNavTabSpec(GalleryTab.LIBRARY, "Library", Icons.Outlined.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_tab_library")
)

/**
 * Spring-damped drag physics adapted from Kyant0/AndroidLiquidGlass (Apache-2.0)
 * for smooth sliding & lifted droplet navigation indicator transitions.
 */
private class DampedTabIndicatorAnimation(
    private val scope: CoroutineScope,
    initialIndex: Float,
    private val maxIndex: Float
) {
    private val valueSpec = spring<Float>(dampingRatio = 0.88f, stiffness = 900f, visibilityThreshold = 0.001f)
    private val velocitySpec = spring<Float>(dampingRatio = 0.55f, stiffness = 320f, visibilityThreshold = 0.05f)
    private val pressSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 900f, visibilityThreshold = 0.001f)
    private val scaleXSpec = spring<Float>(dampingRatio = 0.62f, stiffness = 280f, visibilityThreshold = 0.001f)
    private val scaleYSpec = spring<Float>(dampingRatio = 0.72f, stiffness = 280f, visibilityThreshold = 0.001f)

    private val valueAnim = Animatable(initialIndex, 0.001f)
    private val velocityAnim = Animatable(0f, 0.05f)
    private val pressAnim = Animatable(0f, 0.001f)
    private val scaleXAnim = Animatable(1f, 0.001f)
    private val scaleYAnim = Animatable(1f, 0.001f)
    private val mutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnim.value
    val targetValue: Float get() = valueAnim.targetValue
    val pressProgress: Float get() = pressAnim.value
    val scaleX: Float get() = scaleXAnim.value
    val scaleY: Float get() = scaleYAnim.value
    val velocity: Float get() = velocityAnim.value

    fun lift(pressedScale: Float = 1.24f) {
        velocityTracker.resetTracking()
        scope.launch {
            launch { pressAnim.animateTo(1f, pressSpec) }
            launch { scaleXAnim.animateTo(pressedScale, scaleXSpec) }
            launch { scaleYAnim.animateTo(pressedScale, scaleYSpec) }
        }
    }

    fun settle() {
        scope.launch {
            if (abs(valueAnim.value - valueAnim.targetValue) > 0.02f) {
                val threshold = maxIndex.coerceAtLeast(1f) * 0.025f
                snapshotFlow { valueAnim.value }
                    .filter { abs(it - valueAnim.targetValue) < threshold }
                    .first()
            }
            launch { pressAnim.animateTo(0f, pressSpec) }
            launch { scaleXAnim.animateTo(1f, scaleXSpec) }
            launch { scaleYAnim.animateTo(1f, scaleYSpec) }
            launch { velocityAnim.animateTo(0f, velocitySpec) }
        }
    }

    fun dragTo(target: Float, timeMs: Long) {
        val clamped = target.coerceIn(0f, maxIndex)
        velocityTracker.addPosition(timeMs, Offset(clamped, 0f))
        val vx = velocityTracker.calculateVelocity().x / maxIndex.coerceAtLeast(1f)
        scope.launch {
            launch { valueAnim.animateTo(clamped, valueSpec) }
            launch { velocityAnim.animateTo(vx.coerceIn(-4f, 4f), velocitySpec) }
        }
    }

    fun animateToTab(index: Int, withBriefLift: Boolean = true) {
        val clamped = index.toFloat().coerceIn(0f, maxIndex)
        scope.launch {
            mutex.mutate {
                if (withBriefLift) {
                    launch { pressAnim.animateTo(0.75f, pressSpec) }
                    launch { scaleXAnim.animateTo(1.10f, scaleXSpec) }
                    launch { scaleYAnim.animateTo(1.06f, scaleYSpec) }
                }
                valueAnim.animateTo(clamped, valueSpec)
                launch { pressAnim.animateTo(0f, pressSpec) }
                launch { scaleXAnim.animateTo(1f, scaleXSpec) }
                launch { scaleYAnim.animateTo(1f, scaleYSpec) }
                launch { velocityAnim.animateTo(0f, velocitySpec) }
            }
        }
    }
}

private class RadialTouchGlow(private val scope: CoroutineScope) {
    private val progressAnim = Animatable(0f, 0.001f)
    private val posAnim = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private val shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        RuntimeShader(
            """
            uniform float2 size;
            layout(color) uniform half4 color;
            uniform float radius;
            uniform float2 position;
            half4 main(float2 coord) {
                float dist = distance(coord, position);
                float intensity = smoothstep(radius, radius * 0.45, dist);
                return color * intensity;
            }
            """.trimIndent()
        )
    } else {
        null
    }

    fun showAt(pos: Offset) {
        scope.launch {
            launch { posAnim.snapTo(pos) }
            launch { progressAnim.animateTo(1f, spring(0.55f, 320f, 0.001f)) }
        }
    }

    fun moveTo(pos: Offset) {
        scope.launch { posAnim.snapTo(pos) }
    }

    fun hide() {
        scope.launch { progressAnim.animateTo(0f, spring(0.6f, 280f, 0.001f)) }
    }

    fun modifier(positionProvider: (Size, Offset) -> Offset): Modifier = Modifier.drawWithContent {
        val progress = progressAnim.value
        if (progress > 0f) {
            if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                drawRect(Color.White.copy(alpha = 0.06f * progress), blendMode = BlendMode.Plus)
                val p = positionProvider(size, posAnim.value)
                shader.setFloatUniform("size", size.width, size.height)
                shader.setColorUniform("color", android.graphics.Color.argb((0.18f * progress * 255).toInt().coerceIn(0, 255), 255, 255, 255))
                shader.setFloatUniform("radius", size.minDimension * 1.4f)
                shader.setFloatUniform("position", p.x.fastCoerceIn(0f, size.width), p.y.fastCoerceIn(0f, size.height))
                drawRect(ShaderBrush(shader), blendMode = BlendMode.Plus)
            } else {
                drawRect(Color.White.copy(alpha = 0.16f * progress), blendMode = BlendMode.Plus)
            }
        }
        drawContent()
    }
}

/**
 * Floating Liquid Glass bottom navigation bar with:
 * - User-adjustable height, width, bottom margin, button spacing, corner roundness, tint, opacity, blur & light edge.
 * - Smooth spring-damped sliding tab droplet (never snaps harshly!).
 * - Hold-and-drag lifted glass droplet lens (adapted from Kyant0/AndroidLiquidGlass, Apache-2.0)
 *   that genuinely magnifies, bends, and chromatically disperses the gallery & tab icons underneath.
 */
@Composable
fun LiquidGlassBottomNavPill(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    config: LiquidGlassConfig,
    activeTab: GalleryTab,
    onTabSelected: (GalleryTab) -> Unit,
    onTabReselected: (GalleryTab) -> Unit,
    modifier: Modifier = Modifier,
    applyNavigationBarsPadding: Boolean = true,
    isLightBackdrop: Boolean = MaterialTheme.colorScheme.background.luminance() > 0.5f
) {
    val tabs = GLASS_NAV_TABS
    val tabsCount = tabs.size
    val activeIndex = tabs.indexOfFirst { it.tab == activeTab }.coerceAtLeast(0)

    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()

    val currentActiveIndex by rememberUpdatedState(activeIndex)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val currentOnTabReselected by rememberUpdatedState(onTabReselected)
    val currentHoldDrag by rememberUpdatedState(config.holdDragTabs)

    val barShape = remember(config.navCornerRound) {
        RoundedCornerShape(percent = if (config.navCornerRound) 50 else 30)
    }
    val innerPadDp = 4.dp
    val barHeightDp = config.navHeightDp.dp
    val barSpacingDp = config.navButtonSpacingDp.dp
    val tintColor = resolveGlassTint(config)
    val useDarkForeground = isLightGlassSurface(config, isLightBackdrop = isLightBackdrop)
    val accentColor = if (useDarkForeground) Color(0xFF0A66D6) else MaterialTheme.colorScheme.primary
    val inactiveColor = if (useDarkForeground) Color(0xFF1F2937).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.78f)
    val activeTextColor = if (useDarkForeground) Color(0xFF0F172A) else Color.White

    // Crisp lens geometry scaled proportionally to the user's chosen bar height
    val barRefractionHeight = (config.navHeightDp * 0.28f).dp
    val barRefractionAmount = (config.navHeightDp * 0.44f).dp

    val tabsBackdrop = rememberLayerBackdrop()
    val combinedBackdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop)
    val indicatorAnim = remember(scope, tabsCount) {
        DampedTabIndicatorAnimation(scope, initialIndex = activeIndex.toFloat(), maxIndex = (tabsCount - 1).toFloat())
    }
    val panelOffsetAnim = remember { Animatable(0f) }
    val glow = remember(scope) { RadialTouchGlow(scope) }

    LaunchedEffect(activeIndex) {
        if (abs(indicatorAnim.targetValue - activeIndex.toFloat()) > 0.05f) {
            indicatorAnim.animateToTab(activeIndex, withBriefLift = true)
        }
    }

    val outerModifier = modifier
        .then(if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
        .padding(bottom = config.navBottomMarginDp.dp)
        .fillMaxWidth(config.navWidthPercent)
        .height(barHeightDp)

    BoxWithConstraints(
        modifier = outerModifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val barWidthPx = constraints.maxWidth.toFloat()
        val innerPadPx = with(density) { innerPadDp.toPx() }
        val spacingPx = with(density) { barSpacingDp.toPx() }
        val totalSpacingPx = spacingPx * (tabsCount - 1)
        val slotWidthPx = ((barWidthPx - innerPadPx * 2f - totalSpacingPx) / tabsCount).coerceAtLeast(1f)
        val slotStepPx = slotWidthPx + spacingPx
        val slotWidthDp = with(density) { slotWidthPx.toDp() }
        val dropletHeightDp = (barHeightDp - innerPadDp * 2f).coerceAtLeast(40.dp)

        val panelOffsetPx by remember(barWidthPx, density) {
            derivedStateOf {
                val frac = (panelOffsetAnim.value / barWidthPx.coerceAtLeast(1f)).fastCoerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * frac.sign * EaseOut.transform(abs(frac)) }
            }
        }

        val effectsBlock: com.kyant.backdrop.BackdropEffectScope.() -> Unit = remember(
            quality,
            config.blurDp,
            barRefractionHeight,
            barRefractionAmount
        ) {
            {
                when (quality) {
                    LiquidGlassQuality.REDUCED -> {
                        colorControls(brightness = 0f, contrast = 1.02f, saturation = 1.15f)
                        blur(config.blurDp.coerceIn(2f, 10f).dp.toPx())
                    }
                    LiquidGlassQuality.BALANCED -> {
                        colorControls(brightness = 0.01f, contrast = 1.05f, saturation = 1.32f)
                        if (config.blurDp > 0.05f) blur(config.blurDp.dp.toPx())
                        lens(
                            refractionHeight = barRefractionHeight.toPx(),
                            refractionAmount = barRefractionAmount.toPx(),
                            depthEffect = true,
                            chromaticAberration = false
                        )
                    }
                    LiquidGlassQuality.HIGH -> {
                        colorControls(brightness = 0.02f, contrast = 1.07f, saturation = 1.44f)
                        val crispBlur = config.blurDp * 0.7f
                        if (crispBlur > 0.05f) blur(crispBlur.dp.toPx())
                        lens(
                            refractionHeight = (barRefractionHeight * 1.18f).toPx(),
                            refractionAmount = (barRefractionAmount * 1.30f).toPx(),
                            depthEffect = true,
                            chromaticAberration = true
                        )
                    }
                }
            }
        }

        val barHighlight: () -> Highlight? = remember(quality, config.lightEdgeEnabled) {
            if (!config.lightEdgeEnabled) {
                { null }
            } else {
                when (quality) {
                    LiquidGlassQuality.REDUCED -> { { Highlight(0.75.dp, 0.dp, 0.48f, HighlightStyle.Plain) } }
                    LiquidGlassQuality.BALANCED -> { { Highlight(0.9.dp, 0.45.dp, 0.85f, HighlightStyle.Default(0.72f, 45f, 1.0f)) } }
                    LiquidGlassQuality.HIGH -> { { Highlight(1.05.dp, 0.55.dp, 0.95f, HighlightStyle.Default(0.88f, 45f, 0.92f)) } }
                }
            }
        }

        val barShadow = remember {
            { Shadow(radius = 20.dp, offset = DpOffset(0.dp, 6.dp), color = Color.Black.copy(alpha = 0.30f)) }
        }

        val barSurface: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = remember(tintColor) {
            { drawRect(tintColor) }
        }

        val gestureModifier = Modifier.pointerInput(tabsCount, slotStepPx, innerPadPx, isLtr) {
            val touchSlop = viewConfig.touchSlop
            fun indexAt(x: Float): Int {
                val relX = if (isLtr) x - innerPadPx else (size.width - x) - innerPadPx
                return (relX / slotStepPx).toInt().coerceIn(0, tabsCount - 1)
            }
            fun floatIndexAt(x: Float): Float {
                val relX = if (isLtr) x - innerPadPx - slotWidthPx * 0.5f else (size.width - x) - innerPadPx - slotWidthPx * 0.5f
                return (relX / slotStepPx).coerceIn(0f, (tabsCount - 1).toFloat())
            }

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                val tappedIdx = indexAt(down.position.x)
                var lifted = false
                var dragged = false
                var lastX = down.position.x
                var upPos = down.position

                if (currentHoldDrag) {
                    val quickUp = withTimeoutOrNull(130L) {
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull null
                            if (change.changedToUpIgnoreConsumed()) {
                                upPos = change.position
                                change.consume()
                                return@withTimeoutOrNull true
                            }
                            val dx = abs(change.position.x - down.position.x)
                            if (dx > touchSlop) {
                                dragged = true
                                lastX = change.position.x
                                change.consume()
                                return@withTimeoutOrNull false
                            }
                        }
                    }

                    if (quickUp == true) {
                        // Crisp tap: smoothly glide capsule (never snap!)
                        if (tappedIdx == currentActiveIndex) {
                            indicatorAnim.animateToTab(tappedIdx, withBriefLift = true)
                            currentOnTabReselected(tabs[tappedIdx].tab)
                        } else {
                            indicatorAnim.animateToTab(tappedIdx, withBriefLift = true)
                            currentOnTabSelected(tabs[tappedIdx].tab)
                        }
                        return@awaitEachGesture
                    }

                    // Hold (>=130ms) or horizontal drag: lift glass droplet & track finger!
                    lifted = true
                    indicatorAnim.lift(pressedScale = (config.navHeightDp / (config.navHeightDp - 14f)).coerceIn(1.18f, 1.38f))
                    glow.showAt(down.position)
                    if (dragged) {
                        indicatorAnim.dragTo(floatIndexAt(lastX), System.currentTimeMillis())
                    } else {
                        indicatorAnim.dragTo(tappedIdx.toFloat(), System.currentTimeMillis())
                    }
                }

                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.changedToUpIgnoreConsumed()) {
                        upPos = change.position
                        change.consume()
                        break
                    }
                    val dx = change.position.x - lastX
                    lastX = change.position.x
                    if (abs(change.position.x - down.position.x) > touchSlop) dragged = true

                    if (lifted && currentHoldDrag) {
                        change.consume()
                        indicatorAnim.dragTo(floatIndexAt(change.position.x), change.uptimeMillis)
                        glow.moveTo(change.position)
                        scope.launch { panelOffsetAnim.snapTo(panelOffsetAnim.value + dx) }
                    }
                }

                if (lifted) {
                    val targetIdx = if (dragged) {
                        indicatorAnim.targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    } else {
                        indexAt(upPos.x)
                    }
                    indicatorAnim.dragTo(targetIdx.toFloat(), System.currentTimeMillis())
                    indicatorAnim.settle()
                    glow.hide()
                    scope.launch { panelOffsetAnim.animateTo(0f, spring(0.85f, 320f, 0.5f)) }

                    if (targetIdx == currentActiveIndex && !dragged) {
                        currentOnTabReselected(tabs[targetIdx].tab)
                    } else if (targetIdx != currentActiveIndex) {
                        currentOnTabSelected(tabs[targetIdx].tab)
                    }
                } else {
                    val targetIdx = indexAt(upPos.x)
                    indicatorAnim.animateToTab(targetIdx, withBriefLift = true)
                    if (targetIdx == currentActiveIndex) {
                        currentOnTabReselected(tabs[targetIdx].tab)
                    } else {
                        currentOnTabSelected(tabs[targetIdx].tab)
                    }
                }
            }
        }

        // Layer 1: Base floating Liquid Glass capsule + visible tab icons/labels
        Row(
            modifier = Modifier
                .graphicsLayer { translationX = panelOffsetPx }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { barShape },
                    effects = effectsBlock,
                    highlight = barHighlight,
                    shadow = barShadow,
                    layerBlock = {
                        val p = indicatorAnim.pressProgress
                        val s = lerp(1f, 1f + 12.dp.toPx() / size.width.coerceAtLeast(1f), p)
                        scaleX = s
                        scaleY = s
                    },
                    onDrawSurface = barSurface
                )
                .then(
                    glow.modifier { size, _ ->
                        Offset(
                            x = if (isLtr) innerPadPx + (indicatorAnim.value + 0.5f) * slotStepPx + panelOffsetPx
                            else size.width - innerPadPx - (indicatorAnim.value + 0.5f) * slotStepPx + panelOffsetPx,
                            y = size.height * 0.5f
                        )
                    }
                )
                .fillMaxSize()
                .then(gestureModifier)
                .padding(innerPadDp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(barSpacingDp)
        ) {
            tabs.forEachIndexed { idx, spec ->
                val selected = idx == activeIndex
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag(spec.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) spec.selectedIcon else spec.unselectedIcon,
                        contentDescription = spec.label,
                        tint = if (selected) accentColor else inactiveColor,
                        modifier = Modifier.size(if (config.navHeightDp < 58f) 19.dp else 21.dp)
                    )
                    Spacer(modifier = Modifier.height(if (config.navHeightDp < 58f) 1.dp else 2.dp))
                    Text(
                        text = spec.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) activeTextColor else inactiveColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Layer 2: Invisible accent-tinted tab layer captured into tabsBackdrop so the lifted droplet
        // genuinely magnifies & bends the tab icons inside the sliding lens (zero extra base blur pass!).
        Row(
            modifier = Modifier
                .clearAndSetSemantics {}
                .alpha(0f)
                .layerBackdrop(tabsBackdrop)
                .graphicsLayer { translationX = panelOffsetPx }
                .fillMaxSize()
                .padding(innerPadDp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(barSpacingDp)
        ) {
            tabs.forEach { spec ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val liftScale = lerp(1f, 1.18f, indicatorAnim.pressProgress)
                            scaleX = liftScale
                            scaleY = liftScale
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = spec.selectedIcon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(if (config.navHeightDp < 58f) 19.dp else 21.dp)
                    )
                    Spacer(modifier = Modifier.height(if (config.navHeightDp < 58f) 1.dp else 2.dp))
                    Text(
                        text = spec.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Layer 3: Sliding / lifted liquid glass droplet pill
        val dropletShape = remember(config.navCornerRound) {
            RoundedCornerShape(percent = if (config.navCornerRound) 50 else 30)
        }
        Box(
            modifier = Modifier
                .padding(horizontal = innerPadDp)
                .graphicsLayer {
                    translationX = if (isLtr) {
                        indicatorAnim.value * slotStepPx + panelOffsetPx
                    } else {
                        (tabsCount - 1 - indicatorAnim.value) * slotStepPx + panelOffsetPx
                    }
                }
                .drawBackdrop(
                    backdrop = combinedBackdrop,
                    shape = { dropletShape },
                    effects = {
                        val p = indicatorAnim.pressProgress
                        if (quality != LiquidGlassQuality.REDUCED && p > 0.01f) {
                            lens(
                                refractionHeight = 11.dp.toPx() * p,
                                refractionAmount = 16.dp.toPx() * p,
                                depthEffect = true,
                                chromaticAberration = (quality == LiquidGlassQuality.HIGH || p > 0.2f)
                            )
                        }
                    },
                    highlight = {
                        val p = indicatorAnim.pressProgress
                        if (!config.lightEdgeEnabled) null
                        else Highlight(
                            width = 0.85.dp,
                            blurRadius = 0.4.dp,
                            alpha = lerp(0.45f, 0.95f, p),
                            style = HighlightStyle.Default(intensity = lerp(0.45f, 0.90f, p), angle = 45f, falloff = 1.0f)
                        )
                    },
                    shadow = {
                        val p = indicatorAnim.pressProgress
                        if (p <= 0.01f) null
                        else Shadow(radius = 12.dp * p, offset = DpOffset(0.dp, 3.dp * p), color = Color.Black.copy(alpha = 0.26f * p))
                    },
                    innerShadow = {
                        val p = indicatorAnim.pressProgress
                        if (p <= 0.01f) null
                        else InnerShadow(radius = 8.dp * p, alpha = 0.65f * p)
                    },
                    layerBlock = {
                        val v = indicatorAnim.velocity / 4f
                        scaleX = indicatorAnim.scaleX / (1f - (v * 0.45f).fastCoerceIn(-0.18f, 0.18f))
                        scaleY = indicatorAnim.scaleY * (1f - (v * 0.16f).fastCoerceIn(-0.12f, 0.12f))
                    },
                    onDrawSurface = {
                        val p = indicatorAnim.pressProgress
                        val restFill = if (useDarkForeground) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.15f)
                        drawRect(restFill, alpha = 1f - p * 0.72f)
                        if (p > 0.01f) {
                            drawRect(Color.White.copy(alpha = 0.06f * p))
                        }
                    }
                )
                .width(slotWidthDp)
                .height(dropletHeightDp)
        )
    }
}
