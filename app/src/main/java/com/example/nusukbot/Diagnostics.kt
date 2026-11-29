package com.example.nusukbot

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Diagnostics for بوت نسك: timestamped log, one-tap report, and the last screen snapshot.
 *
 * Zero new dependencies and zero new permissions. Works from API 24.
 *
 * Usage:
 *   Diagnostics.init(this)                      // once, in the service and in the activity
 *   Diagnostics.i("MATCH", "picked option 3")   // anywhere in the bot
 *   Diagnostics.screen(dump(items))             // in stop() / unknown()
 *   Diagnostics.share(this, store)              // one-tap report (share sheet)
 */
object Diagnostics {

    private const val MAX_LINES = 600
    private const val MAX_FILE_BYTES = 256L * 1024L

    private val buf = ArrayDeque<String>()
    private var file: File? = null
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val fileFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val nameFmt = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

    /** Last accessibility screen dump, kept so the report always shows what the bot saw. */
    @Volatile private var screenText: String = ""
    @Volatile private var screenAt: Long = 0L

    @Synchronized
    fun init(ctx: Context) {
        if (file != null) return
        val dir = File(ctx.filesDir, "diag")
        if (!dir.exists()) dir.mkdirs()
        file = File(dir, "session.log")
        i("APP", "diagnostics started, app ${appVersion(ctx)}")
    }

    // ------------------------------------------------------------------ logging

    @Synchronized
    fun log(level: String, tag: String, msg: String) {
        val line = "[${timeFmt.format(Date())}] $level/$tag $msg"
        buf.addLast(line)
        while (buf.size > MAX_LINES) buf.removeFirst()
        val f = file ?: return
        try {
            if (f.length() > MAX_FILE_BYTES) {
                val old = File(f.parentFile, "session.old.log")
                if (old.exists()) old.delete()
                f.renameTo(old)
                f.createNewFile()
            }
            f.appendText(line + "\n")
        } catch (_: Exception) {
        }
    }

    fun i(tag: String, msg: String) = log("I", tag, msg)
    fun w(tag: String, msg: String) = log("W", tag, msg)
    fun e(tag: String, msg: String) = log("E", tag, msg)

    /** Keeps the screen the bot was looking at when it got stuck. */
    fun screen(text: String) {
        screenText = text
        screenAt = System.currentTimeMillis()
        i("SCREEN", "snapshot kept, ${text.length} chars, ${text.lines().size} lines")
    }

    @Synchronized
    private fun recent(): List<String> = buf.toList()

    // ------------------------------------------------------------------ report

    fun report(ctx: Context, store: Store): String {
        val sb = StringBuilder()
        val now = Date()

        sb.appendLine("=== تشخيص بوت نسك ===")
        sb.appendLine("الوقت: ${fileFmt.format(now)}")
        sb.appendLine("الإصدار: ${appVersion(ctx)} | أندرويد ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} | لغة ${Locale.getDefault()} | RTL=${isRtl(ctx)}")
        sb.appendLine("الحالة: ${store.status}")
        sb.appendLine("العدّاد: ${store.count}/${store.limit} | مفاتيح: ${store.keyGoal} | تعلم: ${store.learnedCount}")
        sb.appendLine("إعدادات: سرعة=${store.speed} guess=${yn(store.guess)} web=${yn(store.web)} autoKeys=${yn(store.autoKeys)} bubble=${yn(store.bubble)}")
        sb.appendLine("التطبيق المستهدف: ${store.pkg.ifEmpty { "(غير محدد)" }}")
        sb.appendLine("آخر سؤال واقف عليه: ${store.unsureQ.ifEmpty { "-" }}")
        sb.appendLine()

        // quick glance: the last warnings and errors first, so nobody has to read 600 lines
        val lines = recent()
        val bad = lines.filter { it.contains(" W/") || it.contains(" E/") }.takeLast(6)
        sb.appendLine("--- آخر التحذيرات والأخطاء ---")
        if (bad.isEmpty()) sb.appendLine("(لا يوجد)") else bad.forEach { sb.appendLine(it) }
        sb.appendLine()

        sb.appendLine("--- السجل (${lines.size} سطرًا) ---")
        lines.forEach { sb.appendLine(it) }
        sb.appendLine()

        if (screenText.isNotEmpty()) {
            sb.appendLine("--- شاشة نسك لحظة التوقف (${screenText.lines().size} عنصرًا) ---")
            sb.appendLine(screenText)
        } else {
            sb.appendLine("--- شاشة نسك: لا توجد لقطة محفوظة ---")
        }
        return sb.toString()
    }

    /** One tap: open the Android share sheet with the whole report. */
    fun share(ctx: Context, store: Store) {
        val body = report(ctx, store)
        i("SHARE", "report built, ${body.length} chars")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "تشخيص بوت نسك ${nameFmt.format(Date())}")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val chooser = Intent.createChooser(send, "مشاركة تشخيص البوت")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(chooser)
    }

    /** Same report into the clipboard, for users who prefer to paste it in WhatsApp. */
    fun copy(ctx: Context, store: Store) {
        val body = report(ctx, store)
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("تشخيص بوت نسك", body))
        i("SHARE", "report copied to clipboard, ${body.length} chars")
    }

    // ------------------------------------------------------------------ helpers

    @Suppress("DEPRECATION")
    fun appVersion(ctx: Context): String = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        "${pi.versionName} ($code)"
    } catch (_: Exception) {
        "?"
    }

    private fun yn(b: Boolean) = if (b) "1" else "0"

    private fun isRtl(ctx: Context): Boolean =
        ctx.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
}
