package com.chipsandmayo.midnightpositions.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.chipsandmayo.midnightpositions.data.AppSettings
import com.chipsandmayo.midnightpositions.data.Coords
import com.chipsandmayo.midnightpositions.data.EntrySource
import com.chipsandmayo.midnightpositions.data.Fmt
import com.chipsandmayo.midnightpositions.data.PositionRepository
import com.chipsandmayo.midnightpositions.location.CountryLocator
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Builds an A4 PDF of the positions between two dates, with a signature box for the Master. */
object PdfExporter {
    private const val W = 595
    private const val H = 842
    private const val M = 40f
    private const val ROW_H = 16f
    private const val HEADER_FIRST = 150f
    private const val HEADER_OTHER = 50f
    private const val TABLE_HEAD = 20f
    private const val SIG_BLOCK = 250f
    private val BOTTOM = H - M - 16f

    private val colW = floatArrayOf(68f, 60f, 80f, 86f, 135f, 86f)
    private val colTitle = arrayOf("Date", "Ship's time", "Latitude", "Longitude", "Location", "Notes")

    private data class Row(
        val date: String, val time: String, val lat: String, val lon: String,
        val location: String, val notes: String, val missing: Boolean,
        val ukInside: Boolean? = null,
    )

    fun defaultFileName(start: LocalDate, end: LocalDate) = "MidnightPositions_${start}_to_$end.pdf"

    fun export(ctx: Context, start: LocalDate, end: LocalDate, out: OutputStream) {
        val all = PositionRepository.all(ctx).filter {
            val d = it.localDate
            !d.isBefore(start) && !d.isAfter(end)
        }
        val byDate = all.groupBy { it.date }

        val rows = ArrayList<Row>()
        val summary = linkedMapOf<String, Int>()
        var recordedDays = 0
        var daysOutside = 0
        var daysInside = 0
        var d = start
        while (!d.isAfter(end)) {
            val list = byDate[d.toString()].orEmpty().sortedBy { it.time }
            val ds = d.format(Fmt.dateShort)
            if (list.isEmpty()) {
                rows.add(Row(ds, "", "—", "—", "No record", "", true))
            } else {
                recordedDays++
                val key = list.first().locationLabel.substringBefore(" – ").substringBefore(" (").trim()
                    .ifEmpty { "Unknown" }
                summary[key] = (summary[key] ?: 0) + 1
                val zoneOf = { e: com.chipsandmayo.midnightpositions.data.PositionEntry ->
                    if (e.latitude != null && e.longitude != null) CountryLocator.ukZone(ctx, e.latitude, e.longitude) else null
                }
                when (list.firstOrNull { it.hasPosition }?.let(zoneOf)?.inside) {
                    true -> daysInside++
                    false -> daysOutside++
                    null -> {}
                }
                list.forEach { e ->
                    val notes = listOfNotNull(
                        e.notes.takeIf { it.isNotBlank() },
                        if (e.source == EntrySource.MANUAL) "Manual entry" else null,
                        if (e.isPending) "UNCONFIRMED" else null,
                    ).joinToString("; ")
                    rows.add(
                        Row(
                            ds, "${e.time} ${e.utcOffset}",
                            e.latitude?.let { Coords.lat(it) } ?: "—",
                            e.longitude?.let { Coords.lon(it) } ?: "—",
                            e.locationLabel, notes, false, zoneOf(e)?.inside
                        )
                    )
                }
            }
            d = d.plusDays(1)
        }

        // paginate
        val pages = ArrayList<List<Row>>()
        var idx = 0
        do {
            val top = M + (if (pages.isEmpty()) HEADER_FIRST else HEADER_OTHER) + TABLE_HEAD
            val cap = ((BOTTOM - top) / ROW_H).toInt().coerceAtLeast(1)
            val n = minOf(cap, rows.size - idx)
            pages.add(rows.subList(idx, idx + n))
            idx += n
        } while (idx < rows.size)
        val lastTop = M + (if (pages.size == 1) HEADER_FIRST else HEADER_OTHER) + TABLE_HEAD + pages.last().size * ROW_H
        val extraPage = lastTop + 14f + SIG_BLOCK > BOTTOM
        val total = pages.size + if (extraPage) 1 else 0

        val totalDays = ChronoUnit.DAYS.between(start, end) + 1
        val summaryText = buildString {
            append("Period: $totalDays day(s), $recordedDays with a recorded position")
            if (summary.isNotEmpty()) {
                append(". By location: ")
                append(summary.entries.joinToString(", ") { "${it.key} ${it.value}" })
            }
            append(".")
            if (daysOutside + daysInside > 0) {
                append(" Midnights outside the UK 12 nm limit: $daysOutside; inside: $daysInside.")
            }
        }

        val doc = PdfDocument()
        for (p in 0 until total) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, p + 1).create())
            val c = page.canvas
            var y = if (p == 0) drawFirstHeader(ctx, c, start, end) else drawSmallHeader(ctx, c)
            if (p < pages.size) {
                y = drawTable(c, y, pages[p])
            }
            if (p == total - 1) {
                drawSignature(c, y + 14f, summaryText)
            }
            val foot = paint(8f, color = Color.GRAY)
            val ft = "Page ${p + 1} of $total"
            c.drawText(ft, (W - foot.measureText(ft)) / 2f, H - M + 6f, foot)
            doc.finishPage(page)
        }
        doc.writeTo(out)
        doc.close()
    }

    private fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = Paint().apply {
        isAntiAlias = true
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun drawFirstHeader(ctx: Context, c: Canvas, start: LocalDate, end: LocalDate): Float {
        val title = paint(18f, true)
        val label = paint(9f, true, Color.DKGRAY)
        val value = paint(10f)
        var y = M + 16f
        c.drawText("MIDNIGHT POSITION RECORD", M, y, title)
        y += 26f
        fun field(x: Float, yy: Float, l: String, v: String) {
            c.drawText(l, x, yy, label)
            c.drawText(v.ifBlank { "______________________" }, x + 70f, yy, value)
        }
        val mid = M + 270f
        field(M, y, "Seafarer:", AppSettings.text(ctx, AppSettings.KEY_NAME))
        field(mid, y, "Rank:", AppSettings.text(ctx, AppSettings.KEY_RANK))
        y += 18f
        field(M, y, "Vessel:", AppSettings.text(ctx, AppSettings.KEY_VESSEL))
        field(mid, y, "IMO No.:", AppSettings.text(ctx, AppSettings.KEY_IMO))
        y += 18f
        field(M, y, "Period:", "${start.format(Fmt.dateShort)} – ${end.format(Fmt.dateShort)}")
        field(mid, y, "Generated:", LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm", Locale.UK)))
        y += 16f
        c.drawText("GPS positions at ship's midnight, confirmed by the seafarer.", M, y, paint(8f, color = Color.GRAY))
        val legendY = y + 0f
        val gx = M + 290f
        c.drawText("Green = outside UK 12 nm", gx, legendY, paint(8f, true, Color.rgb(46, 125, 50)))
        c.drawText("Red = inside", gx + 105f, legendY, paint(8f, true, Color.rgb(198, 40, 40)))
        y += 10f
        c.drawLine(M, y, W - M, y, Paint().apply { color = Color.DKGRAY; strokeWidth = 1f })
        return M + HEADER_FIRST
    }

    private fun drawSmallHeader(ctx: Context, c: Canvas): Float {
        val p = paint(9f, color = Color.DKGRAY)
        val txt = listOf(
            "Midnight Position Record",
            AppSettings.text(ctx, AppSettings.KEY_NAME),
            AppSettings.text(ctx, AppSettings.KEY_VESSEL)
        ).filter { it.isNotBlank() }.joinToString("  ·  ")
        c.drawText(txt, M, M + 14f, p)
        c.drawLine(M, M + 22f, W - M, M + 22f, Paint().apply { color = Color.LTGRAY; strokeWidth = 1f })
        return M + HEADER_OTHER
    }

    private fun drawTable(c: Canvas, top: Float, rows: List<Row>): Float {
        val headBg = Paint().apply { color = Color.rgb(11, 29, 58) }
        val headTxt = paint(8.5f, true, Color.WHITE)
        val cell = paint(8.5f)
        val missing = paint(8.5f, color = Color.GRAY).apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }
        val red = paint(8.5f, true, Color.rgb(198, 40, 40))
        val green = paint(8.5f, true, Color.rgb(46, 125, 50))
        val zebra = Paint().apply { color = Color.rgb(242, 245, 250) }
        val grid = Paint().apply { color = Color.rgb(205, 210, 220); strokeWidth = 0.5f }

        c.drawRect(M, top, W - M, top + TABLE_HEAD, headBg)
        var x = M
        for (i in colW.indices) {
            c.drawText(colTitle[i], x + 4f, top + 13.5f, headTxt)
            x += colW[i]
        }
        var y = top + TABLE_HEAD
        rows.forEachIndexed { r, row ->
            if (r % 2 == 1) c.drawRect(M, y, W - M, y + ROW_H, zebra)
            val vals = arrayOf(row.date, row.time, row.lat, row.lon, row.location, row.notes)
            x = M
            for (i in colW.indices) {
                val p = when {
                    row.missing && i > 0 -> missing
                    (i == 2 || i == 3) && row.ukInside == true -> red
                    (i == 2 || i == 3) && row.ukInside == false -> green
                    else -> cell
                }
                c.drawText(fit(vals[i], p, colW[i] - 8f), x + 4f, y + 11.5f, p)
                x += colW[i]
            }
            y += ROW_H
            c.drawLine(M, y, W - M, y, grid)
        }
        return y
    }

    private fun drawSignature(c: Canvas, top: Float, summary: String) {
        var y = top
        val body = paint(9f)
        wrap(summary, body, W - 2 * M).forEach { line ->
            y += 12f
            c.drawText(line, M, y, body)
        }
        y += 18f
        val box = Paint().apply { style = Paint.Style.STROKE; color = Color.DKGRAY; strokeWidth = 1f }
        val label = paint(9.5f, true)
        val small = paint(8f, color = Color.GRAY)
        val line = Paint().apply { color = Color.GRAY; strokeWidth = 0.7f }

        val boxH = 150f
        c.drawRect(M, y, W - M, y + boxH, box)
        c.drawText("CERTIFIED CORRECT BY THE MASTER", M + 10f, y + 18f, label)

        val stampW = 140f
        val stampX = W - M - stampW - 10f
        c.drawRect(stampX, y + 28f, stampX + stampW, y + boxH - 10f, box)
        c.drawText("Ship's stamp", stampX + 8f, y + 42f, small)

        val lx = M + 10f
        val lineEnd = stampX - 20f
        var ly = y + 52f
        for (f in listOf("Master's name", "Signature", "Date")) {
            c.drawText(f, lx, ly, small)
            c.drawLine(lx + 80f, ly + 2f, lineEnd, ly + 2f, line)
            ly += 34f
        }

        y += boxH + 26f
        c.drawText("Seafarer's signature", M, y, small)
        c.drawLine(M + 100f, y + 2f, M + 300f, y + 2f, line)
    }

    private fun fit(text: String, p: Paint, width: Float): String {
        if (p.measureText(text) <= width) return text
        var t = text
        while (t.isNotEmpty() && p.measureText("$t…") > width) t = t.dropLast(1)
        return "$t…"
    }

    private fun wrap(text: String, p: Paint, width: Float): List<String> {
        val lines = ArrayList<String>()
        var cur = ""
        for (word in text.split(" ")) {
            val next = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureText(next) > width && cur.isNotEmpty()) {
                lines.add(cur); cur = word
            } else cur = next
        }
        if (cur.isNotEmpty()) lines.add(cur)
        return lines.take(4)
    }
}
