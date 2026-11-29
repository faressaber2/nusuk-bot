package com.example.nusukbot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * شاشة الإعدادات: كل اللي المستخدم بيتحكم فيه في مكان واحد.
 * - عدد الأسئلة، السرعة، جمع المفاتيح تلقائيًا، سلوك التوقف (تخمين/بحث/دائرة عائمة)
 * - زرار البدء/الإيقاف ثابت تحت (sticky) وشغال دايمًا
 * - كل تغيير بيتحفظ فورًا في Store (SharedPreferences) من غير زرار حفظ
 * - عدد الأسئلة والسرعة مقفولين أثناء التشغيل، والإيقاف مفتوح دايمًا
 */
class SettingsActivity : Activity() {

    private companion object {
        const val PRIMARY = 0xFF0B6E4F.toInt()
        const val PRIMARY_DARK = 0xFF064A35.toInt()
        const val BG = 0xFFF2F5F4.toInt()
        const val CARD = 0xFFFFFFFF.toInt()
        const val INK = 0xFF16241F.toInt()
        const val MUTED = 0xFF6A7A74.toInt()
        const val LINE = 0xFFE3E9E6.toInt()
        const val RED = 0xFFD64545.toInt()
        const val AMBER = 0xFFE59A12.toInt()
        const val GREY = 0xFF9AA7A2.toInt()
    }

    private lateinit var store: Store

    private lateinit var limitInput: EditText
    private lateinit var limitNote: TextView
    private val speedViews = ArrayList<TextView>()
    private lateinit var speedNote: TextView
    private lateinit var keysGoalRow: LinearLayout
    private lateinit var keyGoalInput: EditText
    private lateinit var actionBtn: TextView
    private lateinit var stateText: TextView
    private lateinit var resetBtn: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        window.statusBarColor = PRIMARY_DARK

        val page = vbox()
        page.setBackgroundColor(BG)
        page.addView(buildHeader())

        val body = vbox()
        body.setPadding(dp(16), dp(16), dp(16), dp(16))
        body.addView(buildLimitCard())
        body.addView(buildSpeedCard())
        body.addView(buildKeysCard())
        body.addView(buildBehaviorCard())
        body.addView(buildAdvancedCard())
        page.addView(body)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(BG)
        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.addView(page)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildBottomBar())
        setContentView(root)

        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ---------------------------------------------------------------- UI helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun bg(color: Int, radius: Int, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radius).toFloat()
        if (stroke != 0) g.setStroke(dp(1), stroke)
        return g
    }

    private fun ripple(base: GradientDrawable, rippleColor: Int = 0x33000000): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(rippleColor), base, null)

    private fun tv(text: String, size: Float, color: Int = INK, bold: Boolean = false): TextView {
        val v = TextView(this)
        v.text = text
        v.textSize = size
        v.setTextColor(color)
        v.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        if (bold) v.setTypeface(v.typeface, Typeface.BOLD)
        return v
    }

    private fun lp(w: Int, hh: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, hh, weight)

    private fun vbox(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    private fun hbox(): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        l.layoutDirection = View.LAYOUT_DIRECTION_RTL
        return l
    }

    private fun card(): LinearLayout {
        val c = vbox()
        c.background = bg(CARD, 22, LINE)
        c.setPadding(dp(18), dp(18), dp(18), dp(18))
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, 0, 0, dp(12))
        c.layoutParams = p
        c.elevation = dp(2).toFloat()
        return c
    }

    private fun button(text: String, fill: Int, textColor: Int, stroke: Int = 0, onClick: () -> Unit): TextView {
        val b = tv(text, 15f, textColor, true)
        b.gravity = Gravity.CENTER
        b.textAlignment = View.TEXT_ALIGNMENT_CENTER
        b.setPadding(dp(16), dp(14), dp(16), dp(14))
        b.background = if (stroke != 0) ripple(bg(fill, 14, stroke)) else ripple(bg(fill, 14))
        b.isClickable = true
        b.setOnClickListener { onClick() }
        return b
    }

    private fun sectionTitle(text: String): TextView {
        val t = tv(text, 16f, PRIMARY_DARK, true)
        t.setPadding(0, 0, 0, dp(4))
        return t
    }

    private fun sectionHint(text: String): TextView {
        val t = tv(text, 12.5f, MUTED)
        t.setPadding(0, 0, 0, dp(10))
        return t
    }

    private fun switchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = hbox()
        val texts = vbox()
        texts.addView(tv(title, 14f, INK, true))
        if (hint.isNotEmpty()) texts.addView(tv(hint, 12f, MUTED))
        row.addView(texts, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this)
        sw.isChecked = checked
        sw.setOnCheckedChangeListener { _, on -> onChange(on) }
        row.addView(sw)
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(8), 0, 0)
        row.layoutParams = p
        return row
    }

    // ---------------------------------------------------------------- cards

    private fun buildHeader(): View {
        val header = vbox()
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(PRIMARY_DARK, PRIMARY))
        val r = dp(28).toFloat()
        g.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        header.background = g
        header.setPadding(dp(22), dp(34), dp(22), dp(26))
        header.elevation = dp(4).toFloat()
        header.addView(tv("الإعدادات", 24f, 0xFFFFFFFF.toInt(), true))
        header.addView(tv("كل حاجة بتتحفظ فورًا. عدد الأسئلة والسرعة بيتقفلوا أثناء الحل.", 12.5f, 0xCCFFFFFF.toInt()))
        return header
    }

    private fun buildLimitCard(): View {
        val c = card()
        c.addView(sectionTitle("عدد الأسئلة في الجلسة"))
        c.addView(sectionHint("الحد اللي البوت يقف عنده. بيبدأ من جديد كل مرة تضغط ابدأ."))

        val row = hbox()
        val minus = button("−", BG, INK, LINE) {
            val n = (limitInput.text.toString().toIntOrNull() ?: store.limit) - 5
            limitInput.setText(n.coerceAtLeast(1).toString())
        }
        limitInput = EditText(this)
        limitInput.inputType = InputType.TYPE_CLASS_NUMBER
        limitInput.setText(store.limit.toString())
        limitInput.textSize = 20f
        limitInput.setTypeface(limitInput.typeface, Typeface.BOLD)
        limitInput.gravity = Gravity.CENTER
        limitInput.background = bg(BG, 12, LINE)
        limitInput.setPadding(dp(8), dp(10), dp(8), dp(10))
        limitInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString()?.toIntOrNull()
                if (n != null && n >= 1 && !store.running) store.limit = n
            }
        })
        val plus = button("+", BG, INK, LINE) {
            val n = (limitInput.text.toString().toIntOrNull() ?: store.limit) + 5
            limitInput.setText(n.coerceAtMost(999).toString())
        }
        row.addView(minus, lp(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
        val p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        p.setMargins(dp(8), 0, dp(8), 0)
        row.addView(limitInput, p)
        row.addView(plus, lp(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT))
        c.addView(row)

        val chips = hbox()
        for (n in listOf(10, 25, 50, 100)) {
            val chip = tv(n.toString(), 14f, PRIMARY, true)
            chip.gravity = Gravity.CENTER
            chip.textAlignment = View.TEXT_ALIGNMENT_CENTER
            chip.background = ripple(bg(0xFFE6F3EE.toInt(), 12))
            chip.setPadding(0, dp(10), 0, dp(10))
            chip.isClickable = true
            chip.setOnClickListener { if (!store.running) limitInput.setText(n.toString()) }
            val cp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            cp.setMargins(dp(6), dp(10), 0, 0)
            chips.addView(chip, cp)
        }
        c.addView(chips)

        limitNote = tv("", 11.5f, AMBER)
        limitNote.setPadding(0, dp(10), 0, 0)
        c.addView(limitNote)
        return c
    }

    private fun buildSpeedCard(): View {
        val c = card()
        c.addView(sectionTitle("السرعة"))
        c.addView(sectionHint("أسرع = وقت أقل بين الخطوات. لو ظهرت أخطاء أو تخطّى أسئلة، ارجع لسريع."))

        val seg = hbox()
        seg.background = bg(BG, 14, LINE)
        seg.setPadding(dp(4), dp(4), dp(4), dp(4))
        val names = listOf("عادي", "سريع", "فائق ⚡")
        for ((i, name) in names.withIndex()) {
            val s = tv(name, 14f, MUTED, true)
            s.gravity = Gravity.CENTER
            s.textAlignment = View.TEXT_ALIGNMENT_CENTER
            s.setPadding(0, dp(10), 0, dp(10))
            s.isClickable = true
            s.setOnClickListener {
                if (store.running) {
                    Toast.makeText(this, "أوقف الجلسة الأول عشان تغيّر السرعة", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                store.speed = i
                applySpeed()
            }
            speedViews.add(s)
            seg.addView(s, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.addView(seg)

        speedNote = tv("", 11.5f, MUTED)
        speedNote.setPadding(0, dp(10), 0, 0)
        c.addView(speedNote)
        return c
    }

    private fun buildKeysCard(): View {
        val c = card()
        c.addView(sectionTitle("تبادل الأكواد وجمع المفاتيح"))
        c.addView(sectionHint("لما يخلص عدد الأسئلة، يجمع المفاتيح من قائمة الأكواد لوحده."))

        val cp = getSharedPreferences("codes", MODE_PRIVATE)
        c.addView(switchRow("مشاركة كودك على nusukkey.xyz", "بيرفع كودك مرة واحدة بس، بدون اسم أو بيانات. مفعّل افتراضيًا.", cp.getBoolean("site_upload", true)) { cp.edit().putBoolean("site_upload", it).apply() })
        c.addView(switchRow("جمع المفاتيح تلقائيًا", "بيشتغل بعد آخر سؤال في الجلسة.", store.autoKeys) { on ->
            store.autoKeys = on
            keysGoalRow.visibility = if (on) View.VISIBLE else View.GONE
        })

        keysGoalRow = hbox()
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(10), 0, 0)
        keysGoalRow.layoutParams = p
        keysGoalRow.addView(tv("عدد المفاتيح المطلوب", 13.5f, INK), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        keyGoalInput = EditText(this)
        keyGoalInput.inputType = InputType.TYPE_CLASS_NUMBER
        keyGoalInput.setText(store.keyGoal.toString())
        keyGoalInput.textSize = 16f
        keyGoalInput.gravity = Gravity.CENTER
        keyGoalInput.background = bg(BG, 12, LINE)
        keyGoalInput.setPadding(dp(8), dp(8), dp(8), dp(8))
        keyGoalInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString()?.toIntOrNull()
                if (n != null && n >= 1) store.keyGoal = n
            }
        })
        keysGoalRow.addView(keyGoalInput, lp(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT))
        keysGoalRow.visibility = if (store.autoKeys) View.VISIBLE else View.GONE
        c.addView(keysGoalRow)

        val open = button("افتح قائمة الأكواد", BG, PRIMARY, LINE) {
            startActivity(Intent(this, CodesActivity::class.java))
        }
        val op = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        op.setMargins(0, dp(12), 0, 0)
        open.layoutParams = op
        c.addView(open)
        return c
    }

    private fun buildBehaviorCard(): View {
        val c = card()
        c.addView(sectionTitle("سلوك البوت"))
        c.addView(sectionHint("إيه اللي يحصل لو السؤال مش واضح أو مش موجود."))

        c.addView(switchRow("English UI", "يطبّق على الشاشة الرئيسية وشاشة الأكواد بعد ما تفتح التطبيق تاني. العربي هو الافتراضي.", Loc.en) { Loc.set(this, it) })
        c.addView(switchRow("إشعار الحالة أثناء التشغيل", "بيبيّن العدد وآخر خطوة وسبب التوقف، وفيه زر إيقاف واستئناف.", store.notify) { store.notify = it; Notifier.update(this, true) })
        c.addView(switchRow("تخمين ذكي بدل التوقف", "لو خيارين متقاربين يختار الأرجح ويكمل. 3 غلط ورا بعض = يوقف.", store.guess) { store.guess = it })
        c.addView(switchRow("البحث في النت", "لو السؤال مش في المكتبة يدوّر في ويكيبيديا قبل ما يقف.", store.web) { store.web = it })
        c.addView(switchRow("الدائرة العائمة داخل نسك", "زرار عايم يبدأ ويوقف من غير ما تخرج من نسك.", store.bubble) { store.bubble = it })
        c.addView(switchRow("الدائرة داخل نسك فقط", "اقفلها لو مش عايزها تظهر فوق تطبيقات تانية.", store.bubbleOnlyNusuk) { store.bubbleOnlyNusuk = it })
        return c
    }

    private fun buildAdvancedCard(): View {
        val c = card()
        val head = tv("متقدم ▾", 14f, MUTED, true)
        head.isClickable = true
        c.addView(head)

        val box = vbox()
        box.visibility = View.GONE
        head.setOnClickListener { box.visibility = if (box.visibility == View.VISIBLE) View.GONE else View.VISIBLE }

        box.addView(sectionHint("اسم حزمة نسك (سيبه فاضي ليتحدد تلقائيًا)"))
        val pkgInput = EditText(this)
        pkgInput.setText(store.pkg)
        pkgInput.textSize = 14f
        pkgInput.background = bg(BG, 12, LINE)
        pkgInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        pkgInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) { store.pkg = s?.toString()?.trim() ?: "" }
        })
        box.addView(pkgInput)

        box.addView(sectionHint("مفتاح Gemini (اختياري، بيتحفظ على الموبايل بس)"))
        val keyInput = EditText(this)
        keyInput.setText(store.geminiKey)
        keyInput.textSize = 14f
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        keyInput.background = bg(BG, 12, LINE)
        keyInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        keyInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) { store.geminiKey = s?.toString() ?: "" }
        })
        box.addView(keyInput)

        c.addView(box)
        return c
    }

    private fun buildBottomBar(): View {
        val bar = vbox()
        bar.background = bg(CARD, 0, LINE)
        bar.setPadding(dp(16), dp(12), dp(16), dp(16))
        bar.elevation = dp(12).toFloat()

        stateText = tv("", 12f, MUTED, true)
        stateText.setPadding(0, 0, 0, dp(8))
        bar.addView(stateText)

        val row = hbox()
        actionBtn = button("ابدأ الحل", PRIMARY, 0xFFFFFFFF.toInt()) { onAction() }
        actionBtn.textSize = 17f
        actionBtn.setPadding(dp(16), dp(16), dp(16), dp(16))
        row.addView(actionBtn, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        resetBtn = button("تصفير", BG, MUTED, LINE) { resetProgress() }
        val rp = lp(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT)
        rp.setMargins(dp(8), 0, 0, 0)
        row.addView(resetBtn, rp)
        bar.addView(row)
        return bar
    }

    // ---------------------------------------------------------------- state

    private fun applySpeed() {
        val s = store.speed
        for ((i, v) in speedViews.withIndex()) {
            if (i == s) {
                v.background = ripple(bg(PRIMARY, 11))
                v.setTextColor(0xFFFFFFFF.toInt())
            } else {
                v.background = null
                v.setTextColor(MUTED)
            }
        }
        speedNote.text = when (s) {
            0 -> "عادي: أبطأ وأأمن — مناسب لو نسك بيعمل تحميل بطيء."
            2 -> "فائق: أسرع 5 أضعاف. لو ظهرت أخطاء ارجع لسريع."
            else -> "سريع: الموصى به — أسرع من عادي 2.5 مرة."
        }
    }

    private fun render() {
        val running = store.running
        limitInput.isEnabled = !running
        limitInput.alpha = if (running) 0.5f else 1f
        limitNote.text = if (running) "مقفول أثناء الحل — أوقف الأول." else ""
        applySpeed()
        for (v in speedViews) v.alpha = if (running) 0.5f else 1f

        actionBtn.text = if (running) "إيقاف" else "ابدأ الحل"
        actionBtn.background = ripple(
            if (running) bg(RED, 16) else bg(PRIMARY, 16)
        )
        stateText.text = if (running) "شغال — ${store.count} / ${store.limit}" else "متوقف — ${store.status}"
        stateText.setTextColor(if (running) PRIMARY else MUTED)
        resetBtn.visibility = if (running) View.GONE else View.VISIBLE
    }

    private fun onAction() {
        if (store.running) {
            stop()
        } else {
            start()
        }
        render()
    }

    private fun stop() {
        store.running = false
        store.endedAt = System.currentTimeMillis()
        store.status = "توقف: أوقفته بإيدك"
        Toast.makeText(this, "اتوقف", Toast.LENGTH_SHORT).show()
    }

    private fun resetProgress() {
        store.count = 0
        store.wrongStreak = 0
        store.log = ""
        store.dump = ""
        store.endedAt = 0L
        store.status = "جاهز"
        store.running = false
        render()
    }

    private fun start() {
        if (!serviceEnabled()) {
            Toast.makeText(this, "فعّل خدمة إمكانية الوصول أولًا", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val n = limitInput.text.toString().toIntOrNull()
        if (n == null || n < 1) {
            Toast.makeText(this, "اكتب عدد الأسئلة (1 أو أكتر)", Toast.LENGTH_LONG).show()
            return
        }
        var pkg = store.pkg.trim()
        if (pkg.isEmpty()) pkg = findNusuk() ?: ""
        store.limit = n
        store.pkg = pkg
        store.begin()
        if (pkg.isNotEmpty()) {
            val li = packageManager.getLaunchIntentForPackage(pkg)
            if (li != null) startActivity(li)
        } else {
            Toast.makeText(this, "ما لقيتش نسك — افتحه بإيدك وهيبدأ تلقائيًا", Toast.LENGTH_LONG).show()
        }
    }

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val cn = ComponentName(this, BotService::class.java)
        return enabled.split(':').any {
            it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true)
        }
    }

    private fun findNusuk(): String? {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in packageManager.queryIntentActivities(i, 0)) {
            val label = ri.loadLabel(packageManager).toString()
            val pn = ri.activityInfo.packageName
            if (pn.contains("nusuk", true) || label.contains("nusuk", true) || label.contains("نسك")) return pn
        }
        return null
    }
}
