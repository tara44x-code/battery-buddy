package com.batterybuddy.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Small HTTP helpers. Everything runs on one background thread. */
object Net {
    const val REPO = "tara44x-code/battery-buddy"
    const val RELEASE = "https://github.com/$REPO/releases/download/latest"
    const val RAW = "https://raw.githubusercontent.com/$REPO/main"

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun <T> async(work: () -> T, done: (Result<T>) -> Unit) {
        io.execute {
            val r = runCatching(work)
            main.post { done(r) }
        }
    }

    fun ui(block: () -> Unit) { main.post(block) }

    private fun open(url: String): HttpURLConnection {
        var u = url
        repeat(5) { // follow redirects ourselves (github -> objects.githubusercontent.com)
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "BatteryBuddy")
            c.setRequestProperty("Cache-Control", "no-cache")
            val code = c.responseCode
            if (code in 300..399) {
                u = c.getHeaderField("Location") ?: error("redirect without location")
                c.disconnect()
            } else {
                if (code != 200) { c.disconnect(); error("HTTP $code") }
                return c
            }
        }
        error("too many redirects")
    }

    fun text(url: String): String = open(url).let { c -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.also { c.disconnect() } }

    /** Downloads to [dst], reporting progress 0..100 (or -1 when size is unknown). */
    fun download(url: String, dst: File, progress: (Int) -> Unit = {}) {
        val c = open(url)
        val total = c.contentLengthLong
        dst.parentFile?.mkdirs()
        val tmp = File(dst.path + ".part")
        c.inputStream.use { input: InputStream ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var got = 0L; var last = -2
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); got += n
                    val pct = if (total > 0) (got * 100 / total).toInt() else -1
                    if (pct != last) { last = pct; ui { progress(pct) } }
                }
            }
        }
        c.disconnect()
        dst.delete()
        check(tmp.renameTo(dst)) { "ما كدرت أحفظ الملف" }
    }
}

/** Checks the "latest" GitHub release and installs a newer APK. */
object Updater {
    data class Info(val code: Int, val name: String, val notes: String)

    fun check(done: (Result<Info>) -> Unit) = Net.async({
        val j = JSONObject(Net.text("${Net.RELEASE}/version.json?t=${System.currentTimeMillis()}"))
        Info(j.getInt("code"), j.optString("name"), j.optString("notes"))
    }, done)

    fun currentCode(ctx: Context): Long =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    fun apkFile(ctx: Context) = File(File(ctx.cacheDir, "updates"), "BatteryBuddy.apk")

    fun download(ctx: Context, progress: (Int) -> Unit, done: (Result<File>) -> Unit) = Net.async({
        val f = apkFile(ctx)
        Net.download("${Net.RELEASE}/BatteryBuddy.apk?t=${System.currentTimeMillis()}", f, progress)
        f
    }, done)

    /** True when Android lets us open the installer; otherwise sends the user to allow it. */
    fun canInstall(ctx: Context): Boolean {
        if (ctx.packageManager.canRequestPackageInstalls()) return true
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return false
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * Online sticker packs, listed in packs/index.json of the repo:
 * { "packs": [ { "id", "name", "desc", "files": { "run": "run.webp", "idle": ..., "low": ..., "top": ... } } ] }
 * Files live in packs/<id>/.
 */
object PackStore {
    data class Pack(val id: String, val name: String, val desc: String, val files: Map<Slot, String>)

    fun list(done: (Result<List<Pack>>) -> Unit) = Net.async({
        val root = JSONObject(Net.text("${Net.RAW}/packs/index.json?t=${System.currentTimeMillis()}"))
        val arr = root.getJSONArray("packs")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val f = o.getJSONObject("files")
            val files = Slot.values().mapNotNull { s -> f.optString(s.key).takeIf { it.isNotBlank() }?.let { s to it } }.toMap()
            Pack(o.getString("id"), o.getString("name"), o.optString("desc"), files)
        }
    }, done)

    /** Downloads every file of the pack and puts it into its slot. */
    fun install(ctx: Context, p: Pack, done: (Result<Unit>) -> Unit) = Net.async({
        val dir = File(ctx.cacheDir, "packs/${p.id}")
        for ((slot, name) in p.files) {
            val f = File(dir, name)
            Net.download("${Net.RAW}/packs/${p.id}/$name", f)
            Media.saveFile(ctx, slot, f).getOrThrow()
        }
        dir.deleteRecursively()
        Unit
    }, done)
}
