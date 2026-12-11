package com.batterybuddy.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import java.io.File

/**
 * Reads the charger side where the phone allows it (/sys/class/power_supply),
 * and builds a full raw report so readings can be checked against the real phone.
 */
object PowerFiles {
    private val ROOT = File("/sys/class/power_supply")
    private val INPUT_HINTS = listOf("usb", "ac", "charger", "main", "wireless", "pc_port", "dc", "wls")

    private fun readLong(f: File): Long? = try {
        if (!f.canRead()) null else f.readText().trim().toLongOrNull()
    } catch (_: Exception) { null }

    /** Volts from µV, mV or V. */
    fun volts(raw: Long): Float = when {
        raw > 100_000 -> raw / 1_000_000f
        raw > 1_000 -> raw / 1000f
        else -> raw.toFloat()
    }

    /** Amps from µA or mA (absolute). */
    fun amps(raw: Long): Float {
        val a = kotlin.math.abs(raw)
        return if (a > 20_000) a / 1_000_000f else a / 1000f
    }

    /**
     * Watts coming in from the charger, from the first input supply that exposes
     * a readable voltage and current. Null when the phone hides them.
     */
    fun inputWatts(): Float? {
        val dirs = try { ROOT.listFiles() } catch (_: Exception) { null } ?: return null
        var best: Float? = null
        for (d in dirs) {
            val n = d.name.lowercase()
            if (INPUT_HINTS.none { n.contains(it) }) continue
            val online = readLong(File(d, "online"))
            if (online != null && online == 0L) continue
            val v = readLong(File(d, "voltage_now")) ?: continue
            val c = readLong(File(d, "current_now")) ?: readLong(File(d, "input_current_now")) ?: continue
            val w = volts(v) * amps(c)
            if (w in 0.3f..300f && (best == null || w > best)) best = w
        }
        return best
    }

    /** Every readable number under power_supply, for the report. */
    fun dump(): String {
        val dirs = try { ROOT.listFiles() } catch (_: Exception) { null }
            ?: return "power_supply: ممنوع القراءة على هذا الجهاز\n"
        val keys = listOf(
            "online", "type", "real_type", "status", "capacity", "voltage_now", "current_now", "current_avg",
            "input_current_now", "input_current_limit", "power_now", "constant_charge_current", "voltage_max",
            "temp", "fast_charge", "charge_type", "cell_count",
        )
        val sb = StringBuilder()
        for (d in dirs.sortedBy { it.name }) {
            val vals = keys.mapNotNull { k ->
                val f = File(d, k)
                val t = try { if (f.canRead()) f.readText().trim() else null } catch (_: Exception) { null }
                t?.takeIf { it.isNotEmpty() && it.length < 40 }?.let { "$k=$it" }
            }
            sb.append("[${d.name}] ").append(if (vals.isEmpty()) "(مقفول)" else vals.joinToString(" ")).append('\n')
        }
        return sb.toString()
    }
}

object Diagnostics {
    fun report(ctx: Context): String {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val p = Prefs.get(ctx)
        val s = Battery.read(ctx, i)
        fun prop(id: Int) = bm.getIntProperty(id).let { if (it == Int.MIN_VALUE) "—" else it.toString() }
        val extras = i?.extras
        val maxI = extras?.getInt("max_charging_current", -1) ?: -1
        val maxV = extras?.getInt("max_charging_voltage", -1) ?: -1
        val negotiated = if (maxI > 0 && maxV > 0) "%.1fW".format(java.util.Locale.US, maxI / 1e6f * (maxV / 1e6f)) else "—"
        return buildString {
            append("Battery Buddy ${versionOf(ctx)}\n")
            append("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) Android ${Build.VERSION.RELEASE}\n\n")
            append("— BatteryManager —\n")
            append("CURRENT_NOW raw=${prop(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)}\n")
            append("CURRENT_AVERAGE raw=${prop(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)}\n")
            append("CHARGE_COUNTER=${prop(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)} CAPACITY=${prop(BatteryManager.BATTERY_PROPERTY_CAPACITY)}\n")
            append("EXTRA_VOLTAGE=${i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)} PLUGGED=${i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)} STATUS=${i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)}\n")
            append("max_charging_current=$maxI max_charging_voltage=$maxV → $negotiated\n")
            append("chargeTimeRemaining=${bm.computeChargeTimeRemaining()}\n\n")
            append("— التطبيق يعرض —\n")
            append("${s.level}% ${s.currentMa}mA ${s.wattsText()} ${s.voltageMv}mV dual=${Prefs.dual(p)} cal=${Prefs.cal(p)}\n")
            append("شاحن (sysfs)=${PowerFiles.inputWatts()?.let { "%.1fW".format(java.util.Locale.US, it) } ?: "غير متاح"}\n\n")
            append("— power_supply —\n")
            append(PowerFiles.dump())
        }
    }

    private fun versionOf(ctx: Context) = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
    } catch (_: Exception) { "?" }
}
