package com.example.nusukbot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.Toast

/** Step-by-step guide: lift the "restricted setting" block, then enable the Accessibility service. */
class GuideActivity : Activity() {

    private lateinit var pal: Ui.Pal
    private var gate = false

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val cn = android.content.ComponentName(this, BotService::class.java)
        return enabled.split(':').any { it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true) }
    }

    private fun unlockIfEnabled() {
        if (!serviceEnabled()) return
        getSharedPreferences("gate", MODE_PRIVATE).edit().putBoolean("guide_done", true).apply()
        if (gate) finish()
    }

    override fun onResume() {
        super.onResume()
        unlockIfEnabled()
    }

    @Deprecated("gate")
    override fun onBackPressed() {
        if (gate && !serviceEnabled()) {
            Toast.makeText(this, "فعّل خدمة إمكانية الوصول أولًا للمتابعة", Toast.LENGTH_SHORT).show()
            return
        }
        super.onBackPressed()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pal = Ui.pal(this)
        gate = intent?.getBooleanExtra("gate", false) == true
        Ui.bars(this, pal)

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)
        val (frame, content) = Ui.header(this, pal)
        if (!gate) content.addView(Ui.backRow(this) { finish() })
        val ttl = Ui.tv(this, "دليل تفعيل الخدمة", 28f, 0xFFFFFFFF.toInt(), true)
        Ui.dimaTitle(this, ttl)
        content.addView(ttl)
        content.addView(Ui.accentBar(this, pal))
        val sub = Ui.tv(this, "الخطوة الأساسية هي تشغيل الخدمة (الخطوة ٢). فك الحظر (الخطوة ١) تحتاجه بعض الهواتف فقط. لكل خطوة زر يفتح الشاشة مباشرة.", 12.5f, 0xCCFFFFFF.toInt())
        sub.setPadding(0, Ui.dp(this, 4), 0, 0)
        content.addView(sub)
        page.addView(frame)

        val body = Ui.vbox(this)
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24))

        body.addView(section(
            "١) فك الإعدادات المقيّدة (لو احتجته)",
            "معلومة: ليست كل الهواتف تحتاج هذه الخطوة. لو الخدمة في الخطوة ٢ رمادية أو ظهرت رسالة حظر، افعل هذه الخطوة ثم ارجع للخطوة ٢.",
            listOf(
                "اضغط الزر تحت لفتح صفحة معلومات التطبيق.",
                "اضغط على الثلاث نقاط ⋮ أعلى الشاشة.",
                "اختر «السماح بالإعدادات المقيّدة» ثم أكّد ببصمتك أو رقمك السري.",
                "لو الثلاث نقاط مش ظاهرة: افتح إعدادات إمكانية الوصول، اضغط على بوت تحدي نسك مرة (هتظهر رسالة حظر)، ارجع لمعلومات التطبيق وهتلاقيها."
            ),
            "فتح معلومات التطبيق"
        ) {
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (_: Throwable) {
                Toast.makeText(this, "تعذر فتح الشاشة، افتح إعدادات الهاتف ثم التطبيقات ثم بوت تحدي نسك", Toast.LENGTH_LONG).show()
            }
        })

        body.addView(section(
            "٢) تشغيل خدمة إمكانية الوصول",
            "الخدمة هي اللي بتخلي البوت يقرأ شاشة نسك ويضغط الإجابة.",
            listOf(
                "اضغط الزر تحت لفتح إعدادات إمكانية الوصول.",
                "ادخل على «التطبيقات المثبتة» أو «الخدمات المنزّلة» (الاسم بيختلف حسب الهاتف).",
                "اختر «بوت تحدي نسك».",
                "شغّل المفتاح ووافق على الرسالة.",
                "ارجع للتطبيق وابدأ الحل."
            ),
            "فتح إعدادات إمكانية الوصول"
        ) {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Throwable) {
                Toast.makeText(this, "تعذر فتح الشاشة، افتح الإعدادات ثم إمكانية الوصول", Toast.LENGTH_LONG).show()
            }
        })

        page.addView(body)
        val sv = ScrollView(this)
        sv.setBackgroundColor(pal.bg)
        sv.isFillViewport = true
        sv.addView(page)
        Ui.applyFont(this, sv)
        setContentView(sv)
    }

    private fun section(title: String, hint: String, steps: List<String>, btn: String, onClick: () -> Unit): View {
        val c = Ui.card(this, pal)
        c.addView(Ui.sectionTitle(this, pal, title))
        c.addView(Ui.sectionHint(this, pal, hint))
        for ((i, s) in steps.withIndex()) {
            val row = Ui.hbox(this)
            row.setPadding(0, Ui.dp(this, 12), 0, 0)
            val badge = Ui.tv(this, (i + 1).toString(), 13f, 0xFFFFFFFF.toInt(), true)
            badge.gravity = android.view.Gravity.CENTER
            badge.textAlignment = View.TEXT_ALIGNMENT_CENTER
            badge.background = Ui.bg(this, pal.primary, 14)
            val bp = Ui.lp(Ui.dp(this, 28), Ui.dp(this, 28))
            bp.setMargins(0, 0, Ui.dp(this, 12), 0)
            row.addView(badge, bp)
            row.addView(Ui.tv(this, s, 14.5f, pal.ink), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            c.addView(row)
        }
        val b = Ui.primaryButton(this, pal, btn, R.drawable.ic_check) { onClick() }
        val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bp.setMargins(0, Ui.dp(this, 18), 0, 0)
        b.layoutParams = bp
        c.addView(b)
        val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, Ui.dp(this, 14))
        c.layoutParams = lp
        return c
    }
}
