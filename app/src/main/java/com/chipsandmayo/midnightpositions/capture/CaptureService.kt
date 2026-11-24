package com.chipsandmayo.midnightpositions.capture

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.chipsandmayo.midnightpositions.location.PositionCapture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Short-lived foreground service that keeps the phone awake while it waits for a GPS fix. */
class CaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val auto = intent?.getBooleanExtra(EXTRA_AUTO, true) ?: true
        var foreground = true
        try {
            val n = NotificationHelper.captureProgress(this)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NotificationHelper.CAPTURE_NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NotificationHelper.CAPTURE_NOTIFICATION_ID, n)
            }
        } catch (e: Exception) {
            foreground = false
        }
        scope.launch {
            try {
                PositionCapture.captureAndStore(this@CaptureService, if (foreground) 180_000L else 25_000L, auto)
            } finally {
                if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_AUTO = "auto"
    }
}
