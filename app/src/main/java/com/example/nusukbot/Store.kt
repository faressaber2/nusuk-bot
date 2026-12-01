package com.example.nusukbot

import android.content.Context

/** Tiny shared state between the control screen and the accessibility service. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("bot", Context.MODE_PRIVATE)

    var autoKeys: Boolean
        get() = p.getBoolean("autoKeys", true)
        set(v) { p.edit().putBoolean("autoKeys", v).apply() }

    /** Automatic mode: no question limit, keys are topped up in batches until the user stops it. */
    val auto: Boolean get() = limit >= 9999

    var keyGoal: Int
        get() = p.getInt("keyGoal", 5)
        set(v) { p.edit().putInt("keyGoal", v).apply() }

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
        get() = 2
        set(v) { }

    var startedAt: Long
        get() = p.getLong("startedAt", 0L)
        set(v) { p.edit().putLong("startedAt", v).apply() }

    var endedAt: Long
        get() = p.getLong("endedAt", 0L)
        set(v) { p.edit().putLong("endedAt", v).apply() }

    /** Floating start/stop bubble shown over Nusuk. */
    var bubble: Boolean
        get() = p.getBoolean("bubble", true)
        set(v) { p.edit().putBoolean("bubble", v).apply() }

    /** false = bubble floats over every app (default); true = only over Nusuk. */
    var bubbleOnlyNusuk: Boolean
        get() = p.getBoolean("bubbleOnlyNusuk", false)
        set(v) { p.edit().putBoolean("bubbleOnlyNusuk", v).apply() }

    /** Smart guess: when two answers look alike, pick the likeliest instead of stopping. */
    var guess: Boolean
        get() = p.getBoolean("guess", true)
        set(v) { p.edit().putBoolean("guess", v).apply() }

    /** When the library has no answer, look the question up online before stopping. */
    /** After an error-fallback round in Madinah, try Seerah again on the next round (default on). */
    var seerahFirst: Boolean
        get() = p.getBoolean("seerahFirst", true)
        set(v) { p.edit().putBoolean("seerahFirst", v).apply() }

    var web: Boolean
        get() = p.getBoolean("web", true)
        set(v) { p.edit().putBoolean("web", v).apply() }

    /** Google Gemini key typed by the user in the app (never bundled in the APK). */
    var geminiKey: String
        get() = p.getString("geminiKey", "") ?: ""
        set(v) { p.edit().putString("geminiKey", v.trim()).apply() }

    var geminiModel: String
        get() = p.getString("geminiModel", "gemini-flash-latest") ?: "gemini-flash-latest"
        set(v) { p.edit().putString("geminiModel", v.trim()).apply() }

    var wrongStreak: Int
        get() = p.getInt("wrongStreak", 0)
        set(v) { p.edit().putInt("wrongStreak", v).apply() }

    var bubbleX: Int
        get() = p.getInt("bubbleX", -1)
        set(v) { p.edit().putInt("bubbleX", v).apply() }

    var bubbleY: Int
        get() = p.getInt("bubbleY", -1)
        set(v) { p.edit().putInt("bubbleY", v).apply() }

    /** True while the control screen is on top (the bubble hides itself then). */
    var appVisible: Boolean
        get() = p.getBoolean("appVisible", false)
        set(v) { p.edit().putBoolean("appVisible", v).apply() }

    /** Fresh run: clears progress and report, keeps the limit. */
    /** Wrong answers in the current run (reset by begin()). */
    var wrong: Int
        get() = p.getInt("wrong", 0)
        set(v) { p.edit().putInt("wrong", v).apply() }

    /** Keys collected during the current run (reset by begin()). */
    var keysUsed: Int
        get() = p.getInt("keysUsed", 0)
        set(v) { p.edit().putInt("keysUsed", v).apply() }

    /** Last key balance read off the Nusuk keys screen. -1 = never read. */
    var keyBalance: Int
        get() = p.getInt("keyBalance", -1)
        set(v) { p.edit().putInt("keyBalance", v).apply() }

    /** One finished run. */
    class Session(
        val startedAt: Long, val endedAt: Long,
        val solved: Int, val wrong: Int, val keys: Int,
        val limit: Int, val speed: Int, val reason: String
    ) {
        val total: Int get() = solved + wrong
        val accuracy: Int get() = if (total == 0) 0 else solved * 100 / total
    }

    /** Saves the run that just ended into history (newest last, keeps 200). Safe if called twice. */
    fun finishSession() {
        if (startedAt <= 0L) return
        val end = if (endedAt > 0L) endedAt else System.currentTimeMillis()
        val o = org.json.JSONObject()
        o.put("s", startedAt)
        o.put("e", end)
        o.put("ok", count)
        o.put("no", wrong)
        o.put("k", keysUsed)
        o.put("l", limit)
        o.put("sp", speed)
        o.put("r", status)
        val arr = try {
            org.json.JSONArray(p.getString("sessions", "[]") ?: "[]")
        } catch (_: Exception) {
            org.json.JSONArray()
        }
        arr.put(o)
        val keep = org.json.JSONArray()
        for (i in (arr.length() - 200).coerceAtLeast(0) until arr.length()) keep.put(arr.get(i))
        p.edit().putString("sessions", keep.toString()).apply()
        startedAt = 0L   // so a second stop() cannot log the same run twice
    }

    fun sessions(): List<Session> {
        val out = ArrayList<Session>()
        try {
            val arr = org.json.JSONArray(p.getString("sessions", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Session(
                        o.optLong("s", 0L), o.optLong("e", 0L),
                        o.optInt("ok", 0), o.optInt("no", 0), o.optInt("k", 0),
                        o.optInt("l", 0), o.optInt("sp", 1), o.optString("r", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    val totalSolved: Int get() = sessions().sumOf { it.solved }
    val totalWrong: Int get() = sessions().sumOf { it.wrong }
    val totalKeys: Int get() = sessions().sumOf { it.keys }

    var unsure: Int
        get() = p.getInt("unsure", 0)
        set(v) { p.edit().putInt("unsure", v).apply() }

    var lastNote: String
        get() = p.getString("lastNote", "") ?: ""
        set(v) { p.edit().putString("lastNote", v.take(60)).apply() }

    /** Last measured timings, shown in the notification and settings (real ms from this phone). */
    var perf: String
        get() = p.getString("perf", "") ?: ""
        set(v) { p.edit().putString("perf", v.take(160)).apply() }

    var notify: Boolean
        get() = p.getBoolean("notify", true)
        set(v) { p.edit().putBoolean("notify", v).apply() }

    fun begin() {
        count = 0
        wrongStreak = 0
        wrong = 0
        keysUsed = 0
        unsure = 0
        lastNote = ""
        log = ""
        dump = ""
        unsureQ = ""
        unsureOpts = ""
        startedAt = System.currentTimeMillis()
        endedAt = 0L
        status = "شغال..."
        running = true
    }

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
        val next = log + line + "\n"
        log = if (next.length > 12000) next.takeLast(12000).substringAfter("\n", next.takeLast(12000)) else next
    }
}
