package com.chipsandmayo.midnightpositions.scan

import java.time.LocalDate

/** One position found in scanned text. [date] is null when the row had no readable date. */
data class ParsedRow(
    val date: LocalDate?,
    val time: String?,
    val offset: String?,
    val lat: Double,
    val lon: Double,
    val raw: String,
)

/**
 * Pulls dates and positions out of OCR text. Handles the usual ways positions are written in
 * logbooks: 12°34.567'N, 12 34.5 N, 12-34.5N, N 12°34.5', 12°34'20"N, 12.5762°N, 1234.56N
 * (NMEA) and signed decimal pairs (12.5762, -45.2051). Dates: 24 Nov 2026, Nov 24 2026,
 * 24/11/2026 (day first), 2026-11-24, 24.11.26.
 */
object PositionParser {

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )
    private const val MON = "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?"

    private val reIso = Regex("(?<!\\d)(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?!\\d)")
    private val reDayMonYear = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[\\s\\-/.]*$MON[\\s\\-/.,]*(\\d{4}|\\d{2})(?![\\d°'.,:])", RegexOption.IGNORE_CASE)
    private val reMonDayYear = Regex("(?<![a-z])$MON\\s*(\\d{1,2})(?:st|nd|rd|th)?,?\\s+(\\d{4})(?!\\d)", RegexOption.IGNORE_CASE)
    private val reNumeric = Regex("(?<![\\d.])(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{4}|\\d{2})(?![\\d°'.:;])(?!\\s?[NSEW](?![A-Za-z]))")
    private val reDayMon = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[\\s\\-/.]*$MON(?![a-z])", RegexOption.IGNORE_CASE)

    private val reOffset = Regex("(?:(?:UTC|GMT)\\s*([+-]\\s*\\d{1,2}(?::?\\d{2})?))|(?<![\\d.])([+-]\\d{2}:\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)
    private val reTime = Regex("(?<![\\d.])([01]?\\d|2[0-3])[:h]([0-5]\\d)(?![\\d°']|[:;.]\\d)(?:\\s*(?:hrs|hr|h|LT|SMT))?", RegexOption.IGNORE_CASE)

    private class Coord(val value: Double, val range: IntRange)

    fun parse(rows: List<String>, today: LocalDate = LocalDate.now()): List<ParsedRow> {
        val clean = rows.map { normalise(it) }.filter { it.isNotBlank() }
        val out = ArrayList<ParsedRow>()
        var lastDateOnly: LocalDate? = null
        var i = 0
        while (i < clean.size) {
            var found: ParsedRow? = null
            var used = 1
            for (span in 1..3) {
                if (i + span > clean.size) break
                val text = clean.subList(i, i + span).joinToString("   ")
                val r = parseLine(text, today)
                if (r != null) { found = r; used = span; break }
                // don't glue a row onto one that already holds a whole position of its own
                if (span == 1 && extractDate(text, today) != null && !hasAnyCoord(text)) break
            }
            if (found != null) {
                out.add(if (found.date == null && lastDateOnly != null) found.copy(date = lastDateOnly) else found)
                lastDateOnly = null
                i += used
            } else {
                extractDate(clean[i], today)?.let { lastDateOnly = it.first }
                i++
            }
        }
        return out
    }

    fun parseLine(input: String, today: LocalDate = LocalDate.now()): ParsedRow? {
        var s = normalise(input)
        val dateHit = extractDate(s, today)
        if (dateHit != null) s = blank(s, dateHit.second)

        var offset: String? = null
        reOffset.find(s)?.let { m ->
            offset = normaliseOffset(m.groupValues[1].ifEmpty { m.groupValues[2] })
            if (offset != null) s = blank(s, m.range)
        }
        var time: String? = null
        reTime.find(s)?.let { m ->
            time = String.format("%02d:%s", m.groupValues[1].toInt(), m.groupValues[2])
            s = blank(s, m.range)
        }

        var lat = findCoord(s, true)
        var lon = lat?.let { findCoord(blank(s, it.range), false) }
        if (lat == null || lon == null) {
            val pair = decimalPair(s) ?: return null
            lat = pair.first; lon = pair.second
        }
        return ParsedRow(dateHit?.first, time, offset, lat.value, lon.value, input.trim())
    }

    private fun hasAnyCoord(s: String) = findCoord(s, true) != null || findCoord(s, false) != null

    // ---------- normalising ----------

    fun normalise(s: String): String {
        var t = s
            .replace('º', '°').replace('˚', '°').replace('◦', '°').replace('⁰', '°')
            .replace('’', '\'').replace('‘', '\'').replace('′', '\'').replace('´', '\'').replace('`', '\'')
            .replace('″', '"').replace('”', '"').replace('“', '"').replace("''", "\"")
            .replace('–', '-').replace('—', '-').replace('−', '-')
        // common OCR slips inside numbers: O→0, l/I/|→1 (only in tokens that contain a digit)
        t = Regex("[0-9OoIl|°'.,]+").replace(t) { m ->
            val v = m.value
            if (v.any { it.isDigit() }) v.replace('O', '0').replace('o', '0').replace('I', '1').replace('l', '1').replace('|', '1')
            else v
        }
        // decimal comma and stray spaces around the decimal point
        t = t.replace(Regex("(?<=\\d),(?=\\d)"), ".").replace(Regex("(?<=\\d) ?\\. ?(?=\\d)"), ".")
        return t
    }

    private fun blank(s: String, r: IntRange): String {
        val sb = StringBuilder(s)
        for (k in r) if (k in sb.indices) sb.setCharAt(k, ' ')
        return sb.toString()
    }

    private fun normaliseOffset(raw: String): String? {
        val m = Regex("([+-])\\s*(\\d{1,2})(?::?(\\d{2}))?").matchEntire(raw.trim()) ?: return null
        val h = m.groupValues[2].toInt()
        val mm = m.groupValues[3].ifEmpty { "00" }.toInt()
        if (h > 14 || mm > 59) return null
        return String.format("%s%02d:%02d", m.groupValues[1], h, mm)
    }

    // ---------- dates ----------

    private fun mkDate(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()

    private fun year(raw: String): Int {
        val y = raw.toInt()
        return if (raw.length <= 2) 2000 + y else y
    }

    fun extractDate(s: String, today: LocalDate = LocalDate.now()): Pair<LocalDate, IntRange>? {
        reIso.find(s)?.let { m ->
            mkDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it to m.range }
        }
        reDayMonYear.find(s)?.let { m ->
            val mon = MONTHS[m.groupValues[2].lowercase().take(3)]
            if (mon != null) mkDate(year(m.groupValues[3]), mon, m.groupValues[1].toInt())?.let { return it to m.range }
        }
        reMonDayYear.find(s)?.let { m ->
            val mon = MONTHS[m.groupValues[1].lowercase().take(3)]
            if (mon != null) mkDate(m.groupValues[3].toInt(), mon, m.groupValues[2].toInt())?.let { return it to m.range }
        }
        reNumeric.find(s)?.let { m ->
            var d = m.groupValues[1].toInt()
            var mo = m.groupValues[2].toInt()
            if (mo > 12 && d <= 12) { val t = d; d = mo; mo = t } // US style
            mkDate(year(m.groupValues[3]), mo, d)?.let { return it to m.range }
        }
        reDayMon.find(s)?.let { m ->
            val mon = MONTHS[m.groupValues[2].lowercase().take(3)]
            if (mon != null) {
                var dt = mkDate(today.year, mon, m.groupValues[1].toInt())
                if (dt != null && dt.isAfter(today.plusDays(1))) dt = dt.minusYears(1)
                if (dt != null) return dt to m.range
            }
        }
        return null
    }

    // ---------- coordinates ----------

    private fun num(s: String) = s.replace(',', '.').toDouble()

    private fun dms(d: String, m: String, sec: String, hemi: String): Pair<Double, Char>? {
        val mm = num(m); val ss = num(sec)
        if (mm >= 60 || ss >= 60) return null
        return (d.toInt() + mm / 60 + ss / 3600) to hemi[0]
    }

    /** Any single position written in DD, DDM or DMS (e.g. pasted from a log). Returns lat to lon. */
    fun parseCoordinates(text: String): Pair<Double, Double>? {
        val s = normalise(text)
        val lat = findCoord(s, true)
        val lon = lat?.let { findCoord(blank(s, it.range), false) }
        if (lat != null && lon != null) return lat.value to lon.value
        val pair = decimalPair(s) ?: return null
        return pair.first.value to pair.second.value
    }

    private fun findCoord(s: String, isLat: Boolean): Coord? {
        val h = if (isLat) "[NS]" else "[EW]"
        val d = if (isLat) "\\d{1,2}" else "\\d{1,3}"
        val nd = if (isLat) "\\d{2}" else "\\d{3}"
        val max = if (isLat) 90.0 else 180.0
        val noLetterAfter = "(?![A-Za-z])"
        val noLetterBefore = "(?<![A-Za-z])"
        val noNumBefore = "(?<![\\d.])"

        data class P(val re: Regex, val build: (MatchResult) -> Pair<Double, Char>?)

        val patterns = listOf(
            // DMS with symbols or separators: 12°34'20.5"N  54;29;50.07626N  54:29:50N  54° 29' 50"N
            P(Regex("$noNumBefore($d)\\s*[°;:]\\s*(\\d{1,2})\\s*['′;:]\\s*(\\d{1,2}(?:\\.\\d+)?)\\s*\"?\\s*($h)$noLetterAfter")) {
                dms(it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4])
            },
            // DMS with spaces only, seconds marked: 12 34 20.5" N
            P(Regex("$noNumBefore($d)\\s+(\\d{1,2})\\s+(\\d{1,2}(?:\\.\\d+)?)\\s*\"\\s*($h)$noLetterAfter")) {
                dms(it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4])
            },
            // DDM: 12°34.567'N  /  12 34.5 N  /  12-34.5N  /  12;34.5N
            P(Regex("$noNumBefore($d)\\s*(?:[°;:]\\s*|\\s+|-)(\\d{1,2}(?:\\.\\d+)?)\\s*['′]?\\s*($h)$noLetterAfter")) {
                val m = num(it.groupValues[2])
                if (m >= 60) null else (it.groupValues[1].toInt() + m / 60) to it.groupValues[3][0]
            },
            // 12.5762°N / 12.5762 N
            P(Regex("$noNumBefore($d\\.\\d+)\\s*°?\\s*($h)$noLetterAfter")) {
                num(it.groupValues[1]) to it.groupValues[2][0]
            },
            // 12° N (whole degrees)
            P(Regex("$noNumBefore($d)\\s*°\\s*($h)$noLetterAfter")) {
                it.groupValues[1].toDouble() to it.groupValues[2][0]
            },
            // NMEA 1234.567N
            P(Regex("$noNumBefore($nd)(\\d{2}\\.\\d+)\\s*($h)$noLetterAfter")) {
                val m = num(it.groupValues[2])
                if (m >= 60) null else (it.groupValues[1].toInt() + m / 60) to it.groupValues[3][0]
            },
            // DMS, hemisphere first: N 54°29'50.1"  /  N54;29;50.1
            P(Regex("$noLetterBefore($h)\\s*($d)\\s*[°;:]\\s*(\\d{1,2})\\s*['′;:]\\s*(\\d{1,2}(?:\\.\\d+)?)\\s*\"?")) {
                dms(it.groupValues[2], it.groupValues[3], it.groupValues[4], it.groupValues[1])
            },
            // DDM, hemisphere first: N 12°34.567'
            P(Regex("$noLetterBefore($h)\\s*($d)\\s*(?:[°;:]\\s*|\\s+|-)(\\d{1,2}(?:\\.\\d+)?)\\s*['′]?")) {
                val m = num(it.groupValues[3])
                if (m >= 60) null else (it.groupValues[2].toInt() + m / 60) to it.groupValues[1][0]
            },
            // DD, hemisphere first: N 54.4972
            P(Regex("$noLetterBefore($h)\\s*($d\\.\\d+)\\s*°?(?![\\d.'])")) {
                num(it.groupValues[2]) to it.groupValues[1][0]
            },
        )
        for (p in patterns) {
            for (m in p.re.findAll(s)) {
                val (v, hemi) = p.build(m) ?: continue
                if (v > max) continue
                val signed = if (hemi == 'S' || hemi == 'W') -v else v
                return Coord(signed, m.range)
            }
        }
        return null
    }

    private fun decimalPair(s: String): Pair<Coord, Coord>? {
        val m = Regex("(?<![\\d.])(-?\\d{1,2}\\.\\d{3,})\\s*[,;/ ]\\s*(-?\\d{1,3}\\.\\d{3,})(?![\\d.])").find(s) ?: return null
        val a = m.groupValues[1].toDouble()
        val b = m.groupValues[2].toDouble()
        if (kotlin.math.abs(a) > 90 || kotlin.math.abs(b) > 180) return null
        return Coord(a, m.groups[1]!!.range) to Coord(b, m.groups[2]!!.range)
    }
}
