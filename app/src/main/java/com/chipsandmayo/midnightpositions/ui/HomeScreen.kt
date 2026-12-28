package com.chipsandmayo.midnightpositions.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.chipsandmayo.midnightpositions.capture.AlarmReceiver
import com.chipsandmayo.midnightpositions.capture.AlarmScheduler
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.AppSettings
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.EntrySource
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.CountryLocator
import com.chipsandmayo.midnightpositions.sed.forAway
import com.chipsandmayo.midnightpositions.location.PositionCapture
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class PermStatus(
    val notifications: Boolean,
    val location: Boolean,
    val background: Boolean,
    val exactAlarm: Boolean,
    val battery: Boolean,
) {
    val requiredOk get() = notifications && location && background && exactAlarm
}

fun permStatus(ctx: Context): PermStatus {
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val pm = ctx.getSystemService(PowerManager::class.java)
    return PermStatus(
        notifications = Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS),
        location = has(Manifest.permission.ACCESS_FINE_LOCATION),
        background = Build.VERSION.SDK_INT < 29 || has(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
        exactAlarm = AlarmScheduler.canScheduleExact(ctx),
        battery = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true,
    )
}

/** Re-reads permission state whenever the screen comes back to the foreground. */
@Composable
fun rememberPermStatus(): PermStatus {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return remember(tick) { permStatus(ctx) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    entries: List<PositionEntry>,
    onOpenMap: (List<String>?) -> Unit,
    onEdit: (PositionEntry) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onOpenMonth: (YearMonth) -> Unit,
    onOpenSed: () -> Unit,
    onScan: (PositionEntry) -> Unit,
) {
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val perms = rememberPermStatus()
    var menu by remember { mutableStateOf(false) }
    var disclosure by remember { mutableStateOf<String?>(null) } // "fg" or "bg"
    val pending = entries.filter { it.isPending }
    val months = (entries.map { YearMonth.from(it.localDate) } + YearMonth.now()).distinct().sortedDescending()
    val byMonth = entries.groupBy { YearMonth.from(it.localDate) }

    val fgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        AlarmScheduler.scheduleNext(ctx)
    }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun captureNow() {
        if (!PositionCapture.hasLocationPermission(ctx)) {
            scope.launch { snackbar.showSnackbar("Allow location access first") }
            return
        }
        AlarmReceiver.startCapture(ctx.applicationContext, auto = false)
        scope.launch { snackbar.showSnackbar("Getting a GPS fix… you'll get a notification to confirm it") }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Midnight Positions") },
                actions = {
                    IconButton(onClick = onExport) { Icon(Icons.Default.DateRange, "Export PDF") }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Seafarers' tax days (SED)") }, onClick = { menu = false; onOpenSed() })
                        DropdownMenuItem(text = { Text("Import from scanned document") }, onClick = { menu = false; onImport() })
                        DropdownMenuItem(text = { Text("Export PDF") }, onClick = { menu = false; onExport() })
                        DropdownMenuItem(text = { Text("Show all positions on map") }, onClick = { menu = false; onOpenMap(null) })
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add position") }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { Box(Modifier.navigationBarsPadding()) { BannerAd() } },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!perms.requiredOk || !perms.battery) {
                item {
                    PermissionsCard(
                        perms,
                        onNotifications = {
                            if (Build.VERSION.SDK_INT >= 33) fgLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        },
                        onLocation = { disclosure = "fg" },
                        onBackground = { disclosure = "bg" },
                        onExact = {
                            if (Build.VERSION.SDK_INT >= 31) ctx.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
                            )
                        },
                        onBattery = { requestIgnoreBattery(ctx) },
                    )
                }
            }

            item { NextCaptureCard(onCaptureNow = { captureNow() }) }
            item { SedSummaryCard(entries, onOpenSed) }

            if (pending.isNotEmpty()) {
                item { SectionTitle("Awaiting your confirmation") }
                items(pending, key = { "p" + it.id }) { e ->
                    PendingCard(
                        e,
                        onConfirm = {
                            PositionRepository.confirm(ctx, e.id)
                            NotificationHelper.cancel(ctx, e)
                        },
                        onMap = { onOpenMap(listOf(e.id)) },
                        onEdit = { onEdit(e) },
                        onScan = { onScan(e) },
                    )
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Months", Modifier.weight(1f))
                    TextButton(onClick = onImport) { Text("Scan to import") }
                }
            }
            if (entries.isEmpty()) {
                item {
                    Text(
                        "No positions yet. Each midnight you'll get a notification asking you to confirm the GPS position. You can add a missed day with “Add position”, or import old positions by scanning a logbook page or PDF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(months, key = { it.toString() }) { ym ->
                MonthCard(ym, byMonth[ym].orEmpty(), onClick = { onOpenMonth(ym) })
            }
        }
    }

    disclosure?.let { kind ->
        LocationDisclosureDialog(
            background = kind == "bg",
            onDismiss = { disclosure = null },
            onContinue = {
                disclosure = null
                if (kind == "fg") {
                    fgLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                } else if (Build.VERSION.SDK_INT >= 29) {
                    bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SedSummaryCard(entries: List<PositionEntry>, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val started = remember(entries) { com.chipsandmayo.midnightpositions.sed.SedStore.start(ctx) != null }
    val sed = rememberSed(entries, 0)
    Card(onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Seafarers' tax days", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val c = sed?.result?.chain
            when {
                !started -> Text("Start tracking your SED days of absence ›", style = MaterialTheme.typography.titleMedium)
                sed == null -> Text("Calculating…")
                c == null -> Text(
                    if (sed.result.chainBrokenBy183) "No period running (UK visit over 183 days)" else "No days abroad yet",
                    style = MaterialTheme.typography.titleMedium
                )
                else -> {
                    Text(
                        if (c.countedDays >= 365) "✓ Eligible period: ${c.countedDays} days" else "${c.countedDays} of 365 days",
                        style = MaterialTheme.typography.titleMedium
                    )
                    LinearProgressIndicator(
                        progress = { (c.countedDays / 365f).coerceAtMost(1f) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    )
                    val balance = c.absentDays - c.ukDays
                    Text(
                        (if (c.awayNow) "Abroad" else "In the UK, day ${c.currentVisitDays} of 183") +
                            " · half-day balance ${if (balance >= 0) "+" else ""}$balance",
                        style = MaterialTheme.typography.bodySmall
                    )
                    val ended = com.chipsandmayo.midnightpositions.sed.SedText.latestEnded(sed.result, java.time.LocalDate.now(), 120)
                        ?.takeIf { it.key !in com.chipsandmayo.midnightpositions.sed.SedStore.dismissedEnds(ctx) }
                    if (ended != null) Text(
                        "⚠ A tax-days period ended on ${com.chipsandmayo.midnightpositions.sed.SedText.d(ended.endedOn!!)}. Tap for details.",
                        color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)
                    )
                    com.chipsandmayo.midnightpositions.sed.SedAdvice.forAway(
                        c, sed.result.end, com.chipsandmayo.midnightpositions.sed.SedStore.plannedReturn(ctx)
                    )?.takeIf { it.shortfall > 0 }?.let { aw ->
                        Text(
                            "⚠ Trip ${aw.shortfall} day(s) too short if you go home on ${com.chipsandmayo.midnightpositions.sed.SedText.d(aw.plannedReturn)}. Tap for details.",
                            color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    val a = com.chipsandmayo.midnightpositions.sed.SedAdvice.forHome(c, sed.result.end)
                    if (a != null && (a.warnHalf || a.warnVisit)) {
                        val n = if (a.warnVisit && a.visitCountdown < a.halfCountdown) a.visitCountdown else a.halfCountdown
                        Text(
                            when {
                                a.balance < 0 && !a.warnVisit -> "⚠ UK days are more than half – next trip must be at least ${a.nextTripMin} day(s). Tap for details."
                                n == 0 -> "⚠ Leave the UK today to stay on track. Tap for details."
                                n == 1 -> "⚠ Leave the UK within 1 day. Tap for details."
                                else -> "⚠ Leave the UK within $n days. Tap for details."
                            },
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Confirm-before-delete dialog shared by the month view. */
@Composable
fun DeleteEntryDialog(e: PositionEntry, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete position?") },
        text = { Text("${e.localDate.format(Fmt.dateLong)} ${e.time}\n${Coords.both(e.latitude, e.longitude)}") },
        confirmButton = {
            TextButton(onClick = {
                PositionRepository.delete(ctx, e.id)
                NotificationHelper.cancel(ctx, e)
                onDismiss()
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Short "At sea 12 · Spain 3" summary, counting each day once by its first entry. */
fun locationSummary(entries: List<PositionEntry>): String {
    val perDay = entries.groupBy { it.date }.values.map { day ->
        day.minByOrNull { it.time }!!.locationLabel.substringBefore(" – ").substringBefore(" (").trim().ifEmpty { "Unknown" }
    }
    return perDay.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        .joinToString(" · ") { "${it.key} ${it.value}" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthCard(ym: YearMonth, entries: List<PositionEntry>, onClick: () -> Unit) {
    val today = LocalDate.now()
    val days = if (ym == YearMonth.from(today)) today.dayOfMonth else ym.lengthOfMonth()
    val recorded = entries.map { it.date }.distinct().size
    val pending = entries.count { it.isPending }
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ym.format(Fmt.month), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (pending > 0) {
                    Text(
                        "$pending to confirm",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.shapes.small)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                "$recorded of $days days recorded",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { if (days == 0) 0f else (recorded.toFloat() / days).coerceAtMost(1f) },
                modifier = Modifier.fillMaxWidth()
            )
            val summary = locationSummary(entries)
            if (summary.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            ZoneCounts(entries, rememberUkZones(entries), Modifier.padding(top = 6.dp))
        }
    }
}

/** Days counted once each, by their first (midnight) position. */
fun dayZoneCounts(entries: List<PositionEntry>, zones: Map<String, CountryLocator.UkZone?>): Pair<Int, Int> {
    var outside = 0
    var inside = 0
    entries.groupBy { it.date }.values.forEach { day ->
        val first = day.filter { it.hasPosition }.minByOrNull { it.time } ?: return@forEach
        when (zones[first.id]?.inside) {
            true -> inside++
            false -> outside++
            null -> {}
        }
    }
    return outside to inside
}

@Composable
fun ZoneCounts(entries: List<PositionEntry>, zones: Map<String, CountryLocator.UkZone?>, modifier: Modifier = Modifier) {
    val (outside, inside) = dayZoneCounts(entries, zones)
    if (outside + inside == 0) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "● $outside outside UK 12 nm",
            color = zoneColor(CountryLocator.UkZone(false, null))!!,
            style = MaterialTheme.typography.labelLarge
        )
        Text(
            "● $inside inside",
            color = zoneColor(CountryLocator.UkZone(true, null))!!,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/** Opens the phone's battery-optimisation list, where the user can set the app to "Don't optimise". */
fun requestIgnoreBattery(ctx: Context) {
    try {
        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    } catch (e: Exception) {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier = modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun PermissionsCard(
    p: PermStatus,
    onNotifications: () -> Unit,
    onLocation: () -> Unit,
    onBackground: () -> Unit,
    onExact: () -> Unit,
    onBattery: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Set-up needed for automatic midnight positions",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            if (!p.notifications) PermRow("Notifications", "To ask you to confirm the position", onNotifications)
            if (!p.location) PermRow("Location", "To read the GPS position", onLocation)
            if (p.location && !p.background) PermRow("Location “Allow all the time”", "Needed to take the fix at midnight while the app is closed", onBackground)
            if (!p.location && !p.background) Text(
                "After allowing location, choose “Allow all the time” as well.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            if (!p.exactAlarm) PermRow("Alarms & reminders", "To wake up exactly at midnight", onExact)
            if (!p.battery) PermRow(
                "Battery optimisation",
                "Recommended: find Midnight Positions in the list and choose “Don't optimise”, so the phone doesn't delay the midnight fix",
                onBattery, "Open"
            )
        }
    }
}

@Composable
private fun PermRow(title: String, sub: String, onClick: () -> Unit, button: String = "Allow") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
        FilledTonalButton(onClick = onClick) { Text(button) }
    }
}

@Composable
private fun NextCaptureCard(onCaptureNow: () -> Unit) {
    val ctx = LocalContext.current
    val next = AppSettings.nextAlarm(ctx)
    Card {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Next automatic position", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (next > 0) Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).format(Fmt.dateTime) else "Not scheduled",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            OutlinedButton(onClick = onCaptureNow) {
                Icon(Icons.Default.LocationOn, null)
                Spacer(Modifier.width(6.dp))
                Text("Take now")
            }
        }
    }
}

@Composable
fun PendingCard(
    e: PositionEntry,
    onConfirm: () -> Unit,
    onMap: () -> Unit,
    onEdit: () -> Unit,
    onScan: () -> Unit,
) {
    val zone = rememberUkZone(e.latitude, e.longitude)
    var askDelete by remember { mutableStateOf(false) }
    if (askDelete) DeleteEntryDialog(e) { askDelete = false }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "${e.localDate.format(Fmt.dateLong)} · ${e.time} (UTC${e.utcOffset})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(6.dp))
            Text(
                Coords.both(e.latitude, e.longitude),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = zoneColor(zone) ?: MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(e.locationLabel, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            UkZoneBadge(zone, Modifier.padding(top = 4.dp))
            e.accuracyM?.let {
                Text("GPS accuracy ±${it.toInt()} m", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            if (e.notes.isNotBlank()) {
                Text(e.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (e.hasPosition) {
                    OutlinedButton(onClick = onMap, modifier = Modifier.weight(1f)) { Text("Check map") }
                }
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Text(if (e.hasPosition) "Enter manually" else "Enter position", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onScan, modifier = Modifier.weight(1f)) {
                    Text("Camera / image", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = { askDelete = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
            if (e.hasPosition) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Check, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Position is correct – confirm")
                }
            }
        }
    }
}

@Composable
fun EntryCard(e: PositionEntry, onMap: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val zone = rememberUkZone(e.latitude, e.longitude)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${e.localDate.format(Fmt.dateLong)} · ${e.time}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        Coords.both(e.latitude, e.longitude),
                        style = MaterialTheme.typography.bodyLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = zoneColor(zone) ?: Color.Unspecified
                    )
                    Text(e.locationLabel, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    UkZoneBadge(zone, Modifier.padding(top = 4.dp))
                    if (e.notes.isNotBlank()) {
                        Text(e.notes, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.source == EntrySource.MANUAL) {
                    AssistChip(onClick = {}, label = { Text("Manual") })
                } else {
                    AssistChip(onClick = {}, label = { Text("GPS") })
                }
                Spacer(Modifier.weight(1f))
                if (e.hasPosition) IconButton(onClick = onMap) { Icon(Icons.Default.Place, "Map") }
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Edit") }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete") }
            }
        }
    }
}
