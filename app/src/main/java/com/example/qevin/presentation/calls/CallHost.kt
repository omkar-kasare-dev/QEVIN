package com.example.qevin.presentation.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.VibratorManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.core.designsystem.color.QevinColors
import com.example.qevin.domain.repository.MediaState

@Composable
fun CallHost(viewModel: CallViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dialRequest by viewModel.dialRequest.collectAsStateWithLifecycle()
    val media by viewModel.media.collectAsStateWithLifecycle()
    val muted by viewModel.muted.collectAsStateWithLifecycle()
    val speaker by viewModel.speaker.collectAsStateWithLifecycle()

    fun hasMic() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun micDenied() = Toast.makeText(
        context, "Allow microphone access in phone settings to make calls.", Toast.LENGTH_LONG
    ).show()

    val dialPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.dial() else {
            viewModel.cancelDial()
            micDenied()
        }
    }
    val answerPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) viewModel.accept() else micDenied() }

    LaunchedEffect(dialRequest) {
        if (dialRequest != null) {
            if (hasMic()) viewModel.dial()
            else dialPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val ui = state ?: return
    val id = ui.call.id
    val ringing = ui.call.status == "ringing"
    val ringingForMe = ui.incoming && ringing

    CallSounds(context, incoming = ringingForMe, outgoing = !ui.incoming && ringing)

    AlertDialog(
        onDismissRequest = {},
        containerColor = QevinColors.ElevatedSurface,
        title = { Text(ui.name, color = QevinColors.TextPrimary) },
        text = {
            Column {
                Text(
                    when {
                        ringingForMe -> "Incoming voice call"
                        ringing -> "Calling…"
                        media == MediaState.CONNECTED -> "Connected"
                        else -> "Connecting…"
                    },
                    color = QevinColors.TextSecondary
                )
                if (!ringing) {
                    Row {
                        TextButton(onClick = viewModel::toggleMute) {
                            Text(if (muted) "Unmute" else "Mute", color = QevinColors.Lavender)
                        }
                        TextButton(onClick = viewModel::toggleSpeaker) {
                            Text(
                                if (speaker) "Speaker off" else "Speaker on",
                                color = QevinColors.Lavender
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (ringingForMe) {
                TextButton(onClick = {
                    if (hasMic()) viewModel.accept()
                    else answerPermission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Answer", color = QevinColors.Success) }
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

/** Plays only while this is on screen, and stops as soon as the call changes. */
@Composable
private fun CallSounds(context: Context, incoming: Boolean, outgoing: Boolean) {
    DisposableEffect(incoming) {
        val audio = context.getSystemService(AudioManager::class.java)
        val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
        var ringtone: android.media.Ringtone? = null

        if (incoming) {
            ringtone = RingtoneManager.getRingtone(
                context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            )?.apply {
                isLooping = true
                play()
            }
            if (audio.ringerMode != AudioManager.RINGER_MODE_SILENT) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 800, 1000), 0)
                )
            }
        }

        onDispose {
            ringtone?.stop()
            vibrator.cancel()
        }
    }

    DisposableEffect(outgoing) {
        val tone = if (outgoing) {
            runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70) }.getOrNull()
        } else {
            null
        }
        tone?.startTone(ToneGenerator.TONE_SUP_RINGTONE)

        onDispose {
            tone?.stopTone()
            tone?.release()
        }
    }
}