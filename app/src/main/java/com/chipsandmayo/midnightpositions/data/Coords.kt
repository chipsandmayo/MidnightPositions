package com.chipsandmayo.midnightpositions.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** The three ways positions are written. */
enum class CoordFormat(val title: String, val example: String) {
    DD("Decimal degrees", "54.49724°N  004.45373°W"),
    DDM("Degrees & decimal minutes", "54°29.834'N  004°27.224'W"),
    DMS("Degrees, minutes & seconds", "54°29'50.08\"N  004°27'13.43\"W"),
}

/** Coordinate helpers. Display follows [format] (chosen in Settings). */
object Coords {
    /** how positions are shown everywhere (app, notifications, PDFs) */
    var format by mutableStateOf(CoordFormat.DDM)

    data class Parts(val deg: Int, val min: Double, val positive: Boolean)
    data class DmsParts(val deg: Int, val min: Int, val sec: Double, val positive: Boolean)

    fun split(v: Double): Parts {
        val a = abs(v)
        var deg = floor(a).toInt()
        var min = ((a - deg) * 60.0 * 1000.0).roundToLong() / 1000.0
        if (min >= 60.0) { deg += 1; min = 0.0 }
        return Parts(deg, min, v >= 0)
    }

    fun splitDms(v: Double, secDecimals: Int = 2): DmsParts {
        val a = abs(v)
        var deg = floor(a).toInt()
        val totalMin = (a - deg) * 60.0
        var min = floor(totalMin).toInt()
        val f = Math.pow(10.0, secDecimals.toDouble())
        var sec = ((totalMin - min) * 60.0 * f).roundToLong() / f
        if (sec >= 60.0) { sec = 0.0; min += 1 }
        if (min >= 60) { min = 0; deg += 1 }
        return DmsParts(deg, min, sec, v >= 0)
    }

    fun toDecimal(deg: Int, min: Double, positive: Boolean): Double {
        val v = deg + min / 60.0
        return if (positive) v else -v
    }

    fun toDecimal(deg: Int, min: Int, sec: Double, positive: Boolean): Double {
        val v = deg + min / 60.0 + sec / 3600.0
        return if (positive) v else -v
    }

    fun lat(v: Double, f: CoordFormat = format): String = axis(v, f, 2, "N", "S")
    fun lon(v: Double, f: CoordFormat = format): String = axis(v, f, 3, "E", "W")

    private fun axis(v: Double, f: CoordFormat, degDigits: Int, pos: String, neg: String): String {
        val h = if (v >= 0) pos else neg
        return when (f) {
            CoordFormat.DD -> String.format(Locale.US, "%0${degDigits + 6}.5f°%s", abs(v), h)
            CoordFormat.DDM -> {
                val p = split(v)
                String.format(Locale.US, "%0${degDigits}d°%06.3f'%s", p.deg, p.min, h)
            }
            CoordFormat.DMS -> {
                val p = splitDms(v)
                String.format(Locale.US, "%0${degDigits}d°%02d'%05.2f\"%s", p.deg, p.min, p.sec, h)
            }
        }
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
