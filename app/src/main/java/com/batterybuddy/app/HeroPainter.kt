package com.batterybuddy.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Original game-style characters: dark silhouettes with a neon rim.
 * Same 60x60 unit box as the cute ones; they face right.
 * Angles are degrees from straight down, positive = forward.
 */
class HeroPainter {

    class Look(val body: Int, val shade: Int, val rim: Int, val eye: Int, val cape: Int, val steel: Int)

    companion object {
        val IDS = listOf("hunter", "knight", "shadow", "cyber")
        private fun c(s: String) = Color.parseColor(s)
        val LOOKS = mapOf(
            "hunter" to Look(c("#1A1B23"), c("#0E0F15"), c("#FF3B3B"), c("#FFB02E"), c("#9E1028"), c("#D4D8E0")),
            "knight" to Look(c("#1D2230"), c("#11141D"), c("#4FC3FF"), c("#9BECFF"), c("#1F4FC0"), c("#C9D3E6")),
            "shadow" to Look(c("#18131F"), c("#0C0A11"), c("#B06BFF"), c("#E2C2FF"), c("#5A26A8"), c("#E2C2FF")),
            "cyber" to Look(c("#161C1C"), c("#0C1010"), c("#39FF9F"), c("#39FF9F"), c("#0F6E48"), c("#2A3432")),
        )
        private const val RIM = 1.5f
        private const val D2R = (PI / 180).toFloat()
    }

    private class Pose {
        var hipX = 27f; var hipY = 37.5f; var lean = 2f
        var legs = arrayOf(floatArrayOf(14f, 4f), floatArrayOf(-10f, -2f))
        var arms = arrayOf(floatArrayOf(-6f, 40f), floatArrayOf(8f, 30f))
        var bob = 0f; var flap = 0.1f; var glow = 1f; var head = 0f; var up = false
    }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val r = RectF()

    private fun seg(x: Float, y: Float, a: Float, l: Float) =
        floatArrayOf(x + sin(a * D2R) * l, y + cos(a * D2R) * l)

    private fun pose(mood: Mood, t: Float, sp: Float): Pose {
        val p = Pose()
        val ph = sin(t / sp * PI.toFloat())
        when (mood) {
            Mood.RUN -> {
                p.legs = arrayOf(
                    floatArrayOf(42 * ph, 42 * ph - 18 - 50 * max(0f, -ph)),
                    floatArrayOf(-42 * ph, -42 * ph - 18 - 50 * max(0f, ph)),
                )
                p.arms = arrayOf(floatArrayOf(-50 * ph, -50 * ph + 85), floatArrayOf(50 * ph, 50 * ph + 85))
                p.lean = 14f; p.bob = -1.6f * abs(ph); p.flap = 0.55f + 0.45f * abs(ph)
            }
            Mood.IDLE -> {
                val br = sin(t / 1.6f * PI.toFloat())
                p.bob = 0.35f * br; p.flap = 0.12f + 0.08f * br; p.glow = 0.7f + 0.3f * br
                p.arms[0][1] = 40 + 6 * br
            }
            Mood.CHEER -> {
                val j = 0.5f - 0.5f * cos(t / 0.6f * PI.toFloat())
                p.bob = -5 * j
                p.legs = arrayOf(floatArrayOf(22f, -8f), floatArrayOf(-16f, -34f))
                p.arms = arrayOf(floatArrayOf(172f, 176f), floatArrayOf(-24f, 40f))
                p.up = true; p.flap = 0.35f + 0.5f * j
            }
            Mood.TIRED, Mood.SLEEP -> {
                val s = mood == Mood.SLEEP
                p.hipY = 45f
                p.legs = arrayOf(floatArrayOf(82f, 0f), floatArrayOf(-14f, -90f))
                p.lean = if (s) 36f else 26f; p.head = if (s) 26f else 14f
                p.arms = arrayOf(floatArrayOf(34f, 70f), floatArrayOf(12f, 40f))
                p.glow = if (s) 0f else 0.4f + 0.2f * sin(t * 2.5f); p.flap = 0.05f
            }
        }
        return p
    }

    // ---- primitives (pass 0 = neon rim, pass 1 = body) ----

    private fun polyline(cv: Canvas, pts: List<FloatArray>, w: Float, col: Int) {
        path.reset(); path.moveTo(pts[0][0], pts[0][1])
        for (i in 1 until pts.size) path.lineTo(pts[i][0], pts[i][1])
        line.color = col; line.strokeWidth = w; cv.drawPath(path, line)
    }

    private fun limb(cv: Canvas, pts: List<FloatArray>, w: Float, col: Int, pass: Int, lk: Look) =
        if (pass == 0) polyline(cv, pts, w + RIM * 2, lk.rim) else polyline(cv, pts, w, col)

    private fun poly(cv: Canvas, pts: List<FloatArray>, col: Int, pass: Int, lk: Look) {
        path.reset(); path.moveTo(pts[0][0], pts[0][1])
        for (i in 1 until pts.size) path.lineTo(pts[i][0], pts[i][1])
        path.close()
        if (pass == 0) { line.color = lk.rim; line.strokeWidth = RIM * 2; cv.drawPath(path, line) }
        else { fill.color = col; fill.alpha = 255; cv.drawPath(path, fill) }
    }

    /** Fill (pass 1) or rim-stroke (pass 0) whatever is in [path]. */
    private fun shape(cv: Canvas, col: Int, pass: Int, lk: Look) {
        if (pass == 0) { line.color = lk.rim; line.strokeWidth = RIM * 2; cv.drawPath(path, line) }
        else { fill.color = col; fill.alpha = 255; cv.drawPath(path, fill) }
    }

    private fun oval(cx: Float, cy: Float, rx: Float, ry: Float) {
        r.set(cx - rx, cy - ry, cx + rx, cy + ry); path.addOval(r, Path.Direction.CW)
    }

    // ---- the figure ----

    fun figure(cv: Canvas, who: String, mood: Mood, t: Float, sp: Float) {
        val lk = LOOKS[who] ?: LOOKS.getValue("hunter")
        val p = pose(mood, t, sp)
        val hx = p.hipX; val hy = p.hipY + p.bob
        val up = 180 - p.lean
        val fwd = up - 90
        val neck = seg(hx, hy, up, 13.5f)
        val bulk = when (who) { "knight" -> 1.25f; "shadow" -> 0.88f; else -> 1f }

        fun legPts(i: Int): List<FloatArray> {
            val a = p.legs[i][0]; val b = p.legs[i][1]
            val k = seg(hx, hy, a, 10.5f); val f = seg(k[0], k[1], b, 10.5f)
            return listOf(floatArrayOf(hx, hy), k, f, seg(f[0], f[1], b + 90, 2.8f))
        }
        val sh = seg(neck[0], neck[1], p.lean, 1.8f)
        fun armPts(i: Int): List<FloatArray> {
            val e = seg(sh[0], sh[1], p.arms[i][0], 7.8f)
            return listOf(sh, e, seg(e[0], e[1], p.arms[i][1], 7.2f))
        }
        val chestBase = seg(hx, hy, up, 9f)
        val torso = listOf(
            seg(hx, hy, fwd, -2.6f * bulk), seg(hx, hy, fwd, 3f * bulk),
            seg(chestBase[0], chestBase[1], fwd, 5.4f * bulk),
            seg(neck[0], neck[1], fwd, 3.2f * bulk), seg(neck[0], neck[1], fwd, -3.4f * bulk),
        )
        val capeTip = seg(hx, hy, -18 - 60 * p.flap - p.lean * 0.4f, if (who == "shadow") 13f else 16f)
        val cape = listOf(seg(neck[0], neck[1], fwd, -3f), seg(hx, hy, fwd, -3f), capeTip, seg(hx, hy, 20f, 6f))

        for (pass in 0..1) {
            if ((who == "hunter" || who == "knight") && !p.up) {
                val a = seg(neck[0], neck[1], up + 40, 5f); val b = seg(neck[0], neck[1], up - 215, 19f)
                limb(cv, listOf(a, b), if (who == "knight") 2.6f else 2f, lk.steel, pass, lk)
            }
            limb(cv, armPts(1), 3.4f * bulk, lk.shade, pass, lk)
            limb(cv, legPts(1), 4.6f * bulk, lk.shade, pass, lk)
            if (who != "cyber") poly(cv, cape, lk.cape, pass, lk)
            poly(cv, torso, lk.body, pass, lk)
            limb(cv, legPts(0), 4.6f * bulk, lk.body, pass, lk)
            if (pass == 1 && (who == "knight" || who == "cyber")) {
                cv.save(); cv.rotate(-p.lean * 0.3f, sh[0], sh[1] + 0.8f)
                r.set(sh[0] - 4.4f * bulk, sh[1] + 0.8f - 3f, sh[0] + 4.4f * bulk, sh[1] + 0.8f + 3f)
                fill.color = lk.body; cv.drawOval(r, fill)
                line.color = lk.rim; line.strokeWidth = 1f; cv.drawOval(r, line)
                cv.restore()
            }
            head(cv, who, lk, p, neck, up, t, pass)

            val ap = armPts(0); val hand = ap[2]; val fa = p.arms[0][1]
            when (who) {
                "hunter", "knight" -> if (p.up) {
                    val tip = seg(hand[0], hand[1], 180f, if (who == "knight") 21f else 23f)
                    limb(cv, listOf(hand, tip), if (who == "knight") 2.8f else 2.2f, lk.steel, pass, lk)
                    limb(cv, listOf(seg(hand[0], hand[1], 90f, -2.8f), seg(hand[0], hand[1], 90f, 2.8f)), 1.1f, lk.rim, pass, lk)
                }
                "shadow" -> limb(cv, listOf(hand, seg(hand[0], hand[1], fa + if (p.up) 0f else 70f, 6.5f)), 1.1f, lk.steel, pass, lk)
                else -> {
                    val back = seg(hand[0], hand[1], fa - 115, 5f); val mz = seg(hand[0], hand[1], fa + 65, 10f)
                    limb(cv, listOf(back, mz), 2.2f, lk.steel, pass, lk)
                    if (pass == 1) {
                        val l = seg(back[0], back[1], fa + 65, 4f)
                        fill.color = lk.eye; cv.drawRect(l[0], l[1], l[0] + 2f, l[1] + 1f, fill)
                    }
                }
            }
            limb(cv, ap, 3.4f * bulk, lk.body, pass, lk)
        }
    }

    private fun head(cv: Canvas, who: String, lk: Look, p: Pose, neck: FloatArray, up: Float, t: Float, pass: Int) {
        val c = seg(neck[0], neck[1], up - p.head * 0.4f, 4.4f)
        cv.save(); cv.translate(c[0], c[1]); cv.rotate(p.lean * 0.35f + p.head)
        val g = p.glow
        val body = pass == 1

        fun eyes(draw: () -> Unit) {
            if (!body || g <= 0f) return
            fill.color = lk.eye; fill.alpha = (0.35f * g * 255).toInt()
            r.set(2.6f - 3f, -0.6f - 1.8f, 2.6f + 3f, -0.6f + 1.8f); cv.drawOval(r, fill)
            fill.alpha = (g * 255).toInt(); draw(); fill.alpha = 255
        }

        when (who) {
            "hunter" -> {
                path.reset(); oval(0f, 0f, 3.5f, 4.2f); shape(cv, lk.body, pass, lk)
                path.reset()
                path.moveTo(-4.2f, 0f); path.quadTo(-3.8f, -6f, 2f, -5.2f); path.lineTo(5f, -3f); path.lineTo(1.5f, -2.6f)
                path.lineTo(-0.5f, 0.5f); path.lineTo(-6.5f, 3.5f + 2.5f * p.flap); path.close()
                shape(cv, Color.parseColor("#0A0A0E"), pass, lk)
                eyes { fill.color = lk.eye; fill.alpha = (g * 255).toInt(); cv.drawRect(1.5f, -1f, 3.7f, -0.1f, fill) }
            }
            "knight" -> {
                if (body && g > 0f) {
                    val fl = sin(t * 9) * 0.9f
                    path.reset(); path.moveTo(-3.2f, -2.5f); path.quadTo(-4.5f + fl, -9.5f, -1f + fl, -12f)
                    path.quadTo(0.5f, -7f, 2.8f, -3.5f); path.close()
                    fill.color = lk.rim; fill.alpha = (0.85f * g * 255).toInt(); cv.drawPath(path, fill); fill.alpha = 255
                }
                path.reset(); oval(0f, 0f, 4f, 4.5f); shape(cv, Color.parseColor("#E9E4D8"), pass, lk)
                if (body) {
                    fill.color = Color.parseColor("#10131B")
                    r.set(2f - 1.3f, -0.5f - 1.5f, 2f + 1.3f, -0.5f + 1.5f); cv.drawOval(r, fill)
                    cv.drawRect(0.4f, 2.3f, 3.8f, 3.2f, fill); cv.drawRect(-1.5f, -4.3f, -0.7f, -1.3f, fill)
                }
                eyes { fill.color = lk.eye; fill.alpha = (g * 255).toInt(); cv.drawCircle(2.1f, -0.5f, 0.65f, fill) }
            }
            "shadow" -> {
                path.reset()
                path.moveTo(-4.6f, 4.5f); path.quadTo(-5.8f, -4f, -2f, -6.6f); path.lineTo(-5.6f, -8.8f)
                path.quadTo(3.4f, -7.2f, 4.8f, -1f); path.lineTo(4.3f, 4.5f); path.close()
                shape(cv, lk.body, pass, lk)
                if (body) { fill.color = Color.parseColor("#050407"); r.set(1.9f - 2.5f, 0.3f - 3.1f, 1.9f + 2.5f, 0.3f + 3.1f); cv.drawOval(r, fill) }
                eyes {
                    fill.color = lk.eye; fill.alpha = (g * 255).toInt()
                    cv.drawRect(1.1f, -0.6f, 2.3f, 0.2f, fill); cv.drawRect(3f, -0.6f, 4.2f, 0.2f, fill)
                }
            }
            else -> {
                if (body) { line.color = lk.rim; line.strokeWidth = 0.7f; cv.drawLine(-3f, -4f, -4.8f, -8.5f, line) }
                path.reset()
                path.moveTo(-4f, 3.8f); path.lineTo(-4f, -2f); path.quadTo(-3.6f, -5.2f, 0f, -5.2f)
                path.quadTo(4.2f, -5.2f, 4.6f, -1f); path.lineTo(4.6f, 3.8f); path.close()
                shape(cv, lk.body, pass, lk)
                if (body) { fill.color = Color.parseColor("#071010"); cv.drawRect(-0.4f, -1.7f, 5f, 0.6f, fill) }
                eyes { fill.color = lk.eye; fill.alpha = (g * 255).toInt(); cv.drawRect(0.1f, -1.2f, 4.9f, -0.1f, fill) }
            }
        }
        cv.restore()
    }
}
