package com.example.qevin.presentation.settings

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/**
 * Place once, app-wide. Offers to finish a deletion that was interrupted.
 * Shows nothing otherwise.
 */
@Composable
fun AccountDeletionResumeHost(
    viewModel: AccountDeletionViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.checkResume() }
    DeleteAccountDialog(viewModel = viewModel, onDeleted = { restartApp(context) })
}

// Starts the app again from its first screen with an empty back stack.
private fun restartApp(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ?: return
    context.startActivity(intent)
}