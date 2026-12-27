package com.chipsandmayo.midnightpositions.capture

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.chipsandmayo.midnightpositions.R
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.location.CountryLocator
import com.chipsandmayo.midnightpositions.ui.MainActivity
import com.chipsandmayo.midnightpositions.ui.ZoneColors
import com.chipsandmayo.midnightpositions.ui.zoneText

object NotificationHelper {
    const val CH_POSITIONS = "positions"
    const val CH_CAPTURE = "capture"
    const val CAPTURE_NOTIFICATION_ID = 4242
    const val CH_SED = "sed"
    const val SED_NOTIFICATION_ID = 4343
    const val ACTION_SED = "com.chipsandmayo.midnightpositions.SED"

    const val ACTION_OPEN = "com.chipsandmayo.midnightpositions.OPEN"
    const val ACTION_MAP = "com.chipsandmayo.midnightpositions.MAP"
    const val ACTION_EDIT = "com.chipsandmayo.midnightpositions.EDIT"
    const val ACTION_SCAN = "com.chipsandmayo.midnightpositions.SCAN"
    const val EXTRA_ID = "entry_id"

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_POSITIONS, "Midnight positions", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks you to confirm each captured position"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SED, "Seafarers' tax days", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Warns when it's time to leave the UK to keep your tax-days period"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_CAPTURE, "Getting GPS fix", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown briefly while the position is being taken"
            }
        )
    }

    fun captureProgress(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_CAPTURE)
            .setSmallIcon(R.drawable.ic_stat_position)
            .setContentTitle("Taking midnight position…")
            .setContentText("Waiting for a GPS fix")
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()

    private fun activityIntent(ctx: Context, action: String, id: String, req: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            this.action = action
            data = Uri.parse("midnight://entry/$id/$action")
            putExtra(EXTRA_ID, id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun showPending(ctx: Context, e: PositionEntry) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val base = e.notificationId
        val confirm = PendingIntent.getBroadcast(
            ctx, base + 1,
            Intent(ctx, ActionReceiver::class.java).apply {
                action = ActionReceiver.ACTION_CONFIRM
                data = Uri.parse("midnight://confirm/${e.id}")
                putExtra(EXTRA_ID, e.id)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val zone = if (e.latitude != null && e.longitude != null)
            runCatching { CountryLocator.ukZone(ctx, e.latitude, e.longitude) }.getOrNull() else null
        val title = if (e.hasPosition) "Midnight position – is this correct?" else "Midnight position – no GPS fix"
        val body = buildString {
            append(Coords.both(e.latitude, e.longitude))
            append("\n").append(e.locationLabel)
            if (zone != null) append("\n").append(if (zone.inside) "🔴 " else "🟢 ").append(zoneText(zone))
            append("\n").append("${e.date} ${e.time} (UTC${e.utcOffset})")
            if (e.notes.isNotBlank()) append("\n").append(e.notes)
        }

        val b = NotificationCompat.Builder(ctx, CH_POSITIONS)
            .setSmallIcon(R.drawable.ic_stat_position)
            .setContentTitle(title)
            .setContentText(
                if (e.hasPosition) "${Coords.both(e.latitude, e.longitude)} · ${e.locationLabel}"
                else "Enter it, read it from a photo, or delete it"
            )
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .apply { if (zone != null) color = if (zone.inside) ZoneColors.RED_ARGB else ZoneColors.GREEN_ARGB }
            .setOngoing(true)
            .setContentIntent(activityIntent(ctx, ACTION_OPEN, e.id, base + 2))

        val delete = PendingIntent.getBroadcast(
            ctx, base + 5,
            Intent(ctx, ActionReceiver::class.java).apply {
                action = ActionReceiver.ACTION_DELETE
                data = Uri.parse("midnight://delete/${e.id}")
                putExtra(EXTRA_ID, e.id)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Android shows up to three buttons; tapping the notification opens the app with every option.
        if (e.hasPosition) {
            b.addAction(0, "Confirm", confirm)
            b.addAction(0, "Check map", activityIntent(ctx, ACTION_MAP, e.id, base + 3))
        } else {
            b.addAction(0, "Enter manually", activityIntent(ctx, ACTION_EDIT, e.id, base + 4))
            b.addAction(0, "Camera / image", activityIntent(ctx, ACTION_SCAN, e.id, base + 6))
        }
        b.addAction(0, "Delete", delete)

        try {
            NotificationManagerCompat.from(ctx).notify(base, b.build())
        } catch (_: SecurityException) {
        }
    }

    fun showSedWarning(ctx: Context, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, SED_NOTIFICATION_ID,
            Intent(ctx, MainActivity::class.java).apply {
                action = ACTION_SED
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CH_SED)
            .setSmallIcon(R.drawable.ic_stat_position)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setColor(ZoneColors.RED_ARGB)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(SED_NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
        }
    }

    fun cancel(ctx: Context, e: PositionEntry) = cancel(ctx, e.id)

    fun cancel(ctx: Context, id: String) {
        NotificationManagerCompat.from(ctx).cancel(id.hashCode())
    }
}
