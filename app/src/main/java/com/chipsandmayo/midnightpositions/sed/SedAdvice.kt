package com.chipsandmayo.midnightpositions.sed

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Plain-language deadlines while you're at home in the UK.
 *
 * "Leave by" dates mean: be outside the UK 12 nm limit at midnight at the END of that day
 * (that's what makes it a day of absence).
 */
data class HomeAdvice(
    /** absent − UK days so far; negative = UK days already more than half */
    val balance: Int,
    /** further UK midnights possible before UK days outnumber days abroad (0 = none) */
    val halfDaysLeft: Int,
    /** be abroad by midnight at the end of this day to need no extra trip length */
    val halfDeadline: LocalDate,
    /** minimum length of the next trip if you left today */
    val nextTripMin: Int,
    /** further UK midnights allowed before the visit passes 183 days */
    val visitDaysLeft: Int,
    /** be abroad by midnight at the end of this day, or the visit passes 183 days */
    val visitDeadline: LocalDate,
    /** days from today until [halfDeadline] (0 = tonight) */
    val halfCountdown: Int,
    /** days from today until [visitDeadline] */
    val visitCountdown: Int,
) {
    /** show the countdown warning (5 days or fewer left, or already over half) */
    val warnHalf: Boolean get() = balance < 0 || halfCountdown <= 5
    val warnVisit: Boolean get() = visitCountdown <= 14
}

object SedAdvice {
    /** [end] = last day already counted; [today] = the current date. */
    fun forHome(c: ChainStatus, end: LocalDate, today: LocalDate = LocalDate.now()): HomeAdvice? {
        if (c.awayNow || c.homeSince == null) return null
        val balance = c.absentDays - c.ukDays
        val halfLeft = maxOf(balance, 0)
        // days after `end` that may still be UK days; the next one must be abroad
        val halfDeadline = end.plusDays((halfLeft + 1).toLong())
        val visitLeft = maxOf(SedCalculator.MAX_VISIT - c.currentVisitDays, 0)
        val visitDeadline = end.plusDays((visitLeft + 1).toLong())
        return HomeAdvice(
            balance = balance,
            halfDaysLeft = halfLeft,
            halfDeadline = halfDeadline,
            nextTripMin = maxOf(0, -balance),
            visitDaysLeft = visitLeft,
            visitDeadline = visitDeadline,
            halfCountdown = maxOf(0, ChronoUnit.DAYS.between(today, halfDeadline).toInt()),
            visitCountdown = maxOf(0, ChronoUnit.DAYS.between(today, visitDeadline).toInt()),
        )
    }
}

/** While abroad, with a planned date home: will this trip be long enough? */
data class AwayAdvice(
    val plannedReturn: LocalDate,
    /** days the trip would be too short for the half-day test (0 = fine) */
    val shortfall: Int,
    /** go home on this date or later to pass the half-day test */
    val earliestSafeReturn: LocalDate,
    /** days counted towards 365 when you get home on the planned date */
    val countedAtReturn: Int,
) {
    val reachesTarget: Boolean get() = countedAtReturn >= SedCalculator.TARGET
}

fun SedAdvice.forAway(c: ChainStatus, end: LocalDate, planned: LocalDate?): AwayAdvice? {
    if (!c.awayNow || planned == null || !planned.isAfter(end)) return null
    val stillToCome = (ChronoUnit.DAYS.between(end, planned) - 1).toInt().coerceAtLeast(0)
    val absentAtReturn = c.absentDays + stillToCome
    val shortfall = maxOf(0, c.ukDays - absentAtReturn)
    return AwayAdvice(planned, shortfall, planned.plusDays(shortfall.toLong()), c.totalDays + stillToCome)
}
