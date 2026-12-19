package com.example.qevin.presentation.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.domain.model.KeyFailure
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.presentation.security.BackupPassphraseDialog

@Composable
fun EncryptionSettingsDialog(
    onDismiss: () -> Unit,
    viewModel: EncryptionSettingsViewModel = hiltViewModel()
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val backup by viewModel.backup.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    // Close the password dialog once the backup was saved.
    LaunchedEffect(backup.savedJustNow) {
        if (backup.savedJustNow) {
            showBackup = false
            viewModel.consumeSaved()
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            containerColor = QevinColors.Surface,
            title = { Text("Reset encryption keys?", color = QevinColors.TextPrimary) },
            text = { Text(RESET_WARNING, color = QevinColors.TextSecondary, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    viewModel.reset()
                }) { Text("Reset", color = QevinColors.Error) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) {
                    Text("Cancel", color = QevinColors.Lavender)
                }
            }
        )
        return
    }

    if (showBackup) {
        BackupPassphraseDialog(
            isSaving = backup.isSaving,
            error = backup.error,
            onSave = viewModel::saveBackup,
            onCancel = {
                showBackup = false
                viewModel.clearError()
            }
        )
        return
    }

    val current = status
    val summary = when (current) {
        KeyStatus.Idle, KeyStatus.Working -> "Checking your encryption key…"
        is KeyStatus.Ready ->
            "Your messages are encrypted on this device. Only you and the people in a chat can read them."
        is KeyStatus.ResetRequired ->
            "This device needs a new encryption key before it can send messages."
        is KeyStatus.Failed ->
            if (current.failure == KeyFailure.NETWORK) {
                "Couldn't check your key. Check your connection."
            } else {
                "Couldn't check your key."
            }
    }

    val hasBackup = backup.status == BackupStatus.UP_TO_DATE ||
            backup.status == BackupStatus.OUT_OF_DATE

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = QevinColors.Surface,
        title = { Text("Encryption", color = QevinColors.TextPrimary) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(summary, color = QevinColors.TextSecondary, fontSize = 14.sp)

                if (current is KeyStatus.Ready) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Your key fingerprint", color = QevinColors.TextPrimary, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatFingerprint(current.fingerprint),
                        color = QevinColors.Lavender,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Key backup", color = QevinColors.TextPrimary, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when (backup.status) {
                        BackupStatus.CHECKING -> "Checking your backup…"
                        BackupStatus.NONE ->
                            "No backup. If you reinstall or lose this phone, your old messages can't be recovered."
                        BackupStatus.UP_TO_DATE -> "Your backup is up to date."
                        BackupStatus.OUT_OF_DATE ->
                            if (backup.autoUpdates) {
                                "Your backup will be updated automatically."
                            } else {
                                "Your backup is out of date. Update it so it includes your current key."
                            }
                        BackupStatus.UNAVAILABLE -> "Couldn't check your backup."
                    },
                    color = QevinColors.TextSecondary,
                    fontSize = 13.sp
                )

                if (backup.autoUpdates) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Automatic updates are on. QEVIN keeps your backup up to date for you.",
                        color = QevinColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    TextButton(onClick = viewModel::turnOffAutomaticUpdates) {
                        Text("Turn off automatic updates", color = QevinColors.Lavender)
                    }
                } else if (hasBackup) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Automatic updates are off. Choose \"Update backup…\" to turn them on again.",
                        color = QevinColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }

                if (current is KeyStatus.Ready) {
                    TextButton(onClick = {
                        viewModel.clearError()
                        showBackup = true
                    }) {
                        Text(
                            text = if (backup.status == BackupStatus.NONE) "Back up keys…" else "Update backup…",
                            color = QevinColors.Lavender
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = QevinColors.Lavender) }
        },
        dismissButton = when (current) {
            is KeyStatus.Ready, is KeyStatus.ResetRequired -> {
                {
                    TextButton(onClick = { confirming = true }) {
                        Text("Reset keys…", color = QevinColors.Error)
                    }
                }
            }
            is KeyStatus.Failed -> {
                {
                    TextButton(onClick = viewModel::retry) {
                        Text("Try again", color = QevinColors.Lavender)
                    }
                }
            }
            else -> null
        }
    )
}

private fun formatFingerprint(hex: String): String =
    hex.chunked(4).chunked(4).joinToString("\n") { it.joinToString(" ") }

private const val RESET_WARNING =
    "A new key will be created on this device and published. " +
            "If this device's current key still works, it is kept, so earlier messages stay readable. " +
            "If it can't be opened, messages encrypted for it can no longer be read. " +
            "Any other device using the old key will stop working. " +
            "If automatic backup updates are on, your backup updates by itself; otherwise it will be out of date until you update it. " +
            "Only reset if you have a reason to."