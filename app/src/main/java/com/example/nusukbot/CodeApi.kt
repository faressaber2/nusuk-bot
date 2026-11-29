package com.example.nusukbot

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

/** Blocking Firebase REST helpers for the bot (call from a background thread only). */
object CodeApi {
    private const val API_KEY = "AIzaSyDYM4tTG6N-TALOtPWOYufP7twFPx6ZHc8"
    private const val PROJECT = "nusk-d108a"
    private const val DOCS = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents"

    // Adaptive timing: the last successful call's duration stretches the next call's timeouts,
    // so slow hotel/mobile networks get more room and fast ones stay snappy.
    @Volatile private var netEmaMs = 0.0

    private fun timeouts(): Pair<Int, Int> {
        val read = if (netEmaMs <= 0) 20000 else (netEmaMs * 4).coerceIn(12000.0, 45000.0).toInt()
        return (read / 2) to read
    }

    /**
     * One HTTP call with retries: network errors and 429/5xx get up to 3 attempts with a
     * growing pause between them. Other 4xx come back at once (retrying would not help).
     * Throws after the last failed attempt.
     */
    private fun http(method: String, url: String, body: String?, token: String?): Pair<Int, String> {
        var lastErr: Exception? = null
        var code = -1
        var text = ""
        var attempt = 0
        while (attempt < 3) {
            attempt++
            val started = SystemClock.uptimeMillis()
            try {
                val (ct, rt) = timeouts()
                val c = URL(url).openConnection() as HttpURLConnection
                c.requestMethod = method
                c.connectTimeout = ct
                c.readTimeout = rt
                c.setRequestProperty("Content-Type", "application/json")
                if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    c.doOutput = true
                    c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                c.disconnect()
                if (code in 200..299) {
                    val dt = (SystemClock.uptimeMillis() - started).toDouble()
                    netEmaMs = if (netEmaMs <= 0) dt else 0.7 * netEmaMs + 0.3 * dt
                    return code to text
                }
                if (code != 429 && code < 500) return code to text
            } catch (e: Exception) {
                lastErr = e
            }
            try { Thread.sleep(500L * attempt + Random.nextInt(300)) } catch (_: InterruptedException) {}
        }
        lastErr?.let { throw it }
        return code to text
    }

    private fun auth(ctx: Context): String {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val tok = p.getString("idToken", "") ?: ""
        if (tok.isNotEmpty() && System.currentTimeMillis() < p.getLong("exp", 0L) - 60000) return tok
        val refresh = p.getString("refresh", "") ?: ""
        if (refresh.isNotEmpty()) {
            val (rc, rt) = http(
                "POST", "https://securetoken.googleapis.com/v1/token?key=$API_KEY",
                "{\"grant_type\":\"refresh_token\",\"refresh_token\":\"$refresh\"}", null
            )
            if (rc in 200..299) {
                val j = JSONObject(rt)
                save(p, j.getString("id_token"), j.getString("refresh_token"), j.getString("expires_in"), j.getString("user_id"))
                return j.getString("id_token")
            }
        }
        val (sc, st) = http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$API_KEY", "{\"returnSecureToken\":true}", null)
        if (sc !in 200..299) throw Exception("auth $sc")
        val j = JSONObject(st)
        save(p, j.getString("idToken"), j.getString("refreshToken"), j.getString("expiresIn"), j.getString("localId"))
        return j.getString("idToken")
    }

    private fun save(p: android.content.SharedPreferences, id: String, refresh: String, expiresIn: String, uid: String) {
        p.edit().putString("idToken", id).putString("refresh", refresh)
            .putLong("exp", System.currentTimeMillis() + expiresIn.toLong() * 1000)
            .putString("uid", uid).apply()
    }

    /**
     * Free codes (not mine, not already taken on this phone), least-used first. Codes with the
     * same use count come in random order, so many phones running at once do not all grab the
     * same first code. Capped at 60: enough for any run plus retries.
     */
    fun fetchFree(ctx: Context): List<String> {
        NusukKeySite.publishMine(ctx)
        val fb = try { fetchFirebase(ctx) } catch (e: Exception) { ArrayList<String>() }
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val taken = (p.getString("taken", "") ?: "").split(",").toSet()
        val mine = p.getString("mycode", "") ?: ""
        val extra = NusukKeySite.fetch(ctx).filter { it !in taken && it != mine && it !in fb }.shuffled()
        val all = ArrayList<String>(fb)
        all.addAll(extra)
        return all.take(80)
    }

    private fun fetchFirebase(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val token = auth(ctx)
        val (c, t) = http("GET", "$DOCS/codes?pageSize=300&orderBy=uses", null, token)
        if (c !in 200..299) throw Exception("list $c")
        val taken = (p.getString("taken", "") ?: "").split(",").toSet()
        val mine = p.getString("mycode", "") ?: ""
        val uid = p.getString("uid", "") ?: ""
        val out = ArrayList<Pair<String, Int>>()
        val docs = JSONObject(t).optJSONArray("documents") ?: JSONArray()
        for (i in 0 until docs.length()) {
            val d = docs.getJSONObject(i)
            val id = d.getString("name").substringAfterLast('/')
            val fields = d.getJSONObject("fields")
            val owner = fields.optJSONObject("uid")?.optString("stringValue") ?: ""
            val uses = fields.optJSONObject("uses")?.optString("integerValue")?.toIntOrNull() ?: 0
            if (id != mine && owner != uid && id !in taken) out.add(id to uses)
        }
        val res = ArrayList<String>()
        for ((_, group) in out.groupBy { it.second }.toSortedMap()) {
            res.addAll(group.shuffled().map { it.first })
        }
        return res.take(60)
    }

    /** Remember a code as taken on this phone (so it is never typed twice). Keeps the last 400. */
    fun markTaken(ctx: Context, code: String) {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val list = (p.getString("taken", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableList()
        if (code !in list) list.add(code)
        while (list.size > 400) list.removeAt(0)
        p.edit().putString("taken", list.joinToString(",")).apply()
    }

    fun markTakenAsync(ctx: Context, code: String) {
        markTaken(ctx, code)
    }

    /** Add 1 to the code's use counter (after Nusuk accepted it). */
    fun countUse(ctx: Context, code: String) {
        val token = auth(ctx)
        val write = JSONObject().put(
            "transform", JSONObject()
                .put("document", "projects/$PROJECT/databases/(default)/documents/codes/$code")
                .put("fieldTransforms", JSONArray().put(JSONObject().put("fieldPath", "uses").put("increment", JSONObject().put("integerValue", "1"))))
        )
        http("POST", "$DOCS:commit", JSONObject().put("writes", JSONArray().put(write)).toString(), token)
    }
}
