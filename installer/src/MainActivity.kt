package dev.faressaber.nusukinstaller

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.app.PendingIntent

const val BOT = "dev.faressaber.nusukbot"
const val ASSET = "nusuk-bot.apk"

/** Receives the result of the install session. */
class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(c: Context, i: Intent) {
        val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
        val p = c.getSharedPreferences("s", 0)
        when (st) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { c.startActivity(confirm) } catch (e: Exception) {
                        p.edit().putString("err", "مقدرتش أفتح شاشة التثبيت. افتح المُثبّت تاني وجرّب.").apply()
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> p.edit().putBoolean("ok", true).remove("err").apply()
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                p.edit().putString("err", "التثبيت اتلغى. دوس الزرار وجرّب تاني.").apply()
            else -> {
                val m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                p.edit().putString("err", "التثبيت فشل (كود $st). $m").apply()
            }
        }
    }
}

class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: SharedPreferences
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var main: Button
    private lateinit var second: Button
    private var busy = false
    private var action: () -> Unit = {}

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun btn(bg: Int, fg: Int, size: Float): Button {
        val b = Button(this)
        b.textSize = size
        b.setTextColor(fg)
        b.isAllCaps = false
        b.typeface = Typeface.DEFAULT_BOLD
        val g = GradientDrawable()
        g.setColor(bg)
        g.cornerRadius = dp(16).toFloat()
        g.setStroke(dp(2), Color.parseColor("#1B5E20"))
        b.background = g
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64))
        lp.topMargin = dp(16)
        b.layoutParams = lp
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("s", 0)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setBackgroundColor(Color.parseColor("#F7F3E8"))
        root.setPadding(dp(28), dp(28), dp(28), dp(28))

        title = TextView(this)
        title.textSize = 26f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setTextColor(Color.parseColor("#1B5E20"))
        title.gravity = Gravity.CENTER
        root.addView(title)

        body = TextView(this)
        body.textSize = 19f
        body.setTextColor(Color.parseColor("#222222"))
        body.gravity = Gravity.CENTER
        body.setLineSpacing(0f, 1.3f)
        body.setPadding(0, dp(20), 0, dp(12))
        root.addView(body)

        main = btn(Color.parseColor("#1B5E20"), Color.WHITE, 20f)
        main.setOnClickListener { action() }
        root.addView(main)

        second = btn(Color.WHITE, Color.parseColor("#1B5E20"), 16f)
        root.addView(second)

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        prefs.registerOnSharedPreferenceChangeListener(this)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        prefs.unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == "ok" || key == "err") busy = false
        refresh()
    }

    private fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()

    private fun botInstalled(): Boolean = try {
        packageManager.getPackageInfo(BOT, 0); true
    } catch (e: Exception) { false }

    private fun refresh() {
        second.visibility = View.GONE
        title.text = "مُثبّت بوت نسك"
        if (prefs.getBoolean("ok", false)) {
            title.text = "تم التثبيت ✅"
            body.text = "البوت اتثبت. دلوقتي هنمسح المُثبّت ده: اضغط «موافق» في الشاشة اللي هتظهر."
            main.text = "افتح البوت"
            main.isEnabled = true
            action = { openBot() }
            second.visibility = View.VISIBLE
            second.text = "امسح المُثبّت"
            second.setOnClickListener { uninstallSelf() }
            if (!prefs.getBoolean("asked", false)) {
                prefs.edit().putBoolean("asked", true).apply()
                uninstallSelf()
            }
            return
        }
        val err = prefs.getString("err", null)
        if (busy) {
            body.text = "جاري التثبيت... لو ظهرتلك شاشة، اضغط «تثبيت»."
            main.text = "استنى شوية..."
            main.isEnabled = false
            return
        }
        main.isEnabled = true
        if (!canInstall()) {
            body.text = "الخطوة الأولى: اسمح للمُثبّت يثبّت تطبيقات.\nهتفتحلك صفحة، فعّل الزرار اللي فيها وارجع هنا."
            main.text = "السماح"
            action = { openPermission() }
            return
        }
        if (err != null) {
            body.text = err
            main.text = "حاول تاني"
        } else {
            body.text = if (botInstalled())
                "هنثبّت آخر نسخة من البوت. دوس الزرار وبعدها اضغط «تثبيت» في الشاشة اللي هتظهر."
            else
                "دوس الزرار وبعدها اضغط «تثبيت» في الشاشة اللي هتظهر."
            main.text = "تثبيت البوت"
        }
        action = { startInstall() }
    }

    private fun openPermission() {
        try {
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        }
    }

    private fun openBot() {
        val i = packageManager.getLaunchIntentForPackage(BOT)
        if (i != null) startActivity(i)
        else Toast.makeText(this, "مش لاقي البوت", Toast.LENGTH_LONG).show()
    }

    private fun uninstallSelf() {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            Toast.makeText(this, "امسح المُثبّت من إعدادات التطبيقات", Toast.LENGTH_LONG).show()
        }
    }

    private fun startInstall() {
        busy = true
        prefs.edit().remove("err").remove("ok").remove("asked").apply()
        refresh()
        Thread {
            try {
                val pi = packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(BOT)
                if (Build.VERSION.SDK_INT >= 33) params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
                val id = pi.createSession(params)
                val s = pi.openSession(id)
                try {
                    s.openWrite("nusuk-bot.apk", 0, -1).use { out ->
                        assets.open(ASSET).use { it.copyTo(out) }
                        s.fsync(out)
                    }
                    val intent = Intent(this, InstallReceiver::class.java)
                    intent.action = "dev.faressaber.nusukinstaller.RESULT"
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val pend = PendingIntent.getBroadcast(this, id, intent, flags)
                    s.commit(pend.intentSender)
                } finally {
                    s.close()
                }
            } catch (e: Exception) {
                val m = if (e is java.io.FileNotFoundException) "ملف البوت مش موجود جوه المُثبّت."
                else "حصلت مشكلة: ${e.javaClass.simpleName} ${e.message ?: ""}"
                prefs.edit().putString("err", m).apply()
            }
        }.start()
    }
}
