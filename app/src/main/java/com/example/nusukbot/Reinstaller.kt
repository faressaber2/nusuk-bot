package com.example.nusukbot

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Fix restriction": reinstalls this app from its own latest release through a PackageInstaller
 * session. Android 13+ marks sideloaded apps as restricted (accessibility is greyed out) only when the
 * installer is not a session-based installer, so a session reinstall should clear the block.
 * Untested on a real phone. Every step reports a plain status text; on failure the caller keeps
 * the manual guide.
 *
 * API for UI code: Reinstaller.fix(activity), Reinstaller.onResume(activity), Reinstaller.status, Reinstaller.busy.
 */
object Reinstaller {
    const val APK_URL = "https://github.com/faressaber2/nusuk-bot/releases/download/latest/nusuk-bot.apk"
    const val ACTION = "com.example.nusukbot.INSTALL_RESULT"
    const val LABEL = "إزالة الحظر (إعادة تثبيت التطبيق)"
    const val SUBTITLE = "لو إمكانية الوصول رمادي أو مكتوب محظور، اضغط هنا. التطبيق هيعيد تثبيت نفسه."

    @Volatile var status: String = ""
    @Volatile var busy: Boolean = false
    @Volatile private var waitingPermission = false

    private fun canInstall(c: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || c.packageManager.canRequestPackageInstalls()

    /** Button handler. Asks for "install unknown apps" first if needed, then downloads and installs. */
    fun fix(a: Activity) {
        if (busy) return
        try {
            if (!canInstall(a)) {
                waitingPermission = true
                status = "اسمح للتطبيق بتثبيت التطبيقات من الإعدادات اللي هتفتح، وارجع هنا"
                a.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName))
                )
                return
            }
            start(a.applicationContext)
        } catch (e: Throwable) {
            waitingPermission = false
            status = "تعذر البدء. استخدم الشرح اليدوي (معلومات التطبيق ثم السماح بالإعدادات المقيّدة)"
        }
    }

    /** Call from the activity's onResume: continues after the user granted the permission. */
    fun onResume(a: Activity) {
        if (waitingPermission && !busy) {
            waitingPermission = false
            if (canInstall(a)) start(a.applicationContext)
            else status = "الإذن مش متفعل. استخدم الشرح اليدوي"
        }
    }

    private fun start(ctx: Context) {
        if (busy) return
        busy = true
        status = "جاري تنزيل النسخة..."
        Thread {
            var session: PackageInstaller.Session? = null
            var id = -1
            val pi = ctx.packageManager.packageInstaller
            try {
                val conn = URL(APK_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = true
                conn.setRequestProperty("User-Agent", "nusuk-bot")
                if (conn.responseCode != 200) throw RuntimeException("http " + conn.responseCode)
                val total = conn.contentLengthLong
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                if (total > 0) params.setSize(total)
                id = pi.createSession(params)
                val sess = pi.openSession(id)
                session = sess
                var done = 0L
                conn.inputStream.use { input ->
                    sess.openWrite("nusuk-bot.apk", 0, total).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var last = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - last > 400) {
                                last = now
                                status = if (total > 0) "جاري التنزيل " + (done * 100 / total) + "%" else "جاري التنزيل..."
                            }
                        }
                        sess.fsync(out)
                    }
                }
                if (done < 100_000L) throw RuntimeException("small")
                status = "جاري التثبيت... وافق على رسالة أندرويد"
                val intent = Intent(ctx, ResultReceiver::class.java).setAction(ACTION).setPackage(ctx.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pend = PendingIntent.getBroadcast(ctx, id, intent, flags)
                sess.commit(pend.intentSender)
                sess.close()
                session = null
            } catch (e: Throwable) {
                try { session?.abandon() } catch (_: Throwable) {}
                if (id >= 0) try { pi.abandonSession(id) } catch (_: Throwable) {}
                status = "فشل التنزيل أو التثبيت. تأكد من النت واستخدم الشرح اليدوي"
                busy = false
            }
        }.start()
    }

    /** Installs an already-downloaded APK file through a PackageInstaller session (one system confirm). */
    fun installFile(ctx: Context, f: java.io.File) {
        if (busy) return
        busy = true
        status = "جاري تثبيت التحديث..."
        Thread {
            var session: PackageInstaller.Session? = null
            var id = -1
            val pi = ctx.packageManager.packageInstaller
            try {
                val total = f.length()
                if (total < 100_000L) throw RuntimeException("small")
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setSize(total)
                id = pi.createSession(params)
                val sess = pi.openSession(id)
                session = sess
                f.inputStream().use { input ->
                    sess.openWrite("nusuk-bot.apk", 0, total).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        sess.fsync(out)
                    }
                }
                status = "جاري التثبيت... وافق على رسالة أندرويد"
                val intent = Intent(ctx, ResultReceiver::class.java).setAction(ACTION).setPackage(ctx.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pend = PendingIntent.getBroadcast(ctx, id, intent, flags)
                sess.commit(pend.intentSender)
                sess.close()
                session = null
            } catch (e: Throwable) {
                try { session?.abandon() } catch (_: Throwable) {}
                if (id >= 0) try { pi.abandonSession(id) } catch (_: Throwable) {}
                status = "فشل تثبيت التحديث. نزّل النسخة الجديدة يدويًا"
                busy = false
            }
        }.start()
    }

    /** Receives the installer's result. Shows the system confirmation when Android asks for it. */
    class ResultReceiver : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            try {
                when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION")
                        val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                        if (confirm != null) {
                            confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            c.startActivity(confirm)
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> { status = "تم. افتح التطبيق وفعّل إمكانية الوصول"; busy = false }
                    PackageInstaller.STATUS_FAILURE_CONFLICT,
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                        status = "التوقيع مختلف عن النسخة المثبتة. احذف التطبيق وثبته من جديد، أو استخدم الشرح اليدوي"
                        busy = false
                    }
                    else -> { status = "التثبيت ما تمش. استخدم الشرح اليدوي"; busy = false }
                }
            } catch (_: Throwable) {
                busy = false
            }
        }
    }
}
