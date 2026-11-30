package com.example.nusukbot

import android.content.Context

/** Code source for the bot: nusukkey.xyz only. Blocking helpers (background thread). */
object CodeApi {
    @Volatile var netEmaMs = 0.0

    @Volatile private var pre: List<String> = emptyList()
    @Volatile private var preAt = 0L
    @Volatile private var prefetching = false

    /** Start fetching the next batch in the background so the first top-up has codes immediately. */
    fun prefetchAsync(ctx: Context) {
        if (prefetching) return
        prefetching = true
        val app = ctx.applicationContext
        Thread {
            try {
                val list = NusukKeySite.fetch(app)
                if (list.isNotEmpty()) { pre = list; preAt = android.os.SystemClock.uptimeMillis() }
            } catch (_: Throwable) {
            } finally { prefetching = false }
        }.start()
    }

    /** Free codes from the site, not mine and not already used on this phone. */
    fun fetchFree(ctx: Context): List<String> {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val taken = (p.getString("taken", "") ?: "").split(",").toSet()
        val mine = p.getString("mycode", "") ?: ""
        // A batch fetched in the last 2 minutes is used right away (no waiting on the network).
        val cached = pre
        if (cached.isNotEmpty() && android.os.SystemClock.uptimeMillis() - preAt < 120_000L) {
            pre = emptyList()
            val ok = cached.filter { it !in taken && it != mine }.take(60)
            if (ok.isNotEmpty()) { Thread { try { NusukKeySite.publishMine(ctx) } catch (_: Throwable) {} }.start(); return ok }
        }
        NusukKeySite.publishMine(ctx)
        var list = NusukKeySite.fetch(ctx)
        if (list.isEmpty()) list = NusukKeySite.fetch(ctx)   // one quick retry
        return list.filter { it !in taken && it != mine }.take(60)
    }

    /** Remember a code as taken on this phone (so it is never typed twice). Keeps the last 400. */
    fun markTaken(ctx: Context, code: String) {
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val list = (p.getString("taken", "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableList()
        if (code !in list) list.add(code)
        while (list.size > 400) list.removeAt(0)
        p.edit().putString("taken", list.joinToString(",")).apply()
    }

    fun markTakenAsync(ctx: Context, code: String) { markTaken(ctx, code) }

    /** The site counts uses itself; nothing to send. */
    fun countUse(ctx: Context, code: String) {}
}
