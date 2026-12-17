package com.example.qevin.presentation.security

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.domain.model.ResetReason

/** Place once inside setContent. It draws nothing unless a reset is needed. */
@Composable
fun EncryptionResetDialogHost(
    viewModel: EncryptionKeyViewModel = hiltViewModel()
) {
    val reason by viewModel.resetPrompt.collectAsStateWithLifecycle()
    val current = reason ?: return

    AlertDialog(
        onDismissRequest = viewModel::dismiss,
        title = { Text("Reset encryption?") },
        text = { Text(messageFor(current)) },
        confirmButton = {
            TextButton(onClick = viewModel::confirmReset) {
                Text("Reset encryption")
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
                "To use encrypted chats here, a new key must be created. Messages encrypted for the old key can't be read on this device, " +
                "and any other device using the old key will stop working."
    ResetReason.LOCAL_KEY_UNREADABLE ->
        "This device can no longer open its encryption key. " +
                "To use encrypted chats here, a new key must be created. Messages encrypted for the old key can't be read on this device, " +
                "and any other device using the old key will stop working."
    ResetReason.SERVER_KEY_DIFFERS ->
        "The encryption key published for this account is different from the one on this device. " +
                "A new key will be created here and published. This device keeps its old key, so earlier messages stay readable, " +
                "and any other device using the published key will stop working."
}