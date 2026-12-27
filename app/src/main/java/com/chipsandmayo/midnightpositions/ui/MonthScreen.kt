package com.chipsandmayo.midnightpositions.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.CountryLocator
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One calendar month: a day grid coloured by status, the selected day's positions, and the month's list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthScreen(
    month: YearMonth,
    selected: LocalDate?,
    allEntries: List<PositionEntry>,
    onBack: () -> Unit,
    onChange: (YearMonth, LocalDate?) -> Unit,
    onOpenMap: (List<String>) -> Unit,
    onEdit: (PositionEntry) -> Unit,
    onAdd: (AddRequest) -> Unit,
    onExport: (LocalDate, LocalDate) -> Unit,
    onScan: (PositionEntry) -> Unit,
) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    val entries = allEntries.filter { YearMonth.from(it.localDate) == month }
    val byDate = entries.groupBy { it.localDate }
    val day = selected?.takeIf { YearMonth.from(it) == month }
        ?: if (YearMonth.from(today) == month) today else (byDate.keys.maxOrNull() ?: month.atDay(1))
    val dayEntries = byDate[day].orEmpty().sortedBy { it.time }
    val zones = rememberUkZones(entries)
    var deleting by remember { mutableStateOf<PositionEntry?>(null) }
    var pickFor by remember { mutableStateOf<LocalDate?>(null) }

    val daysSoFar = when {
        month == YearMonth.from(today) -> today.dayOfMonth
        month.isAfter(YearMonth.from(today)) -> 0
        else -> month.lengthOfMonth()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(month.format(Fmt.month)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (entries.any { it.hasPosition }) {
                        IconButton(onClick = { onOpenMap(entries.map { it.id }) }) { Icon(Icons.Default.Place, "Month on map") }
                    }
                    IconButton(onClick = { onExport(month.atDay(1), month.atEndOfMonth()) }) {
                        Icon(Icons.Default.DateRange, "PDF of this month")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onChange(month.minusMonths(1), null) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month")
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${byDate.size} of $daysSoFar days recorded",
                            style = MaterialTheme.typography.titleSmall
                        )
                        val summary = locationSummary(entries)
                        if (summary.isNotEmpty()) Text(
                            summary, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        ZoneCounts(entries, zones, Modifier.padding(top = 2.dp))
                    }
                    IconButton(onClick = { onChange(month.plusMonths(1), null) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
            }

            item { CalendarGrid(month, byDate, zones, day, today) { onChange(month, it) } }
            item { Legend() }

            // ---- selected day ----
            item {
                Text(
                    day.format(Fmt.dayHeader),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (dayEntries.isEmpty()) {
                item {
                    Card {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(if (day.isAfter(today)) "Nothing recorded yet." else "No position recorded for this day.")
                            Spacer(Modifier.size(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { onAdd(AddRequest(date = day)) }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Enter position")
                                }
                                OutlinedButton(onClick = { pickFor = day }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Place, null); Spacer(Modifier.width(4.dp)); Text("Pick on map")
                                }
                            }
                        }
                    }
                }
            } else {
                items(dayEntries, key = { "d" + it.id }) { e ->
                    if (e.isPending) {
                        PendingCard(
                            e,
                            onConfirm = { PositionRepository.confirm(ctx, e.id); NotificationHelper.cancel(ctx, e) },
                            onMap = { onOpenMap(listOf(e.id)) },
                            onEdit = { onEdit(e) },
                            onScan = { onScan(e) },
                        )
                    } else {
                        EntryCard(e, onMap = { onOpenMap(listOf(e.id)) }, onEdit = { onEdit(e) }, onDelete = { deleting = e })
                    }
                }
                item {
                    OutlinedButton(onClick = { onAdd(AddRequest(date = day)) }) { Text("Add another position for this day") }
                }
            }

            // ---- whole month ----
            if (entries.isNotEmpty()) {
                item { SectionTitle("All positions in ${month.format(DateTimeFormatter.ofPattern("MMMM", Locale.UK))}") }
                items(entries.sortedWith(compareBy({ it.date }, { it.time })), key = { "m" + it.id }) { e ->
                    MonthRow(e, zones[e.id], selected = e.localDate == day) { onChange(month, e.localDate) }
                }
            }
        }
    }

    deleting?.let { DeleteEntryDialog(it) { deleting = null } }
    pickFor?.let { d ->
        MapPickerDialog(
            initialLat = null, initialLon = null,
            title = "Position for ${d.format(Fmt.dateShort)}",
            onDismiss = { pickFor = null },
            onPicked = { lat, lon -> pickFor = null; onAdd(AddRequest(date = d, lat = lat, lon = lon)) }
        )
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth,
    byDate: Map<LocalDate, List<PositionEntry>>,
    zones: Map<String, CountryLocator.UkZone?>,
    selected: LocalDate,
    today: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val shift = month.atDay(1).dayOfWeek.value - 1 // Monday first
    val length = month.lengthOfMonth()
    val weeks = (shift + length + 6) / 7
    val cs = MaterialTheme.colorScheme
    val red = zoneColor(CountryLocator.UkZone(true, null))!!
    val green = zoneColor(CountryLocator.UkZone(false, null))!!
    Column {
        Row {
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                Text(
                    it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant
                )
            }
        }
        for (w in 0 until weeks) {
            Row {
                for (c in 0 until 7) {
                    val dayNum = w * 7 + c - shift + 1
                    if (dayNum < 1 || dayNum > length) {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                        continue
                    }
                    val date = month.atDay(dayNum)
                    val list = byDate[date].orEmpty()
                    val pending = list.any { it.isPending }
                    val (bg, fg) = when {
                        pending -> cs.tertiaryContainer to cs.onTertiaryContainer
                        list.isNotEmpty() -> cs.primaryContainer to cs.onPrimaryContainer
                        else -> Color.Transparent to (if (date.isAfter(today)) cs.onSurface.copy(alpha = 0.35f) else cs.onSurface)
                    }
                    val missingPast = list.isEmpty() && !date.isAfter(today)
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(bg)
                            .then(
                                when {
                                    date == selected -> Modifier.border(2.dp, cs.primary, CircleShape)
                                    missingPast -> Modifier.border(1.dp, cs.outlineVariant, CircleShape)
                                    else -> Modifier
                                }
                            )
                            .clickable { onSelect(date) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "$dayNum", color = fg,
                                fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            val first = list.filter { it.hasPosition }.minByOrNull { it.time }
                            val inside = first?.let { zones[it.id]?.inside }
                            if (inside != null) {
                                Box(
                                    Modifier.size(7.dp).clip(CircleShape)
                                        .background(if (inside) red else green)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend() {
    val cs = MaterialTheme.colorScheme
    Column {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem(cs.primaryContainer, "Confirmed")
        LegendItem(cs.tertiaryContainer, "To confirm")
        LegendItem(Color.Transparent, "No record", border = true)
    }
    Row(
        Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(zoneColor(CountryLocator.UkZone(false, null))!!))
            Spacer(Modifier.width(4.dp))
            Text("Outside UK 12 nm", style = MaterialTheme.typography.labelSmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(zoneColor(CountryLocator.UkZone(true, null))!!))
            Spacer(Modifier.width(4.dp))
            Text("Inside UK 12 nm", style = MaterialTheme.typography.labelSmall)
        }
    }
    }
}

@Composable
private fun LegendItem(color: Color, text: String, border: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(12.dp).clip(CircleShape).background(color)
                .then(if (border) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape) else Modifier)
        )
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MonthRow(e: PositionEntry, zone: CountryLocator.UkZone?, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) cs.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            e.localDate.format(DateTimeFormatter.ofPattern("EEE dd", Locale.UK)),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(56.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                Coords.both(e.latitude, e.longitude), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                color = zoneColor(zone) ?: Color.Unspecified
            )
            Text(
                e.locationLabel, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (e.isPending) Text("to confirm", style = MaterialTheme.typography.labelSmall, color = cs.tertiary)
    }
}
