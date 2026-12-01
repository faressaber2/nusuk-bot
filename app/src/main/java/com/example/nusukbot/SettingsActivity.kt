package com.example.nusukbot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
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

    private lateinit var store: Store
    private lateinit var pal: Ui.Pal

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
        pal = Ui.pal(this)
        Ui.bars(this, pal)

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)
        page.addView(buildHeader())

        val body = Ui.vbox(this)
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16))
        body.addView(buildThemeCard())
        body.addView(buildGuideCard())
        body.addView(buildLimitCard().also { it.visibility = View.GONE })
        body.addView(buildSpeedCard().also { it.visibility = View.GONE })
        body.addView(buildKeysCard())
        body.addView(buildBehaviorCard())
        body.addView(buildAdvancedCard())
        body.addView(buildVersionCard())
        page.addView(body)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(pal.bg)
        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.addView(page)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildBottomBar().also { it.visibility = View.GONE })
        setContentView(root)
        Ui.applyFont(this, root)

        render()
        sv.post { Ui.staggerIn(body) }
    }

    /** الإصدار الحالي وآخر فحص للتحديث (UpdateChecker كل ٦ ساعات). */
    private fun buildVersionCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "التحديثات"))
        val ver = try {
            val p = packageManager.getPackageInfo(packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= 28) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
            "${p.versionName} ($code)"
        } catch (e: Throwable) { "?" }
        c.addView(Ui.sectionHint(this, pal,
            "الإصدار $ver — آخر فحص: ${UpdateChecker.lastCheckText(this)}"))
        val perfLine = try { Store(this).perf } catch (_: Throwable) { "" }
        c.addView(Ui.sectionHint(this, pal, if (perfLine.isNotEmpty()) perfLine else "⏱ لسه مفيش قياس: شغّل البوت على سؤال واحد وارجع هنا."))
        c.addView(Ui.sectionHint(this, pal, "التطبيق بيفحص نفسه تلقائيًا كل ٦ ساعات، ولو لقى نسخة أحدث بينزّلها ويعرض زر تحديث الآن."))
        val btn = Ui.outlineButton(this, pal, "البحث عن تحديث", R.drawable.ic_help) {}
        btn.setOnClickListener {
            btn.isEnabled = false
            Toast.makeText(this, Loc.s("بدور على تحديث..."), Toast.LENGTH_SHORT).show()
            UpdateChecker.checkNow(this) { msg, ready ->
                btn.isEnabled = true
                if (!Ui.alive(this)) return@checkNow
                if (ready) {
                    android.app.AlertDialog.Builder(this)
                        .setTitle("فيه تحديث جديد")
                        .setMessage(msg)
                        .setPositiveButton("تحديث الآن") { _, _ ->
                            try {
                                if (!UpdateChecker.installDownloaded(this)) Reinstaller.fix(this)
                            } catch (_: Throwable) {
                                Toast.makeText(this, Loc.s("حصل خطأ مؤقت. جرّب تاني."), Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("لاحقًا", null)
                        .show()
                } else {
                    Toast.makeText(this, Loc.s(msg), Toast.LENGTH_LONG).show()
                }
            }
        }
        val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bp.setMargins(0, Ui.dp(this, 10), 0, 0)
        btn.layoutParams = bp
        c.addView(btn)
        return c
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    // ---------------------------------------------------------------- cards

    private fun buildHeader(): View {
        val (frame, content) = Ui.header(this, pal)
        content.addView(Ui.backRow(this) { finish() })
        val ttl = Ui.tv(this, "الإعدادات", 28f, 0xFFFFFFFF.toInt(), true)
        Ui.dimaTitle(this, ttl)
        content.addView(ttl)
        content.addView(Ui.accentBar(this, pal))
        val sub = Ui.tv(this, "كل حاجة بتتحفظ فورًا. عدد الأسئلة والسرعة بيتقفلوا أثناء الحل.", 12.5f, 0xCCFFFFFF.toInt())
        sub.setPadding(0, Ui.dp(this, 4), 0, 0)
        content.addView(sub)
        return frame
    }

    private fun buildGuideCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "دليل تفعيل الخدمة"))
        c.addView(Ui.sectionHint(this, pal, "خطوات مصورة بالكلام لتفعيل إمكانية الوصول وفك الإعدادات المقيّدة."))
        val b = Ui.outlineButton(this, pal, "فتح الدليل", R.drawable.ic_help) {
            startActivity(Intent(this, GuideActivity::class.java))
        }
        val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bp.setMargins(0, Ui.dp(this, 10), 0, 0)
        b.layoutParams = bp
        c.addView(b)
        return c
    }

    private fun buildThemeCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "المظهر"))
        c.addView(Ui.sectionHint(this, pal, "تلقائي يتبع وضع الجهاز."))
        val row = Ui.hbox(this)
        row.setPadding(0, Ui.dp(this, 10), 0, 0)
        val cur = Ui.theme(this)
        val names = listOf("تلقائي", "فاتح", "داكن")
        for ((i, n) in names.withIndex()) {
            val chip = Ui.chip(this, pal, n) {
                if (Ui.theme(this) != i) {
                    Ui.setTheme(this, i)
                    recreate()
                }
            }
            if (i == cur) {
                chip.background = Ui.ripple(Ui.bg(this, pal.primary, 16), 0x33FFFFFF)
                chip.setTextColor(0xFFFFFFFF.toInt())
            }
            val p = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0)
            row.addView(chip, p)
        }
        c.addView(row)
        return c
    }

    private fun buildLimitCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "عدد الأسئلة في الجلسة"))
        c.addView(Ui.sectionHint(this, pal, "الحد اللي البوت يقف عنده. بيبدأ من جديد كل مرة تضغط ابدأ."))

        val row = Ui.hbox(this)
        val minus = Ui.outlineButton(this, pal, "−") {
            val n = (limitInput.text.toString().toIntOrNull() ?: store.limit) - 5
            limitInput.setText(n.coerceAtLeast(1).toString())
        }
        limitInput = Ui.field(this, pal)
        limitInput.inputType = InputType.TYPE_CLASS_NUMBER
        limitInput.setText(store.limit.toString())
        limitInput.textSize = 20f
        limitInput.setTypeface(limitInput.typeface, android.graphics.Typeface.BOLD)
        limitInput.gravity = Gravity.CENTER
        limitInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString()?.toIntOrNull()
                if (n != null && n >= 1 && !store.running) store.limit = n
            }
        })
        val plus = Ui.outlineButton(this, pal, "+") {
            val n = (limitInput.text.toString().toIntOrNull() ?: store.limit) + 5
            limitInput.setText(n.coerceAtMost(999).toString())
        }
        row.addView(minus, Ui.lp(Ui.dp(this, 56), ViewGroup.LayoutParams.WRAP_CONTENT))
        val p = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        p.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0)
        row.addView(limitInput, p)
        row.addView(plus, Ui.lp(Ui.dp(this, 56), ViewGroup.LayoutParams.WRAP_CONTENT))
        c.addView(row)

        val chips = Ui.hbox(this)
        chips.setPadding(0, Ui.dp(this, 10), 0, 0)
        var first = true
        for (n in listOf(10, 25, 50, 100)) {
            if (!first) {
                val gap = View(this)
                chips.addView(gap, Ui.lp(Ui.dp(this, 8), 1))
            }
            first = false
            val chip = Ui.chip(this, pal, n.toString()) { if (!store.running) limitInput.setText(n.toString()) }
            chips.addView(chip, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.addView(chips)

        limitNote = Ui.tv(this, "", 11.5f, pal.amber)
        limitNote.setPadding(0, Ui.dp(this, 10), 0, 0)
        c.addView(limitNote)
        return c
    }

    private fun buildSpeedCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "السرعة"))
        c.addView(Ui.sectionHint(this, pal, "أسرع = وقت أقل بين الخطوات. لو ظهرت أخطاء أو تخطّى أسئلة، ارجع لسريع."))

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
                if (store.running) {
                    Toast.makeText(this, "أوقف الجلسة الأول عشان تغيّر السرعة", Toast.LENGTH_SHORT).show()
                    return@onTap
                }
                store.speed = i
                applySpeed()
            }
            speedViews.add(s)
            seg.addView(s, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.addView(seg)

        speedNote = Ui.tv(this, "", 11.5f, pal.muted)
        speedNote.setPadding(0, Ui.dp(this, 10), 0, 0)
        c.addView(speedNote)
        return c
    }

    private fun buildKeysCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "تبادل الأكواد وجمع المفاتيح"))
        c.addView(Ui.sectionHint(this, pal, "لما يخلص عدد الأسئلة، يجمع المفاتيح من قائمة الأكواد لوحده."))

        val cp = getSharedPreferences("codes", MODE_PRIVATE)
        c.addView(Ui.switchRow(this, pal, "مشاركة كودك على nusukkey.xyz", "بيرفع كودك مرة واحدة بس، بدون اسم أو بيانات. مفعّل افتراضيًا.", cp.getBoolean("site_upload", true)) { cp.edit().putBoolean("site_upload", it).apply() })
        c.addView(Ui.switchRow(this, pal, "جمع المفاتيح تلقائيًا", "بيشتغل بعد آخر سؤال في الجلسة.", store.autoKeys) { on ->
            store.autoKeys = on
            keysGoalRow.visibility = if (on) View.VISIBLE else View.GONE
        })

        keysGoalRow = Ui.hbox(this)
        val p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, Ui.dp(this, 12), 0, 0)
        keysGoalRow.layoutParams = p
        keysGoalRow.addView(Ui.tv(this, "عدد المفاتيح المطلوب", 13.5f, pal.ink), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        keyGoalInput = Ui.field(this, pal)
        keyGoalInput.inputType = InputType.TYPE_CLASS_NUMBER
        keyGoalInput.setText(store.keyGoal.toString())
        keyGoalInput.textSize = 16f
        keyGoalInput.gravity = Gravity.CENTER
        keyGoalInput.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        keyGoalInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString()?.toIntOrNull()
                if (n != null && n >= 1) store.keyGoal = n
            }
        })
        keysGoalRow.addView(keyGoalInput, Ui.lp(Ui.dp(this, 72), ViewGroup.LayoutParams.WRAP_CONTENT))
        keysGoalRow.visibility = if (store.autoKeys) View.VISIBLE else View.GONE
        c.addView(keysGoalRow)

        val open = Ui.outlineButton(this, pal, "افتح قائمة الأكواد", R.drawable.ic_key) {
            startActivity(Intent(this, CodesActivity::class.java))
        }
        val op = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        op.setMargins(0, Ui.dp(this, 12), 0, 0)
        open.layoutParams = op
        c.addView(open)
        return c
    }

    private fun buildBehaviorCard(): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, "سلوك البوت"))
        c.addView(Ui.sectionHint(this, pal, "إيه اللي يحصل لو السؤال مش واضح أو مش موجود."))

        c.addView(Ui.switchRow(this, pal, "English UI", "يطبّق على الشاشة الرئيسية وشاشة الأكواد بعد ما تفتح التطبيق تاني. العربي هو الافتراضي.", Loc.en) { Loc.set(this, it) })
        c.addView(Ui.switchRow(this, pal, "إشعار الحالة أثناء التشغيل", "بيبيّن العدد وآخر خطوة وسبب التوقف، وفيه زر إيقاف واستئناف.", store.notify) { store.notify = it; Notifier.update(this, true) })
        c.addView(Ui.switchRow(this, pal, "تخمين ذكي بدل التوقف", "لو خيارين متقاربين يختار الأرجح ويكمل. 3 غلط ورا بعض = يوقف.", store.guess) { store.guess = it })
        c.addView(Ui.switchRow(this, pal, "السيرة أولًا في كل دور", "البوت بيحل السيرة بس. لو ظهر خطأ وهو بيفتح السيرة بيلعب دور من المدينة، وبعده يرجع يجرّب السيرة تاني. لو قفلته يفضل في المدينة لحد آخر الجلسة.", store.seerahFirst) { store.seerahFirst = it })
        c.addView(Ui.switchRow(this, pal, "البحث في النت", "لو السؤال مش في المكتبة يدوّر في ويكيبيديا قبل ما يقف.", store.web) { store.web = it })
        c.addView(Ui.switchRow(this, pal, "الدائرة العائمة داخل نسك", "زرار عايم يبدأ ويوقف من غير ما تخرج من نسك.", store.bubble) { store.bubble = it })
        c.addView(Ui.switchRow(this, pal, "الدائرة داخل نسك فقط", "اقفلها لو مش عايزها تظهر فوق تطبيقات تانية.", store.bubbleOnlyNusuk) { store.bubbleOnlyNusuk = it })
        return c
    }

    private fun buildAdvancedCard(): View {
        val c = Ui.card(this, pal)
        val head = Ui.tv(this, "متقدم ▾", 14f, pal.muted, true)
        head.isClickable = true
        c.addView(head)

        val box = Ui.vbox(this)
        box.visibility = View.GONE
        Ui.onTap(head) {
            val open = box.visibility == View.VISIBLE
            box.visibility = if (open) View.GONE else View.VISIBLE
            head.text = if (open) "متقدم ▾" else "متقدم ▴"
        }

        box.addView(Ui.sectionHint(this, pal, "اسم حزمة نسك (سيبه فاضي ليتحدد تلقائيًا)"))
        val pkgInput = Ui.field(this, pal)
        pkgInput.setText(store.pkg)
        pkgInput.textSize = 14f
        pkgInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            override fun afterTextChanged(s: Editable?) { store.pkg = s?.toString()?.trim() ?: "" }
        })
        box.addView(pkgInput)

        box.addView(Ui.sectionHint(this, pal, "مفتاح Gemini (اختياري، بيتحفظ على الموبايل بس)"))
        val keyInput = Ui.field(this, pal)
        keyInput.setText(store.geminiKey)
        keyInput.textSize = 14f
        keyInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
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
        val bar = Ui.vbox(this)
        bar.background = Ui.bg(this, pal.card, 0, pal.line)
        bar.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16))
        bar.elevation = Ui.dp(this, 12).toFloat()

        stateText = Ui.tv(this, "", 12f, pal.muted, true)
        stateText.setPadding(0, 0, 0, Ui.dp(this, 8))
        bar.addView(stateText)

        val row = Ui.hbox(this)
        actionBtn = Ui.primaryButton(this, pal, "ابدأ الحل", R.drawable.ic_play) { onAction() }
        actionBtn.textSize = 17f
        actionBtn.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16))
        row.addView(actionBtn, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        resetBtn = Ui.outlineButton(this, pal, "تصفير") { resetProgress() }
        resetBtn.setTextColor(pal.muted)
        val rp = Ui.lp(Ui.dp(this, 96), ViewGroup.LayoutParams.WRAP_CONTENT)
        rp.setMargins(Ui.dp(this, 8), 0, 0, 0)
        row.addView(resetBtn, rp)
        bar.addView(row)
        return bar
    }

    // ---------------------------------------------------------------- state

    private fun applySpeed() {
        val s = store.speed
        for ((i, v) in speedViews.withIndex()) {
            if (i == s) {
                v.background = Ui.ripple(Ui.bg(this, pal.primary, 13), 0x33FFFFFF)
                v.setTextColor(0xFFFFFFFF.toInt())
            } else {
                v.background = null
                v.setTextColor(pal.muted)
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

        actionBtn.text = if (running) "إيقاف" else "ابدأ الحل"
        if (running) {
            actionBtn.background = Ui.ripple(Ui.bg(this, pal.red, 18), 0x33FFFFFF)
            Ui.iconOn(actionBtn, this, R.drawable.ic_stop, 0xFFFFFFFF.toInt())
        } else {
            actionBtn.background = Ui.ripple(Ui.primaryGrad(this, pal), 0x33FFFFFF)
            Ui.iconOn(actionBtn, this, R.drawable.ic_play, 0xFFFFFFFF.toInt())
        }
        stateText.text = if (running) "شغال — ${store.count} / ${store.limit}" else "متوقف — ${store.status}"
        stateText.setTextColor(if (running) pal.primary else pal.muted)
        resetBtn.visibility = if (running) View.GONE else View.VISIBLE
        applySpeed()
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
            if (li != null) {
                try { startActivity(li) } catch (_: Exception) {
                    Toast.makeText(this, "ما قدرتش أفتح نسك. افتحه بإيدك.", Toast.LENGTH_LONG).show()
                }
            }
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
