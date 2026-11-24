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

    fun captureHour(c: Context) = prefs(c).getInt("capture_hour", 0)
    fun captureMinute(c: Context) = prefs(c).getInt("capture_minute", 0)
    fun setCaptureTime(c: Context, h: Int, m: Int) =
        prefs(c).edit().putInt("capture_hour", h).putInt("capture_minute", m).apply()

    fun nextAlarm(c: Context): Long = prefs(c).getLong("next_alarm", 0L)
    fun setNextAlarm(c: Context, t: Long) = prefs(c).edit().putLong("next_alarm", t).apply()
}
