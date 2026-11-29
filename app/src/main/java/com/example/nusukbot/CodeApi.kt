package com.example.nusukbot

import android.content.Context

/** Code source for the bot: nusukkey.xyz only. Blocking helpers (background thread). */
object CodeApi {
    @Volatile var netEmaMs = 0.0

    /** Free codes from the site, not mine and not already used on this phone. */
    fun fetchFree(ctx: Context): List<String> {
        NusukKeySite.publishMine(ctx)
        val p = ctx.getSharedPreferences("codes", Context.MODE_PRIVATE)
        val taken = (p.getString("taken", "") ?: "").split(",").toSet()
        val mine = p.getString("mycode", "") ?: ""
        return NusukKeySite.fetch(ctx).filter { it !in taken && it != mine }.take(60)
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
