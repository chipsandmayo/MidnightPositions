package com.chipsandmayo.midnightpositions.sed

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Plain-language wording shared by the screen, the home card and notifications. */
object SedText {
    private val f = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)
    fun d(x: LocalDate): String = x.format(f)
    fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    /** most recent period that has ended and is still worth showing */
    fun latestEnded(r: SedResult, today: LocalDate, withinDays: Long): ChainRecord? =
        r.history.filter { it.end != ChainEnd.RUNNING && it.endedOn != null && !it.endedOn.isBefore(today.minusDays(withinDays)) }
            .maxByOrNull { it.endedOn!! }

    fun endedTitle(e: ChainRecord) = "Your tax-days period has ended"

    fun endedText(e: ChainRecord): String = buildString {
        when (e.end) {
            ChainEnd.OVER_183 -> append(
                "You were in the UK for more than 183 days in a row (from ${d(e.lastReturn)}), so the period that started ${d(e.start)} ended on ${d(e.endedOn!!)}. " +
                    "It counted ${days(e.countedDays)}. A new count starts the next time you leave the UK."
            )
            ChainEnd.HALF_DAY -> append(
                "When you got back on ${d(e.endedOn!!)}, your UK days were more than half of all days, so the period that started ${d(e.start)} ended before your visit home from ${d(e.lastReturn)}. " +
                    "It counted ${days(e.countedDays)}." +
                    (e.nextStart?.let { " Counting carries on from your trip that started ${d(it)}." } ?: "")
            )
            ChainEnd.RUNNING -> {}
        }
        if (e.eligible) append(" It had already reached 365 days, so it still counts as an eligible period.")
        else append(" It hadn't reached 365 days, so it isn't an eligible period on its own.")
    }

    fun endReason(e: ChainRecord): String = when (e.end) {
        ChainEnd.RUNNING -> "Running"
        ChainEnd.OVER_183 -> "Ended ${d(e.endedOn!!)}: UK visit over 183 days"
        ChainEnd.HALF_DAY -> "Ended ${d(e.endedOn!!)}: half-day rule"
    }
}
