package com.example.nusukbot

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Checks the "latest" GitHub release. Newer = its APK was published after this install. */
object UpdateChecker {
    data class Info(val publishedAt: Long, val apkUrl: String)

    private const val API = "https://api.github.com/repos/faressaber2/nusuk-bot/releases/tags/latest"

    fun fetchLatest(): Info? = try {
        val c = (URL(API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        if (c.responseCode != 200) null else {
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val assets = j.getJSONArray("assets")
            var info: Info? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                    f.timeZone = TimeZone.getTimeZone("UTC")
                    val t = f.parse(a.getString("updated_at"))?.time ?: 0L
                    info = Info(t, a.getString("browser_download_url"))
                    break
                }
            }
            info
        }
    } catch (e: Exception) {
        null
    }

    fun isNewer(ctx: Context, info: Info): Boolean {
        val installed = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime } catch (e: Exception) { Long.MAX_VALUE }
        return info.publishedAt > installed + 60_000L
    }

    fun download(ctx: Context, info: Info) {
        val req = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("تحديث بوت نسك")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "nusuk-bot-update.apk")
        ctx.getSystemService(DownloadManager::class.java).enqueue(req)
    }
}
