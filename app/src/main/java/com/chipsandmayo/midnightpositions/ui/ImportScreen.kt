package com.chipsandmayo.midnightpositions.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.EntrySource
import com.chipsandmayo.midnightpositions.data.EntryStatus
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.CountryLocator
import com.chipsandmayo.midnightpositions.scan.PositionParser
import com.chipsandmayo.midnightpositions.scan.TextScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.UUID

private class ImportRow(
    date: LocalDate?,
    val time: String,
    val offset: String?,
    lat: Double,
    lon: Double,
    val raw: String,
    include: Boolean,
) {
    var date by mutableStateOf(date)
    var lat by mutableStateOf(lat)
    var lon by mutableStateOf(lon)
    var include by mutableStateOf(include)
}

/** Photograph a logbook page (or pick an image / PDF), read the positions, review them, then import. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember { mutableStateListOf<ImportRow>() }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var recognised by remember { mutableStateOf<List<String>>(emptyList()) }
    var showText by remember { mutableStateOf(false) }
    var dateFor by remember { mutableStateOf<ImportRow?>(null) }
    var mapFor by remember { mutableStateOf<ImportRow?>(null) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    fun process(read: suspend () -> List<String>) {
        busy = true
        status = "Reading document…"
        scope.launch {
            val r = runCatching { read() }
            busy = false
            r.onSuccess { lines ->
                recognised = recognised + lines
                val existing = PositionRepository.all(ctx).map { it.date }.toSet()
                val found = PositionParser.parse(lines)
                found.forEach { p ->
                    rows.add(
                        ImportRow(
                            p.date, p.time ?: "00:00", p.offset, p.lat, p.lon, p.raw,
                            include = p.date != null && p.date.toString() !in existing
                        )
                    )
                }
                status = when {
                    found.isEmpty() && lines.isEmpty() -> "No text found. Try a sharper, well-lit photo."
                    found.isEmpty() -> "Text was read but no positions were recognised. Tap “Show recognised text” to see what was read."
                    else -> "Found ${found.size} position(s). Check them, then import."
                }
            }.onFailure { status = "Couldn't read the document: ${it.message}" }
        }
    }

    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photoUri
        if (ok && uri != null) process { TextScanner.rowsFromImage(ctx, uri) }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) process { TextScanner.rowsFromImage(ctx, uri) }
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) process { TextScanner.rowsFromPdf(ctx, uri) }
    }

    val selected = rows.filter { it.include }
    val missingDates = selected.count { it.date == null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import from document") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        },
        bottomBar = {
            if (rows.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (missingDates > 0) Text(
                        "$missingDates selected row(s) need a date.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = !busy && selected.isNotEmpty() && missingDates == 0,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            busy = true
                            status = "Importing…"
                            val toSave = selected.toList()
                            scope.launch {
                                val now = ZonedDateTime.now().format(Fmt.offset)
                                toSave.forEach { r ->
                                    val label = withContext(Dispatchers.IO) { CountryLocator.describe(ctx, r.lat, r.lon).label }
                                    PositionRepository.upsert(
                                        ctx, PositionEntry(
                                            id = UUID.randomUUID().toString(),
                                            date = r.date!!.toString(),
                                            time = r.time,
                                            utcOffset = r.offset ?: now,
                                            latitude = r.lat,
                                            longitude = r.lon,
                                            locationLabel = label,
                                            source = EntrySource.MANUAL,
                                            status = EntryStatus.CONFIRMED,
                                            notes = "Imported from scan",
                                        )
                                    )
                                }
                                rows.removeAll(toSave)
                                busy = false
                                status = "Imported ${toSave.size} position(s). They're now in their months."
                            }
                        }
                    ) { Text("Import ${selected.size} position(s)") }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    "Scan a logbook page, position report or an old PDF export. Each row needs a date and a position, e.g. “24 Nov 2026  12°34.5'N  045°12.3'E”. Works offline. Nothing is saved until you press Import.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        val dir = File(ctx.cacheDir, "scans").apply { mkdirs() }
                        val f = File(dir, "scan_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                        photoUri = uri
                        takePhoto.launch(uri)
                    }) { Text("Take photo") }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { pickImage.launch("image/*") }) {
                        Text("Image")
                    }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { pickPdf.launch(arrayOf("application/pdf")) }) {
                        Text("PDF")
                    }
                }
            }
            if (busy) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(status ?: "")
                }
            } else status?.let { item { Text(it) } }

            if (recognised.isNotEmpty()) item {
                TextButton(onClick = { showText = true }) { Text("Show recognised text") }
            }

            itemsIndexed(rows, key = { i, r -> "${i}_${r.raw.hashCode()}" }) { _, r ->
                val dup = r.date != null && PositionRepository.all(ctx).any { it.date == r.date.toString() }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
                        Checkbox(checked = r.include, onCheckedChange = { r.include = it })
                        Column(Modifier.weight(1f)) {
                            TextButton(onClick = { dateFor = r }, contentPadding = PaddingValues(0.dp)) {
                                Text(
                                    r.date?.format(Fmt.dateLong) ?: "Set date",
                                    color = if (r.date == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            val zone = rememberUkZone(r.lat, r.lon)
                            Text(
                                Coords.both(r.lat, r.lon),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodyLarge,
                                color = zoneColor(zone) ?: androidx.compose.ui.graphics.Color.Unspecified
                            )
                            UkZoneBadge(zone)
                            Text(
                                "${r.time}${r.offset?.let { " (UTC$it)" } ?: ""}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (dup) Text(
                                "A position for this date already exists – it would be added as an extra.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                "Read: ${r.raw}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column {
                            IconButton(onClick = { mapFor = r }) { Icon(Icons.Default.Edit, "Correct position on map") }
                            IconButton(onClick = { rows.remove(r) }) { Icon(Icons.Default.Delete, "Remove row") }
                        }
                    }
                }
            }
        }
    }

    dateFor?.let { r ->
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (r.date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { dateFor = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        r.date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        r.include = true
                    }
                    dateFor = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { dateFor = null }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
    }

    mapFor?.let { r ->
        MapPickerDialog(
            initialLat = r.lat, initialLon = r.lon,
            title = "Correct position",
            onDismiss = { mapFor = null },
            onPicked = { lat, lon -> r.lat = lat; r.lon = lon; mapFor = null }
        )
    }

    if (showText) {
        AlertDialog(
            onDismissRequest = { showText = false },
            title = { Text("Recognised text") },
            text = {
                LazyColumn {
                    itemsIndexed(recognised) { _, line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showText = false }) { Text("Close") } }
        )
    }
}
