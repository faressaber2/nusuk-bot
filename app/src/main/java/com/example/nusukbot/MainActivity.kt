package com.example.nusukbot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Control screen: setup check, live progress, speed mode, start/stop and the answers report. */
class MainActivity : Activity() {

    private companion object {
        const val PRIMARY = 0xFF0B6E4F.toInt()
        const val PRIMARY_DARK = 0xFF064A35.toInt()
        const val GOLD = 0xFFE3B341.toInt()
        const val BG = 0xFFF2F5F4.toInt()
        const val CARD = 0xFFFFFFFF.toInt()
        const val INK = 0xFF16241F.toInt()
        const val MUTED = 0xFF6A7A74.toInt()
        const val LINE = 0xFFE3E9E6.toInt()
        const val GREEN = 0xFF1E9E6A.toInt()
        const val RED = 0xFFD64545.toInt()
        const val AMBER = 0xFFE59A12.toInt()
        const val GREY = 0xFF9AA7A2.toInt()
    }

    private lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            h.postDelayed(this, 500)
        }
    }

    private lateinit var pill: LinearLayout
    private lateinit var pillDot: View
    private lateinit var pillText: TextView
    private lateinit var setupCard: LinearLayout
    private lateinit var fixStatus: TextView
    private lateinit var teachCard: LinearLayout
    private var shownTeach: String? = null
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var barFill: View
    private lateinit var barRest: View
    private lateinit var statSolved: TextView
    private lateinit var statTime: TextView
    private lateinit var statAvg: TextView
    private lateinit var limitInput: EditText
    private lateinit var pkgInput: EditText
    private lateinit var keyInput: EditText
    private lateinit var modelInput: EditText
    private lateinit var actionBtn: TextView
    private lateinit var logList: LinearLayout
    private lateinit var emptyView: TextView
    private val speedViews = ArrayList<TextView>()

    private var shownLog: String? = null
    private var shownSpeed = -1
    private var shownFill = -1f
    private var shownRest = -1f

    // ------------------------------------------------------------------ UI helpers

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
        c.background = bg(CARD, 24, LINE)
        c.setPadding(dp(18), dp(18), dp(18), dp(18))
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, 0, 0, dp(12))
        c.layoutParams = p
        c.elevation = dp(3).toFloat()
        return c
    }

    private fun dot(color: Int, size: Int = 10): View {
        val v = View(this)
        v.background = bg(color, size)
        val p = lp(dp(size), dp(size))
        p.setMargins(dp(8), 0, dp(8), 0)
        v.layoutParams = p
        return v
    }

    private fun setDot(v: View, color: Int) {
        (v.background as GradientDrawable).setColor(color)
    }

    private fun button(text: String, fill: Int, textColor: Int, stroke: Int = 0, onClick: () -> Unit): TextView {
        val b = tv(text, 15f, textColor, true)
        b.gravity = Gravity.CENTER
        b.textAlignment = View.TEXT_ALIGNMENT_CENTER
        b.setPadding(dp(16), dp(14), dp(16), dp(14))
        if (fill == PRIMARY) {
            val gr = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(PRIMARY_DARK, 0xFF12905F.toInt()))
            gr.cornerRadius = dp(16).toFloat()
            b.background = ripple(gr)
            b.elevation = dp(2).toFloat()
        } else {
            b.background = ripple(bg(fill, 16, stroke))
        }
        b.isClickable = true
        b.setOnClickListener { onClick() }
        return b
    }

    private fun statTile(title: String): Pair<LinearLayout, TextView> {
        val t = vbox()
        t.gravity = Gravity.CENTER
        t.background = bg(BG, 14)
        t.setPadding(dp(8), dp(12), dp(8), dp(12))
        val value = tv("—", 18f, INK, true)
        value.textAlignment = View.TEXT_ALIGNMENT_CENTER
        val cap = tv(title, 11.5f, MUTED)
        cap.textAlignment = View.TEXT_ALIGNMENT_CENTER
        t.addView(value)
        t.addView(cap)
        return Pair(t, value)
    }

    // ------------------------------------------------------------------ build

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        Loc.load(this)
        try { checkForUpdate() } catch (_: Exception) {}
        try { welcomeOnce() } catch (_: Exception) {}
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 33)
        }
        Diagnostics.init(this)
        window.statusBarColor = PRIMARY_DARK

        val page = vbox()
        page.setBackgroundColor(BG)

        page.addView(buildHeader())

        val body = vbox()
        body.setPadding(dp(16), dp(16), dp(16), dp(24))
        body.addView(buildSetupCard())
        body.addView(buildControlCard())
        body.addView(buildTeachCard())
        body.addView(buildReportCard())
        body.addView(buildSettingsLink())
        page.addView(body)

        val sv = ScrollView(this)
        sv.setBackgroundColor(BG)
        sv.isFillViewport = true
        sv.addView(page)
        setContentView(sv)
    }

    private fun buildSettingsLink(): View {
        val c = card()
        c.addView(button("⚙️  الإعدادات", 0xFFFFFFFF.toInt(), PRIMARY, LINE) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        return c
    }

    private fun buildCodesCard(): View {
        val c = card()
        c.background = bg(0xFFE8F5EE.toInt(), 24, 0xFFBFE3D0.toInt())
        c.addView(tv(Loc.s("🔑  تبادل الأكواد"), 17f, PRIMARY_DARK, true))
        val d = tv(Loc.s("انشر كود الدعوة بتاعك وخد كود من حد تاني، وانتوا الاتنين تاخدوا المفتاح."), 13f, MUTED)
        d.setPadding(0, dp(6), 0, dp(4))
        c.addView(d)
        val auto = Switch(this)
        auto.text = Loc.s("جمع المفاتيح تلقائيا لما تخلص")
        auto.isChecked = store.autoKeys
        auto.setPadding(0, dp(6), 0, dp(6))
        auto.setOnCheckedChangeListener { _, on -> store.autoKeys = on }
        c.addView(auto)
        c.addView(button(Loc.s("افتح قائمة الأكواد"), PRIMARY, 0xFFFFFFFF.toInt()) {
            startActivity(Intent(this, CodesActivity::class.java))
        })
        return c
    }

    private fun buildHeader(): View {
        val header = vbox()
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(PRIMARY_DARK, PRIMARY))
        val r = dp(28).toFloat()
        g.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        header.background = g
        header.setPadding(dp(22), dp(34), dp(22), dp(30))
        header.elevation = dp(4).toFloat()

        val row = hbox()
        val titles = vbox()
        titles.addView(tv(Loc.s("بوت تحدي نسك"), 26f, 0xFFFFFFFF.toInt(), true))
        titles.addView(tv(Loc.s("باب السيرة النبوية — حل سريع وآمن"), 13f, 0xCCFFFFFF.toInt()))
        row.addView(titles, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        pill = hbox()
        pill.background = ripple(bg(0x26FFFFFF, 20), 0x33FFFFFF)
        pill.setPadding(dp(6), dp(8), dp(12), dp(8))
        pill.isClickable = true
        pill.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        pillDot = dot(GREY)
        pillText = tv("", 12.5f, 0xFFFFFFFF.toInt(), true)
        pill.addView(pillDot)
        pill.addView(pillText)
        row.addView(pill)
        header.addView(row)
        return header
    }

    private fun buildSetupCard(): View {
        setupCard = card()
        setupCard.background = bg(0xFFFFF7E0.toInt(), 18, 0xFFF1D98A.toInt())
        setupCard.addView(button(Reinstaller.LABEL, PRIMARY, 0xFFFFFFFF.toInt()) {
            Reinstaller.fix(this)
        })
        fixStatus = tv(Reinstaller.SUBTITLE, 12f, INK, false)
        setupCard.addView(fixStatus)
        setupCard.addView(tv(Loc.s("خطوة واحدة قبل البدء"), 16f, INK, true))
        val d = tv(
            "فعّل خدمة إمكانية الوصول ليتمكن البوت من قراءة شاشة نسك. على أندرويد 13+ لو الزر رمادي: " +
                "إعدادات ← التطبيقات ← بوت تحدي نسك ← ⋮ ← السماح بالإعدادات المقيّدة.",
            13f, MUTED
        )
        d.setPadding(0, dp(6), 0, dp(8))
        setupCard.addView(d)
        val steps = tv(
            "الخطوات:\n1) اضغط \"فتح معلومات التطبيق\" تحت.\n2) اضغط ⋮ (فوق على اليمين) ← \"السماح بالإعدادات المقيّدة\".\n3) ارجع واضغط \"تفعيل خدمة إمكانية الوصول\" ← بوت تحدي نسك ← شغّله.",
            13f, INK
        )
        steps.setPadding(0, 0, 0, dp(10))
        setupCard.addView(steps)
        setupCard.addView(button("فتح معلومات التطبيق", 0xFFFFFFFF.toInt(), PRIMARY, LINE) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        })
        setupCard.addView(button(Loc.s("تفعيل خدمة إمكانية الوصول"), PRIMARY, 0xFFFFFFFF.toInt()) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        return setupCard
    }

    private fun buildTeachCard(): View {
        teachCard = card()
        teachCard.background = bg(0xFFFFF1E0.toInt(), 18, 0xFFF3C987.toInt())
        teachCard.visibility = View.GONE
        return teachCard
    }

    /** Shows the question the bot stopped on; tapping the right option teaches it and resumes. */
    private fun renderTeach() {
        val q = store.unsureQ
        val opts = store.unsureOpts
        val show = q.isNotEmpty() && !store.running
        val key = if (show) q + "|" + opts else ""
        if (key == shownTeach) return
        shownTeach = key
        teachCard.removeAllViews()
        if (!show) {
            teachCard.visibility = View.GONE
            return
        }
        teachCard.visibility = View.VISIBLE
        teachCard.addView(tv(Loc.s("علّمني الإجابة الصحيحة"), 16f, INK, true))
        val qv = tv(q, 14f, INK)
        qv.setPadding(0, dp(6), 0, dp(4))
        teachCard.addView(qv)
        val hint = tv(Loc.s("اضغط الإجابة الصحيحة وهحفظها وأكمل فورًا."), 12f, MUTED)
        hint.setPadding(0, 0, 0, dp(6))
        teachCard.addView(hint)
        for (o in opts.split('\u0001')) {
            if (o.isBlank()) continue
            val b = button(o, CARD, INK, 0xFFE3C48A.toInt()) { teach(q, o) }
            b.setTypeface(b.typeface, Typeface.NORMAL)
            val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            p.setMargins(0, dp(6), 0, 0)
            b.layoutParams = p
            teachCard.addView(b)
        }
        val skip = tv(Loc.s("تخطي"), 13f, MUTED, true)
        skip.gravity = Gravity.CENTER
        skip.textAlignment = View.TEXT_ALIGNMENT_CENTER
        skip.setPadding(0, dp(12), 0, 0)
        skip.isClickable = true
        skip.setOnClickListener {
            store.unsureQ = ""
            store.unsureOpts = ""
            render()
        }
        teachCard.addView(skip)
    }

    private fun teach(q: String, answer: String) {
        store.learn(q, answer)
        store.unsureQ = ""
        store.unsureOpts = ""
        if (!serviceEnabled()) return
        // Resume: keep the current progress, go back to Nusuk, the bot picks up at the question.
        store.status = Loc.s("شغال...")
        store.endedAt = 0L
        store.running = true
        val pkg = store.pkg
        if (pkg.isNotEmpty()) {
            val li = packageManager.getLaunchIntentForPackage(pkg)
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                try { startActivity(li) } catch (_: Exception) {
                    Toast.makeText(this, "ما قدرتش أفتح نسك. افتحه بإيدك.", Toast.LENGTH_LONG).show()
                }
            }
        }
        render()
    }

    private fun buildControlCard(): View {
        val c = card()

        // status line
        val st = hbox()
        statusDot = dot(GREY, 12)
        statusText = tv(Loc.s("جاهز"), 16f, INK, true)
        st.addView(statusDot)
        st.addView(statusText, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c.addView(st)

        // progress bar
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.layoutDirection = View.LAYOUT_DIRECTION_RTL
        bar.background = bg(LINE, 6)
        val bp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(10))
        bp.setMargins(0, dp(12), 0, dp(14))
        bar.layoutParams = bp
        barFill = View(this)
        barFill.background = bg(GREEN, 6)
        barRest = View(this)
        bar.addView(barFill, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f))
        bar.addView(barRest, lp(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        c.addView(bar)

        // stats
        val stats = hbox()
        val (t1, v1) = statTile(Loc.s("تم حلها"))
        val (t2, v2) = statTile(Loc.s("الزمن"))
        val (t3, v3) = statTile(Loc.s("متوسط السؤال"))
        statSolved = v1; statTime = v2; statAvg = v3
        val m = dp(4)
        for (t in listOf(t1, t2, t3)) {
            val p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.setMargins(m, 0, m, 0)
            stats.addView(t, p)
        }
        c.addView(stats)

        // limit
        val l1 = tv(Loc.s("عدد الأسئلة"), 13.5f, MUTED, true)
        l1.setPadding(0, dp(16), 0, dp(6))
        c.addView(l1)
        val limRow = hbox()
        limitInput = EditText(this)
        limitInput.inputType = InputType.TYPE_CLASS_NUMBER
        limitInput.setText(store.limit.toString())
        // Keep the saved limit in sync, so the floating bubble starts with the number shown here.
        limitInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString()?.toIntOrNull()
                if (n != null && n >= 1 && !store.running) store.limit = n
            }
        })
        limitInput.textSize = 18f
        limitInput.setTypeface(limitInput.typeface, Typeface.BOLD)
        limitInput.gravity = Gravity.CENTER
        limitInput.background = bg(BG, 12, LINE)
        limitInput.setPadding(dp(8), dp(10), dp(8), dp(10))
        limRow.addView(limitInput, lp(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        for (n in listOf(10, 50, 100, 9999)) {
            val chip = tv(if (n >= 9999) "تلقائي" else n.toString(), 14f, PRIMARY, true)
            chip.gravity = Gravity.CENTER
            chip.textAlignment = View.TEXT_ALIGNMENT_CENTER
            chip.background = ripple(bg(0xFFE6F3EE.toInt(), 12))
            chip.setPadding(0, dp(11), 0, dp(11))
            chip.isClickable = true
            chip.setOnClickListener { limitInput.setText(n.toString()) }
            val p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.setMargins(dp(6), 0, 0, 0)
            limRow.addView(chip, p)
        }
        c.addView(limRow)

        // speed
        val l2 = tv(Loc.s("السرعة"), 13.5f, MUTED, true)
        l2.setPadding(0, dp(16), 0, dp(6))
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
                store.speed = i
                applySpeed()
            }
            speedViews.add(s)
            seg.addView(s, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        // floating bubble switch
        val bubRow = hbox()
        val bp2 = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bp2.setMargins(0, dp(16), 0, 0)
        bubRow.layoutParams = bp2
        val bubTexts = vbox()
        bubTexts.addView(tv(Loc.s("الدائرة العائمة داخل نسك"), 14f, INK, true))
        bubTexts.addView(tv(Loc.s("تظهر فوق كل التطبيقات (ماعدا هذا التطبيق). اضغطها للبدء أو الإيقاف، واسحبها لتغيّر مكانها."), 12f, MUTED))
        bubRow.addView(bubTexts, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(this)
        sw.isChecked = store.bubble
        sw.setOnCheckedChangeListener { _, on -> store.bubble = on }
        bubRow.addView(sw)

        val onlyRow = hbox()
        val op = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        op.setMargins(0, dp(10), 0, 0)
        onlyRow.layoutParams = op
        onlyRow.addView(tv(Loc.s("إظهارها داخل نسك فقط"), 13.5f, INK), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw2 = Switch(this)
        sw2.isChecked = store.bubbleOnlyNusuk
        sw2.setOnCheckedChangeListener { _, on -> store.bubbleOnlyNusuk = on }
        onlyRow.addView(sw2)

        // smart guess switch
        val gRow = hbox()
        val gp = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gp.setMargins(0, dp(10), 0, 0)
        gRow.layoutParams = gp
        val gTexts = vbox()
        gTexts.addView(tv(Loc.s("تخمين ذكي بدل التوقف"), 14f, INK, true))
        gTexts.addView(tv(Loc.s("لو سؤالين متشابهين أو خيارين متقاربين يختار الأرجح ويكمل."), 12f, MUTED))
        gRow.addView(gTexts, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw3 = Switch(this)
        sw3.isChecked = store.guess
        sw3.setOnCheckedChangeListener { _, on -> store.guess = on }
        gRow.addView(sw3)

        // online search switch
        val wRow = hbox()
        val wp = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        wp.setMargins(0, dp(10), 0, 0)
        wRow.layoutParams = wp
        val wTexts = vbox()
        wTexts.addView(tv(Loc.s("البحث في النت"), 14f, INK, true))
        wTexts.addView(tv(Loc.s("لو السؤال مش في المكتبة يدوّر عليه في ويكيبيديا ويحفظ الإجابة لو طلعت صح."), 12f, MUTED))
        wRow.addView(wTexts, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw4 = Switch(this)
        sw4.isChecked = store.web
        sw4.setOnCheckedChangeListener { _, on -> store.web = on }
        wRow.addView(sw4)

        // main action
        actionBtn = button(Loc.s("ابدأ الحل"), PRIMARY, 0xFFFFFFFF.toInt()) { onAction() }
        actionBtn.textSize = 17f
        actionBtn.setPadding(dp(16), dp(16), dp(16), dp(16))
        val ap = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ap.setMargins(0, dp(18), 0, 0)
        actionBtn.layoutParams = ap
        c.addView(actionBtn)

        val note = tv(Loc.s("يقف فورًا لو مش متأكد من الإجابة، أو ظهر دفع/باسورد/صلاحية، أو عند الحد اللي حددته."), 11.5f, MUTED)
        note.setPadding(0, dp(10), 0, 0)
        c.addView(note)
        return c
    }

    private fun buildAdvancedCard(): View {
        val c = card()
        val head = tv(Loc.s("إعدادات متقدمة ▾"), 14f, MUTED, true)
        head.isClickable = true
        c.addView(head)
        val box = vbox()
        box.visibility = View.GONE
        val cap = tv(Loc.s("اسم حزمة نسك (اتركه فاضي ليتحدد تلقائيًا)"), 12.5f, MUTED)
        cap.setPadding(0, dp(10), 0, dp(6))
        box.addView(cap)
        pkgInput = EditText(this)
        pkgInput.setText(store.pkg)
        pkgInput.textSize = 14f
        pkgInput.background = bg(BG, 12, LINE)
        pkgInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        box.addView(pkgInput)

        val kc = tv(Loc.s("مفتاح Google Gemini للبحث (اختياري — يتحفظ على موبايلك بس)"), 12.5f, MUTED)
        kc.setPadding(0, dp(14), 0, dp(6))
        box.addView(kc)
        keyInput = EditText(this)
        keyInput.setText(store.geminiKey)
        keyInput.textSize = 14f
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        keyInput.background = bg(BG, 12, LINE)
        keyInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        keyInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { store.geminiKey = s?.toString() ?: "" }
        })
        box.addView(keyInput)

        val mc = tv(Loc.s("موديل Gemini"), 12.5f, MUTED)
        mc.setPadding(0, dp(10), 0, dp(6))
        box.addView(mc)
        modelInput = EditText(this)
        modelInput.setText(store.geminiModel)
        modelInput.textSize = 14f
        modelInput.background = bg(BG, 12, LINE)
        modelInput.setPadding(dp(12), dp(10), dp(12), dp(10))
        modelInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val t = s?.toString()?.trim() ?: ""
                if (t.isNotEmpty()) store.geminiModel = t
            }
        })
        box.addView(modelInput)
        c.addView(box)
        head.setOnClickListener {
            val open = box.visibility == View.VISIBLE
            box.visibility = if (open) View.GONE else View.VISIBLE
            head.text = if (open) Loc.s("إعدادات متقدمة ▾") else "إعدادات متقدمة ▴"
        }
        return c
    }

    private fun buildReportCard(): View {
        val c = card()
        val head = hbox()
        head.addView(tv(Loc.s("التقرير"), 16f, INK, true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val shareBtn = tv(Loc.s("مشاركة"), 13f, PRIMARY, true)
        shareBtn.background = ripple(bg(0xFFE6F3EE.toInt(), 12))
        shareBtn.setPadding(dp(14), dp(8), dp(14), dp(8))
        shareBtn.isClickable = true
        shareBtn.setOnClickListener { share() }
        head.addView(shareBtn)
        c.addView(head)
        val statsBtn = tv("📊  الإحصائيات والسجل", 13f, PRIMARY, true)
        statsBtn.background = ripple(bg(0xFFE6F3EE.toInt(), 12))
        statsBtn.setPadding(dp(14), dp(8), dp(14), dp(8))
        statsBtn.isClickable = true
        statsBtn.setOnClickListener { startActivity(Intent(this, StatsActivity::class.java)) }
        c.addView(statsBtn)
        val appShareBtn = tv("📲  شارك التطبيق", 13f, PRIMARY, true)
        appShareBtn.background = ripple(bg(0xFFE6F3EE.toInt(), 12))
        appShareBtn.setPadding(dp(14), dp(8), dp(14), dp(8))
        appShareBtn.isClickable = true
        appShareBtn.setOnClickListener { shareApp() }
        c.addView(appShareBtn)
        val helpBtn = tv("❓  مساعدة", 13f, PRIMARY, true)
        helpBtn.background = ripple(bg(0xFFE6F3EE.toInt(), 12))
        helpBtn.setPadding(dp(14), dp(8), dp(14), dp(8))
        helpBtn.isClickable = true
        helpBtn.setOnClickListener { showHelp() }
        c.addView(helpBtn)

        emptyView = tv(Loc.s("لسه ما فيش أسئلة. اضغط \"ابدأ الحل\"."), 13f, MUTED)
        emptyView.setPadding(0, dp(12), 0, 0)
        c.addView(emptyView)
        logList = vbox()
        c.addView(logList)
        return c
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onResume() {
        super.onResume()
        try { Reinstaller.onResume(this) } catch (_: Throwable) {}
        store.appVisible = true
        h.post(refresh)
        h.postDelayed({
            try {
                if (!isFinishing && serviceEnabled() && !ServiceState.connected) {
                    android.widget.Toast.makeText(this, "الخدمة مفعّلة لكن واقفة. اقفلها وافتحها من إعدادات إمكانية الوصول.", android.widget.Toast.LENGTH_LONG).show()
                }
            } catch (_: Exception) {}
        }, 2500)
    }

    override fun onPause() {
        store.appVisible = false
        h.removeCallbacks(refresh)
        super.onPause()
    }

    // ------------------------------------------------------------------ actions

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

    private fun onAction() {
        if (store.running) {
            store.running = false
            store.endedAt = System.currentTimeMillis()
            store.status = Loc.s("توقف: أوقفته بإيدك")
            render()
        } else {
            start()
        }
    }

    private fun start() {
        if (!serviceEnabled()) {
            Toast.makeText(this, Loc.s("فعّل خدمة إمكانية الوصول أولًا"), Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val n = limitInput.text.toString().toIntOrNull()
        if (n == null || n < 1) {
            Toast.makeText(this, Loc.s("اكتب عدد الأسئلة (1 أو أكتر)"), Toast.LENGTH_LONG).show()
            return
        }
        var pkg = pkgInput.text.toString().trim()
        if (pkg.isEmpty()) pkg = store.pkg
        if (pkg.isEmpty()) pkg = findNusuk() ?: ""
        if (pkg.isEmpty()) pkg = listOf("com.nusuk.app", "sa.gov.nusuk.app", "sa.gov.nusuk", "com.nusuk.nusukapp", "com.nusuk").firstOrNull { packageManager.getLaunchIntentForPackage(it) != null } ?: ""
        store.limit = n
        store.pkg = pkg
        store.begin()
        if (pkg.isNotEmpty()) {
            val li = packageManager.getLaunchIntentForPackage(pkg)
            if (li != null) startActivity(li)
        } else {
            Toast.makeText(this, Loc.s("ما لقيتش نسك — افتحه بإيدك وهيبدأ تلقائيًا"), Toast.LENGTH_LONG).show()
        }
    }

    private fun share() {
        Diagnostics.share(this, store)
    }

    // ------------------------------------------------------------------ render

    private fun applySpeed() {
        val s = store.speed
        if (s == shownSpeed) return
        shownSpeed = s
        for ((i, v) in speedViews.withIndex()) {
            if (i == s) {
                v.background = ripple(bg(PRIMARY, 11))
                v.setTextColor(0xFFFFFFFF.toInt())
            } else {
                v.background = null
                v.setTextColor(MUTED)
            }
        }
    }

    private fun fmtTime(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format("%02d:%02d", s / 60, s % 60)
    }

    private fun render() {
        val enabled = serviceEnabled()
        val running = store.running
        val status = store.status
        val count = store.count
        val limit = store.limit.coerceAtLeast(1)

        setupCard.visibility = if (enabled) View.GONE else View.VISIBLE
        try { fixStatus.text = Reinstaller.status.ifEmpty { Reinstaller.SUBTITLE } } catch (_: Throwable) {}
        setDot(pillDot, if (enabled) GREEN else RED)
        pillText.text = if (enabled) "الخدمة مفعّلة" else "الخدمة متوقفة"

        val color = when {
            running -> GREEN
            status.startsWith("اكتمل") -> GREEN
            status.startsWith("توقف") -> AMBER
            else -> GREY
        }
        setDot(statusDot, color)
        statusText.text = status

        val fill = count.coerceAtMost(limit).toFloat()
        val rest = (limit - count).coerceAtLeast(0).toFloat()
        if (fill != shownFill || rest != shownRest) {
            shownFill = fill
            shownRest = rest
            (barFill.layoutParams as LinearLayout.LayoutParams).weight = fill
            (barRest.layoutParams as LinearLayout.LayoutParams).weight = rest
            barFill.requestLayout()
        }

        val started = store.startedAt
        val end = if (running) System.currentTimeMillis() else store.endedAt
        val elapsed = if (started > 0 && end >= started) end - started else 0L
        statSolved.text = "$count/$limit"
        statTime.text = if (started > 0) fmtTime(elapsed) else "—"
        statAvg.text = if (count > 0 && elapsed > 0) String.format("%.1f ث", elapsed / 1000.0 / count) else "—"

        if (running) {
            actionBtn.text = Loc.s("إيقاف")
            actionBtn.background = ripple(bg(RED, 14))
        } else {
            actionBtn.text = Loc.s("ابدأ الحل")
            actionBtn.background = ripple(bg(PRIMARY, 14))
        }
        applySpeed()
        renderTeach()

        val log = store.log
        if (log != shownLog) {
            shownLog = log
            renderLog(log)
        }
    }

    private fun renderLog(log: String) {
        logList.removeAllViews()
        if (log.isBlank()) {
            emptyView.visibility = View.VISIBLE
            return
        }
        emptyView.visibility = View.GONE
        val groups = ArrayList<MutableList<String>>()
        for (line in log.split('\n')) {
            if (line.isBlank()) continue
            if (line.startsWith(" ") && groups.isNotEmpty()) groups.last().add(line.trim())
            else groups.add(mutableListOf(line.trim()))
        }
        for (g in groups.asReversed().take(40)) logList.addView(entryView(g))
    }

    private fun entryView(g: List<String>): View {
        val accent = when {
            g[0].startsWith("✗") -> RED
            g[0].startsWith("✋") -> AMBER
            else -> GREEN
        }
        val row = hbox()
        row.gravity = Gravity.TOP
        row.background = bg(BG, 12)
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(10), 0, 0)
        row.layoutParams = p

        val bar = View(this)
        bar.background = bg(accent, 3)
        row.addView(bar, lp(dp(4), ViewGroup.LayoutParams.MATCH_PARENT))

        val col = vbox()
        col.setPadding(dp(12), dp(10), dp(12), dp(10))
        col.addView(tv(g[0], 14f, INK, true))
        for (extra in g.drop(1)) {
            val t = tv(extra, 12.5f, MUTED)
            t.setPadding(0, dp(3), 0, 0)
            col.addView(t)
        }
        row.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun checkForUpdate() {
        Thread {
            val info = UpdateChecker.fetchLatest()
            runOnUiThread {
                if (info != null && !isFinishing && UpdateChecker.isNewer(this, info)) {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("فيه تحديث جديد")
                        .setMessage("نسخة أحدث من التطبيق جاهزة. بعد التحميل افتح الإشعار عشان تثبتها.")
                        .setPositiveButton("تحميل") { _, _ -> UpdateChecker.download(this, info) }
                        .setNegativeButton("لاحقًا", null)
                        .show()
                }
            }
        }.start()
    }

    private fun shareApp() {
        val i = Intent(Intent.ACTION_SEND)
        i.type = "text/plain"
        i.putExtra(Intent.EXTRA_TEXT, "جرّب تطبيق تحدي السيرة لأندرويد. ده تطبيق مستقل ومش تابع لنسك.\nhttps://github.com/faressaber2/nusuk-bot/releases/tag/latest")
        startActivity(Intent.createChooser(i, "شارك التطبيق"))
    }

    private fun showHelp() {
        android.app.AlertDialog.Builder(this)
            .setTitle("المساعدة")
            .setMessage("إزاي يشتغل؟\n• فعّل خدمة إمكانية الوصول من التطبيق ← \"بوت تحدي نسك\" ← فعّله.\n• أندرويد 13 وأحدث: لو الزر رمادي: إعدادات الموبايل ← التطبيقات ← بوت تحدي نسك ← ⋮ فوق ← \"السماح بالإعدادات المقيّدة\"، وبعدين جرّب تاني.\n• افتح نسك وادخل باب السيرة النبوية، وارجع واضغط \"ابدأ الحل\" (أو الدائرة العائمة فوق نسك).\n\nإمتى بيقف؟\n• لو مش متأكد من الإجابة أو السؤال مش في مكتبته.\n• لو ظهرت شاشة دفع أو باسورد أو طلب صلاحية.\n• لو الإجابة طلعت مش \"إجابتك صحيحة\".\n• لما يوصل لعدد الأسئلة اللي حددته.\n\nالمفاتيح\nالبوت بيجيب أكواد من موقع nusukkey.xyz لوحده ويدخلها في نسك. كودك بيتنشر هناك مرة واحدة، وتقدر توقفه من الإعدادات.\n\nالتقرير\nكل سؤال والإجابة بتتسجل. اضغط مطوّلًا على الدائرة العائمة لمشاركة تقرير التشخيص.")
            .setPositiveButton("تمام", null)
            .show()
    }

    private fun welcomeOnce() {
        val sp = getSharedPreferences("loc", MODE_PRIVATE)
        if (sp.getBoolean("welcomed", false)) return
        sp.edit().putBoolean("welcomed", true).apply()
        android.app.AlertDialog.Builder(this)
            .setTitle("أهلاً بيك في بوت تحدي نسك")
            .setMessage("البوت بيحل أسئلة باب السيرة النبوية، ويقف فورًا عند أي شك أو طلب دفع أو باسورد.\n\n1) فعّل خدمة إمكانية الوصول.\n2) اكتب عدد الأسئلة واختار السرعة.\n3) افتح نسك لحد باب السيرة النبوية واضغط ابدأ الحل.")
            .setPositiveButton("تمام", null)
            .setNegativeButton("المساعدة") { _, _ -> showHelp() }
            .show()
    }
}
