package com.example.nusukbot

import android.content.Context

/** Tiny shared state between the control screen and the accessibility service. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("bot", Context.MODE_PRIVATE)

    var running: Boolean
        get() = p.getBoolean("running", false)
        set(v) { p.edit().putBoolean("running", v).apply() }

    var limit: Int
        get() = p.getInt("limit", 10)
        set(v) { p.edit().putInt("limit", v).apply() }

    var count: Int
        get() = p.getInt("count", 0)
        set(v) { p.edit().putInt("count", v).apply() }

    var pkg: String
        get() = p.getString("pkg", "") ?: ""
        set(v) { p.edit().putString("pkg", v).apply() }

    var status: String
        get() = p.getString("status", "جاهز") ?: "جاهز"
        set(v) { p.edit().putString("status", v).apply() }

    var log: String
        get() = p.getString("log", "") ?: ""
        set(v) { p.edit().putString("log", v).apply() }

    var dump: String
        get() = p.getString("dump", "") ?: ""
        set(v) { p.edit().putString("dump", v).apply() }

    /** 0 = عادي, 1 = سريع, 2 = فائق */
    var speed: Int
        get() = p.getInt("speed", 1)
        set(v) { p.edit().putInt("speed", v).apply() }

    var startedAt: Long
        get() = p.getLong("startedAt", 0L)
        set(v) { p.edit().putLong("startedAt", v).apply() }

    var endedAt: Long
        get() = p.getLong("endedAt", 0L)
        set(v) { p.edit().putLong("endedAt", v).apply() }

    /** Multiplier applied to every wait in the bot (smaller = faster). */
    val speedFactor: Double
        get() = when (speed) {
            0 -> 1.0
            2 -> 0.2
            else -> 0.4
        }

    /** Question the bot stopped on (so the user can teach the answer), options joined by \u0001. */
    var unsureQ: String
        get() = p.getString("unsureQ", "") ?: ""
        set(v) { p.edit().putString("unsureQ", v).apply() }

    var unsureOpts: String
        get() = p.getString("unsureOpts", "") ?: ""
        set(v) { p.edit().putString("unsureOpts", v).apply() }

    /** Answers taught by the user: normalized question -> normalized answer. */
    fun learned(): Map<String, String> {
        val out = HashMap<String, String>()
        try {
            val o = org.json.JSONObject(p.getString("learned", "{}") ?: "{}")
            for (k in o.keys()) out[k] = o.getString(k)
        } catch (_: Exception) {
        }
        return out
    }

    fun learn(question: String, answer: String) {
        try {
            val o = org.json.JSONObject(p.getString("learned", "{}") ?: "{}")
            o.put(Matcher.norm(question), Matcher.norm(answer))
            p.edit().putString("learned", o.toString()).apply()
        } catch (_: Exception) {
        }
    }

    val learnedCount: Int get() = learned().size

    fun append(line: String) {
        log = log + line + "\n"
    }
}
