package com.chipsandmayo.midnightpositions.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.chipsandmayo.midnightpositions.data.AppSettings
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.sed.PastTrip
import com.chipsandmayo.midnightpositions.sed.SedResult
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** HS205-style working sheet with eligible periods and tax-year totals, for your SED records. */
object SedPdf {
    private const val W = 595
    private const val H = 842
    private const val M = 40f
    private const val ROW = 15f

    private fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = Paint().apply {
        isAntiAlias = true; textSize = size; this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private class Writer(val doc: PdfDocument) {
        var pageNo = 0
        lateinit var page: PdfDocument.Page
        val c: Canvas get() = page.canvas
        var y = 0f
        fun newPage() {
            if (pageNo > 0) doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            y = M
            c.drawText("Page $pageNo", W - M - 40f, H - M + 10f, Paint().apply { textSize = 8f; color = Color.GRAY })
        }
        fun need(h: Float) { if (y + h > H - M - 10f) newPage() }
        fun text(t: String, p: Paint, x: Float = M, adv: Float = p.textSize + 5f) { need(adv); y += adv; c.drawText(t, x, y, p) }
        fun finish() { doc.finishPage(page) }
    }

    fun export(ctx: Context, r: SedResult, pastTrips: List<PastTrip>, out: OutputStream) {
        val doc = PdfDocument()
        val w = Writer(doc)
        w.newPage()
        val body = paint(9.5f)
        val bold = paint(9.5f, true)
        val grey = paint(8f, color = Color.DKGRAY)
        val green = Color.rgb(46, 125, 50)
        val red = Color.rgb(198, 40, 40)
        fun d(x: java.time.LocalDate) = x.format(Fmt.dateShort)

        w.text("SEAFARERS' EARNINGS DEDUCTION – DAYS OF ABSENCE", paint(15f, true), adv = 18f)
        w.text("Working sheet following HMRC helpsheet HS205", grey)
        w.y += 6f
        val name = AppSettings.text(ctx, AppSettings.KEY_NAME)
        val vessel = AppSettings.text(ctx, AppSettings.KEY_VESSEL)
        if (name.isNotBlank()) w.text("Seafarer: $name", body)
        if (vessel.isNotBlank()) w.text("Vessel: $vessel   IMO: ${AppSettings.text(ctx, AppSettings.KEY_IMO)}", body)
        w.text("Period covered: ${d(r.start)} – ${d(r.end)}", body)
        w.text("Generated: ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.UK))}", body)
        w.y += 8f

        // Eligible periods
        w.text("Eligible periods (365 days or more)", paint(11f, true))
        if (r.periods.isEmpty()) w.text("None in the period covered.", body)
        r.periods.forEach { w.text("${d(it.start)} – ${d(it.lastDay)}   ${it.days} days", paint(10f, true, green)) }
        r.chain?.let { c ->
            w.y += 4f
            w.text(
                "Current period: from ${d(c.start)}, ${c.countedDays} days counted (abroad ${c.absentDays}, UK ${c.ukDays}).",
                body
            )
        }
        w.y += 8f

        // Period history
        if (r.history.isNotEmpty()) {
            w.text("Period history", paint(11f, true))
            r.history.forEach { h ->
                val endTxt = if (h.end == com.chipsandmayo.midnightpositions.sed.ChainEnd.RUNNING) "running" else d(h.lastReturn.minusDays(1))
                val line = "${d(h.start)} – $endTxt   ${h.countedDays} days   " +
                    com.chipsandmayo.midnightpositions.sed.SedText.endReason(h) + if (h.eligible) "   (eligible)" else ""
                w.text(line, if (h.eligible) paint(9.5f, true, green) else body)
            }
            w.y += 8f
        }

        // Tax years
        w.text("By tax year", paint(11f, true))
        val tyCols = floatArrayOf(M, M + 80f, M + 160f, M + 230f, M + 330f, M + 430f)
        w.need(ROW * 2); w.y += ROW
        listOf("Tax year", "Days tracked", "Abroad", "In UK", "In eligible period", "No record")
            .forEachIndexed { i, t -> w.c.drawText(t, tyCols[i], w.y, bold) }
        r.taxYears.forEach { y ->
            w.need(ROW); w.y += ROW
            listOf(y.label, "${y.daysTracked}", "${y.absent}", "${y.uk}", "${y.inEligiblePeriod}", "${y.unknown}")
                .forEachIndexed { i, t -> w.c.drawText(t, tyCols[i], w.y, body) }
        }
        w.y += 12f

        // Working sheet
        w.text("Working sheet", paint(11f, true))
        wrap("A date left UK · B date returned · C = B − A · D = UK days before the trip · E running total · F = E × ½ · G running UK days · H is G > F?", grey, W - 2 * M)
            .forEach { w.text(it, grey) }
        val cols = floatArrayOf(M, M + 78f, M + 156f, M + 200f, M + 244f, M + 300f, M + 356f, M + 410f)
        val head = listOf("A left", "B returned", "C", "D", "E", "F", "G", "H")
        fun header() {
            w.need(ROW * 2); w.y += ROW
            head.forEachIndexed { i, t -> w.c.drawText(t, cols[i], w.y, bold) }
            w.c.drawLine(M, w.y + 3f, W - M, w.y + 3f, Paint().apply { color = Color.GRAY; strokeWidth = 0.5f })
        }
        header()
        r.tables.forEachIndexed { ti, table ->
            if (ti > 0) { w.text("UK visit longer than 183 days – new table", paint(9f, true, red)); header() }
            table.forEach { row ->
                if (w.y + ROW > H - M - 10f) { w.newPage(); header() }
                w.y += ROW
                val vals = listOf(
                    d(row.trip.leave),
                    if (row.trip.ongoing) "(still away)" else d(row.trip.ret),
                    "${row.trip.days}",
                    row.ukDaysBefore?.toString() ?: "",
                    "${row.runningTotal}",
                    if (row.failsHalfTest == null) "" else String.format(Locale.UK, "%.1f", row.half),
                    if (row.failsHalfTest == null) "" else "${row.runningUk}",
                    when (row.failsHalfTest) { null -> ""; true -> "Yes"; false -> "No" },
                )
                vals.forEachIndexed { i, t ->
                    val p = if (i == 7 && row.failsHalfTest == true) paint(9.5f, true, red) else body
                    w.c.drawText(t, cols[i], w.y, p)
                }
            }
        }
        w.y += 12f

        if (pastTrips.isNotEmpty()) {
            w.text("Trips entered by hand (no recorded positions)", paint(11f, true))
            pastTrips.forEach { w.text("Left ${d(it.left)} – returned ${d(it.returned)} (${it.days} days)", body) }
            w.y += 8f
        }

        w.text("Notes", paint(11f, true))
        listOf(
            "A day is a day of absence if the seafarer was outside the UK (including its 12-mile territorial sea) at midnight at the end of that day.",
            "Days come from GPS midnight positions recorded on the seafarer's phone and confirmed by them. Days with no record: ${r.unknownDays}.",
            "The 12 nm check is approximate and measured from a 1:50m coastline. Keep the discharge book and ship's logs as supporting evidence.",
        ).forEach { line -> wrap(line, body, W - 2 * M).forEach { w.text(it, body) } }

        w.finish()
        doc.writeTo(out)
        doc.close()
    }

    private fun wrap(text: String, p: Paint, width: Float): List<String> {
        val lines = ArrayList<String>(); var cur = ""
        for (word in text.split(" ")) {
            val next = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureText(next) > width && cur.isNotEmpty()) { lines.add(cur); cur = word } else cur = next
        }
        if (cur.isNotEmpty()) lines.add(cur)
        return lines
    }
}
