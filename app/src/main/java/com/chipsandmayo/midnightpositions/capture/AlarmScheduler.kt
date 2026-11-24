package com.chipsandmayo.midnightpositions.capture

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.chipsandmayo.midnightpositions.data.AppSettings
import java.time.ZonedDateTime

/** Schedules the daily capture at the chosen ship's time (00:00 by default). */
object AlarmScheduler {
    const val ACTION_CAPTURE = "com.chipsandmayo.midnightpositions.CAPTURE"

    fun canScheduleExact(ctx: Context): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    fun scheduleNext(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val h = AppSettings.captureHour(ctx)
        val m = AppSettings.captureMinute(ctx)
        val now = ZonedDateTime.now()
        var next = now.withHour(h).withMinute(m).withSecond(0).withNano(0)
        if (!next.isAfter(now.plusSeconds(5))) next = next.plusDays(1)
        val t = next.toInstant().toEpochMilli()

        val pi = PendingIntent.getBroadcast(
            ctx, 100,
            Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_CAPTURE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        try {
            if (canScheduleExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi)
        }
        AppSettings.setNextAlarm(ctx, t)
    }
}
