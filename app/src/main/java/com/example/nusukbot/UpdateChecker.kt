package com.example.nusukbot

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Self-update: on app start and (throttled) every 6 hours in the background, reads the latest
 * published build from GitHub and compares it with this install's versionCode. The release tag
 * "latest" always moves to the published commit, so that tag's build.gradle.kts carries the exact
 * versionCode of the published APK; if that fetch fails, the APK publish time is the fallback.
 * When a newer build exists the APK downloads in the background and a "فيه تحديث" notification
 * offers one clear "تحديث الآن" tap, which opens a PackageInstaller session (system confirm = one tap).
 * No network or no update = nothing happens.
 */
object UpdateChecker {
    data class Info(val publishedAt: Long, val apkUrl: String, val versionCode: Int)

    private const val API = "https://api.github.com/repos/faressaber2/nusuk-bot/releases/tags/latest"
    private const val GRADLE_AT_LATEST = "https://raw.githubusercontent.com/faressaber2/nusuk-bot/latest/app/build.gradle.kts"
    private const val INTERVAL = 6L * 60 * 60 * 1000 - 60_000L
    private const val PREFS = "update_checker"
    private const val NOTIFY_ID = 1007
    const val ACTION_UPDATE = "com.example.nusukbot.UPDATE"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastCheck(ctx: Context): Long = prefs(ctx).getLong("last_check", 0L)

    fun lastCheckText(ctx: Context): String {
        val t = lastCheck(ctx)
        if (t <= 0L) return "لسه"
        val f = SimpleDateFormat("d/M h:mm a", Locale("ar"))
        return f.format(Date(t))
    }

    private fun online(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val n = cm.activeNetwork ?: return false
            val c = cm.getNetworkCapabilities(n) ?: return false
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Throwable) { true } // لو مقدرناش نتأكد نجرّب عادي
    }

    /** Records a completed check and the current version (settings screen reads this). */
    fun markChecked(ctx: Context) {
        prefs(ctx).edit()
            .putLong("last_check", System.currentTimeMillis())
            .putInt("current_version_code", myVersionCode(ctx))
            .putString("current_version_name", try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (e: Throwable) { "?" })
            .apply()
    }

    /** Throttled entry point (App start + any process start). force=true skips the 6-hour gap. */
    fun autoCheck(ctx: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck(ctx) < INTERVAL) return
        if (!online(ctx)) return
        markChecked(ctx)
        Thread {
            try {
                // Cheap probe first: one tiny file. The release API and the download only run when newer.
                val pv = publishedVersionCode()
                if (pv > 0 && pv <= myVersionCode(ctx)) return@Thread
                val info = fetchLatest() ?: return@Thread
                if (!isNewer(ctx, info)) return@Thread
                val apk = downloaded(ctx, info) ?: download(ctx, info)
                if (apk != null) notifyUpdate(ctx, info)
            } catch (_: Throwable) {}
        }.start()
    }

    /** Manual "check now" from settings: always checks, downloads in the background, reports via onDone(message, updateReady). */
    fun checkNow(a: android.app.Activity, onDone: (String, Boolean) -> Unit) {
        markChecked(a)
        Thread {
            var msg: String
            var ready = false
            try {
                if (!online(a)) {
                    msg = "مفيش نت دلوقتي. جرّب تاني."
                } else {
                    val info = fetchLatest()
                    if (info == null) msg = "مقدرتش أوصل لسيرفر التحديثات. جرّب تاني."
                    else if (!isNewer(a, info)) msg = "أنت على آخر إصدار."
                    else {
                        val apk = downloaded(a, info) ?: download(a, info)
                        if (apk != null) { ready = true; msg = "فيه تحديث جديد جاهز للتثبيت." }
                        else msg = "فيه تحديث بس التحميل فشل. جرّب تاني."
                    }
                }
            } catch (e: Throwable) { msg = "حصل خطأ مؤقت. جرّب تاني." }
            val m = msg; val r = ready
            a.runOnUiThread { try { onDone(m, r) } catch (_: Throwable) {} }
        }.start()
    }

    private fun myVersionCode(ctx: Context): Int = try {
        val p = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) p.longVersionCode.toInt() else @Suppress("DEPRECATION") p.versionCode
    } catch (e: Throwable) { 0 }

    /** One-shot fetch of the published release (null on any failure). */
    fun fetchLatest(): Info? {
        return try {
            val j = JSONObject(get(API) ?: return null)
        val assets = j.getJSONArray("assets")
        var publishedAt = 0L
        var apkUrl = ""
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name") == "nusuk-bot.apk") {
                publishedAt = f.parse(a.getString("updated_at"))?.time ?: 0L
                apkUrl = a.getString("browser_download_url")
                break
            }
        }
            if (apkUrl.isEmpty()) null else Info(publishedAt, apkUrl, publishedVersionCode())
        } catch (e: Exception) { null }
    }

    /** versionCode of the published build, read from the moving "latest" tag (0 = unknown). */
    private fun publishedVersionCode(): Int = try {
        val g = get(GRADLE_AT_LATEST) ?: ""
        Regex("versionCode\\s*=\\s*(\\d+)").find(g)?.groupValues?.get(1)?.toInt() ?: 0
    } catch (e: Throwable) { 0 }

    private fun get(u: String): String? {
        val c = (URL(u).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "nusuk-bot")
        }
        return try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) { null }
    }

    fun isNewer(ctx: Context, info: Info): Boolean {
        if (info.versionCode > 0) return info.versionCode > myVersionCode(ctx)
        val installed = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime } catch (e: Exception) { Long.MAX_VALUE }
        return info.publishedAt > installed + 60_000L
    }

    private fun updateFile(ctx: Context) = File(ctx.filesDir, "nusuk-update.apk")

    /** Already-downloaded copy of this exact release, if still on disk. */
    private fun downloaded(ctx: Context, info: Info): File? {
        val f = updateFile(ctx)
        return if (f.exists() && f.length() > 100_000L && prefs(ctx).getLong("downloaded_at", 0L) == info.publishedAt) f else null
    }

    /** Background download of the APK; returns the file when complete. */
    fun download(ctx: Context, info: Info): File? {
        val tmp = File(ctx.filesDir, "nusuk-update.part")
        return try {
            val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "nusuk-bot")
            }
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            if (tmp.length() < 100_000L) { tmp.delete(); null } else {
                val f = updateFile(ctx)
                tmp.renameTo(f)
                prefs(ctx).edit().putLong("downloaded_at", info.publishedAt).apply()
                f
            }
        } catch (e: Throwable) { try { tmp.delete() } catch (_: Throwable) {}; null }
    }

    private fun notifyUpdate(ctx: Context, info: Info) {
        try {
            Notifier.ensureChannel(ctx)
            val tap = Intent(ctx, MainActivity::class.java).setAction(ACTION_UPDATE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_IMMUTABLE else 0)
            val pend = PendingIntent.getActivity(ctx, 7, tap, flags)
            val ver = if (info.versionCode > 0) " (الإصدار الجديد ${info.versionCode})" else ""
            val n = Notification.Builder(ctx, "run_status")
                .setSmallIcon(R.drawable.ic_share)
                .setContentTitle("فيه تحديث$ver")
                .setContentText("تحديث الآن")
                .setContentIntent(pend)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(NOTIFY_ID, n)
        } catch (_: Throwable) {}
    }

    /** Called from MainActivity when the user taps "تحديث الآن". Asks for install permission if needed. */
    fun installDownloaded(a: android.app.Activity): Boolean {
        val f = updateFile(a)
        if (!f.exists() || f.length() < 100_000L) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !a.packageManager.canRequestPackageInstalls()) {
            try {
                a.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:" + a.packageName)))
            } catch (_: Throwable) {}
            return true
        }
        Reinstaller.installFile(a.applicationContext, f)
        return true
    }
}
