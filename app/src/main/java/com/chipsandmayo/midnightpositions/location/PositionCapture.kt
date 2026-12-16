package com.chipsandmayo.midnightpositions.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.EntrySource
import com.chipsandmayo.midnightpositions.data.EntryStatus
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.coroutines.resume

object PositionCapture {

    fun hasLocationPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Takes a GPS position, stores it as an unconfirmed entry and posts the confirmation notification.
     * [auto] = triggered by the midnight alarm (replaces any earlier unconfirmed auto entry for the same day).
     */
    suspend fun captureAndStore(ctx: Context, timeoutMs: Long, auto: Boolean): PositionEntry {
        val start = ZonedDateTime.now()
        val loc = if (hasLocationPermission(ctx)) getLocation(ctx, timeoutMs) else null
        val place = loc?.let {
            withContext(Dispatchers.IO) { CountryLocator.describe(ctx, it.latitude, it.longitude) }
        }
        val note = when {
            !hasLocationPermission(ctx) -> "Location permission missing – enter position manually"
            loc == null -> "No GPS fix – enter position manually"
            System.currentTimeMillis() - loc.time > 15 * 60_000L -> "Last known fix from " +
                java.time.Instant.ofEpochMilli(loc.time).atZone(start.zone).format(DateTimeFormatter.ofPattern("HH:mm"))
            else -> ""
        }
        val date = start.toLocalDate().toString()
        if (auto) {
            PositionRepository.removePendingGps(ctx, date).forEach { NotificationHelper.cancel(ctx, it) }
        }
        val entry = PositionEntry(
            id = UUID.randomUUID().toString(),
            date = date,
            time = start.format(DateTimeFormatter.ofPattern("HH:mm")),
            utcOffset = start.format(Fmt.offset),
            latitude = loc?.latitude,
            longitude = loc?.longitude,
            accuracyM = loc?.takeIf { it.hasAccuracy() }?.accuracy,
            locationLabel = place?.label ?: "Unknown",
            source = EntrySource.GPS,
            status = EntryStatus.PENDING,
            notes = note,
        )
        PositionRepository.upsert(ctx, entry)
        NotificationHelper.showPending(ctx, entry)
        if (auto) runCatching { com.chipsandmayo.midnightpositions.sed.SedAlerts.check(ctx) }
        return entry
    }

    @SuppressLint("MissingPermission")
    suspend fun getLocation(ctx: Context, timeoutMs: Long): Location? {
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val enabled = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())

        var loc: Location? = null
        if (LocationManager.GPS_PROVIDER in enabled) {
            loc = listen(lm, LocationManager.GPS_PROVIDER, timeoutMs)
        }
        if (loc == null) {
            val others = buildList {
                if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in enabled) add(LocationManager.FUSED_PROVIDER)
                if (LocationManager.NETWORK_PROVIDER in enabled) add(LocationManager.NETWORK_PROVIDER)
            }
            for (p in others) {
                loc = listen(lm, p, 20_000)
                if (loc != null) break
            }
        }
        if (loc == null) {
            loc = enabled.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .filter { System.currentTimeMillis() - it.time < 2 * 3600_000L }
                .maxByOrNull { it.time }
        }
        return loc
    }

    @SuppressLint("MissingPermission")
    private suspend fun listen(lm: LocationManager, provider: String, timeoutMs: Long): Location? {
        val holder = arrayOfNulls<Location>(1)
        var listener: LocationListener? = null
        return try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Location> { cont ->
                    val l = object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            val best = holder[0]
                            if (best == null || (location.hasAccuracy() && location.accuracy < best.accuracy)) holder[0] = location
                            if (location.hasAccuracy() && location.accuracy <= 50f && cont.isActive) cont.resume(location)
                        }
                        override fun onProviderEnabled(provider: String) {}
                        override fun onProviderDisabled(provider: String) {}
                        @Deprecated("Deprecated in Java")
                        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    }
                    listener = l
                    try {
                        lm.requestLocationUpdates(provider, 1000L, 0f, l, Looper.getMainLooper())
                    } catch (e: Exception) {
                        if (cont.isActive) cont.cancel(e)
                    }
                }
            } ?: holder[0]
        } catch (e: Exception) {
            holder[0]
        } finally {
            listener?.let { runCatching { lm.removeUpdates(it) } }
        }
    }
}
