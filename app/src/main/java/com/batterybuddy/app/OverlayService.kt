package com.batterybuddy.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

/**
 * Draws the two stickers on top of the status bar. An accessibility overlay is
 * the only kind of window an app may place over the status bar area.
 */
class OverlayService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private var wm: WindowManager? = null
    private var character: CharacterSticker? = null
    private var battery: BatterySticker? = null
    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var screenOn = true
    private var lastIntent: Intent? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> { lastIntent = intent; refresh() }
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; applyRunning() }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; applyRunning(); refresh() }
            }
        }
    }

    /** Charging current is not broadcast, so poll it every 2s while charging. */
    private var polling = false
    private val poll = Runnable {
        polling = false
        refresh()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = Prefs.get(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        screenOn = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive

        val c = CharacterSticker(this)
        val b = BatterySticker(this)
        character = c; battery = b
        wm?.addView(c, params(Gravity.TOP or Gravity.LEFT))
        wm?.addView(b, params(Gravity.TOP or Gravity.RIGHT))

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        lastIntent = ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        prefs.registerOnSharedPreferenceChangeListener(this)

        c.reloadMedia(); b.reloadMedia()
        applyPrefs()
        applyRunning()
        refresh()
    }

    private fun params(gravity: Int) = WindowManager.LayoutParams(
        0, 0,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        this.gravity = gravity
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        else
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    private fun applyPrefs() {
        val c = character ?: return
        val b = battery ?: return
        val k = Prefs.size(prefs) / 100f
        val y = dp(Prefs.y(prefs).toFloat())
        val vis = if (Prefs.enabled(prefs)) View.VISIBLE else View.GONE

        (c.layoutParams as? WindowManager.LayoutParams)?.let {
            it.width = dp(54f * k); it.height = dp(52f * k)
            it.x = dp(Prefs.x1(prefs).toFloat()); it.y = y
            safeUpdate(c, it)
        }
        (b.layoutParams as? WindowManager.LayoutParams)?.let {
            it.width = dp(70f * k); it.height = dp(53f * k)
            it.x = dp(Prefs.x2(prefs).toFloat()); it.y = y
            safeUpdate(b, it)
        }
        for (v in listOf<BaseSticker>(c, b)) {
            v.visibility = vis
            v.who = Prefs.character(prefs)
            v.color = Prefs.color(prefs)
            v.showMa = Prefs.showMa(prefs)
        }
    }

    private fun safeUpdate(v: View, lp: WindowManager.LayoutParams) {
        try { wm?.updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    private fun applyRunning() {
        character?.running = screenOn
        battery?.running = screenOn
    }

    private fun refresh() {
        val s = Battery.read(this, lastIntent)
        character?.state = s
        battery?.state = s
        if (s.charging && screenOn && !polling) {
            polling = true
            handler.postDelayed(poll, 2000)
        }
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
        if (key == Prefs.MEDIA_VERSION) {
            character?.reloadMedia(); battery?.reloadMedia()
        } else {
            applyPrefs()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(receiver) } catch (_: Exception) { }
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(this)
        listOfNotNull(character, battery).forEach { v -> try { wm?.removeView(v) } catch (_: Exception) { } }
        character = null; battery = null
        super.onDestroy()
    }
}
