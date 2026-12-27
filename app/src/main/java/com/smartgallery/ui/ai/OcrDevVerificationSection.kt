package com.smartgallery.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.core.ai.OcrDevModelStore
import com.smartgallery.core.ai.OcrDevVerificationReport
import com.smartgallery.core.ai.OcrDevVerificationRunner
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Dev-only Step 1 verification card for PP-OCRv6 Small (`det` -> `cls` -> `rec`).
 * Called exclusively inside `if (BuildConfig.IS_DEV_BUILD)` so R8 strips it from stable APKs.
 */
@Composable
internal fun OcrDevVerificationSection(
    dao: GalleryDao,
    selectedTestFolder: String?,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloadProgress by OcrDevModelStore.progress.collectAsState()

    var installed by remember { mutableStateOf(OcrDevModelStore.isInstalledQuick(context)) }
    var diskBytes by remember { mutableLongStateOf(OcrDevModelStore.diskBytes(context)) }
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
                        text = "PP-OCRv6 Small (Step 1 DEV)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "det + PP-LCNet_x1_0_textline_ori + rec • ${StorageProfiler.formatBytes(OcrDevModelStore.TOTAL_BYTES)} FP32",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = if (installed) "Ready" else "Missing",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            downloadProgress?.let { dp ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (dp.verifying) "Verifying ${dp.currentFileName}..."
                        else "Downloading ${dp.currentFileName} (${dp.fileIndex}/${dp.fileCount})",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { OcrDevModelStore.requestCancel() }) {
                        Text("Cancel")
                    }
                }
                LinearProgressIndicator(progress = { dp.fraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    text = "${StorageProfiler.formatBytes(dp.bytesDownloaded)} / ${StorageProfiler.formatBytes(dp.totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!installed) {
                    Button(
                        enabled = downloadProgress == null && !isRunning,
                        onClick = {
                            scope.launch {
                                val res = OcrDevModelStore.downloadAll(context)
                                installed = OcrDevModelStore.isInstalledQuick(context)
                                diskBytes = OcrDevModelStore.diskBytes(context)
                                res.onSuccess {
                                    onStatusMessage("PP-OCRv6 Small files verified & ready")
                                }.onFailure { err ->
                                    onStatusMessage(
                                        if (err is CancellationException) "OCR download cancelled"
                                        else "OCR download failed: ${err.message ?: "error"}"
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download OCR", maxLines = 1)
                    }
                } else {
                    FilledTonalButton(
                        enabled = !isRunning && downloadProgress == null,
                        onClick = {
                            isRunning = true
                            scope.launch {
                                val runner = OcrDevVerificationRunner(context, dao)
                                report = runner.runFullVerification(
                                    folderName = selectedTestFolder,
                                    maxSamples = 5
                                )
                                isRunning = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Verify & benchmark", maxLines = 1)
                    }
                }

                if (diskBytes > 0L && downloadProgress == null && !isRunning) {
                    OutlinedButton(onClick = {
                        val freed = OcrDevModelStore.clearAll(context)
                        installed = false
                        diskBytes = 0L
                        report = null
                        onStatusMessage("Cleared OCR dev files (${StorageProfiler.formatBytes(freed)})")
                    }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear", maxLines = 1)
                    }
                }
            }

            Text(
                text = "Uses test album above (${selectedTestFolder ?: "All photos"}, up to 5 samples) + synthetic 0°/180°/90° A/B + DEFAULT_CPU (NO_OPT vs. BASIC_OPT).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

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
