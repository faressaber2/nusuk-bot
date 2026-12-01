package com.example.nusukbot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Ongoing status notification for a run.
 *
 * No foreground service is needed: an accessibility service is already alive, so a plain
 * notification is enough (no FOREGROUND_SERVICE permission, no FGS type on Android 14).
 * The notification is updated on every answered question and on every stop.
 */
object Notifier {
    private const val CHANNEL = "run_status"
    private const val ID = 1001
    const val ACTION_STOP = "com.example.nusukbot.STOP"
    const val ACTION_RESUME = "com.example.nusukbot.RESUME"

    private var lastAt = 0L
    private var lastText = ""

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL) != null) return
            val ch = NotificationChannel(CHANNEL, "حالة التشغيل", NotificationManager.IMPORTANCE_LOW)
            ch.description = "سطر حالة أثناء التشغيل: عدد الأسئلة ونتيجة كل خطوة."
            ch.setShowBadge(false)
            ch.enableVibration(false)
            ch.setSound(null, null)
            ch.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            nm.createNotificationChannel(ch)
        } catch (_: Exception) {
        }
    }

    /** Refresh the notification from the current Store state. Throttled unless force = true. */
    @Suppress("DEPRECATION")
    fun update(ctx: Context, force: Boolean = false) {
        val s = Store(ctx)
        val now = System.currentTimeMillis()
        if (!s.notify) {
            if (!force && now - lastAt < 5000) return
            lastAt = now
            lastText = ""
            cancel(ctx)
            return
        }
        if (!force && now - lastAt < 700) return
        lastAt = now
        ensureChannel(ctx)

        val running = s.running
        val done = !running && s.status.startsWith("اكتمل")
        val resumable = !running && s.count in 1 until s.limit && !done
        val title = when {
            running -> "بوت نسك — شغال"
            done -> "بوت نسك — اكتمل"
            else -> "بوت نسك — متوقف"
        }
        val counter = "${s.count}/${if (s.auto) "∞" else s.limit.toString()}  ✗${s.wrong} ؟${s.unsure}"
        val short = if (running) {
            if (s.lastNote.isEmpty()) counter else counter + "  ·  " + s.lastNote
        } else {
            s.status
        }

        val stamp = title + "|" + counter + "|" + s.status + "|" + s.lastNote + "|" + running
        if (!force && stamp == lastText) return
        lastText = stamp

        try {
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL)
            else Notification.Builder(ctx)
            b.setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(title)
                .setContentText(short)
                .setStyle(Notification.BigTextStyle().bigText("$counter\n${s.status}" + (if (s.perf.isNotEmpty()) "\n" + s.perf else "")))
                .setOngoing(running)
                .setAutoCancel(!running)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(openApp(ctx))
            if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_LOW)
            if (running) {
                b.addAction(action(ctx, 1, "إيقاف", ACTION_STOP, android.R.drawable.ic_menu_close_clear_cancel))
            } else if (resumable) {
                b.addAction(action(ctx, 2, "استئناف", ACTION_RESUME, android.R.drawable.ic_media_play))
            }
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(ID, b.build())
        } catch (_: Exception) {
        }
    }

    fun cancel(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(ID)
        } catch (_: Exception) {
        }
    }

    private fun openApp(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        return PendingIntent.getActivity(ctx, 0, i, flags())
    }

    private fun action(ctx: Context, code: Int, label: String, act: String, icon: Int): Notification.Action {
        val i = Intent(ctx, RunActionReceiver::class.java)
        i.action = act
        val pi = PendingIntent.getBroadcast(ctx, code, i, flags())
        return Notification.Action.Builder(icon, label, pi).build()
    }

    private fun flags(): Int =
        if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
}
