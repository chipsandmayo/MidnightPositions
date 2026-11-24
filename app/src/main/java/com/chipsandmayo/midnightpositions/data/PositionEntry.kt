package com.chipsandmayo.midnightpositions.data

import org.json.JSONObject
import java.time.LocalDate

enum class EntryStatus { PENDING, CONFIRMED }
enum class EntrySource { GPS, MANUAL }

/**
 * One recorded position. [date]/[time] are ship's (phone) local time, [utcOffset] like "+04:00".
 * Latitude/longitude are null when no GPS fix could be obtained.
 */
data class PositionEntry(
    val id: String,
    val date: String,
    val time: String,
    val utcOffset: String,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyM: Float? = null,
    val locationLabel: String = "",
    val source: EntrySource = EntrySource.GPS,
    val status: EntryStatus = EntryStatus.PENDING,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val hasPosition: Boolean get() = latitude != null && longitude != null
    val localDate: LocalDate get() = LocalDate.parse(date)
    val isPending: Boolean get() = status == EntryStatus.PENDING
    val notificationId: Int get() = id.hashCode()

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("date", date)
        put("time", time)
        put("utcOffset", utcOffset)
        put("latitude", latitude ?: JSONObject.NULL)
        put("longitude", longitude ?: JSONObject.NULL)
        put("accuracyM", accuracyM?.toDouble() ?: JSONObject.NULL)
        put("locationLabel", locationLabel)
        put("source", source.name)
        put("status", status.name)
        put("notes", notes)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = PositionEntry(
            id = o.getString("id"),
            date = o.getString("date"),
            time = o.optString("time", "00:00"),
            utcOffset = o.optString("utcOffset", "+00:00"),
            latitude = if (o.isNull("latitude")) null else o.getDouble("latitude"),
            longitude = if (o.isNull("longitude")) null else o.getDouble("longitude"),
            accuracyM = if (o.isNull("accuracyM")) null else o.getDouble("accuracyM").toFloat(),
            locationLabel = o.optString("locationLabel", ""),
            source = runCatching { EntrySource.valueOf(o.getString("source")) }.getOrDefault(EntrySource.GPS),
            status = runCatching { EntryStatus.valueOf(o.getString("status")) }.getOrDefault(EntryStatus.CONFIRMED),
            notes = o.optString("notes", ""),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
        )
    }
}
