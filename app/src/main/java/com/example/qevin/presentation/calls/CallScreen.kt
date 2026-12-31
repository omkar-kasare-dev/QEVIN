package com.example.qevin.presentation.calls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleStartEffect
import com.example.qevin.core.call.CallVideoViews
import com.example.qevin.core.designsystem.color.QevinDarkPalette
import com.example.qevin.presentation.progress.QevinMessageWave
import com.example.qevin.presentation.progress.QevinOrbitalLoader
import com.example.qevin.presentation.progress.QevinParticleRing
import android.text.format.DateUtils

private val colors = QevinDarkPalette

@Composable
internal fun CallScreen(
    name: String,
    video: Boolean,
    ringing: Boolean,
    incomingRinging: Boolean,
    connected: Boolean,
    reconnecting: Boolean,
    duration: Long,
    muted: Boolean,
    speaker: Boolean,
    cameraOn: Boolean,
    videoViews: CallVideoViews,
    onVideoVisible: (Boolean) -> Unit,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onHangUp: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    val showVideo = video && !incomingRinging
    val showRemote = showVideo && !ringing
    val status = when {
        incomingRinging -> if (video) "Incoming video call" else "Incoming voice call"
        ringing -> "Calling…"
        reconnecting -> "Reconnecting…"
        connected -> DateUtils.formatElapsedTime(duration)
        else -> "Connecting…"
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(colors.background, colors.elevatedSurface, colors.background)
                    )
                )
        ) {
            if (showVideo) {
                LifecycleStartEffect(Unit) {
                    onVideoVisible(true)
                    onStopOrDispose { onVideoVisible(false) }
                }
            }

            if (showRemote) {
                AndroidView(
                    factory = { videoViews.createView(it, false) },
                    onRelease = { videoViews.releaseView(it) },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (showVideo && cameraOn) {
                AndroidView(
                    factory = { videoViews.createView(it, true) },
                    onRelease = { videoViews.releaseView(it) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .systemBarsPadding()
                        .padding(16.dp)
                        .size(width = 110.dp, height = 160.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showRemote && (connected || reconnecting)) {
                    // Name stays in the corner so the picture isn't covered.
                    Column(
                        Modifier
                            .align(Alignment.Start)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.overlay)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(status, color = colors.lavender, fontSize = 12.sp)
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                        if (ringing) QevinParticleRing(size = 200.dp)
                        Initials(name)
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = name,
                        color = colors.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(status, color = colors.textSecondary, fontSize = 14.sp)
                    Spacer(Modifier.height(24.dp))
                    Box(Modifier.height(90.dp), contentAlignment = Alignment.Center) {
                        when {
                            ringing -> Unit
                            !connected -> QevinOrbitalLoader(size = 80.dp)
                            else -> QevinMessageWave(maxHeight = 56.dp, barWidth = 6.dp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                }

                if (incomingRinging) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CallButton(Icons.Rounded.CallEnd, "Decline", colors.error, onDecline)
                        CallButton(
                            if (video) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            "Answer", colors.success, onAnswer
                        )
                    }
                } else {
                    if (!ringing || video) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            CallButton(
                                if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                if (muted) "Unmute" else "Mute",
                                toggleColor(muted), onToggleMute
                            )
                            CallButton(
                                Icons.Rounded.VolumeUp, "Speaker",
                                toggleColor(speaker), onToggleSpeaker
                            )
                            if (video) {
                                CallButton(
                                    if (cameraOn) Icons.Rounded.Videocam
                                    else Icons.Rounded.VideocamOff,
                                    "Camera", toggleColor(!cameraOn), onToggleCamera
                                )
                                CallButton(
                                    Icons.Rounded.Cameraswitch, "Flip",
                                    toggleColor(false), onSwitchCamera
                                )
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    CallButton(Icons.Rounded.CallEnd, "Hang up", colors.error, onHangUp)
                }
            }
        }
    }
}

private fun toggleColor(active: Boolean): Color =
    if (active) colors.primary else colors.surfaceVariant

@Composable
private fun Initials(name: String) {
    val initials = name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "Q" }

    Box(
        modifier = Modifier
            .size(112.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(colors.primary, colors.primaryDark))),
        contentAlignment = Alignment.Center
    ) {
        Text(initials, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CallButton(
    icon: ImageVector,
    label: String,
    background: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}