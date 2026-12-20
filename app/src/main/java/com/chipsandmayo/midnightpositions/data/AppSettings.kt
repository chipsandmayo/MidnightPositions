package com.chipsandmayo.midnightpositions.data

import android.content.Context

object AppSettings {
    const val THEME_SYSTEM = "system"
    const val THEME_LIGHT = "light"
    const val THEME_DARK = "dark"

    const val KEY_NAME = "seafarer_name"
    const val KEY_RANK = "rank"
    const val KEY_VESSEL = "vessel"
    const val KEY_IMO = "imo"

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun theme(c: Context): String = prefs(c).getString("theme", THEME_SYSTEM) ?: THEME_SYSTEM
    fun setTheme(c: Context, v: String) = prefs(c).edit().putString("theme", v).apply()

    fun text(c: Context, key: String): String = prefs(c).getString(key, "") ?: ""
    fun setText(c: Context, key: String, v: String) = prefs(c).edit().putString(key, v).apply()

    fun coordFormat(c: Context): CoordFormat =
        runCatching { CoordFormat.valueOf(prefs(c).getString("coord_format", "DDM")!!) }.getOrDefault(CoordFormat.DDM)
    fun setCoordFormat(c: Context, f: CoordFormat) {
        prefs(c).edit().putString("coord_format", f.name).apply()
        Coords.format = f
    }

    fun captureHour(c: Context) = prefs(c).getInt("capture_hour", 0)
    fun captureMinute(c: Context) = prefs(c).getInt("capture_minute", 0)
    fun setCaptureTime(c: Context, h: Int, m: Int) =
        prefs(c).edit().putInt("capture_hour", h).putInt("capture_minute", m).apply()

    /** version of the terms the user accepted (0 = not yet) */
    const val TERMS_VERSION = 1
    fun termsAccepted(c: Context) = prefs(c).getInt("terms_version", 0) >= TERMS_VERSION
    fun setTermsAccepted(c: Context) = prefs(c).edit().putInt("terms_version", TERMS_VERSION).apply()

    /** clears everything the user typed into Settings (keeps theme and terms acceptance) */
    fun clearPersonal(c: Context) = prefs(c).edit()
        .remove(KEY_NAME).remove(KEY_RANK).remove(KEY_VESSEL).remove(KEY_IMO).apply()

    fun nextAlarm(c: Context): Long = prefs(c).getLong("next_alarm", 0L)
    fun setNextAlarm(c: Context, t: Long) = prefs(c).edit().putLong("next_alarm", t).apply()
}
