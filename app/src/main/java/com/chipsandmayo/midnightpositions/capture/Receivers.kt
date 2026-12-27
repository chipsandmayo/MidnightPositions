package com.chipsandmayo.midnightpositions.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.PositionCapture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Fires at midnight: starts the GPS capture and schedules tomorrow's alarm. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        AlarmScheduler.scheduleNext(ctx)
        startCapture(ctx, auto = true, receiver = this)
    }

    companion object {
        fun startCapture(ctx: Context, auto: Boolean, receiver: BroadcastReceiver? = null) {
            if (!PositionCapture.hasLocationPermission(ctx)) {
                // No permission: still record the day so it can be filled in manually.
                runQuick(ctx, auto, receiver)
                return
            }
            val i = Intent(ctx, CaptureService::class.java).putExtra(CaptureService.EXTRA_AUTO, auto)
            try {
                ContextCompat.startForegroundService(ctx, i)
            } catch (e: Exception) {
                runQuick(ctx, auto, receiver)
            }
        }

        private fun runQuick(ctx: Context, auto: Boolean, receiver: BroadcastReceiver?) {
            val pending = receiver?.goAsync()
            CoroutineScope(Dispatchers.Default).launch {
                try {
                    PositionCapture.captureAndStore(ctx, 8_000, auto)
                } finally {
                    pending?.finish()
                }
            }
        }
    }
}

/** Re-arms the alarm after reboot, app update, or a ship's-time / time zone change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmScheduler.scheduleNext(context.applicationContext)
    }
}

/** Handles the "Confirm" button on the notification. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(NotificationHelper.EXTRA_ID) ?: return
        when (intent.action) {
            ACTION_CONFIRM -> PositionRepository.confirm(context.applicationContext, id)
            // only an unconfirmed midnight entry can be deleted from the notification
            ACTION_DELETE -> PositionRepository.get(context.applicationContext, id)
                ?.takeIf { it.isPending }
                ?.let { PositionRepository.delete(context.applicationContext, id) }
            else -> return
        }
        NotificationHelper.cancel(context, id)
    }

    companion object {
        const val ACTION_CONFIRM = "com.chipsandmayo.midnightpositions.CONFIRM"
        const val ACTION_DELETE = "com.chipsandmayo.midnightpositions.DELETE"
    }
}
