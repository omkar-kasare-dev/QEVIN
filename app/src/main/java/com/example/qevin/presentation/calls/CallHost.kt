package com.example.qevin.presentation.calls

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.core.designsystem.color.QevinColors

@Composable
fun CallHost(viewModel: CallViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val ui = state ?: return
    val id = ui.call.id
    val ringingForMe = ui.incoming && ui.call.status == "ringing"

    AlertDialog(
        onDismissRequest = {},
        containerColor = QevinColors.ElevatedSurface,
        title = { Text(ui.name, color = QevinColors.TextPrimary) },
        text = {
            Text(
                when {
                    ringingForMe -> "Incoming voice call"
                    ui.call.status == "ringing" -> "Calling…"
                    else -> "Answered (no audio yet)"
                },
                color = QevinColors.TextSecondary
            )
        },
        confirmButton = {
            if (ringingForMe) {
                TextButton(onClick = { viewModel.accept(id) }) {
                    Text("Answer", color = QevinColors.Success)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (ringingForMe) viewModel.decline(id) else viewModel.hangUp(id)
            }) {
                Text(if (ringingForMe) "Decline" else "Hang up", color = QevinColors.Error)
            }
        }
    )
}