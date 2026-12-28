package com.chipsandmayo.midnightpositions.sed

import android.content.Context
import com.chipsandmayo.midnightpositions.data.PositionEntry
import com.chipsandmayo.midnightpositions.location.CountryLocator
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** A trip entered by hand (e.g. before the app was installed). [left] = date left the UK, [returned] = date back. */
data class PastTrip(val left: LocalDate, val returned: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(left, returned).toInt()
}

/** Seafarers' Earnings Deduction tracker settings. */
object SedStore {
    private fun prefs(c: Context) = c.getSharedPreferences("sed", Context.MODE_PRIVATE)

    fun start(c: Context): LocalDate? = prefs(c).getString("start", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun setStart(c: Context, d: LocalDate?) = prefs(c).edit().putString("start", d?.toString()).apply()

    /** true = days with no record count as UK days (cautious); false = fill a gap as abroad when abroad on both sides */
    fun unknownAsUk(c: Context): Boolean = prefs(c).getBoolean("unknown_as_uk", true)
    fun setUnknownAsUk(c: Context, v: Boolean) = prefs(c).edit().putBoolean("unknown_as_uk", v).apply()

    fun pastTrips(c: Context): List<PastTrip> = runCatching {
        val arr = JSONArray(prefs(c).getString("trips", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            PastTrip(LocalDate.parse(o.getString("left")), LocalDate.parse(o.getString("returned")))
        }.sortedBy { it.left }
    }.getOrDefault(emptyList())

    fun clear(c: Context) = prefs(c).edit().clear().apply()

    /** planned date home (first day back in the UK) for the current trip */
    fun plannedReturn(c: Context): LocalDate? = prefs(c).getString("planned_return", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun setPlannedReturn(c: Context, d: LocalDate?) = prefs(c).edit().putString("planned_return", d?.toString()).apply()

    /** period endings already notified / dismissed on screen (ChainRecord.key) */
    fun notifiedEnds(c: Context): Set<String> = prefs(c).getStringSet("notified_ends", emptySet()) ?: emptySet()
    fun addNotifiedEnd(c: Context, key: String) = prefs(c).edit().putStringSet("notified_ends", notifiedEnds(c) + key).apply()
    fun dismissedEnds(c: Context): Set<String> = prefs(c).getStringSet("dismissed_ends", emptySet()) ?: emptySet()
    fun addDismissedEnd(c: Context, key: String) = prefs(c).edit().putStringSet("dismissed_ends", dismissedEnds(c) + key).apply()

    /** daily "time to leave the UK" notifications */
    fun reminders(c: Context): Boolean = prefs(c).getBoolean("reminders", true)
    fun setReminders(c: Context, v: Boolean) = prefs(c).edit().putBoolean("reminders", v).apply()
    fun lastAlert(c: Context): LocalDate? = prefs(c).getString("last_alert", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun setLastAlert(c: Context, d: LocalDate) = prefs(c).edit().putString("last_alert", d.toString()).apply()

    fun setPastTrips(c: Context, list: List<PastTrip>) {
        val arr = JSONArray()
        list.sortedBy { it.left }.forEach { arr.put(JSONObject().put("left", it.left.toString()).put("returned", it.returned.toString())) }
        prefs(c).edit().putString("trips", arr.toString()).apply()
    }
}

object SedData {
    /** Which day a recorded position decides: the midnight nearest to it (a 00:00 fix decides the day just ended). */
    fun sedDay(e: PositionEntry): LocalDate {
        val t = runCatching { LocalTime.parse(e.time) }.getOrDefault(LocalTime.MIDNIGHT)
        return if (t.isBefore(LocalTime.NOON)) e.localDate.minusDays(1) else e.localDate
    }

    private fun minutesFromMidnight(e: PositionEntry): Int {
        val t = runCatching { LocalTime.parse(e.time) }.getOrDefault(LocalTime.MIDNIGHT)
        val m = t.hour * 60 + t.minute
        return if (m < 720) m else 1440 - m
    }

    class Input(val status: Map<LocalDate, DayStatus>, val fromPositions: Set<LocalDate>, val fromTrips: Set<LocalDate>)

    /** Must run off the main thread (UK zone needs the border data). */
    fun build(ctx: Context, entries: List<PositionEntry>, trips: List<PastTrip>): Input {
        val best = HashMap<LocalDate, PositionEntry>()
        for (e in entries) {
            if (!e.hasPosition) continue
            val d = sedDay(e)
            val cur = best[d]
            if (cur == null || minutesFromMidnight(e) < minutesFromMidnight(cur)) best[d] = e
        }
        val status = HashMap<LocalDate, DayStatus>()
        for ((d, e) in best) {
            val z = CountryLocator.ukZone(ctx, e.latitude!!, e.longitude!!) ?: continue
            status[d] = if (z.inside) DayStatus.UK else DayStatus.ABSENT
        }
        val fromPositions = status.keys.toSet()
        val fromTrips = HashSet<LocalDate>()
        for (t in trips) {
            var d = t.left
            while (d.isBefore(t.returned)) {
                if (d !in status) { status[d] = DayStatus.ABSENT; fromTrips.add(d) }
                d = d.plusDays(1)
            }
        }
        return Input(status, fromPositions, fromTrips)
    }

    /** Last day whose midnight has passed (today too, if a position already decides it). */
    fun endDate(input: Input, today: LocalDate = LocalDate.now()): LocalDate =
        if (input.status.containsKey(today)) today else today.minusDays(1)

    fun suggestedStart(entries: List<PositionEntry>, trips: List<PastTrip>): LocalDate {
        val first = listOfNotNull(
            entries.filter { it.hasPosition }.minOfOrNull { sedDay(it) },
            trips.minOfOrNull { it.left },
        ).minOrNull()
        return first ?: LocalDate.now()
    }
}
