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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Service-enable screen: one sentence, the picture of the service page, one big button, one fallback line. Gate until the service is on. */
class GuideActivity : Activity() {

    private lateinit var pal: Ui.Pal
    private var gate = false
    private lateinit var holder: LinearLayout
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

    /**
     * Opens the deepest accessibility page each brand allows, trying intents in order (first that starts wins):
     * - Samsung One UI: Samsung's own "installed services" action (com.samsung.accessibility.installed_service, source:
     *   Stack Overflow 62979001 answer 63214655), then com.android.settings Settings$AccessibilityInstalledServiceActivity
     *   (seen on Galaxy A51, android-hilfe.de), both with the highlight extras for our service.
     * - Everyone else: ACCESSIBILITY_DETAILS_SETTINGS (AOSP / Pixel), then ACCESSIBILITY_SETTINGS with the highlight extras.
     * - Last: plain ACCESSIBILITY_SETTINGS. No brand-specific activity names are guessed beyond the ones above.
     */
    private var routeIdx = 0
    private var routeNote: TextView? = null

    /** Each press opens the next Settings route that this phone accepts. Route 1 is the one Android itself uses. */
    private fun openService() {
        val cn = ComponentName(this, BotService::class.java)
        val flat = cn.flattenToString()
        val shortName = cn.flattenToShortString()
        fun withHighlight(i: Intent): Intent {
            val args = Bundle()
            args.putString(":settings:fragment_args_key", flat)
            i.putExtra(":settings:fragment_args_key", flat)
            i.putExtra(":settings:show_fragment_args", args)
            return i
        }
        val routes = ArrayList<Intent>()
        routes.add(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME, shortName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        routes.add(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS").putExtra(Intent.EXTRA_COMPONENT_NAME, flat))
        routes.add(withHighlight(Intent("com.samsung.accessibility.installed_service")))
        routes.add(withHighlight(Intent().setClassName("com.android.settings", "com.android.settings.Settings\$AccessibilityInstalledServiceActivity")))
        routes.add(withHighlight(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
        routes.add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        var n = 0
        while (n < routes.size) {
            val i = routeIdx % routes.size
            routeIdx++
            n++
            try {
                startActivity(routes[i])
                routeNote?.text = "المسار اللي اتفتح: ${i + 1} من ${routes.size}. لو ما وصلتش لصفحة البوت اضغط الزر تاني يجرّب مسار تاني."
                return
            } catch (_: Throwable) { }
        }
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

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)
        page.setPadding(0, Ui.dp(this, 36), 0, 0)
        if (!gate) {
            val br = Ui.backRow(this) { finish() }
            val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            bp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0)
            page.addView(br, bp)
        }
        holder = Ui.vbox(this)
        holder.gravity = Gravity.CENTER_HORIZONTAL
        holder.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), Ui.dp(this, 28))
        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.addView(holder)
        page.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
        build()
    }

    private fun center(t: TextView): TextView {
        t.gravity = Gravity.CENTER
        t.textAlignment = View.TEXT_ALIGNMENT_CENTER
        return t
    }

    private fun build() {
        holder.removeAllViews()

        doneBanner = center(Ui.tv(this, "✔ الخدمة شغالة، كل شيء جاهز", 14f, pal.green, true))
        doneBanner.background = Ui.bg(this, pal.greenSoft, 14)
        doneBanner.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10))
        doneBanner.visibility = View.GONE
        val dp0 = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dp0.bottomMargin = Ui.dp(this, 14)
        holder.addView(doneBanner, dp0)

        val lead = center(Ui.tv(this, "شغّل المفتاح لحد ما يبقى «قيد التشغيل»، ووافق على رسالة التأكيد.", 21f, pal.ink, true))
        Ui.dimaTitle(this, lead)
        lead.setLineSpacing(0f, 1.25f)
        val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = Ui.dp(this, 18)
        holder.addView(lead, lp)

        val frame = LinearLayout(this)
        frame.gravity = Gravity.CENTER
        frame.background = Ui.bg(this, pal.card, 22, pal.line)
        frame.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10))
        val iv = ImageView(this)
        iv.setImageResource(R.drawable.guide_3)
        iv.adjustViewBounds = true
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        frame.addView(iv, LinearLayout.LayoutParams(Ui.dp(this, 190), ViewGroup.LayoutParams.WRAP_CONTENT))
        val fp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        fp.bottomMargin = Ui.dp(this, 22)
        holder.addView(frame, fp)

        val steps = Ui.tv(this, "بعد ما الإعدادات تفتح:\n١) اضغط «التطبيقات المثبتة»\n٢) اختار «بوت تحدي نسك»\n٣) شغّل المفتاح وأكّد", 15f, pal.ink, true)
        steps.gravity = Gravity.CENTER
        steps.textAlignment = View.TEXT_ALIGNMENT_CENTER
        steps.setLineSpacing(0f, 1.45f)
        steps.background = Ui.bg(this, pal.greenSoft, 14)
        steps.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        val sp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        sp.bottomMargin = Ui.dp(this, 14)
        holder.addView(steps, sp)

        val b = Ui.primaryButton(this, pal, "افتح بوت تحدي نسك", R.drawable.ic_check) { openService() }
        b.textSize = 18f
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20))
        holder.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val rn = center(Ui.tv(this, "لو الزر فتح الصفحة الرئيسية بس، اضغطه تاني: بيجرّب طريقة تانية كل مرة.", 12.5f, pal.muted))
        routeNote = rn
        val rp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rp.topMargin = Ui.dp(this, 10)
        holder.addView(rn, rp)

        val help = center(Ui.tv(this, "لو الإعدادات ما فتحتش: الإعدادات ← إمكانية الوصول ← التطبيقات المثبتة (أو الخدمات المنزّلة) ← بوت تحدي نسك. ولو ظهرت «إعداد مقيّد»: معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيّدة.", 12.5f, pal.muted))
        help.setLineSpacing(0f, 1.3f)
        val hp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        hp.topMargin = Ui.dp(this, 18)
        holder.addView(help, hp)

        Ui.applyFont(this, holder)
        update()
    }

    private fun update() {
        val on = serviceEnabled()
        doneBanner.visibility = if (on) View.VISIBLE else View.GONE
        if (on) {
            getSharedPreferences("gate", MODE_PRIVATE).edit().putBoolean("guide_done", true).apply()
            if (gate) finish()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::holder.isInitialized) update()
    }

    @Deprecated("gate")
    override fun onBackPressed() {
        if (gate && !serviceEnabled()) {
            Toast.makeText(this, "فعّل الخدمة أولًا للمتابعة", Toast.LENGTH_SHORT).show()
            return
        }
        super.onBackPressed()
    }
}
