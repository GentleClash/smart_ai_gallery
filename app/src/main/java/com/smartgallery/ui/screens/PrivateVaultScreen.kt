package com.smartgallery.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.PinchZoomMediaGrid

@Composable
fun PrivateVaultContent(
    activity: FragmentActivity,
    vaultAuthManager: VaultAuthManager,
    isUnlocked: Boolean,
    isCustomPinConfigured: Boolean,
    pinError: String?,
    vaultItems: List<MediaFileEntity>,
    columns: Int,
    gridState: LazyGridState,
    selectedHashes: Set<String>,
    onSelectionChanged: (Set<String>) -> Unit,
    onBiometricSuccess: () -> Unit,
    onVerifyPin: (String) -> Unit,
    onUpdatePin: (String) -> Unit,
    onLockVault: () -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }

    if (!isUnlocked) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Fingerprint,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Unlock Private Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Auto-locks whenever you leave the app. Photos here are hidden from your main gallery and other apps.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    vaultAuthManager.promptBiometricUnlock(
                        activity = activity,
                        onSuccess = onBiometricSuccess,
                        onFallbackToPin = {}
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_biometric_unlock_button")
            ) {
                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Unlock with biometrics")
            }

            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it },
                label = {
                    Text(if (isCustomPinConfigured) "PIN" else "PIN (set a custom PIN after unlocking)")
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_input")
            )
            pinError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            FilledTonalButton(
                onClick = { onVerifyPin(pinInput) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_submit_button")
            ) {
                Text("Unlock with PIN")
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${vaultItems.size} item${if (vaultItems.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showChangePinDialog = true }) {
                        Icon(Icons.Default.Password, contentDescription = "Change PIN")
                    }
                    OutlinedButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("vault_lock_button")
                    ) {
                        Text("Lock")
                    }
                }
            }
            PinchZoomMediaGrid(
                mediaItems = vaultItems,
                columns = columns,
                highlightedFileHash = null,
                onColumnsChanged = onColumnsChanged,
                onMediaClick = onMediaClick,
                gridState = gridState,
                selectedHashes = selectedHashes,
                onSelectionChanged = onSelectionChanged,
                emptyTitle = "Vault is empty",
                emptySubtitle = "Open any photo and choose More → Move to Private Vault."
            )
        }

        if (showChangePinDialog) {
            AlertDialog(
                onDismissRequest = { showChangePinDialog = false },
                title = { Text("Change Vault PIN") },
                text = {
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { newPinInput = it },
                        label = { Text("New PIN (4+ digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUpdatePin(newPinInput)
                            newPinInput = ""
                            showChangePinDialog = false
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePinDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
