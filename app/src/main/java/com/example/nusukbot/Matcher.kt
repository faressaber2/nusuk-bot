package com.example.nusukbot

/** Arabic/English text normalization and fuzzy matching helpers. */
object Matcher {
    private val phrases = listOf(
        "صلي الله عليه وسلم", "صلي الله عليه واله وسلم", "رضي الله عنهما", "رضي الله عنها", "رضي الله عنهم", "رضي الله عنه",
        "عليه الصلاه والسلام", "صلي الله عليه وعلي اله وسلم", "سيدنا", "سيدتنا", "ام المؤمنين", "اجمعين", "جل وعلا", "تبارك وتعالي", "جل جلاله",
        "عليهم السلام", "عليها السلام", "عليه السلام", "رحمه الله", "رحمها الله", "رضوان الله عليهم", "عز وجل", "سبحانه وتعالي"
    )
    private val prefixes = listOf("وبال", "ولل", "وال", "بال", "كال", "فال", "لل", "ال", "و", "ب", "ل", "ف")
    private val spaces = Regex("\\s+")

    private val normCache = HashMap<String, String>()

    /** Screen texts repeat on every poll; cache the (regex heavy) normalization of each. */
    fun norm(s: String): String {
        if (s.length > 400) return normRaw(s)
        synchronized(normCache) { normCache[s]?.let { return it } }
        val r = normRaw(s)
        synchronized(normCache) { if (normCache.size > 3000) normCache.clear(); normCache[s] = r }
        return r
    }

    private fun normRaw(s: String): String {
        val sb = StringBuilder()
        for (c0 in s) {
            val c = c0.lowercaseChar()
            when {
                c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' -> {}
                c in '﴾'..'﷿' -> {}
                c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> sb.append('ا')
                c == 'ى' || c == 'ی' -> sb.append('ي')
                c == 'ک' -> sb.append('ك')
                c == 'ة' -> sb.append('ه')
                c == 'ؤ' || c == 'ئ' || c == 'ء' -> {}
                c in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                c in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                c.isLetterOrDigit() -> sb.append(c)
                else -> sb.append(' ')
            }
        }
        var r = sb.toString().replace(spaces, " ").trim()
        for (p in phrases) r = r.replace(p, " ")
        return r.replace(spaces, " ").trim()
    }

    private val gramCache = HashMap<String, Set<String>>()
    private val gramPool = HashMap<String, String>()

    /** Trigram sets are rebuilt for every bank entry on every question; remember them (bounded). */
    private fun grams(s: String): Set<String> {
        synchronized(gramCache) {
            gramCache[s]?.let { return it }
            val g = buildGrams(s)
            if (gramCache.size > 120000) gramCache.clear()
            gramCache[s] = g
            return g
        }
    }

    fun warm(s: String) { grams(s) }

    /** Trigram set of an already-normalized string (index consistency check uses this). */
    fun gramsOf(s: String): Set<String> = grams(s)

    /** Preload a trigram set computed at build time into the cache. */
    fun seedGrams(s: String, g: Set<String>) {
        synchronized(gramCache) { gramCache.putIfAbsent(s, g) }
    }

    private fun buildGrams(s: String): Set<String> {
        val t = " $s "
        if (t.length < 3) return setOf(t)
        val out = HashSet<String>()
        for (i in 0..t.length - 3) {
            val g = t.substring(i, i + 3)
            out.add(gramPool.getOrPut(g) { g })   // share identical trigram strings to keep memory small
        }
        return out
    }

    private val gramCacheL = HashMap<String, LongArray>()

    /** Sorted distinct trigrams packed into longs: no per-gram objects, so memory stays small on a phone. */
    private fun gramsL(s: String): LongArray {
        synchronized(gramCacheL) { gramCacheL[s]?.let { return it } }
        val t = " $s "
        val arr: LongArray
        if (t.length < 3) {
            arr = longArrayOf(t.hashCode().toLong())
        } else {
            val a = LongArray(t.length - 2)
            for (i in 0..t.length - 3) a[i] = (t[i].code.toLong() shl 32) or (t[i + 1].code.toLong() shl 16) or t[i + 2].code.toLong()
            a.sort()
            var n = 0
            for (i in a.indices) if (i == 0 || a[i] != a[i - 1]) { a[n] = a[i]; n++ }
            arr = if (n == a.size) a else a.copyOf(n)
        }
        synchronized(gramCacheL) { if (gramCacheL.size > 100000) gramCacheL.clear(); gramCacheL[s] = arr }
        return arr
    }

    /** Dice coefficient over character trigrams (inputs already normalized). */
    fun dice(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val ga = gramsL(a)
        val gb = gramsL(b)
        var i = 0
        var j = 0
        var inter = 0
        while (i < ga.size && j < gb.size) {
            val x = ga[i]
            val y = gb[j]
            if (x == y) { inter++; i++; j++ } else if (x < y) i++ else j++
        }
        return 2.0 * inter / (ga.size + gb.size)
    }

    /** Does the text contain the keyword as a word start (allowing one Arabic prefix like ال/و/ب)? */
    fun hasWord(text: String, kw: String): Boolean {
        if (kw.contains(' ')) return text.contains(kw)
        for (tok in text.split(' ')) {
            if (tok.isEmpty()) continue
            if (tok == kw || tok.startsWith(kw)) return true
            for (p in prefixes) {
                if (tok.startsWith(p) && tok.length > p.length && tok.substring(p.length).startsWith(kw)) return true
            }
        }
        return false
    }

    /** Stricter keyword match for answers: short keywords must equal a whole word. */
    fun kwMatch(text: String, kw: String): Boolean {
        if (kw.contains(' ')) return text.contains(kw)
        for (tok in text.split(' ')) {
            if (tok.isEmpty()) continue
            val cands = ArrayList<String>()
            cands.add(tok)
            for (p in prefixes) {
                if (tok.startsWith(p) && tok.length > p.length) cands.add(tok.substring(p.length))
            }
            for (c in cands) {
                if (c == kw || (kw.length >= 5 && c.startsWith(kw))) return true
            }
        }
        return false
    }

    fun isArabic(s: String): Boolean {
        var letters = 0
        var ar = 0
        for (c in s) {
            if (c.isLetter()) {
                letters++
                if (c in '؀'..'ۿ') ar++
            }
        }
        return letters > 0 && ar * 2 > letters
    }

    // ---- token-level matching: survives re-phrasing, word order and small wording changes

    private val stop = setOf(
        "في", "من", "ما", "هو", "هي", "هم", "الذي", "التي", "الذين", "ان", "علي", "الي", "عن", "مع", "كان", "كانت",
        "كم", "اي", "لماذا", "كيف", "ماذا", "هل", "اسم", "هذا", "هذه", "ذلك", "تلك", "قد", "ثم", "او", "لا", "بين",
        "عند", "بعد", "قبل", "حتي", "كل", "بما", "لم", "لن", "ايضا", "ومن", "وما", "التالي", "التاليه", "يعد", "تعد",
        "متي", "ايه", "ايش", "مين", "فين", "امتي", "ليه", "ازاي", "كام", "دي", "ده", "اللي", "بتاع", "ديه", "دول", "قولي",
        "السوال", "السال", "عشان", "يعني", "كده", "كدا", "برضو", "برضه", "لسه", "دلوقتي", "عايز", "خالص", "شو", "مو", "وش", "شنو", "شلون", "وين", "ليش", "هيك", "كمان", "الصحيحه", "الصحيح", "اختر", "هوالذي", "اول", "الاول",
        "مما", "يلي", "الاتي", "الاتيه", "الاجابه", "اجابه", "اجابات", "اختيار", "اختيارات", "ممايلي", "حدد", "اختار", "واحده", "واحد", "يأتي", "ياتي", "يعتبر", "تعتبر", "له", "لها", "لهم"
    )
    /** Words that carry no meaning for matching (checked after stemming). */
    private val stopStem = setOf("نبي", "نبوي", "رسول", "محمد", "صحابي", "اسم", "عام", "سنه", "هجري", "هجره")
    private val numbers = mapOf(
        "2" to "اثن", "3" to "ثلاث", "10" to "عشر", "13" to "ثلاث", "40" to "اربع", "300" to "ثلاثمئه",
        "4" to "اربع", "اربعه" to "اربع", "5" to "خمس", "خمسه" to "خمس", "6" to "ست", "سته" to "ست",
        "7" to "سبع", "سبعه" to "سبع", "8" to "ثمان", "ثمانيه" to "ثمان", "ثماني" to "ثمان", "9" to "تسع", "تسعه" to "تسع",
        "تلاته" to "ثلاث", "تلات" to "ثلاث", "اربعين" to "اربع", "خمسين" to "خمس",
        "مده" to "استمرت", "اثنان" to "اثن", "اثنين" to "اثن", "ثلاثه" to "ثلاث", "عشره" to "عشر", "عشرون" to "عشر"
    )

    /** Light Arabic stemmer: drop one prefix (ال/و/ب/ل/ف...) and the plural/dual endings ون/ين/ان/ات. */
    fun stem(tok: String): String {
        numbers[tok]?.let { return it }
        var t = tok
        for (p in prefixes) {
            if (t.startsWith(p) && t.length >= p.length + 3) {
                t = t.substring(p.length)
                break
            }
        }
        repeat(2) {
            if (t.length >= 5 && (t.endsWith("ون") || t.endsWith("ين") || t.endsWith("ان") || t.endsWith("ات"))) {
                t = t.substring(0, t.length - 2)
            } else if (t.length >= 4 && (t.endsWith("ه") || t.endsWith("ا"))) {
                t = t.substring(0, t.length - 1)
            }
        }
        return numbers[t] ?: t
    }

    /** Different words, same meaning (formal / Egyptian dialect / inflections). Keys are normalized forms. */
    private val synGroups = listOf(
        listOf("امم", "والده", "والدته", "والدتها"),
        listOf("ابب", "والد"),
        listOf("توفي", "مات", "وفاه", "وفاته", "توفيت", "ماتت", "وفاتها", "اتوفي", "انتقل", "رحل", "انتقال", "رحيل"),
        listOf("مدينه", "طيبه", "يثرب", "طابه"),
        listOf("ولد", "ولادته", "ميلاده", "ميلاد", "مولد", "مولده", "ولدت", "اتولد", "اتولدت"),
        listOf("غزوه", "معركه", "غزوات", "معارك"),
        listOf("قائد", "قاده", "امير", "قائدا"),
        listOf("شهيد", "استشهد", "شهداء", "استشهدوا", "استشهادهم"),
        listOf("نزل", "نزلت", "انزلت", "نزول", "انزل"),
        listOf("لقب", "لقبه", "يلقب", "سمي", "يسمي", "تسميه", "لقبت"),
        listOf("بني", "بناء", "شيد", "اسس"),
        listOf("غار", "كهف"),
        listOf("هاجر", "هجره", "هجرته", "هاجروا"),
        listOf("تزوج", "تزوجها", "زواج", "زواجه", "تزوجت", "اتجوز", "جواز"),
        listOf("زوجه", "زوجته", "زوجات", "مرات")
    )
    private val syn: Map<String, String> = synGroups.flatMap { g -> g.drop(1).map { it to g[0] } }.toMap()
    /** Same groups, keyed by stemmed forms, so "ليثرب" still maps after its prefix is stripped. */
    private val synStem: Map<String, String> = synGroups.flatMap { g -> g.drop(1).map { stem(it) to stem(g[0]) } }.toMap()

    /** Meaningful words of an already-normalized text (stop words removed, stemmed). */
    fun content(norm: String): Set<String> {
        val out = HashSet<String>()
        for (tok0 in norm.split(' ')) {
            val tok = syn[tok0] ?: tok0
            if (tok.length < 2 && tok.none { it.isDigit() }) continue
            if (tok in stop) continue
            var s = stem(tok)
            s = synStem[s] ?: s
            if (s.isNotEmpty() && s !in stopStem) out.add(s)
        }
        return out
    }

    /** Same word, or a one-letter spelling slip in a long word (typos, OCR, dialect spelling). */
    private fun near(x: String, y: String): Boolean {
        if (x == y) return true
        if (x.length < 6 || y.length < 6 || x[0] != y[0]) return false
        val dl = x.length - y.length
        if (dl > 1 || dl < -1) return false
        if (dl == 0) {
            var diff = 0
            for (i in x.indices) if (x[i] != y[i] && ++diff > 1) return false
            return true
        }
        val s = if (x.length < y.length) x else y
        val l = if (x.length < y.length) y else x
        var i = 0
        while (i < s.length && s[i] == l[i]) i++
        return s.substring(i) == l.substring(i + 1)
    }

    fun common(a: Set<String>, b: Set<String>): Int {
        var c = 0
        for (x in a) {
            if (x in b) { c++; continue }
            if (x.length >= 6) for (y in b) if (near(x, y)) { c++; break }
        }
        return c
    }

    /** Multiple-choice phrasing ("أي مما يلي…", "اختر الإجابة الصحيحة"): detection aid. Input is normalized. */
    fun isMcq(norm: String): Boolean {
        if (norm.contains("مما يلي") || norm.contains("مماياتي") || norm.contains("اي الاتي") || norm.contains("اي التالي")) return true
        for (t in norm.split(' ')) if (t == "اختر" || t == "اختار" || t == "حدد") return true
        return false
    }

    /** On-screen option labels ("أ) نص", "ب. نص", "1- نص", "٢: نص") never enter matching. */
    private val optLabel = Regex("^\\s*\\(?[أ-دABCDabcd1-4١-٤]\\s*[).:\\-–—]\\s*")
    fun stripOptLabel(s: String): String = s.replace(optLabel, "").trim()

    /** Negated question ("which of these is NOT ..."): same words, opposite answer. Input is normalized. */
    fun isNegated(norm: String): Boolean {
        if (norm.contains("استثنا")) return true
        val toks = norm.split(' ')
        if (toks.any { it in setOf("ليس", "ليست", "ليسوا", "عدا", "ماعدا") }) return true
        for (i in 0 until toks.size - 1) if (toks[i] == "ما" && toks[i + 1] == "عدا") return true
        return false
    }

    /** F-measure of word overlap between two token sets (0..1). */
    fun overlapF(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val c = common(a, b)
        if (c == 0) return 0.0
        val p = c.toDouble() / a.size
        val r = c.toDouble() / b.size
        return 2 * p * r / (p + r)
    }

    /** Search keywords from the original question text (original spelling kept, filler words dropped). */
    fun keywords(text: String): List<String> {
        val out = ArrayList<String>()
        for (raw in text.split(Regex("[^\\p{L}\\p{N}]+"))) {
            val n = norm(raw)
            if (n.length < 2 || n in stop) continue
            if (stem(n) in stopStem) continue
            if (n !in out.map { norm(it) }) out.add(raw)
        }
        return out
    }
}
