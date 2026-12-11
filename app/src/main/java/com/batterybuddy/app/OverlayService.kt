package com.batterybuddy.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * Draws the stickers on top of the status bar. An accessibility overlay is the
 * only kind of window an app may place over the status bar area.
 */
class OverlayService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private var wm: WindowManager? = null
    private var character: CharacterSticker? = null
    private var battery: BatterySticker? = null
    private var doneBtn: TextView? = null
    private var chargeScreen: ChargeScreenView? = null
    private lateinit var prefs: SharedPreferences
    private var alerts: Alerts? = null
    private var sounds: Sounds? = null
    private val handler = Handler(Looper.getMainLooper())
    private var screenOn = true
    private var lastIntent: Intent? = null
    private var last: BatteryState? = null
    private var foreground: String? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> { lastIntent = intent; refresh() }
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; applyRunning(); hideChargeScreen() }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; applyRunning(); refresh() }
            }
        }
    }

    /** Charging current is not broadcast, so poll it every 2s while charging. */
    private var polling = false
    private val poll = Runnable { polling = false; refresh() }
    private val closeChargeScreen = Runnable { hideChargeScreen() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = Prefs.get(this)
        prefs.edit().putBoolean(Prefs.EDIT, false).apply()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        screenOn = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        alerts = Alerts(this)

        val c = CharacterSticker(this)
        val b = BatterySticker(this)
        character = c; battery = b
        wm?.addView(c, params(Gravity.TOP or Gravity.LEFT))
        wm?.addView(b, params(Gravity.TOP or Gravity.RIGHT))
        attachDrag(c, leftAnchored = true)
        attachDrag(b, leftAnchored = false)

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        lastIntent = ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        prefs.registerOnSharedPreferenceChangeListener(this)

        c.reloadMedia(); b.reloadMedia()
        applySounds()
        applyPrefs()
        applyRunning()
        refresh()
    }

    private fun params(gravity: Int, w: Int = 0, h: Int = 0) = WindowManager.LayoutParams(
        w, h,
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
    private fun toDp(px: Int) = Math.round(px / resources.displayMetrics.density)

    // ---------- layout & visibility ----------

    private fun applyPrefs() {
        val c = character ?: return
        val b = battery ?: return
        val k = Prefs.size(prefs) / 100f
        val edit = Prefs.edit(prefs)

        layout(c, dp(54f * k), dp(52f * k), dp(Prefs.x1(prefs).toFloat()), dp(Prefs.y(prefs).toFloat()), edit)
        layout(b, dp(70f * k), dp(53f * k), dp(Prefs.x2(prefs).toFloat()), dp(Prefs.y2(prefs).toFloat()), edit)
        for (v in listOf<BaseSticker>(c, b)) {
            v.who = Prefs.character(prefs)
            v.color = Prefs.color(prefs)
            v.info = Prefs.info(prefs)
            v.editing = edit
        }
        showDoneButton(edit)
        applyVisibility()
    }

    private fun layout(v: View, w: Int, h: Int, x: Int, y: Int, touchable: Boolean) {
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return
        lp.width = w; lp.height = h; lp.x = x; lp.y = y
        lp.flags = if (touchable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        safeUpdate(v, lp)
    }

    private fun applyVisibility() {
        if (!::prefs.isInitialized) return
        val edit = Prefs.edit(prefs)
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hiddenByApp = foreground != null && foreground in Prefs.hiddenApps(prefs)
        val show = edit || (Prefs.enabled(prefs) && !(landscape && Prefs.hideLandscape(prefs)) && !hiddenByApp)
        val vis = if (show) View.VISIBLE else View.GONE
        character?.visibility = vis
        battery?.visibility = vis
        applyRunning()
    }

    private fun safeUpdate(v: View, lp: WindowManager.LayoutParams) {
        try { wm?.updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    private fun applyRunning() {
        character?.let { it.running = screenOn && it.visibility == View.VISIBLE }
        battery?.let { it.running = screenOn && it.visibility == View.VISIBLE }
    }

    private fun applySounds() {
        if (Prefs.sounds(prefs)) { if (sounds == null) sounds = Sounds(this) }
        else { sounds?.release(); sounds = null }
    }

    // ---------- drag mode ----------

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(v: View, leftAnchored: Boolean) {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        v.setOnTouchListener { view, e ->
            val lp = view.layoutParams as? WindowManager.LayoutParams ?: return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                    lp.x = (if (leftAnchored) ox + dx else ox - dx).coerceAtLeast(0)
                    lp.y = oy + dy
                    safeUpdate(view, lp)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    prefs.edit()
                        .putInt(if (leftAnchored) Prefs.X1 else Prefs.X2, toDp(lp.x))
                        .putInt(if (leftAnchored) Prefs.Y else Prefs.Y2, toDp(lp.y))
                        .apply()
                }
            }
            true
        }
    }

    private fun showDoneButton(show: Boolean) {
        if (show && doneBtn == null) {
            val t = TextView(this).apply {
                text = "✓  حفظ المكان"
                textSize = 17f
                setTextColor(Color.WHITE)
                setPadding(dp(22f), dp(12f), dp(22f), dp(12f))
                background = GradientDrawable().apply { cornerRadius = dp(26f).toFloat(); setColor(Color.parseColor("#FF5D8F")) }
                setOnClickListener { prefs.edit().putBoolean(Prefs.EDIT, false).apply() }
            }
            val lp = params(Gravity.CENTER, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            try { wm?.addView(t, lp); doneBtn = t } catch (_: Exception) { }
        } else if (!show && doneBtn != null) {
            try { wm?.removeView(doneBtn) } catch (_: Exception) { }
            doneBtn = null
        }
    }

    // ---------- full-screen charging animation ----------

    private fun showChargeScreen(s: BatteryState) {
        chargeScreen?.let { it.state = s; return }
        val v = ChargeScreenView(this).apply {
            who = Prefs.character(prefs); color = Prefs.color(prefs); state = s
            setCustom(Media.load(this@OverlayService, Slot.RUN) ?: Media.load(this@OverlayService, Slot.IDLE))
            alpha = 0f
            setOnClickListener { hideChargeScreen() }
        }
        val lp = params(Gravity.CENTER, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        try {
            wm?.addView(v, lp); chargeScreen = v
            v.animate().alpha(1f).setDuration(250).start()
            handler.removeCallbacks(closeChargeScreen)
            handler.postDelayed(closeChargeScreen, 4500)
        } catch (_: Exception) { }
    }

    private fun hideChargeScreen() {
        handler.removeCallbacks(closeChargeScreen)
        val v = chargeScreen ?: return
        chargeScreen = null
        v.animate().alpha(0f).setDuration(220).withEndAction {
            try { wm?.removeView(v) } catch (_: Exception) { }
        }.start()
    }

    // ---------- battery ----------

    private fun refresh() {
        val s = Battery.read(this, lastIntent)
        val prev = last
        last = s
        character?.state = s
        battery?.state = s
        chargeScreen?.state = s

        if (prev != null) {
            if (s.charging && !prev.charging) {
                if (Prefs.sounds(prefs)) sounds?.plug()
                if (Prefs.fullscreen(prefs) && screenOn && Prefs.enabled(prefs)) showChargeScreen(s)
            } else if (!s.charging && prev.charging) {
                if (Prefs.sounds(prefs)) sounds?.unplug()
                hideChargeScreen()
            }
            val nowFull = s.charging && (s.full || s.level >= 100)
            val wasFull = prev.charging && (prev.full || prev.level >= 100)
            if (nowFull && !wasFull && Prefs.sounds(prefs)) sounds?.full()
        }
        alerts?.check(s, prefs)

        if (s.charging && screenOn && !polling) {
            polling = true
            handler.postDelayed(poll, 2000)
        }
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
        when (key) {
            Prefs.MEDIA_VERSION -> { character?.reloadMedia(); battery?.reloadMedia() }
            Prefs.SOUNDS -> applySounds()
            else -> applyPrefs()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyVisibility()
    }

    /** Remembers the app in front so the sticker can hide in games and video apps. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::prefs.isInitialized || event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui") return
        val ime = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        if (ime != null && ime.startsWith("$pkg/")) return
        if (pkg != foreground) { foreground = pkg; applyVisibility() }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(receiver) } catch (_: Exception) { }
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(this)
        listOfNotNull<View>(character, battery, doneBtn, chargeScreen).forEach { v ->
            try { wm?.removeView(v) } catch (_: Exception) { }
        }
        character = null; battery = null; doneBtn = null; chargeScreen = null
        sounds?.release(); sounds = null
        super.onDestroy()
    }
}
