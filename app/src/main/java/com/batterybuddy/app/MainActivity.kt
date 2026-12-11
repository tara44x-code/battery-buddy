package com.batterybuddy.app

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var prevChar: CharacterSticker
    private lateinit var prevBat: BatterySticker
    private lateinit var live: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var lastIntent: Intent? = null
    private var pickingSlot: Slot? = null
    private val slotStatus = HashMap<Slot, TextView>()

    private val characters = listOf("cat" to "قطة", "bun" to "أرنب", "bat" to "بطارية بوجه")

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val slot = pickingSlot ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        Media.save(this, slot, uri)
            .onSuccess { toast("تم ✅") }
            .onFailure { toast(it.message ?: "صار خطأ") }
        refreshSlots()
        prevChar.reloadMedia(); prevBat.reloadMedia()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) { lastIntent = intent; updateLive() }
    }

    private val ticker = object : Runnable {
        override fun run() { updateLive(); handler.postDelayed(this, 2000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs.get(this)
        prevChar = findViewById(R.id.prevChar)
        prevBat = findViewById(R.id.prevBat)
        live = findViewById(R.id.live)

        findViewById<Button>(R.id.btnSvc).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }

        bindSwitch(R.id.swEnabled, Prefs.ENABLED, Prefs.enabled(prefs))
        bindSwitch(R.id.swMa, Prefs.SHOW_MA, Prefs.showMa(prefs))

        bindSeek(R.id.sbSize, R.id.lblSize, Prefs.SIZE, Prefs.size(prefs)) { "الحجم: $it%" }
        bindSeek(R.id.sbY, R.id.lblY, Prefs.Y, Prefs.y(prefs)) { "النزول من فوق: $it" }
        bindSeek(R.id.sbX1, R.id.lblX1, Prefs.X1, Prefs.x1(prefs)) { "مكان الشخصية من اليسار: $it" }
        bindSeek(R.id.sbX2, R.id.lblX2, Prefs.X2, Prefs.x2(prefs)) { "مكان البطارية من اليمين: $it" }

        buildCharacters()
        buildColors()
        buildSlots()
        applyPreview()
        prevChar.reloadMedia(); prevBat.reloadMedia()
    }

    override fun onResume() {
        super.onResume()
        lastIntent = ContextCompat.registerReceiver(
            this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        handler.post(ticker)
        updateService()
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) { }
        super.onPause()
    }

    // ---------- live data ----------

    private fun updateLive() {
        val s = Battery.read(this, lastIntent)
        prevChar.state = s; prevBat.state = s
        val sb = StringBuilder("🔋 ${s.level}%   🌡 ${"%.1f".format(Locale.US, s.tempC)}°")
        if (s.charging) sb.append("\n⚡ ${s.currentMa} mA — الشحن ${s.speedLabel}")
        else sb.append("\nالشاحن غير مشبوك")
        live.text = sb
        findViewById<TextView>(R.id.clock).text = SimpleDateFormat("h:mm", Locale.US).format(Date())
    }

    private fun serviceOn(): Boolean {
        val me = ComponentName(this, OverlayService::class.java)
        val list = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun updateService() {
        val on = serviceOn()
        findViewById<TextView>(R.id.svcStatus).text = if (on) "✅ الستيكر شغال" else "⏸ الستيكر مطفي"
        findViewById<TextView>(R.id.svcHelp).text = if (on)
            "تكدر تطفيه من نفس المكان بإعدادات إمكانية الوصول."
        else
            "افتح إمكانية الوصول ← التطبيقات المنزّلة ← Battery Buddy وفعّله.\n" +
                "إذا طلع «إعداد مقيّد»: افتح «معلومات التطبيق» ← النقاط الثلاث فوق ← «السماح بالإعدادات المقيّدة» وارجع فعّله."
        findViewById<Button>(R.id.btnSvc).text = if (on) "فتح إعدادات إمكانية الوصول" else "تفعيل الستيكر من إعدادات إمكانية الوصول"
    }

    // ---------- settings widgets ----------

    private fun applyPreview() {
        for (v in listOf<BaseSticker>(prevChar, prevBat)) {
            v.who = Prefs.character(prefs)
            v.color = Prefs.color(prefs)
            v.showMa = Prefs.showMa(prefs)
        }
    }

    private fun bindSwitch(id: Int, key: String, value: Boolean) {
        val sw = findViewById<SwitchCompat>(id)
        sw.isChecked = value
        sw.setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply(); applyPreview() }
    }

    private fun bindSeek(id: Int, labelId: Int, key: String, value: Int, label: (Int) -> String) {
        val sb = findViewById<SeekBar>(id)
        val lbl = findViewById<TextView>(labelId)
        sb.progress = value
        lbl.text = label(value)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                lbl.text = label(p)
                if (fromUser) prefs.edit().putInt(key, p).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun pill(selected: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(22).toFloat()
        if (selected) setColor(ContextCompat.getColor(this@MainActivity, R.color.acc))
        else { setColor(0); setStroke(dp(2), ContextCompat.getColor(this@MainActivity, R.color.line)) }
    }

    private fun buildCharacters() {
        val row = findViewById<LinearLayout>(R.id.chars)
        row.removeAllViews()
        val cur = Prefs.character(prefs)
        for ((key, name) in characters) {
            val b = Button(this, null, 0, androidx.appcompat.R.style.Widget_AppCompat_Button_Borderless)
            b.text = name
            b.isAllCaps = false
            b.textSize = 15f
            b.background = pill(key == cur)
            b.setTextColor(if (key == cur) 0xFFFFFFFF.toInt() else ContextCompat.getColor(this, R.color.ink))
            b.setOnClickListener {
                prefs.edit().putString(Prefs.CHARACTER, key).apply()
                buildCharacters(); applyPreview()
            }
            row.addView(b, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) })
        }
    }

    private fun buildColors() {
        val row = findViewById<LinearLayout>(R.id.colors)
        row.removeAllViews()
        val cur = Prefs.color(prefs)
        for (c in Prefs.COLORS) {
            val v = TextView(this)
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                if (c == cur) setStroke(dp(3), ContextCompat.getColor(this@MainActivity, R.color.ink))
            }
            v.setOnClickListener {
                prefs.edit().putInt(Prefs.COLOR, c).apply()
                buildColors(); applyPreview()
            }
            row.addView(v, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(12) })
        }
    }

    private fun buildSlots() {
        val box = findViewById<LinearLayout>(R.id.slots)
        for (slot in Slot.values()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(this).apply {
                text = slot.title; textSize = 16f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink))
            })
            val st = TextView(this).apply {
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.mut))
            }
            slotStatus[slot] = st
            texts.addView(st)
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val pick = smallButton("اختيار") {
                pickingSlot = slot
                picker.launch(arrayOf("image/gif", "image/webp", "image/png", "image/*"))
            }
            val del = smallButton("حذف") {
                Media.clear(this, slot); refreshSlots()
                prevChar.reloadMedia(); prevBat.reloadMedia()
            }
            row.addView(pick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginStart = dp(6) })
            row.addView(del, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginStart = dp(6) })
            box.addView(row)
        }
        refreshSlots()
    }

    private fun smallButton(label: String, onClick: () -> Unit) =
        Button(this, null, 0, androidx.appcompat.R.style.Widget_AppCompat_Button_Borderless).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            minWidth = dp(64)
            background = pill(false)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ink))
            setOnClickListener { onClick() }
        }

    private fun refreshSlots() {
        for ((slot, tv) in slotStatus) {
            tv.text = if (Media.has(this, slot)) "✅ ملفك الخاص" else "الشخصية الجاهزة"
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
