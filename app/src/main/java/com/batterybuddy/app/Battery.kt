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
) {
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
        get() = if (!charging) 0 else when {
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
            else -> "سريع جداً"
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
        return BatteryState(level, charging, full, if (charging) currentMa(ctx) else 0, temp)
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
        return ma.toInt().coerceIn(0, 20_000)
    }
}
