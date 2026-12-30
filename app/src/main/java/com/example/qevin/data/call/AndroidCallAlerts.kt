package com.example.qevin.data.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.VibratorManager
import com.example.qevin.domain.repository.CallAlerts
import com.example.qevin.domain.repository.CallPhase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidCallAlerts @Inject constructor(
    @ApplicationContext private val context: Context
) : CallAlerts {

    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator =
        context.getSystemService(VibratorManager::class.java).defaultVibrator

    private val hangUps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val hangUpRequests: Flow<Unit> = hangUps
    private val declines = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val declineRequests: Flow<Unit> = declines

    private var phase = CallPhase.NONE
    private var name = ""

    private var video = false
    private var serviceRequested = false
    private var ringtone: Ringtone? = null
    private var tone: ToneGenerator? = null

    /** Set by the service once its notification is showing. */
    var foreground = false

    init {
        notifications.deleteNotificationChannel(OLD_INCOMING)

        notifications.createNotificationChannel(
            NotificationChannel(ONGOING, "Ongoing calls", NotificationManager.IMPORTANCE_LOW)
        )
        notifications.createNotificationChannel(
            NotificationChannel(
                INCOMING, "Incoming calls", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                // The ringtone is played separately.
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    fun requestHangUp() {
        hangUps.tryEmit(Unit)
    }

    fun requestDecline() {
        // Also clears a notification left over from a closed app.
        notifications.cancel(INCOMING_ID)
        declines.tryEmit(Unit)
    }

    /** The service is gone, whatever the reason. */
    fun onServiceStopped() {
        foreground = false
        serviceRequested = false
    }

    override fun show(phase: CallPhase, name: String, video: Boolean) {
        val phaseChanged = phase != this.phase
        if (!phaseChanged && name == this.name && video == this.video) return
        this.phase = phase
        this.name = name
        this.video = video

        if (phaseChanged) {
            stopSounds()
            notifications.cancel(INCOMING_ID)
            when (phase) {
                CallPhase.NONE -> stopService()
                CallPhase.INCOMING -> ring()
                CallPhase.OUTGOING -> {
                    startService()
                    tone = runCatching {
                        ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70)
                    }.getOrNull()
                    tone?.startTone(ToneGenerator.TONE_SUP_RINGTONE)
                }
                CallPhase.ACTIVE -> startService()
            }
        }

        if (phase == CallPhase.INCOMING) {
            notifications.notify(INCOMING_ID, incomingNotification())
        } else if (foreground && phase != CallPhase.NONE) {
            notifications.notify(ONGOING_ID, ongoingNotification())
        }
    }

    private fun ring() {
        ringtone = RingtoneManager.getRingtone(
            context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        )?.apply {
            isLooping = true
            play()
        }
        if (audio.ringerMode != AudioManager.RINGER_MODE_SILENT) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 1000), 0))
        }
    }

    private fun stopSounds() {
        ringtone?.stop()
        ringtone = null
        vibrator.cancel()
        tone?.stopTone()
        tone?.release()
        tone = null
    }

    // Must first happen while the app is on screen, or Android refuses the microphone.
    private fun startService() {
        if (serviceRequested) return
        serviceRequested = runCatching {
            context.startService(Intent(context, CallService::class.java))
        }.isSuccess
    }

    private fun stopService() {
        onServiceStopped()
        context.stopService(Intent(context, CallService::class.java))
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        context.packageManager.getLaunchIntentForPackage(context.packageName)!!,
        PendingIntent.FLAG_IMMUTABLE
    )

    private fun incomingNotification(): Notification {
        val decline = PendingIntent.getService(
            context, 2,
            Intent(context, CallService::class.java).setAction(CallService.ACTION_DECLINE),
            PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(context, INCOMING)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle(name)
            .setContentText(
                if (video) "Incoming video call. Tap to open QEVIN."
                else "Incoming voice call. Tap to open QEVIN."
            )
            .setCategory(Notification.CATEGORY_CALL)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openApp())
            .addAction(Notification.Action.Builder(null, "Decline", decline).build())
            .setOngoing(true)
            .build()
    }

    fun ongoingNotification(): Notification {
        val hangUp = PendingIntent.getService(
            context, 1,
            Intent(context, CallService::class.java).setAction(CallService.ACTION_HANG_UP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val person = Person.Builder().setName(name.ifBlank { "QEVIN call" }).build()

        return Notification.Builder(context, ONGOING)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setStyle(Notification.CallStyle.forOngoingCall(person, hangUp))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openApp())
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ONGOING_ID = 41
        private const val INCOMING_ID = 42
        private const val ONGOING = "calls_ongoing"
        private const val INCOMING = "calls_incoming"
        private const val OLD_INCOMING = "Incoming call. Tap to open QEVIN."

    }
}