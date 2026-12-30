package com.smartgallery.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.dao.TagSummary

/**
 * Spacious plain Material 3 bottom sheet for filtering Search results by Must (AND) and May (OR)
 * manual tags, with an inline search box per section and a reserved slot for future People filters.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TagFilterSheet(
    allTags: List<TagSummary>,
    initialMustTags: Set<String>,
    initialMayTags: Set<String>,
    perTagColors: Map<String, String> = emptyMap(),
    defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    onApply: (mustTags: Set<String>, mayTags: Set<String>) -> Unit,
    onDismiss: () -> Unit,
    peopleSlot: (@Composable () -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draftMust by remember(initialMustTags) { mutableStateOf(initialMustTags) }
    var draftMay by remember(initialMayTags) { mutableStateOf(initialMayTags) }
    var mustQuery by remember { mutableStateOf("") }
    var mayQuery by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Filter by tags",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    enabled = draftMust.isNotEmpty() || draftMay.isNotEmpty(),
                    onClick = {
                        draftMust = emptySet()
                        draftMay = emptySet()
                        mustQuery = ""
                        mayQuery = ""
                    }
                ) {
                    Text("Clear all")
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TagFilterBucketSection(
                    title = "Must contain (AND)",
                    subtitle = "Matches items that have all selected tags",
                    selectedTags = draftMust,
                    query = mustQuery,
                    onQueryChange = { mustQuery = it },
                    allTags = allTags,
                    maxCount = TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET,
                    perTagColors = perTagColors,
                    defaultTagColorKey = defaultTagColorKey,
                    onToggleTag = { tag ->
                        draftMust = if (tag in draftMust) {
                            draftMust - tag
                        } else if (draftMust.size < TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET) {
                            draftMust + tag
                        } else {
                            draftMust
                        }
                    },
                    onClear = {
                        draftMust = emptySet()
                        mustQuery = ""
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                TagFilterBucketSection(
                    title = "May contain (OR)",
                    subtitle = "Matches items that have at least one selected tag",
                    selectedTags = draftMay,
                    query = mayQuery,
                    onQueryChange = { mayQuery = it },
                    allTags = allTags,
                    maxCount = TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET,
                    perTagColors = perTagColors,
                    defaultTagColorKey = defaultTagColorKey,
                    onToggleTag = { tag ->
                        draftMay = if (tag in draftMay) {
                            draftMay - tag
                        } else if (draftMay.size < TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET) {
                            draftMay + tag
                        } else {
                            draftMay
                        }
                    },
                    onClear = {
                        draftMay = emptySet()
                        mayQuery = ""
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                if (peopleSlot != null) {
                    peopleSlot()
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "People",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Face & character filters coming in a future update",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onApply(draftMust, draftMay) },
                    modifier = Modifier.weight(1f)
                ) {
                    val total = draftMust.size + draftMay.size
                    Text(if (total > 0) "Apply ($total)" else "Apply")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagFilterBucketSection(
    title: String,
    subtitle: String,
    selectedTags: Set<String>,
    query: String,
    onQueryChange: (String) -> Unit,
    allTags: List<TagSummary>,
    maxCount: Int,
    perTagColors: Map<String, String>,
    defaultTagColorKey: String,
    onToggleTag: (String) -> Unit,
    onClear: () -> Unit
) {
    val atCap = selectedTags.size >= maxCount
    val normQuery = remember(query) { TagNormalizer.normalizePrefix(query) }
    val isIdle = normQuery.isNullOrEmpty()
    val candidates = remember(allTags, selectedTags, normQuery, isIdle) {
        val cap = if (isIdle) {
            TagNormalizer.MAX_FILTER_IDLE_SUGGESTIONS
        } else {
            TagNormalizer.MAX_FILTER_SEARCH_SUGGESTIONS
        }
        allTags
            .filter { it.tagName !in selectedTags }
            .filter { isIdle || it.tagName.contains(normQuery.orEmpty()) }
            .take(cap)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$title • ${selectedTags.size}/$maxCount",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectedTags.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text("Clear")
                }
            }
        }

        if (selectedTags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                selectedTags.sorted().forEach { tag ->
                    TagChip(
                        tagName = tag,
                        perTagColors = perTagColors,
                        defaultColorKey = defaultTagColorKey,
                        onRemove = { onToggleTag(tag) }
                    )
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = {
                if (it.length <= TagNormalizer.MAX_TAG_INPUT_LENGTH) onQueryChange(it)
            },
            placeholder = { Text(if (atCap) "Limit reached ($maxCount/$maxCount)" else "Find a tag…") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (candidates.isEmpty()) {
            Text(
                text = if (allTags.isEmpty()) "No tags created yet. Add tags from any photo's Details sheet."
                else "No matching tags.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (isIdle) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                candidates.forEach { summary ->
                    FilterChip(
                        selected = false,
                        enabled = !atCap,
                        onClick = { onToggleTag(summary.tagName) },
                        label = { Text("#${summary.tagName} (${summary.count})") }
                    )
                }
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                candidates.forEach { summary ->
                    FilterChip(
                        selected = false,
                        enabled = !atCap,
                        onClick = { onToggleTag(summary.tagName) },
                        label = { Text("#${summary.tagName} (${summary.count})") }
                    )
                }
            }
        }
    }
}
