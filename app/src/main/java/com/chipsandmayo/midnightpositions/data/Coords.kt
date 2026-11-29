package com.chipsandmayo.midnightpositions.data

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** Nautical-style coordinate helpers: 12°34.567'N 045°12.345'E */
object Coords {
    data class Parts(val deg: Int, val min: Double, val positive: Boolean)

    fun split(v: Double): Parts {
        val a = abs(v)
        var deg = floor(a).toInt()
        var min = ((a - deg) * 60.0 * 1000.0).roundToLong() / 1000.0
        if (min >= 60.0) { deg += 1; min = 0.0 }
        return Parts(deg, min, v >= 0)
    }

    fun toDecimal(deg: Int, min: Double, positive: Boolean): Double {
        val v = deg + min / 60.0
        return if (positive) v else -v
    }

    fun lat(v: Double): String {
        val p = split(v)
        return String.format(Locale.US, "%02d°%06.3f'%s", p.deg, p.min, if (p.positive) "N" else "S")
    }

    fun lon(v: Double): String {
        val p = split(v)
        return String.format(Locale.US, "%03d°%06.3f'%s", p.deg, p.min, if (p.positive) "E" else "W")
    }

    fun both(lat: Double?, lon: Double?): String =
        if (lat == null || lon == null) "No position" else "${lat(lat)}  ${lon(lon)}"

    fun decimal(lat: Double, lon: Double): String = String.format(Locale.US, "%.6f, %.6f", lat, lon)
}

object Fmt {
    val dateLong: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE dd MMM yyyy", Locale.UK)
    val dateShort: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.UK)
    val dateTime: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE dd MMM HH:mm", Locale.UK)
    val offset: DateTimeFormatter = DateTimeFormatter.ofPattern("xxx")
    val month: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
    val dayHeader: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK)
}
