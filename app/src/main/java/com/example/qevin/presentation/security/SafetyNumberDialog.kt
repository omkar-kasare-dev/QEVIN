package com.example.qevin.presentation.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.core.designsystem.color.QevinColors

@Composable
fun SafetyNumberDialog(
    contactName: String,
    onDismiss: () -> Unit,
    viewModel: SafetyNumberViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val current = state

    LaunchedEffect(viewModel) { viewModel.load() }

    val name = contactName.ifBlank { "your contact" }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = QevinColors.ElevatedSurface,
        title = { Text("Verify encryption", color = QevinColors.TextPrimary) },
        text = {
            when (current) {
                SafetyNumberUiState.Loading -> Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = QevinColors.Lavender,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp)
                    )
                }

                is SafetyNumberUiState.Problem -> Text(
                    current.message,
                    color = QevinColors.TextSecondary,
                    fontSize = 13.sp
                )

                is SafetyNumberUiState.Content -> Column {
                    Text(
                        "To check that only you and $name can read this chat, compare " +
                                "these numbers with the ones on $name's phone. Do it in " +
                                "person or on a phone call.",
                        color = QevinColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    current.digits.chunked(5).chunked(3).forEach { row ->
                        Text(
                            text = row.joinToString("   "),
                            color = QevinColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (current.isVerified) {
                            "You marked these numbers as matching."
                        } else {
                            "If the numbers are different, don't tap \"They match\". " +
                                    "Someone else may be able to read this chat."
                        },
                        color = if (current.isVerified) QevinColors.Success else QevinColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "The numbers change if you or $name reset encryption.",
                        color = QevinColors.TextDisabled,
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            when (current) {
                is SafetyNumberUiState.Content ->
                    if (current.isVerified) {
                        TextButton(onClick = viewModel::removeVerified) {
                            Text("Remove mark", color = QevinColors.Lavender)
                        }
                    } else {
                        Button(
                            onClick = viewModel::confirmMatch,
                            colors = ButtonDefaults.buttonColors(containerColor = QevinColors.Primary)
                        ) { Text("They match", fontWeight = FontWeight.Bold) }
                    }

                is SafetyNumberUiState.Problem ->
                    if (current.canRetry) {
                        TextButton(onClick = viewModel::load) {
                            Text("Try again", color = QevinColors.Lavender)
                        }
                    }

                SafetyNumberUiState.Loading -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = QevinColors.TextSecondary)
            }
        }
    )
}