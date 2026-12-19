package com.example.qevin.presentation.security

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.qevin.domain.model.BackupPassphrase

@Composable
fun PassphraseField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supportingText?.let { { Text(it) } },
        singleLine = true,
        enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun RestorePassphraseDialog(
    isWorking: Boolean,
    error: String?,
    onRestore: (String) -> Unit,
    onCancel: () -> Unit
) {
    var passphrase by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onCancel() },
        title = { Text("Restore your old messages") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Type the backup password you created when you backed up your keys. " +
                            "This is not your QEVIN login password.",
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                PassphraseField(
                    label = "Backup password",
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    enabled = !isWorking
                )
                if (isWorking) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Restoring… this can take up to a minute. Please keep QEVIN open.", fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                if (error != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRestore(passphrase) },
                enabled = passphrase.isNotEmpty() && !isWorking
            ) { Text("Restore") }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isWorking) { Text("Cancel") }
        }
    )
}

@Composable
fun BackupPassphraseDialog(
    isSaving: Boolean,
    error: String?,
    onSave: (passphrase: String, confirm: String) -> Unit,
    onCancel: () -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    val tooShort = passphrase.isNotEmpty() && passphrase.length < BackupPassphrase.MIN_LENGTH
    val mismatch = confirm.isNotEmpty() && passphrase != confirm

    AlertDialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        title = { Text("Back up your messages") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "If you reinstall QEVIN or lose your phone, you would normally lose your old messages. " +
                            "A backup lets you get them back.",
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Create a new backup password. It is not your QEVIN login password. " +
                            "Use at least ${BackupPassphrase.MIN_LENGTH} characters, for example " +
                            "three or four words joined together.",
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Write it down somewhere safe. We can't see it and we can't reset it. " +
                            "If you forget it, the backup can't be opened.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(12.dp))
                PassphraseField(
                    label = "Backup password",
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    enabled = !isSaving,
                    supportingText = if (tooShort) {
                        "${passphrase.length} of ${BackupPassphrase.MIN_LENGTH} characters"
                    } else {
                        null
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                PassphraseField(
                    label = "Type it again",
                    value = confirm,
                    onValueChange = { confirm = it },
                    enabled = !isSaving,
                    supportingText = if (mismatch) "The two passwords don't match yet." else null
                )
                if (isSaving) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Saving… this can take up to a minute. Please keep QEVIN open.", fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                if (error != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(passphrase, confirm) },
                enabled = !isSaving &&
                        passphrase.length >= BackupPassphrase.MIN_LENGTH &&
                        passphrase == confirm
            ) { Text("Save backup") }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !isSaving) { Text("Cancel") }
        }
    )
}