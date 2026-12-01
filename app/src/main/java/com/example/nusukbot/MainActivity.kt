package com.example.nusukbot

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray

/** Control screen: setup guide, live progress ring, session settings, start/stop and the answers report. */
class MainActivity : Activity() {

    private companion object {
        @Volatile var bankSize = -1
    }

    private lateinit var store: Store
    private lateinit var pal: Ui.Pal
    private val h = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            render()
            h.postDelayed(this, 500)
        }
    }

    private lateinit var pill: LinearLayout
    private lateinit var homePage: View
    private lateinit var settingsPage: View
    private lateinit var gateView: View
    private lateinit var mainUi: LinearLayout
    private lateinit var gateStatus: TextView
    private lateinit var speedCardView: LinearLayout
    private val navLabels = ArrayList<TextView>()
    private lateinit var pillDot: View
    private lateinit var pillText: TextView
    private lateinit var headerSub: TextView
    private lateinit var accCard: LinearLayout
    private var guideBtn: TextView? = null
    private lateinit var fixCard: LinearLayout
    private lateinit var fixBtn: TextView
    private lateinit var fixStatus: TextView
    private lateinit var setupCard: LinearLayout
    private lateinit var teachCard: LinearLayout
    private var shownTeach: String? = null
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var ring: RingView
    private lateinit var ringCount: TextView
    private lateinit var ringGoal: TextView
    private lateinit var statTime: TextView
    private lateinit var statAvg: TextView
    private lateinit var limitInput: EditText
    private lateinit var actionBtn: TextView
    private lateinit var logList: LinearLayout
    private lateinit var emptyView: TextView
    private val speedViews = ArrayList<TextView>()

    private var shownLog: String? = null
    private var shownSpeed = -1
    private var shownProgress = -1f
    private var dotPulse: ValueAnimator? = null

    // ------------------------------------------------------------------ build

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        Loc.load(this)
        pal = Ui.pal(this)
        try { checkForUpdate() } catch (_: Exception) {}
        try { handleUpdateIntent(intent) } catch (_: Exception) {}
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 33)
        }
        Diagnostics.init(this)
        Ui.bars(this, pal)
        loadBankSize()

        val fixV = buildFixCard()
        val setupV = buildSetupCard()
        val heroV = buildHeroCard()
        val sessionV = buildSessionCard()
        val teachV = buildTeachCard()
        val reportV = buildReportCard()
        val quickV = buildQuickRow()
        val hdr = buildHeader()

        fun pageOf(vararg vs: View): ScrollView {
            val b = Ui.vbox(this)
            b.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 26))
            for (v in vs) b.addView(v)
            val sv = ScrollView(this)
            sv.setBackgroundColor(pal.bg)
            sv.isFillViewport = true
            sv.addView(b)
            return sv
        }
        val homeV = buildHomeExtras()
        accCard = homeV as LinearLayout
        // Home: one big card only. Progress ring, accessibility button, status and the rest live in settings.
        val homeBox = Ui.vbox(this)
        homeBox.setBackgroundColor(pal.bg)
        homeBox.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20))
        homeBox.addView(sessionV, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        homePage = homeBox
        settingsPage = pageOf(heroV, homeV, buildSpeedHolder(), teachV, reportV, quickV, buildSettingsLink())

        gateView = buildGate()
        val content = FrameLayout(this)
        content.addView(homePage)
        content.addView(settingsPage)
        mainUi = Ui.vbox(this)
        mainUi.setBackgroundColor(pal.bg)
        mainUi.addView(content, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        mainUi.addView(buildNavBar())

        val root = FrameLayout(this)
        root.setBackgroundColor(pal.bg)
        root.addView(mainUi, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(gateView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        Ui.applyFont(this, root)
        showTab(0)
        updateGate()
        // The guide is the first screen until the Accessibility service has been on once.
        try {
            val gp = getSharedPreferences("gate", MODE_PRIVATE)
            if (serviceEnabled()) gp.edit().putBoolean("guide_done", true).apply()
            else if (!gp.getBoolean("guide_done", false)) startActivity(Intent(this, GuideActivity::class.java).putExtra("gate", true))
        } catch (_: Throwable) {}
    }

    /** Question-library size, loaded once off the main thread, shown in the header. */
    private fun loadBankSize() {
        if (bankSize > 0) return
        Thread {
            try {
                val txt = assets.open("questions.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                var total = JSONArray(txt).length()
                try {
                    for (n in (assets.list("") ?: emptyArray())) {
                        if (n.startsWith("questions_extra") && n.endsWith(".json")) {
                            total += JSONArray(assets.open(n).bufferedReader(Charsets.UTF_8).use { it.readText() }).length()
                        }
                    }
                } catch (_: Exception) {}
                bankSize = total
                runOnUiThread { if (Ui.alive(this)) updateHeaderSub() }
            } catch (_: Exception) {}
        }.start()
    }

    private fun updateHeaderSub() {
        headerSub.text = if (bankSize > 0)
            Loc.s("باب السيرة النبوية — حل سريع وآمن") + " · " + Loc.s("المكتبة") + " $bankSize " + Loc.s("سؤال")
        else
            Loc.s("باب السيرة النبوية — حل سريع وآمن")
    }

    private fun buildHeader(): View {
        val (frame, content) = Ui.header(this, pal)

        val row = Ui.hbox(this)
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(Ui.logoTile(this, pal))
        val titles = Ui.vbox(this)
        titles.setPadding(Ui.dp(this, 14), 0, 0, 0)
        titles.addView(Ui.tv(this, Loc.s("بوت تحدي نسك"), 26f, 0xFFFFFFFF.toInt(), true))
        headerSub = Ui.tv(this, Loc.s("باب السيرة النبوية — حل سريع وآمن"), 12.5f, 0xCCFFFFFF.toInt())
        headerSub.setPadding(0, Ui.dp(this, 3), 0, 0)
        titles.addView(headerSub)
        updateHeaderSub()
        row.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        pill = Ui.hbox(this)
        pill.background = Ui.ripple(Ui.bg(this, 0x24FFFFFF, 20, 0x38FFFFFF), 0x33FFFFFF)
        pill.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8))
        pill.isClickable = true
        Ui.onTap(pill) {
            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) {}
        }
        pillDot = Ui.dot(this, pal.grey)
        pillText = Ui.tv(this, "", 11.5f, 0xFFFFFFFF.toInt(), true)
        pill.addView(pillDot)
        pill.addView(pillText)
        content.addView(row)
        content.addView(Ui.accentBar(this, pal))
        val pillRow = Ui.hbox(this)
        pillRow.setPadding(0, Ui.dp(this, 14), 0, 0)
        pillRow.addView(pill)
        content.addView(pillRow)
        return frame
    }

    /** Fix-restriction card: the first thing on the first screen, per the user's order. */
    private fun buildFixCard(): View {
        fixCard = Ui.vbox(this)
        val g = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF0B4A33.toInt(), 0xFF052A1D.toInt())
        )
        g.cornerRadius = Ui.dp(this, 24).toFloat()
        g.setStroke(Ui.dp(this, 1), pal.gold)
        fixCard.background = g
        fixCard.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20))
        val p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, 0, 0, Ui.dp(this, 16))
        fixCard.layoutParams = p
        fixCard.elevation = Ui.dp(this, 4).toFloat()

        val titleRow = Ui.hbox(this)
        val shieldWrap = Ui.tonalIcon(this, pal, R.drawable.ic_shield, 40)
        (shieldWrap.background as android.graphics.drawable.GradientDrawable).setColor(Ui.withAlpha(pal.gold, 0x2E))
        titleRow.addView(shieldWrap)
        val titleCol = Ui.vbox(this)
        titleCol.setPadding(Ui.dp(this, 12), 0, 0, 0)
        titleCol.addView(Ui.tv(this, "الزر الرمادي؟", 16.5f, 0xFFFFFFFF.toInt(), true))
        val sub = Ui.tv(this, Reinstaller.SUBTITLE, 12f, 0xD9FFFFFF.toInt())
        sub.setPadding(0, Ui.dp(this, 2), 0, 0)
        titleCol.addView(sub)
        titleRow.addView(titleCol, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fixCard.addView(titleRow)

        fixBtn = Ui.tv(this, Reinstaller.LABEL, 15.5f, 0xFF3D2E05.toInt(), true)
        fixBtn.gravity = Gravity.CENTER
        fixBtn.textAlignment = View.TEXT_ALIGNMENT_CENTER
        fixBtn.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        val fb = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFFE3B754.toInt(), 0xFFC28E10.toInt())
        )
        fb.cornerRadius = Ui.dp(this, 16).toFloat()
        fixBtn.background = Ui.ripple(fb, 0x33000000)
        fixBtn.isClickable = true
        Ui.pressFX(fixBtn)
        Ui.onTap(fixBtn, 1200) { if (!Reinstaller.busy) Reinstaller.fix(this) }
        val fp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fp.setMargins(0, Ui.dp(this, 14), 0, 0)
        fixBtn.layoutParams = fp
        fixCard.addView(fixBtn)

        fixStatus = Ui.tv(this, "", 12f, 0xFFFFFFFF.toInt())
        fixStatus.setPadding(0, Ui.dp(this, 10), 0, 0)
        fixCard.addView(fixStatus)
        return fixCard
    }

    private fun buildSetupCard(): View {
        setupCard = Ui.card(this, pal)
        setupCard.background = Ui.bg(this, pal.goldSoft, 22, Ui.withAlpha(pal.gold, 0x55))
        setupCard.addView(Ui.sectionTitle(this, pal, Loc.s("خطوة واحدة قبل البدء")))
        setupCard.addView(
            Ui.sectionHint(
                this, pal,
                "فعّل خدمة إمكانية الوصول ليتمكن البوت من قراءة شاشة نسك. على أندرويد 13+ لو الزر رمادي: " +
                    "إعدادات ← التطبيقات ← بوت تحدي نسك ← ⋮ ← السماح بالإعدادات المقيّدة."
            )
        )
        val stepTexts = listOf(
            "اضغط \"فتح معلومات التطبيق\" تحت.",
            "اضغط ⋮ (فوق على اليمين) ← \"السماح بالإعدادات المقيّدة\".",
            "ارجع واضغط \"تفعيل خدمة إمكانية الوصول\" ← بوت تحدي نسك ← شغّله."
        )
        for ((i, s) in stepTexts.withIndex()) {
            val row = Ui.hbox(this)
            row.gravity = Gravity.TOP
            val badge = Ui.tv(this, (i + 1).toString(), 13f, 0xFFFFFFFF.toInt(), true)
            badge.gravity = Gravity.CENTER
            badge.textAlignment = View.TEXT_ALIGNMENT_CENTER
            badge.background = Ui.bg(this, pal.gold, 999)
            val bp = Ui.lp(Ui.dp(this, 24), Ui.dp(this, 24))
            bp.setMargins(0, 0, Ui.dp(this, 10), 0)
            row.addView(badge, bp)
            val st = Ui.tv(this, s, 13f, pal.ink)
            row.addView(st, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val rp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rp.setMargins(0, Ui.dp(this, 6), 0, 0)
            row.layoutParams = rp
            setupCard.addView(row)
        }
        val spacer = View(this)
        spacer.layoutParams = Ui.lp(1, Ui.dp(this, 12))
        setupCard.addView(spacer)
        setupCard.addView(Ui.outlineButton(this, pal, "فتح معلومات التطبيق") {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        })
        val primary = Ui.primaryButton(this, pal, Loc.s("تفعيل خدمة إمكانية الوصول"), R.drawable.ic_check) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        val pp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        pp.setMargins(0, Ui.dp(this, 8), 0, 0)
        primary.layoutParams = pp
        setupCard.addView(primary)
        return setupCard
    }

    private fun buildHeroCard(): View {
        val c = Ui.card(this, pal)
        val row = Ui.hbox(this)

        // progress ring with the count inside
        val ringFrame = FrameLayout(this)
        val size = Ui.dp(this, 126)
        ring = RingView(this)
        ring.strokeDp = 12f
        ring.trackColor = pal.soft
        ring.gradientColors = intArrayOf(pal.primaryMid, pal.green, pal.primaryMid)
        ringFrame.addView(ring, FrameLayout.LayoutParams(size, size))
        val center = Ui.vbox(this)
        center.gravity = Gravity.CENTER
        ringCount = Ui.tv(this, "0", 24f, pal.ink, true)
        ringCount.gravity = Gravity.CENTER
        ringCount.textAlignment = View.TEXT_ALIGNMENT_CENTER
        ringGoal = Ui.tv(this, "", 11f, pal.muted)
        ringGoal.gravity = Gravity.CENTER
        ringGoal.textAlignment = View.TEXT_ALIGNMENT_CENTER
        center.addView(ringCount)
        center.addView(ringGoal)
        ringFrame.addView(center, FrameLayout.LayoutParams(size, size))
        row.gravity = Gravity.CENTER
        row.addView(ringFrame)

        // status + mini stats
        val info = Ui.vbox(this)
        info.setPadding(Ui.dp(this, 18), 0, 0, 0)
        val st = Ui.hbox(this)
        statusDot = Ui.dot(this, pal.grey, 12)
        statusText = Ui.tv(this, Loc.s("جاهز"), 16f, pal.ink, true)
        st.addView(statusDot)
        st.addView(statusText, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        info.addView(st)

        val minis = Ui.hbox(this)
        minis.setPadding(0, Ui.dp(this, 12), 0, 0)
        val (m1, v1) = miniStat(Loc.s("الزمن"))
        val (m2, v2) = miniStat(Loc.s("متوسط السؤال"))
        statTime = v1; statAvg = v2
        minis.addView(m1, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val gap = View(this)
        minis.addView(gap, Ui.lp(Ui.dp(this, 8), 1))
        minis.addView(m2, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        info.addView(minis)
        val lbl = Ui.tv(this, "حليت كام سؤال", 17f, pal.ink, true)
        lbl.setPadding(Ui.dp(this, 18), 0, 0, 0)
        row.addView(lbl)
        c.addView(row)
        return c
    }

    private fun miniStat(title: String): Pair<LinearLayout, TextView> {
        val t = Ui.vbox(this)
        t.gravity = Gravity.CENTER
        t.background = Ui.bg(this, pal.soft, 14)
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10))
        val value = Ui.tv(this, "—", 15f, pal.ink, true)
        value.textAlignment = View.TEXT_ALIGNMENT_CENTER
        val cap = Ui.tv(this, title, 10.5f, pal.muted)
        cap.textAlignment = View.TEXT_ALIGNMENT_CENTER
        t.addView(value)
        t.addView(cap)
        return Pair(t, value)
    }

    private fun buildTeachCard(): View {
        teachCard = Ui.card(this, pal)
        teachCard.background = Ui.bg(this, pal.amberSoft, 22, Ui.withAlpha(pal.amber, 0x55))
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
        teachCard.addView(Ui.sectionTitle(this, pal, Loc.s("علّمني الإجابة الصحيحة")))
        val qv = Ui.tv(this, q, 14.5f, pal.ink)
        qv.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4))
        teachCard.addView(qv)
        val hint = Ui.tv(this, Loc.s("اضغط الإجابة الصحيحة وهحفظها وأكمل فورًا."), 12.5f, pal.muted)
        hint.setPadding(0, 0, 0, Ui.dp(this, 8))
        teachCard.addView(hint)
        for (o in opts.split('\u0001')) {
            if (o.isBlank()) continue
            val b = Ui.outlineButton(this, pal, o) { teach(q, o) }
            b.setTypeface(b.typeface, Typeface.NORMAL)
            val p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            p.setMargins(0, Ui.dp(this, 8), 0, 0)
            b.layoutParams = p
            teachCard.addView(b)
        }
        val skip = Ui.tv(this, Loc.s("تخطي"), 13.5f, pal.muted, true)
        skip.gravity = Gravity.CENTER
        skip.textAlignment = View.TEXT_ALIGNMENT_CENTER
        skip.setPadding(0, Ui.dp(this, 14), 0, 0)
        skip.isClickable = true
        Ui.onTap(skip) {
            store.unsureQ = ""
            store.unsureOpts = ""
            render()
        }
        teachCard.addView(skip)
    }

    private fun teach(q: String, answer: String) {
        if (store.running) return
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

    private fun buildSessionCard(): View {
        val c = Ui.card(this, pal)
        c.gravity = Gravity.CENTER
        c.setPadding(Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22), Ui.dp(this, 22))
        val bigTitle = Ui.tv(this, Loc.s("ابدأ حل التحدي"), 28f, pal.ink, true)
        Ui.dimaTitle(this, bigTitle)
        bigTitle.gravity = Gravity.CENTER
        bigTitle.textAlignment = View.TEXT_ALIGNMENT_CENTER
        c.addView(bigTitle)
        val bigSub = Ui.tv(this, Loc.s("اختر عدد الأسئلة واضغط ابدأ، والبوت يحل لك باب السيرة."), 14f, pal.muted)
        bigSub.gravity = Gravity.CENTER
        bigSub.textAlignment = View.TEXT_ALIGNMENT_CENTER
        bigSub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 26))
        c.addView(bigSub)

        // question limit
        val l1 = Ui.tv(this, Loc.s("عدد الأسئلة"), 15f, pal.muted, true)
        l1.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
        l1.gravity = Gravity.CENTER
        l1.textAlignment = View.TEXT_ALIGNMENT_CENTER
        c.addView(l1)
        val limRow = Ui.hbox(this)
        limitInput = Ui.field(this, pal)
        limitInput.inputType = InputType.TYPE_CLASS_NUMBER
        limitInput.setText(store.limit.toString())
        // Keep the saved limit in sync, so the floating bubble starts with the number shown here.
        limitInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c2: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c2: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString()?.toIntOrNull()
                if (n != null && n >= 1 && !store.running) store.limit = n
            }
        })
        limitInput.textSize = 22f
        limitInput.setTypeface(limitInput.typeface, Typeface.BOLD)
        limitInput.gravity = Gravity.CENTER
        limRow.addView(limitInput, Ui.lp(Ui.dp(this, 96), ViewGroup.LayoutParams.WRAP_CONTENT))
        for (n in listOf(10, 50, 100, 9999)) {
            val chip = Ui.chip(this, pal, if (n >= 9999) Loc.s("تلقائي") else n.toString()) { limitInput.setText(n.toString()) }
            val p = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.setMargins(Ui.dp(this, 8), 0, 0, 0)
            limRow.addView(chip, p)
        }
        c.addView(limRow)

        // speed
        val l2 = Ui.tv(this, Loc.s("السرعة"), 13f, pal.muted, true)
        l2.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8))
        speedCardView = Ui.card(this, pal)
        speedCardView.addView(Ui.sectionTitle(this, pal, Loc.s("السرعة")))
        val seg = Ui.hbox(this)
        seg.background = Ui.bg(this, pal.soft, 16, pal.line)
        seg.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4))
        val names = listOf("عادي", "سريع", "فائق ⚡")
        for ((i, name) in names.withIndex()) {
            val s = Ui.tv(this, name, 14f, pal.muted, true)
            s.gravity = Gravity.CENTER
            s.textAlignment = View.TEXT_ALIGNMENT_CENTER
            s.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10))
            s.isClickable = true
            Ui.onTap(s) {
                store.speed = i
                applySpeed()
            }
            speedViews.add(s)
            seg.addView(s, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        speedCardView.addView(seg)

        // main action
        actionBtn = Ui.primaryButton(this, pal, Loc.s("ابدأ الحل"), R.drawable.ic_play) { onAction() }
        actionBtn.textSize = 22f
        actionBtn.setPadding(Ui.dp(this, 16), Ui.dp(this, 30), Ui.dp(this, 16), Ui.dp(this, 30))
        val ap = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ap.setMargins(0, Ui.dp(this, 30), 0, 0)
        actionBtn.layoutParams = ap
        c.addView(actionBtn)
        val gb = Ui.outlineButton(this, pal, Loc.s("دليل تفعيل الخدمة"), R.drawable.ic_help) {
            startActivity(Intent(this, GuideActivity::class.java))
        }
        val gp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        gp.setMargins(0, Ui.dp(this, 14), 0, 0)
        gb.layoutParams = gp
        gb.visibility = View.GONE
        guideBtn = gb
        c.addView(gb)

        val noteRow = Ui.hbox(this)
        noteRow.setPadding(0, Ui.dp(this, 12), 0, 0)
        val note = Ui.tv(this, Loc.s("يقف فورًا لو مش متأكد من الإجابة، أو ظهر دفع/باسورد/صلاحية، أو عند الحد اللي حددته."), 11.5f, pal.muted)
        Ui.iconOn(note, this, R.drawable.ic_shield, pal.muted, 8)
        noteRow.addView(note, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c.addView(noteRow)
        return c
    }

    private fun buildReportCard(): View {
        val c = Ui.card(this, pal)
        val head = Ui.hbox(this)
        head.addView(Ui.sectionTitle(this, pal, Loc.s("التقرير")), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val shareBtn = Ui.chip(this, pal, Loc.s("مشاركة")) { share() }
        Ui.iconOn(shareBtn, this, R.drawable.ic_share, pal.primary, 8)
        shareBtn.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
        head.addView(shareBtn)
        c.addView(head)

        emptyView = Ui.tv(this, Loc.s("لسه ما فيش أسئلة. اضغط \"ابدأ الحل\"."), 13f, pal.muted)
        emptyView.setPadding(0, Ui.dp(this, 12), 0, 0)
        c.addView(emptyView)
        logList = Ui.vbox(this)
        c.addView(logList)
        return c
    }

    private fun buildSpeedHolder(): View = speedCardView

    private fun buildSettingsLink(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, Loc.s("إعدادات متقدمة")))
        c.addView(Ui.sectionHint(this, pal, "المفاتيح، السلوك عند التوقف، وباقي الخيارات."))
        val b = Ui.outlineButton(this, pal, "فتح الإعدادات المتقدمة", R.drawable.ic_gear) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bp.setMargins(0, Ui.dp(this, 10), 0, 0)
        b.layoutParams = bp
        c.addView(b)
        return c
    }

    private fun buildHomeExtras(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, Loc.s("إمكانية الوصول")))
        val b = Ui.primaryButton(this, pal, Loc.s("تفعيل خدمة إمكانية الوصول"), R.drawable.ic_check) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bp.setMargins(0, Ui.dp(this, 10), 0, 0)
        b.layoutParams = bp
        c.addView(b)
        return c
    }

    private fun showTab(i: Int) {
        homePage.visibility = if (i == 0) View.VISIBLE else View.GONE
        settingsPage.visibility = if (i == 1) View.VISIBLE else View.GONE
        for ((k, t) in navLabels.withIndex()) {
            t.setTextColor(if (k == i) pal.primary else pal.muted)
            t.background = if (k == i) Ui.bg(this, pal.primarySoft, 16) else null
        }
    }

    private fun buildNavBar(): View {
        val bar = Ui.hbox(this)
        bar.background = Ui.bg(this, pal.card, 0, pal.line)
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10))
        bar.elevation = Ui.dp(this, 12).toFloat()
        val names = listOf("الرئيسية", "الإعدادات")
        for ((i, n) in names.withIndex()) {
            val t = Ui.tv(this, n, 14.5f, pal.muted, true)
            t.gravity = Gravity.CENTER
            t.textAlignment = View.TEXT_ALIGNMENT_CENTER
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12))
            t.isClickable = true
            Ui.onTap(t, 200) { showTab(i) }
            navLabels.add(t)
            val p = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0)
            bar.addView(t, p)
        }
        val tg = Ui.tv(this, if (pal.dark) "☀" else "☾", 22f, pal.primary, true)
        tg.gravity = Gravity.CENTER
        tg.textAlignment = View.TEXT_ALIGNMENT_CENTER
        tg.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
        tg.background = Ui.bg(this, pal.primarySoft, 16)
        tg.isClickable = true
        Ui.onTap(tg, 300) {
            Ui.setTheme(this, if (Ui.isDark(this)) 1 else 2)
            recreate()
        }
        val tp = Ui.lp(Ui.dp(this, 56), ViewGroup.LayoutParams.WRAP_CONTENT)
        tp.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0)
        bar.addView(tg, tp)
        return bar
    }

    private fun gatePrefs() = getSharedPreferences("gate", MODE_PRIVATE)

    private fun buildGate(): View {
        val root = Ui.vbox(this)
        root.setBackgroundColor(pal.bg)
        root.gravity = Gravity.CENTER
        root.setPadding(Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28), Ui.dp(this, 28))
        root.isClickable = true
        val title = Ui.tv(this, "بوت تحدي نسك", 26f, pal.ink, true)
        title.gravity = Gravity.CENTER
        title.textAlignment = View.TEXT_ALIGNMENT_CENTER
        root.addView(title)
        val sub = Ui.tv(this, "اضغط الزر مرة واحدة لتثبيت التطبيق وتجهيزه.", 14f, pal.muted)
        sub.gravity = Gravity.CENTER
        sub.textAlignment = View.TEXT_ALIGNMENT_CENTER
        sub.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 28))
        root.addView(sub)
        val b = Ui.primaryButton(this, pal, "تثبيت التطبيق", R.drawable.ic_shield) {
            gatePrefs().edit().putBoolean("tapped", true).apply()
            try { if (!Reinstaller.busy) Reinstaller.fix(this) } catch (_: Throwable) {}
        }
        b.textSize = 22f
        b.setPadding(Ui.dp(this, 20), Ui.dp(this, 30), Ui.dp(this, 20), Ui.dp(this, 30))
        root.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        gateStatus = Ui.tv(this, "", 12.5f, pal.muted)
        gateStatus.gravity = Gravity.CENTER
        gateStatus.textAlignment = View.TEXT_ALIGNMENT_CENTER
        gateStatus.setPadding(0, Ui.dp(this, 16), 0, 0)
        root.addView(gateStatus)
        val skip = Ui.tv(this, "متابعة", 14f, pal.primary, true)
        skip.gravity = Gravity.CENTER
        skip.textAlignment = View.TEXT_ALIGNMENT_CENTER
        skip.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18))
        skip.isClickable = true
        Ui.onTap(skip, 300) {
            gatePrefs().edit().putBoolean("done", true).apply()
            updateGate()
        }
        root.addView(skip)
        return root
    }

    /** The install screen shows until the user tapped install once and came back, or skipped, or the service is on. */
    private fun updateGate() {
        val sp = gatePrefs()
        var done = sp.getBoolean("done", false)
        if (!done && (serviceEnabled() || (sp.getBoolean("tapped", false) && !Reinstaller.busy))) {
            sp.edit().putBoolean("done", true).apply()
            done = true
        }
        gateView.visibility = View.GONE   // restriction/reinstall flow removed by the user's order
        try { gateStatus.text = Reinstaller.status } catch (_: Throwable) {}
    }

    private fun buildQuickRow(): View {
        val c = Ui.card(this, pal)
        val row = Ui.hbox(this)
        row.gravity = Gravity.CENTER
        data class Quick(val label: String, val icon: Int, val act: () -> Unit)
        val items = listOf(
            Quick(Loc.s("الإحصائيات"), R.drawable.ic_chart) { startActivity(Intent(this, StatsActivity::class.java)) },
            Quick(Loc.s("الأكواد"), R.drawable.ic_key) { startActivity(Intent(this, CodesActivity::class.java)) },
            Quick(Loc.s("شارك التطبيق"), R.drawable.ic_share) { shareApp() },
            Quick(Loc.s("مساعدة"), R.drawable.ic_help) { showHelp() }
        )
        for ((idx, q) in items.withIndex()) {
            val cell = Ui.vbox(this)
            cell.gravity = Gravity.CENTER
            cell.background = Ui.ripple(Ui.bg(this, pal.soft, 18), Ui.withAlpha(pal.primary, 0x24))
            cell.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 12))
            cell.addView(Ui.tonalIcon(this, pal, q.icon))
            val lb = Ui.tv(this, q.label, 10.5f, pal.ink, true)
            lb.gravity = Gravity.CENTER
            lb.textAlignment = View.TEXT_ALIGNMENT_CENTER
            lb.setPadding(0, Ui.dp(this, 8), 0, 0)
            cell.addView(lb)
            cell.isClickable = true
            Ui.pressFX(cell)
            Ui.onTap(cell) { q.act() }
            if (idx > 0) {
                val gap = View(this)
                row.addView(gap, Ui.lp(Ui.dp(this, 8), 1))
            }
            row.addView(cell, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.addView(row)
        return c
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onResume() {
        super.onResume()
        if (Ui.isDark(this) != pal.dark) { recreate(); return }
        store.appVisible = true
        try { Reinstaller.onResume(this) } catch (_: Throwable) {}
        try { updateGate() } catch (_: Throwable) {}
        h.post(refresh)
        h.postDelayed({
            try {
                if (!isFinishing && serviceEnabled() && !ServiceState.connected) {
                    Toast.makeText(this, "الخدمة مفعّلة لكن واقفة. اقفلها وافتحها من إعدادات إمكانية الوصول.", Toast.LENGTH_LONG).show()
                }
            } catch (_: Exception) {}
        }, 2500)
    }

    override fun onPause() {
        store.appVisible = false
        h.removeCallbacks(refresh)
        dotPulse?.cancel()
        dotPulse = null
        statusDot.alpha = 1f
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
        var pkg = store.pkg.trim()
        if (pkg.isEmpty()) pkg = findNusuk() ?: ""
        if (pkg.isEmpty()) pkg = listOf("com.nusuk.app", "sa.gov.nusuk.app", "sa.gov.nusuk", "com.nusuk.nusukapp", "com.nusuk").firstOrNull { packageManager.getLaunchIntentForPackage(it) != null } ?: ""
        store.limit = n
        store.pkg = pkg
        store.begin()
        try { CodeApi.prefetchAsync(this) } catch (_: Throwable) {}
        if (pkg.isNotEmpty()) {
            val li = packageManager.getLaunchIntentForPackage(pkg)
            if (li != null) {
                try { startActivity(li) } catch (_: Exception) {
                    Toast.makeText(this, Loc.s("ما قدرتش أفتح نسك. افتحه بإيدك."), Toast.LENGTH_LONG).show()
                }
            }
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
        val changed = shownSpeed >= 0
        shownSpeed = s
        for ((i, v) in speedViews.withIndex()) {
            if (i == s) {
                v.background = Ui.ripple(Ui.bg(this, pal.primary, 13), 0x33FFFFFF)
                v.setTextColor(0xFFFFFFFF.toInt())
                if (changed) Ui.selectFX(v)
            } else {
                v.background = null
                v.setTextColor(pal.muted)
            }
        }
    }

    private fun fmtTime(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format("%02d:%02d", s / 60, s % 60)
    }

    private fun render() {
        val enabled = serviceEnabled()
        try { accCard.visibility = if (enabled) View.GONE else View.VISIBLE } catch (_: Throwable) {}
        try { guideBtn?.visibility = if (enabled) View.GONE else View.VISIBLE } catch (_: Throwable) {}
        val running = store.running
        val status = store.status
        val count = store.count
        val limit = store.limit.coerceAtLeast(1)

        try {
            fixStatus.text = Reinstaller.status.ifEmpty { "" }
            gateStatus.text = Reinstaller.status
            fixStatus.visibility = if (Reinstaller.status.isEmpty()) View.GONE else View.VISIBLE
            fixBtn.isEnabled = !Reinstaller.busy
            fixBtn.alpha = if (Reinstaller.busy) 0.6f else 1f
        } catch (_: Throwable) {}
        Ui.setDot(pillDot, if (enabled) pal.green else pal.red)
        pillText.text = if (enabled) Loc.s("الخدمة مفعّلة") else Loc.s("الخدمة متوقفة")

        val color = when {
            running -> pal.green
            status.startsWith("اكتمل") -> pal.green
            status.startsWith("توقف") -> pal.amber
            else -> pal.grey
        }
        Ui.setDot(statusDot, color)
        statusText.text = status

        // pulsing dot while running
        if (running && dotPulse == null) {
            dotPulse = Ui.pulse(statusDot)
        } else if (!running && dotPulse != null) {
            dotPulse?.cancel()
            dotPulse = null
            statusDot.alpha = 1f
        }

        val p = count.coerceAtMost(limit).toFloat() / limit.toFloat()
        if (p != shownProgress) {
            shownProgress = p
            ring.setProgress(p, animate = true)
            ringCount.text = count.toString()
            ringGoal.text = ""
        }

        val started = store.startedAt
        val end = if (running) System.currentTimeMillis() else store.endedAt
        val elapsed = if (started > 0 && end >= started) end - started else 0L
        statTime.text = if (started > 0) fmtTime(elapsed) else "—"
        statAvg.text = if (count > 0 && elapsed > 0) String.format("%.1f ث", elapsed / 1000.0 / count) else "—"

        if (running) {
            actionBtn.text = Loc.s("إيقاف")
            actionBtn.background = Ui.ripple(Ui.bg(this, pal.red, 18), 0x33FFFFFF)
            Ui.iconOn(actionBtn, this, R.drawable.ic_stop, 0xFFFFFFFF.toInt())
        } else {
            actionBtn.text = Loc.s("ابدأ الحل")
            actionBtn.background = Ui.ripple(Ui.primaryGrad(this, pal), 0x33FFFFFF)
            Ui.iconOn(actionBtn, this, R.drawable.ic_play, 0xFFFFFFFF.toInt())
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
            g[0].startsWith("✗") -> pal.red
            g[0].startsWith("✋") -> pal.amber
            else -> pal.green
        }
        val row = Ui.hbox(this)
        row.gravity = Gravity.TOP
        row.background = Ui.bg(this, pal.soft, 14)
        val p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, Ui.dp(this, 10), 0, 0)
        row.layoutParams = p

        val bar = View(this)
        bar.background = Ui.bg(this, accent, 3)
        row.addView(bar, Ui.lp(Ui.dp(this, 4), ViewGroup.LayoutParams.MATCH_PARENT))

        val col = Ui.vbox(this)
        col.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10))
        col.addView(Ui.tv(this, g[0], 14f, pal.ink, true))
        for (extra in g.drop(1)) {
            val t = Ui.tv(this, extra, 12.5f, pal.muted)
            t.setPadding(0, Ui.dp(this, 3), 0, 0)
            col.addView(t)
        }
        row.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        try { handleUpdateIntent(intent) } catch (_: Exception) {}
    }

    /** Tap on the "فيه تحديث — تحديث الآن" notification: install the already-downloaded APK. */
    private fun handleUpdateIntent(i: Intent?) {
        if (i?.action == UpdateChecker.ACTION_UPDATE) {
            UpdateChecker.installDownloaded(this)
        }
    }

    private fun checkForUpdate() {
        UpdateChecker.markChecked(this)
        Thread {
            val info = UpdateChecker.fetchLatest()
            if (info != null && UpdateChecker.isNewer(this, info)) {
                UpdateChecker.download(this, info)  // نزّل في الخلفية قبل ما نعرض الزر
            }
            runOnUiThread {
                if (info != null && Ui.alive(this) && UpdateChecker.isNewer(this, info)) {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("فيه تحديث جديد")
                        .setMessage("نسخة أحدث من التطبيق اتنزّلت وجاهزة للتثبيت.")
                        .setPositiveButton("تحديث الآن") { _, _ ->
                            try {
                                if (!UpdateChecker.installDownloaded(this)) Reinstaller.fix(this)
                            } catch (_: Throwable) {
                                Toast.makeText(this, Loc.s("حصل خطأ مؤقت. جرّب تاني."), Toast.LENGTH_SHORT).show()
                            }
                        }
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
        try {
            startActivity(Intent.createChooser(i, "شارك التطبيق"))
        } catch (_: Exception) {
            Toast.makeText(this, Loc.s("ما قدرتش أفتح المشاركة."), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showHelp() {
        if (!Ui.alive(this)) return
        android.app.AlertDialog.Builder(this)
            .setTitle("المساعدة")
            .setMessage("إزاي يشتغل؟\n• فعّل خدمة إمكانية الوصول من التطبيق ← \"بوت تحدي نسك\" ← فعّله.\n• أندرويد 13 وأحدث: لو الزر رمادي: إعدادات الموبايل ← التطبيقات ← بوت تحدي نسك ← ⋮ فوق ← \"السماح بالإعدادات المقيّدة\"، وبعدين جرّب تاني.\n• افتح نسك وادخل باب السيرة النبوية، وارجع واضغط \"ابدأ الحل\" (أو الدائرة العائمة فوق نسك).\n\nإمتى بيقف؟\n• لو مش متأكد من الإجابة أو السؤال مش في مكتبته.\n• لو ظهرت شاشة دفع أو باسورد أو طلب صلاحية.\n• لو الإجابة طلعت مش \"إجابتك صحيحة\".\n• لما يوصل لعدد الأسئلة اللي حددته.\n\nالمفاتيح\nالبوت بيجيب أكواد من موقع nusukkey.xyz لوحده ويدخلها في نسك. كودك بيتنشر هناك مرة واحدة، وتقدر توقفه من الإعدادات.\n\nالتقرير\nكل سؤال والإجابة بتتسجل. اضغط مطوّلًا على الدائرة العائمة لمشاركة تقرير التشخيص.")
            .setPositiveButton("تمام", null)
            .show()
    }

    private fun welcomeOnce() {
        if (!Ui.alive(this)) return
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
