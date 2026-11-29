package com.example.nusukbot

import android.content.Context
import org.json.JSONArray

class Entry(
    val id: Int,
    val qEn: String,
    val aEn: String,
    val qAr: List<String>,
    val aAr: List<String>,
    val must: List<String>,
    val aKw: List<String>
)

sealed class Decision {
    class Pick(val index: Int, val entryId: Int, val score: Double) : Decision()
    class Unsure(val why: String) : Decision()
}

/** Question library (assets/questions.json) + the logic that picks an answer or says "unsure". */
class Bank(private val entries: List<Entry>) {

    companion object {
        fun load(ctx: Context): Bank {
            val txt = ctx.assets.open("questions.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(txt)
            val list = ArrayList<Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    Entry(
                        o.getInt("id"),
                        Matcher.norm(o.getString("q_en")),
                        Matcher.norm(o.getString("a_en")),
                        strs(o.optJSONArray("q_ar")),
                        strs(o.optJSONArray("a_ar")),
                        strs(o.optJSONArray("must")),
                        strs(o.optJSONArray("a_kw"))
                    )
                )
            }
            return Bank(list)
        }

        private fun strs(a: JSONArray?): List<String> {
            val out = ArrayList<String>()
            if (a != null) for (i in 0 until a.length()) out.add(Matcher.norm(a.getString(i)))
            return out
        }
    }

    val size: Int get() = entries.size

    // Token sets computed once, so matching stays instant.
    private val qSets: List<List<Set<String>>> = entries.map { e -> e.qAr.map { Matcher.content(it) } }
    private val aSets: List<List<Set<String>>> = entries.map { e ->
        (e.aAr + e.aEn).filter { it.isNotEmpty() }.map { Matcher.content(it) }
    }

    private fun qScore(idx: Int, q: String, qt: Set<String>, arabic: Boolean): Double {
        val e = entries[idx]
        if (!arabic) return Matcher.dice(q, e.qEn)
        var d = 0.0
        var f = 0.0
        for ((i, x) in e.qAr.withIndex()) {
            d = maxOf(d, Matcher.dice(q, x))
            f = maxOf(f, Matcher.overlapF(qt, qSets[idx][i]))
        }
        val m = if (e.must.isEmpty()) d else e.must.count { Matcher.hasWord(q, it) }.toDouble() / e.must.size
        val strict = 0.6 * d + 0.4 * m
        // Word-overlap path: same meaning in different wording / word order.
        val loose = 0.25 * d + 0.75 * f
        return maxOf(strict, loose)
    }

    private fun optScore(idx: Int, o: String, ot: Set<String>): Double {
        val e = entries[idx]
        var best = 0.0
        for (vt in aSets[idx]) {
            if (vt.isEmpty() || ot.isEmpty()) continue
            val c = Matcher.common(ot, vt)
            if (c == 0) continue
            val small = minOf(ot.size, vt.size)
            val cover = c.toDouble() / small
            val s = if (small >= 2 && c >= 2) maxOf(Matcher.overlapF(ot, vt), 0.9 * cover)
            else if (c == small && ot.size == vt.size) 1.0
            else 0.8 * cover
            if (s > best) best = s
        }
        val variants = ArrayList<String>(e.aAr)
        variants.add(e.aEn)
        for (v in variants) {
            if (v.isEmpty()) continue
            val s = when {
                o == v -> 1.0
                v.length >= 4 && (o.contains(v) || (o.length >= 4 && v.contains(o))) -> 0.9
                v.length < 4 && o.split(' ').contains(v) -> 0.9
                else -> Matcher.dice(o, v)
            }
            if (s > best) best = s
        }
        for (k in e.aKw) if (Matcher.kwMatch(o, k)) best = maxOf(best, 0.9)
        return best
    }

    /** Identity of an entry's answer, so entries with an empty English answer still compare correctly. */
    private fun ansKey(e: Entry): String = e.aAr.firstOrNull() ?: e.aEn

    /** Two entries count as the same answer if any wording of one overlaps clearly with the other. */
    private fun sameAnswer(i: Int, j: Int): Boolean {
        if (ansKey(entries[i]) == ansKey(entries[j])) return true
        for (x in aSets[i]) for (y in aSets[j]) if (Matcher.overlapF(x, y) >= 0.6) return true
        return false
    }

    private fun fmt(d: Double) = String.format("%.2f", d)

    /** Best option index for an entry, or null when the answer is not clearly there. */
    private fun chooseOption(idx: Int, opts: List<String>, ots: List<Set<String>>): Triple<Int, Double, Double> {
        val os = opts.indices.map { optScore(idx, opts[it], ots[it]) }
        var top = 0
        for (i in os.indices) if (os[i] > os[top]) top = i
        var second = 0.0
        for (i in os.indices) if (i != top && os[i] > second) second = os[i]
        return Triple(top, os[top], second)
    }

    /** Returns which option to tap, or Unsure (the bot then stops instead of guessing). */
    fun decide(question: String, options: List<String>, learned: Map<String, String> = emptyMap()): Decision {
        val q = Matcher.norm(question)
        val opts = options.map { Matcher.norm(it) }
        // Answers the user taught the bot win over the built-in library.
        val taught = learned[q]
        if (taught != null) {
            val i = opts.indexOf(taught)
            if (i >= 0) return Decision.Pick(i, -1, 1.0)
        }
        val arabic = Matcher.isArabic(q)
        val qt = Matcher.content(q)
        val ots = opts.map { Matcher.content(it) }

        val scored = entries.indices.map { it to qScore(it, q, qt, arabic) }.sortedByDescending { it.second }
        if (scored.isEmpty()) return Decision.Unsure("المكتبة فاضية")
        val best = scored[0]
        val threshold = if (arabic) 0.55 else 0.8

        if (best.second < threshold) {
            // Rescue: the wording is far from the library, but one option matches a candidate's
            // answer clearly while the others do not, and no candidate with a different answer does.
            if (arabic && best.second >= 0.35) {
                var pick = -1
                var pickEntry = -1
                var conflict = false
                for ((idx, s) in scored) {
                    if (s < 0.35) break
                    val (ti, top, second) = chooseOption(idx, opts, ots)
                    if (top >= 0.9 && second <= 0.5) {
                        if (pick == -1) {
                            pick = ti
                            pickEntry = idx
                        } else if (ti != pick) {
                            conflict = true
                        }
                    }
                }
                if (pick != -1 && !conflict) return Decision.Pick(pick, entries[pickEntry].id, 0.9)
            }
            return Decision.Unsure("السؤال مش في المكتبة (أقرب تطابق ${fmt(best.second)})")
        }
        for (i in 1 until scored.size) {
            val (idx, s) = scored[i]
            if (s < best.second - 0.12) break
            // A look-alike question only matters if its (different) answer is actually among the options.
            if (!sameAnswer(idx, best.first) && chooseOption(idx, opts, ots).second >= 0.6) {
                return Decision.Unsure("السؤال شبه سؤال تاني بإجابة مختلفة (رقم ${entries[idx].id} و ${entries[best.first].id})")
            }
        }

        val (idx, top, second) = chooseOption(best.first, opts, ots)
        if (top < 0.6) return Decision.Unsure("الإجابة مش موجودة بين الخيارات (أعلى تطابق ${fmt(top)})")
        if (top - second < 0.15) return Decision.Unsure("خيارين متقاربين (${fmt(top)} و ${fmt(second)})")
        return Decision.Pick(idx, entries[best.first].id, top)
    }
}
