package com.batterybuddy.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View

/** Shared logic: holds the state, custom drawables and the animation clock. */
abstract class BaseSticker(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var state = BatteryState(level = 86)
        set(v) { field = v; syncAnim(); invalidate() }
    var who = "cat"
        set(v) { field = v; invalidate() }
    var color = Prefs.COLORS[0]
        set(v) { field = v; invalidate() }
    /** ma | w | time | none: what the small line under the character shows. */
    var info = "ma"
        set(v) { field = v; invalidate() }

    /** Drag mode: draws a dashed frame so the user sees what they are moving. */
    var editing = false
        set(v) { field = v; invalidate() }
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f; color = Color.parseColor("#FF5D8F")
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }

    override fun draw(c: Canvas) {
        super.draw(c)
        if (editing) c.drawRect(2f, 2f, width - 2f, height - 2f, frame)
    }

    /** False while the screen is off, so nothing animates in the pocket. */
    var running = true
        set(v) { field = v; syncAnim(); invalidate() }

    protected val painter = CharacterPainter()
    protected val media = HashMap<Slot, Drawable>()
    protected abstract val slots: List<Slot>
    private val t0 = SystemClock.uptimeMillis()
    protected val t: Float get() = (SystemClock.uptimeMillis() - t0) / 1000f
    private val box = RectF()

    protected val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CharacterPainter.INK
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    /** White outline behind small text so it reads on dark status bars too. */
    protected val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2.4f
        strokeJoin = Paint.Join.ROUND; textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    fun reloadMedia() {
        media.values.forEach { (it as? AnimatedImageDrawable)?.stop(); it.callback = null }
        media.clear()
        for (s in slots) Media.load(context, s)?.let { it.callback = this; media[s] = it }
        syncAnim(); invalidate()
    }

    protected abstract fun currentDrawable(): Drawable?

    protected fun syncAnim() {
        val cur = currentDrawable()
        for (d in media.values) {
            val a = d as? AnimatedImageDrawable ?: continue
            if (d === cur && running && isAttachedToWindow) { if (!a.isRunning) a.start() } else if (a.isRunning) a.stop()
        }
    }

    override fun verifyDrawable(d: Drawable): Boolean {
        // may be called from View's constructor before our fields exist
        @Suppress("SENSELESS_COMPARISON", "UNNECESSARY_SAFE_CALL")
        val m: Map<Slot, Drawable>? = media
        return (m != null && m.containsValue(d)) || super.verifyDrawable(d)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); syncAnim() }
    override fun onDetachedFromWindow() {
        media.values.forEach { (it as? AnimatedImageDrawable)?.stop() }
        super.onDetachedFromWindow()
    }

    /** Draws [d] centred inside the unit rectangle, keeping its aspect ratio. */
    protected fun drawFit(c: Canvas, d: Drawable, l: Float, top: Float, r: Float, b: Float) {
        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: 1
        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: 1
        val k = minOf((r - l) / iw, (b - top) / ih)
        val w = iw * k; val h = ih * k
        box.set(l + (r - l - w) / 2, top + (b - top - h) / 2, 0f, 0f)
        box.right = box.left + w; box.bottom = box.top + h
        c.save()
        c.translate(box.left, box.top)
        c.scale(k, k)
        d.setBounds(0, 0, iw, ih)
        d.draw(c)
        c.restore()
    }

    /** Scales the canvas so the unit box [uw]x[uh] fits the view, centred. */
    protected fun fitUnits(c: Canvas, uw: Float, uh: Float) {
        val k = minOf(width / uw, height / uh)
        c.translate((width - uw * k) / 2, (height - uh * k) / 2)
        c.scale(k, k)
    }

    /** Seconds per leg swing, faster with more current, like the prototype. */
    protected val swing: Float
        get() = 1.1f - ((state.currentMa.coerceIn(200, 5000) - 200) / 4800f) * 0.85f

    /** Schedules the next frame: 30fps for running/charging, 15fps for calm moods. */
    protected fun tick(fast: Boolean = true) {
        if (running && isShown) postInvalidateDelayed(if (fast) 33 else 66)
    }
}

/** The character that runs while charging. */
class CharacterSticker @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : BaseSticker(ctx, attrs) {
    override val slots = listOf(Slot.RUN, Slot.IDLE, Slot.LOW)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bolt = Path().apply {
        moveTo(62f, 4f); lineTo(55f, 18f); lineTo(60f, 18f); lineTo(57f, 28f)
        lineTo(66f, 13f); lineTo(61f, 13f); lineTo(64f, 4f); close()
    }
    private val rr = RectF()

    override fun currentDrawable(): Drawable? {
        val slot = when (state.mood) {
            Mood.RUN, Mood.CHEER -> Slot.RUN
            Mood.TIRED, Mood.SLEEP -> Slot.LOW
            Mood.IDLE -> Slot.IDLE
        }
        return media[slot] ?: media[Slot.IDLE]
    }

    override fun onDraw(c: Canvas) {
        c.save()
        fitUnits(c, 76f, 74f)
        val mood = state.mood
        val custom = currentDrawable()
        val line = state.infoLine(info)
        val maLine = line.isNotEmpty()

        if (custom != null) {
            drawFit(c, custom, 0f, 0f, 76f, if (maLine) 63f else 74f)
        } else {
            if (mood == Mood.RUN) {
                // little treadmill under the feet
                c.save()
                c.clipRect(8f, 55f, 68f, 64f)
                val shift = -((t / (swing * 2)) % 1f) * 12f
                p.style = Paint.Style.FILL
                p.color = HeroPainter.LOOKS[who]?.rim?.let { (it and 0x00FFFFFF) or 0x88000000.toInt() } ?: Color.parseColor("#CFD3DD")
                for (i in 0 until 9) {
                    val x = 4f + i * 12 + shift
                    rr.set(x, 57f, x + 9f, 62f); c.drawRoundRect(rr, 1.5f, 1.5f, p)
                }
                c.restore()
            }
            c.save(); c.translate(6f, 0f)
            painter.figure(c, who, mood, t, swing)
            c.restore()

            if (state.charging && state.level < 100) {
                val a = (0.45f + 0.55f * (0.5f + 0.5f * kotlin.math.cos(t * Math.PI.toFloat()))).coerceIn(0f, 1f)
                p.style = Paint.Style.FILL; p.color = Color.parseColor("#FFC93C"); p.alpha = (a * 255).toInt()
                c.drawPath(bolt, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f; p.color = CharacterPainter.INK; p.alpha = (a * 255).toInt()
                c.drawPath(bolt, p)
                p.alpha = 255
            }
            if (mood == Mood.SLEEP) {
                val k = (t % 2.4f) / 2.4f
                text.textSize = 10f; text.alpha = (255 * (if (k < 0.4f) k / 0.4f else (1 - k) / 0.6f)).toInt()
                c.drawText("z", 46f + 6f * k, 12f - 10f * k, text)
                text.alpha = 255
            }
        }
        if (maLine) {
            text.textSize = 9f
            halo.textSize = 9f
            c.drawText(line, 38f, 72f, halo)
            c.drawText(line, 38f, 72f, text)
        }
        c.restore()

        val animatedBuiltIn = custom == null && mood != Mood.TIRED
        if (animatedBuiltIn) tick(fast = mood == Mood.RUN || mood == Mood.CHEER)
    }
}

/** The battery with the percentage and a head peeking over it. */
class BatterySticker @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : BaseSticker(ctx, attrs) {
    override val slots = listOf(Slot.TOP)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rr = RectF()
    private val clip = Path()

    override fun currentDrawable(): Drawable? = media[Slot.TOP]

    private fun levelColor(): Int = when {
        state.level <= 20 -> Color.parseColor("#EF4B4B")
        state.level <= 40 -> Color.parseColor("#F5B83C")
        else -> color
    }

    override fun onDraw(c: Canvas) {
        c.save()
        fitUnits(c, 100f, 76f)
        val ink = CharacterPainter.INK
        val custom = currentDrawable()
        val mood = state.mood

        // what sits on top of the battery
        if (custom != null) {
            drawFit(c, custom, 14f, 0f, 86f, 44f)
        } else {
            painter.peek(c, who, mood, t)
        }

        // shell
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        rr.set(6f, 41f, 90f, 71f); c.drawRoundRect(rr, 8f, 8f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = ink
        c.drawRoundRect(rr, 8f, 8f, p)
        p.style = Paint.Style.FILL
        rr.set(91f, 50f, 96f, 62f); c.drawRoundRect(rr, 2f, 2f, p)

        // level fill
        c.save()
        clip.reset(); rr.set(9f, 44f, 87f, 68f); clip.addRoundRect(rr, 6f, 6f, Path.Direction.CW)
        c.clipPath(clip)
        p.color = levelColor()
        c.drawRect(9f, 44f, 9f + 78f * state.level.coerceIn(0, 100) / 100f, 68f, p)
        if (state.charging) {
            val x = -30f + ((t % 1.6f) / 1.6f) * 130f
            c.save(); c.translate(x, 44f); c.skew(-0.36f, 0f)
            p.color = Color.WHITE; p.alpha = 115
            c.drawRect(0f, 0f, 14f, 24f, p)
            p.alpha = 255
            c.restore()
        }
        c.restore()

        // paws
        if (custom == null && who != "bat" && who !in HeroPainter.IDS) {
            for (x in floatArrayOf(44f, 64f)) {
                rr.set(x - 5f, 37.5f, x + 5f, 44.5f)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawOval(rr, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f; p.color = ink; c.drawOval(rr, p)
            }
        }

        text.textSize = 15f
        val bolt = if (state.charging && state.level < 100) "⚡" else ""
        c.drawText("$bolt${state.level}%", 48f, 61.5f, text)
        c.restore()

        if (state.charging || (custom == null && (mood == Mood.CHEER || who in HeroPainter.IDS))) tick(fast = state.charging)
    }
}
