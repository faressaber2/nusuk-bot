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
    val aKw: List<String>,
    val cat: String = ""
)

class BestEffort(val index: Int, val entryId: Int, val qScore: Double, val optScore: Double, val candQ: String, val candA: String)

sealed class Decision {
    class Pick(val index: Int, val entryId: Int, val score: Double, val guessed: Boolean = false, val lowConf: Boolean = false) : Decision()
    class Unsure(val why: String, val sugs: List<String> = emptyList()) : Decision()
}

/** Question library + the logic that picks an answer or says "unsure".
 *  Loads a build-time index (assets/bank_index.txt) when present: pre-normalized text,
 *  pre-computed stems and trigrams, so startup is one file read and no per-entry work. */
class Bank(
    private val entries: List<Entry>,
    preQSets: List<List<Set<String>>>? = null,
    preASets: List<List<Set<String>>>? = null
) {

    companion object {
        private const val TAG = "Perf"
        private val madinahIds = setOf(2152, 2153, 2162, 2163, 2164, 2177, 2222, 2273, 2363, 2369, 2370, 700, 761, 760, 842, 8238, 8245, 7188, 849)

        fun load(ctx: Context, madinahOnly: Boolean = false): Bank {
            val t0 = android.os.SystemClock.uptimeMillis()
            try {
                val b = loadIndex(ctx, madinahOnly)
                if (b != null) {
                    android.util.Log.i(TAG, "bank index load ${android.os.SystemClock.uptimeMillis() - t0}ms size=${b.size}")
                    return b
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "bank index unusable, falling back to JSON", e)
            }
            val b = loadJson(ctx, madinahOnly)
            android.util.Log.i(TAG, "bank json load ${android.os.SystemClock.uptimeMillis() - t0}ms size=${b.size}")
            return b
        }

        /** Fast path: one prebuilt file, no JSON parsing, no normalization, stems+trigrams come ready. */
        private fun loadIndex(ctx: Context, madinahOnly: Boolean): Bank? {
            val names = ctx.assets.list("") ?: return null
            if ("bank_index.txt" !in names) return null
            val entries = ArrayList<Entry>()
            val qSets = ArrayList<List<Set<String>>>()
            val aSets = ArrayList<List<Set<String>>>()
            ctx.assets.open("bank_index.txt").bufferedReader(Charsets.UTF_8).use { r ->
                for (line in r.lineSequence()) {
                    if (line.isEmpty()) continue
                    // The last column (precomputed trigrams) is not used any more: grams are built lazily
                    // as compact long arrays, so the index parse allocates a fraction of what it did.
                    val f = line.substringBeforeLast('\t').split('\t')
                    if (f.size < 10) continue
                    val id = f[0].toIntOrNull() ?: continue
                    val cat = f[1]
                    if (madinahOnly && cat != "madinah" && id !in madinahIds) continue
                    val qEn = f[2]
                    val aEn = f[3]
                    val qAr = f[4].split('\u0001').filter { it.isNotEmpty() }
                    val aAr = f[5].split('\u0001').filter { it.isNotEmpty() }
                    if (qAr.isEmpty() || aAr.isEmpty()) continue
                    entries.add(Entry(id, qEn, aEn, qAr, aAr, f[6].split('\u0001').filter { it.isNotEmpty() }, f[7].split('\u0001').filter { it.isNotEmpty() }, cat))
                    val qs = f[8].split('\u0001').map { v -> v.split(' ').filter { it.isNotEmpty() }.toSet() }
                    val `as` = f[9].split('\u0001').map { v -> v.split(' ').filter { it.isNotEmpty() }.toSet() }
                    qSets.add(qs)
                    aSets.add(`as`)
                }
            }
            if (entries.isEmpty()) return null
            return Bank(entries, qSets, aSets)
        }

        private fun loadJson(ctx: Context, madinahOnly: Boolean): Bank {
            val names = ArrayList<String>()
            names.add("questions.json")
            try {
                for (n in (ctx.assets.list("") ?: emptyArray()).sorted()) {
                    if (n.startsWith("questions_extra") && n.endsWith(".json")) names.add(n)
                }
            } catch (_: Exception) {}
            val list = ArrayList<Entry>()
            for (name in names) {
                try {
                    val txt = ctx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val arr = JSONArray(txt)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        if (madinahOnly && o.optString("category") != "madinah" && o.getInt("id") !in madinahIds) continue
                        list.add(
                            Entry(
                                o.getInt("id"),
                                Matcher.norm(o.optString("q_en", "")),
                                Matcher.norm(o.optString("a_en", "")),
                                strs(o.optJSONArray("q_ar")),
                                strs(o.optJSONArray("a_ar")),
                                strs(o.optJSONArray("must")),
                                strs(o.optJSONArray("a_kw")),
                                o.optString("category")
                            )
                        )
                    }
                } catch (e: Exception) {
                    if (name == "questions.json") throw e
                }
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

    /** Madinah-only view derived in memory from the loaded bank: no second file parse, no new strings. */
    fun onlyMadinah(): Bank {
        val idx = entries.indices.filter { entries[it].cat == "madinah" || entries[it].id in madinahIds }
        return Bank(idx.map { entries[it] }, idx.map { qSets[it] }, idx.map { aSets[it] })
    }

    // Token sets: from the build-time index when loaded that way, computed once otherwise.
    private val qSets: List<List<Set<String>>> = preQSets ?: entries.map { e -> e.qAr.map { Matcher.content(it) } }
    private val aSets: List<List<Set<String>>> = preASets ?: entries.map { e ->
        (e.aAr + e.aEn).filter { it.isNotEmpty() }.map { Matcher.content(it) }
    }

    private val negE: List<Boolean> = entries.map { e -> e.qAr.any { Matcher.isNegated(it) } }

    // No eager trigram warm-up here: grams come pre-seeded from the build-time index,
    // or are built on demand (and cached) on the JSON fallback path.

    private fun scoreAll(ids: Iterable<Int>, q: String, qt: Set<String>, arabic: Boolean, neg: Boolean): List<Pair<Int, Double>> =
        ids.map { it to qScore(it, q, qt, arabic, neg) }.sortedByDescending { it.second }

    /** stem -> entry ids, built once. Very common stems are left out so the candidate list stays small. */
    private val stemIndex: Map<String, IntArray> by lazy {
        val m = HashMap<String, MutableList<Int>>()
        for (i in qSets.indices) for (vs in qSets[i]) for (t in vs) m.getOrPut(t) { ArrayList() }.add(i)
        val out = HashMap<String, IntArray>()
        for ((k, v) in m) if (v.size <= 600) out[k] = v.toIntArray()
        out
    }

    private fun candidates(qt: Set<String>): List<Int> {
        if (qt.isEmpty()) return emptyList()
        val seen = HashSet<Int>()
        for (t in qt) {
            val post = stemIndex[t] ?: continue
            for (i in post) seen.add(i)
        }
        return if (seen.size > 3000) entries.indices.toList() else seen.sorted()  // ascending ids = same tie order as a full scan
    }

    private fun qScore(idx: Int, q: String, qt: Set<String>, arabic: Boolean, neg: Boolean = false): Double {
        val e = entries[idx]
        if (!arabic) return Matcher.dice(q, e.qEn)
        // A negated question ("which is NOT...") must never match its positive twin, or the other way round.
        if (neg != negE[idx]) return minOf(qScoreRaw(idx, q, qt), 0.3)
        return qScoreRaw(idx, q, qt)
    }

    /**
     * Constraint words in a question. Bits 1..32 are strict (the question and the entry must agree on them):
     * secret/open call, Makkah/Madinah, before/after. Bits 64/128 (first/last) only clash when they are opposite.
     * Example: "كم استمرت الدعوة سرا" (3 years) must never match "كم استمرت الدعوة في مكة" (13 years).
     */
    private fun phaseMask(text: String): Int {
        var m = 0
        if (text.contains("سر") && (Matcher.hasWord(text, "سرا") || (text.contains("دعو") && Matcher.hasWord(text, "سريه")))) m = m or 1
        if (text.contains("جهر") && (Matcher.hasWord(text, "جهرا") || (text.contains("دعو") && Matcher.hasWord(text, "جهريه")))) m = m or 2
        if (text.contains("مك") && Matcher.hasWord(text, "مكه")) m = m or 4
        if (text.contains("مدين") && Matcher.hasWord(text, "المدينه")) m = m or 8
        if (text.contains("قبل") && Matcher.hasWord(text, "قبل")) m = m or 16
        if (text.contains("بعد") && Matcher.hasWord(text, "بعد")) m = m or 32
        if (text.contains("اول") && Matcher.hasWord(text, "اول")) m = m or 64
        if (text.contains("اخر") && Matcher.hasWord(text, "اخر")) m = m or 128
        return m
    }

    /** Secret/open must agree both ways. Makkah/Madinah, before/after and first/last clash only when opposite
     *  (a synonym like يثرب = المدينة or a shorter phrasing must still match). */
    private fun maskClash(qm: Int, em: Int): Boolean {
        if (((qm xor em) and 3) != 0) return true
        fun opp(a: Int, b: Int): Boolean =
            ((qm and a) != 0 && (em and b) != 0 && (em and a) == 0) || ((qm and b) != 0 && (em and a) != 0 && (em and b) == 0)
        return opp(4, 8) || opp(16, 32) || opp(64, 128)
    }

    // Masks are computed on first use per entry (a few hundred candidates per question), never for the whole library at startup.
    private val entPhaseArr = IntArray(entries.size) { -1 }
    private fun entPhase(i: Int): Int {
        var m = entPhaseArr[i]
        if (m < 0) {
            m = 0
            for (x in entries[i].qAr) m = m or phaseMask(Matcher.norm(x))
            entPhaseArr[i] = m
        }
        return m
    }

    /** Proper names (companions, caliphs, wives, battles, groups). Question and entry that name different ones must not match. */
    private val nameKeys = listOf(
        "ابو بكر", "ابو طالب", "ابو جهل", "ابو سفيان", "ابو لهب", "ابو عبيده", "عثمان", "خلافه عمر", "عمر بن الخطاب", "الفاروق",
        "علي بن", "خلافه علي", "خديجه", "عائشه", "حفصه", "سوده", "زينب", "ام سلمه", "ام حبيبه", "صفيه", "جويريه", "ميمونه", "ماريه",
        "فاطمه", "رقيه", "ام كلثوم", "حمزه", "جعفر", "زيد", "بلال", "خالد", "طلحه", "الزبير", "معاويه", "ابراهيم", "القاسم", "عبد الله بن",
        "بدر", "غزوه احد", "معركه احد", "جبل احد", "الخندق", "خيبر", "حنين", "تبوك", "مؤته", "فتح مكه", "الحديبيه", "الطائف",
        "الانصار", "المهاجرين", "الاوس", "الخزرج", "قريش", "اليهود", "قريظه", "النضير", "قينقاع", "الحبشه"
    )

    private fun nameMask(text: String): Long {
        var m = 0L
        for ((i, k) in nameKeys.withIndex()) {
            if (i >= 63) break
            if (k.contains(' ')) { if (text.contains(k)) m = m or (1L shl i) }
            else if (Matcher.hasWord(text, k)) m = m or (1L shl i)
        }
        return m
    }

    private val entNamesArr = LongArray(entries.size)
    private val entNamesDone = BooleanArray(entries.size)
    private fun entNames(i: Int): Long {
        if (!entNamesDone[i]) {
            var m = 0L
            for (x in entries[i].qAr) m = m or nameMask(Matcher.norm(x))
            entNamesArr[i] = m
            entNamesDone[i] = true
        }
        return entNamesArr[i]
    }

    private class QMask(val q: String, val phase: Int, val names: Long)
    @Volatile private var qmCache = QMask("", 0, 0L)

    private fun qScoreRaw(idx: Int, q: String, qt: Set<String>): Double {
        val raw = qScoreRaw0(idx, q, qt)
        if (raw <= 0.45) return raw
        var c = qmCache
        if (c.q != q) { c = QMask(q, phaseMask(q), nameMask(q)); qmCache = c }
        if (maskClash(c.phase, entPhase(idx))) return minOf(raw, 0.45)
        val en = entNames(idx)
        if (c.names != 0L && en != 0L && (c.names and en) == 0L) return minOf(raw, 0.45)
        return raw
    }

    /** Last resort when nothing clears the threshold: the best of the nearest library questions, even if weak. */
    fun bestEffort(question: String, options: List<String>): BestEffort? {
        val q = Matcher.norm(question)
        val opts = options.map { Matcher.norm(Matcher.stripOptLabel(it)) }
        if (opts.isEmpty() || entries.isEmpty()) return null
        val arabic = Matcher.isArabic(q)
        val qt = Matcher.content(q)
        val ots = opts.map { Matcher.content(it) }
        val ids = if (arabic) candidates(qt).ifEmpty { entries.indices.toList() } else entries.indices.toList()
        val scored = scoreAll(ids, q, qt, arabic, Matcher.isNegated(q)).take(5)
        var bi = -1; var bo = 0; var bv = -1.0; var bs = 0.0; var bt = 0.0
        for ((idx, s) in scored) {
            val (ti, top, _) = chooseOption(idx, opts, ots)
            val v = 0.5 * s + 0.5 * top
            if (v > bv) { bv = v; bi = idx; bo = ti; bs = s; bt = top }
        }
        if (bi < 0) return null
        return BestEffort(bo, entries[bi].id, bs, bt, entries[bi].qAr.firstOrNull() ?: "", entries[bi].aAr.firstOrNull() ?: "")
    }

    private fun qScoreRaw0(idx: Int, q: String, qt: Set<String>): Double {
        val e = entries[idx]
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

    /** Last decisions, so the same card seen again (a tap that did not register, a re-read of the
     *  screen) costs nothing instead of scoring the whole library again. */
    /** Benchmark/test switch: score the whole library (the pre-2.8 behaviour). */
    @Volatile var forceFull = false

    private val memo = object : LinkedHashMap<String, Decision>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Decision>): Boolean = size > 32
    }

    /** Builds the stem index and runs a few dummy questions so the JIT has compiled the scoring path before a real one arrives. */
    fun warm() {
        stemIndex.size
        val sample = entries.asSequence().mapNotNull { it.qAr.firstOrNull() }.filter { it.length > 8 }.take(6).toList()
        for (q in sample) {
            try { decideCore(Matcher.norm(q), listOf("أ", "ب", "ج"), false) } catch (_: Throwable) {}
        }
    }

    /** Returns which option to tap, or Unsure (the bot then stops instead of guessing). */
    fun decide(
        question: String,
        options: List<String>,
        learned: Map<String, String> = emptyMap(),
        guess: Boolean = false
    ): Decision {
        val q = Matcher.norm(question)
        val opts = options.map { Matcher.norm(Matcher.stripOptLabel(it)) }
        // Answers the user taught the bot win over the built-in library.
        val taught = learned[q]
        if (taught != null) {
            val i = opts.indexOf(taught)
            if (i >= 0) return Decision.Pick(i, -1, 1.0)
        }
        val mkey = q + '\u0000' + opts.joinToString("\u0001") + '\u0000' + guess + '\u0000' + learned.size
        if (!forceFull) synchronized(memo) { memo[mkey]?.let { return it } }
        val d = decideCore(q, opts, guess)
        synchronized(memo) { memo[mkey] = d }
        return d
    }

    private fun decideCore(q: String, opts: List<String>, guess: Boolean): Decision {
        val arabic = Matcher.isArabic(q)
        val qt = Matcher.content(q)
        val ots = opts.map { Matcher.content(it) }

        val qNeg = Matcher.isNegated(q)   // once per question, not once per library entry
        // Fast path: only entries sharing a content stem with the question get the full trigram
        // score. Anything else can only match by wording, so a full scan is the fallback when the
        // candidate best is not clearly good enough. Cuts a question from ~10k trigram compares
        // to a few hundred.
        var scored = scoreAll(if (arabic && !forceFull) candidates(qt) else entries.indices.toList(), q, qt, arabic, qNeg)
        if (arabic && (scored.isEmpty() || scored[0].second < 0.75)) {
            val full = scoreAll(entries.indices.toList(), q, qt, arabic, qNeg)
            if (full.isNotEmpty() && (scored.isEmpty() || full[0].second > scored[0].second)) scored = full
        }
        if (scored.isEmpty()) return Decision.Unsure("المكتبة فاضية")
        val best = scored[0]
        val threshold = if (arabic) 0.55 else 0.8
        // Nearest library questions, shown when the bot gives up so the user sees what it almost matched.
        fun sugs(): List<String> = scored.take(3).mapNotNull { entries[it.first].qAr.firstOrNull() }.filter { it.isNotEmpty() }
        // Confidence bands: a question match below 0.8 is reported as "double-check" instead of a sure answer.
        fun low(qs: Double) = arabic && qs < 0.8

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
                if (pick != -1 && (!conflict || guess)) return Decision.Pick(pick, entries[pickEntry].id, 0.9, conflict, true)
            }
            return Decision.Unsure("السؤال مش في المكتبة (أقرب تطابق ${fmt(best.second)})", sugs())
        }
        // Every look-alike question in the library is a candidate; the options on screen decide between them.
        class Cand(val idx: Int, val opt: Int, val top: Double, val second: Double, val q: Double)
        val cands = ArrayList<Cand>()
        var bestHasAnswer = false
        for ((idx, s) in scored) {
            if (s < threshold || s < best.second - 0.12) break
            val (ti, top, second) = chooseOption(idx, opts, ots)
            if (top >= 0.6) {
                cands.add(Cand(idx, ti, top, second, s))
                if (idx == best.first) bestHasAnswer = true
            }
        }
        if (cands.isEmpty()) {
            if (guess) {
                // Loose fallback: take the library's closest answer even if it only partly matches an option.
                var bi = -1; var bo = -1; var bt = 0.0; var bs = 0.0
                for ((idx, s) in scored) {
                    if (s < threshold || s < best.second - 0.12) break
                    val (ti, top, second) = chooseOption(idx, opts, ots)
                    if (top >= 0.4 && top - second >= 0.1 && top > bt) { bi = idx; bo = ti; bt = top; bs = s }
                }
                if (bi >= 0) return Decision.Pick(bo, entries[bi].id, bt, true, true)
            }
            return Decision.Unsure("الإجابة مش موجودة بين الخيارات", sugs())
        }
        // The best-matching question's own answer is missing: a look-alike question's answer may still be
        // clearly on screen (one option matches strongly, the rest do not, no other candidate disagrees).
        if (!bestHasAnswer && !guess) {
            val clear = cands.filter { it.top >= 0.9 && it.second <= 0.5 }
            val clearOpts = clear.map { it.opt }.toSet()
            val allOpts = cands.filter { it.top >= 0.6 }.map { it.opt }.toSet()
            if (clearOpts.size == 1 && allOpts.size == 1) {
                val c = clear.maxByOrNull { it.q }!!
                return Decision.Pick(c.opt, entries[c.idx].id, c.top, true, true)
            }
            return Decision.Unsure("الإجابة مش موجودة بين الخيارات", sugs())
        }
        cands.sortWith(compareByDescending<Cand> { it.top }.thenByDescending { it.q })
        val c0 = cands[0]
        val strong = cands.filter { it.top >= 0.9 }.map { it.opt }.toSet()
        if (strong.size > 1) {
            if (!guess) return Decision.Unsure("السؤال شبه سؤال تاني بإجابة مختلفة (رقم ${entries[cands[1].idx].id} و ${entries[c0.idx].id})", sugs())
            val byQ = cands.filter { it.top >= 0.9 }.maxByOrNull { it.q } ?: c0
            return Decision.Pick(byQ.opt, entries[byQ.idx].id, byQ.top, true, true)
        }
        if (c0.top - c0.second < 0.15) {
            if (!guess) return Decision.Unsure("خيارين متقاربين (${fmt(c0.top)} و ${fmt(c0.second)})", sugs())
            return Decision.Pick(c0.opt, entries[c0.idx].id, c0.top, true, true)
        }
        return Decision.Pick(c0.opt, entries[c0.idx].id, c0.top, !bestHasAnswer, low(best.second))
    }
}
