package com.example.nusukbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class Item(
    val text: String,
    val norm: String,
    val rect: Rect,
    val node: AccessibilityNodeInfo,
    val cls: String,
    val clickable: Boolean
)

class Pending(val q: String, val ans: String) {
    var confirmed = false
    var selectedAt = 0L
    var confirmAt = 0L
}

/**
 * Drives the Nusuk daily challenge, "السيرة النبوية" door only:
 * home -> doors -> key dialog -> question -> answer -> confirm -> result -> play again.
 * It stops (never guesses) when unsure, on payment/password/permission screens, or at the limit.
 */
class BotService : AccessibilityService() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var bank: Bank? = null

    private var nextAt = 0L
    private var lastKey = ""
    private var stable = 0
    private var stableAt = 0L
    private var unknownSince = 0L
    private var lastStepAt = 0L
    private var offSince = 0L
    private var pending: Pending? = null

    // Normalized once (Matcher.norm) so manual spelling differences do not matter.
    private val guardWords = listOf(
        "كلمة المرور", "كلمة السر", "رمز التحقق", "تسجيل الدخول",
        "شراء", "اشتر", "الدفع", "بطاقة", "ريال",
        "السماح", "صلاحي", "الإذن",
        "نفدت", "لا تملك", "ليس لديك",
        "password", "payment", "permission", "allow", "otp"
    ).map { Matcher.norm(it) }

    private val sCheck = Matcher.norm("تحقق من إجابتك")
    private val sHint = Matcher.norm("بمفتاحك")
    private val sDialog = Matcher.norm("هل تريد استخدام مفتاحك")
    private val sOpenDoor = Matcher.norm("افتح الباب")
    private val sPlayAgain = Matcher.norm("العب مرة أخرى")
    private val sCorrect = Matcher.norm("إجابتك صحيحة")
    private val sDoors = Matcher.norm("اختر الباب")
    private val sSeerah = Matcher.norm("السيرة النبوية")
    private val sStart = Matcher.norm("ابدأ التحدي")

    private val tick = object : Runnable {
        override fun run() {
            try {
                step()
            } catch (e: Exception) {
                stop("خطأ داخلي: ${e.javaClass.simpleName} ${e.message}")
            }
            h.postDelayed(this, period())
        }
    }

    /** Every wait is scaled by the speed mode chosen in the app. */
    private fun d(ms: Long): Long = (ms * store.speedFactor).toLong().coerceAtLeast(60L)
    private fun period(): Long = d(600L).coerceAtLeast(100L)

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = Store(this)
        // Load the question bank once, up front, so the first question is not delayed.
        try { bank = Bank.load(this) } catch (_: Exception) {}
        h.removeCallbacks(tick)
        h.post(tick)
    }

    /** React to screen changes immediately instead of waiting for the next poll. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::store.isInitialized || !store.running) return
        val now = SystemClock.uptimeMillis()
        if (now - lastStepAt < period() / 2) return
        h.removeCallbacks(tick)
        h.post(tick)
    }
    override fun onInterrupt() {}

    override fun onDestroy() {
        h.removeCallbacks(tick)
        super.onDestroy()
    }

    // ------------------------------------------------------------------ main loop

    private fun step() {
        if (!store.running) {
            resetTransient()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now < nextAt) return
        lastStepAt = now

        if (pending == null && store.count >= store.limit) {
            stop("اكتمل الحد اللي حددته: ${store.count} سؤال", done = true)
            return
        }

        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        if (pkg.contains("permissioncontroller") || pkg.contains("packageinstaller") || pkg == "com.google.android.gms") {
            stop("ظهرت نافذة صلاحيات أو نظام ($pkg)")
            return
        }
        val allowed = store.pkg
        val inApp = if (allowed.isNotEmpty()) {
            pkg == allowed
        } else {
            pkg != packageName && pkg != "com.android.systemui" && !pkg.contains("launcher")
        }
        if (!inApp) {
            if (offSince == 0L) offSince = now
            if (now - offSince > 60000) stop("خرجت من تطبيق نسك")
            return
        }
        offSince = 0L

        val items = ArrayList<Item>()
        collect(root, items, 0)
        val all = items.joinToString(" | ") { it.norm }

        val checkBtn = items.firstOrNull { it.norm == sCheck }
        when {
            checkBtn != null -> {
                unknownSince = 0L
                onQuestion(items, checkBtn, now)
            }
            all.contains(sDialog) -> {
                unknownSince = 0L
                if (guard(all, items)) return
                val b = items.firstOrNull { it.norm == sOpenDoor }
                if (b == null) {
                    unknown(items)
                } else {
                    clickNode(b.node)
                    nextAt = now + d(2200)
                }
            }
            all.contains(sPlayAgain) -> {
                unknownSince = 0L
                if (guard(all, items)) return
                onResult(all, items, now)
            }
            all.contains(sDoors) -> {
                unknownSince = 0L
                if (guard(all, items)) return
                val b = items.firstOrNull { it.norm == sSeerah }
                if (b == null) {
                    unknown(items)
                } else {
                    clickNode(b.node)
                    nextAt = now + d(1800)
                }
            }
            items.any { it.norm == sStart } -> {
                unknownSince = 0L
                val b = items.first { it.norm == sStart }
                clickNode(b.node)
                nextAt = now + d(2200)
            }
            else -> {
                if (guard(all, items)) return
                unknown(items)
            }
        }
    }

    // ------------------------------------------------------------------ screens

    private fun onQuestion(items: List<Item>, checkBtn: Item, now: Long) {
        val p = pending
        if (p != null) {
            if (!p.confirmed) {
                if (checkBtn.node.isEnabled) {
                    clickNode(checkBtn.node)
                    p.confirmed = true
                    p.confirmAt = now
                    nextAt = now + d(1500)
                } else if (now - p.selectedAt > 6000) {
                    stop("زر \"تحقق من إجابتك\" ما اشتغلش بعد اختيار الإجابة", items)
                }
            } else if (now - p.confirmAt > 15000) {
                stop("ما ظهرتش نتيجة بعد التأكيد", items)
            }
            return
        }

        val parsed = parseQuestion(items)
        if (parsed == null) {
            unknown(items)
            return
        }
        val (q, opts) = parsed
        val key = q.norm + "|" + opts.joinToString("|") { it.norm }
        if (key != lastKey) {
            lastKey = key
            stable = 1
            stableAt = now
            return
        }
        // Same text on screen for a short moment = the card finished rendering.
        if (now - stableAt < d(500)) return

        val b = bank ?: Bank.load(this).also { bank = it }
        when (val d = b.decide(q.text, opts.map { it.text }, store.learned())) {
            is Decision.Unsure -> {
                store.append(
                    "✋ وقفت عند: ${q.text}\n   السبب: ${d.why}\n   الخيارات: " +
                        opts.joinToString(" | ") { it.text }
                )
                store.unsureQ = q.text
                store.unsureOpts = opts.joinToString("\u0001") { it.text }
                stop("مش متأكد من الإجابة — ${d.why}", items)
            }
            is Decision.Pick -> {
                val chosen = opts[d.index]
                clickNode(chosen.node)
                val np = Pending(q.text, chosen.text)
                np.selectedAt = now
                pending = np
                nextAt = now + d(900)
            }
        }
    }

    private fun onResult(all: String, items: List<Item>, now: Long) {
        val p = pending
        if (p != null && p.confirmed) {
            if (all.contains(sCorrect)) {
                store.count = store.count + 1
                store.append("${store.count}) ${p.q}\n   الإجابة: ${p.ans} ✓")
                pending = null
                lastKey = ""
                stable = 0
            } else {
                store.append("✗ ${p.q}\n   اخترت: ${p.ans} — النتيجة مش \"إجابتك صحيحة\"")
                pending = null
                stop("النتيجة مش \"إجابتك صحيحة\" — وقفت", items)
                return
            }
        }
        if (store.count >= store.limit) {
            stop("اكتمل الحد اللي حددته: ${store.count} سؤال", done = true)
            return
        }
        val again = items.firstOrNull { it.norm.contains(sPlayAgain) }
        if (again == null) {
            unknown(items)
            return
        }
        clickNode(again.node)
        nextAt = now + d(2200)
    }

    /** Question = top-most text on the card; options = the texts under it (button, hint and key count excluded). */
    private fun parseQuestion(items: List<Item>): Pair<Item, List<Item>>? {
        val screenH = resources.displayMetrics.heightPixels
        val cand = items.filter {
            it.norm.isNotEmpty() &&
                !it.norm.matches(Regex("\\d+")) &&
                it.norm != sCheck &&
                !it.norm.startsWith(sHint) &&
                it.rect.height() < screenH * 0.4
        }.sortedBy { it.rect.top }
        if (cand.size < 3) return null
        val q = cand[0]
        val opts = cand.drop(1).filter { it.rect.top >= q.rect.bottom - 10 }
        if (opts.size < 2 || opts.size > 6) return null
        return Pair(q, opts)
    }

    // ------------------------------------------------------------------ safety

    private fun guard(all: String, items: List<Item>): Boolean {
        for (g in guardWords) {
            if (g.isNotEmpty() && all.contains(g)) {
                stop("ظهرت شاشة فيها \"$g\" (دفع/باسورد/صلاحية/رصيد) — وقفت", items)
                return true
            }
        }
        return false
    }

    private fun unknown(items: List<Item>) {
        val now = SystemClock.uptimeMillis()
        if (unknownSince == 0L) unknownSince = now
        if (now - unknownSince > 12000) {
            stop("شاشة مش معروفة في نسك (اتسجلت تفاصيلها تحت)", items)
        }
    }

    private fun stop(reason: String, items: List<Item>? = null, done: Boolean = false) {
        store.running = false
        store.endedAt = System.currentTimeMillis()
        store.status = (if (done) "اكتمل: " else "توقف: ") + reason
        if (items != null) store.dump = dump(items)
        resetTransient()
        Toast.makeText(this, store.status, Toast.LENGTH_LONG).show()
        try {
            val i = Intent(this, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(i)
        } catch (_: Exception) {
        }
    }

    private fun resetTransient() {
        pending = null
        lastKey = ""
        stable = 0
        unknownSince = 0L
        offSince = 0L
        nextAt = 0L
    }

    private fun dump(items: List<Item>): String =
        items.take(150).joinToString("\n") {
            "${it.cls} | ${it.text.take(80)} | ${it.rect.flattenToString()} | click=${it.clickable}"
        }

    // ------------------------------------------------------------------ node helpers

    private fun collect(n: AccessibilityNodeInfo?, out: MutableList<Item>, depth: Int) {
        if (n == null || depth > 40) return
        val raw = (n.text ?: n.contentDescription)?.toString()?.trim()
        if (!raw.isNullOrEmpty() && n.isVisibleToUser) {
            val norm = Matcher.norm(raw)
            if (norm.isNotEmpty()) {
                val r = Rect()
                n.getBoundsInScreen(r)
                out.add(Item(raw, norm, r, n, n.className?.toString() ?: "", n.isClickable))
            }
        }
        for (i in 0 until n.childCount) collect(n.getChild(i), out, depth + 1)
    }

    private fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            cur = cur.parent
            depth++
        }
        val r = Rect()
        n.getBoundsInScreen(r)
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    private fun tap(x: Float, y: Float): Boolean {
        val path = Path()
        path.moveTo(x, y)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        return dispatchGesture(g, null, null)
    }
}
