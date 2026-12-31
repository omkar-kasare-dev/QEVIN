package com.example.qevin.presentation.calls

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.qevin.domain.repository.MediaState
import com.example.qevin.presentation.call.CallViewModel
import androidx.compose.runtime.saveable.rememberSaveable
private fun permissionsFor(video: Boolean): Array<String> = listOfNotNull(
    Manifest.permission.RECORD_AUDIO,
    Manifest.permission.CAMERA.takeIf { video },
    Manifest.permission.POST_NOTIFICATIONS
).toTypedArray()

@Composable
fun CallHost(viewModel: CallViewModel = hiltViewModel())
{
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dialRequest by viewModel.dialRequest.collectAsStateWithLifecycle()
    val media by viewModel.media.collectAsStateWithLifecycle()
    val muted by viewModel.muted.collectAsStateWithLifecycle()
    val speaker by viewModel.speaker.collectAsStateWithLifecycle()
    val cameraOn by viewModel.cameraOn.collectAsStateWithLifecycle()
    val duration by viewModel.duration.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }

    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) ==
                PackageManager.PERMISSION_GRANTED

    // Notifications are optional. The microphone, and camera for video, are not.
    fun canCall(video: Boolean) = granted(Manifest.permission.RECORD_AUDIO) &&
            (!video || granted(Manifest.permission.CAMERA))

    fun hasAll(video: Boolean) = permissionsFor(video).all(::granted)

    fun denied() = Toast.makeText(
        context,
        "Allow microphone and camera access in phone settings to make calls.",
        Toast.LENGTH_LONG
    ).show()

    val dialPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (canCall(viewModel.dialRequest.value?.video == true)) viewModel.dial() else {
            viewModel.cancelDial()
            denied()
        }
    }
    val answerPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (canCall(viewModel.state.value?.call?.video == true)) viewModel.accept() else denied()
    }

    LaunchedEffect(dialRequest) {
        val request = dialRequest ?: return@LaunchedEffect
        if (hasAll(request.video)) viewModel.dial()
        else dialPermission.launch(permissionsFor(request.video))
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(signedIn) {
        if (signedIn && !askedForNotifications &&
            !granted(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            askedForNotifications = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val ui = state ?: return
    val id = ui.call.id
    val video = ui.call.video
    val ringing = ui.call.status == "ringing"
    val ringingForMe = ui.incoming && ringing

    CallScreen(
        name = ui.name,
        video = video,
        ringing = ringing,
        incomingRinging = ringingForMe,
        connected = media == MediaState.CONNECTED,
        reconnecting = media == MediaState.RECONNECTING || media == MediaState.FAILED,
        duration = duration,
        muted = muted,
        speaker = speaker,
        cameraOn = cameraOn,
        videoViews = viewModel.videoViews,
        onVideoVisible = viewModel::setVideoVisible,
        onAnswer = {
            if (hasAll(video)) viewModel.accept()
            else answerPermission.launch(permissionsFor(video))
        },
        onDecline = { viewModel.decline(id) },
        onHangUp = { viewModel.hangUp(id) },
        onToggleMute = viewModel::toggleMute,
        onToggleSpeaker = viewModel::toggleSpeaker,
        onToggleCamera = viewModel::toggleCamera,
        onSwitchCamera = viewModel::switchCamera
    )
}
