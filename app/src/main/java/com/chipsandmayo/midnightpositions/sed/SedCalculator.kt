package com.chipsandmayo.midnightpositions.sed

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Where you were at midnight at the END of a day (HMRC's test for a "day of absence"). */
enum class DayStatus { ABSENT, UK, UNKNOWN }

/** A run of days abroad. [leave] = first day of absence (HS205 column A), [ret] = date back in the UK (column B). */
data class Trip(val leave: LocalDate, val ret: LocalDate, val ongoing: Boolean) {
    /** HS205 column C: B minus A */
    val days: Int get() = ChronoUnit.DAYS.between(leave, ret).toInt()
}

/** One line of the HS205 working sheet. */
data class WorkRow(
    val trip: Trip,
    val ukDaysBefore: Int?,   // column D for the visit before this trip (null for the first row)
    val runningTotal: Int,    // column E
    val half: Double,         // column F
    val runningUk: Int,       // column G
    val failsHalfTest: Boolean?, // column H ("Yes" = more UK days than half) – null for the first row
)

data class EligiblePeriod(val start: LocalDate, val endExclusive: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(start, endExclusive).toInt()
    val lastDay: LocalDate get() = endExclusive.minusDays(1)
    fun contains(d: LocalDate) = !d.isBefore(start) && d.isBefore(endExclusive)
}

data class ChainStatus(
    val start: LocalDate,
    val totalDays: Int,
    val absentDays: Int,
    val ukDays: Int,
    val awayNow: Boolean,
    val awaySince: LocalDate?,
    val homeSince: LocalDate?,
    val currentVisitDays: Int,
    /** days the next trip must last for the half-day test to pass (0 = no minimum) */
    val minNextTrip: Int,
    /** while away: extra days needed on this trip for the half-day test to pass */
    val moreDaysNeeded: Int,
    /** date the chain reaches 365 days if you stay away (null when already reached or at home) */
    val reaches365On: LocalDate?,
) {
    /** days that can count towards an eligible period: up to the last return to the UK (or today if away) */
    val countedDays: Int get() = totalDays - currentVisitDays
}

data class TaxYearSummary(
    val startYear: Int,
    val absent: Int,
    val uk: Int,
    val unknown: Int,
    val inEligiblePeriod: Int,
    val daysTracked: Int,
) {
    val label: String get() = "$startYear/${(startYear + 1) % 100}".let { if (it.length == 6) it else "$startYear/0${(startYear + 1) % 100}" }
    val firstDay: LocalDate get() = LocalDate.of(startYear, 4, 6)
    val lastDay: LocalDate get() = LocalDate.of(startYear + 1, 4, 5)
}

/** Why a run of trips (a "period") stopped counting. */
enum class ChainEnd { RUNNING, HALF_DAY, OVER_183 }

/**
 * One period in the history: trips joined under HMRC's rules from [start] until the last return
 * to the UK at [lastReturn]. [endedOn] is the day it was known to have ended.
 */
data class ChainRecord(
    val start: LocalDate,
    val lastReturn: LocalDate,
    val countedDays: Int,
    val end: ChainEnd,
    val endedOn: LocalDate?,
    /** where counting continues after a half-day failure (a later trip), if any */
    val nextStart: LocalDate?,
) {
    val eligible: Boolean get() = countedDays >= SedCalculator.TARGET
    val key: String get() = "$start|$lastReturn|$end"
}

data class SedResult(
    val start: LocalDate,
    val end: LocalDate,
    val trips: List<Trip>,
    val tables: List<List<WorkRow>>,
    val periods: List<EligiblePeriod>,
    val chain: ChainStatus?,
    val chainBrokenBy183: Boolean,
    val absentDays: Int,
    val ukDays: Int,
    val unknownDays: Int,
    val taxYears: List<TaxYearSummary>,
    val history: List<ChainRecord> = emptyList(),
)

/**
 * Seafarers' Earnings Deduction eligible-period calculation (s378 ITEPA 2003), following the
 * HS205 working sheet:
 *  - a day counts as a day of absence if you're outside the UK at midnight at the end of it;
 *  - trips combine only if no UK visit between them is longer than 183 days;
 *  - after each trip the running total of UK days must not exceed half of all days (column H);
 *  - when the half test fails the chain is ended before that visit and the calculation is
 *    restarted from the next trip; every period of 365+ days found is combined.
 */
object SedCalculator {
    const val MAX_VISIT = 183
    const val TARGET = 365

    fun compute(
        status: Map<LocalDate, DayStatus>,
        start: LocalDate,
        end: LocalDate,
        unknownAsUk: Boolean = true,
    ): SedResult {
        // 1. resolve each day
        val days = ArrayList<Pair<LocalDate, DayStatus>>()
        var d = start
        while (!d.isAfter(end)) {
            days.add(d to (status[d] ?: DayStatus.UNKNOWN)); d = d.plusDays(1)
        }
        val resolved = days.mapIndexed { i, (date, s) ->
            date to when (s) {
                DayStatus.UNKNOWN -> if (unknownAsUk) DayStatus.UK else fillFromNeighbours(days, i)
                else -> s
            }
        }

        // 2. trips = maximal runs of absence
        val trips = ArrayList<Trip>()
        var runStart: LocalDate? = null
        for ((date, s) in resolved) {
            if (s == DayStatus.ABSENT) {
                if (runStart == null) runStart = date
            } else if (runStart != null) {
                trips.add(Trip(runStart, date, false)); runStart = null
            }
        }
        if (runStart != null) trips.add(Trip(runStart, end.plusDays(1), true))

        // 3. split into tables wherever a UK visit is longer than 183 days
        val tables = ArrayList<List<Trip>>()
        var cur = ArrayList<Trip>()
        for (t in trips) {
            if (cur.isNotEmpty() && gap(cur.last(), t) > MAX_VISIT) { tables.add(cur); cur = ArrayList() }
            cur.add(t)
        }
        if (cur.isNotEmpty()) tables.add(cur)

        // 4. eligible periods: from every starting trip, extend while the half test holds
        val found = ArrayList<EligiblePeriod>()
        for (table in tables) {
            for (s in table.indices) {
                var total = 0; var uk = 0
                var lastOk = -1; var lastOkTotal = 0
                for (k in s until table.size) {
                    if (k > s) { val g = gap(table[k - 1], table[k]); uk += g; total += g }
                    total += table[k].days
                    // an ongoing trip can still grow, so its test isn't final yet
                    if (k > s && uk > total / 2.0 && !table[k].ongoing) break
                    lastOk = k; lastOkTotal = total
                }
                if (lastOk >= 0 && lastOkTotal >= TARGET) {
                    val p = EligiblePeriod(table[s].leave, table[lastOk].ret)
                    // the ongoing trip only counts if the half test actually passes today
                    if (!table[lastOk].ongoing || passesNow(table, s, lastOk)) found.add(p)
                    else if (lastOk - 1 >= s) {
                        val t2 = totalOf(table, s, lastOk - 1)
                        if (t2 >= TARGET) found.add(EligiblePeriod(table[s].leave, table[lastOk - 1].ret))
                    }
                }
            }
        }
        val periods = merge(found)

        // 5. HS205-style rows (first pass of each table, for display)
        val rows = tables.map { table ->
            var total = 0; var uk = 0
            table.mapIndexed { k, t ->
                var g: Int? = null
                if (k > 0) { g = gap(table[k - 1], t); uk += g; total += g }
                total += t.days
                WorkRow(t, g, total, total / 2.0, uk, if (k == 0) null else uk > total / 2.0)
            }
        }

        // 6. current chain
        val lastStatus = resolved.lastOrNull()?.second
        val awayNow = lastStatus == DayStatus.ABSENT
        val lastTrip = trips.lastOrNull()
        val homeSince = if (!awayNow) lastTrip?.ret else null
        val currentVisit = if (homeSince != null) ChronoUnit.DAYS.between(homeSince, end.plusDays(1)).toInt() else 0
        val brokenBy183 = homeSince != null && currentVisit > MAX_VISIT
        var chain: ChainStatus? = null
        if (!brokenBy183 && tables.isNotEmpty()) {
            val table = tables.last()
            // earliest start whose chain survives every completed half test up to the last trip
            var startIdx = table.lastIndex
            for (s in table.indices) {
                if (chainOk(table, s)) { startIdx = s; break }
            }
            val chainStart = table[startIdx].leave
            val total = ChronoUnit.DAYS.between(chainStart, end.plusDays(1)).toInt()
            val absent = (startIdx..table.lastIndex).sumOf { table[it].days }
            val uk = total - absent
            chain = ChainStatus(
                start = chainStart,
                totalDays = total,
                absentDays = absent,
                ukDays = uk,
                awayNow = awayNow,
                awaySince = if (awayNow) lastTrip?.leave else null,
                homeSince = homeSince,
                currentVisitDays = currentVisit,
                minNextTrip = if (!awayNow) maxOf(0, uk - absent) else 0,
                moreDaysNeeded = if (awayNow) maxOf(0, uk - absent) else 0,
                reaches365On = if (awayNow && total < TARGET) chainStart.plusDays((TARGET - 1).toLong()) else null,
            )
        }

        // 7. tax years (6 April – 5 April)
        val byYear = LinkedHashMap<Int, IntArray>() // absent, uk, unknown, eligible, tracked
        for ((i, pair) in days.withIndex()) {
            val (date, raw) = pair
            val y = if (date.isBefore(LocalDate.of(date.year, 4, 6))) date.year - 1 else date.year
            val a = byYear.getOrPut(y) { IntArray(5) }
            when (resolved[i].second) {
                DayStatus.ABSENT -> a[0]++
                else -> a[1]++
            }
            if (raw == DayStatus.UNKNOWN) a[2]++
            if (periods.any { it.contains(date) }) a[3]++
            a[4]++
        }
        val taxYears = byYear.map { (y, a) -> TaxYearSummary(y, a[0], a[1], a[2], a[3], a[4]) }

        // 8. history of periods and how each one ended
        val history = ArrayList<ChainRecord>()
        tables.forEachIndexed { ti, table ->
            val isLastTable = ti == tables.lastIndex
            var s = 0
            while (s < table.size) {
                var total = 0; var uk = 0; var failAt = -1
                total += table[s].days
                for (k in s + 1 until table.size) {
                    val g = gap(table[k - 1], table[k]); uk += g; total += g
                    total += table[k].days
                    if (uk > total / 2.0 && !table[k].ongoing) { failAt = k; break }
                }
                if (failAt == -1) {
                    val last = table.last()
                    val counted = totalOf(table, s, table.lastIndex).let { if (last.ongoing) ChronoUnit.DAYS.between(table[s].leave, end.plusDays(1)).toInt() else it }
                    val (how, endedOn) = when {
                        !isLastTable -> ChainEnd.OVER_183 to last.ret.plusDays(MAX_VISIT.toLong())
                        brokenBy183 -> ChainEnd.OVER_183 to last.ret.plusDays(MAX_VISIT.toLong())
                        else -> ChainEnd.RUNNING to null
                    }
                    history.add(ChainRecord(table[s].leave, if (last.ongoing) end.plusDays(1) else last.ret, counted, how, endedOn, null))
                    break
                }
                // half-day test failed at the end of trip `failAt`: the period ends before that visit
                var next = failAt
                for (c in s + 1..failAt) if (okUpTo(table, c, failAt)) { next = c; break }
                history.add(
                    ChainRecord(
                        table[s].leave, table[failAt - 1].ret, totalOf(table, s, failAt - 1),
                        ChainEnd.HALF_DAY, table[failAt].ret, table[next].leave
                    )
                )
                s = next
            }
        }

        return SedResult(
            start, end, trips, rows, periods, chain, brokenBy183,
            absentDays = resolved.count { it.second == DayStatus.ABSENT },
            ukDays = resolved.count { it.second != DayStatus.ABSENT },
            unknownDays = days.count { it.second == DayStatus.UNKNOWN },
            taxYears = taxYears,
            history = history,
        )
    }

    private fun gap(a: Trip, b: Trip) = ChronoUnit.DAYS.between(a.ret, b.leave).toInt()

    private fun totalOf(table: List<Trip>, s: Int, e: Int) =
        ChronoUnit.DAYS.between(table[s].leave, table[e].ret).toInt()

    private fun passesNow(table: List<Trip>, s: Int, e: Int): Boolean {
        val total = totalOf(table, s, e)
        val absent = (s..e).sumOf { table[it].days }
        return (total - absent) <= total / 2.0
    }

    /** true if every completed half test from trip [s] to the end of [table] passes */
    /** true if every completed half test from trip [s] up to trip [e] passes */
    private fun okUpTo(table: List<Trip>, s: Int, e: Int): Boolean {
        var total = 0; var uk = 0
        for (k in s..e) {
            if (k > s) { val g = gap(table[k - 1], table[k]); uk += g; total += g }
            total += table[k].days
            if (k > s && uk > total / 2.0 && !table[k].ongoing) return false
        }
        return true
    }

    private fun chainOk(table: List<Trip>, s: Int): Boolean {
        var total = 0; var uk = 0
        for (k in s until table.size) {
            if (k > s) { val g = gap(table[k - 1], table[k]); uk += g; total += g }
            total += table[k].days
            if (k > s && uk > total / 2.0 && !table[k].ongoing) return false
        }
        return true
    }

    private fun fillFromNeighbours(days: List<Pair<LocalDate, DayStatus>>, i: Int): DayStatus {
        var before: DayStatus? = null
        for (j in i - 1 downTo 0) if (days[j].second != DayStatus.UNKNOWN) { before = days[j].second; break }
        var after: DayStatus? = null
        for (j in i + 1 until days.size) if (days[j].second != DayStatus.UNKNOWN) { after = days[j].second; break }
        // only assume "abroad" when known days on both sides are abroad; otherwise be cautious
        return if (before == DayStatus.ABSENT && (after == DayStatus.ABSENT || after == null)) DayStatus.ABSENT else DayStatus.UK
    }

    private fun merge(list: List<EligiblePeriod>): List<EligiblePeriod> {
        val sorted = list.sortedBy { it.start }
        val out = ArrayList<EligiblePeriod>()
        for (p in sorted) {
            val last = out.lastOrNull()
            if (last != null && !p.start.isAfter(last.endExclusive)) {
                out[out.lastIndex] = EligiblePeriod(last.start, maxOf(last.endExclusive, p.endExclusive))
            } else out.add(p)
        }
        return out
    }
}
