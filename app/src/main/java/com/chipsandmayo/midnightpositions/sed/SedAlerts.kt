package com.chipsandmayo.midnightpositions.sed

import android.content.Context
import com.chipsandmayo.midnightpositions.capture.NotificationHelper
import com.chipsandmayo.midnightpositions.data.PositionRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Once a day (after the midnight capture) warns when it's time to leave the UK. */
object SedAlerts {
    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    private fun label(d: LocalDate, today: LocalDate): String {
        val day = d.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK))
        return when {
            !d.isAfter(today) -> "midnight tonight"
            d == today.plusDays(1) -> "midnight tomorrow ($day)"
            else -> "midnight at the end of $day"
        }
    }

    /** Must run off the main thread. */
    fun check(ctx: Context, today: LocalDate = LocalDate.now()) {
        val start = SedStore.start(ctx) ?: return
        if (!SedStore.reminders(ctx)) return
        val input = SedData.build(ctx, PositionRepository.all(ctx), SedStore.pastTrips(ctx))
        val end = SedData.endDate(input, today)
        val r = SedCalculator.compute(input.status, start, end, SedStore.unknownAsUk(ctx))

        // 1. a period has just ended: tell once
        SedText.latestEnded(r, today, 14)?.let { e ->
            if (e.key !in SedStore.notifiedEnds(ctx)) {
                NotificationHelper.showSedWarning(ctx, SedText.endedTitle(e), SedText.endedText(e), id = NotificationHelper.SED_NOTIFICATION_ID + 1)
                SedStore.addNotifiedEnd(ctx, e.key)
            }
        }

        if (SedStore.lastAlert(ctx) == today) return
        val c = r.chain ?: return

        // 2. abroad, with a planned date home that's too early
        SedAdvice.forAway(c, end, SedStore.plannedReturn(ctx))?.let { a ->
            val daysToGo = java.time.temporal.ChronoUnit.DAYS.between(today, a.plannedReturn)
            if (a.shortfall > 0 && daysToGo in 0..7) {
                NotificationHelper.showSedWarning(
                    ctx,
                    "Trip ${days(a.shortfall)} too short for your tax days",
                    "If you go home on ${SedText.d(a.plannedReturn)}, your UK days will be more than half and your period will end. " +
                        "Go home on ${SedText.d(a.earliestSafeReturn)} or later to keep it."
                )
                SedStore.setLastAlert(ctx, today)
            }
            return
        }

        // 3. at home: time to leave
        val a = SedAdvice.forHome(c, end, today) ?: return
        val (title, text) = when {
            a.warnVisit && a.visitCountdown <= a.halfCountdown || a.warnVisit && a.balance < 0 ->
                (if (a.visitCountdown == 0) "Leave the UK today (183-day limit)" else "Leave the UK within ${days(a.visitCountdown)} (183-day limit)") to
                    "You've been in the UK ${days(c.currentVisitDays)} in a row. Be outside the UK 12 nm limit by ${label(a.visitDeadline, today)}, or your Seafarers' tax-days period ends."
            a.balance < 0 ->
                "UK days are now more than half" to
                    "${days(c.ukDays)} in the UK, ${days(c.absentDays)} abroad. Your next trip must last at least ${days(a.nextTripMin)}, plus 1 for each further night at home, to keep your tax-days period."
            a.warnHalf ->
                (if (a.halfCountdown == 0) "Leave the UK today" else "Leave the UK within ${days(a.halfCountdown)}") to
                    "Be outside the UK 12 nm limit by ${label(a.halfDeadline, today)} to keep your tax-days period on track (half-day rule). Staying longer means your next trip must be longer."
            else -> return
        }
        NotificationHelper.showSedWarning(ctx, title, text)
        SedStore.setLastAlert(ctx, today)
    }
}
