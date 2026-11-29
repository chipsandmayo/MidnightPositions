package com.chipsandmayo.midnightpositions.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.location.CountryLocator
import com.chipsandmayo.midnightpositions.location.CountryLocator.UkZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Red = inside the UK 12 nm territorial sea, green = outside. */
object ZoneColors {
    val RED_LIGHT = Color(0xFFC62828)
    val RED_DARK = Color(0xFFFF8A80)
    val GREEN_LIGHT = Color(0xFF2E7D32)
    val GREEN_DARK = Color(0xFF81C784)
    const val RED_ARGB = 0xFFC62828.toInt()
    const val GREEN_ARGB = 0xFF2E7D32.toInt()
}

@Composable
private fun isDark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun zoneColor(z: UkZone?): Color? = when {
    z == null -> null
    z.inside -> if (isDark()) ZoneColors.RED_DARK else ZoneColors.RED_LIGHT
    else -> if (isDark()) ZoneColors.GREEN_DARK else ZoneColors.GREEN_LIGHT
}

/** Works the zone out in the background (first use loads the border data) and caches it. */
@Composable
fun rememberUkZone(lat: Double?, lon: Double?): UkZone? {
    val ctx = LocalContext.current
    val z by produceState(CountryLocator.cachedUkZone(lat, lon), lat, lon) {
        value = if (lat == null || lon == null) null
        else withContext(Dispatchers.Default) { CountryLocator.ukZone(ctx, lat, lon) }
    }
    return z
}

/** Zones for many entries at once, keyed by entry id. */
@Composable
fun rememberUkZones(entries: List<PositionEntry>): Map<String, UkZone?> {
    val ctx = LocalContext.current
    val initial = entries.associate { it.id to CountryLocator.cachedUkZone(it.latitude, it.longitude) }
    val z by produceState(initial, entries) {
        value = withContext(Dispatchers.Default) { ukZonesFor(ctx, entries) }
    }
    return z
}

fun ukZonesFor(ctx: Context, entries: List<PositionEntry>): Map<String, UkZone?> =
    entries.associate { e ->
        e.id to (if (e.latitude != null && e.longitude != null) CountryLocator.ukZone(ctx, e.latitude, e.longitude) else null)
    }

fun zoneText(z: UkZone): String {
    val base = if (z.inside) "Inside UK 12 nm" else "Outside UK 12 nm"
    val d = z.distanceNm
    return when {
        d == null -> base
        d == 0.0 -> "$base (UK land)"
        else -> base + String.format(Locale.US, " · %.1f nm from UK coast", d) + if (z.nearLimit) " – close to the limit, check" else ""
    }
}

@Composable
fun UkZoneBadge(z: UkZone?, modifier: Modifier = Modifier) {
    val c = zoneColor(z) ?: return
    Text(
        zoneText(z!!),
        color = Color.White.takeIf { !isDark() } ?: Color.Black,
        fontWeight = FontWeight.Medium,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier
            .background(c, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}
