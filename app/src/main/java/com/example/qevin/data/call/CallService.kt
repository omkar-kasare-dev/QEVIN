package com.example.qevin.data.call

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Keeps the process and microphone alive while a call is running. */
@AndroidEntryPoint
class CallService : Service() {

    @Inject lateinit var alerts: AndroidCallAlerts

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DECLINE) {
            alerts.requestDecline()
            if (!alerts.foreground) stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_HANG_UP) {
            alerts.requestHangUp()
            if (!alerts.foreground) stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForeground(
                AndroidCallAlerts.ONGOING_ID,
                alerts.ongoingNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
            alerts.foreground = true
        } catch (e: Exception) {
            Log.w("QEVIN_CALL", "Service failed: ${e.javaClass.simpleName}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    // Swiping the app away ends the call.
    override fun onTaskRemoved(rootIntent: Intent?) {
        alerts.requestHangUp()
        stopSelf()
    }

    override fun onDestroy() {
        alerts.onServiceStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_HANG_UP = "com.example.qevin.HANG_UP"
        const val ACTION_DECLINE = "com.example.qevin.DECLINE"
    }
}