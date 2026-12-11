package com.batterybuddy.app

import android.Manifest
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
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
    private lateinit var cards: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private var lastIntent: Intent? = null
    private var pickingSlot: Slot? = null
    private val slotStatus = HashMap<Slot, TextView>()

    private lateinit var svcStatus: TextView
    private lateinit var svcHelp: TextView
    private lateinit var btnSvc: Button
    private lateinit var updateCard: LinearLayout
    private lateinit var updateText: TextView
    private lateinit var updateBtn: Button
    private var updateInfo: Updater.Info? = null
    private var peakW = 0f
    private var peakMa = 0

    private val ink get() = ContextCompat.getColor(this, R.color.ink)
    private val mut get() = ContextCompat.getColor(this, R.color.mut)
    private val acc get() = ContextCompat.getColor(this, R.color.acc)
    private val line get() = ContextCompat.getColor(this, R.color.line)

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val slot = pickingSlot ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        Media.save(this, slot, uri)
            .onSuccess { toast("تم ✅") }
            .onFailure { toast(it.message ?: "صار خطأ") }
        refreshSlots()
        prevChar.reloadMedia(); prevBat.reloadMedia()
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) toast("بدون إذن الإشعارات ما تطلع التنبيهات")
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
        cards = findViewById(R.id.cards)
        findViewById<TextView>(R.id.version).text = "النسخة ${versionName()} · تطوير مهند سات لنك"

        buildDevCard()
        buildUpdateCard()
        buildServiceCard()
        buildCharacterCard()
        buildColorCard()
        buildInfoCard()
        buildPlaceCard()
        buildChargingCard()
        buildCalibrationCard()
        buildAlertsCard()
        buildHideCard()
        buildStoreCard()
        buildSlotsCard()
        buildAboutCard()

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
        if (System.currentTimeMillis() - lastCheck > 10 * 60_000) checkUpdate(silent = true)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) { }
        super.onPause()
    }

    // =====================================================================
    // small UI kit
    // =====================================================================

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun card(title: String, note: String? = null): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.card)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        c.addView(text(title, 21f, ink, bold = true))
        if (note != null) c.addView(text(note, 14f, mut).apply { setPadding(0, dp(2), 0, dp(6)) })
        cards.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })
        return c
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun pill(selected: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(22).toFloat()
        if (selected) setColor(acc) else { setColor(0); setStroke(dp(2), line) }
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) =
        Button(this, null, 0, androidx.appcompat.R.style.Widget_AppCompat_Button_Borderless).apply {
            text = label; isAllCaps = false; textSize = if (primary) 16f else 14f
            minHeight = dp(if (primary) 52 else 46); minimumHeight = minHeight
            background = pill(primary)
            setTextColor(if (primary) Color.WHITE else ink)
            if (primary) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setOnClickListener { onClick() }
        }

    private fun addFull(parent: LinearLayout, v: View, top: Int = 8) =
        parent.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) })

    private fun switchRow(parent: LinearLayout, label: String, key: String, value: Boolean, after: (Boolean) -> Unit = {}): SwitchCompat {
        val sw = SwitchCompat(this).apply {
            text = label; textSize = 16f; setTextColor(ink); isChecked = value
            minHeight = dp(48)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply(); after(on) }
        }
        addFull(parent, sw, 4)
        return sw
    }

    private fun seekRow(parent: LinearLayout, min: Int, max: Int, value: Int, key: String, label: (Int) -> String) {
        val lbl = text(label(value), 15f, ink, bold = true)
        addFull(parent, lbl, 10)
        val sb = SeekBar(this).apply {
            this.min = min; this.max = max; progress = value
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    lbl.text = label(p); if (fromUser) prefs.edit().putInt(key, p).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        parent.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
    }

    /** A wrapping grid of choice chips; [perRow] per line. */
    private fun chips(parent: LinearLayout, items: List<Pair<String, String>>, current: () -> String, perRow: Int, pick: (String) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun render() {
            box.removeAllViews()
            items.chunked(perRow).forEach { rowItems ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                rowItems.forEach { (key, name) ->
                    val sel = key == current()
                    val b = button(name) { pick(key); render() }
                    b.background = pill(sel); b.setTextColor(if (sel) Color.WHITE else ink)
                    row.addView(b, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6); topMargin = dp(6) })
                }
                repeat(perRow - rowItems.size) { row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
                box.addView(row)
            }
        }
        render()
        addFull(parent, box, 2)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) { "?" }

    // =====================================================================
    // cards
    // =====================================================================

    /** Developer banner with the animated, transparent logo. */
    private fun buildDevCard() {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.card)
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        val img = android.widget.ImageView(this).apply {
            adjustViewBounds = true
            contentDescription = "مهند سات لنك"
            try {
                val d = android.graphics.ImageDecoder.decodeDrawable(
                    android.graphics.ImageDecoder.createSource(resources, R.raw.dev_logo),
                )
                setImageDrawable(d)
                (d as? android.graphics.drawable.AnimatedImageDrawable)?.start()
            } catch (_: Exception) { }
        }
        c.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(130)))
        c.addView(text("تطوير: مهند سات لنك", 16f, ink, bold = true).apply { gravity = Gravity.CENTER })
        cards.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) })
    }

    private fun buildUpdateCard() {
        updateCard = card("⬆️ تحديث جديد")
        updateText = text("", 15f, mut)
        addFull(updateCard, updateText, 2)
        updateBtn = button("تنزيل وتنصيب", primary = true) { startUpdate() }
        addFull(updateCard, updateBtn)
        updateCard.visibility = View.GONE
    }

    private fun buildServiceCard() {
        val c = card("الخدمة")
        svcStatus = c.getChildAt(0) as TextView
        svcHelp = text("", 14f, mut); addFull(c, svcHelp, 2)
        btnSvc = button("تفعيل الستيكر من إعدادات إمكانية الوصول", primary = true) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addFull(c, btnSvc)
        addFull(c, button("معلومات التطبيق (السماح بالإعدادات المقيّدة)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        switchRow(c, "إظهار الستيكر", Prefs.ENABLED, Prefs.enabled(prefs))
    }

    private fun buildCharacterCard() {
        val c = card("الشخصية", "شخصيات أصلية بأجواء الألعاب، أو الشخصيات اللطيفة.")
        chips(c, Prefs.CHARACTERS, { Prefs.character(prefs) }, 2) {
            prefs.edit().putString(Prefs.CHARACTER, it).apply(); applyPreview()
        }
    }

    private fun buildColorCard() {
        val c = card("لون البطارية")
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun render() {
            grid.removeAllViews()
            val cur = Prefs.color(prefs)
            Prefs.COLORS.chunked(6).forEach { rowCols ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                rowCols.forEach { col ->
                    val v = View(this)
                    v.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(col)
                        if (col == cur) setStroke(dp(3), ink)
                    }
                    v.contentDescription = "لون"
                    v.setOnClickListener { prefs.edit().putInt(Prefs.COLOR, col).apply(); applyPreview(); render() }
                    row.addView(v, LinearLayout.LayoutParams(0, dp(42), 1f).apply { setMargins(dp(4), dp(5), dp(4), dp(5)) })
                }
                grid.addView(row)
            }
        }
        render()
        addFull(c, grid, 4)
        addFull(c, button("🎨 لون مخصص") { colorPicker { render() } })
    }

    private fun buildInfoCard() {
        val c = card("المعلومة تحت الشخصية", "تطلع بس وقت الشحن.")
        val items = listOf("ma" to "mA", "w" to "واط", "time" to "وقت الامتلاء", "none" to "بدون")
        chips(c, items, { Prefs.info(prefs) }, 4) { prefs.edit().putString(Prefs.INFO, it).apply(); applyPreview() }
    }

    private fun buildPlaceCard() {
        val c = card("المكان والحجم", "اضغط «حرّك الستيكر» وسحب الشخصية والبطارية بإصبعك فوق بشريط الحالة، بعدين اضغط «حفظ المكان».")
        addFull(c, button("✋ حرّك الستيكر بإصبعك", primary = true) {
            if (!serviceOn()) { toast("فعّل الخدمة أول"); return@button }
            prefs.edit().putBoolean(Prefs.EDIT, true).apply()
            toast("سحب الستيكرات فوق، وبعدين «حفظ المكان»")
            moveTaskToBack(true)
        })
        seekRow(c, 50, 160, Prefs.size(prefs), Prefs.SIZE) { "الحجم: $it%" }
        addFull(c, button("رجّع المكان الافتراضي") {
            prefs.edit().remove(Prefs.X1).remove(Prefs.X2).remove(Prefs.Y).remove(Prefs.Y2).apply()
            toast("رجع ✅")
        })
    }

    private fun buildChargingCard() {
        val c = card("وقت الشحن")
        switchRow(c, "شاشة شحن كاملة لما تشبك الشاحن", Prefs.FULLSCREEN, Prefs.fullscreen(prefs))
        addFull(c, button("👀 جرّب شاشة الشحن") { previewChargeScreen() })
        switchRow(c, "أصوات الشبك والفصل والاكتمال", Prefs.SOUNDS, Prefs.sounds(prefs))
        addFull(c, button("🔊 اسمع الأصوات") { previewSounds() })
    }

    private fun buildCalibrationCard() {
        val c = card(
            "⚙️ معايرة القراءة",
            "الأرقام هنا هي القدرة اللي داخلة للبطارية، وهي دائماً أقل من رقم الشاحن (80W مثلاً)، " +
                "وتنزل كلما امتلت البطارية أو سخن الهاتف. للمعايرة: اشحن والبطارية تحت 30% والشاشة مطفية دقيقة، " +
                "بعدين قارن «أعلى قراءة» برقم شاحنك.",
        )
        switchRow(c, "بطارية مزدوجة الخلايا (×2) — أغلب هواتف 65W وفوق", Prefs.DUAL, Prefs.dual(prefs)) { peakW = 0f; peakMa = 0 }
        seekRow(c, 50, 300, Prefs.cal(prefs), Prefs.CAL) { "تصحيح إضافي: ×${"%.2f".format(Locale.US, it / 100f)}" }
        addFull(c, button("تصفير أعلى قراءة") { peakW = 0f; peakMa = 0; updateLive() })
        addFull(c, button("🔍 تشخيص القراءة (أرسله للمطور)", primary = true) { showDiagnostics() })
    }

    private fun buildAlertsCard() {
        val c = card("التنبيهات الذكية")
        val ask: (Boolean) -> Unit = { on -> if (on) askNotifications() }
        switchRow(c, "تنبيه عند حد الشحن (لصحة البطارية)", Prefs.ALERT_LIMIT, Prefs.alertLimit(prefs), ask)
        seekRow(c, 50, 95, Prefs.limit(prefs), Prefs.LIMIT) { "حد الشحن: $it%" }
        switchRow(c, "تنبيه لما يكمل الشحن 100%", Prefs.ALERT_FULL, Prefs.alertFull(prefs), ask)
        switchRow(c, "تنبيه إذا البطارية حارة", Prefs.ALERT_TEMP, Prefs.alertTemp(prefs), ask)
        seekRow(c, 35, 50, Prefs.tempMax(prefs), Prefs.TEMP_MAX) { "الحرارة القصوى: $it°" }
    }

    private fun buildHideCard() {
        val c = card("إخفاء تلقائي", "الستيكر يختفي لحاله بهذني الحالات ويرجع بعدها.")
        switchRow(c, "بالوضع الأفقي (فيديو وألعاب)", Prefs.HIDE_LANDSCAPE, Prefs.hideLandscape(prefs))
        val count = text("", 14f, mut)
        fun renderCount() { count.text = "مخفي بـ ${Prefs.hiddenApps(prefs).size} تطبيق" }
        renderCount()
        addFull(c, count, 6)
        addFull(c, button("📱 اختار التطبيقات") { pickApps { renderCount() } })
    }

    private fun buildStoreCard() {
        val c = card("🛒 متجر الحزم", "حزم شخصيات جاهزة تنزل من الإنترنت وتتركب بضغطة.")
        addFull(c, button("فتح المتجر", primary = true) { openStore() })
    }

    private fun buildSlotsCard() {
        val c = card(
            "ستيكراتك الخاصة",
            "GIF أو WebP متحرك أو PNG بدون خلفية لكل حالة. ملف «الوضع العادي» يُستخدم لكل حالة ما إلها ملف. " +
                "الفيديو الشفاف حوّله لـ WebP متحرك (ezgif.com ← Video to WebP).",
        )
        for (slot in Slot.values()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(text(slot.title, 16f, ink))
            val st = text("", 13f, mut); slotStatus[slot] = st; texts.addView(st)
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val pick = button("اختيار") {
                pickingSlot = slot
                picker.launch(arrayOf("image/gif", "image/webp", "image/png", "image/*"))
            }
            val del = button("حذف") {
                Media.clear(this, slot); refreshSlots()
                prevChar.reloadMedia(); prevBat.reloadMedia()
            }
            row.addView(pick, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginStart = dp(6) })
            row.addView(del, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)).apply { marginStart = dp(6) })
            c.addView(row)
        }
        addFull(c, button("🔗 إضافة من رابط", primary = true) { importFromLink() })
        addFull(c, button("🗑 حذف كل ستيكراتي") {
            Slot.values().forEach { Media.clear(this, it) }
            refreshSlots(); prevChar.reloadMedia(); prevBat.reloadMedia()
        })
        refreshSlots()
    }

    private lateinit var updateStatus: TextView
    private var lastCheck = 0L

    private fun buildAboutCard() {
        val c = card("حول التطبيق", "النسخة ${versionName()}\nالمطوّر: مهند سات لنك")
        updateStatus = text("", 14f, mut); addFull(c, updateStatus, 2)
        addFull(c, button("🔄 فحص التحديثات") { checkUpdate(silent = false) })
        addFull(c, button("⬇️ تنزيل آخر نسخة من المتصفح") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${Net.RELEASE}/BatteryBuddy.apk"))) } catch (_: Exception) { }
        })
        addFull(c, button("صفحة المشروع على GitHub") {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${Net.REPO}"))) } catch (_: Exception) { }
        })
    }

    // =====================================================================
    // behaviour
    // =====================================================================

    private fun updateLive() {
        val s = Battery.read(this, lastIntent)
        prevChar.state = s; prevBat.state = s
        val sb = StringBuilder("🔋 ${s.level}%   🌡 ${"%.1f".format(Locale.US, s.tempC)}°")
        if (s.charging) {
            if (s.watts > peakW) { peakW = s.watts; peakMa = s.currentMa }
            sb.append("\n⚡ ${s.currentMa} mA · ${s.wattsText()} — الشحن ${s.speedLabel}")
            sb.append(if (s.inputW > 0f) "\n🔌 من الشاحن مباشرة · داخل البطارية ${"%.1f".format(Locale.US, s.batteryW)}W" else "\n🔋 القراءة من البطارية (الهاتف ما يكشف قراءة الشاحن)")
            sb.append("\n📈 أعلى قراءة: ${"%.1f".format(Locale.US, peakW)}W · $peakMa mA")
            val tt = s.timeText()
            if (tt.isNotEmpty()) sb.append(if (tt == "مكتمل") "\n✅ الشحن مكتمل" else "\n⏱ يكمل بعد $tt")
        } else sb.append("\nالشاحن غير مشبوك")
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
        svcStatus.text = if (on) "✅ الستيكر شغّال" else "⏸ الستيكر مطفي"
        svcHelp.text = if (on)
            "تكدر تطفيه من «إظهار الستيكر» هنا، أو من الزر السريع بالإشعارات (أضفه من تعديل الأزرار السريعة)."
        else
            "افتح إمكانية الوصول ← التطبيقات المنزّلة ← Battery Buddy وفعّله.\n" +
                "إذا طلع «إعداد مقيّد»: «معلومات التطبيق» ← النقاط الثلاث فوق ← «السماح بالإعدادات المقيّدة» وارجع فعّله."
        btnSvc.text = if (on) "فتح إعدادات إمكانية الوصول" else "تفعيل الستيكر من إعدادات إمكانية الوصول"
    }

    private fun applyPreview() {
        for (v in listOf<BaseSticker>(prevChar, prevBat)) {
            v.who = Prefs.character(prefs)
            v.color = Prefs.color(prefs)
            v.info = Prefs.info(prefs)
        }
    }

    private fun refreshSlots() {
        for ((slot, tv) in slotStatus) tv.text = if (Media.has(this, slot)) "✅ ملفك الخاص" else "الشخصية الجاهزة"
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun colorPicker(done: () -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(Prefs.color(prefs), hsv)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), 0) }
        val preview = View(this)
        val bg = GradientDrawable().apply { cornerRadius = dp(14).toFloat() }
        preview.background = bg
        box.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
        fun paint() { bg.setColor(Color.HSVToColor(hsv)) }
        fun bar(label: String, max: Int, value: Int, set: (Int) -> Unit) {
            box.addView(text(label, 14f, ink).apply { setPadding(0, dp(10), 0, 0) })
            box.addView(SeekBar(this).apply {
                this.max = max; progress = value
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { set(p); paint() }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))
        }
        bar("اللون", 360, hsv[0].toInt()) { hsv[0] = it.toFloat() }
        bar("التشبّع", 100, (hsv[1] * 100).toInt()) { hsv[1] = it / 100f }
        bar("الإضاءة", 100, (hsv[2] * 100).toInt()) { hsv[2] = (it / 100f).coerceAtLeast(0.15f) }
        paint()
        AlertDialog.Builder(this)
            .setTitle("لون مخصص")
            .setView(box)
            .setPositiveButton("اختيار") { _, _ ->
                prefs.edit().putInt(Prefs.COLOR, Color.HSVToColor(hsv)).apply(); applyPreview(); done()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun pickApps(done: () -> Unit) {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) { toast("ما لكيت تطبيقات"); return }
        val chosen = Prefs.hiddenApps(prefs).toMutableSet()
        val checked = BooleanArray(apps.size) { apps[it].first in chosen }
        AlertDialog.Builder(this)
            .setTitle("يختفي بهذني التطبيقات")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, on ->
                if (on) chosen.add(apps[i].first) else chosen.remove(apps[i].first)
            }
            .setPositiveButton("حفظ") { _, _ ->
                prefs.edit().putStringSet(Prefs.HIDDEN_APPS, HashSet(chosen)).apply(); done()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun previewChargeScreen() {
        val d = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val s = Battery.read(this, lastIntent).let {
            if (it.charging) it else it.copy(charging = true, currentMa = 2400, voltageMv = 4200, minutesToFull = 38)
        }
        val v = ChargeScreenView(this).apply {
            who = Prefs.character(prefs); color = Prefs.color(prefs); state = s
            setCustom(Media.load(this@MainActivity, Slot.RUN) ?: Media.load(this@MainActivity, Slot.IDLE))
            setOnClickListener { d.dismiss() }
        }
        d.setContentView(v)
        d.show()
        handler.postDelayed({ if (d.isShowing) d.dismiss() }, 4500)
    }

    private fun previewSounds() {
        val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build()
        val ids = listOf(R.raw.plug, R.raw.unplug, R.raw.full).map { pool.load(this, it, 1) }
        var loaded = 0
        pool.setOnLoadCompleteListener { p, _, _ ->
            loaded++
            if (loaded == ids.size) {
                ids.forEachIndexed { i, id -> handler.postDelayed({ p.play(id, 0.9f, 0.9f, 1, 0, 1f) }, i * 1100L) }
                handler.postDelayed({ p.release() }, ids.size * 1100L + 1200)
            }
        }
    }

    // ---------- online ----------

    private fun checkUpdate(silent: Boolean) {
        lastCheck = System.currentTimeMillis()
        if (!silent) toast("أفحص...")
        updateStatus.text = "يفحص التحديثات..."
        Updater.check { r ->
            val now = SimpleDateFormat("h:mm a", Locale.US).format(Date())
            r.onSuccess { info ->
                updateStatus.text = "آخر فحص $now · أحدث نسخة ${info.name} · عندك ${versionName()}"
                if (info.code > Updater.currentCode(this)) {
                    updateInfo = info
                    updateText.text = "النسخة ${info.name} جاهزة." + if (info.notes.isNotBlank()) "\n${info.notes}" else ""
                    updateBtn.text = "تنزيل وتنصيب"; updateBtn.isEnabled = true
                    updateCard.visibility = View.VISIBLE
                } else if (!silent) toast("عندك آخر نسخة ✅")
            }.onFailure {
                updateStatus.text = "فشل الفحص $now: ${it.javaClass.simpleName} ${it.message ?: ""}"
                if (!silent) toast("ما كدرت أفحص: ${it.message}")
            }
        }
    }

    private fun startUpdate() {
        if (updateInfo == null) return
        if (!Updater.canInstall(this)) { toast("اسمح للتطبيق يثبّت التحديثات وارجع اضغط مرة ثانية"); return }
        updateBtn.isEnabled = false
        Updater.download(this, { pct -> updateBtn.text = if (pct >= 0) "يتنزل... $pct%" else "يتنزل..." }) { r ->
            r.onSuccess { f -> updateBtn.text = "تنصيب"; updateBtn.isEnabled = true; updateBtn.setOnClickListener { Updater.install(this, f) }; Updater.install(this, f) }
                .onFailure { updateBtn.text = "إعادة المحاولة"; updateBtn.isEnabled = true; toast("فشل التنزيل: ${it.message}") }
        }
    }

    private fun openStore() {
        toast("أجيب الحزم...")
        PackStore.list { r ->
            r.onSuccess { packs ->
                if (packs.isEmpty()) {
                    AlertDialog.Builder(this).setTitle("🛒 متجر الحزم")
                        .setMessage("ماكو حزم بعد. أول ما تنضاف حزمة جديدة تطلع هنا مباشرة بدون تحديث للتطبيق.")
                        .setPositiveButton("تمام", null).show()
                    return@onSuccess
                }
                val names = packs.map { p -> if (p.desc.isBlank()) p.name else "${p.name}\n${p.desc}" }.toTypedArray()
                AlertDialog.Builder(this).setTitle("🛒 متجر الحزم")
                    .setItems(names) { _, i -> installPack(packs[i]) }
                    .setNegativeButton("إغلاق", null).show()
            }.onFailure { toast("ما كدرت أفتح المتجر. تأكد من الإنترنت.") }
        }
    }

    private fun showDiagnostics() {
        toast("يقرأ...")
        Net.async({ Diagnostics.report(this) }) { r ->
            val report = r.getOrElse { "خطأ: ${it.message}" }
            val tv = TextView(this).apply {
                text = report; textSize = 12f; setTextColor(ink); setTextIsSelectable(true)
                typeface = android.graphics.Typeface.MONOSPACE
                setPadding(dp(16), dp(8), dp(16), dp(8)); textDirection = View.TEXT_DIRECTION_LTR
            }
            val scroll = android.widget.ScrollView(this).apply { addView(tv) }
            AlertDialog.Builder(this)
                .setTitle("🔍 تشخيص القراءة")
                .setView(scroll)
                .setPositiveButton("نسخ") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("diagnostics", report))
                    toast("انسخ ✅ الصقه بالمحادثة")
                }
                .setNegativeButton("إغلاق", null)
                .show()
        }
    }

    /** Paste a direct GIF / WebP / PNG link and put it in a slot. */
    private fun importFromLink() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val input = android.widget.EditText(this).apply {
            hint = "https://...gif"
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            textSize = 16f
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip
            val pasted = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString()?.trim()
            if (pasted != null && pasted.startsWith("http")) setText(pasted)
        }
        box.addView(input)
        box.addView(text("الرابط لازم يكون للصورة نفسها: اضغط مطولاً على الـGIF ← «نسخ عنوان الصورة».\nحتى تكون بدون خلفية دوّر على «Stickers» بموقع GIPHY أو Tenor.", 13f, mut).apply { setPadding(0, dp(8), 0, dp(8)) })
        box.addView(text("حطه بـ:", 14f, ink, bold = true))
        val group = android.widget.RadioGroup(this)
        Slot.values().forEachIndexed { i, sl ->
            group.addView(android.widget.RadioButton(this).apply { id = 1000 + i; text = sl.title; textSize = 15f })
        }
        group.check(1000)
        box.addView(group)
        AlertDialog.Builder(this)
            .setTitle("🔗 إضافة من رابط")
            .setView(box)
            .setPositiveButton("تنزيل") { _, _ ->
                val url = input.text.toString().trim()
                if (!url.startsWith("http")) { toast("الرابط غلط"); return@setPositiveButton }
                val slot = Slot.values()[(group.checkedRadioButtonId - 1000).coerceIn(0, Slot.values().size - 1)]
                toast("يتنزل...")
                Net.async({
                    val f = java.io.File(cacheDir, "link_download")
                    Net.download(url, f)
                    val r = Media.saveFile(this, slot, f)
                    f.delete()
                    r.getOrElse { throw IllegalStateException("هذا مو رابط صورة. انسخ «عنوان الصورة» مو رابط الصفحة.") }
                }) { r ->
                    r.onSuccess { toast("تم ✅ ${slot.title}"); refreshSlots(); prevChar.reloadMedia(); prevBat.reloadMedia() }
                        .onFailure { toast(it.message ?: "فشل التنزيل") }
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun installPack(p: PackStore.Pack) {
        AlertDialog.Builder(this).setTitle(p.name)
            .setMessage("راح تتبدل ستيكراتك الخاصة بهذي الحزمة. تكمل؟")
            .setPositiveButton("تنزيل") { _, _ ->
                toast("يتنزل ${p.name}...")
                PackStore.install(this, p) { r ->
                    r.onSuccess { toast("تم تركيب ${p.name} ✅"); refreshSlots(); prevChar.reloadMedia(); prevBat.reloadMedia() }
                        .onFailure { toast("فشل: ${it.message}") }
                }
            }
            .setNegativeButton("إلغاء", null).show()
    }
}
