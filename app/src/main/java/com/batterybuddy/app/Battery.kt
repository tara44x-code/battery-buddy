package com.batterybuddy.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs

/** A snapshot of the battery. */
data class BatteryState(
    val level: Int = 0,
    val charging: Boolean = false,
    val full: Boolean = false,
    val currentMa: Int = 0,
    val tempC: Float = 0f,
    val voltageMv: Int = 0,
    /** Minutes until full, or -1 when unknown / not charging. */
    val minutesToFull: Int = -1,
    /** Watts measured on the charger side (sysfs), or -1 when the phone hides it. */
    val inputW: Float = -1f,
) {
    /** Power going into the battery itself. */
    val batteryW: Float get() = currentMa * voltageMv / 1_000_000f

    /** Best number we have: charger side when readable, otherwise battery side. */
    val watts: Float get() = if (inputW > 0f) inputW else batteryW

    fun wattsText() = String.format(java.util.Locale.US, "%.1fW", watts)

    fun timeText(): String = when {
        !charging -> ""
        full || level >= 100 -> "مكتمل"
        minutesToFull < 0 -> "..."
        minutesToFull < 60 -> "${minutesToFull}د"
        else -> "${minutesToFull / 60}س ${minutesToFull % 60}د"
    }

    /** The short line shown under the character, by the user's choice. */
    fun infoLine(mode: String): String = if (!charging) "" else when (mode) {
        "ma" -> "$currentMa mA"
        "w" -> wattsText()
        "time" -> timeText()
        else -> ""
    }

    val mood: Mood
        get() = when {
            charging && (full || level >= 100) -> Mood.CHEER
            charging -> Mood.RUN
            level <= 5 -> Mood.SLEEP
            level <= 20 -> Mood.TIRED
            else -> Mood.IDLE
        }

    /** 1..4 bars of charging speed, 0 when not charging. */
    val speedBars: Int
        get() = if (!charging) 0 else if (voltageMv > 0) when {
            watts < 7f -> 1
            watts < 15f -> 2
            watts < 30f -> 3
            else -> 4
        } else when {
            currentMa < 900 -> 1
            currentMa < 2000 -> 2
            currentMa < 3500 -> 3
            else -> 4
        }

    val speedLabel: String
        get() = when (speedBars) {
            0 -> "غير مشبوك"
            1 -> "بطيء"
            2 -> "عادي"
            3 -> "سريع"
            else -> if (watts >= 45f) "خارق ⚡" else "سريع جداً"
        }
}

enum class Mood { IDLE, RUN, CHEER, TIRED, SLEEP }

object Battery {
    /** Reads everything; [intent] may be a fresh ACTION_BATTERY_CHANGED broadcast. */
    fun read(ctx: Context, intent: Intent? = null): BatteryState {
        val i = intent ?: ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return BatteryState()
        val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val level = if (lvl < 0) 0 else (lvl * 100 / scale)
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
        val full = status == BatteryManager.BATTERY_STATUS_FULL
        val mv = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0).let { if (it in 1..100) it * 1000 else it }
        val ma = if (charging) currentMa(ctx) else 0
        val inW = if (charging) PowerFiles.inputWatts() ?: -1f else -1f
        return BatteryState(level, charging, full, ma, temp, mv, if (charging) minutesToFull(ctx, level, ma) else -1, inW)
    }

    /**
     * Android's own estimate first; otherwise remaining capacity / current.
     */
    fun minutesToFull(ctx: Context, level: Int, ma: Int): Int {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return -1
        val ms = bm.computeChargeTimeRemaining()
        if (ms > 0) return (ms / 60_000).toInt()
        if (ma < 50 || level <= 0 || level >= 100) return -1
        val counter = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) // µAh
        if (counter <= 0 || counter == Int.MIN_VALUE) return -1
        val nowMah = counter / 1000f
        val fullMah = nowMah * 100f / level
        val left = (fullMah - nowMah).coerceAtLeast(0f)
        // charging slows down near the top, so pad the estimate a little
        return (left / ma * 60f * 1.15f).toInt()
    }

    /**
     * Charging current in mA. Android reports microamps, but some phones report
     * milliamps and some use a negative sign while charging, so we normalise.
     */
    fun currentMa(ctx: Context): Int {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return 0
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (raw == Int.MIN_VALUE || raw == 0) return 0
        val a = abs(raw.toLong())
        val ma = if (a > 20_000) a / 1000 else a
        val k = Prefs.currentFactor(Prefs.get(ctx))
        return (ma * k).toInt().coerceIn(0, 40_000)
    }
}
