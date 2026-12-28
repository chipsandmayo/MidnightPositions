package com.chipsandmayo.midnightpositions.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.pdf.SedPdf
import com.chipsandmayo.midnightpositions.sed.PastTrip
import com.chipsandmayo.midnightpositions.sed.SedCalculator
import com.chipsandmayo.midnightpositions.sed.SedAdvice
import com.chipsandmayo.midnightpositions.sed.SedText
import com.chipsandmayo.midnightpositions.sed.ChainEnd
import com.chipsandmayo.midnightpositions.sed.forAway
import com.chipsandmayo.midnightpositions.sed.HomeAdvice
import com.chipsandmayo.midnightpositions.sed.SedData
import com.chipsandmayo.midnightpositions.sed.SedResult
import com.chipsandmayo.midnightpositions.sed.SedStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale

class SedState(val result: SedResult, val input: SedData.Input)

/** Works out the SED result in the background; null while loading or when tracking isn't started. */
@Composable
fun rememberSed(entries: List<PositionEntry>, version: Int): SedState? {
    val ctx = LocalContext.current
    val s by produceState<SedState?>(null, entries, version) {
        val start = SedStore.start(ctx)
        value = if (start == null) null else withContext(Dispatchers.Default) {
            val input = SedData.build(ctx, entries, SedStore.pastTrips(ctx))
            val end = SedData.endDate(input)
            SedState(SedCalculator.compute(input.status, start, end, SedStore.unknownAsUk(ctx)), input)
        }
    }
    return s
}

private fun Long.toDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
private fun LocalDate.toMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun fmt(d: LocalDate) = d.format(Fmt.dateShort)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SedScreen(entries: List<PositionEntry>, onBack: () -> Unit, onImportHs205: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val start = remember(version) { SedStore.start(ctx) }
    val trips = remember(version) { SedStore.pastTrips(ctx) }
    val unknownAsUk = remember(version) { SedStore.unknownAsUk(ctx) }
    val sed = rememberSed(entries, version)
    var pickStart by remember { mutableStateOf(false) }
    var addTrip by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var pdfStatus by remember { mutableStateOf<String?>(null) }

    val createPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val st = sed ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    ctx.contentResolver.openOutputStream(uri)!!.use { SedPdf.export(ctx, st.result, trips, it) }
                }
            }
            pdfStatus = if (r.isSuccess) "Working sheet saved." else "Couldn't create the PDF: ${r.exceptionOrNull()?.message}"
            if (r.isSuccess) runCatching {
                ctx.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share working sheet"
                    )
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Seafarers' tax days") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (sed != null) IconButton(onClick = {
                        createPdf.launch("SED_working_sheet_${LocalDate.now()}.pdf")
                    }) { Icon(Icons.Default.Share, "Export working sheet PDF") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (start == null) {
                item { IntroCard(onStart = { pickStart = true }, onImport = onImportHs205) }
                return@LazyColumn
            }
            if (sed == null) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text("Calculating…")
                    }
                }
                return@LazyColumn
            }
            val r = sed.result
            pdfStatus?.let { item { Text(it) } }
            item { PeriodEndedCard(r) }
            item { Column { ChainCard(r) } }
            item { PeriodsCard(r) }
            item { HistoryCard(r) }
            item { TaxYearsCard(r) }
            item {
                SourcesCard(
                    sed, start, unknownAsUk,
                    onChangeStart = { pickStart = true },
                    onToggleUnknown = { SedStore.setUnknownAsUk(ctx, !it); version++ },
                    onStop = { confirmStop = true },
                )
            }
            item {
                PastTripsCard(
                    trips,
                    onAdd = { addTrip = true },
                    onImport = onImportHs205,
                    onDelete = { t -> SedStore.setPastTrips(ctx, trips - t); version++ },
                )
            }
            item { WorkingSheetCard(r) }
            item { RulesCard() }
        }
    }

    if (pickStart) {
        val initial = start ?: SedData.suggestedStart(entries, trips)
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.toMillis())
        DatePickerDialog(
            onDismissRequest = { pickStart = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { SedStore.setStart(ctx, it.toDate()); version++ }
                    pickStart = false
                }) { Text("Start from this date") }
            },
            dismissButton = { TextButton(onClick = { pickStart = false }) { Text("Cancel") } }
        ) {
            Column {
                Text(
                    "Track from (usually the day you first left the UK in the period you want to count):",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)
                )
                DatePicker(state = state)
            }
        }
    }

    if (addTrip) {
        AddTripDialog(
            onDismiss = { addTrip = false },
            onAdd = { t ->
                SedStore.setPastTrips(ctx, trips + t)
                if (start == null || t.left.isBefore(start)) SedStore.setStart(ctx, t.left)
                addTrip = false; version++
            }
        )
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop tracking?") },
            text = { Text("The tracker is switched off. Your positions and past trips are kept, so you can start again at any time.") },
            confirmButton = {
                TextButton(onClick = { SedStore.setStart(ctx, null); confirmStop = false; version++ }) { Text("Stop") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun IntroCard(onStart: () -> Unit, onImport: () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Seafarers' Earnings Deduction tracker", style = MaterialTheme.typography.titleMedium)
            Text(
                "Counts your days of absence from the UK the way HMRC's HS205 working sheet does. A day counts as abroad when your midnight position is outside the UK 12 nm limit (green). Trips join into one period as long as no UK visit is longer than 183 days and UK days are never more than half of all days. A period of 365 days or more is an eligible period.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "Pick the date to start counting from. You can add trips from before you installed the app afterwards.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) { Text("Start tracking") }
            OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Import an HS205 working sheet") }
        }
    }
}

@Composable
private fun ChainCard(r: SedResult) {
    val green = zoneColor(com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone(false, null))!!
    val red = zoneColor(com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone(true, null))!!
    val c = r.chain
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (r.chainBrokenBy183 || c == null) {
                Text("No period running", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (r.chainBrokenBy183) "You've been in the UK for more than 183 days in a row, so the chain is broken. A new one starts the next time you leave."
                    else "No days abroad recorded yet. The count starts with your first midnight outside the UK 12 nm limit.",
                    style = MaterialTheme.typography.bodyMedium
                )
                return@Column
            }
            val reached = c.countedDays >= SedCalculator.TARGET
            Text(
                if (reached) "✓ Eligible period reached" else "Building an eligible period",
                style = MaterialTheme.typography.titleMedium,
                color = if (reached) green else MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "${c.countedDays} of 365 days since ${fmt(c.start)}",
                style = MaterialTheme.typography.headlineSmall
            )
            LinearProgressIndicator(
                progress = { (c.countedDays / 365f).coerceAtMost(1f) },
                modifier = Modifier.fillMaxWidth()
            )
            val pct = if (c.totalDays == 0) 0 else (c.absentDays * 100 / c.totalDays)
            Text("Abroad ${c.absentDays} · UK ${c.ukDays} · $pct% abroad", style = MaterialTheme.typography.bodyMedium)
            val balance = c.absentDays - c.ukDays
            Text(
                "Half-day balance: ${if (balance >= 0) "+" else ""}$balance ${if (kotlin.math.abs(balance) == 1) "day" else "days"}",
                color = if (balance >= 0) green else red,
                fontWeight = FontWeight.Medium
            )
            HorizontalDivider()
            if (c.awayNow) {
                val since = c.awaySince!!
                Text("Abroad since ${fmt(since)} (${ChronoUnit.DAYS.between(since, r.end.plusDays(1))} days)")
                if (c.moreDaysNeeded > 0) Text(
                    "Stay abroad at least ${c.moreDaysNeeded} more day(s) on this trip to pass the half-day test.",
                    color = red
                )
                c.reaches365On?.let { Text("Reaches 365 days on ${fmt(it)} if you stay abroad until then.") }
                HorizontalDivider()
                PlannedReturnSection(c, r.end)
            } else if (c.homeSince != null) {
                val a = SedAdvice.forHome(c, r.end)
                Text("In the UK since ${fmt(c.homeSince)}: day ${c.currentVisitDays} of max 183")
                LinearProgressIndicator(
                    progress = { (c.currentVisitDays / 183f).coerceAtMost(1f) },
                    color = if (a != null && a.warnVisit) red else green,
                    modifier = Modifier.fillMaxWidth()
                )
                if (a != null && !a.warnHalf) {
                    Text(
                        "You can spend ${nights(a.halfDaysLeft)} more at home before your UK days outnumber your days abroad. " +
                            "Be outside the UK 12 nm limit by ${deadlineLabel(a.halfDeadline)}."
                    )
                }
                if (a != null) Text(
                    "183-day limit: be outside the UK by ${deadlineLabel(a.visitDeadline)} at the latest.",
                    color = if (a.warnVisit) red else MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
    val advice = c?.let { SedAdvice.forHome(it, r.end) }
    if (!r.chainBrokenBy183 && c != null && advice != null && (advice.warnHalf || advice.warnVisit)) {
        Spacer(Modifier.height(12.dp))
        LeaveWarningCard(c, advice)
    }
}

/** Stays on screen after a period ends, until dismissed. */
@Composable
private fun PeriodEndedCard(r: SedResult) {
    val ctx = LocalContext.current
    val e = remember(r) { SedText.latestEnded(r, LocalDate.now(), 120) } ?: return
    var dismissed by remember(e.key) { mutableStateOf(e.key in SedStore.dismissedEnds(ctx)) }
    if (dismissed) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        val fg = MaterialTheme.colorScheme.onErrorContainer
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("⚠ " + SedText.endedTitle(e), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg)
            Text(SedText.endedText(e), color = fg)
            Text(
                "This is about the days test only. It doesn't decide your claim. Earlier periods that reached 365 days still count.",
                style = MaterialTheme.typography.bodySmall, color = fg
            )
            TextButton(onClick = { SedStore.addDismissedEnd(ctx, e.key); dismissed = true }) { Text("Got it", color = fg) }
        }
    }
}

/** Every period so far and how it ended. */
@Composable
private fun HistoryCard(r: SedResult) {
    if (r.history.isEmpty()) return
    val green = zoneColor(com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone(false, null))!!
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Period history")
            r.history.asReversed().forEach { h ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${fmt(h.start)} – ${if (h.end == ChainEnd.RUNNING) "now" else fmt(h.lastReturn.minusDays(1))}",
                            fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
                        )
                        if (h.eligible) Text("✓ eligible", color = green, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(
                        "${SedText.days(h.countedDays)} counted · ${SedText.endReason(h)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (h.end == ChainEnd.RUNNING) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

/** While abroad: enter the planned date home to find out in time if the trip is too short. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlannedReturnSection(c: com.chipsandmayo.midnightpositions.sed.ChainStatus, end: LocalDate) {
    val ctx = LocalContext.current
    val green = zoneColor(com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone(false, null))!!
    val red = zoneColor(com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone(true, null))!!
    var planned by remember { mutableStateOf(SedStore.plannedReturn(ctx)?.takeIf { it.isAfter(end) }) }
    var pick by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            planned?.let { "Planned date home: ${fmt(it)}" } ?: "Planned date home: not set",
            modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium
        )
        TextButton(onClick = { pick = true }) { Text(if (planned == null) "Set" else "Change") }
        if (planned != null) TextButton(onClick = { planned = null; SedStore.setPlannedReturn(ctx, null) }) { Text("Clear") }
    }
    val a = SedAdvice.forAway(c, end, planned)
    when {
        planned == null -> Text(
            "Add the date you expect to be back in the UK and the app will warn you if this trip is too short to keep your period.",
            style = MaterialTheme.typography.bodySmall
        )
        a != null && a.shortfall > 0 -> {
            Text(
                "⚠ If you go home on ${fmt(a.plannedReturn)}, this trip is ${SedText.days(a.shortfall)} too short. Your UK days would be more than half and this period would end.",
                color = red, fontWeight = FontWeight.SemiBold
            )
            Text("Go home on ${fmt(a.earliestSafeReturn)} or later to keep it.", color = red)
        }
        a != null -> Text(
            "✓ Going home on ${fmt(a.plannedReturn)} keeps this period on track: ${a.countedAtReturn} of 365 days counted by then" +
                if (a.reachesTarget) ", which makes it an eligible period." else ".",
            color = green
        )
    }
    if (pick) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (planned ?: end.plusDays(14)).toMillis()
        )
        DatePickerDialog(
            onDismissRequest = { pick = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        val d = it.toDate()
                        planned = d; SedStore.setPlannedReturn(ctx, d)
                    }
                    pick = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pick = false }) { Text("Cancel") } }
        ) {
            Column {
                Text(
                    "The first day you'll be back in the UK (your first midnight in the UK).",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)
                )
                DatePicker(state = state)
            }
        }
    }
}

private fun nights(n: Int) = if (n == 1) "1 night" else "$n nights"
private fun daysTxt(n: Int) = if (n == 1) "1 day" else "$n days"

/** "midnight tonight" / "midnight tomorrow (Thu 17 Dec)" / "midnight at the end of Fri 18 Dec" */
fun deadlineLabel(d: LocalDate, today: LocalDate = LocalDate.now()): String {
    val day = d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK))
    return when {
        !d.isAfter(today) -> "midnight tonight"
        d == today.plusDays(1) -> "midnight tomorrow ($day)"
        else -> "midnight at the end of $day"
    }
}

/** Big, plain-language countdown shown when it's time to leave the UK. */
@Composable
private fun LeaveWarningCard(c: com.chipsandmayo.midnightpositions.sed.ChainStatus, a: HomeAdvice) {
    val red = zoneColor(com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone(true, null))!!
    val urgent = a.balance < 0 || a.halfCountdown <= 1 || (a.warnVisit && a.visitCountdown <= 3)
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        val fg = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (a.warnVisit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CountdownBadge(a.visitCountdown, red)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (a.visitCountdown == 0) "Leave the UK today – 183-day limit" else "Leave the UK within ${daysTxt(a.visitCountdown)} – 183-day limit",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg
                    )
                }
                Text(
                    "You've been in the UK for ${daysTxt(c.currentVisitDays)} in a row. If a visit lasts more than 183 days, your period ends completely and the count starts again from zero. Be outside the UK 12 nm limit by ${deadlineLabel(a.visitDeadline)}.",
                    color = fg
                )
            }
            if (!a.warnHalf) return@Column
            if (a.warnVisit) HorizontalDivider()
            if (a.balance >= 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CountdownBadge(a.halfCountdown, red)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (a.halfCountdown == 0) "Leave the UK today" else "Leave the UK within ${daysTxt(a.halfCountdown)}",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg
                    )
                }
                Text(
                    "Be outside the UK 12 nm limit by ${deadlineLabel(a.halfDeadline)} to keep this period on track.",
                    color = fg, fontWeight = FontWeight.Medium
                )
                Text(
                    "Why: HMRC's half-day rule says your days in the UK must never be more than your days abroad. " +
                        "You have ${daysTxt(c.absentDays)} abroad and ${daysTxt(c.ukDays)} in the UK, so you can spend " +
                        (if (a.halfDaysLeft == 0) "no more nights" else "only ${nights(a.halfDaysLeft)}") + " at home.",
                    color = fg
                )
                Text(
                    "If you stay longer you don't lose the period straight away, but your next trip must then be one day longer for every extra night at home. If that trip is too short, this period ends and a new count starts from your next trip.",
                    color = fg, style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text("⚠ Your UK days are now more than half", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = fg)
                Text(
                    "You have ${daysTxt(c.ukDays)} in the UK and ${daysTxt(c.absentDays)} abroad. To keep this period, your next trip must last at least ${daysTxt(a.nextTripMin)}, plus one more day for every further night at home.",
                    color = fg, fontWeight = FontWeight.Medium
                )
                Text(
                    "If your next trip is shorter, this period ends before this visit and a new count starts from your next trip.",
                    color = fg, style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun CountdownBadge(n: Int, color: Color) {
    Box(
        Modifier.width(52.dp).height(52.dp)
            .background(color, androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text("$n", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PeriodsCard(r: SedResult) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("Eligible periods (365+ days)")
            if (r.periods.isEmpty()) Text("None yet.", style = MaterialTheme.typography.bodyMedium)
            r.periods.forEach {
                Text("${fmt(it.start)} – ${fmt(it.lastDay)} · ${it.days} days", style = MaterialTheme.typography.bodyLarge)
            }
            Text(
                "Earnings from these periods are what the deduction applies to (see HMRC helpsheet HS205, box 11).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TaxYearsCard(r: SedResult) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("By tax year (6 April – 5 April)")
            r.taxYears.asReversed().forEach { y ->
                Column {
                    Text("${y.label}  (${y.daysTracked} days tracked)", fontWeight = FontWeight.Medium)
                    Text(
                        "Abroad ${y.absent} · UK ${y.uk} · in eligible period ${y.inEligiblePeriod}" +
                            if (y.unknown > 0) " · ${y.unknown} with no record" else "",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun SourcesCard(
    s: SedState,
    start: LocalDate,
    unknownAsUk: Boolean,
    onChangeStart: () -> Unit,
    onToggleUnknown: (Boolean) -> Unit,
    onStop: () -> Unit,
) {
    val ctx = LocalContext.current
    var remind by remember { mutableStateOf(SedStore.reminders(ctx)) }
    val r = s.result
    val inRange = { d: LocalDate -> !d.isBefore(r.start) && !d.isAfter(r.end) }
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("Data")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Counting from ${fmt(start)} to ${fmt(r.end)}", Modifier.weight(1f))
                TextButton(onClick = onChangeStart) { Text("Change") }
            }
            Text("Days from midnight positions: ${s.input.fromPositions.count(inRange)}", style = MaterialTheme.typography.bodySmall)
            Text("Days from past trips: ${s.input.fromTrips.count(inRange)}", style = MaterialTheme.typography.bodySmall)
            Text(
                "Days with no record: ${r.unknownDays}",
                style = MaterialTheme.typography.bodySmall,
                color = if (r.unknownDays > 0) MaterialTheme.colorScheme.error else Color.Unspecified
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Count days with no record as UK days")
                    Text(
                        if (unknownAsUk) "Cautious – a gap never counts as abroad."
                        else "A gap counts as abroad only when the days either side are abroad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = unknownAsUk, onCheckedChange = { onToggleUnknown(unknownAsUk) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Warn me when it's time to leave the UK")
                    Text(
                        "A notification each day from 5 days before the half-day limit, and in the last 14 days before 183 days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = remind, onCheckedChange = { remind = it; SedStore.setReminders(ctx, it) })
            }
            TextButton(onClick = onStop) { Text("Stop tracking") }
        }
    }
}

@Composable
private fun PastTripsCard(trips: List<PastTrip>, onAdd: () -> Unit, onImport: () -> Unit, onDelete: (PastTrip) -> Unit) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("Past trips (entered by hand)")
            Text(
                "For time abroad before the app was recording. Recorded midnight positions always take priority.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            trips.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Left ${fmt(t.left)} → back ${fmt(t.returned)} · ${t.days} days", Modifier.weight(1f))
                    IconButton(onClick = { onDelete(t) }) { Icon(Icons.Default.Delete, "Delete trip") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onAdd) { Text("Add a past trip") }
                OutlinedButton(onClick = onImport) { Text("Import HS205") }
            }
        }
    }
}

@Composable
private fun WorkingSheetCard(r: SedResult) {
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("HS205 working sheet")
            Text(
                "A left UK · B back · C days out · D UK days before the trip · E running total · F = E ÷ 2 · G running UK days · H is G greater than F?",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (r.tables.isEmpty()) Text("No trips yet.")
            val scroll = rememberScrollState()
            Box(Modifier.horizontalScroll(scroll)) {
                Column {
                    val head = String.format(Locale.UK, "%-11s %-11s %4s %4s %5s %6s %4s %3s", "A", "B", "C", "D", "E", "F", "G", "H")
                    Text(head, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    r.tables.forEachIndexed { ti, table ->
                        if (ti > 0) Text(
                            "— UK visit over 183 days: new table —",
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        table.forEach { w ->
                            val line = String.format(
                                Locale.UK, "%-11s %-11s %4d %4s %5d %6s %4s %3s",
                                fmt(w.trip.leave),
                                if (w.trip.ongoing) "(away)" else fmt(w.trip.ret),
                                w.trip.days,
                                w.ukDaysBefore?.toString() ?: "",
                                w.runningTotal,
                                if (w.failsHalfTest == null) "" else String.format(Locale.UK, "%.1f", w.half),
                                if (w.failsHalfTest == null) "" else w.runningUk.toString(),
                                when (w.failsHalfTest) { null -> ""; true -> "Yes"; false -> "No" },
                            )
                            Text(
                                line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall,
                                color = if (w.failsHalfTest == true) MaterialTheme.colorScheme.error else Color.Unspecified
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RulesCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionTitle("How this is worked out")
            listOf(
                "A day counts as abroad when you're outside the UK 12 nm limit at midnight at the end of that day. A position taken at 00:00 decides the day that has just ended.",
                "Trips join into one period as long as no UK visit between them is longer than 183 days.",
                "After each trip, UK days so far must be no more than half of all days (HS205 column H). If that fails, the period ends before that visit and counting restarts from the next trip.",
                "Every period of 365 days or more is an eligible period. Overlapping periods are combined.",
                "The UK 12 nm check is approximate and measured from a simplified coastline. Check days close to the limit, keep your discharge book and ship's logs as evidence, and ask HMRC or a tax adviser if you're unsure.",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddTripDialog(onDismiss: () -> Unit, onAdd: (PastTrip) -> Unit) {
    val state = rememberDateRangePickerState()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                DateRangePicker(
                    state = state,
                    modifier = Modifier.weight(1f),
                    title = {
                        Text(
                            "Select the date you left the UK, then the date you got back",
                            modifier = Modifier.padding(start = 24.dp, end = 16.dp, top = 16.dp)
                        )
                    }
                )
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(
                        enabled = state.selectedStartDateMillis != null && state.selectedEndDateMillis != null,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val a = state.selectedStartDateMillis!!.toDate()
                            val b = state.selectedEndDateMillis!!.toDate()
                            if (b.isAfter(a)) onAdd(PastTrip(a, b))
                        }
                    ) { Text("Add trip") }
                }
            }
        }
    }
}
