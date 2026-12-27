package com.smartgallery.ui.components

import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.smartgallery.core.settings.LIQUID_GLASS_TINT_PRESETS
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.LiquidGlassQuality
import com.smartgallery.ui.GalleryTab
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class StudioPreviewBar(val label: String) {
    NAV("Nav"),
    SELECT("Select"),
    ALBUMS("Albums")
}

/**
 * Floating Liquid Glass Studio dialog with a **pinned live preview** at the top and a scrollable
 * controls area beneath, so adjusting Height, Width, Spacing, Margin, Blur, Tint, etc. stays
 * visible in real time.
 *
 * Lazy by design: the animated preview only mounts while this dialog is open — zero idle CPU/GPU.
 */
@Composable
fun LiquidGlassStudioDialog(
    config: LiquidGlassConfig,
    onConfigChange: (LiquidGlassConfig, Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val supportsShaderRefraction = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val powerSaverActive = remember(context, config.enabled, config.quality) {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }
    val previewQuality = resolveEffectiveGlassQuality(
        context = context,
        enabled = config.enabled,
        requested = config.quality,
        ignorePowerSave = true
    )

    var previewDark by remember { mutableStateOf(true) }
    var previewMoving by remember { mutableStateOf(true) }
    var previewActiveTab by remember { mutableStateOf(GalleryTab.TIMELINE) }
    var previewBar by remember { mutableStateOf(StudioPreviewBar.NAV) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.86f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Pinned header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Customize Liquid Glass",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                !supportsShaderRefraction -> "Android 12 frosted blur fallback"
                                powerSaverActive -> "Power Saver active — live chrome uses Reduced"
                                else -> "Preview stays pinned while you scroll"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close studio",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Pinned live interactive preview
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    LiquidGlassStudioPreview(
                        config = config,
                        quality = previewQuality,
                        isDark = previewDark,
                        isMoving = previewMoving,
                        activeTab = previewActiveTab,
                        previewBar = previewBar,
                        onToggleDark = { previewDark = !previewDark },
                        onToggleMoving = { previewMoving = !previewMoving },
                        onSelectTab = { previewActiveTab = it }
                    )
                }

                // Preview switcher driven directly from the same shared bar builders used by the live app
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Preview",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StudioPreviewBar.entries.forEach { mode ->
                        FilterChip(
                            selected = previewBar == mode,
                            onClick = { previewBar = mode },
                            label = { Text(mode.label, maxLines = 1) }
                        )
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                    modifier = Modifier.padding(top = 4.dp)
                )

                // Independently scrollable controls beneath the pinned preview
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Optical mode",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassQuality.entries.forEach { tier ->
                                val allowed = supportsShaderRefraction || tier == LiquidGlassQuality.REDUCED
                                FilterChip(
                                    selected = config.quality == tier,
                                    enabled = allowed,
                                    onClick = { onConfigChange(config.copy(quality = tier), true) },
                                    label = { Text(tier.label) }
                                )
                            }
                        }
                        Text(
                            text = when (config.quality) {
                                LiquidGlassQuality.REDUCED -> "Frosted blur + edge highlight only (lowest GPU usage)."
                                LiquidGlassQuality.BALANCED -> "Crisp curved lens refraction + specular rim (recommended for 90/120 Hz)."
                                LiquidGlassQuality.HIGH -> "Stronger lens bend + 7-tap rainbow chromatic dispersion."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Tint color",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LIQUID_GLASS_TINT_PRESETS.forEach { preset ->
                                val selected = config.tintColorHex == preset.argbHex
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onConfigChange(config.copy(tintColorHex = preset.argbHex), true)
                                        }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.argbHex))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    GlassSliderRow(
                        label = "Tint opacity",
                        valueText = "${(config.tintOpacity * 100f).roundToInt()}%",
                        value = config.tintOpacity,
                        valueRange = 0f..0.60f,
                        onValueChange = { onConfigChange(config.copy(tintOpacity = it), false) },
                        onValueChangeFinished = { onConfigChange(config, true) }
                    )

                    GlassSliderRow(
                        label = "Blur",
                        valueText = if (config.blurDp < 0.1f) "0 dp" else String.format(Locale.US, "%.1f dp", config.blurDp),
                        value = config.blurDp,
                        valueRange = 0f..12f,
                        onValueChange = { onConfigChange(config.copy(blurDp = it), false) },
                        onValueChangeFinished = { onConfigChange(config, true) }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                    GlassToggleRow(
                        title = "Light edge",
                        subtitle = "Draws the specular bright edge around glass surfaces",
                        checked = config.lightEdgeEnabled,
                        onCheckedChange = { onConfigChange(config.copy(lightEdgeEnabled = it), true) }
                    )
                    GlassToggleRow(
                        title = "Round pill ends",
                        subtitle = "Full capsule ends instead of softer rounded corners",
                        checked = config.navCornerRound,
                        onCheckedChange = { onConfigChange(config.copy(navCornerRound = it), true) }
                    )
                    GlassToggleRow(
                        title = "Hold & slide tabs",
                        subtitle = "Press and drag across the nav bar with a lifted glass lens",
                        checked = config.holdDragTabs,
                        onCheckedChange = { onConfigChange(config.copy(holdDragTabs = it), true) }
                    )
                    GlassToggleRow(
                        title = "Detach search button",
                        subtitle = "Shows Search as its own floating circular glass button",
                        checked = config.detachSearchButton,
                        onCheckedChange = { onConfigChange(config.copy(detachSearchButton = it), true) }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                    Text(
                        text = "Floating bar layout",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    GlassSliderRow(
                        label = "Bottom margin",
                        valueText = "${config.navBottomMarginDp.roundToInt()} dp",
                        value = config.navBottomMarginDp,
                        valueRange = 0f..36f,
                        onValueChange = { onConfigChange(config.copy(navBottomMarginDp = it), false) },
                        onValueChangeFinished = { onConfigChange(config, true) }
                    )
                    GlassSliderRow(
                        label = "Height",
                        valueText = "${config.navHeightDp.roundToInt()} dp",
                        value = config.navHeightDp,
                        valueRange = 52f..78f,
                        onValueChange = { onConfigChange(config.copy(navHeightDp = it), false) },
                        onValueChangeFinished = { onConfigChange(config, true) }
                    )
                    GlassSliderRow(
                        label = "Width",
                        valueText = "${(config.navWidthPercent * 100f).roundToInt()}%",
                        value = config.navWidthPercent,
                        valueRange = 0.70f..1.00f,
                        onValueChange = { onConfigChange(config.copy(navWidthPercent = it), false) },
                        onValueChangeFinished = { onConfigChange(config, true) }
                    )
                    GlassSliderRow(
                        label = "Button spacing",
                        valueText = "${config.navButtonSpacingDp.roundToInt()} dp",
                        value = config.navButtonSpacingDp,
                        valueRange = 0f..16f,
                        onValueChange = { onConfigChange(config.copy(navButtonSpacingDp = it), false) },
                        onValueChangeFinished = { onConfigChange(config, true) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onReset) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset defaults")
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Done")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassStudioPreview(
    config: LiquidGlassConfig,
    quality: LiquidGlassQuality?,
    isDark: Boolean,
    isMoving: Boolean,
    activeTab: GalleryTab,
    previewBar: StudioPreviewBar,
    onToggleDark: () -> Unit,
    onToggleMoving: () -> Unit,
    onSelectTab: (GalleryTab) -> Unit
) {
    val previewBackdrop = rememberLayerBackdrop()
    var driftPhase by remember { mutableFloatStateOf(0f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isMoving) {
        if (!isMoving) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (lastNs != 0L) {
                    val dt = ((ns - lastNs) / 1_000_000_000f).coerceAtMost(0.05f)
                    driftPhase += dt * 0.85f
                }
                lastNs = ns
            }
        }
    }

    val autoOffsetX = if (isMoving) sin(driftPhase) * 38f else 0f
    val autoOffsetY = if (isMoving) cos(driftPhase * 0.72f) * 14f else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(206.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        panX = (panX + drag.x).coerceIn(-160f, 160f)
                        panY = (panY + drag.y).coerceIn(-90f, 90f)
                    }
                }
                .layerBackdrop(previewBackdrop)
        ) {
            val ox = panX + autoOffsetX * density
            val oy = panY + autoOffsetY * density

            drawRect(
                brush = if (isDark) {
                    Brush.linearGradient(listOf(Color(0xFF0A1026), Color(0xFF1E1B4B), Color(0xFF0F172A)))
                } else {
                    Brush.linearGradient(listOf(Color(0xFFE0F2FE), Color(0xFFFEF3C7), Color(0xFFFCE7F3)))
                }
            )

            val stripeColorA = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
            val stripeColorB = if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
            val stripeColorC = if (isDark) Color(0xFF34D399) else Color(0xFF059669)
            val stripeColorD = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)

            for (i in -3..10) {
                val x = i * 44.dp.toPx() + ox * 0.65f
                drawLine(
                    color = when (i and 3) {
                        0 -> stripeColorA
                        1 -> stripeColorB
                        2 -> stripeColorC
                        else -> stripeColorD
                    }.copy(alpha = 0.85f),
                    start = Offset(x, -40.dp.toPx()),
                    end = Offset(x + 90.dp.toPx(), size.height + 40.dp.toPx()),
                    strokeWidth = 10.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            drawRoundRect(
                color = if (isDark) Color.White.copy(alpha = 0.90f) else Color(0xFF0F172A).copy(alpha = 0.85f),
                topLeft = Offset(size.width * 0.14f + ox * 0.4f, size.height * 0.44f + oy * 0.5f),
                size = Size(82.dp.toPx(), 108.dp.toPx()),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
            )
            drawCircle(
                color = stripeColorB,
                radius = 44.dp.toPx(),
                center = Offset(size.width * 0.52f + ox * 0.5f, size.height * 0.66f + oy * 0.4f)
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(stripeColorA, stripeColorC)),
                topLeft = Offset(size.width * 0.68f + ox * 0.35f, size.height * 0.36f + oy * 0.55f),
                size = Size(86.dp.toPx(), 118.dp.toPx()),
                cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
            )

            val wave = Path().apply {
                val baseY = size.height * 0.72f + oy * 0.3f
                moveTo(-60f, baseY)
                var x = -60f
                while (x <= size.width + 60f) {
                    lineTo(x, baseY + sin((x - ox) * 0.032f) * 26.dp.toPx())
                    x += 12f
                }
            }
            drawPath(
                path = wave,
                color = if (isDark) Color.White.copy(alpha = 0.78f) else Color(0xFF111827).copy(alpha = 0.72f),
                style = Stroke(width = 3.5.dp.toPx())
            )
        }

        // Top-left quality pill + optional detached search preview circle
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (quality != null) {
                val badgeDarkFg = isLightGlassSurface(config, isLightBackdrop = !isDark)
                LiquidGlassContainer(
                    shape = CircleShape,
                    backdrop = previewBackdrop,
                    quality = quality,
                    config = config,
                    refractionHeight = 9.dp,
                    refractionAmount = 14.dp,
                    shadowRadius = 8.dp
                ) {
                    Text(
                        text = quality.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (badgeDarkFg) Color(0xFF0F172A) else Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (config.detachSearchButton) {
                    LiquidGlassContainer(
                        shape = CircleShape,
                        backdrop = previewBackdrop,
                        quality = quality,
                        config = config,
                        refractionHeight = 9.dp,
                        refractionAmount = 14.dp,
                        shadowRadius = 8.dp,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = if (badgeDarkFg) Color(0xFF0F172A) else Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // Top-right Dark/Light and Move/Pause chips
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PreviewOverlayChip(text = if (isDark) "Dark" else "Light", onClick = onToggleDark)
            PreviewOverlayChip(
                text = if (isMoving) "Pause" else "Move",
                icon = if (isMoving) Icons.Default.Pause else Icons.Default.PlayArrow,
                onClick = onToggleMoving
            )
        }

        // Live floating bar preview (reuses the exact same action specs as Material 3 and live Liquid Glass bars)
        if (quality != null) {
            when (previewBar) {
                StudioPreviewBar.NAV -> {
                    LiquidGlassBottomNavPill(
                        backdrop = previewBackdrop,
                        quality = quality,
                        config = config,
                        activeTab = activeTab,
                        onTabSelected = onSelectTab,
                        onTabReselected = {},
                        applyNavigationBarsPadding = false,
                        isLightBackdrop = !isDark,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                StudioPreviewBar.SELECT -> {
                    val sampleSelectionActions = remember {
                        buildMediaSelectionActions(
                            inTrash = false,
                            inVault = false,
                            allFavorited = false,
                            onShare = {},
                            onToggleFavorite = {},
                            onCopy = {},
                            onMove = {},
                            onVaultToggle = {},
                            onTrashOrDelete = {},
                            onRestoreTrash = {}
                        )
                    }
                    LiquidGlassActionBarPill(
                        actions = sampleSelectionActions,
                        backdrop = previewBackdrop,
                        quality = quality,
                        config = config,
                        applyNavigationBarsPadding = false,
                        isLightBackdrop = !isDark,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }

                StudioPreviewBar.ALBUMS -> {
                    val sampleAlbumActions = remember {
                        buildAlbumSelectionActions(
                            canRename = true,
                            onRename = {},
                            onCopy = {},
                            onMove = {},
                            onIgnore = {},
                            onDelete = {}
                        )
                    }
                    LiquidGlassActionBarPill(
                        actions = sampleAlbumActions,
                        backdrop = previewBackdrop,
                        quality = quality,
                        config = config,
                        applyNavigationBarsPadding = false,
                        isLightBackdrop = !isDark,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        } else {
            Surface(
                color = if (isDark) Color(0xDD18181B) else Color(0xEEF8FAFC),
                shape = RoundedCornerShape(percent = if (config.navCornerRound) 50 else 30),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = config.navBottomMarginDp.dp)
                    .fillMaxWidth(config.navWidthPercent)
                    .height(config.navHeightDp.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Liquid Glass Off — Material 3",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isDark) Color.White else Color(0xFF0F172A)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewOverlayChip(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0x8A0F131A))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

@Composable
private fun GlassSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange
        )
    }
}

@Composable
private fun GlassToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
