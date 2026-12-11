package com.batterybuddy.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

/** All user settings in one place. */
object Prefs {
    const val FILE = "buddy"

    const val ENABLED = "enabled"
    const val CHARACTER = "character"
    const val COLOR = "color"
    const val SIZE = "size"             // percent 50..160
    const val Y = "y"                   // dp from top (character sticker)
    const val Y2 = "y2"                 // dp from top (battery sticker)
    const val X1 = "x1"                 // dp from left edge (character sticker)
    const val X2 = "x2"                 // dp from right edge (battery sticker)
    const val INFO = "info"             // ma | w | time | none : line under the character
    const val MEDIA_VERSION = "media_version"
    const val EDIT = "edit"             // drag mode on/off

    const val HIDE_LANDSCAPE = "hide_landscape"
    const val HIDDEN_APPS = "hidden_apps"
    const val SOUNDS = "sounds"
    const val FULLSCREEN = "fullscreen"
    const val ALERT_LIMIT = "alert_limit"
    const val LIMIT = "limit"
    const val ALERT_FULL = "alert_full"
    const val ALERT_TEMP = "alert_temp"
    const val TEMP_MAX = "temp_max"
    const val DUAL = "dual_cell"        // phone reports half the current (two cells)
    const val CAL = "calibration"       // extra multiplier in percent, 50..300

    val COLORS = listOf(
        "#F7A8C0", "#FF5D8F", "#FF3B3B", "#FF8A3D", "#FFC93C", "#C6F432",
        "#39FF9F", "#8FE0C2", "#3DD6F5", "#9CC8FF", "#2B6CFF", "#B06BFF",
    ).map { Color.parseColor(it) }

    /** Characters shown in the picker: id to Arabic name. */
    val CHARACTERS = listOf(
        "hunter" to "صياد الشياطين", "knight" to "فارس الجمجمة",
        "shadow" to "قاتل الظل", "cyber" to "جندي السايبر",
        "cat" to "قطة", "bun" to "أرنب", "bat" to "بطارية بوجه",
    )

    fun get(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun enabled(p: SharedPreferences) = p.getBoolean(ENABLED, true)
    fun character(p: SharedPreferences) = p.getString(CHARACTER, "cat") ?: "cat"
    fun color(p: SharedPreferences) = p.getInt(COLOR, COLORS[0])
    fun size(p: SharedPreferences) = p.getInt(SIZE, 100)
    fun y(p: SharedPreferences) = p.getInt(Y, 0)
    fun y2(p: SharedPreferences) = p.getInt(Y2, p.getInt(Y, 0))
    fun x1(p: SharedPreferences) = p.getInt(X1, 90)
    fun x2(p: SharedPreferences) = p.getInt(X2, 6)
    fun info(p: SharedPreferences): String =
        p.getString(INFO, null) ?: if (p.getBoolean("show_ma", true)) "ma" else "none"
    fun edit(p: SharedPreferences) = p.getBoolean(EDIT, false)

    fun hideLandscape(p: SharedPreferences) = p.getBoolean(HIDE_LANDSCAPE, true)
    fun hiddenApps(p: SharedPreferences): Set<String> = p.getStringSet(HIDDEN_APPS, emptySet()) ?: emptySet()
    fun sounds(p: SharedPreferences) = p.getBoolean(SOUNDS, false)
    fun fullscreen(p: SharedPreferences) = p.getBoolean(FULLSCREEN, true)
    fun alertLimit(p: SharedPreferences) = p.getBoolean(ALERT_LIMIT, false)
    fun limit(p: SharedPreferences) = p.getInt(LIMIT, 80)
    fun alertFull(p: SharedPreferences) = p.getBoolean(ALERT_FULL, true)
    fun alertTemp(p: SharedPreferences) = p.getBoolean(ALERT_TEMP, true)
    fun tempMax(p: SharedPreferences) = p.getInt(TEMP_MAX, 42)
    fun dual(p: SharedPreferences) = p.getBoolean(DUAL, false)
    fun cal(p: SharedPreferences) = p.getInt(CAL, 100)

    /** What the raw current from Android gets multiplied by. */
    fun currentFactor(p: SharedPreferences) = (if (dual(p)) 2f else 1f) * cal(p) / 100f
}
