package com.batterybuddy.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.View

/** Big charging animation shown for a few seconds when the charger is plugged in. */
class ChargeScreenView(ctx: Context) : View(ctx) {
    var state = BatteryState()
        set(v) { field = v; invalidate() }
    var who = "cat"
    var color = Prefs.COLORS[0]
    private var custom: Drawable? = null
    private val painter = CharacterPainter()
    private val t0 = SystemClock.uptimeMillis()
    private val t get() = (SystemClock.uptimeMillis() - t0) / 1000f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val r = RectF()

    fun setCustom(d: Drawable?) {
        custom = d
        d?.callback = this
        (d as? AnimatedImageDrawable)?.start()
    }

    override fun verifyDrawable(d: Drawable): Boolean = d === custom || super.verifyDrawable(d)

    override fun onDetachedFromWindow() {
        (custom as? AnimatedImageDrawable)?.stop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Color.argb(235, 12, 13, 20))

        // ring of charge
        val cx = w / 2; val cy = h * 0.40f; val rad = minOf(w, h) * 0.33f
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = rad * 0.07f
        p.color = Color.argb(60, 255, 255, 255)
        r.set(cx - rad, cy - rad, cx + rad, cy + rad); c.drawArc(r, 0f, 360f, false, p)
        p.color = color
        c.drawArc(r, -90f, 360f * state.level / 100f, false, p)
        // travelling spark on the ring
        val a = Math.toRadians((-90 + 360.0 * state.level / 100f))
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        p.alpha = (150 + 100 * kotlin.math.sin(t * 6)).toInt().coerceIn(0, 255)
        c.drawCircle(cx + rad * kotlin.math.cos(a).toFloat(), cy + rad * kotlin.math.sin(a).toFloat(), p.strokeWidth * 0.9f + rad * 0.02f, p)
        p.alpha = 255

        // character in the middle
        val box = rad * 1.25f
        val d = custom
        if (d != null) {
            val iw = d.intrinsicWidth.coerceAtLeast(1); val ih = d.intrinsicHeight.coerceAtLeast(1)
            val k = minOf(box / iw, box / ih)
            c.save(); c.translate(cx - iw * k / 2, cy - ih * k / 2); c.scale(k, k)
            d.setBounds(0, 0, iw, ih); d.draw(c); c.restore()
        } else {
            val k = box / 60f
            c.save(); c.translate(cx - 30f * k, cy - 32f * k); c.scale(k, k)
            val sp = 1.1f - ((state.currentMa.coerceIn(200, 5000) - 200) / 4800f) * 0.85f
            painter.figure(c, who, if (state.level >= 100) Mood.CHEER else Mood.RUN, t, sp)
            c.restore()
        }

        // numbers
        txt.textSize = rad * 0.42f
        c.drawText("${state.level}%", cx, cy + rad + rad * 0.62f, txt)
        txt.textSize = rad * 0.13f
        txt.alpha = 220
        val parts = listOf("⚡ ${state.speedLabel}", state.wattsText(), "${state.currentMa} mA")
        c.drawText(parts.joinToString("   ·   "), cx, cy + rad + rad * 0.92f, txt)
        val tt = state.timeText()
        if (tt.isNotEmpty() && tt != "...") {
            c.drawText(if (tt == "مكتمل") "الشحن مكتمل" else "يكمل بعد $tt", cx, cy + rad + rad * 1.14f, txt)
        }
        txt.textSize = rad * 0.10f; txt.alpha = 140
        c.drawText("اضغط للإغلاق", cx, h - rad * 0.35f, txt)
        txt.alpha = 255

        postInvalidateDelayed(33)
    }
}

/** Quick Settings tile: turn the sticker on / off from the notification shade. */
class BuddyTile : TileService() {
    override fun onStartListening() { refresh() }

    override fun onClick() {
        val p = Prefs.get(this)
        p.edit().putBoolean(Prefs.ENABLED, !Prefs.enabled(p)).apply()
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = Prefs.enabled(Prefs.get(this))
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "ستيكر الشحن"
        tile.updateTile()
    }
}
