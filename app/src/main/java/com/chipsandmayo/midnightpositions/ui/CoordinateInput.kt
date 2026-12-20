package com.chipsandmayo.midnightpositions.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chipsandmayo.midnightpositions.data.CoordFormat
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.scan.PositionParser
import java.util.Locale
import kotlin.math.abs

/** Editable latitude or longitude in any of the three formats. */
class AxisInput(val isLat: Boolean) {
    var deg by mutableStateOf("")
    var min by mutableStateOf("")
    var sec by mutableStateOf("")
    var dec by mutableStateOf("")
    var positive by mutableStateOf(true)

    private val max get() = if (isLat) 90 else 180
    private val name get() = if (isLat) "Latitude" else "Longitude"

    fun set(v: Double?, f: CoordFormat) {
        deg = ""; min = ""; sec = ""; dec = ""
        if (v == null) return
        positive = v >= 0
        when (f) {
            CoordFormat.DD -> dec = String.format(Locale.US, "%.6f", abs(v))
            CoordFormat.DDM -> {
                val a = abs(v)
                var d = kotlin.math.floor(a).toInt()
                var m = Math.round((a - d) * 60.0 * 10000.0) / 10000.0
                if (m >= 60.0) { d += 1; m = 0.0 }
                deg = d.toString(); min = String.format(Locale.US, "%.4f", m)
            }
            CoordFormat.DMS -> {
                val p = Coords.splitDms(v, 3)
                deg = p.deg.toString(); min = p.min.toString(); sec = String.format(Locale.US, "%.3f", p.sec)
            }
        }
    }

    private fun n(s: String) = s.trim().replace(',', '.').ifEmpty { "0" }.toDoubleOrNull()

    /** decimal value, or an error message */
    fun read(f: CoordFormat): Pair<Double?, String?> {
        val v: Double = when (f) {
            CoordFormat.DD -> {
                val d = n(dec) ?: return null to "$name: enter decimal degrees, e.g. ${if (isLat) "54.49724" else "4.45373"}"
                d
            }
            CoordFormat.DDM -> {
                val d = deg.trim().toIntOrNull() ?: return null to "$name: enter the degrees"
                val m = n(min) ?: return null to "$name: minutes must be a number"
                if (m < 0 || m >= 60) return null to "$name: minutes must be 0–59.999"
                d + m / 60.0
            }
            CoordFormat.DMS -> {
                val d = deg.trim().toIntOrNull() ?: return null to "$name: enter the degrees"
                val m = min.trim().ifEmpty { "0" }.toIntOrNull() ?: return null to "$name: minutes must be a whole number in this format"
                val s = n(sec) ?: return null to "$name: seconds must be a number"
                if (m !in 0..59) return null to "$name: minutes must be 0–59"
                if (s < 0 || s >= 60) return null to "$name: seconds must be 0–59.999"
                d + m / 60.0 + s / 3600.0
            }
        }
        if (v < 0 || v > max) return null to "$name must be 0–$max°"
        return (if (positive) v else -v) to null
    }
}

@Composable
fun rememberAxis(isLat: Boolean, initial: Double?, f: CoordFormat): AxisInput =
    remember { AxisInput(isLat).apply { set(initial, f) } }

/** Format chips, a paste box that understands any format, and the latitude/longitude fields. */
@Composable
fun CoordinateInput(
    lat: AxisInput,
    lon: AxisInput,
    format: CoordFormat,
    onFormatChange: (CoordFormat) -> Unit,
    onPasted: () -> Unit,
) {
    var paste by remember { mutableStateOf("") }
    var pasteError by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Position format", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(CoordFormat.DD to "DD.ddd°", CoordFormat.DDM to "DD°MM.mmm'", CoordFormat.DMS to "DD°MM'SS\"").forEach { (f, t) ->
                FilterChip(selected = format == f, onClick = {
                    if (f != format) {
                        val a = lat.read(format).first
                        val o = lon.read(format).first
                        lat.set(a, f); lon.set(o, f)
                        onFormatChange(f)
                    }
                }, label = { Text(t) })
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                paste, { paste = it; pasteError = null },
                label = { Text("Paste or type a position (any format)") },
                placeholder = { Text("54;29;50.07626N, 4;27;13.43024W") },
                singleLine = true,
                modifier = Modifier.weight(1f),
                isError = pasteError != null,
                supportingText = pasteError?.let { { Text(it) } }
            )
            TextButton(onClick = {
                val p = PositionParser.parseCoordinates(paste)
                if (p == null) pasteError = "Couldn't read a position. Include N/S and E/W, or use decimal degrees."
                else {
                    lat.set(p.first, format); lon.set(p.second, format)
                    paste = ""; pasteError = null
                    onPasted()
                }
            }) { Text("Use") }
        }

        AxisRow(lat, format, "N", "S")
        AxisRow(lon, format, "E", "W")
    }
}

@Composable
private fun AxisRow(a: AxisInput, f: CoordFormat, pos: String, neg: String) {
    val numKb = KeyboardOptions(keyboardType = KeyboardType.Number)
    val decKb = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Text(if (a.isLat) "Latitude" else "Longitude", style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (f) {
            CoordFormat.DD -> OutlinedTextField(
                a.dec, { a.dec = it }, label = { Text("Degrees") }, singleLine = true,
                modifier = Modifier.weight(1f), keyboardOptions = decKb
            )
            CoordFormat.DDM -> {
                OutlinedTextField(
                    a.deg, { a.deg = it.filter(Char::isDigit).take(if (a.isLat) 2 else 3) }, label = { Text("Deg") },
                    singleLine = true, modifier = Modifier.width(68.dp), keyboardOptions = numKb
                )
                OutlinedTextField(
                    a.min, { a.min = it }, label = { Text("Min") }, singleLine = true,
                    modifier = Modifier.weight(1f), keyboardOptions = decKb
                )
            }
            CoordFormat.DMS -> {
                OutlinedTextField(
                    a.deg, { a.deg = it.filter(Char::isDigit).take(if (a.isLat) 2 else 3) }, label = { Text("Deg") },
                    singleLine = true, modifier = Modifier.width(64.dp), keyboardOptions = numKb
                )
                OutlinedTextField(
                    a.min, { a.min = it.filter(Char::isDigit).take(2) }, label = { Text("Min") },
                    singleLine = true, modifier = Modifier.width(56.dp), keyboardOptions = numKb
                )
                OutlinedTextField(
                    a.sec, { a.sec = it }, label = { Text("Sec") }, singleLine = true,
                    modifier = Modifier.weight(1f), keyboardOptions = decKb
                )
            }
        }
        FilterChip(selected = a.positive, onClick = { a.positive = true }, label = { Text(pos) })
        FilterChip(selected = !a.positive, onClick = { a.positive = false }, label = { Text(neg) })
    }
}
