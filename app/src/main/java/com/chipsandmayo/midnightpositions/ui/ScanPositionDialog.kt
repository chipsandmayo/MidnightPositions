package com.chipsandmayo.midnightpositions.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.scan.PositionParser
import com.chipsandmayo.midnightpositions.scan.TextScanner
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToLong

private class Candidate(val lat: Double, val lon: Double, val raw: String)

/**
 * Reads a position from a camera photo, an image or a PDF (e.g. a survey log or the bridge's
 * position report) and hands it back. A line mentioning "midnight" is offered first.
 */
@Composable
fun ScanPositionDialog(onDismiss: () -> Unit, onFound: (Double, Double) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<Candidate>>(emptyList()) }
    var chosen by remember { mutableIntStateOf(0) }
    var photoUri by remember { mutableStateOf<Uri?>(null) }

    fun process(read: suspend () -> List<String>) {
        busy = true; message = null; found = emptyList()
        scope.launch {
            val r = runCatching { read() }
            busy = false
            r.onSuccess { rows ->
                val list = ArrayList<Candidate>()
                PositionParser.parse(rows).forEach { list.add(Candidate(it.lat, it.lon, it.raw)) }
                if (list.isEmpty()) {
                    // positions split oddly across lines: try every line, then the whole page
                    rows.forEach { line -> PositionParser.parseCoordinates(line)?.let { list.add(Candidate(it.first, it.second, line.trim())) } }
                    if (list.isEmpty()) PositionParser.parseCoordinates(rows.joinToString("  "))
                        ?.let { list.add(Candidate(it.first, it.second, "whole page")) }
                }
                val unique = list.distinctBy { (it.lat * 1e5).roundToLong() to (it.lon * 1e5).roundToLong() }
                    .sortedByDescending { it.raw.contains("midnight", ignoreCase = true) }
                found = unique
                chosen = 0
                message = when {
                    rows.isEmpty() -> "No text found. Try a sharper, well-lit photo."
                    unique.isEmpty() -> "Text was read but no position was recognised. Make sure N/S and E/W are in the picture, or enter it manually."
                    unique.size == 1 -> "Found 1 position."
                    else -> "Found ${unique.size} positions – choose the right one."
                }
            }.onFailure { message = "Couldn't read it: ${it.message}" }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Read position from a photo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Photograph the position on a screen, log or report, or pick an image or PDF. Works offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = {
                        val dir = File(ctx.cacheDir, "scans").apply { mkdirs() }
                        val f = File(dir, "pos_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
                        photoUri = uri
                        takePhoto.launch(uri)
                    }) { Text("Camera") }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { pickImage.launch("image/*") }) {
                        Text("Image")
                    }
                    OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = { pickPdf.launch(arrayOf("application/pdf")) }) {
                        Text("PDF")
                    }
                }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Reading…")
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                found.forEachIndexed { i, c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { chosen = i },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = chosen == i, onClick = { chosen = i })
                        Column {
                            Text(Coords.both(c.lat, c.lon), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                            Text(
                                c.raw, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = found.isNotEmpty() && !busy,
                onClick = { found.getOrNull(chosen)?.let { onFound(it.lat, it.lon) } }
            ) { Text("Use this position") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
