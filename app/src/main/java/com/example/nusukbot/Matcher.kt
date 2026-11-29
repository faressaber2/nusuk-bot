package com.example.nusukbot

/** Arabic/English text normalization and fuzzy matching helpers. */
object Matcher {
    private val phrases = listOf(
        "صلي الله عليه وسلم", "رضي الله عنها", "رضي الله عنه", "رضي الله عنهم", "عليه السلام"
    )
    private val prefixes = listOf("وبال", "ولل", "وال", "بال", "كال", "فال", "لل", "ال", "و", "ب", "ل", "ف")
    private val spaces = Regex("\\s+")

    fun norm(s: String): String {
        val sb = StringBuilder()
        for (c0 in s) {
            val c = c0.lowercaseChar()
            when {
                c in 'ً'..'ٟ' || c == 'ٰ' || c == 'ـ' -> {}
                c in '﴾'..'﷿' -> {}
                c == 'أ' || c == 'إ' || c == 'آ' || c == 'ٱ' -> sb.append('ا')
                c == 'ى' || c == 'ئ' -> sb.append('ي')
                c == 'ة' -> sb.append('ه')
                c == 'ؤ' -> sb.append('و')
                c == 'ء' -> {}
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

    private fun grams(s: String): Set<String> {
        val t = " $s "
        if (t.length < 3) return setOf(t)
        val out = HashSet<String>()
        for (i in 0..t.length - 3) out.add(t.substring(i, i + 3))
        return out
    }

    /** Dice coefficient over character trigrams (inputs already normalized). */
    fun dice(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val ga = grams(a)
        val gb = grams(b)
        var inter = 0
        for (g in ga) if (g in gb) inter++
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
        "السوال", "الصحيحه", "الصحيح", "اختر", "هوالذي", "اول", "الاول"
    )
    /** Words that carry no meaning for matching (checked after stemming). */
    private val stopStem = setOf("نبي", "رسول", "محمد", "صحابي", "اسم", "عام", "سنه", "هجري", "هجره")
    private val numbers = mapOf(
        "2" to "اثن", "3" to "ثلاث", "10" to "عشر", "13" to "ثلاث", "40" to "اربع", "300" to "ثلاثمئه",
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
        if (t.length >= 5 && (t.endsWith("ون") || t.endsWith("ين") || t.endsWith("ان") || t.endsWith("ات"))) {
            t = t.substring(0, t.length - 2)
        } else if (t.length >= 4 && (t.endsWith("ه") || t.endsWith("ا"))) {
            t = t.substring(0, t.length - 1)
        }
        return numbers[t] ?: t
    }

    /** Meaningful words of an already-normalized text (stop words removed, stemmed). */
    fun content(norm: String): Set<String> {
        val out = HashSet<String>()
        for (tok in norm.split(' ')) {
            if (tok.length < 2 && tok.none { it.isDigit() }) continue
            if (tok in stop) continue
            val s = stem(tok)
            if (s.isNotEmpty() && s !in stopStem) out.add(s)
        }
        return out
    }

    fun common(a: Set<String>, b: Set<String>): Int {
        var c = 0
        for (x in a) if (x in b) c++
        return c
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
}
