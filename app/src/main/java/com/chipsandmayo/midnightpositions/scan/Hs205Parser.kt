package com.chipsandmayo.midnightpositions.scan

import java.time.LocalDate

/** A trip read from an HS205 working sheet: date left the UK (column A) and date returned (column B). */
data class TripRow(val left: LocalDate, val returned: LocalDate?, val raw: String)

/**
 * Reads trips from an HS205 working sheet: a photo or PDF of the paper form, this app's own
 * SED working-sheet PDF, or a spreadsheet saved as CSV.
 *
 * On the HMRC form the "date left" and "date returned" are on alternate rows (A1, B2, A3, B4…),
 * so all dates are collected in reading order and paired up: left, returned, left, returned…
 * A date that doesn't fit the order (e.g. an earlier date after a later one) is skipped.
 */
object Hs205Parser {
    /** lines that hold dates but aren't trips (headers, summaries, eligible-period lines) */
    private val skip = Regex(
        "(?i)period|generated|eligible|tax year|printed|signature|page \\d|vessel|seafarer|imo|helpsheet|year ended|5 april|6 april"
    )

    fun datesIn(line: String, today: LocalDate = LocalDate.now()): List<LocalDate> {
        var s = PositionParser.normalise(line)
        val found = ArrayList<Pair<Int, LocalDate>>()
        while (true) {
            val (d, range) = PositionParser.extractDate(s, today) ?: break
            found.add(range.first to d)
            val sb = StringBuilder(s)
            for (k in range) if (k in sb.indices) sb.setCharAt(k, ' ')
            s = sb.toString()
        }
        return found.sortedBy { it.first }.map { it.second }
    }

    fun parse(rows: List<String>, today: LocalDate = LocalDate.now()): List<TripRow> {
        val seq = ArrayList<Pair<LocalDate, String>>()
        for (r in rows) {
            val line = r.replace(Regex("[,;\\t|]"), "  ")
            if (skip.containsMatchIn(line)) continue
            datesIn(line, today).forEach { seq.add(it to r.trim()) }
        }
        val out = ArrayList<TripRow>()
        var lastReturn: LocalDate? = null
        var i = 0
        while (i < seq.size) {
            val (a, rawA) = seq[i]
            if (lastReturn != null && a.isBefore(lastReturn)) { i++; continue }
            val next = seq.getOrNull(i + 1)
            when {
                next != null && next.first.isAfter(a) -> {
                    out.add(TripRow(a, next.first, if (rawA == next.second) rawA else "$rawA  /  ${next.second}"))
                    lastReturn = next.first
                    i += 2
                }
                next == null -> { out.add(TripRow(a, null, rawA)); i++ } // still away / return date missing
                else -> i++ // out of order – skip this date
            }
        }
        return out.distinctBy { it.left to it.returned }
    }
}
