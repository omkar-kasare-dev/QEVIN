package com.example.qevin.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.domain.model.DeletionStep

private val LockedDialog = DialogProperties(
    dismissOnBackPress = false,
    dismissOnClickOutside = false
)

/** Shows whichever step of the account deletion flow is active. */
@Composable
fun DeleteAccountDialog(
    viewModel: AccountDeletionViewModel,
    onDeleted: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val latestOnDeleted by rememberUpdatedState(onDeleted)

    LaunchedEffect(viewModel) {
        viewModel.done.collect { latestOnDeleted() }
    }

    when (state.stage) {
        DeleteStage.HIDDEN -> Unit

        DeleteStage.EXPLAIN -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            containerColor = QevinColors.ElevatedSurface,
            title = { Text("Delete your account?", color = QevinColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("This is permanent and can't be undone.", color = QevinColors.Error, fontSize = 13.sp)
                    Text("• Your profile, username and encryption key are removed from QEVIN.", color = QevinColors.TextSecondary, fontSize = 13.sp)
                    Text("• Your key backup is deleted.", color = QevinColors.TextSecondary, fontSize = 13.sp)
                    Text("• You leave all your groups.", color = QevinColors.TextSecondary, fontSize = 13.sp)
                    Text("• Your messages on this phone and the keys to read them are deleted.", color = QevinColors.TextSecondary, fontSize = 13.sp)
                    Text("• Messages you already sent stay in other people's chats, unless you deleted them for everyone first.", color = QevinColors.TextSecondary, fontSize = 13.sp)
                    Text("You need an internet connection and your login password.", color = QevinColors.TextSecondary, fontSize = 13.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::continueFromExplain) {
                    Text("Continue", color = QevinColors.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismiss) {
                    Text("Cancel", color = QevinColors.Lavender)
                }
            }
        )

        DeleteStage.CONFIRM, DeleteStage.CHECKING -> ConfirmDialog(
            passwordOnly = state.passwordOnly,
            checking = state.stage == DeleteStage.CHECKING,
            message = state.message,
            onSubmit = viewModel::submit,
            onCancel = viewModel::dismiss
        )

        DeleteStage.RUNNING -> AlertDialog(
            onDismissRequest = {},
            properties = LockedDialog,
            containerColor = QevinColors.ElevatedSurface,
            title = { Text("Deleting your account", color = QevinColors.TextPrimary) },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            color = QevinColors.Lavender,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stepLabel(state.step),
                            color = QevinColors.TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Please keep the app open.",
                        color = QevinColors.TextSecondary,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {}
        )

        DeleteStage.FAILED -> AlertDialog(
            onDismissRequest = {},
            properties = LockedDialog,
            containerColor = QevinColors.ElevatedSurface,
            title = { Text("Couldn't finish", color = QevinColors.TextPrimary) },
            text = {
                Text(state.message.orEmpty(), color = QevinColors.TextSecondary, fontSize = 13.sp)
            },
            confirmButton = {
                if (state.canRetry) {
                    TextButton(onClick = viewModel::retry) {
                        Text("Try again", color = QevinColors.Error, fontWeight = FontWeight.Bold)
                    }
                } else {
                    TextButton(onClick = viewModel::dismiss) {
                        Text("Close", color = QevinColors.Lavender)
                    }
                }
            },
            dismissButton = {
                if (state.canRetry) {
                    TextButton(onClick = viewModel::keepAccount) {
                        Text("Keep my account", color = QevinColors.Lavender)
                    }
                }
            }
        )

        DeleteStage.RESUME -> AlertDialog(
            onDismissRequest = {},
            properties = LockedDialog,
            containerColor = QevinColors.ElevatedSurface,
            title = { Text("Account deletion didn't finish", color = QevinColors.TextPrimary) },
            text = {
                Text(
                    "You started deleting this account, but it was interrupted. " +
                            "Finish it now, or keep your account.",
                    color = QevinColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::finishResume) {
                    Text("Finish deleting", color = QevinColors.Error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::keepAccount) {
                    Text("Keep my account", color = QevinColors.Lavender)
                }
            }
        )
    }
}

@Composable
private fun ConfirmDialog(
    passwordOnly: Boolean,
    checking: Boolean,
    message: String?,
    onSubmit: (typed: String, password: String) -> Unit,
    onCancel: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val typedOk = typed.trim().equals("DELETE", ignoreCase = true)
    val ready = !checking && password.isNotEmpty() && (passwordOnly || typedOk)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = QevinColors.TextPrimary,
        unfocusedTextColor = QevinColors.TextPrimary,
        focusedBorderColor = QevinColors.Lavender,
        unfocusedBorderColor = QevinColors.TextDisabled,
        cursorColor = QevinColors.Lavender
    )

    AlertDialog(
        onDismissRequest = {},
        properties = LockedDialog,
        containerColor = QevinColors.ElevatedSurface,
        title = {
            Text(
                if (passwordOnly) "Enter your password" else "Confirm deletion",
                color = QevinColors.TextPrimary
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (!passwordOnly) {
                    Text(
                        "Type DELETE to confirm.",
                        color = QevinColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { if (it.length <= 12) typed = it },
                        enabled = !checking,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false
                        ),
                        colors = fieldColors
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Text(
                    "Your QEVIN login password",
                    color = QevinColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    "The password you use to sign in with your email. " +
                            "This is not your backup password.",
                    color = QevinColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { if (it.length <= 128) password = it },
                    enabled = !checking,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = fieldColors
                )

                if (message != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(message, color = QevinColors.Error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(typed, password) },
                enabled = ready
            ) {
                Text(
                    if (checking) "Checking…" else "Delete account",
                    color = if (ready) QevinColors.Error else QevinColors.TextDisabled,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !checking) {
                Text("Cancel", color = QevinColors.Lavender)
            }
        }
    )
}

private fun stepLabel(step: DeletionStep?): String = when (step) {
    DeletionStep.STOPPING_SENDS -> "Stopping unsent messages…"
    DeletionStep.LEAVING_GROUPS -> "Leaving your groups…"
    DeletionStep.REMOVING_ONLINE_DATA -> "Removing your online data…"
    DeletionStep.REMOVING_ACCOUNT -> "Deleting your login…"
    DeletionStep.CLEANING_PHONE -> "Cleaning up this phone…"
    null -> "Working…"
}