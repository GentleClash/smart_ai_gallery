package com.smartgallery.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.core.tags.TagChipColors
import com.smartgallery.core.tags.TagColorPalette

/**
 * Resolves [TagChipColors] against the active Material 3 theme (using theme tokens when the tag
 * resolves to [TagColorPalette.DEFAULT_TAG_COLOR_KEY], or dark translucent overlay colors when
 * [overlayMode] is true on thumbnails).
 */
@Composable
fun rememberTagChipColors(
    tagName: String?,
    perTagColors: Map<String, String>,
    defaultColorKey: String,
    overlayMode: Boolean = false
): TagChipColors {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val defaultContainer = if (overlayMode) {
        Color.Black.copy(alpha = 0.62f)
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val defaultContent = if (overlayMode) {
        Color.White
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    return TagColorPalette.resolveTagColors(
        tagName = tagName,
        perTagColors = perTagColors,
        defaultColorKey = defaultColorKey,
        isDark = isDark,
        defaultContainerColor = defaultContainer,
        defaultContentColor = defaultContent
    )
}

/**
 * Shared styled pill chip used consistently across viewer Details tags, filter sheet selections,
 * and Library → Tags cards.
 */
@Composable
fun TagChip(
    tagName: String,
    perTagColors: Map<String, String>,
    defaultColorKey: String,
    modifier: Modifier = Modifier,
    label: String = "#$tagName",
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null
) {
    val colors = rememberTagChipColors(
        tagName = tagName,
        perTagColors = perTagColors,
        defaultColorKey = defaultColorKey
    )
    val shape = RoundedCornerShape(10.dp)
    val clickHandler = onRemove ?: onClick
    Surface(
        color = colors.containerColor,
        contentColor = colors.contentColor,
        shape = shape,
        border = if (colors.isDefault) {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        } else {
            null
        },
        modifier = modifier
            .clip(shape)
            .then(if (clickHandler != null) Modifier.clickable(onClick = clickHandler) else Modifier)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                start = 10.dp,
                end = if (onRemove != null) 6.dp else 10.dp,
                top = 6.dp,
                bottom = 6.dp
            )
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = colors.contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (onRemove != null) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove $tagName",
                    tint = colors.contentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Compact `#tag` pill rendered over Search result thumbnails using the resolved tag colors.
 */
@Composable
fun TagOverlayPill(
    primaryTagName: String?,
    label: String,
    perTagColors: Map<String, String>,
    defaultColorKey: String,
    modifier: Modifier = Modifier
) {
    val colors = rememberTagChipColors(
        tagName = primaryTagName,
        perTagColors = perTagColors,
        defaultColorKey = defaultColorKey,
        overlayMode = true
    )
    val container = if (colors.isDefault) {
        colors.containerColor
    } else {
        colors.containerColor.copy(alpha = 0.94f)
    }
    Row(
        modifier = modifier
            .background(container, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Horizontal scrollable swatch picker for selecting the default tag color or an individual tag's
 * override color. Includes the theme [TagColorPalette.DEFAULT_TAG_COLOR_KEY] option first.
 */
@Composable
fun TagColorSwatchRow(
    selectedKey: String,
    onSelectKey: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val normalizedSelected = TagColorPalette.normalizeColorKey(selectedKey)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Theme default swatch
        val isDefaultSelected = normalizedSelected == TagColorPalette.DEFAULT_TAG_COLOR_KEY
        TagSwatchCircle(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selected = isDefaultSelected,
            label = "Default",
            onClick = { onSelectKey(TagColorPalette.DEFAULT_TAG_COLOR_KEY) }
        )

        TagColorPalette.SWATCHES.forEach { swatch ->
            val container = if (isDark) swatch.darkContainer else swatch.lightContainer
            val content = if (isDark) swatch.darkContent else swatch.lightContent
            TagSwatchCircle(
                containerColor = container,
                contentColor = content,
                selected = normalizedSelected == swatch.key,
                label = swatch.label,
                onClick = { onSelectKey(swatch.key) }
            )
        }
    }
}

@Composable
private fun TagSwatchCircle(
    containerColor: Color,
    contentColor: Color,
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = borderColor,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "$label selected",
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
