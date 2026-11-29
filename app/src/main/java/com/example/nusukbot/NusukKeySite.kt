package com.example.nusukbot

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Reads codes from nusukkey.xyz and shares the user's own code there. Blocking: background thread only. */
object NusukKeySite {
    private const val BASE = "https://www.nusukkey.xyz"
    private const val UA = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
    private val CODE = Regex("NG-[A-Za-z0-9]{6,12}")
    @Volatile private var blockedUntil = 0L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)

    private fun device(ctx: Context): String {
        val p = prefs(ctx)
        var d = p.getString("site_device", "") ?: ""
        if (d.isEmpty()) { d = UUID.randomUUID().toString(); p.edit().putString("site_device", d).apply() }
        return d
    }

    private fun post(path: String, body: String): Pair<Int, String> {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Origin", BASE)
        c.setRequestProperty("Referer", "$BASE/ar/codes")
        c.doOutput = true
        c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val s = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        c.disconnect()
        return code to s
    }

    /** Codes with name and copy count (for the list screen). Empty on failure. */
    fun fetchItems(ctx: Context): List<Triple<String, String, Int>> {
        if (SystemClock.uptimeMillis() < blockedUntil) return emptyList()
        return try {
            val (c, t) = post("/api/codes", JSONObject().put("device", device(ctx)).put("limit", 40).put("exclude", JSONArray()).toString())
            if (c == 403 || c == 429 || c == 503 || t.trimStart().startsWith("<")) {
                blockedUntil = SystemClock.uptimeMillis() + 10 * 60 * 1000L
                return emptyList()
            }
            if (c !in 200..299) return emptyList()
            val arr = JSONObject(t).optJSONArray("codes") ?: return emptyList()
            val out = ArrayList<Triple<String, String, Int>>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val code = o.optString("code")
                if (CODE.matches(code)) out.add(Triple(code, o.optString("name"), o.optInt("copies", 0)))
            }
            out
        } catch (e: Exception) { emptyList() }
    }

    /** Share a code now. Returns null on success, or a short Arabic error. */
    fun publish(ctx: Context, code: String, name: String): String? {
        return try {
            val (c, t) = post("/api/share-bulk", JSONObject().put("device", device(ctx)).put("codes", JSONArray().put(code)).put("name", name).toString())
            if (t.trimStart().startsWith("<") || c == 403 || c == 429) "الموقع رافض الطلب دلوقتي، جرّب بعد شوية"
            else if (c in 200..299 && JSONObject(t).optBoolean("ok")) null
            else "الموقع رفض الكود (${JSONObject(t).optString("error", c.toString())})"
        } catch (e: Exception) { "مفيش اتصال بالموقع" }
    }

    /** Fresh codes from the site (empty on any failure or while backing off after a block). */
    fun fetch(ctx: Context): List<String> {
        if (SystemClock.uptimeMillis() < blockedUntil) return emptyList()
        return try {
            val (c, t) = post("/api/codes", JSONObject().put("device", device(ctx)).put("limit", 40).put("exclude", JSONArray()).toString())
            if (c == 403 || c == 429 || c == 503 || t.trimStart().startsWith("<")) {
                blockedUntil = SystemClock.uptimeMillis() + 10 * 60 * 1000L
                return emptyList()
            }
            if (c !in 200..299) return emptyList()
            val arr = JSONObject(t).optJSONArray("codes") ?: return emptyList()
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val code = arr.getJSONObject(i).optString("code")
                if (CODE.matches(code)) out.add(code)
            }
            out
        } catch (e: Exception) { emptyList() }
    }

    /** Share the user's own published code once (if the setting is on, which is the default). */
    fun publishMine(ctx: Context) {
        try {
            val p = prefs(ctx)
            if (!p.getBoolean("site_upload", true)) return
            val mine = p.getString("mycode", "") ?: ""
            if (!CODE.matches(mine) || p.getString("site_uploaded", "") == mine) return
            if (SystemClock.uptimeMillis() < blockedUntil) return
            val (c, t) = post("/api/share-bulk", JSONObject().put("device", device(ctx)).put("codes", JSONArray().put(mine)).put("name", "").toString())
            if (c in 200..299 && JSONObject(t).optBoolean("ok")) p.edit().putString("site_uploaded", mine).apply()
            else if (c == 403 || c == 429 || t.trimStart().startsWith("<")) blockedUntil = SystemClock.uptimeMillis() + 10 * 60 * 1000L
        } catch (_: Exception) {}
    }
}
