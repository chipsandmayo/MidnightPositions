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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.scan.Hs205Parser
import com.chipsandmayo.midnightpositions.scan.TextScanner
import com.chipsandmayo.midnightpositions.sed.PastTrip
import com.chipsandmayo.midnightpositions.sed.SedStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

private class TripImportRow(left: LocalDate, returned: LocalDate?, val raw: String, include: Boolean) {
    var left by mutableStateOf(left)
    var returned by mutableStateOf(returned)
    var include by mutableStateOf(include)
    val valid: Boolean get() = returned?.isAfter(left) == true
}

/** Import trips (date left / date returned) from a filled-in HS205 working sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Hs205ImportScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember { mutableStateListOf<TripImportRow>() }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var recognised by remember { mutableStateOf<List<String>>(emptyList()) }
    var showText by remember { mutableStateOf(false) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var pick by remember { mutableStateOf<Pair<TripImportRow, Boolean>?>(null) } // row, isLeftDate

    fun process(read: suspend () -> List<String>) {
        busy = true
        status = "Reading working sheet…"
        scope.launch {
            val r = runCatching { read() }
            busy = false
            r.onSuccess { lines ->
                recognised = recognised + lines
                val existing = SedStore.pastTrips(ctx).map { it.left to it.returned }.toSet()
                val found = Hs205Parser.parse(lines)
                found.forEach { t ->
                    val dup = t.returned != null && (t.left to t.returned) in existing
                    rows.add(TripImportRow(t.left, t.returned, t.raw, include = t.returned != null && !dup))
                }
                status = when {
                    found.isEmpty() && lines.isEmpty() -> "No text found. Try a sharper, well-lit photo."
                    found.isEmpty() -> "Text was read but no dates were recognised. Tap “Show recognised text” to see what was read."
                    else -> "Found ${found.size} trip(s). Check the dates, then add them."
                }
            }.onFailure { status = "Couldn't read the file: ${it.message}" }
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
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) process {
            withContext(Dispatchers.IO) {
                ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readLines() }
            }
        }
    }

    val selected = rows.filter { it.include }
    val invalid = selected.count { !it.valid }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import HS205 working sheet") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        },
        bottomBar = {
            if (rows.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    if (invalid > 0) Text(
                        "$invalid selected trip(s) need a return date after the date left.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = !busy && selected.isNotEmpty() && invalid == 0,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val add = selected.map { PastTrip(it.left, it.returned!!) }
                            val current = SedStore.pastTrips(ctx)
                            val merged = (current + add).distinctBy { it.left to it.returned }
                            SedStore.setPastTrips(ctx, merged)
                            val earliest = add.minOf { it.left }
                            val start = SedStore.start(ctx)
                            val moved = start == null || earliest.isBefore(start)
                            if (moved) SedStore.setStart(ctx, earliest)
                            rows.removeAll(selected.toSet())
                            status = "Added ${add.size} trip(s) to your tax days." +
                                if (moved) " Counting now starts from ${earliest.format(Fmt.dateShort)}." else ""
                        }
                    ) { Text("Add ${selected.size} trip(s)") }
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
                    "Bring in trips from an HS205 working sheet you've already filled in: a photo of the paper form, a PDF (this app's own working-sheet PDF works too), or a spreadsheet saved as CSV. The app reads each “date you left the UK” and “date you returned”. Nothing is added until you press Add.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                            val dir = File(ctx.cacheDir, "scans").apply { mkdirs() }
                            val f = File(dir, "hs205_${System.currentTimeMillis()}.jpg")
                            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                            photoUri = uri
                            takePhoto.launch(uri)
                        }) { Text("Take photo") }
                        OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { pickImage.launch("image/*") }) {
                            Text("Image")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { pickPdf.launch(arrayOf("application/pdf")) }) {
                            Text("PDF")
                        }
                        OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                            pickCsv.launch(arrayOf("text/*", "text/csv", "application/csv", "text/comma-separated-values"))
                        }) { Text("CSV / text") }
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

            itemsIndexed(rows, key = { i, r -> "$i-${r.raw.hashCode()}" }) { _, r ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
                        Checkbox(checked = r.include, onCheckedChange = { r.include = it })
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Left", Modifier.width(64.dp), style = MaterialTheme.typography.labelLarge)
                                TextButton(onClick = { pick = r to true }, contentPadding = PaddingValues(0.dp)) {
                                    Text(r.left.format(Fmt.dateLong))
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Returned", Modifier.width(64.dp), style = MaterialTheme.typography.labelLarge)
                                TextButton(onClick = { pick = r to false }, contentPadding = PaddingValues(0.dp)) {
                                    Text(
                                        r.returned?.format(Fmt.dateLong) ?: "Set date",
                                        color = if (r.valid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            val ret = r.returned
                            if (ret != null && ret.isAfter(r.left)) {
                                Text("${ChronoUnit.DAYS.between(r.left, ret)} days abroad", fontWeight = FontWeight.Medium)
                            } else if (ret != null) {
                                Text("Return date must be after the date left", color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                "Read: ${r.raw}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { rows.remove(r) }) { Icon(Icons.Default.Delete, "Remove trip") }
                    }
                }
            }
            if (rows.isNotEmpty()) item {
                Text(
                    "Recorded midnight positions always take priority over imported trips for the same days.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    pick?.let { (r, isLeft) ->
        val initial = (if (isLeft) r.left else r.returned ?: r.left.plusDays(1))
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pick = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        val d = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        if (isLeft) r.left = d else r.returned = d
                        if (r.valid) r.include = true
                    }
                    pick = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pick = null }) { Text("Cancel") } }
        ) { DatePicker(state = state) }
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
