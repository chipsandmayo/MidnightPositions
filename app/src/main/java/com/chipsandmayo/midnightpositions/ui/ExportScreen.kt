package com.chipsandmayo.midnightpositions.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.pdf.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(onBack: () -> Unit, initialStart: LocalDate? = null, initialEnd: LocalDate? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStart?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        initialSelectedEndDateMillis = initialEnd?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
    )
    var status by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun toDate(ms: Long?): LocalDate? = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
    val start = toDate(state.selectedStartDateMillis)
    val end = toDate(state.selectedEndDateMillis) ?: start

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null || start == null || end == null) return@rememberLauncherForActivityResult
        busy = true
        status = "Creating PDF…"
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)!!.use { PdfExporter.export(ctx, start, end, it) }
                }
            }
            busy = false
            r.onSuccess { saved = uri; status = "PDF saved." }
                .onFailure { saved = null; status = "Couldn't create the PDF: ${it.message}" }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export PDF") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            DateRangePicker(
                state = state,
                modifier = Modifier.weight(1f),
                title = { Text("Select the period", modifier = Modifier.padding(start = 24.dp, top = 8.dp)) }
            )
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (start == null) "Tap a start date and an end date."
                        else "${start.format(Fmt.dateShort)} – ${end!!.format(Fmt.dateShort)}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "The PDF lists every day in the period (missing days are marked) and ends with a box for the Master's name, signature, date and ship's stamp. Name and vessel come from Settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            saved = null
                            createDoc.launch(PdfExporter.defaultFileName(start!!, end!!))
                        },
                        enabled = start != null && !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create PDF") }
                    status?.let { Text(it) }
                    saved?.let { uri ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    )
                                }.onFailure { status = "No PDF viewer installed." }
                            }) { Text("Open") }
                            FilledTonalButton(onClick = {
                                ctx.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).setType("application/pdf")
                                            .putExtra(Intent.EXTRA_STREAM, uri)
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                        "Share PDF"
                                    )
                                )
                            }) { Text("Share / email") }
                        }
                    }
                }
            }
        }
    }
}
