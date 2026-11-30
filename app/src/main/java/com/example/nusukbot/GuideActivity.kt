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
        val title: String, val text: String, val mock: List<String>, val hi: Int,
        val btn: String?, val act: (() -> Unit)?, val help: String? = null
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
            Step("افتح إمكانية الوصول", "اضغط الزر، ثم اضغط على «بوت تحدي نسك» في القائمة.",
                listOf("الخدمات المنزّلة", "بوت تحدي نسك   ◀ اضغط هنا", "خدمة أخرى"), 1,
                "افتح الإعدادات", { openA11y() }),
            Step("ستظهر رسالة", "هتظهر رسالة «إعداد مقيّد». اضغط «حسنًا» وارجع هنا.",
                listOf("إعداد مقيّد", "لأمانك، هذا الإعداد غير متاح حاليًا", "[ حسنًا ]"), 2,
                null, null),
            Step("اسمح بالإعدادات المقيّدة", "اضغط الزر، ثم اضغط ⋮ فوق واختر «السماح بالإعدادات المقيّدة».",
                listOf("معلومات التطبيق          ⋮", "السماح بالإعدادات المقيّدة   ◀", "إلغاء التثبيت"), 1,
                "افتح معلومات التطبيق", { openAppInfo() },
                "الزرار مش ظاهر؟ ارجع للخطوة ١ واضغط على «بوت تحدي نسك» مرة، بعدها ارجع هنا وهتلاقي ⋮ فوق."),
            Step("شغّل الخدمة", "اضغط الزر، اختر «بوت تحدي نسك»، وشغّل المفتاح ووافق.",
                listOf("بوت تحدي نسك", "[  ●  مفعّل  ]", "موافق"), 1,
                "افتح الإعدادات", { openA11y() })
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
        page.addView(body, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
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
        // small mock of what the phone will show
        val mock = Ui.vbox(this)
        mock.background = Ui.bg(this, pal.soft, 18, pal.line)
        mock.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10))
        for ((i, l) in s.mock.withIndex()) {
            val r = Ui.tv(this, l, 14.5f, if (i == s.hi) 0xFFFFFFFF.toInt() else pal.muted, i == s.hi)
            r.gravity = Gravity.CENTER
            r.textAlignment = View.TEXT_ALIGNMENT_CENTER
            r.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10))
            if (i == s.hi) r.background = Ui.bg(this, pal.primary, 12)
            mock.addView(r)
        }
        c.addView(mock)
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
