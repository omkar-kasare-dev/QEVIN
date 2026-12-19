package com.example.qevin.presentation.security

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Place once inside setContent. It draws nothing unless a backup should be offered. */
@Composable
fun BackupPromptHost(
    viewModel: BackupPromptViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.savedJustNow) {
        if (state.savedJustNow) {
            Toast.makeText(
                context,
                "Backup saved. Keep your backup password safe.",
                Toast.LENGTH_LONG
            ).show()
            viewModel.consumeSaved()
        }
    }

    when {
        state.showPassword -> BackupPassphraseDialog(
            isSaving = state.isSaving,
            error = state.error,
            onSave = viewModel::save,
            onCancel = viewModel::onCancelPassword
        )

        state.showIntro -> AlertDialog(
            onDismissRequest = viewModel::onNotNow,
            title = { Text("Back up your messages?") },
            text = {
                Text(
                    "If you lose your phone or reinstall QEVIN, you would lose your old messages. " +
                            "A backup, protected by a password only you know, lets you get them back.\n\n" +
                            "You create the password once. After that, QEVIN keeps your backup up to date for you."
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::onSetUp) { Text("Set up backup") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onNotNow) { Text("Not now") }
            }
        )
    }
}