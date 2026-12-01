package com.example.nusukbot

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Anonymous install counter. Once per install, the first time the app starts, a random id
 * (made on the phone, tied to nothing: no name, number, device or account) and the app version
 * are sent to a small counter endpoint. A failed or slow send is ignored silently and tried again
 * on the next start; it runs on its own thread with short timeouts, so it can never slow or stop the bot.
 */
object Telemetry {
    private const val ENDPOINT = "https://script.google.com/macros/s/AKfycbxk05slIGKl9Yu1M-g78RNPBfQaDYHPYPUf21fZu6msG4PxzpJ5tWEN2C0bsmfdhYTN/exec"
    private const val PREFS = "telemetry"

    fun firstRun(ctx: Context) {
        try {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (p.getBoolean("sent", false)) return
            var id = p.getString("anon_id", null)
            if (id == null) {
                id = UUID.randomUUID().toString()
                p.edit().putString("anon_id", id).apply()
            }
            val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
            val appCtx = ctx.applicationContext
            val anon = id
            Thread {
                try {
                    val c = URL("$ENDPOINT?id=$anon&v=$ver").openConnection() as HttpURLConnection
                    c.connectTimeout = 4000
                    c.readTimeout = 4000
                    c.requestMethod = "GET"
                    val code = c.responseCode
                    val body = try { c.inputStream.bufferedReader().readText() } catch (_: Throwable) { "" }
                    c.disconnect()
                    if (code == 200 && (body.startsWith("ok") || body.startsWith("seen"))) {
                        appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("sent", true).apply()
                    }
                } catch (_: Throwable) {
                }
            }.apply { isDaemon = true; name = "telemetry" }.start()
        } catch (_: Throwable) {
        }
    }
}
