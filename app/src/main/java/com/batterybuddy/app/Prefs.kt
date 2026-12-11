package com.batterybuddy.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

/** All user settings in one place. */
object Prefs {
    const val FILE = "buddy"

    const val ENABLED = "enabled"
    const val CHARACTER = "character"   // cat | bun | bat
    const val COLOR = "color"
    const val SIZE = "size"             // percent 50..160
    const val Y = "y"                   // dp from top
    const val X1 = "x1"                 // dp from left edge (character sticker)
    const val X2 = "x2"                 // dp from right edge (battery sticker)
    const val SHOW_MA = "show_ma"
    const val MEDIA_VERSION = "media_version" // bumped when a custom file changes

    val COLORS = intArrayOf(
        Color.parseColor("#F7A8C0"),
        Color.parseColor("#8FE0C2"),
        Color.parseColor("#9CC8FF"),
        Color.parseColor("#D1B3FF"),
    )

    fun get(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun enabled(p: SharedPreferences) = p.getBoolean(ENABLED, true)
    fun character(p: SharedPreferences) = p.getString(CHARACTER, "cat") ?: "cat"
    fun color(p: SharedPreferences) = p.getInt(COLOR, COLORS[0])
    fun size(p: SharedPreferences) = p.getInt(SIZE, 100)
    fun y(p: SharedPreferences) = p.getInt(Y, 0)
    fun x1(p: SharedPreferences) = p.getInt(X1, 90)
    fun x2(p: SharedPreferences) = p.getInt(X2, 6)
    fun showMa(p: SharedPreferences) = p.getBoolean(SHOW_MA, true)
}
