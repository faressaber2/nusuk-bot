package com.example.nusukbot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Blocking Firebase REST helpers for the bot (call from a background thread only). */
object CodeApi {
    private const val API_KEY = "AIzaSyDYM4tTG6N-TALOtPWOYufP7twFPx6ZHc8"
    private const val PROJECT = "nusk-d108a"
    private const val DOCS = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents"

    private fun http(method: String, url: String, body: String?, token: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Content-Type", "application/json")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        return code to (stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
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

    /** Free codes (not mine, not already taken on this phone), least-used first. */
    fun fetchFree(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val token = auth(ctx)
        val (c, t) = http("GET", "$DOCS/codes?pageSize=300&orderBy=uses", null, token)
        if (c !in 200..299) throw Exception("list $c")
        val taken = (p.getString("taken", "") ?: "").split(",").toSet()
        val mine = p.getString("mycode", "") ?: ""
        val uid = p.getString("uid", "") ?: ""
        val out = ArrayList<String>()
        val docs = JSONObject(t).optJSONArray("documents") ?: JSONArray()
        for (i in 0 until docs.length()) {
            val d = docs.getJSONObject(i)
            val id = d.getString("name").substringAfterLast('/')
            val owner = d.getJSONObject("fields").optJSONObject("uid")?.optString("stringValue") ?: ""
            if (id != mine && owner != uid && id !in taken) out.add(id)
        }
        return out
    }

    /** Remember a code as taken on this phone (so it is never typed twice). */
    fun markTaken(ctx: Context, code: String) {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val s = (p.getString("taken", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableSet()
        s.add(code)
        p.edit().putString("taken", s.joinToString(",")).apply()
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
