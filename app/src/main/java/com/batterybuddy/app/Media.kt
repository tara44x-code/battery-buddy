package com.batterybuddy.app

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File

/** A place where the user can put their own GIF / WebP / PNG. */
enum class Slot(val key: String, val title: String) {
    RUN("run", "وقت الشحن"),
    IDLE("idle", "الوضع العادي"),
    LOW("low", "البطارية ضعيفة"),
    TOP("top", "فوق البطارية"),
}

object Media {
    private const val MAX_BYTES = 15L * 1024 * 1024

    private fun file(ctx: Context, slot: Slot) = File(ctx.filesDir, "media_${slot.key}")

    fun has(ctx: Context, slot: Slot) = file(ctx, slot).let { it.exists() && it.length() > 0 }

    /** Copies the picked file into the app so it keeps working after the picker closes. */
    fun save(ctx: Context, slot: Slot, uri: Uri): Result<Unit> =
        saveStream(ctx, slot) { ctx.contentResolver.openInputStream(uri) }

    fun saveFile(ctx: Context, slot: Slot, f: File): Result<Unit> =
        saveStream(ctx, slot) { f.inputStream() }

    private fun saveStream(ctx: Context, slot: Slot, open: () -> java.io.InputStream?): Result<Unit> = runCatching {
        val tmp = File(ctx.filesDir, "media_${slot.key}.tmp")
        open().use { input ->
            requireNotNull(input) { "ما كدرت أفتح الملف" }
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    require(total <= MAX_BYTES) { "الملف أكبر من 15 ميغا" }
                    out.write(buf, 0, n)
                }
            }
        }
        // make sure Android can actually decode it before we keep it
        val test = decode(tmp)
        if (test == null) {
            tmp.delete()
            error("هذا النوع ما ينقرأ. استخدم GIF أو WebP أو PNG")
        }
        val dst = file(ctx, slot)
        dst.delete()
        check(tmp.renameTo(dst)) { "ما كدرت أحفظ الملف" }
        bump(ctx)
    }

    fun clear(ctx: Context, slot: Slot) {
        file(ctx, slot).delete(); bump(ctx)
    }

    private fun bump(ctx: Context) {
        val p = Prefs.get(ctx)
        p.edit().putInt(Prefs.MEDIA_VERSION, p.getInt(Prefs.MEDIA_VERSION, 0) + 1).apply()
    }

    /** Loads the slot as a drawable (animated if the file is animated), or null. */
    fun load(ctx: Context, slot: Slot): Drawable? {
        val f = file(ctx, slot)
        return if (f.exists()) decode(f) else null
    }

    private fun decode(f: File): Drawable? = try {
        val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { decoder, info, _ ->
            // keep memory sane for big GIFs: stickers never need more than ~400px
            val big = maxOf(info.size.width, info.size.height)
            if (big > 400) {
                val k = 400f / big
                decoder.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            }
        }
        if (d is AnimatedImageDrawable) d.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        d
    } catch (e: Exception) {
        null
    }
}
