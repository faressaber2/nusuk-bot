package com.example.nusukbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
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
    var web = false      // answer came from the online search
    var raw = ""         // option text without the "(…)" label, used for learning
    var optNorm = ""     // normalized option text, so the same option can be re-selected
    var reselected = false
}

/** A navigation tap whose result we watch: retried if nothing changes, and timed for adaptive waits. */
private class TapWatch(
    val x: Float,
    val y: Float,
    var at: Long,
    val wait: Long,
    var tries: Int,
    val expect: Set<Int>,
    val from: Int = -1
)

/**
 * Drives the Nusuk daily challenge, "السيرة النبوية" door only:
 * home -> doors -> key dialog -> question -> answer -> confirm -> result -> play again.
 * It stops (never guesses) when unsure, on payment/password/permission screens, or at the limit.
 *
 * Screen understanding: every screen is found by fuzzy label matching (normalized contains +
 * trigram dice), so small wording changes in Nusuk do not break the flow. Navigation taps are
 * watched: if the expected screen never shows, the tap is retried at the same coordinates, and
 * the measured transition time stretches or shrinks every later wait (adaptive timing).
 */
class BotService : AccessibilityService() {

    private companion object {
        const val ST_UNKNOWN = 0
        const val ST_QUESTION = 1   // card with "تحقق من إجابتك"
        const val ST_SHEET = 2      // key dialog "هل تريد استخدام مفتاحك" / "افتح الباب"
        const val ST_RESULT = 3     // result screen with "العب مرة أخرى"
        const val ST_DOORS = 4      // "اختر الباب"
        const val ST_HOME = 5       // home pill "ابدأ التحدي"
        const val ST_KEYS = 6       // keys tab: field + "تحقق من الرمز"
        const val ST_SUCCESS = 7    // "حصلت على مفتاح جديد"
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var bank: Bank? = null
    private var madinahBank: Bank? = null
    private var preload: Thread? = null
    private var loadMs = 0L
    private var scanMs = 0L
    // Light background update probe every 6 hours: the check itself runs on its own thread.
    private val updateTick = object : Runnable {
        override fun run() {
            try { UpdateChecker.autoCheck(this@BotService) } catch (_: Throwable) {}
            h.postDelayed(this, 6L * 60 * 60 * 1000)
        }
    }
    private val bankLock = Any()

    /** Both banks come from one background load at service start. A question that arrives
     *  before it finishes waits for that load instead of parsing the index a second time. */
    private fun getBank(madinah: Boolean): Bank? {
        if (madinah) madinahBank?.let { return it } else bank?.let { return it }
        // Still loading in the background: never block the main thread, the caller retries on the next tick.
        if (preload?.isAlive == true) return null
        synchronized(bankLock) {
            if (madinah) {
                madinahBank?.let { return it }
                val b = bank ?: Bank.load(this).also { bank = it }
                val m = b.onlyMadinah()
                madinahBank = m
                return m
            }
            bank?.let { return it }
            val b = Bank.load(this)
            bank = b
            if (madinahBank == null) madinahBank = b.onlyMadinah()
            return b
        }
    }

    private var nextAt = 0L
    private var categorySession = -1L
    private var useMadinah = false
    private var playedMadinah = false
    private var openingCategory = ""
    private var doorStage = 0
    private var lastDoorAt = 0L
    private var switchToMadinah = false
    private var switchAt = 0L
    private var switchClosed = false
    private var switchBack = false
    private var lastKey = ""
    private var qSeenAt = 0L
    private var lastQTotal = 0L
    private var stable = 0
    private var stableAt = 0L
    private var unknownSince = 0L
    private var lastStepAt = 0L
    private var lastEventTickAt = 0L
    private var allBeforeClick = ""
    private var refillGen = 0
    private var offSince = 0L
    private var pending: Pending? = null

    // ---- adaptive timing: EMA of (actual transition time / planned wait), scales every d() ----
    private var latEma = 1.0
    private var latSamples = 0
    private var tapWatch: TapWatch? = null
    private var curState = 0

    // Normalized once (Matcher.norm) so manual spelling differences do not matter.
    // System permission dialogs are caught by the package check in step(); these are only phrases
    // that mean payment / login / out-of-keys. Generic words like "صلاحية" are NOT here, because
    // Nusuk itself shows them on normal screens.
    private val guardWords = listOf(
        "كلمة المرور", "كلمة السر", "رمز التحقق", "تسجيل الدخول",
        "شراء", "اشتر", "الدفع", "بطاقة",
        "نفدت", "لا تملك", "ليس لديك",
        "السماح بالوصول", "السماح لتطبيق", "منح الصلاحي", "طلب صلاحي",
        "password", "payment", "otp"
    ).map { Matcher.norm(it) }
    private var guardSince = 0L
    private var webKey = ""
    private var webDone = false
    private var webScores: DoubleArray? = null
    private var webStart = 0L

    private val sCheck = Matcher.norm("تحقق من إجابتك")
    private val sHint = Matcher.norm("بمفتاحك")
    private val sDialog = Matcher.norm("هل تريد استخدام مفتاحك")
    private val sOpenDoor = Matcher.norm("افتح الباب")
    private val sPlayAgain = Matcher.norm("العب مرة أخرى")
    private val sCorrect = Matcher.norm("إجابتك صحيحة")
    private val sDoors = Matcher.norm("اختر الباب")
    private val sStart = Matcher.norm("ابدأ التحدي")
    private val sStart2 = Matcher.norm("بدء التحدي")

    // ---- auto key collection (Nusuk "المفاتيح" tab) ----
    private val sKeysTab = Matcher.norm("المفاتيح")
    private val sPlayTab = Matcher.norm("العب")
    private val sPlayTab2 = Matcher.norm("ابدأ")
    private val outOfKeys = listOf("نفدت", "لا تملك", "ليس لديك").map { Matcher.norm(it) }
    private var refill = false
    private var visitedKeys = false
    private var refillGoal = 1
    private var refillStart = 0L
    private var refillTries = 0
    private var totalRefills = 0
    private val KEY_BATCH = 50
    private fun lim(): String = if (store.auto) "∞" else store.limit.toString()
    private var codeQueue = ArrayList<String>()
    private var codesFetched = false
    private var curCode: String? = null
    private var codeClicked = false
    private var codeClickAt = 0L
    private var codeCounted = false
    private var keysBefore = -1
    private var fails = 0
    private var gained = 0
    private var curRoot: AccessibilityNodeInfo? = null

    private var wdSig = ""
    private var wdAt = 0L
    private var wdLevel = 0

    /** Watchdog: a running session that shows no sign of progress for 2 minutes is reset, then stopped. */
    private fun watchdog() {
        if (!store.running) { wdAt = 0L; wdLevel = 0; return }
        val now = SystemClock.uptimeMillis()
        val sig = "${store.count}|${store.log.hashCode()}|${store.wrong}|${store.keysUsed}"
        if (sig != wdSig || wdAt == 0L) { wdSig = sig; wdAt = now; wdLevel = 0; return }
        if (now - wdAt > 120_000L) {
            if (wdLevel == 0) {
                wdLevel = 1
                wdAt = now
                try { Diagnostics.w("WATCHDOG", "no progress for 120s, resetting transient state") } catch (_: Exception) {}
                resetTransient()
                refill = false
                nextAt = now + 500
                store.append("⏱ مفيش تقدم من دقيقتين — بعمل إعادة ضبط للحالة")
            } else {
                stop("مفيش تقدم لمدة 4 دقايق، وقفت عشان ما يعلقش")
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                try {
                    step()
                } catch (e: Exception) {
                    stop("خطأ داخلي: ${e.javaClass.simpleName} ${e.message}")
                }
                try { watchdog() } catch (_: Exception) {}
                try { bubbleTick() } catch (_: Exception) {}
                try { Notifier.update(this@BotService) } catch (_: Exception) {}
            } catch (t: Throwable) {
                try { stop("خطأ غير متوقع: ${t.javaClass.simpleName}") } catch (_: Throwable) {}
            } finally {
                h.postDelayed(this, period())
            }
        }
    }

    /** Every wait is scaled by the speed mode and by how slow the phone/network has proven to be. */
    private fun d(ms: Long): Long = (ms * store.speedFactor * latFactor()).toLong().coerceAtLeast(60L)
    private fun period(): Long = d(450L).coerceAtLeast(70L)

    /** 1.0 until enough transitions were measured; then 0.8 (fast phone) .. 2.5 (slow phone). */
    private fun latFactor(): Double = if (latSamples < 3) 1.0 else latEma.coerceIn(0.6, 1.8)

    override fun onServiceConnected() {
        super.onServiceConnected()
        ServiceState.connected = true
        store = Store(this)
        try { Diagnostics.init(this); Diagnostics.i("SERVICE", "connected, pkg=${store.pkg.ifEmpty { "-" }}") } catch (_: Exception) {}
        // Load the question bank in the background: the service comes up instantly and the
        // bank (one prebuilt index file) is usually ready long before the first question shows.
        // The Madinah view is derived from it in memory, so a Madinah question never re-parses.
        val tLoad0 = SystemClock.uptimeMillis()
        val t = Thread {
            try {
                val b = Bank.load(this)
                if (bank == null) bank = b
                if (madinahBank == null) madinahBank = b.onlyMadinah()
                val ms = SystemClock.uptimeMillis() - tLoad0
                loadMs = ms
                android.util.Log.i("Perf", "bank ready in ${ms}ms size=${b.size}")
                try { Diagnostics.i("PERF", "bank ready in ${ms}ms size=${b.size}") } catch (_: Exception) {}
                // Warm after the bank is usable (and after the load time was taken): stem index + JIT of the scoring path.
                try { val w0 = SystemClock.uptimeMillis(); b.warm(); madinahBank?.warm(); Diagnostics.i("PERF", "warm-up ${SystemClock.uptimeMillis() - w0}ms") } catch (_: Throwable) {}
            } catch (_: Exception) {}
        }
        preload = t
        t.start()
        h.removeCallbacks(tick)
        h.post(tick)
        h.removeCallbacks(updateTick)
        h.postDelayed(updateTick, 60_000L)
        try { Notifier.ensureChannel(this); Notifier.update(this, true) } catch (_: Exception) {}
        try { evalPackage(rootInActiveWindow?.packageName?.toString() ?: "") } catch (_: Exception) {}
    }

    /** React to screen changes immediately instead of waiting for the next poll. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::store.isInitialized) return
        if (event != null && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            evalPackage(event.packageName?.toString() ?: "")
        }
        if (!store.running) return
        val now = SystemClock.uptimeMillis()
        if (now - lastEventTickAt < period() / 2) return
        lastEventTickAt = now
        h.removeCallbacks(tick)
        h.post(tick)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        ServiceState.connected = false
        removeBubble()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        ServiceState.connected = false
        removeBubble()
        try { removePill(); Notifier.cancel(this) } catch (_: Exception) {}
        h.removeCallbacks(tick)
        super.onDestroy()
    }

    // ------------------------------------------------------------------ fuzzy screen reading

    /** "تحقق من إجابتك" button, tolerant of small wording changes. */
    private fun isCheckBtn(it: Item): Boolean =
        it.norm.contains("تحقق") && (it.norm.contains("اجاب") || Matcher.dice(it.norm, sCheck) >= 0.7)

    /** "تحقق من الرمز" button on the keys tab. */
    private fun isVerifyBtn(it: Item): Boolean =
        it.norm.contains("تحقق") && it.norm.contains("رمز")

    /** Short button/label lookup: exact, prefix, contains, or trigram-similar (wording may drift). */
    private fun findLabel(items: List<Item>, vararg targets: String, maxLen: Int = 36, thr: Double = 0.78): Item? {
        for (t in targets) {
            val hit = items.firstOrNull { x ->
                x.norm.isNotEmpty() && x.norm.length <= maxLen &&
                    (x.norm == t || x.norm.startsWith(t) || x.norm.contains(t) || Matcher.dice(x.norm, t) >= thr)
            }
            if (hit != null) return hit
        }
        return null
    }

    /** Which known Nusuk screen is showing right now. Order matters: most specific first. */
    // Where the time goes between two questions: each screen change since the previous question appeared, in ms.
    private var traceLast = -1
    private var traceT0 = 0L
    private val traceBuf = StringBuilder()
    private var lastTrace = ""
    private fun traceState(state: Int, now: Long) {
        if (state == traceLast || state == ST_UNKNOWN) return
        val wasQuestion = traceLast == ST_QUESTION
        traceLast = state
        if (state == ST_QUESTION && !wasQuestion) {
            if (traceT0 > 0L) { traceBuf.append(" ◀س+").append(now - traceT0); lastTrace = traceBuf.toString() }
            traceBuf.setLength(0)
            traceT0 = now
            return
        }
        val n = when (state) { ST_SHEET -> "باب" ; ST_RESULT -> "نتيجة"; ST_DOORS -> "أبواب"; ST_HOME -> "بيت"; else -> "؟" }
        if (traceBuf.length < 200) traceBuf.append(' ').append(n).append('+').append(now - traceT0)
    }

    private fun classify(items: List<Item>, all: String): Int = when {
        items.any(::isCheckBtn) -> ST_QUESTION
        items.any(::isVerifyBtn) -> ST_KEYS
        all.contains("مفتاح جديد") -> ST_SUCCESS
        all.contains(sDialog) -> ST_SHEET
        all.contains(sPlayAgain) -> ST_RESULT
        all.contains(sDoors) -> ST_DOORS
        items.any { it.norm == sStart || it.norm == sStart2 || Matcher.dice(it.norm, sStart) >= 0.8 } -> ST_HOME
        else -> ST_UNKNOWN
    }

    // ------------------------------------------------------------------ main loop

    private var gmsSince = 0L

    private fun step() {
        if (!store.running) {
            resetTransient()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (categorySession != store.startedAt) {
            categorySession = store.startedAt
            useMadinah = false
            playedMadinah = false
            openingCategory = ""
            switchToMadinah = false
        }
        if (now < nextAt) return
        lastStepAt = now

        if (pending == null && store.count >= store.limit) {
            stop("اكتمل الحد اللي حددته: ${store.count} سؤال", done = true)
            return
        }

        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: ""
        if (pkg == "com.google.android.gms") {
            // Play Services windows (account/safety prompts) usually vanish on their own: wait before stopping.
            if (gmsSince == 0L) gmsSince = now
            if (now - gmsSince > 25000) {
                gmsSince = 0L
                stop("ظهرت نافذة صلاحيات أو نظام ($pkg)")
            }
            return
        }
        gmsSince = 0L
        if (systemGuardPkgs.any { pkg.contains(it) }) {
            stop("ظهرت نافذة صلاحيات أو نظام ($pkg)")
            return
        }
        val allowed = store.pkg
        val inApp = if (allowed.isNotEmpty()) {
            pkg == allowed
        } else {
            pkg.contains("nusuk", true)
        }
        if (!inApp) {
            // Transient system windows (notification shade, keyboard, system dialogs) do not count as leaving.
            val transient = pkg.isEmpty() || pkg.contains("systemui") || pkg.contains("inputmethod") ||
                pkg.contains("keyboard") || pkg.contains("permissioncontroller") || pkg.contains("packageinstaller")
            if (transient) return
            if (offSince == 0L) offSince = now
            if (now - offSince > 3000) stop("خرجت من تطبيق نسك")
            return
        }
        offSince = 0L

        val items = ArrayList<Item>()
        val tScan0 = SystemClock.uptimeMillis()
        collect(root, items, 0)
        val scn = SystemClock.uptimeMillis() - tScan0
        scanMs = if (scanMs == 0L) scn else (scanMs * 3 + scn) / 4
        val all = items.joinToString(" | ") { it.norm }
        curRoot = root
        val state = classify(items, all)
        traceState(state, now)
        curState = state
        val nusukError = all.contains(sErrSheet) || all.contains(Matcher.norm("something went wrong")) ||
            all.contains(Matcher.norm("an error occurred"))
        if (switchToMadinah) {
            if (now - switchAt > 30000L) {
                stop("ماقدرتش أرجع لقائمة الأبواب بأمان؛ وقفت من غير فتح باب تاني", items, bringApp = false)
                return
            }
            if (nusukError) {
                if (!switchClosed) {
                    val close = items.firstOrNull { it.norm == sClose }
                    if (close != null) {
                        switchClosed = true
                        clickNode(close.node)
                        nextAt = now + 2000L
                    }
                }
                return
            }
            if (state == ST_QUESTION || state == ST_RESULT) {
                stop("ظهر سؤال أو نتيجة بعد خطأ السيرة؛ وقفت عشان ما أسيبش محاولة مفتوحة", items, bringApp = false)
                return
            }
            if (state == ST_DOORS || state == ST_HOME) {
                switchToMadinah = false
                nextAt = now + 1500L
                return
            }
            if (!switchBack) {
                switchBack = true
                performGlobalAction(GLOBAL_ACTION_BACK)
                nextAt = now + 2000L
            }
            return
        }
        // Only a tracked failure while opening Seerah permits the one-way category fallback.
        if (nusukError) {
            if (!useMadinah && openingCategory == "seerah" && pending == null && state != ST_QUESTION && state != ST_RESULT) {
                Diagnostics.screen(dump(items))
                Diagnostics.w("CATEGORY_FALLBACK", "Seerah opening failed count=${store.count} keys=${keyCount(items)}")
                store.dump = dump(items)
                store.append("⚠️ فشل فتح السيرة؛ هحوّل للمدينة المنورة والمسجد النبوي مرة واحدة. العداد ${store.count}/${lim()} والمفاتيح ${keyCount(items) ?: -1}")
                useMadinah = true
                openingCategory = ""
                switchToMadinah = true
                doorStage = 0
                switchAt = now
                switchClosed = false
                switchBack = false
                tapWatch = null
                unknownSince = 0L
                smartCount.clear()
                recoverCount.clear()
                nextAt = now + 1000L
                return
            }
            val stage = when (state) {
                ST_QUESTION -> "question"
                ST_SHEET -> "open-door-confirmation"
                ST_DOORS -> "doors"
                ST_RESULT -> "result"
                ST_HOME -> "home"
                ST_KEYS -> "keys"
                ST_SUCCESS -> "key-success"
                else -> "loading-or-unknown"
            }
            val requested = when {
                pending?.confirmed == true -> "answer-submitted"
                pending != null -> "answer-selected"
                tapWatch != null -> "navigation-requested"
                else -> "none"
            }
            Diagnostics.e("NUSUK_ERROR", "stage=$stage pending=$requested count=${store.count} keys=${keyCount(items)}")
            store.append("⚠️ خطأ من نسك — المرحلة: $stage | الطلب: $requested | العداد: ${store.count}/${lim()} | المفاتيح: ${keyCount(items) ?: -1}")
            stop("نسك عرض رسالة خطأ؛ وقفت لحماية المفاتيح من إعادة المحاولة. اقفل الرسالة يدويًا لما تراجعها", items, bringApp = false)
            return
        }
        if (state == ST_QUESTION || state == ST_RESULT) { openingCategory = ""; doorStage = 0; if (useMadinah) playedMadinah = true }
        if (openingCategory.isNotEmpty() && state == ST_UNKNOWN) {
            if (now - lastDoorAt > 20000L) stop("تحميل القسم لم يكتمل؛ وقفت من غير تكرار فتح الباب", items, bringApp = false)
            return
        }
        watchTransition(state, now)
        run {
            // Double-tap protection by state: after a navigation tap, do nothing while the same screen is still showing.
            val w2 = tapWatch
            if (w2 != null && w2.from == state && state != ST_UNKNOWN) {
                if (now - w2.at < maxOf(w2.wait * 3 / 2, 900L)) return
                tapWatch = null
            }
        }
        if (state != ST_UNKNOWN) { navTaps = 0; backs = 0 }
        if (dismissSheets(items, all, now)) return

        if (store.autoKeys && !refill && state == ST_DOORS) {
            val k = keyCount(items)
            if (!visitedKeys) startRefill("فحص المفاتيح بعد بدء التحدي")
            else if (k != null && k < 1) startRefill("المفاتيح خلصت")
        }
        if (refill && state != ST_QUESTION) {
            if (stepRefill(items, all, now, state)) return
        }

        when (state) {
            ST_QUESTION -> {
                unknownSince = 0L
                onQuestion(items, items.first(::isCheckBtn), now)
            }
            ST_SHEET -> {
                unknownSince = 0L
                if (guard(all, items)) return
                if (doorStage >= 2) {
                    if (now - lastDoorAt > 20000L) stop("فتح الباب لسه ما اكتملش؛ وقفت من غير إعادة ضغط", items, bringApp = false)
                    return
                }
                val b = findLabel(items, sOpenDoor)
                if (b == null) {
                    unknown(items)
                } else {
                    doorStage = 2
                    lastDoorAt = now
                    clickNav(b, 2200, ST_QUESTION)
                }
            }
            ST_RESULT -> {
                unknownSince = 0L
                if (guard(all, items)) return
                onResult(all, items, now)
            }
            ST_DOORS -> {
                if (openingCategory.isNotEmpty()) {
                    if (now - lastDoorAt > 20000L) stop("فتح القسم لسه ما اكتملش؛ وقفت من غير إعادة ضغط", items, bringApp = false)
                    return
                }
                doorStage = 0
                unknownSince = 0L
                if (guard(all, items)) return
                // Seerah is the main category: after a Madinah round that was played because Seerah failed, try Seerah again.
                if (useMadinah && playedMadinah && store.seerahFirst && !switchToMadinah) {
                    useMadinah = false
                    playedMadinah = false
                    store.append("↩️ رجعت أجرّب السيرة تاني بعد دور المدينة")
                }
                val b = items.firstOrNull {
                    if (useMadinah) it.norm.contains(Matcher.norm("المدينة المنورة")) || it.norm.contains(Matcher.norm("المسجد النبوي"))
                    else it.norm.contains("سيره")
                }
                if (b == null) {
                    unknown(items)
                } else {
                    doorStage = 1
                    lastDoorAt = now
                    openingCategory = if (useMadinah) "madinah" else "seerah"
                    clickNav(b, 1800, ST_SHEET, ST_QUESTION)
                }
            }
            ST_HOME -> {
                unknownSince = 0L
                val b = findLabel(items, sStart, sStart2)
                if (b == null) {
                    unknown(items)
                } else {
                    clickNav(b, 2200, ST_DOORS, ST_SHEET)
                }
            }
            else -> {
                if (guard(all, items)) return
                unknown(items)
            }
        }
    }

    // ------------------------------------------------------------------ adaptive timing + tap retry

    /** Learns how long transitions really take, and forgets taps that led somewhere known. */
    private fun watchTransition(state: Int, now: Long) {
        val w = tapWatch ?: return
        if (state == ST_UNKNOWN) return
        if (state in w.expect) {
            val dt = now - w.at
            if (dt >= 100 && w.wait > 0) {
                val ratio = (dt.toDouble() / w.wait).coerceIn(0.2, 4.0)
                latEma = if (latSamples == 0) ratio else 0.65 * latEma + 0.35 * ratio
                latSamples++
            }
        }
        // Reached a different known screen: this tap is done. Still on the same screen: keep watching (step() holds off a second tap).
        if (state != w.from) tapWatch = null
    }

    /** Navigation tap we can retry and time. Never used for answer options or the check button. */
    private fun clickNav(it: Item, waitMs: Long, vararg expect: Int) {
        val now = SystemClock.uptimeMillis()
        if (openingCategory.isNotEmpty()) {
            tapWatch = null
            // The guards in step() (openingCategory / doorStage) already stop a second tap, so there is no
            // need to sit idle for 4 s: re-read the screen quickly and tap the next button as soon as it shows.
            if (clickNode(it.node)) nextAt = now + d(600).coerceAtLeast(100L)
            else stop("ماقدرتش أضغط فتح الباب بأمان")
            return
        }
        clickNode(it.node)
        tapWatch = TapWatch(it.rect.exactCenterX(), it.rect.exactCenterY(), now, d(waitMs), 1, expect.toSet(), curState)
        nextAt = now + d(waitMs).coerceAtLeast(100L)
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
                    nextAt = now + d(1500).coerceAtLeast(100L)
                } else if (now - p.selectedAt > d(3500)) {
                    if (!p.reselected) {
                        // The check button never enabled: the first tap probably missed. Select again.
                        p.reselected = true
                        val opt = if (p.optNorm.isNotEmpty()) items.firstOrNull { it.norm == p.optNorm } else null
                        if (opt != null) {
                            clickNode(opt.node)
                            store.append("🔁 اعدت اختيار الإجابة — زر التحقق ما اتفعلش")
                        }
                        p.selectedAt = now
                    } else if (now - p.selectedAt > d(6000)) {
                        stop("زر \"تحقق من إجابتك\" ما اشتغلش بعد اختيار الإجابة", items)
                    }
                }
            } else if (now - p.confirmAt > 15000 * latFactor().coerceAtLeast(1.0)) {
                stop("ما ظهرتش نتيجة بعد التأكيد", items)
            }
            return
        }

        val parsed = parseQuestion(items)
        if (parsed == null) {
            unknown(items, true)
            return
        }
        val (q, opts) = parsed
        val key = q.norm + "|" + opts.joinToString("|") { it.norm }
        if (key != lastKey) {
            lastKey = key
            stable = 1
            stableAt = now
            if (qSeenAt > 0L) lastQTotal = now - qSeenAt
            qSeenAt = now
            return
        }
        // Same text on screen for a short moment = the card finished rendering.
        if (now - stableAt < d(350).coerceAtLeast(60L)) return

        val b = getBank(useMadinah) ?: run { nextAt = now + 300L; return }
        val tDecide0 = SystemClock.uptimeMillis()
        val d0 = b.decide(q.text, opts.map { it.text }, store.learned(), store.guess && !useMadinah)
        val decideMs = SystemClock.uptimeMillis() - tDecide0
        android.util.Log.i("Perf", "decide in ${decideMs}ms bank=${b.size} madinah=$useMadinah (question stable for ${now - stableAt}ms)")
        try { Diagnostics.i("PERF", "decide in ${decideMs}ms") } catch (_: Exception) {}
        try { store.perf = "⏱ قراءة الشاشة ${scanMs}ms · قرار ${decideMs}ms · مكتبة ${b.size} (تحميل ${loadMs}ms) · بطء x" + latFactor().toString().take(3) + " · سؤال كامل ${lastQTotal}ms · لحد الضغط ${now - qSeenAt}ms · مراحل:" + lastTrace } catch (_: Exception) {}
        when (val d = d0) {
            is Decision.Unsure -> {
                // Not in the library: look it up online (Arabic Wikipedia) before giving up.
                if (store.web && !useMadinah && !d.why.startsWith("المكتبة")) {
                    val texts = opts.map { it.text }
                    if (webKey != key) {
                        webKey = key
                        webDone = false
                        webScores = null
                        webStart = now
                        store.status = "بيدوّر على الإجابة في النت..."
                        val k = key
                        val qt = q.text
                        val gKey = store.geminiKey
                        val gModel = store.geminiModel
                        Thread {
                            // Google Gemini first (if a key was entered), then Wikipedia as a fallback.
                            val sc = (if (gKey.isNotEmpty()) GeminiSearch.ask(gKey, gModel, qt, texts) else null)
                                ?: WebSearch.scoreOptions(qt, texts)
                            h.post {
                                if (webKey == k) {
                                    webScores = sc
                                    webDone = true
                                }
                            }
                        }.start()
                        return
                    }
                    if (!webDone) {
                        if (now - webStart < 16000 * latFactor().coerceAtLeast(1.0)) return
                        webDone = true
                    }
                    val sc = webScores
                    if (sc != null && sc.isNotEmpty()) {
                        var top = 0
                        for (i in sc.indices) if (sc[i] > sc[top]) top = i
                        var second = 0.0
                        for (i in sc.indices) if (i != top && sc[i] > second) second = sc[i]
                        if (sc[top] >= 0.5 && (sc[top] - second >= 0.25 || (store.guess && sc[top] > second))) {
                            val chosen = opts[top]
                            webKey = ""
                            store.status = "شغال..."
                            clickNode(chosen.node)
                            val np = Pending(q.text, chosen.text + " (بحث في النت)")
                            np.web = true
                            np.raw = chosen.text
                            np.optNorm = chosen.norm
                            np.selectedAt = now
                            pending = np
                            nextAt = now + d(900).coerceAtLeast(80L)
                            return
                        }
                    }
                    webKey = ""
                }
                run {
                    // Never leave a question unanswered (Fares's order: no stopping on a question, even with the guess setting off): take the nearest library candidate, and say so clearly in the log.
                    val be0 = try { b.bestEffort(q.text, opts.map { it.text }) } catch (_: Throwable) { null }
                    // No candidate at all: a random option.
                    val be = be0 ?: BestEffort((Math.random() * opts.size).toInt().coerceIn(0, opts.size - 1), -1, 0.0, 0.0, "-", "-")
                    if (be != null) {
                        val chosen = opts[be.index.coerceIn(0, opts.size - 1)]
                        try {
                            Diagnostics.w(if (be0 == null) "RANDOM_PICK" else "LOW_CONF_PICK", "q=" + q.text + " | picked=" + chosen.text + " | cand#" + be.entryId + " q=" + be.candQ + " a=" + be.candA +
                                " | qScore=" + String.format("%.2f", be.qScore) + " optScore=" + String.format("%.2f", be.optScore) + " | why=" + d.why)
                        } catch (_: Exception) {}
                        store.append("⚠️ تخمين تحت الحد: ${q.text.take(60)} ← ${chosen.text.take(30)} (أقرب سؤال #${be.entryId} سكور ${String.format("%.2f", be.qScore)})")
                        clickNode(chosen.node)
                        val np = Pending(q.text, chosen.text + " (تخمين تحت الحد)")
                        np.raw = chosen.text
                        np.optNorm = chosen.norm
                        np.selectedAt = now
                        pending = np
                        nextAt = now + d(900).coerceAtLeast(80L)
                        return
                    }
                }
                store.append(
                    "✋ وقفت عند: ${q.text}\n   السبب: ${d.why}\n   الخيارات: " +
                        opts.joinToString(" | ") { it.text } +
                        (if (d.sugs.isNotEmpty()) "\n   أقرب أسئلة في المكتبة: " + d.sugs.joinToString(" · ") else "")
                )
                store.unsure = store.unsure + 1
                store.lastNote = "؟ وقفت: مش متأكد"
                store.unsureQ = q.text
                store.unsureOpts = opts.joinToString("\u0001") { it.text }
                stop("مش متأكد من الإجابة — ${d.why}", items)
            }
            is Decision.Pick -> {
                val chosen = opts[d.index]
                clickNode(chosen.node)
                val mark = if (d.guessed) " (تخمين)" else if (d.lowConf) " (تأكد)" else ""
                val np = Pending(q.text, chosen.text + mark)
                np.raw = chosen.text
                np.optNorm = chosen.norm
                np.selectedAt = now
                pending = np
                nextAt = now + d(900).coerceAtLeast(80L)
            }
        }
    }

    private fun onResult(all: String, items: List<Item>, now: Long) {
        val p0 = pending
        if (p0 != null && !p0.confirmed) { pending = null; lastKey = ""; stable = 0 }
        val p = pending
        if (p != null && p.confirmed) {
            if (all.contains(sCorrect)) {
                store.count = store.count + 1
                store.lastNote = "✓ " + p.ans.take(22)
                showPill("✓ صحيحة · ${store.count}/${lim()}", PILL_OK)
                try { Notifier.update(this, true) } catch (_: Exception) {}
                store.wrongStreak = 0
                store.append("${store.count}) ${p.q}\n   الإجابة: ${p.ans} ✓")
                // An answer found online and confirmed correct is remembered for next time.
                if (p.web && p.raw.isNotEmpty()) store.learn(p.q, p.raw)
                pending = null
                lastKey = ""
                stable = 0
            } else {
                store.append("✗ ${p.q}\n   اخترت: ${p.ans} — النتيجة مش \"إجابتك صحيحة\"")
                // Nusuk often shows the right answer on the result screen: read it and learn it.
                val shown = readCorrectAnswer(items)
                if (shown != null) {
                    store.learn(p.q, shown)
                    store.append("📚 حفظت الإجابة الصحيحة من الشاشة: $shown")
                }
                pending = null
                lastKey = ""
                stable = 0
                store.wrongStreak = store.wrongStreak + 1
                store.wrong = store.wrong + 1
                store.lastNote = "✗ نتيجة مخالفة"
                showPill("✗ النتيجة مش صحيحة", PILL_BAD)
                try { Notifier.update(this, true) } catch (_: Exception) {}
                // Keep going after a wrong guess, but stop if it keeps happening.
                if (store.wrongStreak >= 3) {
                    // Fares's order: never stop because of wrong answers. Warning line only.
                    try { Diagnostics.w("WRONG_STREAK", "${store.wrongStreak} wrong answers in a row, last: ${p.q.take(80)}") } catch (_: Exception) {}
                    store.append("⚠️ ${store.wrongStreak} إجابات غلط ورا بعض (كمّلت)")
                }
            }
        }
        if (store.count >= store.limit) {
            stop("اكتمل الحد اللي حددته: ${store.count} سؤال", done = true)
            return
        }
        val again = items.firstOrNull { it.norm.contains(sPlayAgain) || Matcher.dice(it.norm, sPlayAgain) >= 0.8 }
        if (again == null) {
            unknown(items)
            return
        }
        clickNav(again, 2200, ST_DOORS, ST_SHEET, ST_HOME)
    }

    /** Reads "الإجابة الصحيحة: …" off the result screen (same line, or the text right under the label). */
    private fun readCorrectAnswer(items: List<Item>): String? {
        val lab = items.firstOrNull { it.norm.contains("الاجابه الصحيحه") } ?: return null
        var ans = lab.text.substringAfterLast(':').substringAfterLast('：').trim()
        if (Matcher.norm(ans).length < 2 || Matcher.norm(ans) == Matcher.norm(lab.text)) {
            val below = items.filter {
                it !== lab && it.norm.isNotEmpty() && it.rect.top >= lab.rect.bottom - dp(4)
            }.minByOrNull { it.rect.top }
            if (below != null) ans = below.text.trim()
        }
        return if (Matcher.norm(ans).length >= 2 && ans.length <= 80) ans else null
    }

    /**
     * Question = top-most text on the card; options = the texts under it.
     * Screen headers (title / progress) above the question are dropped, and a question that
     * wraps into two text lines is merged back into one.
     */
    private fun parseQuestion(items: List<Item>): Pair<Item, List<Item>>? {
        val screenH = resources.displayMetrics.heightPixels
        val cand = items.filter {
            it.norm.isNotEmpty() &&
                !it.norm.matches(Regex("[\\d٠-٩\\s/:.\\-]+")) &&
                !isCheckBtn(it) &&
                !it.norm.contains(sHint) &&
                it.rect.height() < screenH * 0.4
        }.sortedBy { it.rect.top }
        if (cand.size < 3) return null

        // Drop header lines above the question (e.g. "تحدي السيرة", "سؤال 3", "نقاطك").
        val headerWords = listOf("تحدي", "السيره النبويه", "سؤال", "نقاط", "مرحله").map { Matcher.norm(it) }
        var list = cand.dropWhile { c -> c.norm.length <= 40 && headerWords.any { w -> c.norm.contains(w) } }
        if (list.size < 3) list = cand

        // Merge wrapped question lines: a line that sits almost directly under the previous one
        // belongs to the question, not to the options (options have visible gaps between them).
        var q = list[0]
        var bottom = q.rect.bottom
        var rest = list.drop(1)
        while (rest.size > 2) {
            val nxt = rest[0]
            val gap = nxt.rect.top - bottom
            if (gap < -dp(4) || gap > dp(6)) break
            val r = Rect(q.rect)
            r.bottom = nxt.rect.bottom
            q = Item(q.text + " " + nxt.text, q.norm + " " + nxt.norm, r, q.node, q.cls, q.clickable)
            bottom = nxt.rect.bottom
            rest = rest.drop(1)
        }
        val opts = rest.filter { it.rect.top >= bottom - dp(6) }
        if (opts.size < 2 || opts.size > 6) return parseByClickable(cand)
        return Pair(q, opts)
    }

    /** Fallback when the geometry guess fails: options = the clickable rows, question = the text lines just above them. */
    private fun parseByClickable(cand: List<Item>): Pair<Item, List<Item>>? {
        val clk = cand.filter { it.clickable }
        if (clk.size < 2 || clk.size > 6) return null
        val firstTop = clk.minOf { it.rect.top }
        val above = cand.filter { !it.clickable && it.rect.bottom <= firstTop + dp(6) && it.norm.length > 6 }
        if (above.isEmpty()) return null
        val qs = above.sortedBy { it.rect.top }.takeLast(3)
        var q = qs[0]
        for (x in qs.drop(1)) {
            val r = Rect(q.rect)
            r.bottom = x.rect.bottom
            q = Item(q.text + " " + x.text, q.norm + " " + x.norm, r, q.node, q.cls, q.clickable)
        }
        return Pair(q, clk.sortedBy { it.rect.top })
    }

    // ------------------------------------------------------------------ safety

    /** True while a sensitive phrase is on screen. Stops only if it stays for 1.5 s (not a flicker). */
    private fun guard(all: String, items: List<Item>): Boolean {
        val g = guardWords.firstOrNull { it.isNotEmpty() && all.contains(it) }
        if (g == null) {
            guardSince = 0L
            return false
        }
        if (store.autoKeys && !refill && refillTries < 3 && g in outOfKeys) {
            startRefill("ظهرت رسالة نفاد المفاتيح")
            return true
        }
        val now = SystemClock.uptimeMillis()
        if (guardSince == 0L) guardSince = now
        if (now - guardSince >= 1500) {
            val where = items.firstOrNull { it.norm.contains(g) }?.text?.take(60) ?: ""
            stop("ظهرت شاشة فيها \"$g\" ($where) — وقفت", items)
        }
        return true
    }

    /** Current key balance: a bare number in the top third of the screen. */
    private var lastKeyPick = -2

    private fun keyCount(items: List<Item>): Int? {
        val topLimit = (resources.displayMetrics.heightPixels * 0.35).toInt()
        val nearWord = Matcher.norm("مفاتيح")
        val nearWord2 = Matcher.norm("مفتاح")
        val cands = ArrayList<Pair<Item, Int>>()
        for (it in items) {
            val t = it.text.map { c -> if (c in '٠'..'٩') '0' + (c - '٠') else c }.joinToString("")
            if (it.rect.top < topLimit && Regex("^\\d{1,6}$").matches(t)) cands.add(it to t.toInt())
        }
        if (cands.isEmpty()) return null
        val h2 = resources.displayMetrics.heightPixels * 0.15
        // Prefer a number that sits next to the word "keys" (a score or timer higher on screen is not the balance).
        val near = cands.filter { (c, _) ->
            items.any { o -> o !== c && (o.norm.contains(nearWord) || o.norm.contains(nearWord2)) && Math.abs(o.rect.centerY() - c.rect.centerY()) < h2 }
        }
        val pick = (if (near.isNotEmpty()) near else cands).minByOrNull { it.first.rect.top }!!
        if (pick.second != lastKeyPick) {
            lastKeyPick = pick.second
            store.append("🔎 قريت عدد المفاتيح: ${pick.second}" + (if (near.isEmpty()) " (من غير كلمة مفاتيح جنبه)" else ""))
        }
        return pick.second
    }

    private fun startRefill(why: String) {
        refill = true
        visitedKeys = true
        tapWatch = null
        // Keys still needed = questions left to answer; keys already in the balance count toward it.
        totalRefills++
        if (totalRefills > 80) { refill = false; stop("جمع المفاتيح اتكرر أكتر من اللازم، وقفت عشان ما يلفش من غير فايدة"); return }
        refillGoal = if (store.auto) KEY_BATCH else (store.limit - store.count).coerceAtLeast(1)
        refillTries++
        refillStart = SystemClock.uptimeMillis()
        codeQueue = ArrayList()
        codesFetched = false
        curCode = null
        codeClicked = false
        codeCounted = false
        keysBefore = -1
        fails = 0
        gained = 0
        store.status = "بجمع مفاتيح ($why) لحد $refillGoal..."
        store.append("🔑 جمع مفاتيح: $why")
        val ctx = applicationContext
        val gen = ++refillGen
        Thread {
            val list = try { CodeApi.fetchFree(ctx) } catch (e: Exception) { ArrayList<String>() }
            h.post {
                if (gen != refillGen) return@post
                codeQueue = ArrayList(list)
                codesFetched = true
            }
        }.start()
    }

    private fun endRefill() {
        refill = false
        if (gained > 0) refillTries = 0
        curCode = null
        codeClicked = false
        nextAt = SystemClock.uptimeMillis() + d(1200)
    }

    private fun findEditable(n: AccessibilityNodeInfo?, depth: Int = 0): AccessibilityNodeInfo? {
        if (n == null || depth > 40) return null
        if (n.isEditable) return n
        for (i in 0 until n.childCount) {
            val r = findEditable(n.getChild(i), depth + 1)
            if (r != null) return r
        }
        return null
    }

    private fun typeInto(n: AccessibilityNodeInfo, text: String): Boolean {
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = android.os.Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Returns true when this tick was used by the key-collection flow. */
    private fun stepRefill(items: List<Item>, all: String, now: Long, state: Int): Boolean {
        val timeLimit = ((90000L + refillGoal * 15000L) * latFactor().coerceAtLeast(1.0)).toLong()
        if (now - refillStart > timeLimit) {
            refill = false
            stop("جمع المفاتيح خد وقت طويل", items)
            return true
        }
        val k = keyCount(items)
        val goal = refillGoal
        val verify = items.firstOrNull(::isVerifyBtn)

        // Success screen after a code was accepted.
        if (state == ST_SUCCESS) {
            if (!codeCounted) {
                codeCounted = true
                fails = 0
                gained++
                val c = curCode
                store.append("🔑 مفتاح جديد من $c (عندك ${k ?: "?"})")
                store.keysUsed = store.keysUsed + 1
                if (k != null) store.keyBalance = k
                if (c != null) {
                    val ctx = applicationContext
                    Thread { try { CodeApi.countUse(ctx, c) } catch (_: Exception) {} }.start()
                }
                curCode = null
                codeClicked = false
            }
            if ((k != null && k >= goal) || (codesFetched && codeQueue.isEmpty())) {
                endRefill() // normal flow clicks "العب مرة أخرى"
                return false
            }
            val more = items.firstOrNull { it.norm.contains("اضف") && it.norm.contains("رمز") }
            if (more == null) {
                unknown(items)
                return true
            }
            clickNode(more.node)
            nextAt = now + d(1200)
            return true
        }

        if (verify != null) {
            unknownSince = 0L
            if (curCode != null && codeClicked) {
                if (errWords.any { w -> all.contains(w) && !allBeforeClick.contains(w) }) codeClickAt = 0L
                // Success without a success screen: the key balance went up.
                val kNow = keyCount(items)
                if (kNow != null && keysBefore >= 0 && kNow > keysBefore) {
                    gained++
                    fails = 0
                    val c = curCode
                    store.append("🔑 مفتاح جديد من $c (بدون شاشة نجاح، العدد $kNow)")
                    store.keysUsed = store.keysUsed + 1
                    if (c != null) {
                        val ctx = applicationContext
                        Thread { try { CodeApi.countUse(ctx, c) } catch (_: Exception) {} }.start()
                    }
                    curCode = null
                    codeClicked = false
                    if (kNow >= goal) {
                        val tab = items.firstOrNull { it.norm == sPlayTab || it.norm == sPlayTab2 }
                        endRefill()
                        if (tab != null) clickNode(tab.node)
                    }
                    return true
                }
                // Slow networks get a longer wait before we call the code rejected.
                val waitMs = (5000 * latFactor()).toLong().coerceIn(2500, 15000)
                if (now - codeClickAt < waitMs) return true
                // No success screen: Nusuk did not accept this code.
                fails++
                store.append("✗ الكود ${curCode} ما اتقبلش")
                curCode = null
                codeClicked = false
                // Back off a little between failed codes.
                nextAt = now + d(800 + fails * 400L)
                if (fails >= 6) {
                    refill = false
                    if ((k ?: 0) >= 1) {
                        val tab = items.firstOrNull { it.norm == sPlayTab || it.norm == sPlayTab2 }
                        endRefill()
                        if (tab != null) clickNode(tab.node)
                    } else {
                        stop("كذا كود اترفض ورا بعض ومفيش مفاتيح", items)
                    }
                    return true
                }
                return true
            }
            if (k != null && k >= goal) {
                val tab = items.firstOrNull { it.norm == sPlayTab || it.norm == sPlayTab2 }
                endRefill()
                if (tab != null) clickNode(tab.node)
                return true
            }
            if (curCode == null) {
                if (!codesFetched) return true
                val next = if (codeQueue.isEmpty()) null else codeQueue.removeAt(0)
                if (next == null) {
                    refill = false
                    if ((k ?: 0) >= 1) {
                        val tab = items.firstOrNull { it.norm == sPlayTab || it.norm == sPlayTab2 }
                        endRefill()
                        if (tab != null) clickNode(tab.node)
                    } else {
                        stop("مفيش أكواد كفاية في التبادل دلوقتي", items)
                    }
                    return true
                }
                curCode = next
                codeClicked = false
                keysBefore = k ?: -1
                CodeApi.markTakenAsync(applicationContext, next)
            }
            val code = curCode ?: return true
            if (!codeClicked) {
                val ed = findEditable(curRoot)
                if (ed == null) {
                    refill = false
                    stop("مش لاقي خانة كتابة الكود في صفحة المفاتيح", items)
                    return true
                }
                typeInto(ed, code)
                if (verify.node.isEnabled) {
                    allBeforeClick = all
                    clickNode(verify.node)
                    codeClicked = true
                    codeCounted = false
                    codeClickAt = now
                    nextAt = now + d(900)
                } else {
                    nextAt = now + d(300)
                }
            }
            return true
        }

        // Anywhere else: go to the keys tab.
        val tab = items.firstOrNull { it.norm == sKeysTab || Matcher.dice(it.norm, sKeysTab) >= 0.8 }
        if (tab == null) {
            unknown(items)
            return true
        }
        unknownSince = 0L
        clickNode(tab.node)
        nextAt = now + d(1200)
        return true
    }

    // ---- blockers: sheets we know, then a general "read the screen, dismiss, go back to main" recovery ----
    private val sLocSheet = Matcher.norm("فعّل الموقع")
    private val sLater = Matcher.norm("لاحقاً")
    private val sErrSheet = Matcher.norm("حدث خطأ")
    private val sClose = Matcher.norm("إغلاق")
    private var sheetAt = 0L
    private var sheetTotal = 0
    private val dismissWords = listOf("إغلاق", "لاحقاً", "ليس الآن", "تخطي", "حسناً", "رفض", "تم", "أغلق", "لا شكراً", "إخفاء", "x", "×", "✕", "✖").map { Matcher.norm(it) }
    private val closeIconDesc = listOf("close", "dismiss", "إغلاق").map { Matcher.norm(it) }
    private var recoverAt = 0L
    private var recoverTotal = 0
    private val recoverCount = HashMap<String, Int>()
    private var navTaps = 0
    private var backs = 0

    private var sheetMissAt = 0L
    private val sLaterCore = Matcher.norm("لاحقا")

    /** Passive: only when one of the two known Nusuk bottom sheets is really on screen. Never taps "فعّل الموقع". */
    private fun dismissSheets(items: List<Item>, all: String, now: Long): Boolean {
        if (now - sheetAt < d(1300) || sheetTotal >= 60) return false
        val locSheet = all.contains(sLocSheet) || all.contains(Matcher.norm("الموقع"))
        val btn: Item? = when {
            locSheet -> items.firstOrNull {
                val n = it.norm
                n.isNotEmpty() && n.length <= sLaterCore.length + 4 && n.contains(sLaterCore) && badWords.none { w -> n.contains(w) }
            }
            else -> null
        }
        if (btn == null) {
            if (all.contains(Matcher.norm("يرجى تفعيل الوصول")) && now - sheetMissAt > 8000) {
                sheetMissAt = now
                store.append("⚠️ شفت نافذة الموقع ومالقيتش زر \"لاحقاً\" — النصوص: " + all.take(160))
            }
            return false
        }
        sheetAt = now
        sheetTotal++
        store.append("🧹 قفلت نافذة منبثقة: \"${btn.text.take(20)}\"")
        // Alternate: node click first, then a real tap on the text's centre if the sheet is still there next time.
        val viaNode = (sheetTotal % 2 == 1) && btn.clickable
        if (!(viaNode && btn.node.performAction(AccessibilityNodeInfo.ACTION_CLICK))) {
            tap(btn.rect.exactCenterX(), btn.rect.exactCenterY())
        }
        nextAt = now + d(900)
        return true
    }

    /**
     * Quiz elements not found for a few seconds: (1) dismiss a blocking popup with a dismiss-type button only,
     * (2) if on another Nusuk tab, tap the play tab, (3) as a last resort press Back (max 2). Everything is capped.
     */
    private fun recover(items: List<Item>, now: Long): Boolean {
        if (now - recoverAt < d(1800)) return true
        if (recoverTotal >= 30) return false
        // 1. dismiss-type button of a popup
        val dis = items.firstOrNull { x ->
            val n = x.norm
            n.isNotEmpty() && n.length <= 14 && (recoverCount[n] ?: 0) < 4 &&
                badWords.none { w -> n.contains(w) } && guardWords.none { w -> n.contains(w) } &&
                dismissWords.any { w -> w.isNotEmpty() && (n == w || (w.length >= 4 && n.startsWith(w) && n.length <= w.length + 4)) }
        } ?: items.firstOrNull { x ->
            x.clickable && x.norm.isNotEmpty() && x.norm.length <= 8 && (recoverCount[x.norm] ?: 0) < 4 &&
                closeIconDesc.any { w -> x.norm == w }
        }
        if (dis != null) {
            recoverCount[dis.norm] = (recoverCount[dis.norm] ?: 0) + 1
            recoverTotal++
            recoverAt = now
            store.append("🧹 الشاشة مش معروفة — قفلت \"${dis.text.take(20)}\"")
            clickNode(dis.node)
            nextAt = now + d(1200)
            return true
        }
        // 2. wrong tab: go back to the play tab (bottom bar only)
        val screenH = resources.displayMetrics.heightPixels
        val tab = items.firstOrNull { (it.norm == sPlayTab) && it.rect.centerY() > screenH * 0.78 }
        if (tab != null && navTaps < 4) {
            navTaps++
            recoverTotal++
            recoverAt = now
            store.append("↩️ مش في الشاشة الرئيسية — برجع لخانة \"${tab.text.take(12)}\"")
            clickNode(tab.node)
            nextAt = now + d(1800)
            return true
        }
        // 3. last resort: Back (may leave Nusuk; the leave-Nusuk stop then catches it)
        if (now - unknownSince > 9000 && backs < 2) {
            backs++
            recoverTotal++
            recoverAt = now
            store.append("↩️ برجع للخلف (${backs}/2)")
            performGlobalAction(GLOBAL_ACTION_BACK)
            nextAt = now + d(1800)
            return true
        }
        return false
    }

    // ---- smart fallback: read the screen and tap a button whose meaning moves the flow forward ----
    private val goodWords = listOf(
        "ابدأ التحدي", "بدء التحدي", "افتح الباب", "العب مرة", "متابعة", "التالي", "حسنا", "موافق", "فهمت", "تم", "ابدأ", "العب"
    ).map { Matcher.norm(it) }
    private val badWords = listOf(
        "شراء", "اشتر", "الدفع", "دفع", "بطاقة", "تسجيل", "حذف", "خروج", "الغاء", "إلغاء", "كلمة", "اشتراك", "حساب", "مشاركة", "شارك"
    ).map { Matcher.norm(it) }
    private val systemGuardPkgs = listOf(
        "permissioncontroller", "packageinstaller", "com.lbe.security", "com.miui.securitycenter",
        "com.coloros.safecenter", "com.oplus.securitypermission", "com.iqoo.secure",
        "com.vivo.permissionmanager", "com.huawei.systemmanager"
    )
    private val errWords = listOf("غير صالح", "غير صحيح", "منتهي", "مستخدم", "خطأ", "غير موجود", "حاول مرة", "رمز غير").map { Matcher.norm(it) }
    private val smartCount = HashMap<String, Int>()
    private var smartTotal = 0
    private var smartAt = 0L

    private fun smartTap(items: List<Item>): Boolean {
        val now = SystemClock.uptimeMillis()
        if (smartTotal >= 8) return false
        if (now - smartAt < d(1500)) return true
        for (g in goodWords) {
            val it = items.firstOrNull { x ->
                x.norm.length <= 30 &&
                    (x.norm == g || x.norm.startsWith(g) || Matcher.dice(x.norm, g) >= 0.82) &&
                    badWords.none { w -> x.norm.contains(w) } && (smartCount[x.norm] ?: 0) < 2
            } ?: continue
            smartCount[it.norm] = (smartCount[it.norm] ?: 0) + 1
            smartTotal++
            smartAt = now
            store.append("👆 ضغطت \"${it.text.take(30)}\" (قراءة الشاشة)")
            clickNode(it.node)
            unknownSince = 0L
            nextAt = now + d(1500)
            return true
        }
        return false
    }

    private fun unknown(items: List<Item>, questionScreen: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        if (unknownSince == 0L) {
            unknownSince = now
            try {
                if (questionScreen && store.running) {
                    // Real failure: the check button is on screen but no question + options could be read. Full dump, no cut.
                    Diagnostics.w("PARSE_FAIL", "items=" + items.size + " :: " + items.joinToString(" || ") {
                        "[" + it.text + " | " + it.cls + " | click=" + it.clickable + " | " + it.rect.flattenToString() + "]"
                    })
                } else {
                    Diagnostics.i("SCREEN_OTHER", "not a question screen: " + items.joinToString(" | ") { it.text.take(30) }.take(160))
                }
            } catch (_: Exception) {}
        }
        // A navigation tap that led nowhere gets retried at the same coordinates before anything else.
        val w = tapWatch
        if (w != null && now - w.at > w.wait + w.wait / 2) {
            if (w.tries < 3) {
                w.tries++
                w.at = now
                store.append("🔁 الشاشة ما اتغيرتش — بعيد الضغطة (${w.tries}/3)")
                tap(w.x, w.y)
                nextAt = now + d(1200)
                return
            }
            tapWatch = null
        }
        if (now - unknownSince > 6000) {
            val latin = items.count { x -> x.text.any { c -> c in 'A'..'Z' || c in 'a'..'z' } && x.text.none { c -> c in '؀'..'ۿ' } }
            val arabic = items.count { x -> x.text.any { c -> c in '؀'..'ۿ' } }
            if (latin > 5 && arabic < 2) {
                stop("شاشة نسك باللغة الإنجليزية. غيّر لغة تطبيق نسك للعربية وابدأ تاني", items)
                return
            }
        }
        if (now - unknownSince > 2500 && recover(items, now)) return
        if (now - unknownSince > 4000 && smartTap(items)) return
        if (now - unknownSince > 22000) {
            stop("شاشة مش معروفة في نسك (اتسجلت تفاصيلها تحت)", items)
        }
    }

    private fun stop(reason: String, items: List<Item>? = null, done: Boolean = false, bringApp: Boolean = true) {
        store.running = false
        store.endedAt = System.currentTimeMillis()
        store.status = (if (done) "اكتمل: " else "توقف: ") + reason
        store.finishSession()
        store.lastNote = reason.take(40)
        if (items != null) store.dump = dump(items)
        try {
            Diagnostics.e("STOP", "reason=$reason count=${store.count} limit=${store.limit}")
            if (items != null) Diagnostics.screen(dump(items))
        } catch (_: Exception) {}
        resetTransient()
        Toast.makeText(this, store.status, Toast.LENGTH_LONG).show()
        try { removePill(); showPill(store.status, if (done) PILL_OK else PILL_WARN); Notifier.update(this, true) } catch (_: Exception) {}
        if (bringApp) try {
            val i = Intent(this, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(i)
        } catch (_: Exception) {
        }
    }

    private fun resetTransient() {
        webKey = ""
        guardSince = 0L
        pending = null
        lastKey = ""
        stable = 0
        unknownSince = 0L
        offSince = 0L
        nextAt = 0L
        refill = false
        refillTries = 0
        totalRefills = 0
        visitedKeys = false
        tapWatch = null
        openingCategory = ""
        switchToMadinah = false
        doorStage = 0
        latEma = 1.0
        latSamples = 0
        smartCount.clear()
        smartTotal = 0
        recoverCount.clear()
        recoverTotal = 0
        sheetTotal = 0
        navTaps = 0
        backs = 0
    }

    private fun dump(items: List<Item>): String =
        items.take(150).joinToString("\n") {
            "${it.cls} | ${it.text.take(80)} | ${it.rect.flattenToString()} | click=${it.clickable}"
        }


    // ------------------------------------------------------------------ floating bubble

    private var bubble: TextView? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var lastAppPkg = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()

    /** Show the bubble only while Nusuk is on screen. */
    private fun evalPackage(pkg: String) {
        if (pkg.isEmpty() || pkg == packageName) return
        if (pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        val target = store.pkg
        val isNusuk = if (target.isNotEmpty()) pkg == target else pkg.contains("nusuk", true)
        if (isNusuk) lastAppPkg = pkg
        setBubbleVisible(isNusuk)
    }

    private fun setBubbleVisible(show: Boolean) {
        val want = show && store.bubble && !store.appVisible
        if (want && bubble == null) addBubble()
        else if (!want && bubble != null) removeBubble()
        if (want) updateBubble()
    }

    private var lastPoll = 0L

    /**
     * Runs every tick. Also polls the foreground app every ~0.4 s, because leaving Nusuk
     * (Home, Recents, another app) does not always send a window event we can rely on.
     */
    private fun bubbleTick() {
        val now = SystemClock.uptimeMillis()
        if (now - lastPoll >= 400) {
            lastPoll = now
            val pkg = rootInActiveWindow?.packageName?.toString() ?: ""
            if (pkg.isNotEmpty() && !pkg.contains("inputmethod") && !pkg.contains("keyboard")) {
                val target = store.pkg
                val isNusuk = pkg != packageName &&
                    (if (target.isNotEmpty()) pkg == target else pkg.contains("nusuk", true))
                if (isNusuk) lastAppPkg = pkg
                setBubbleVisible(pkg != packageName && isNusuk)
            }
        }
        if (bubble != null) {
            if (store.appVisible || !store.bubble) removeBubble() else updateBubble()
        }
    }

    private var bubbleTone = -1

    private fun bubbleBg(top: Int, bottom: Int): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(top, bottom))
        g.shape = GradientDrawable.OVAL
        g.setStroke(dp(2), 0xFFE3B754.toInt())
        return g
    }

    private fun addBubble() {
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val size = dp(66)
            val v = TextView(this)
            v.gravity = Gravity.CENTER
            v.setTextColor(Color.WHITE)
            v.textSize = 11f
            v.setTypeface(v.typeface, Typeface.BOLD)
            v.includeFontPadding = false
            v.background = bubbleBg(0xFF128A5E.toInt(), 0xFF06422D.toInt())
            v.elevation = dp(8).toFloat()

            val lp = WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            val dm = resources.displayMetrics
            lp.x = if (store.bubbleX >= 0) store.bubbleX else dm.widthPixels - size - dp(8)
            lp.y = if (store.bubbleY >= 0) store.bubbleY else dp(240)

            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            var downTime = 0L
            v.setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY
                        startX = lp.x; startY = lp.y
                        downTime = e.eventTime
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - downX).toInt()
                        val dy = (e.rawY - downY).toInt()
                        if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) moved = true
                        if (moved) {
                            lp.x = (startX + dx).coerceIn(0, dm.widthPixels - size)
                            lp.y = (startY + dy).coerceIn(0, dm.heightPixels - size)
                            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) {
                            store.bubbleX = lp.x
                            store.bubbleY = lp.y
                        } else if (e.eventTime - downTime > 600) {
                            try { Diagnostics.share(this@BotService, store) } catch (_: Exception) {}
                        } else {
                            onBubbleTap()
                        }
                        true
                    }
                    else -> false
                }
            }
            wm.addView(v, lp)
            bubble = v
            bubbleLp = lp
            updateBubble()
        } catch (_: Exception) {
            bubble = null
            bubbleLp = null
        }
    }

    private fun removeBubble() {
        val v = bubble ?: return
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v)
        } catch (_: Exception) {
        }
        bubble = null
        bubbleLp = null
    }

    private fun updateBubble() {
        val v = bubble ?: return
        val running = store.running
        val done = !running && store.status.startsWith("اكتمل")
        val searching = running && store.status.contains("بيدوّر")
        val text = when {
            running -> "■\n" + store.count + "/" + lim() + "\n✗" + store.wrong + " ؟" + store.unsure
            done -> "✓\n" + store.count + "/" + lim()
            else -> "▶\n" + store.count + "/" + lim()
        }
        if (v.text.toString() != text) v.text = text
        val tone = when {
            searching -> 0
            running -> 1
            done -> 2
            !running -> 3
            else -> 4
        }
        if (tone != bubbleTone) {
            bubbleTone = tone
            when (tone) {
                0 -> v.background = bubbleBg(0xFF3E8EED.toInt(), 0xFF1F5FBF.toInt())
                1 -> v.background = bubbleBg(0xFFE05252.toInt(), 0xFFB03030.toInt())
                2 -> v.background = bubbleBg(0xFF22B573.toInt(), 0xFF0E7A4C.toInt())
                3 -> v.background = bubbleBg(0xFFC28E10.toInt(), 0xFF8F6808.toInt())
                else -> v.background = bubbleBg(0xFF128A5E.toInt(), 0xFF06422D.toInt())
            }
        }
        v.alpha = if (running) 0.8f else 1f
    }

    /** Tap on the bubble: stop if running, otherwise resume a stopped run or start a fresh one. */
    private fun onBubbleTap() {
        if (store.running) {
            store.running = false
            store.endedAt = System.currentTimeMillis()
            store.status = "توقف: أوقفته بإيدك"
            resetTransient()
        } else {
            if (store.pkg.isEmpty() && lastAppPkg.isNotEmpty()) store.pkg = lastAppPkg
            val resume = store.count in 1 until store.limit && !store.status.startsWith("اكتمل")
            if (resume) {
                store.unsureQ = ""
                store.unsureOpts = ""
                store.status = "شغال..."
                store.endedAt = 0L
                store.running = true
            } else {
                store.begin()
            }
            resetTransient()
        }
        updateBubble()
        h.removeCallbacks(tick)
        h.post(tick)
    }

    /** While a gesture tap is sent, let touches pass through the bubble so it never blocks the bot. */
    private fun bubblePassThrough(on: Boolean) {
        val v = bubble ?: return
        val lp = bubbleLp ?: return
        val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        lp.flags = if (on) lp.flags or f else lp.flags and f.inv()
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).updateViewLayout(v, lp) } catch (_: Exception) {}
    }


    // ------------------------------------------------------------------ status pill

    private val PILL_OK = 0xFF1E9E6A.toInt()
    private val PILL_BAD = 0xFFD64545.toInt()
    private val PILL_WARN = 0xFFB07A0B.toInt()

    private var pill: TextView? = null

    private fun showPill(text: String, tone: Int) {
        if (!store.bubble || store.appVisible) return
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            removePill()
            val v = TextView(this)
            v.text = text
            v.setTextColor(Color.WHITE)
            v.textSize = 12.5f
            v.maxLines = 2
            v.maxWidth = dp(280)
            v.setPadding(dp(14), dp(8), dp(14), dp(8))
            val bg = GradientDrawable()
            bg.cornerRadius = dp(22).toFloat()
            bg.setColor(tone)
            v.background = bg
            v.elevation = dp(6).toFloat()
            v.alpha = 0f
            v.animate().alpha(1f).setDuration(180).start()
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            lp.y = dp(96)
            wm.addView(v, lp)
            pill = v
            h.postDelayed({ removePill() }, 2500)
        } catch (_: Exception) {
            pill = null
        }
    }

    private fun removePill() {
        val v = pill ?: return
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) } catch (_: Exception) {}
        pill = null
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

    private fun tap(x: Float, y: Float, retry: Boolean = true): Boolean {
        bubblePassThrough(true)
        h.postDelayed({ bubblePassThrough(false) }, 350)
        val path = Path()
        path.moveTo(x, y)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 90))
            .build()
        val cb = object : GestureResultCallback() {
            override fun onCancelled(gd: GestureDescription?) {
                if (retry) h.postDelayed({
                    try {
                        val pkg = rootInActiveWindow?.packageName?.toString() ?: ""
                        val allowed = if (store.pkg.isNotEmpty()) pkg == store.pkg else pkg.contains("nusuk", true)
                        if (store.running && allowed) tap(x, y, false)
                    } catch (_: Exception) {}
                }, 250)
            }
        }
        return dispatchGesture(g, cb, h)
    }
}

/** True while the accessibility service is actually connected (not just enabled in settings). */
object ServiceState {
    @Volatile var connected = false
}
