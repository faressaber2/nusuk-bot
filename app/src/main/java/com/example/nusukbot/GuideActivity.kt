package com.example.nusukbot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Wizard, one short step per screen: tap the bot in Accessibility, allow restricted settings in App info,
 * then turn the service on. As the first screen (gate) it can't be left until the service is on.
 */
class GuideActivity : Activity() {

    private lateinit var pal: Ui.Pal
    private var gate = false
    private var step = 0

    private class Step(
        val title: String, val text: String, val img: Int,
        val btn: String?, val act: (() -> Unit)?, val help: String? = null,
        val btn2: String? = null, val act2: (() -> Unit)? = null
    )

    private lateinit var steps: List<Step>
    private lateinit var body: LinearLayout
    private lateinit var doneBanner: TextView

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val cn = ComponentName(this, BotService::class.java)
        return enabled.split(':').any { it.equals(cn.flattenToString(), true) || it.equals(cn.flattenToShortString(), true) }
    }

    private fun openA11y() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        catch (_: Throwable) { Toast.makeText(this, "افتح الإعدادات ثم إمكانية الوصول", Toast.LENGTH_LONG).show() }
    }

    /** Deepest link we can: the bot's own accessibility service page (Android 13+ Settings), else the accessibility list. */
    private fun openService() {
        try {
            val i = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            i.putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(this, BotService::class.java).flattenToString())
            startActivity(i)
            return
        } catch (_: Throwable) { }
        openA11y()
    }

    private fun openAppInfo() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        catch (_: Throwable) { Toast.makeText(this, "افتح الإعدادات ثم التطبيقات ثم بوت تحدي نسك", Toast.LENGTH_LONG).show() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pal = Ui.pal(this)
        gate = intent?.getBooleanExtra("gate", false) == true
        Ui.bars(this, pal)
        steps = listOf(
            Step("افتح إمكانية الوصول", "اضغط الزر، وبعدها اضغط على «التطبيقات المثبتة» في الصفحة.",
                R.drawable.guide_1, "افتح الإعدادات", { openA11y() }),
            Step("اختر بوت تحدي نسك", "من قائمة «التطبيقات المثبتة» اضغط على «بوت تحدي نسك».",
                R.drawable.guide_2, "افتح التطبيقات المثبتة", { openService() }),
            Step("شغّل المفتاح", "في صفحة «بوت تحدي نسك» شغّل المفتاح الكبير لحد ما يبقى «قيد التشغيل»، ووافق على رسالة التأكيد.",
                R.drawable.guide_3, "افتح بوت تحدي نسك", { openService() },
                "ظهرت رسالة «إعداد مقيّد»؟ اضغط «حسنًا»، بعدها افتح «معلومات التطبيق» واضغط ⋮ فوق واختر «السماح بالإعدادات المقيّدة»، وارجع للمفتاح.",
                "افتح معلومات التطبيق", { openAppInfo() })
        )

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)
        val (frame, content) = Ui.header(this, pal)
        if (!gate) content.addView(Ui.backRow(this) { finish() })
        val ttl = Ui.tv(this, "دليل تفعيل الخدمة", 28f, 0xFFFFFFFF.toInt(), true)
        Ui.dimaTitle(this, ttl)
        content.addView(ttl)
        content.addView(Ui.accentBar(this, pal))
        page.addView(frame)

        doneBanner = Ui.tv(this, "✔ الخدمة شغالة، كل شيء جاهز", 15f, 0xFFFFFFFF.toInt(), true)
        doneBanner.gravity = Gravity.CENTER
        doneBanner.textAlignment = View.TEXT_ALIGNMENT_CENTER
        doneBanner.background = Ui.bg(this, pal.green, 0)
        doneBanner.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12))
        doneBanner.visibility = View.GONE
        page.addView(doneBanner)

        body = Ui.vbox(this)
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16))
        val sv = android.widget.ScrollView(this)
        sv.addView(body)
        page.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized) render()
    }

    @Deprecated("gate")
    override fun onBackPressed() {
        if (gate && !serviceEnabled()) {
            Toast.makeText(this, "فعّل الخدمة أولًا للمتابعة", Toast.LENGTH_SHORT).show()
            return
        }
        super.onBackPressed()
    }

    private fun render() {
        val on = serviceEnabled()
        doneBanner.visibility = if (on) View.VISIBLE else View.GONE
        if (on) {
            getSharedPreferences("gate", MODE_PRIVATE).edit().putBoolean("guide_done", true).apply()
            if (gate) { finish(); return }
        }
        body.removeAllViews()
        val s = steps[step]
        val c = Ui.card(this, pal)
        c.gravity = Gravity.CENTER_HORIZONTAL
        val count = Ui.tv(this, "خطوة ${step + 1} من ${steps.size}", 13f, pal.muted, true)
        count.gravity = Gravity.CENTER
        count.textAlignment = View.TEXT_ALIGNMENT_CENTER
        c.addView(count)
        val t = Ui.tv(this, s.title, 24f, pal.ink, true)
        t.gravity = Gravity.CENTER
        t.textAlignment = View.TEXT_ALIGNMENT_CENTER
        t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6))
        c.addView(t)
        val d = Ui.tv(this, s.text, 16f, pal.ink)
        d.gravity = Gravity.CENTER
        d.textAlignment = View.TEXT_ALIGNMENT_CENTER
        d.setPadding(0, 0, 0, Ui.dp(this, 16))
        c.addView(d)
        val iv = android.widget.ImageView(this)
        iv.setImageResource(s.img)
        iv.adjustViewBounds = true
        iv.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        iv.background = Ui.bg(this, pal.soft, 12, pal.line)
        iv.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3))
        val ip = LinearLayout.LayoutParams(Ui.dp(this, 210), ViewGroup.LayoutParams.WRAP_CONTENT)
        ip.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(iv, ip)
        if (s.btn != null && s.act != null) {
            val b = Ui.primaryButton(this, pal, s.btn, R.drawable.ic_check) { s.act.invoke() }
            b.textSize = 18f
            b.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20))
            val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            bp.setMargins(0, Ui.dp(this, 20), 0, 0)
            b.layoutParams = bp
            c.addView(b)
        }
        if (s.help != null) {
            val h = Ui.tv(this, s.help, 12.5f, pal.muted)
            h.setPadding(0, Ui.dp(this, 14), 0, 0)
            c.addView(h)
        }
        if (s.btn2 != null && s.act2 != null) {
            val b2 = Ui.outlineButton(this, pal, s.btn2) { s.act2.invoke() }
            val bp2 = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            bp2.setMargins(0, Ui.dp(this, 10), 0, 0)
            c.addView(b2, bp2)
        }
        val nav = Ui.hbox(this)
        nav.setPadding(0, Ui.dp(this, 18), 0, 0)
        if (step > 0) {
            val back = Ui.outlineButton(this, pal, "السابق") { step--; render() }
            val bp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            bp.setMargins(0, 0, Ui.dp(this, 8), 0)
            nav.addView(back, bp)
        }
        if (step < steps.size - 1) {
            val next = Ui.outlineButton(this, pal, "رجعت، التالي") { step++; render() }
            nav.addView(next, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        } else if (!gate) {
            val fin = Ui.outlineButton(this, pal, "إغلاق") { finish() }
            nav.addView(fin, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        c.addView(nav)
        body.addView(c)
        Ui.applyFont(this, body)
    }
}
