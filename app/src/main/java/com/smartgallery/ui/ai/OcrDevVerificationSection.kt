package com.smartgallery.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.core.ai.ModelPluginManager
import com.smartgallery.core.ai.OcrDevVerificationReport
import com.smartgallery.core.ai.OcrDevVerificationRunner
import com.smartgallery.core.ai.PluginVariant
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.launch

/**
 * Dev-only verification card for PP-OCRv6 Small backed by [ModelPluginManager].
 * Called exclusively inside `if (BuildConfig.IS_DEV_BUILD)` so R8 strips it from stable APKs.
 */
@Composable
internal fun OcrDevVerificationSection(
    variant: PluginVariant,
    isInstalled: Boolean,
    pluginManager: ModelPluginManager,
    dao: GalleryDao,
    availableFolders: List<String>,
    selectedTestFolder: String?,
    onOpenTestAlbumPicker: () -> Unit,
    onClearTestFolder: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<OcrDevVerificationReport?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DocumentScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OCR verification & benchmark (DEV)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Integrity, YAML parse, 0°/180°/90° A/B & DEFAULT_CPU (NO_OPT vs. BASIC_OPT)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable(enabled = availableFolders.isNotEmpty(), onClick = onOpenTestAlbumPicker)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Test album: ${selectedTestFolder ?: "All photos"}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTestFolder != null) {
                    TextButton(onClick = onClearTestFolder) {
                        Icon(Icons.Default.Close, contentDescription = "Reset to all photos", modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("All")
                    }
                } else {
                    Text(
                        text = if (availableFolders.isEmpty()) "No albums" else "Pick",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            FilledTonalButton(
                enabled = isInstalled && !isRunning,
                onClick = {
                    isRunning = true
                    scope.launch {
                        val runner = OcrDevVerificationRunner(context, pluginManager, dao)
                        report = runner.runFullVerification(
                            variant = variant,
                            folderName = selectedTestFolder,
                            maxSamples = 5
                        )
                        isRunning = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("Verify & benchmark", maxLines = 1)
            }

            androidx.compose.material3.OutlinedButton(
                enabled = isInstalled && !isRunning,
                onClick = {
                    isRunning = true
                    scope.launch {
                        val runner = OcrDevVerificationRunner(context, pluginManager, dao)
                        report = runner.runSubmodelXnnpackIsolation(
                            variant = variant,
                            folderName = selectedTestFolder
                        )
                        isRunning = false
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Isolate XNNPACK (rec / det / cls)", maxLines = 1)
            }

            if (!isInstalled) {
                Text(
                    text = "Download PP-OCRv6 Small above to run verification checks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            report?.let { r ->
                val md = remember(r) { r.toMarkdown() }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "OCR verification report",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("PP-OCRv6 Small Dev Report", md))
                        Toast.makeText(context, "OCR report copied", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy report")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp)
                ) {
                    Text(
                        text = md,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
