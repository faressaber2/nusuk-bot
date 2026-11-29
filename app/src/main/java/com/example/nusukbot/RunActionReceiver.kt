package com.example.nusukbot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles the "إيقاف" / "استئناف" buttons on the status notification.
 * It only flips shared state; the accessibility service's tick loop does the rest.
 */
class RunActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val s = Store(ctx)
        when (intent.action) {
            Notifier.ACTION_STOP -> {
                s.running = false
                s.endedAt = System.currentTimeMillis()
                s.status = "توقف: أوقفته من الإشعار"
                s.lastNote = "أوقفته من الإشعار"
            }
            Notifier.ACTION_RESUME -> {
                val resume = s.count in 1 until s.limit && !s.status.startsWith("اكتمل")
                if (resume) {
                    s.unsureQ = ""
                    s.unsureOpts = ""
                    s.status = "شغال..."
                    s.endedAt = 0L
                    s.running = true
                } else {
                    s.begin()
                }
            }
        }
        Notifier.update(ctx, force = true)
    }
}
