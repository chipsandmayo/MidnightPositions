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
        if (SedStore.lastAlert(ctx) == today) return
        val input = SedData.build(ctx, PositionRepository.all(ctx), SedStore.pastTrips(ctx))
        val end = SedData.endDate(input, today)
        val r = SedCalculator.compute(input.status, start, end, SedStore.unknownAsUk(ctx))
        val c = r.chain ?: return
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
