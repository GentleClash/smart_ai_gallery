package com.smartgallery.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.dao.TagSummary
import com.smartgallery.data.local.entity.MediaTagEntity

/**
 * Editable manual tags section embedded inside the media viewer Details bottom sheet.
 *
 * Manual tags (`tagCategory == MANUAL_TAG_CATEGORY`) render as styled [TagChip]s in a single
 * clean [FlowRow] above the input box. Autocomplete suggestions appear only while typing in a
 * compact card directly beneath the input field.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImageTagsEditor(
    tags: List<MediaTagEntity>,
    allTagSummaries: List<TagSummary>,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    perTagColors: Map<String, String> = emptyMap(),
    defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    feedbackMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val manualTags = remember(tags) {
        tags.filter { it.tagCategory == TagNormalizer.MANUAL_TAG_CATEGORY }
    }
    val otherTags = remember(tags) {
        tags.filter { it.tagCategory != TagNormalizer.MANUAL_TAG_CATEGORY }
    }
    val existingTagNames = remember(tags) {
        tags.mapTo(HashSet(tags.size)) { it.tagName }
    }
    val atLimit = manualTags.size >= TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE

    var isAdding by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }

    val normalizedInput = remember(input) { TagNormalizer.normalize(input) }
    val showSuggestions = isAdding && input.isNotBlank() && !atLimit
    val suggestions = remember(allTagSummaries, existingTagNames, normalizedInput, showSuggestions) {
        if (!showSuggestions || normalizedInput.isNullOrEmpty()) {
            emptyList()
        } else {
            allTagSummaries
                .asSequence()
                .filter { it.tagName !in existingTagNames }
                .filter {
                    it.tagName.startsWith(normalizedInput) || it.tagName.contains(normalizedInput)
                }
                .take(TagNormalizer.MAX_EDITOR_SUGGESTIONS)
                .toList()
        }
    }

    val submitInput: () -> Unit = {
        val raw = input
        if (!atLimit && TagNormalizer.normalize(raw) != null) {
            onAddTag(raw)
            input = ""
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tags (${manualTags.size}/${TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!isAdding) {
                TextButton(
                    enabled = !atLimit,
                    onClick = { isAdding = true }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (atLimit) "Max ${TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE}" else "Add tag")
                }
            }
        }

        if (manualTags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                manualTags.forEach { tag ->
                    TagChip(
                        tagName = tag.tagName,
                        perTagColors = perTagColors,
                        defaultColorKey = defaultTagColorKey,
                        onRemove = { onRemoveTag(tag.tagName) }
                    )
                }
            }
        } else if (!isAdding) {
            Text(
                text = "No tags yet. Tap + Add tag to organize this item.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        if (isAdding) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            if (it.length <= TagNormalizer.MAX_TAG_INPUT_LENGTH) input = it
                        },
                        enabled = !atLimit,
                        placeholder = {
                            Text(
                                if (atLimit) "Limit reached (${TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE}/${TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE})"
                                else "e.g. receipt, trip"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitInput() }),
                        trailingIcon = {
                            IconButton(onClick = {
                                input = ""
                                isAdding = false
                            }) {
                                Icon(Icons.Default.Close, contentDescription = "Close", modifier = Modifier.size(18.dp))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (suggestions.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                            tonalElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                suggestions.forEachIndexed { idx, summary ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onAddTag(summary.tagName)
                                                input = ""
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "#${summary.tagName}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        Text(
                                            text = summary.count.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                FilledTonalButton(
                    enabled = !atLimit && normalizedInput != null,
                    onClick = submitInput,
                    modifier = Modifier.align(Alignment.Top).padding(top = 6.dp)
                ) {
                    Text("Add")
                }
            }

            if (normalizedInput != null && input.trim().lowercase() != normalizedInput) {
                Text(
                    text = "Will be saved as #$normalizedInput",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                )
            }
        }

        if (!feedbackMessage.isNullOrBlank()) {
            Text(
                text = feedbackMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
        } else if (atLimit && isAdding) {
            Text(
                text = "Maximum of ${TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE} manual tags reached for this item.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (otherTags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                otherTags.forEach { tag ->
                    AssistChip(
                        onClick = {},
                        label = { Text(tag.tagName.replace('_', ' ')) }
                    )
                }
            }
        }
    }
}
