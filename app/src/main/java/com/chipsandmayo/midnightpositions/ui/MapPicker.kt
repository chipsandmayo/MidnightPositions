package com.chipsandmayo.midnightpositions.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.PositionCapture
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker

private fun normLon(lon: Double): Double {
    var l = lon
    while (l > 180) l -= 360
    while (l < -180) l += 360
    return l
}

/**
 * Full-screen map with a crosshair in the middle. Drag the map (or tap a spot) to put the
 * crosshair on the position, then "Use this position".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapPickerDialog(
    initialLat: Double?,
    initialLon: Double?,
    title: String,
    onDismiss: () -> Unit,
    onPicked: (Double, Double) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val start: GeoPoint? = remember {
        if (initialLat != null && initialLon != null) GeoPoint(initialLat, initialLon)
        else PositionRepository.all(ctx).firstOrNull { it.hasPosition }
            ?.let { GeoPoint(it.latitude!!, it.longitude!!) }
    }
    var center by remember { mutableStateOf(start ?: GeoPoint(20.0, 0.0)) }
    var locating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val mapView = remember {
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            minZoomLevel = 2.0
            controller.setZoom(if (start != null) 10.0 else 3.0)
            controller.setCenter(start ?: GeoPoint(20.0, 0.0))

            if (initialLat != null && initialLon != null) {
                val m = Marker(this)
                m.position = GeoPoint(initialLat, initialLon)
                m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                m.title = "Stored position"
                overlays.add(m)
            }
            val mv = this
            overlays.add(0, MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                    mv.controller.animateTo(p)
                    return true
                }

                override fun longPressHelper(p: GeoPoint): Boolean {
                    mv.controller.animateTo(p)
                    return true
                }
            }))
            addMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean {
                    center = GeoPoint(mv.mapCenter.latitude, normLon(mv.mapCenter.longitude))
                    return false
                }

                override fun onZoom(event: ZoomEvent?): Boolean {
                    center = GeoPoint(mv.mapCenter.latitude, normLon(mv.mapCenter.longitude))
                    return false
                }
            })
        }
    }
    DisposableEffect(mapView) {
        mapView.onResume()
        onDispose { mapView.onPause(); mapView.onDetach() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cancel") } }
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
                    Crosshair(Modifier.align(Alignment.Center).size(56.dp))
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter).padding(8.dp),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                    ) {
                        Text(
                            "Drag the map or tap a spot to put the cross on the position",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        // round so the zone isn't recalculated for every pixel of dragging
                        val zone = rememberUkZone(
                            Math.round(center.latitude * 1000) / 1000.0,
                            Math.round(center.longitude * 1000) / 1000.0
                        )
                        Text(
                            Coords.both(center.latitude, center.longitude),
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Monospace,
                            color = zoneColor(zone) ?: Color.Unspecified
                        )
                        UkZoneBadge(zone, Modifier.padding(vertical = 2.dp))
                        Text(
                            Coords.decimal(center.latitude, center.longitude),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        message?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                enabled = !locating,
                                onClick = {
                                    if (!PositionCapture.hasLocationPermission(ctx)) {
                                        message = "Allow location access to use your GPS"
                                        return@OutlinedButton
                                    }
                                    locating = true
                                    message = null
                                    scope.launch {
                                        val loc = PositionCapture.getLocation(ctx, 30_000)
                                        locating = false
                                        if (loc != null) {
                                            mapView.controller.setZoom(12.0)
                                            mapView.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
                                        } else message = "No GPS fix right now"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.LocationOn, null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (locating) "Locating…" else "My GPS")
                            }
                            Button(
                                onClick = { onPicked(center.latitude, center.longitude) },
                                modifier = Modifier.weight(1.4f)
                            ) { Text("Use this position") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Crosshair(modifier: Modifier) {
    val red = Color(0xFFD32F2F)
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2
        val gap = r * 0.3f
        listOf(Color.White to 7f, red to 3f).forEach { (col, w) ->
            drawCircle(col, radius = r * 0.55f, center = c, style = Stroke(w))
            drawLine(col, Offset(c.x - r, c.y), Offset(c.x - gap, c.y), w)
            drawLine(col, Offset(c.x + gap, c.y), Offset(c.x + r, c.y), w)
            drawLine(col, Offset(c.x, c.y - r), Offset(c.x, c.y - gap), w)
            drawLine(col, Offset(c.x, c.y + gap), Offset(c.x, c.y + r), w)
        }
        drawCircle(red, radius = 3f, center = c)
    }
}
