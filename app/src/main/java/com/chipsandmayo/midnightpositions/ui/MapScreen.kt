package com.chipsandmayo.midnightpositions.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.chipsandmayo.midnightpositions.data.EntrySource
import com.chipsandmayo.midnightpositions.data.EntryStatus
import com.chipsandmayo.midnightpositions.location.CountryLocator
import com.chipsandmayo.midnightpositions.R
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.data.PositionRepository
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    entries: List<PositionEntry>,
    showAll: Boolean,
    onBack: () -> Unit,
    onEdit: (PositionEntry) -> Unit,
    onAddAt: (Double, Double) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var moving by remember { mutableStateOf<PositionEntry?>(null) }
    var addingOnMap by remember { mutableStateOf(false) }
    val points = entries.filter { it.hasPosition }.sortedWith(compareBy({ it.date }, { it.time }))
    val single = points.singleOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            showAll -> "All positions"
                            single != null -> single.localDate.format(Fmt.dateLong)
                            else -> "Map"
                        }
                    )
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (points.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("No coordinates stored for this day.")
                }
                return@Column
            }

            val zones = rememberUkZones(points)
            val mapView = remember(points, zones) { buildMap(ctx, points, zones) }
            DisposableEffect(mapView) {
                mapView.onResume()
                onDispose { mapView.onPause(); mapView.onDetach() }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                ) {
                    Text(
                        "Map tiles need internet – use “Open in maps app” for offline maps",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (single != null) {
                        Text("${single.time} (UTC${single.utcOffset})", style = MaterialTheme.typography.labelLarge)
                        Text(
                            Coords.both(single.latitude, single.longitude),
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = zoneColor(zones[single.id]) ?: Color.Unspecified
                        )
                        UkZoneBadge(zones[single.id], Modifier.padding(vertical = 4.dp))
                        Text(
                            Coords.decimal(single.latitude!!, single.longitude!!),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(single.locationLabel, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { openExternal(ctx, single) }, modifier = Modifier.weight(1f)) {
                                Text("Open in maps app")
                            }
                            OutlinedButton(onClick = { onEdit(single) }, modifier = Modifier.weight(1f)) {
                                Text(if (single.isPending) "Enter manually" else "Edit")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { moving = single }, modifier = Modifier.fillMaxWidth()) {
                            Text("Move position on map")
                        }
                        if (single.isPending) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    PositionRepository.confirm(ctx, single.id)
                                    NotificationHelper.cancel(ctx, single)
                                    onBack()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Position is correct – confirm") }
                        }
                    } else {
                        Text("${points.size} positions", style = MaterialTheme.typography.titleMedium)
                        ZoneCounts(points, zones)
                        Text(
                            "${points.first().localDate.format(Fmt.dateShort)} – ${points.last().localDate.format(Fmt.dateShort)}. Tap a marker for details.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { addingOnMap = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Add a position on the map")
                        }
                    }
                }
            }
        }
    }

    moving?.let { e ->
        MapPickerDialog(
            initialLat = e.latitude,
            initialLon = e.longitude,
            title = "Move position",
            onDismiss = { moving = null },
            onPicked = { lat, lon ->
                moving = null
                scope.launch {
                    val label = withContext(Dispatchers.IO) { CountryLocator.describe(ctx, lat, lon).label }
                    val updated = e.copy(
                        latitude = lat,
                        longitude = lon,
                        accuracyM = null,
                        locationLabel = label,
                        source = EntrySource.MANUAL,
                        status = EntryStatus.CONFIRMED,
                        notes = e.notes.takeUnless {
                            it.startsWith("No GPS fix") || it.startsWith("Location permission missing")
                        } ?: "",
                    )
                    PositionRepository.upsert(ctx, updated)
                    NotificationHelper.cancel(ctx, updated)
                }
            }
        )
    }
    if (addingOnMap) {
        MapPickerDialog(
            initialLat = null,
            initialLon = null,
            title = "Add position",
            onDismiss = { addingOnMap = false },
            onPicked = { lat, lon -> addingOnMap = false; onAddAt(lat, lon) }
        )
    }
}

private fun openExternal(ctx: android.content.Context, e: PositionEntry) {
    val lat = e.latitude ?: return
    val lon = e.longitude ?: return
    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(e.date + " " + e.time)})")
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (ex: Exception) {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=9/$lat/$lon")))
    }
}

private fun buildMap(
    ctx: android.content.Context,
    points: List<PositionEntry>,
    zones: Map<String, CountryLocator.UkZone?>,
): MapView {
    val basePin = ContextCompat.getDrawable(ctx, R.drawable.ic_map_pin)
    val map = MapView(ctx)
    map.setTileSource(TileSourceFactory.MAPNIK)
    map.setMultiTouchControls(true)
    map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
    map.minZoomLevel = 2.0

    val geo = points.map { GeoPoint(it.latitude!!, it.longitude!!) }
    if (geo.size > 1) {
        val line = Polyline(map)
        line.setPoints(geo)
        line.outlinePaint.color = android.graphics.Color.rgb(20, 69, 122)
        line.outlinePaint.strokeWidth = 5f
        map.overlays.add(line)
    }
    points.forEachIndexed { i, e ->
        val m = Marker(map)
        m.position = geo[i]
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        m.title = "${e.localDate.format(Fmt.dateShort)} ${e.time}"
        val z = zones[e.id]
        m.snippet = "${Coords.both(e.latitude, e.longitude)}<br>${e.locationLabel}" +
            (z?.let { "<br>" + zoneText(it) } ?: "")
        if (z != null && basePin != null) {
            m.icon = basePin.constantState?.newDrawable()?.mutate()?.apply {
                setTint(if (z.inside) ZoneColors.RED_ARGB else ZoneColors.GREEN_ARGB)
            }
        }
        map.overlays.add(m)
    }

    if (geo.size == 1) {
        map.controller.setZoom(9.0)
        map.controller.setCenter(geo[0])
    } else {
        val box = BoundingBox.fromGeoPoints(geo)
        if (box.latitudeSpan < 0.01 && box.longitudeSpanWithDateLine < 0.01) {
            map.controller.setZoom(10.0)
            map.controller.setCenter(geo.last())
        } else {
            map.controller.setZoom(4.0)
            map.controller.setCenter(box.centerWithDateLine)
            map.addOnFirstLayoutListener { _, _, _, _, _ -> map.zoomToBoundingBox(box.increaseByScale(1.3f), false) }
        }
    }
    return map
}
