package com.batterybuddy.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.sin

/**
 * Draws the built-in original characters (cat, bunny, battery-face) in a
 * 60x60 unit box, the same geometry as the web prototype.
 */
class CharacterPainter {
    companion object {
        val INK = Color.parseColor("#1F2340")
        private val PINK = Color.parseColor("#FF9DB5")

        fun palette(who: String): IntArray = when (who) {
            "bun" -> intArrayOf(Color.parseColor("#EFE6DC"), Color.WHITE, PINK)
            "bat" -> intArrayOf(Color.parseColor("#3DC48A"), Color.parseColor("#E9FFF4"), INK)
            else -> intArrayOf(Color.parseColor("#56628A"), Color.WHITE, PINK)
        }
    }

    private val hero = HeroPainter()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val r = RectF()

    private fun f(c: Int, a: Int = 255): Paint { fill.color = c; fill.alpha = a; return fill }
    private fun s(c: Int, w: Float): Paint { stroke.color = c; stroke.strokeWidth = w; return stroke }

    private fun oval(cv: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, p: Paint) {
        r.set(cx - rx, cy - ry, cx + rx, cy + ry); cv.drawOval(r, p)
    }

    private fun rrect(cv: Canvas, x: Float, y: Float, w: Float, h: Float, rad: Float, p: Paint) {
        r.set(x, y, x + w, y + h); cv.drawRoundRect(r, rad, rad, p)
    }

    /** Just the head, used on top of the battery too. */
    fun head(cv: Canvas, who: String, mood: Mood) {
        val (b, w, p) = palette(who).let { Triple(it[0], it[1], it[2]) }
        when (who) {
            "cat" -> {
                path.reset()
                path.moveTo(19f, 20f); path.lineTo(21f, 5f); path.lineTo(30f, 14f); path.close()
                path.moveTo(41f, 20f); path.lineTo(39f, 5f); path.lineTo(30f, 14f); path.close()
                cv.drawPath(path, f(b)); cv.drawPath(path, s(INK, 1.6f))
                path.reset()
                path.moveTo(21.5f, 15f); path.lineTo(22.5f, 9f); path.lineTo(26.5f, 13f); path.close()
                path.moveTo(38.5f, 15f); path.lineTo(37.5f, 9f); path.lineTo(33.5f, 13f); path.close()
                cv.drawPath(path, f(p))
            }
            "bun" -> {
                for ((cx, ang) in listOf(24f to -12f, 36f to 12f)) {
                    cv.save(); cv.rotate(ang, cx, 6f)
                    oval(cv, cx, 6f, 4.5f, 12f, f(b)); oval(cv, cx, 6f, 4.5f, 12f, s(INK, 1.6f))
                    oval(cv, cx, 7f, 2f, 8f, f(p))
                    cv.restore()
                }
            }
        }
        if (who == "bat") {
            rrect(cv, 18f, 11f, 24f, 26f, 6f, f(b)); rrect(cv, 18f, 11f, 24f, 26f, 6f, s(INK, 1.8f))
            rrect(cv, 25f, 7.5f, 10f, 4f, 1.5f, f(INK))
        } else {
            cv.drawCircle(30f, 24f, 12f, f(b)); cv.drawCircle(30f, 24f, 12f, s(INK, 1.8f))
            oval(cv, 30f, 29f, 7f, 5f, f(w))
        }
        face(cv, mood)
    }

    private fun face(cv: Canvas, mood: Mood) {
        val k = s(INK, 1.6f)
        when (mood) {
            Mood.SLEEP -> {
                path.reset()
                path.moveTo(23f, 23f); path.quadTo(25.5f, 25f, 28f, 23f)
                path.moveTo(32f, 23f); path.quadTo(34.5f, 25f, 37f, 23f)
                cv.drawPath(path, k)
            }
            Mood.TIRED -> {
                cv.drawLine(23f, 22.5f, 28f, 20.5f, k); cv.drawLine(37f, 22.5f, 32f, 20.5f, k)
                cv.drawCircle(26f, 25f, 1.6f, f(INK)); cv.drawCircle(34f, 25f, 1.6f, f(INK))
                path.reset(); path.moveTo(27f, 31f); path.quadTo(30f, 29f, 33f, 31f); cv.drawPath(path, k)
                path.reset(); path.moveTo(41f, 17f); path.quadTo(43f, 20f, 41f, 21.5f); path.quadTo(39f, 20f, 41f, 17f)
                cv.drawPath(path, f(Color.parseColor("#7CC7FF")))
            }
            else -> {
                oval(cv, 25.5f, 23.5f, 2f, 2.6f, f(INK)); oval(cv, 34.5f, 23.5f, 2f, 2.6f, f(INK))
                cv.drawCircle(26.2f, 22.6f, 0.7f, f(Color.WHITE)); cv.drawCircle(35.2f, 22.6f, 0.7f, f(Color.WHITE))
                val cheer = mood == Mood.CHEER
                path.reset(); path.moveTo(27f, 28.5f); path.quadTo(30f, 28.5f + if (cheer) 4f else 2.5f, 33f, 28.5f)
                if (cheer) { path.close(); cv.drawPath(path, f(Color.parseColor("#FF7A9A"))) }
                cv.drawPath(path, k)
                cv.drawCircle(22f, 28f, 1.8f, f(PINK, 180)); cv.drawCircle(38f, 28f, 1.8f, f(PINK, 180))
            }
        }
    }

    /**
     * Whole body with animation.
     * @param t   seconds since start
     * @param sp  seconds per leg swing (smaller = faster)
     */
    fun figure(cv: Canvas, who: String, mood: Mood, t: Float, sp: Float) {
        if (who in HeroPainter.IDS) { hero.figure(cv, who, mood, t, sp); return }
        val (b, w) = palette(who).let { it[0] to it[1] }
        val legFill = if (who == "bat") INK else b
        val run = mood == Mood.RUN

        // body bob / jump
        val bob = when (mood) {
            Mood.RUN -> -2.5f * (0.5f - 0.5f * cosw(t, sp))
            Mood.CHEER -> -6f * (0.5f - 0.5f * cosw(t, 0.6f))
            else -> 0f
        }
        cv.save(); cv.translate(0f, bob)

        // tail
        val wag = if (mood == Mood.IDLE || run) 2f + 12f * sinw(t, 1.4f) else 0f
        if (who == "cat") {
            cv.save(); cv.rotate(wag, 41f, 44f)
            path.reset(); path.moveTo(41f, 44f); path.quadTo(51f, 42f, 50f, 32f)
            cv.drawPath(path, s(INK, 5f)); cv.drawPath(path, s(b, 2.6f))
            cv.restore()
        } else if (who == "bun") {
            cv.drawCircle(42f, 44f, 3.5f, f(Color.WHITE)); cv.drawCircle(42f, 44f, 3.5f, s(INK, 1.4f))
        }

        // legs
        val swing = if (run) 32f * sinw(t, sp) else 0f
        for ((x, dir) in listOf(24f to 1f, 31f to -1f)) {
            cv.save(); cv.rotate(swing * dir, x + 2.5f, 46f)
            rrect(cv, x, 46f, 5f, 9f, 2.5f, f(legFill)); rrect(cv, x, 46f, 5f, 9f, 2.5f, s(INK, 1.4f))
            cv.restore()
        }

        // body
        if (who != "bat") {
            oval(cv, 30f, 42f, 11f, 8f, f(b)); oval(cv, 30f, 42f, 11f, 8f, s(INK, 1.8f))
            oval(cv, 30f, 44f, 6f, 4.5f, f(w))
        }

        cv.save(); if (who == "bat") cv.translate(0f, 10f)
        head(cv, who, mood)
        cv.restore()
        cv.restore()
    }

    /**
     * What peeks over the battery, in the battery sticker's 100x76 unit box.
     * The battery itself is drawn afterwards and hides the lower part.
     */
    fun peek(cv: Canvas, who: String, mood: Mood, t: Float) {
        if (who in HeroPainter.IDS) {
            cv.save()
            cv.clipRect(0f, -20f, 100f, 44f)
            cv.translate(-2.4f, -11f); cv.scale(1.8f, 1.8f)
            hero.figure(cv, who, Mood.IDLE, t, 1f)
            cv.restore()
        } else {
            val headMood = if (mood == Mood.RUN) Mood.IDLE else mood
            val bob = if (mood == Mood.CHEER) -3f * (0.5f - 0.5f * cosw(t, 0.6f)) else 0f
            cv.save(); cv.translate(26f, 6f + bob); cv.scale(1.05f, 1.05f)
            head(cv, who, headMood)
            cv.restore()
        }
    }

    /** Smooth -1..1 wave with a half period of [half] seconds (like CSS alternate). */
    private fun sinw(t: Float, half: Float) = sin(t / half * PI.toFloat()).toFloat()
    private fun cosw(t: Float, half: Float) = kotlin.math.cos(t / half * PI.toFloat()).toFloat()
}
