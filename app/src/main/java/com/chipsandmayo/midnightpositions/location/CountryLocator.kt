package com.chipsandmayo.midnightpositions.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.util.JsonReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Works out whether a position is at sea, in a country's territorial waters (12 nm),
 * or inside a country. Uses bundled Natural Earth borders so it works offline at sea;
 * when online it adds the nearest town from the phone's geocoder.
 */
object CountryLocator {
    private const val TERRITORIAL_KM = 22.224 // 12 nautical miles

    data class Place(val label: String, val country: String?, val atSea: Boolean)

    /**
     * Whether a position is inside the UK's 12 nm territorial sea (UK land included).
     * [distanceNm] is the distance from the UK coastline (0 on land, null when far away).
     * Approximate: measured from the bundled 1:50m coastline, not the official baselines.
     */
    data class UkZone(val inside: Boolean, val distanceNm: Double?) {
        /** within ~1.5 nm either side of the 12 nm line – worth double-checking */
        val nearLimit: Boolean get() = distanceNm != null && distanceNm > 10.5 && distanceNm < 13.5
    }

    private const val UK_NAME = "United Kingdom"
    private val ukCache = java.util.concurrent.ConcurrentHashMap<String, UkZone>()

    private fun ukKey(lat: Double, lon: Double) = String.format(Locale.US, "%.5f,%.5f", lat, lon)

    /** Cached result only (never does the calculation) – safe to call from the UI thread. */
    fun cachedUkZone(lat: Double?, lon: Double?): UkZone? =
        if (lat == null || lon == null) null else ukCache[ukKey(lat, lon)]

    /** Returns null when the border data isn't available. Call off the main thread the first time. */
    fun ukZone(context: Context, lat: Double, lon: Double): UkZone? {
        val key = ukKey(lat, lon)
        ukCache[key]?.let { return it }
        val uk = load(context).firstOrNull { it.name == UK_NAME } ?: return null
        val cosLat = max(cos(Math.toRadians(lat)), 0.05)
        val result = when {
            lon < uk.bbox[0] - 1.0 || lon > uk.bbox[2] + 1.0 || lat < uk.bbox[1] - 0.5 || lat > uk.bbox[3] + 0.5 ->
                UkZone(false, null)
            uk.polygons.any { poly -> inRing(poly[0], lon, lat) && poly.drop(1).none { inRing(it, lon, lat) } } ->
                UkZone(true, 0.0)
            else -> {
                val km = uk.polygons.minOf { distToRingKm(it[0], lat, lon, cosLat) }
                UkZone(km <= TERRITORIAL_KM, km / 1.852)
            }
        }
        ukCache[key] = result
        return result
    }

    private class Country(val name: String, val bbox: DoubleArray, val polygons: List<List<DoubleArray>>)

    @Volatile
    private var cache: List<Country>? = null

    fun describe(context: Context, lat: Double, lon: Double): Place {
        val countries = load(context)

        if (countries.isEmpty()) {
            val a = geocode(context, lat, lon)
            return when {
                a?.countryName != null -> Place(withTown(a.countryName, a), a.countryName, false)
                else -> Place("Location unknown", null, false)
            }
        }

        for (c in countries) {
            if (lon < c.bbox[0] || lon > c.bbox[2] || lat < c.bbox[1] || lat > c.bbox[3]) continue
            for (poly in c.polygons) {
                if (inRing(poly[0], lon, lat) && poly.drop(1).none { inRing(it, lon, lat) }) {
                    val a = geocode(context, lat, lon)
                    return Place(withTown(c.name, a), c.name, false)
                }
            }
        }

        val cosLat = max(cos(Math.toRadians(lat)), 0.05)
        val marginLat = 0.3
        val marginLon = 0.3 / cosLat
        var bestName: String? = null
        var bestKm = Double.MAX_VALUE
        for (c in countries) {
            if (lon < c.bbox[0] - marginLon || lon > c.bbox[2] + marginLon ||
                lat < c.bbox[1] - marginLat || lat > c.bbox[3] + marginLat
            ) continue
            for (poly in c.polygons) {
                val d = distToRingKm(poly[0], lat, lon, cosLat)
                if (d < bestKm) { bestKm = d; bestName = c.name }
            }
        }
        if (bestName != null && bestKm <= TERRITORIAL_KM) {
            val nm = bestKm / 1.852
            return Place(
                String.format(Locale.US, "%s territorial waters (%.1f nm off)", bestName, nm),
                bestName, false
            )
        }
        return Place("At sea", null, true)
    }

    private fun withTown(country: String, a: Address?): String {
        val town = a?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
        return if (town.isNullOrBlank() || town == country) country else "$country – $town"
    }

    @Suppress("DEPRECATION")
    private fun geocode(context: Context, lat: Double, lon: Double): Address? {
        if (!Geocoder.isPresent()) return null
        val ex = Executors.newSingleThreadExecutor()
        return try {
            ex.submit<Address?> {
                Geocoder(context, Locale.ENGLISH).getFromLocation(lat, lon, 1)?.firstOrNull()
            }.get(8, TimeUnit.SECONDS)
        } catch (e: Exception) {
            null
        } finally {
            ex.shutdownNow()
        }
    }

    // ---- geometry ----

    private fun inRing(ring: DoubleArray, x: Double, y: Double): Boolean {
        var inside = false
        val n = ring.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = ring[2 * i]; val yi = ring[2 * i + 1]
            val xj = ring[2 * j]; val yj = ring[2 * j + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    private fun distToRingKm(ring: DoubleArray, lat: Double, lon: Double, cosLat: Double): Double {
        val n = ring.size / 2
        if (n == 0) return Double.MAX_VALUE
        var best = Double.MAX_VALUE
        var px = toX(ring[0], lon, cosLat); var py = (ring[1] - lat) * 110.574
        for (i in 1 until n) {
            val qx = toX(ring[2 * i], lon, cosLat); val qy = (ring[2 * i + 1] - lat) * 110.574
            val d = segDist(px, py, qx, qy)
            if (d < best) best = d
            px = qx; py = qy
        }
        return best
    }

    private fun toX(pLon: Double, lon: Double, cosLat: Double): Double {
        var d = pLon - lon
        if (d > 180) d -= 360
        if (d < -180) d += 360
        return d * cosLat * 111.320
    }

    /** distance from origin to segment (ax,ay)-(bx,by) */
    private fun segDist(ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        var t = if (len2 == 0.0) 0.0 else -(ax * dx + ay * dy) / len2
        t = t.coerceIn(0.0, 1.0)
        val cx = ax + t * dx; val cy = ay + t * dy
        return sqrt(cx * cx + cy * cy)
    }

    // ---- data loading ----

    private fun load(context: Context): List<Country> {
        cache?.let { return it }
        synchronized(this) {
            cache?.let { return it }
            val list = try {
                context.assets.open("countries.json").use { parse(it) }
            } catch (e: Exception) {
                emptyList()
            }
            cache = list
            return list
        }
    }

    private fun parse(input: InputStream): List<Country> {
        val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
        val out = ArrayList<Country>()
        r.beginArray()
        while (r.hasNext()) {
            var name = ""
            val bbox = DoubleArray(4)
            val polys = ArrayList<List<DoubleArray>>()
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "n" -> name = r.nextString()
                    "b" -> {
                        r.beginArray(); var i = 0
                        while (r.hasNext()) { val v = r.nextDouble(); if (i < 4) bbox[i] = v; i++ }
                        r.endArray()
                    }
                    "p" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            val rings = ArrayList<DoubleArray>()
                            r.beginArray()
                            while (r.hasNext()) rings.add(readDoubles(r))
                            r.endArray()
                            if (rings.isNotEmpty()) polys.add(rings)
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
            }
            r.endObject()
            if (name.isNotEmpty() && polys.isNotEmpty()) out.add(Country(name, bbox, polys))
        }
        r.endArray()
        return out
    }

    private fun readDoubles(r: JsonReader): DoubleArray {
        var buf = DoubleArray(256)
        var n = 0
        r.beginArray()
        while (r.hasNext()) {
            if (n == buf.size) buf = buf.copyOf(buf.size * 2)
            buf[n++] = r.nextDouble()
        }
        r.endArray()
        return buf.copyOf(n)
    }
}
