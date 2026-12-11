package com.batterybuddy.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** Smart notifications: charge limit, full, too hot. Each fires once per episode. */
class Alerts(private val ctx: Context) {
    companion object {
        const val CHANNEL = "alerts"
        private const val ID_LIMIT = 1
        private const val ID_FULL = 2
        private const val ID_TEMP = 3
    }

    private var limitSent = false
    private var fullSent = false
    private var tempSent = false

    init {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL, "تنبيهات البطارية", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "حد الشحن، اكتمال الشحن، والحرارة العالية"
            },
        )
    }

    fun check(s: BatteryState, p: SharedPreferences) {
        if (!s.charging) { limitSent = false; fullSent = false }
        if (s.tempC < Prefs.tempMax(p) - 2) tempSent = false

        if (s.charging && Prefs.alertLimit(p) && !limitSent && s.level >= Prefs.limit(p) && s.level < 100) {
            limitSent = true
            post(ID_LIMIT, "وصل ${s.level}% 🔌", "افصل الشاحن هسه حتى تحافظ على صحة البطارية.")
        }
        if (s.charging && Prefs.alertFull(p) && !fullSent && (s.full || s.level >= 100)) {
            fullSent = true
            post(ID_FULL, "اكتمل الشحن ✅", "البطارية 100%. تكدر تفصل الشاحن.")
        }
        if (Prefs.alertTemp(p) && !tempSent && s.tempC >= Prefs.tempMax(p)) {
            tempSent = true
            val tail = if (s.charging) "افصل الشاحن وخلّي الهاتف يبرد." else "خلّي الهاتف يرتاح شوية."
            post(ID_TEMP, "البطارية حارة 🌡 ${"%.1f".format(java.util.Locale.US, s.tempC)}°", tail)
        }
    }

    private fun post(id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try { ctx.getSystemService(NotificationManager::class.java)?.notify(id, n) } catch (_: SecurityException) { }
    }
}

/** Short chimes for plug / unplug / full. */
class Sounds(ctx: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()
    private val plug = pool.load(ctx, R.raw.plug, 1)
    private val unplug = pool.load(ctx, R.raw.unplug, 1)
    private val full = pool.load(ctx, R.raw.full, 1)

    fun plug() = pool.play(plug, 0.8f, 0.8f, 1, 0, 1f)
    fun unplug() = pool.play(unplug, 0.8f, 0.8f, 1, 0, 1f)
    fun full() = pool.play(full, 0.8f, 0.8f, 1, 0, 1f)
    fun release() = pool.release()
}
