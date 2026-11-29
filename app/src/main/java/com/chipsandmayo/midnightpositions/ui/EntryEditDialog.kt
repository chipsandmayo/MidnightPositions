package com.chipsandmayo.midnightpositions.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.EntrySource
import com.chipsandmayo.midnightpositions.data.EntryStatus
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.CountryLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** Add a new position or correct an existing one. Saving always marks it as confirmed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditDialog(
    initial: PositionEntry?,
    onDismiss: () -> Unit,
    onSaved: (PositionEntry) -> Unit,
    prefillLat: Double? = null,
    prefillLon: Double? = null,
    prefillDate: LocalDate? = null,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val latP = (initial?.latitude ?: prefillLat)?.let { Coords.split(it) }
    val lonP = (initial?.longitude ?: prefillLon)?.let { Coords.split(it) }
    fun minStr(m: Double) = String.format(Locale.US, "%.3f", m)

    var date by remember { mutableStateOf(initial?.localDate ?: prefillDate ?: LocalDate.now()) }
    var time by remember { mutableStateOf(initial?.time ?: "00:00") }
    var offset by remember { mutableStateOf(initial?.utcOffset ?: ZonedDateTime.now().format(Fmt.offset)) }
    var latDeg by remember { mutableStateOf(latP?.deg?.toString() ?: "") }
    var latMin by remember { mutableStateOf(latP?.let { minStr(it.min) } ?: "") }
    var north by remember { mutableStateOf(latP?.positive ?: true) }
    var lonDeg by remember { mutableStateOf(lonP?.deg?.toString() ?: "") }
    var lonMin by remember { mutableStateOf(lonP?.let { minStr(it.min) } ?: "") }
    var east by remember { mutableStateOf(lonP?.positive ?: true) }
    var label by remember { mutableStateOf(initial?.locationLabel ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickOnMap by remember { mutableStateOf(false) }

    fun currentLatLon(): Pair<Double, Double>? {
        val ld = latDeg.trim().toIntOrNull() ?: return null
        val lm = latMin.trim().replace(',', '.').ifEmpty { "0" }.toDoubleOrNull() ?: return null
        val od = lonDeg.trim().toIntOrNull() ?: return null
        val om = lonMin.trim().replace(',', '.').ifEmpty { "0" }.toDoubleOrNull() ?: return null
        return Coords.toDecimal(ld, lm, north) to Coords.toDecimal(od, om, east)
    }

    fun save() {
        error = null
        val ld = latDeg.trim().toIntOrNull()
        val lm = latMin.trim().replace(',', '.').ifEmpty { "0" }.toDoubleOrNull()
        val od = lonDeg.trim().toIntOrNull()
        val om = lonMin.trim().replace(',', '.').ifEmpty { "0" }.toDoubleOrNull()
        if (ld == null || lm == null || ld !in 0..90 || lm < 0 || lm >= 60 || (ld == 90 && lm > 0)) {
            error = "Latitude must be 0–90° and minutes 0–59.999"; return
        }
        if (od == null || om == null || od !in 0..180 || om < 0 || om >= 60 || (od == 180 && om > 0)) {
            error = "Longitude must be 0–180° and minutes 0–59.999"; return
        }
        val tm = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$").find(time.trim())
        if (tm == null) { error = "Time must be HH:mm, e.g. 00:00"; return }
        val t = String.format(Locale.US, "%02d:%s", tm.groupValues[1].toInt(), tm.groupValues[2])
        val off = runCatching { ZoneOffset.of(offset.trim()).let { if (it == ZoneOffset.UTC) "+00:00" else it.id } }.getOrNull()
        if (off == null) { error = "UTC offset must look like +04:00 or -05:00"; return }

        val lat = Coords.toDecimal(ld, lm, north)
        val lon = Coords.toDecimal(od, om, east)
        val oldLat = initial?.latitude
        val oldLon = initial?.longitude
        val coordsChanged = oldLat == null || oldLon == null ||
            abs(oldLat - lat) > 1e-6 || abs(oldLon - lon) > 1e-6
        val labelEdited = label.trim() != (initial?.locationLabel ?: "")

        saving = true
        scope.launch {
            val finalLabel = if (label.isBlank() || (coordsChanged && !labelEdited)) {
                withContext(Dispatchers.IO) { CountryLocator.describe(ctx, lat, lon).label }
            } else label.trim()
            val base = initial ?: PositionEntry(
                id = UUID.randomUUID().toString(), date = date.toString(), time = t,
                utcOffset = off, latitude = null, longitude = null
            )
            val e = base.copy(
                date = date.toString(),
                time = t,
                utcOffset = off,
                latitude = lat,
                longitude = lon,
                accuracyM = if (coordsChanged) null else base.accuracyM,
                locationLabel = finalLabel,
                source = if (coordsChanged) EntrySource.MANUAL else base.source,
                status = EntryStatus.CONFIRMED,
                notes = notes.trim().let {
                    if (it.startsWith("No GPS fix") || it.startsWith("Location permission missing")) "" else it
                },
            )
            PositionRepository.upsert(ctx, e)
            NotificationHelper.cancel(ctx, e)
            saving = false
            onSaved(e)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add position" else "Edit position") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.DateRange, null)
                    Text("  " + date.format(Fmt.dateLong))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        time, { time = it }, label = { Text("Ship's time") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        offset, { offset = it }, label = { Text("UTC offset") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Latitude", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        latDeg, { latDeg = it.filter(Char::isDigit).take(2) }, label = { Text("Deg") },
                        singleLine = true, modifier = Modifier.width(72.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        latMin, { latMin = it }, label = { Text("Min") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    FilterChip(selected = north, onClick = { north = true }, label = { Text("N") })
                    FilterChip(selected = !north, onClick = { north = false }, label = { Text("S") })
                }

                Text("Longitude", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        lonDeg, { lonDeg = it.filter(Char::isDigit).take(3) }, label = { Text("Deg") },
                        singleLine = true, modifier = Modifier.width(72.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        lonMin, { lonMin = it }, label = { Text("Min") },
                        singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    FilterChip(selected = east, onClick = { east = true }, label = { Text("E") })
                    FilterChip(selected = !east, onClick = { east = false }, label = { Text("W") })
                }
                OutlinedButton(onClick = { pickOnMap = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Place, null)
                    Text("  Pick on map")
                }

                OutlinedTextField(
                    label, { label = it },
                    label = { Text("Location (at sea / country)") },
                    placeholder = { Text("Detected automatically") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = { label = "" }) { Icon(Icons.Default.Refresh, "Detect again on save") }
                    }
                )
                OutlinedTextField(
                    notes, { notes = it }, label = { Text("Notes (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = { save() }, enabled = !saving) { Text(if (saving) "Saving…" else "Save & confirm") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (pickOnMap) {
        val cur = currentLatLon()
        MapPickerDialog(
            initialLat = cur?.first,
            initialLon = cur?.second,
            title = "Pick position",
            onDismiss = { pickOnMap = false },
            onPicked = { lat, lon ->
                val a = Coords.split(lat)
                val o = Coords.split(lon)
                latDeg = a.deg.toString(); latMin = minStr(a.min); north = a.positive
                lonDeg = o.deg.toString(); lonMin = minStr(o.min); east = o.positive
                label = "" // re-detect at sea / country on save
                pickOnMap = false
            }
        )
    }

    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = state)
        }
    }
}
