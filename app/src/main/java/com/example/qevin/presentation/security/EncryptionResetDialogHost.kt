package com.example.qevin.presentation.security

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.domain.model.ResetReason

/** Place once inside setContent. It draws nothing unless a reset is needed. */
@Composable
fun EncryptionResetDialogHost(
    viewModel: EncryptionKeyViewModel = hiltViewModel()
) {
    val reason by viewModel.resetPrompt.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val restore by viewModel.restore.collectAsStateWithLifecycle()
    var showRestore by remember { mutableStateOf(false) }
    val current = reason

    // Any change of situation closes the restore step.
    LaunchedEffect(current) { showRestore = false }

    if (current == null) return

    val canRestore = current != ResetReason.SERVER_KEY_DIFFERS

    if (showRestore && canRestore) {
        RestorePassphraseDialog(
            isWorking = restore.isWorking,
            error = restore.error,
            onRestore = viewModel::restoreFromBackup,
            onCancel = {
                showRestore = false
                viewModel.clearRestoreError()
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = viewModel::dismiss,
        title = { Text("Reset encryption?") },
        text = {
            Column {
                notice?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Text(messageFor(current))
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (canRestore) {
                    TextButton(onClick = { showRestore = true }) {
                        Text("Restore from backup")
                    }
                }
                TextButton(onClick = viewModel::confirmReset) {
                    Text("Reset encryption")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismiss) {
                Text("Not now")
            }
        }
    )
}

private fun messageFor(reason: ResetReason): String = when (reason) {
    ResetReason.LOCAL_KEY_MISSING ->
        "This account already has an encryption key, but this device does not have its private key (for example after a reinstall or on a new phone). " +
                "If you made a key backup, restore it to keep reading your old messages. " +
                "Otherwise a new key must be created: messages encrypted for the old key can't be read on this device, " +
                "and any other device using the old key will stop working."
    ResetReason.LOCAL_KEY_UNREADABLE ->
        "This device can no longer open its encryption key. " +
                "If you made a key backup, restore it to keep reading your old messages. " +
                "Otherwise a new key must be created: messages encrypted for the old key can't be read on this device, " +
                "and any other device using the old key will stop working."
    ResetReason.SERVER_KEY_DIFFERS ->
        "The encryption key published for this account is different from the one on this device. " +
                "A new key will be created here and published. This device keeps its old keys, so earlier messages stay readable, " +
                "and any other device using the published key will stop working."
}