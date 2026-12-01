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
import android.os.Build
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Three illustrated steps with a fixed bottom button; the image fits the remaining height. */
class GuideActivity : Activity() {

    private lateinit var pal: Ui.Pal
    private var step = 0
    private var gate = false
    private lateinit var holder: LinearLayout
    private lateinit var doneBanner: TextView
    private var brand = "stock"

    private val brandNames = listOf(
        "samsung" to "سامسونج", "xiaomi" to "شاومي / ريدمي / بوكو", "oppo" to "أوبو / ريلمي / ون بلس",
        "vivo" to "فيفو", "huawei" to "هواوي / أونر", "infinix" to "إنفينكس / تكنو / آيتل", "stock" to "أندرويد عادي / بيكسل"
    )

    private fun detectBrand(): String {
        val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return when {
            m.contains("samsung") -> "samsung"
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> "xiaomi"
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> "oppo"
            m.contains("vivo") || m.contains("iqoo") -> "vivo"
            m.contains("huawei") || m.contains("honor") -> "huawei"
            m.contains("infinix") || m.contains("tecno") || m.contains("itel") || m.contains("transsion") -> "infinix"
            else -> "stock"
        }
    }

    private fun stepsFor(b: String): List<String> {
        val path = when (b) {
            "xiaomi" -> listOf("افتح الإعدادات", "اختار «إعدادات إضافية»", "اختار «إمكانية الوصول»", "اختار «الخدمات المحمّلة» (أو التطبيقات المثبتة)")
            "oppo" -> listOf("افتح الإعدادات", "اختار «إعدادات إضافية»", "اختار «إمكانية الوصول»", "اختار «التطبيقات المثبتة» (أو الخدمات المحمّلة)")
            "vivo" -> listOf("افتح الإعدادات", "اختار «إعدادات إضافية» أو «الاختصار وإمكانية الوصول»", "اختار «إمكانية الوصول»", "اختار «الخدمات المثبتة»")
            "huawei" -> listOf("افتح الإعدادات", "اختار «الميزات المساعدة» (أو «الإتاحة»)", "اختار «إمكانية الوصول»", "اختار «الخدمات المثبتة» لو ظهرت")
            "infinix" -> listOf("افتح الإعدادات", "اختار «إمكانية الوصول»", "اختار «الخدمات المحمّلة» (أو التطبيقات المثبتة)")
            else -> listOf("افتح الإعدادات", "اختار «إمكانية الوصول»", "اختار «التطبيقات المثبتة» (أو الخدمات المحمّلة)")
        }
        val out = ArrayList<String>()
        out.addAll(path)
        out.add("اضغط على «بوت تحدي نسك»")
        out.add("شغّل المفتاح بتاع الخدمة واضغط «سماح» أو «موافق»")
        out.add("لو المفتاح رمادي أو مكتوب «إعداد مقيّد»: افتح معلومات التطبيق، اضغط النقط التلاتة ⋮ أعلى اليمين، اختار «السماح بالإعدادات المقيّدة»، وارجع كرر الخطوات")
        return out
    }

    private fun buildBrand() {
        holder.removeAllViews()
        doneBanner = center(Ui.tv(this, "✔ الخدمة شغالة، كل شيء جاهز", 14f, pal.green, true))
        doneBanner.background = Ui.bg(this, pal.greenSoft, 14)
        doneBanner.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10))
        doneBanner.visibility = View.GONE
        val bl = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        bl.bottomMargin = Ui.dp(this, 10)
        holder.addView(doneBanner, bl)

        val title = center(Ui.tv(this, "تفعيل إمكانية الوصول", 17f, pal.ink, true))
        Ui.dimaTitle(this, title)
        holder.addView(title, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false
        val chips = Ui.hbox(this)
        for ((key, name) in brandNames) {
            val c = Ui.tv(this, name, 13f, if (key == brand) pal.onPrimarySoft else pal.muted, true)
            c.background = Ui.bg(this, if (key == brand) pal.primarySoft else pal.soft, 16, pal.line)
            c.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
            c.isClickable = true
            Ui.onTap(c, 200L) { brand = key; build() }
            val cp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            cp.setMargins(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10))
            chips.addView(c, cp)
        }
        chipScroll.addView(chips)
        holder.addView(chipScroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val sv = ScrollView(this)
        val list = Ui.vbox(this)
        val steps = stepsFor(brand)
        for ((i, t) in steps.withIndex()) {
            val row = Ui.hbox(this)
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = Ui.bg(this, pal.card, 16, pal.line)
            row.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12))
            val n = center(Ui.tv(this, (i + 1).toString(), 16f, pal.onPrimarySoft, true))
            n.background = Ui.bg(this, pal.primarySoft, 20)
            row.addView(n, Ui.lp(Ui.dp(this, 36), Ui.dp(this, 36)))
            val tx = Ui.tv(this, t, 14.5f, pal.ink)
            val tp = Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            tp.setMargins(Ui.dp(this, 12), 0, 0, 0)
            row.addView(tx, tp)
            val rp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rp.bottomMargin = Ui.dp(this, 8)
            list.addView(row, rp)
        }
        val note = Ui.tv(this, "أسماء القوائم ممكن تختلف شوية حسب إصدار النظام. الزرار تحت بيفتح إمكانية الوصول، وبيتحقق لوحده لما ترجع.", 12f, pal.muted)
        list.addView(note)
        sv.addView(list)
        val svp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        svp.bottomMargin = Ui.dp(this, 8)
        holder.addView(sv, svp)

        val b = Ui.primaryButton(this, pal, "افتح إعدادات إمكانية الوصول", R.drawable.ic_gear) { openService() }
        b.textSize = 17f
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        holder.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        Ui.applyFont(this, holder)
        update()
    }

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
    /**
     * Android blocks third-party apps from opening one service's own page (that Intent is protected by a system-only
     * permission), so the best documented route is the installed-services list; the 3-step card covers the rest.
     * First route this phone accepts wins.
     */
    private fun openService() {
        val flat = ComponentName(this, BotService::class.java).flattenToString()
        fun withHighlight(i: Intent): Intent {
            val args = Bundle()
            args.putString(":settings:fragment_args_key", flat)
            i.putExtra(":settings:fragment_args_key", flat)
            i.putExtra(":settings:show_fragment_args", args)
            return i
        }
        val routes = ArrayList<Intent>()
        routes.add(withHighlight(Intent("com.samsung.accessibility.installed_service")))
        routes.add(withHighlight(Intent().setClassName("com.android.settings", "com.android.settings.Settings\$AccessibilityInstalledServiceActivity")))
        routes.add(withHighlight(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
        routes.add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        for (i in routes) {
            try {
                startActivity(i)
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
        step = savedInstanceState?.getInt("guide_step", 0)?.coerceIn(0, 2) ?: 0
        pal = Ui.pal(this)
        brand = savedInstanceState?.getString("guide_brand") ?: detectBrand()
        gate = intent?.getBooleanExtra("gate", false) == true
        Ui.bars(this, pal)

        val page = Ui.vbox(this)
        page.setBackgroundColor(pal.bg)
        page.setPadding(0, Ui.dp(this, 8), 0, 0)
        if (!gate) {
            val br = Ui.backRow(this) { finish() }
            val bp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            bp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0)
            page.addView(br, bp)
        }
        holder = Ui.vbox(this)
        holder.gravity = Gravity.CENTER_HORIZONTAL
        holder.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 12))
        page.addView(holder, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
        build()
    }

    private fun center(t: TextView): TextView {
        t.gravity = Gravity.CENTER
        t.textAlignment = View.TEXT_ALIGNMENT_CENTER
        return t
    }

    private fun build() {
        if (brand != "samsung") { buildBrand(); return }
        holder.removeAllViews()

        doneBanner = center(Ui.tv(this, "✔ الخدمة شغالة، كل شيء جاهز", 14f, pal.green, true))
        doneBanner.background = Ui.bg(this, pal.greenSoft, 14)
        doneBanner.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10))
        doneBanner.visibility = View.GONE
        val dp0 = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dp0.bottomMargin = Ui.dp(this, 14)
        holder.addView(doneBanner, dp0)

        val lead = center(Ui.tv(this, "خطوة ${step + 1} من ٣", 17f, pal.ink, true))
        Ui.dimaTitle(this, lead)
        val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = Ui.dp(this, 8)
        holder.addView(lead, lp)

        val iv = ImageView(this)
        val encoded = assets.open("step_${step + 2}.b64").bufferedReader().use { it.readText() }
        val imageBytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
        iv.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size))
        iv.contentDescription = "شرح الخطوة ${step + 1} من ٣"
        iv.adjustViewBounds = false
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        val ip = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        ip.bottomMargin = Ui.dp(this, 8)
        holder.addView(iv, ip)

        val b = Ui.primaryButton(this, pal, "فهمت", R.drawable.ic_check) {
            if (step < 2) {
                step++
                build()
            } else {
                openService()
            }
        }
        b.textSize = 18f
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        holder.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("guide_step", step)
        outState.putString("guide_brand", brand)
        super.onSaveInstanceState(outState)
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
