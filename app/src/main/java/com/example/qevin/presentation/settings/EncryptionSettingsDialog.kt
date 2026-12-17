package com.example.qevin.presentation.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

@Composable
fun EncryptionSettingsDialog(
    onDismiss: () -> Unit,
    viewModel: EncryptionSettingsViewModel = hiltViewModel()
) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    var confirming by remember { mutableStateOf(false) }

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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = QevinColors.Surface,
        title = { Text("Encryption", color = QevinColors.TextPrimary) },
        text = {
            Column {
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
            "Only reset if you have a reason to."