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
    private var step = 0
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
        step = savedInstanceState?.getInt("guide_step", 0)?.coerceIn(0, 3) ?: 0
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

        val lead = center(Ui.tv(this, "خطوة ${step + 1} من ٤", 21f, pal.ink, true))
        Ui.dimaTitle(this, lead)
        val lp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = Ui.dp(this, 12)
        holder.addView(lead, lp)

        val iv = ImageView(this)
        val encoded = assets.open("step_${step + 1}.b64").bufferedReader().use { it.readText() }
        val imageBytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
        iv.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size))
        iv.contentDescription = "شرح الخطوة ${step + 1} من ٤"
        iv.adjustViewBounds = true
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        val ip = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ip.bottomMargin = Ui.dp(this, 16)
        holder.addView(iv, ip)

        val b = Ui.primaryButton(this, pal, "فهمت", R.drawable.ic_check) {
            if (step < 3) {
                step++
                build()
                (holder.parent as? ScrollView)?.post { (holder.parent as? ScrollView)?.smoothScrollTo(0, 0) }
            } else {
                openService()
            }
        }
        b.textSize = 18f
        b.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20))
        holder.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("guide_step", step)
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
